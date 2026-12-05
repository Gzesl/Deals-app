package com.example.data.remote

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import kotlin.coroutines.resume

/**
 * Automatic hidden offscreen WebView fallback used whenever a store blocks direct OkHttp requests
 * (HTTP 403/429/503, Cloudflare/CAPTCHA challenges, or JS-rendered SPAs returning empty HTML).
 */
class WebViewFetcher(private val context: Context) {

    private val semaphore = Semaphore(2)

    companion object {
        const val MOBILE_CHROME_UA =
            "Mozilla/5.0 (Linux; Android 15; SM-S936B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"
        const val ACCEPT_LANGUAGE = "en-US,en;q=0.9,ar-SA;q=0.8,ar;q=0.7"
    }

    suspend fun fetchRenderedHtml(url: String, timeoutMs: Long = 16_000L): String? {
        return semaphore.withPermit {
            withTimeoutOrNull(timeoutMs) {
                loadInOffscreenWebView(url)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun loadInOffscreenWebView(url: String): String? = withContext(Dispatchers.Main) {
        var webView: WebView? = null
        try {
            webView = WebView(context.applicationContext).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    loadsImagesAutomatically = false
                    blockNetworkImage = true
                    userAgentString = MOBILE_CHROME_UA
                    cacheMode = WebSettings.LOAD_DEFAULT
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                }
            }

            val pageLoaded = suspendCancellableCoroutine<Boolean> { cont ->
                var completed = false
                val mainHandler = Handler(Looper.getMainLooper())
                val safetyRunnable = Runnable {
                    if (!completed && cont.isActive) {
                        completed = true
                        cont.resume(true)
                    }
                }
                mainHandler.postDelayed(safetyRunnable, 8_000L)

                webView.webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                    }

                    override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                        if (!completed && cont.isActive) {
                            completed = true
                            mainHandler.removeCallbacks(safetyRunnable)
                            cont.resume(true)
                        }
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        if (request?.isForMainFrame == true && !completed && cont.isActive) {
                            completed = true
                            mainHandler.removeCallbacks(safetyRunnable)
                            cont.resume(false)
                        }
                    }
                }
                webView.loadUrl(url, mapOf("Accept-Language" to ACCEPT_LANGUAGE))
                cont.invokeOnCancellation {
                    mainHandler.removeCallbacks(safetyRunnable)
                }
            }

            if (!pageLoaded) return@withContext null
            // Give SPA hydration a moment to populate DOM/JSON-LD (product grids on noon/eXtra/Carrefour render late)
            delay(2_500L)

            suspendCancellableCoroutine<String?> { cont ->
                webView.evaluateJavascript(
                    "(function(){ return document.documentElement ? document.documentElement.outerHTML : ''; })();"
                ) { raw ->
                    if (!cont.isActive) return@evaluateJavascript
                    if (raw == null || raw == "null") {
                        cont.resume(null)
                    } else {
                        val unescaped = try {
                            JSONTokener(raw).nextValue()?.toString()
                        } catch (_: Exception) {
                            raw.trim('"')
                                .replace("\\u003C", "<")
                                .replace("\\u003E", ">")
                                .replace("\\\"", "\"")
                                .replace("\\n", "\n")
                        }
                        cont.resume(unescaped)
                    }
                }
            }
        } catch (_: Throwable) {
            null
        } finally {
            try {
                webView?.stopLoading()
                webView?.destroy()
            } catch (_: Throwable) {
            }
        }
    }
}
