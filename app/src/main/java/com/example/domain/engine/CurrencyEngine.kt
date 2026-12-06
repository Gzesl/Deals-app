package com.example.domain.engine

import com.example.data.local.CurrencyCacheDao
import com.example.data.local.CurrencyRateCacheEntity
import com.example.data.local.StoreEntity
import com.example.domain.model.LandedCostBreakdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.math.roundToInt

/**
 * Converts store currencies to SAR using fixed GCC/USD pegs and cached 12h open.er-api.com rates,
 * and computes full Landed SAR (item + shipping + customs + 15% VAT for international stores).
 */
class CurrencyEngine(
    private val okHttpClient: OkHttpClient? = null,
    private val currencyCacheDao: CurrencyCacheDao? = null
) {
    companion object {
        private const val ER_API_URL = "https://open.er-api.com/v6/latest/SAR"
        private const val CACHE_TTL_MS = 12L * 60L * 60L * 1000L // 12 hours

        /** Saudi customs duty is waived for shipments valued under SAR 1,000; 15% VAT still applies. */
        const val CUSTOMS_DUTY_FREE_THRESHOLD_SAR = 1000.0
        const val SAUDI_VAT_RATE = 0.15

        // Exact fixed SAR conversion rates mandated by specification
        val FIXED_RATES_TO_SAR: Map<String, Double> = mapOf(
            "SAR" to 1.0,
            "USD" to 3.75,
            "AED" to (3.75 / 3.6725),
            "QAR" to (3.75 / 3.64),
            "BHD" to (3.75 / 0.376),
            "OMR" to (3.75 / 0.3845)
        )

        // Fallback rates for offline/test scenarios when network is unavailable
        private val FALLBACK_RATES_TO_SAR: Map<String, Double> = mapOf(
            "EUR" to 4.05,
            "GBP" to 4.75,
            "KWD" to 12.20,
            "JPY" to 0.025,
            "CNY" to 0.52,
            "TRY" to 0.11,
            "CAD" to 2.72,
            "AUD" to 2.45
        )
    }

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Resolves 1 unit of [currencyCode] in SAR.
     */
    suspend fun getRateToSar(currencyCode: String): Double {
        val code = currencyCode.trim().uppercase()
        FIXED_RATES_TO_SAR[code]?.let { return it }

        val now = System.currentTimeMillis()
        val cached = currencyCacheDao?.getRateSync(code)
        if (cached != null && (now - cached.updatedAt) < CACHE_TTL_MS && cached.rateToSar > 0.0) {
            return cached.rateToSar
        }

        // Refresh from open.er-api.com/v6/latest/SAR if client is available
        if (okHttpClient != null) {
            val fetchedRates = fetchRatesFromApi()
            if (fetchedRates.isNotEmpty()) {
                val entities = fetchedRates.map { (cur, rateToSar) ->
                    CurrencyRateCacheEntity(currencyCode = cur, rateToSar = rateToSar, updatedAt = now)
                }
                currencyCacheDao?.upsertRates(entities)
                fetchedRates[code]?.let { return it }
            }
        }

        return cached?.rateToSar ?: FALLBACK_RATES_TO_SAR[code] ?: FIXED_RATES_TO_SAR["USD"]!!
    }

    private suspend fun fetchRatesFromApi(): Map<String, Double> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(ER_API_URL)
                .header("Accept", "application/json")
                .build()
            okHttpClient?.newCall(request)?.execute()?.use { response ->
                if (!response.isSuccessful) return@withContext emptyMap()
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return@withContext emptyMap()
                val root = json.parseToJsonElement(body).jsonObject
                val ratesObj = root["rates"]?.jsonObject ?: return@withContext emptyMap()
                val result = mutableMapOf<String, Double>()
                for ((currency, element) in ratesObj) {
                    val unitsPerSar = element.jsonPrimitive.doubleOrNull ?: continue
                    if (unitsPerSar > 0.0) {
                        val upper = currency.uppercase()
                        // Respect fixed pegs for SAR/USD/AED/QAR/BHD/OMR
                        result[upper] = FIXED_RATES_TO_SAR[upper] ?: (1.0 / unitsPerSar)
                    }
                }
                result
            } ?: emptyMap()
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /**
     * Calculates pure synchronous conversion when rate is already resolved.
     */
    fun convertToSar(amountOriginal: Double, rateToSar: Double): Double {
        return round2(amountOriginal * rateToSar)
    }

    /**
     * Computes full Landed SAR breakdown for a listing in a given store.
     * International stores include shipping + customs (%) + 15% Saudi VAT.
     */
    fun calculateLandedCost(
        itemPriceOriginal: Double,
        rateToSar: Double,
        store: StoreEntity,
        customsRatePercent: Double
    ): LandedCostBreakdown {
        val itemSar = round2(itemPriceOriginal * rateToSar)
        val threshold = store.freeShippingThresholdOriginal
        val shippingOriginal = if (threshold != null && itemPriceOriginal >= threshold) {
            0.0
        } else {
            store.shippingFeeOriginal.coerceAtLeast(0.0)
        }
        val shippingSar = round2(shippingOriginal * rateToSar)

        if (store.isDomestic) {
            val total = round2(itemSar + shippingSar)
            return LandedCostBreakdown(
                itemPriceSar = itemSar,
                shippingSar = shippingSar,
                customsSar = 0.0,
                vatSar = 0.0,
                totalLandedSar = total,
                fxRateToSar = rateToSar
            )
        }

        val cifSar = itemSar + shippingSar
        val customsWaived = cifSar < CUSTOMS_DUTY_FREE_THRESHOLD_SAR
        val customsSar = if (customsWaived) {
            0.0
        } else {
            round2(cifSar * (customsRatePercent.coerceIn(0.0, 50.0) / 100.0))
        }
        val vatSar = round2((cifSar + customsSar) * SAUDI_VAT_RATE)
        val total = round2(cifSar + customsSar + vatSar)

        return LandedCostBreakdown(
            itemPriceSar = itemSar,
            shippingSar = shippingSar,
            customsSar = customsSar,
            vatSar = vatSar,
            totalLandedSar = total,
            fxRateToSar = rateToSar,
            customsWaived = customsWaived
        )
    }

    private fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0
}
