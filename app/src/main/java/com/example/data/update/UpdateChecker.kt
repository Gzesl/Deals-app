package com.example.data.update

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

data class AppUpdateInfo(
    val versionName: String,
    val tagName: String,
    val apkUrl: String,
    val apkName: String,
    val apkSizeBytes: Long?,
    val releasePageUrl: String,
    val notes: String,
    val publishedAt: String?
)

sealed class UpdateCheckResult {
    data class Available(val info: AppUpdateInfo) : UpdateCheckResult()
    data class UpToDate(val latestVersionName: String?) : UpdateCheckResult()
    /** A newer release exists but has no .apk attached yet. */
    data class NoApkPublished(val versionName: String, val releasePageUrl: String) : UpdateCheckResult()
    data class Failed(val messageAr: String) : UpdateCheckResult()
}

/**
 * Token-free self update against the public GitHub Releases API of [BuildConfig.UPDATE_REPO].
 * CI publishes every main build as a release tagged "v<versionName>" with the signed APK attached.
 * Versions are compared numerically segment by segment (2.0.10 > 2.0.9). No access token is stored or sent.
 */
class UpdateChecker(
    private val client: OkHttpClient = defaultClient,
    private val repo: String = BuildConfig.UPDATE_REPO,
    private val currentVersionName: String = BuildConfig.VERSION_NAME
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun check(): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("https://api.github.com/repos/$repo/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "DealRadar-Android/$currentVersionName")
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                when {
                    response.code == 404 -> UpdateCheckResult.Failed(
                        "لا يوجد إصدار منشور بعد، أو أن المستودع خاص ولا يمكن قراءته بدون رمز"
                    )
                    response.code == 403 || response.code == 429 -> UpdateCheckResult.Failed(
                        "تم تجاوز حد طلبات GitHub مؤقتاً، حاول بعد قليل"
                    )
                    !response.isSuccessful -> UpdateCheckResult.Failed("تعذر فحص التحديثات (HTTP ${response.code})")
                    else -> parseRelease(body)
                }
            }
        } catch (e: IOException) {
            UpdateCheckResult.Failed("تعذر الاتصال بالإنترنت للتحقق من التحديثات")
        } catch (e: Exception) {
            UpdateCheckResult.Failed("تعذر قراءة بيانات الإصدار: ${e.localizedMessage ?: "خطأ غير معروف"}")
        }
    }

    fun parseRelease(body: String): UpdateCheckResult {
        val root = json.parseToJsonElement(body).jsonObject
        val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val remoteName = versionNameFromTag(tag)
        if (remoteName.isBlank()) return UpdateCheckResult.Failed("صيغة رقم الإصدار غير معروفة: $tag")
        if (compareVersions(remoteName, currentVersionName) <= 0) return UpdateCheckResult.UpToDate(remoteName)

        val pageUrl = root["html_url"]?.jsonPrimitive?.contentOrNull
            ?: "https://github.com/$repo/releases/latest"
        val apk = root["assets"]?.jsonArray
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { it["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk", ignoreCase = true) == true }
            ?: return UpdateCheckResult.NoApkPublished(remoteName, pageUrl)
        val apkUrl = apk["browser_download_url"]?.jsonPrimitive?.contentOrNull
            ?: return UpdateCheckResult.NoApkPublished(remoteName, pageUrl)

        return UpdateCheckResult.Available(
            AppUpdateInfo(
                versionName = remoteName,
                tagName = tag,
                apkUrl = apkUrl,
                apkName = apk["name"]?.jsonPrimitive?.contentOrNull ?: "DealRadar-$remoteName.apk",
                apkSizeBytes = apk["size"]?.jsonPrimitive?.longOrNull,
                releasePageUrl = pageUrl,
                notes = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim().take(2000),
                publishedAt = root["published_at"]?.jsonPrimitive?.contentOrNull
            )
        )
    }

    /**
     * Downloads the release APK into [targetDir] (served by the app's FileProvider), reporting progress 0..1
     * (or -1 when the size is unknown). Returns the finished file; a partial file is never left behind.
     */
    suspend fun downloadApk(
        info: AppUpdateInfo,
        targetDir: File,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        targetDir.mkdirs()
        targetDir.listFiles()?.forEach { it.delete() } // keep only the newest download
        val target = File(targetDir, "DealRadar-${info.versionName}.apk")
        val partial = File(targetDir, target.name + ".part")
        val request = Request.Builder()
            .url(info.apkUrl)
            .header("User-Agent", "DealRadar-Android/$currentVersionName")
            .build()
        try {
            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body ?: throw IOException("empty body")
                val total = body.contentLength().takeIf { it > 0 } ?: info.apkSizeBytes ?: -1L
                body.byteStream().use { input ->
                    partial.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var read = 0L
                        var lastReported = -1
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            read += n
                            if (total > 0) {
                                val pct = ((read * 100) / total).toInt()
                                if (pct != lastReported) {
                                    lastReported = pct
                                    onProgress((read.toFloat() / total).coerceIn(0f, 1f))
                                }
                            } else {
                                onProgress(-1f)
                            }
                        }
                    }
                }
            }
            if (!partial.renameTo(target)) throw IOException("rename failed")
            onProgress(1f)
            target
        } catch (e: Throwable) {
            partial.delete()
            throw e
        }
    }

    companion object {
        private val defaultClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
        }
        private val downloadClient: OkHttpClient by lazy {
            defaultClient.newBuilder()
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
        }

        /** "v2.0.15" → "2.0.15"; legacy "v1.1-2" → "1.1.2" so old tags still compare sensibly. */
        fun versionNameFromTag(tag: String): String {
            val trimmed = tag.trim().removePrefix("v").removePrefix("V")
            val legacy = Regex("""^([0-9][0-9.]*)-(\d+)$""").find(trimmed)
            return if (legacy != null) {
                "${legacy.groupValues[1]}.${legacy.groupValues[2]}"
            } else {
                Regex("""^[0-9][0-9.]*""").find(trimmed)?.value?.trimEnd('.').orEmpty()
            }
        }

        /** Numeric, segment-wise comparison: negative if a < b, 0 if equal, positive if a > b. */
        fun compareVersions(a: String, b: String): Int {
            val pa = a.split('.', '-', '+').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
            val pb = b.split('.', '-', '+').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(pa.size, pb.size)) {
                val d = pa.getOrElse(i) { 0 } - pb.getOrElse(i) { 0 }
                if (d != 0) return d
            }
            return 0
        }
    }
}
