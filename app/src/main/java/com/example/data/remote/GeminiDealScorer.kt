package com.example.data.remote

import com.example.data.prefs.SecretKeyStore
import com.example.domain.model.DealItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
data class GeminiDealScore(
    val score: Int,
    val verdict_ar: String
)

/**
 * Optional Gemini deal quality scorer using user-supplied GEMINI_API_KEY in EncryptedSharedPreferences.
 * Tries gemini-3.8-flash first and falls back to gemini-3.5-flash-lite.
 */
class GeminiDealScorer(
    private val secretKeyStore: SecretKeyStore,
    private val okHttpClient: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    companion object {
        private const val PRIMARY_MODEL = "gemini-3.8-flash"
        private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
    }

    suspend fun scoreDeal(deal: DealItem): GeminiDealScore? = withContext(Dispatchers.IO) {
        val apiKey = secretKeyStore.getGeminiApiKey()
        if (apiKey.isBlank()) return@withContext null

        val prompt = buildString {
            appendLine("أنت خبير تسعير في السوق السعودي. قيّم هذه الصفقة وأعد JSON فقط بالشكل {\"score\":0-100,\"verdict_ar\":\"...\"}:")
            appendLine("المنتج: ${deal.title}")
            appendLine("المتجر: ${deal.storeNameAr} (${if (deal.isDomestic) "محلي" else "دولي"})")
            appendLine("السعر الواصل بالريال: ${deal.breakdown.totalLandedSar} ر.س")
            deal.wasPriceSar?.let { appendLine("السعر المعلن قبل الخصم: $it ر.س") }
            deal.median90dSar?.let { appendLine("متوسط السعر في 90 يوم: $it ر.س") }
            appendLine("التصنيف التاريخي: ${deal.badge.labelAr}")
            appendLine("اجعل verdict_ar موجزاً بالعربية (أقل من 12 كلمة).")
        }

        callModel(PRIMARY_MODEL, apiKey, prompt)
            ?: callModel(FALLBACK_MODEL, apiKey, prompt)
    }

    private fun callModel(model: String, apiKey: String, prompt: String): GeminiDealScore? {
        return try {
            val payload = buildJsonObject {
                put(
                    "contents",
                    JsonArray(
                        listOf(
                            buildJsonObject {
                                put(
                                    "parts",
                                    JsonArray(listOf(buildJsonObject { put("text", JsonPrimitive(prompt)) }))
                                )
                            }
                        )
                    )
                )
                put(
                    "generationConfig",
                    buildJsonObject {
                        put("responseMimeType", JsonPrimitive("application/json"))
                        put("temperature", JsonPrimitive(0.2))
                    }
                )
            }

            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            val request = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return null
                val root = json.parseToJsonElement(body).jsonObject
                val text = root["candidates"]?.jsonArray
                    ?.firstOrNull()?.jsonObject
                    ?.get("content")?.jsonObject
                    ?.get("parts")?.jsonArray
                    ?.firstOrNull()?.jsonObject
                    ?.get("text")?.jsonPrimitive?.contentOrNull
                    ?: return null

                val cleaned = text
                    .removePrefix("```json")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()
                val parsed = json.decodeFromString<GeminiDealScore>(cleaned)
                parsed.copy(score = parsed.score.coerceIn(0, 100))
            }
        } catch (_: Exception) {
            null
        }
    }
}
