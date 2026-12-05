package com.example.data.update

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val apkUrl: String,
    val releasePageUrl: String,
    val notes: String
)

sealed class UpdateCheckResult {
    data class Available(val info: AppUpdateInfo) : UpdateCheckResult()
    data object UpToDate : UpdateCheckResult()
    data class Failed(val messageAr: String) : UpdateCheckResult()
}

/**
 * Token-free self-update check against the public GitHub Releases API of [BuildConfig.UPDATE_REPO].
 * CI publishes each version bump as a release tagged "v<versionName>-<versionCode>" with the signed APK attached.
 * No access token is ever stored or sent.
 */
class UpdateChecker(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val repo: String = BuildConfig.UPDATE_REPO,
    private val currentVersionCode: Int = BuildConfig.VERSION_CODE
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun check(): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("https://api.github.com/repos/$repo/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "DealRadar-Android/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                when {
                    response.code == 404 -> UpdateCheckResult.Failed(
                        "لا يوجد إصدار منشور بعد (أو أن المستودع خاص ولا يمكن فحصه بدون رمز)"
                    )
                    response.code == 403 || response.code == 429 -> UpdateCheckResult.Failed(
                        "تم تجاوز حد طلبات GitHub مؤقتاً، حاول بعد قليل"
                    )
                    !response.isSuccessful -> UpdateCheckResult.Failed("تعذر فحص التحديثات (HTTP ${response.code})")
                    else -> parseRelease(body)
                }
            }
        } catch (e: Exception) {
            UpdateCheckResult.Failed("تعذر الاتصال بخادم التحديثات: ${e.localizedMessage ?: "خطأ في الشبكة"}")
        }
    }

    internal fun parseRelease(body: String): UpdateCheckResult {
        val root = json.parseToJsonElement(body).jsonObject
        val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val remoteCode = parseVersionCode(tag)
            ?: return UpdateCheckResult.Failed("صيغة رقم الإصدار غير معروفة: $tag")
        if (remoteCode <= currentVersionCode) return UpdateCheckResult.UpToDate

        val apkUrl = root["assets"]?.jsonArray
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { it["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk", ignoreCase = true) == true }
            ?.get("browser_download_url")?.jsonPrimitive?.contentOrNull
        val pageUrl = root["html_url"]?.jsonPrimitive?.contentOrNull
            ?: "https://github.com/$repo/releases/latest"
        return UpdateCheckResult.Available(
            AppUpdateInfo(
                versionName = parseVersionName(tag),
                versionCode = remoteCode,
                apkUrl = apkUrl ?: pageUrl,
                releasePageUrl = pageUrl,
                notes = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty().take(500)
            )
        )
    }

    companion object {
        private val TAG_REGEX = Regex("""^v?([0-9][0-9A-Za-z.]*)-(\d+)$""")

        fun parseVersionCode(tag: String): Int? = TAG_REGEX.find(tag.trim())?.groupValues?.get(2)?.toIntOrNull()

        fun parseVersionName(tag: String): String =
            TAG_REGEX.find(tag.trim())?.groupValues?.get(1) ?: tag.removePrefix("v")
    }
}
