package com.example.data.bundles

import com.example.domain.engine.BundleComparison
import com.example.domain.engine.BundleNoiseFilter
import com.example.domain.engine.DiscoverySeed
import com.example.domain.engine.InterestCategory
import com.example.domain.engine.InterestSeeds
import com.example.domain.engine.ListingDedup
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

    /** Interest area for the category chips (from the title, else from the discovery query). */
    val category: InterestCategory? get() = InterestCategory.classify(bundle.deal.title, seedQuery)
}

@Serializable
data class BundleFeedSnapshot(
    val bundles: List<DiscoveredBundle> = emptyList(),
    val lastRefreshAt: Long = 0L,
    /** Rotating position in the interest seed list so every run covers new ground. */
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
        val kept = dedupe(
            byKey.values.filter { nowMs - it.lastSeenAt <= MAX_AGE_MS && !BundleNoiseFilter.isFiller(it.bundle.deal.title) }
        )
            .sortedWith(feedOrder)
            .take(MAX_ITEMS)
        val keptKeys = kept.map { it.key }.toSet()
        return MergeResult(current.copy(bundles = kept), newHighValue.filter { it.key in keptKeys })
    }

    /** Same product in several storefronts or stores → keep only the best landed cost. */
    fun dedupe(items: List<DiscoveredBundle>): List<DiscoveredBundle> {
        val groups = items.groupBy { productKeyOf(it.bundle) }
        return groups.values.map { group ->
            val cheapest = group.minBy { it.bundle.deal.breakdown.totalLandedSar }
            val priced = group.firstOrNull { it.bundle.comparison != ComparisonStatus.NOT_CHECKED && it !== cheapest }
            val merged = if (cheapest.bundle.comparison == ComparisonStatus.NOT_CHECKED && priced != null &&
                priced.bundle.components.size == cheapest.bundle.components.size
            ) {
                // Identical parts were already priced from another storefront's copy: reuse them
                cheapest.copy(bundle = BundleComparison.apply(cheapest.bundle, priced.bundle.components, priced.bundle.checkedAt))
            } else {
                cheapest
            }
            merged.copy(firstSeenAt = group.minOf { it.firstSeenAt }, lastSeenAt = group.maxOf { it.lastSeenAt })
        }
    }

    fun productKeyOf(bundle: BundleDeal): String = ListingDedup.productKey(bundle.deal.title) + "#" + bundle.packCount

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

/** Rotation over the curated interest queries plus the user's own interests. */
object BundleDiscovery {
    fun seeds(enabledCategoryNames: Set<String>, customInterests: List<String>): List<DiscoverySeed> =
        InterestSeeds.build(
            enabledCategoryNames.mapNotNull { InterestCategory.fromName(it) }.toSet(),
            customInterests
        )
}
