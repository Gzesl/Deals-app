package com.example.data.bundles

import com.example.data.repository.DealRepository
import com.example.domain.engine.BundleHunter
import com.example.domain.model.DealItem
import com.example.domain.model.SearchEvent
import kotlinx.coroutines.flow.merge

/**
 * Runs discovery: for each seed query, fetches plain singles (for the base price) and kit/bundle
 * phrasing across every enabled local and international store in parallel, ranks bundles by savings
 * and merges them into the shared feed after each seed so results appear progressively.
 */
class BundleHuntRunner(
    private val repository: DealRepository,
    private val store: BundleFeedStore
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
            val (seeds, nextIndex) = BundleDiscovery.nextSeeds(store.feed.value.nextSeedIndex, seedCount)
            store.update { it.copy(nextSeedIndex = nextIndex) }
            val newHighValue = mutableListOf<DiscoveredBundle>()
            seeds.forEachIndexed { i, seed ->
                onSeedStarted(i, seeds.size, seed)
                val bundles = BundleHunter.rank(seed, collectDeals(seed))
                var result: MergeResult? = null
                store.update { current ->
                    BundleFeedMerger.merge(current, bundles, seed, System.currentTimeMillis()).also { result = it }.snapshot
                }
                result?.let { newHighValue += it.newHighValue }
            }
            val finalFeed = store.update { it.copy(lastRefreshAt = System.currentTimeMillis()) }
            return Outcome(ran = true, seeds = seeds, newHighValue = newHighValue, totalInFeed = finalFeed.bundles.size)
        } finally {
            store.finishHunt()
        }
    }

    private suspend fun collectDeals(seed: String): List<DealItem> {
        val collected = mutableListOf<DealItem>()
        merge(
            repository.searchFlow(rawQuery = seed, strictMode = true),
            repository.searchFlow(
                rawQuery = BundleHunter.bundleSearchQuery(seed),
                strictMode = false,
                allowAccessories = true,
                matchQuery = seed
            )
        ).collect { event ->
            if (event is SearchEvent.StoreDone) collected += event.deals
        }
        return collected.distinctBy { it.url.ifBlank { it.uiKey } }
    }
}
