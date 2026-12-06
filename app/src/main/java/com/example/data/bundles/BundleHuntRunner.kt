package com.example.data.bundles

import com.example.data.repository.DealRepository
import com.example.domain.engine.BundleHunter
import com.example.domain.engine.BundleNoiseFilter
import com.example.domain.engine.DiscoverySeed
import com.example.domain.engine.InterestCategory
import com.example.domain.engine.InterestSeeds
import com.example.domain.model.ComparisonStatus
import com.example.domain.model.DealItem
import com.example.domain.model.SearchEvent
import kotlinx.coroutines.flow.merge

/**
 * Runs discovery: for each seed query, fetches kit/bundle listings across every enabled local and
 * international store in parallel, merges them into the shared feed after each seed so results appear
 * progressively, then prices the parts of a few new bundles from real store listings.
 */
class BundleHuntRunner(
    private val repository: DealRepository,
    private val store: BundleFeedStore,
    private val resolver: ComponentPriceResolver
) {
    data class Outcome(val ran: Boolean, val seeds: List<String>, val newHighValue: List<DiscoveredBundle>, val totalInFeed: Int)

    suspend fun hunt(
        seedCount: Int,
        onSeedStarted: (index: Int, total: Int, seed: String) -> Unit = { _, _, _ -> }
    ): Outcome {
        if (!store.tryStartHunt()) {
            return Outcome(ran = false, seeds = emptyList(), newHighValue = emptyList(), totalInFeed = store.feed.value.bundles.size)
        }
        try {
            val settings = repository.settingsRepository.getSettingsSync()
            val enabled = settings.interestCategories.mapNotNull { InterestCategory.fromName(it) }.toSet()
                .ifEmpty { InterestCategory.entries.toSet() }
            val allSeeds = BundleDiscovery.seeds(enabled.map { it.name }.toSet(), settings.customInterests.sorted())
            val (picked, nextIndex) = InterestSeeds.next(allSeeds, store.feed.value.nextSeedIndex, seedCount)
            store.update { it.copy(nextSeedIndex = nextIndex) }
            val seeds = picked.map { it.query }
            val newHighValue = mutableListOf<DiscoveredBundle>()
            picked.forEachIndexed { i, discovery ->
                val seed = discovery.query
                onSeedStarted(i, picked.size, seed)
                val isCustom = discovery.query in settings.customInterests
                val bundles = BundleHunter.rank(seed, collectDeals(discovery)).filter { b ->
                    val category = InterestCategory.classify(b.deal.title, seed)
                    // Only meaningful tech in the user's interest areas; their own interests always count
                    BundleNoiseFilter.isMeaningful(b.deal.title, b.deal.breakdown.totalLandedSar, category) &&
                        (isCustom || category == null || category in enabled)
                }
                var result: MergeResult? = null
                store.update { current ->
                    BundleFeedMerger.merge(current, bundles, seed, System.currentTimeMillis()).also { result = it }.snapshot
                }
                result?.let { newHighValue += it.newHighValue }

                // Price parts for a few still-unchecked bundles from this seed (real listings only)
                val toPrice = store.feed.value.bundles
                    .filter { it.seedQuery == seed && it.bundle.comparison == ComparisonStatus.NOT_CHECKED }
                    .sortedByDescending { it.firstSeenAt }
                    .take(PRICED_PER_SEED)
                    .map { it.bundle }
                if (toPrice.isNotEmpty()) {
                    val priced = toPrice.map { runCatching { resolver.resolve(it) }.getOrDefault(it) }
                    var pricedResult: MergeResult? = null
                    store.update { current ->
                        BundleFeedMerger.applyPriced(current, priced).also { pricedResult = it }.snapshot
                    }
                    pricedResult?.let { newHighValue += it.newHighValue }
                }
            }
            val finalFeed = store.update { it.copy(lastRefreshAt = System.currentTimeMillis()) }
            return Outcome(ran = true, seeds = seeds, newHighValue = newHighValue, totalInFeed = finalFeed.bundles.size)
        } finally {
            store.finishHunt()
        }
    }

    private suspend fun collectDeals(discovery: DiscoverySeed): List<DealItem> {
        val seed = discovery.query
        val collected = mutableListOf<DealItem>()
        merge(
            repository.searchFlow(rawQuery = seed, strictMode = true, allowAccessories = true),
            repository.searchFlow(
                rawQuery = discovery.fetchQuery,
                strictMode = false,
                allowAccessories = true,
                matchQuery = seed
            )
        ).collect { event ->
            if (event is SearchEvent.StoreDone) collected += event.deals
        }
        return collected.distinctBy { it.url.ifBlank { it.uiKey } }
    }

    private companion object {
        const val PRICED_PER_SEED = 2
    }
}
