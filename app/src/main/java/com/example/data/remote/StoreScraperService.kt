package com.example.data.remote

import com.example.data.local.StoreEntity
import com.example.domain.engine.QueryAndFilterEngine
import com.example.domain.model.RawScrapedListing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class StoreFetchResult(
    val storeId: String,
    val liveSearchUrl: String,
    val listings: List<RawScrapedListing>,
    val usedWebViewFallback: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Parallel store fetcher with realistic mobile Chrome headers and automatic offscreen WebView fallback
 * whenever a store blocks direct OkHttp requests or returns JS-empty HTML.
 */
class StoreScraperService(
    private val webViewFetcher: WebViewFetcher? = null,
    val okHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    companion object {
        fun defaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }
    }

    fun buildTargetUrl(store: StoreEntity, rawQuery: String, templateOverride: String? = null): String {
        val template = (templateOverride ?: store.searchUrlTemplate).trim()
        val normalizedTemplate = if (template.startsWith("http://") || template.startsWith("https://")) {
            template
        } else {
            "https://$template"
        }
        if (store.isDirectProductUrl || !normalizedTemplate.contains("{q}")) {
            return normalizedTemplate
        }
        val searchTerm = QueryAndFilterEngine.expandArabicToEnglish(rawQuery)
            .ifBlank { rawQuery }
        val encoded = URLEncoder.encode(searchTerm, "UTF-8")
        return normalizedTemplate.replace("{q}", encoded)
    }

    suspend fun fetchStoreListings(store: StoreEntity, query: String): StoreFetchResult {
        val primaryUrl = buildTargetUrl(store, query)
        val primaryResult = fetchSingleUrl(store, primaryUrl)
        if (primaryResult.listings.isNotEmpty() || store.fallbackSearchUrlTemplate.isNullOrBlank()) {
            return primaryResult
        }

        // Try secondary domain template (e.g. q.sa -> qstore.sa) if primary yielded no results
        val fallbackUrl = buildTargetUrl(store, query, store.fallbackSearchUrlTemplate)
        val fallbackResult = fetchSingleUrl(store, fallbackUrl)
        return if (fallbackResult.listings.isNotEmpty()) {
            fallbackResult
        } else {
            primaryResult.copy(
                usedWebViewFallback = primaryResult.usedWebViewFallback || fallbackResult.usedWebViewFallback,
                errorMessage = primaryResult.errorMessage ?: fallbackResult.errorMessage
            )
        }
    }

    private suspend fun fetchSingleUrl(store: StoreEntity, targetUrl: String): StoreFetchResult {
        // 1. Direct OkHttp attempt with realistic Mobile Chrome headers
        val httpAttempt = fetchViaOkHttp(targetUrl)
        if (httpAttempt.html != null && !HtmlProductParser.isBotBlocked(httpAttempt.code, httpAttempt.html)) {
            val parsed = HtmlProductParser.parseListings(httpAttempt.html, store, targetUrl)
            if (parsed.isNotEmpty()) {
                return StoreFetchResult(
                    storeId = store.id,
                    liveSearchUrl = targetUrl,
                    listings = parsed,
                    usedWebViewFallback = false
                )
            }
        }

        // 2. Automatic offscreen WebView fallback when blocked (403/429/503/CAPTCHA) or JS-rendered SPA
        if (webViewFetcher != null) {
            val renderedHtml = webViewFetcher.fetchRenderedHtml(targetUrl)
            if (!renderedHtml.isNullOrBlank()) {
                val parsed = HtmlProductParser.parseListings(renderedHtml, store, targetUrl)
                return StoreFetchResult(
                    storeId = store.id,
                    liveSearchUrl = targetUrl,
                    listings = parsed,
                    usedWebViewFallback = true,
                    errorMessage = if (parsed.isEmpty()) "لم يُعثر على منتجات مطابقة في الصفحة" else null
                )
            }
        }

        val errMsg = when {
            httpAttempt.error != null -> httpAttempt.error
            httpAttempt.code in listOf(403, 429, 503) -> "حماية من المتجر (${httpAttempt.code})"
            httpAttempt.code >= 400 -> "خطأ HTTP (${httpAttempt.code})"
            else -> "تعذر جلب نتائج المتجر"
        }
        return StoreFetchResult(
            storeId = store.id,
            liveSearchUrl = targetUrl,
            listings = emptyList(),
            usedWebViewFallback = webViewFetcher != null,
            errorMessage = errMsg
        )
    }

    suspend fun testStore(store: StoreEntity): String {
        val result = fetchStoreListings(store, "samsung")
        return when {
            result.listings.isNotEmpty() && result.usedWebViewFallback ->
                "متصل عبر WebView (${result.listings.size} منتج)"
            result.listings.isNotEmpty() ->
                "متصل بنجاح (${result.listings.size} منتج)"
            result.errorMessage != null ->
                "تنبيه: ${result.errorMessage}"
            else ->
                "المتجر استجاب لكن لم تظهر نتائج"
        }
    }

    private data class HttpFetchOutput(
        val code: Int,
        val html: String?,
        val error: String?
    )

    private suspend fun fetchViaOkHttp(url: String): HttpFetchOutput = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", WebViewFetcher.MOBILE_CHROME_UA)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
                .header("Accept-Language", "ar-SA,ar;q=0.9,en-US;q=0.8,en;q=0.7")
                .header("Cache-Control", "no-cache")
                .header("Upgrade-Insecure-Requests", "1")
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string()
                HttpFetchOutput(code = response.code, html = body, error = null)
            }
        } catch (e: Throwable) {
            HttpFetchOutput(code = -1, html = null, error = e.localizedMessage ?: "تعذر الاتصال بالمتجر")
        }
    }
}
