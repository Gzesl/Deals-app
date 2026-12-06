package com.example.data.bundles

import com.example.domain.engine.BundleComparison
import com.example.domain.model.BundleDeal
import com.example.domain.model.ComparisonStatus
import kotlinx.serialization.Serializable

/** A bundle the hunter has seen, with when it first/last appeared and which discovery query found it. */
@Serializable
data class DiscoveredBundle(
    val bundle: BundleDeal,
    val seedQuery: String,
    val firstSeenAt: Long,
    val lastSeenAt: Long
) {
    val key: String get() = BundleFeedMerger.keyOf(bundle)
}

@Serializable
data class BundleFeedSnapshot(
    val bundles: List<DiscoveredBundle> = emptyList(),
    val lastRefreshAt: Long = 0L,
    /** Rotating position in [BundleDiscovery.SEED_QUERIES] so every run covers new ground. */
    val nextSeedIndex: Int = 0
)

data class MergeResult(
    val snapshot: BundleFeedSnapshot,
    /** Bundles that just became clearly worth it from real part prices (worth a notification). */
    val newHighValue: List<DiscoveredBundle>
)

/** Pure merge/prune/rank rules for the bundle feed (kept free of Android so it is unit-testable). */
object BundleFeedMerger {
    const val MAX_AGE_MS = 72L * 60L * 60L * 1000L
    const val MAX_ITEMS = 250
    private const val HIGH_VALUE_SAVINGS_SAR = 50.0
    private const val HIGH_VALUE_SAVINGS_PERCENT = 12

    fun keyOf(bundle: BundleDeal): String =
        bundle.deal.url.substringBefore('?').trimEnd('/').lowercase().ifBlank { bundle.deal.uiKey }

    /** Exact savings from real prices of every part, and big enough to matter. */
    fun isHighValue(bundle: BundleDeal): Boolean {
        if (!BundleComparison.hasRealSavings(bundle)) return false
        val savings = bundle.savingsSar ?: return false
        return savings >= HIGH_VALUE_SAVINGS_SAR || (bundle.savingsPercent ?: 0) >= HIGH_VALUE_SAVINGS_PERCENT
    }

    fun merge(
        current: BundleFeedSnapshot,
        fresh: List<BundleDeal>,
        seedQuery: String,
        nowMs: Long
    ): MergeResult {
        val byKey = LinkedHashMap<String, DiscoveredBundle>()
        current.bundles.forEach { byKey[it.key] = it }
        val newHighValue = mutableListOf<DiscoveredBundle>()
        for (bundle in fresh) {
            val key = keyOf(bundle)
            val existing = byKey[key]
            if (existing == null) {
                val added = DiscoveredBundle(bundle, seedQuery, firstSeenAt = nowMs, lastSeenAt = nowMs)
                byKey[key] = added
                if (isHighValue(bundle)) newHighValue += added
            } else {
                // Keep the newest listing but remember when it was first discovered. Part prices already
                // looked up stay valid while the bundle price is unchanged.
                val samePrice = existing.bundle.deal.breakdown.totalLandedSar == bundle.deal.breakdown.totalLandedSar
                val keepPricing = samePrice && existing.bundle.comparison != ComparisonStatus.NOT_CHECKED &&
                    bundle.comparison == ComparisonStatus.NOT_CHECKED
                val merged = if (keepPricing) {
                    existing.bundle.copy(deal = bundle.deal.copy(isSaved = bundle.deal.isSaved))
                } else {
                    bundle
                }
                byKey[key] = existing.copy(bundle = merged, seedQuery = seedQuery, lastSeenAt = nowMs)
            }
        }
        val kept = byKey.values
            .filter { nowMs - it.lastSeenAt <= MAX_AGE_MS }
            .sortedWith(feedOrder)
            .take(MAX_ITEMS)
        return MergeResult(current.copy(bundles = kept), newHighValue)
    }

    /** Replaces bundles whose parts were just priced; reports those that just became high-value. */
    fun applyPriced(current: BundleFeedSnapshot, priced: List<BundleDeal>): MergeResult {
        val byKey = priced.associateBy { keyOf(it) }
        val newHighValue = mutableListOf<DiscoveredBundle>()
        val updated = current.bundles.map { item ->
            val fresh = byKey[item.key] ?: return@map item
            val next = item.copy(bundle = fresh)
            if (isHighValue(fresh) && !isHighValue(item.bundle)) newHighValue += next
            next
        }.sortedWith(feedOrder)
        return MergeResult(current.copy(bundles = updated), newHighValue)
    }

    /** Exact real savings first, then lower-bound savings, then unpriced; newest and cheapest within each. */
    val feedOrder: Comparator<DiscoveredBundle> =
        compareBy<DiscoveredBundle> { rankOf(it.bundle) }
            .thenByDescending { it.bundle.savingsSar ?: 0.0 }
            .thenByDescending { it.lastSeenAt }
            .thenBy { it.bundle.deal.breakdown.totalLandedSar }

    private fun rankOf(b: BundleDeal): Int = when {
        b.comparison == ComparisonStatus.COMPLETE && (b.savingsSar ?: 0.0) > 0.0 -> 0
        b.comparison == ComparisonStatus.PARTIAL && (b.savingsSar ?: 0.0) > 0.0 -> 1
        b.comparison == ComparisonStatus.COMPLETE -> 3
        else -> 2
    }
}

/** Curated discovery queries covering maker kits, PC hardware, consoles and multi-packs. */
object BundleDiscovery {
    val SEED_QUERIES = listOf(
        "Raspberry Pi 5",
        "PS5",
        "gaming pc RTX",
        "Arduino",
        "Nintendo Switch 2",
        "Raspberry Pi 4",
        "Xbox Series X",
        "ESP32",
        "Raspberry Pi Pico",
        "PC build Ryzen",
        "Meta Quest 3",
        "SSD NVMe"
    )

    /** Next [count] seeds starting at [index], wrapping around; returns the seeds and the following index. */
    fun nextSeeds(index: Int, count: Int): Pair<List<String>, Int> {
        val size = SEED_QUERIES.size
        val start = ((index % size) + size) % size
        val seeds = (0 until count.coerceIn(1, size)).map { SEED_QUERIES[(start + it) % size] }
        return seeds to (start + seeds.size) % size
    }
}
