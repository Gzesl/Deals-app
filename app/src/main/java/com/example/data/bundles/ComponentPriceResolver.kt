package com.example.data.bundles

import android.content.Context
import com.example.data.repository.DealRepository
import com.example.domain.engine.BundleComparison
import com.example.domain.engine.ComponentPricePicker
import com.example.domain.model.BundleComponent
import com.example.domain.model.BundleDeal
import com.example.domain.model.ComponentPriceStatus
import com.example.domain.model.DealItem
import com.example.domain.model.SearchEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Looks up a real store price for each part of a bundle (CPU, GPU, RAM, SSD, board, PSU, ...) across
 * all enabled local and international stores, with the same landed-cost rules as normal search.
 * Results are cached so the feed, the details sheet and the background hunter share lookups.
 */
class ComponentPriceResolver(
    private val repository: DealRepository,
    private val cacheFile: File
) {
    @Serializable
    private data class CachedPrice(
        val found: Boolean,
        val priceSar: Double? = null,
        val storeAr: String? = null,
        val title: String? = null,
        val url: String? = null,
        val at: Long
    )

    @Serializable
    private data class CacheFile(val entries: Map<String, CachedPrice> = emptyMap())

    private val json = Json { ignoreUnknownKeys = true }
    private val cacheLock = Mutex()
    private var cache: MutableMap<String, CachedPrice>? = null

    /** Prices every priceable part of [bundle] and recomputes the comparison. [force] skips the cache. */
    suspend fun resolve(bundle: BundleDeal, force: Boolean = false): BundleDeal = coroutineScope {
        val bundlePrice = bundle.deal.breakdown.totalLandedSar
        val gate = Semaphore(PARALLEL_PARTS)
        val priced = bundle.components.map { component ->
            async {
                if (component.status == ComponentPriceStatus.UNSPECIFIED || component.searchQuery.isBlank()) {
                    component.copy(status = ComponentPriceStatus.UNSPECIFIED)
                } else {
                    gate.withPermit { priceOf(component, bundlePrice, force) }
                }
            }
        }.awaitAll()
        BundleComparison.apply(bundle, priced, System.currentTimeMillis())
    }

    private suspend fun priceOf(component: BundleComponent, bundlePrice: Double, force: Boolean): BundleComponent {
        val key = "${component.role}|${component.searchQuery.lowercase()}"
        val now = System.currentTimeMillis()
        if (!force) {
            cached(key)?.let { c ->
                val maxAge = if (c.found) FOUND_TTL_MS else NOT_FOUND_TTL_MS
                val stillFits = !c.found || (c.priceSar ?: 0.0) <= bundlePrice * 1.2 / component.quantity.coerceAtLeast(1)
                if (now - c.at <= maxAge && stillFits) return component.withCached(c)
            }
        }
        val candidates = mutableListOf<DealItem>()
        val completed = withTimeoutOrNull(PART_TIMEOUT_MS) { search(component, candidates) } != null
        val best: DealItem? = ComponentPricePicker.pick(component, candidates, bundlePrice)
        val entry = if (best != null) {
            CachedPrice(true, best.breakdown.totalLandedSar, best.storeNameAr, best.title, best.url, now)
        } else {
            CachedPrice(found = false, at = now)
        }
        // A timed-out search with no match is not proof the part is unavailable, so it is not cached
        if (completed || best != null) store(key, entry)
        return component.withCached(entry)
    }

    private fun BundleComponent.withCached(c: CachedPrice) =
        if (c.found) {
            copy(
                status = ComponentPriceStatus.FOUND,
                priceSar = c.priceSar,
                sourceStoreAr = c.storeAr,
                sourceTitle = c.title,
                sourceUrl = c.url
            )
        } else {
            copy(status = ComponentPriceStatus.NOT_FOUND, priceSar = null, sourceStoreAr = null, sourceTitle = null, sourceUrl = null)
        }

    private suspend fun search(component: BundleComponent, deals: MutableList<DealItem>) {
        repository.searchFlow(
            rawQuery = component.searchQuery,
            strictMode = false,
            allowAccessories = component.role.isAccessory,
            perStoreTimeoutMs = STORE_TIMEOUT_MS
        ).collect { event -> if (event is SearchEvent.StoreDone) deals += event.deals }
    }

    private suspend fun cached(key: String): CachedPrice? = cacheLock.withLock { loadLocked()[key] }

    private suspend fun store(key: String, entry: CachedPrice) = cacheLock.withLock {
        val map = loadLocked()
        map[key] = entry
        val now = System.currentTimeMillis()
        map.entries.removeAll { now - it.value.at > FOUND_TTL_MS }
        withContext(Dispatchers.IO) {
            runCatching { cacheFile.writeText(json.encodeToString(CacheFile.serializer(), CacheFile(map.toMap()))) }
        }
    }

    private suspend fun loadLocked(): MutableMap<String, CachedPrice> {
        cache?.let { return it }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                if (cacheFile.exists()) json.decodeFromString(CacheFile.serializer(), cacheFile.readText()).entries else emptyMap()
            }.getOrDefault(emptyMap())
        }
        return loaded.toMutableMap().also { cache = it }
    }

    companion object {
        private const val PARALLEL_PARTS = 3
        private const val PART_TIMEOUT_MS = 30_000L
        private const val STORE_TIMEOUT_MS = 12_000L
        private const val FOUND_TTL_MS = 24L * 60L * 60L * 1000L
        private const val NOT_FOUND_TTL_MS = 6L * 60L * 60L * 1000L

        fun create(context: Context, repository: DealRepository) =
            ComponentPriceResolver(repository, File(context.applicationContext.filesDir, "component_prices.json"))
    }
}
