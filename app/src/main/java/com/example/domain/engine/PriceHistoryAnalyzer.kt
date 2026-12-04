package com.example.domain.engine

import com.example.data.local.PriceObservationEntity
import com.example.domain.model.DealBadgeType
import kotlin.math.roundToInt

data class PriceAnalysisResult(
    val badge: DealBadgeType,
    val median90dSar: Double?,
    val min90dSar: Double?,
    val discountPercent: Int
)

/**
 * Evaluates 90-day Room price history to detect all-time lows, genuine drops (>=3% below median),
 * fake "was" prices, recent artificial price hikes prior to a sale, and above-average listings.
 */
object PriceHistoryAnalyzer {

    private const val NINETY_DAYS_MS = 90L * 24L * 60L * 60L * 1000L
    private const val FOURTEEN_DAYS_MS = 14L * 24L * 60L * 60L * 1000L

    fun analyze(
        currentLandedSar: Double,
        wasPriceSar: Double?,
        history90d: List<PriceObservationEntity>,
        nowMs: Long = System.currentTimeMillis()
    ): PriceAnalysisResult {
        val cutoff90 = nowMs - NINETY_DAYS_MS
        val validHistory = history90d
            .filter { it.observedAt >= cutoff90 && it.landedPriceSar > 0.0 }
            .sortedBy { it.observedAt }

        val rawDiscount = if (wasPriceSar != null && wasPriceSar > currentLandedSar && wasPriceSar > 0.0) {
            (((wasPriceSar - currentLandedSar) / wasPriceSar) * 100.0).roundToInt().coerceIn(0, 95)
        } else {
            0
        }

        if (validHistory.isEmpty()) {
            return PriceAnalysisResult(
                badge = DealBadgeType.NEW_TRACKED,
                median90dSar = null,
                min90dSar = null,
                discountPercent = rawDiscount
            )
        }

        val prices = validHistory.map { it.landedPriceSar }
        val median90 = computeMedian(prices)
        val min90 = prices.minOrNull() ?: currentLandedSar

        // 1. Detect artificial price hike before discount:
        //    If a recent price (<=14d) jumped >=15% above baseline median while current price is still >= 95% of baseline median
        val cutoff14 = nowMs - FOURTEEN_DAYS_MS
        val baseline = validHistory.filter { it.observedAt < cutoff14 }.map { it.landedPriceSar }
        val recent = validHistory.filter { it.observedAt >= cutoff14 }.map { it.landedPriceSar }
        if (baseline.isNotEmpty() && recent.isNotEmpty()) {
            val baselineMedian = computeMedian(baseline)
            val recentPeak = recent.maxOrNull() ?: 0.0
            if (recentPeak >= baselineMedian * 1.15 && currentLandedSar >= baselineMedian * 0.96) {
                return PriceAnalysisResult(
                    badge = DealBadgeType.ARTIFICIAL_HIKE,
                    median90dSar = median90,
                    min90dSar = min90,
                    discountPercent = rawDiscount
                )
            }
        }

        // 2. Detect fake "was" price: advertised wasPrice is >18% above 90-day median while current price isn't genuinely discounted
        if (wasPriceSar != null && wasPriceSar > median90 * 1.18 && currentLandedSar >= median90 * 0.95) {
            return PriceAnalysisResult(
                badge = DealBadgeType.FAKE_WAS_PRICE,
                median90dSar = median90,
                min90dSar = min90,
                discountPercent = rawDiscount
            )
        }

        // 3. All-time 90-day low (strictly below or equal to min90 with prior history)
        if (currentLandedSar <= min90 + 0.5 && validHistory.size >= 2) {
            val effectiveDiscount = maxOf(
                rawDiscount,
                if (median90 > currentLandedSar) (((median90 - currentLandedSar) / median90) * 100.0).roundToInt() else 0
            )
            return PriceAnalysisResult(
                badge = DealBadgeType.ALL_TIME_LOW,
                median90dSar = median90,
                min90dSar = minOf(min90, currentLandedSar),
                discountPercent = effectiveDiscount
            )
        }

        // 4. Genuine drop (>= 3% below 90-day median)
        if (currentLandedSar <= median90 * 0.97) {
            val medianDiscount = (((median90 - currentLandedSar) / median90) * 100.0).roundToInt()
            return PriceAnalysisResult(
                badge = DealBadgeType.GENUINE_DROP,
                median90dSar = median90,
                min90dSar = min90,
                discountPercent = maxOf(rawDiscount, medianDiscount)
            )
        }

        // 5. Above average (>= 8% above 90-day median)
        if (currentLandedSar >= median90 * 1.08) {
            return PriceAnalysisResult(
                badge = DealBadgeType.ABOVE_AVERAGE,
                median90dSar = median90,
                min90dSar = min90,
                discountPercent = rawDiscount
            )
        }

        // 6. Normal tracked observation
        return PriceAnalysisResult(
            badge = if (validHistory.size == 1) DealBadgeType.NEW_TRACKED else DealBadgeType.GENUINE_DROP.takeIf { rawDiscount >= 5 } ?: DealBadgeType.NEW_TRACKED,
            median90dSar = median90,
            min90dSar = min90,
            discountPercent = rawDiscount
        )
    }

    fun computeMedian(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) {
            (sorted[mid - 1] + sorted[mid]) / 2.0
        } else {
            sorted[mid]
        }
    }

    fun canonicalProductKey(storeId: String, title: String): String {
        val norm = QueryAndFilterEngine.normalizeForMatching(title)
            .split(" ")
            .take(8)
            .joinToString("_")
        return "${storeId}_$norm"
    }
}
