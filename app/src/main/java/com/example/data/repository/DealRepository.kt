package com.example.data.repository

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.PriceObservationEntity
import com.example.data.local.SavedDealEntity
import com.example.data.local.StoreEntity
import com.example.data.local.WatchEntity
import com.example.data.prefs.AppSettings
import com.example.data.prefs.SettingsRepository
import com.example.data.remote.StoreFetchResult
import com.example.data.remote.StoreScraperService
import com.example.data.remote.WebViewFetcher
import com.example.domain.engine.CurrencyEngine
import com.example.domain.engine.PriceHistoryAnalyzer
import com.example.domain.engine.QueryAndFilterEngine
import com.example.domain.model.DealItem
import com.example.domain.model.StoreScanStatus
import com.example.domain.engine.SpecExtractor
import com.example.domain.model.SearchEvent
import com.example.domain.model.StoreScanOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class DealRadarBackup(
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val stores: List<StoreEntity>,
    val watches: List<WatchEntity>,
    val savedDeals: List<SavedDealEntity>,
    val settings: AppSettings
)

data class SearchExecutionReport(
    val deals: List<DealItem>,
    val storeStatuses: List<StoreScanStatus>,
    val storesScanned: Int,
    val storesWithErrors: Int,
    val webViewFallbackUsedCount: Int,
    val effectiveMaxPriceSar: Double?
)

class DealRepository(context: Context) {
    companion object {
        const val PER_STORE_TIMEOUT_MS = 18_000L
        private const val NINETY_DAYS_MS = 90L * 24L * 60L * 60L * 1000L
    }

    private val appContext = context.applicationContext
    private val db = AppDatabase.getInstance(appContext)
    private val storeDao = db.storeDao()
    private val watchDao = db.watchDao()
    private val priceHistoryDao = db.priceHistoryDao()
    private val savedDealDao = db.savedDealDao()
    private val currencyCacheDao = db.currencyCacheDao()

    val settingsRepository = SettingsRepository(appContext)
    private val okHttpClient = StoreScraperService.defaultOkHttpClient()
    private val webViewFetcher = WebViewFetcher(appContext)
    private val scraperService = StoreScraperService(webViewFetcher, okHttpClient)
    val currencyEngine = CurrencyEngine(okHttpClient, currencyCacheDao)

    private val backupJson = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    val storesFlow: Flow<List<StoreEntity>> = storeDao.observeAllStores()
    val watchesFlow: Flow<List<WatchEntity>> = watchDao.observeAllWatches()
    val savedDealsFlow: Flow<List<SavedDealEntity>> = savedDealDao.observeSavedDeals()
    val savedDealIdsFlow: Flow<List<String>> = savedDealDao.observeSavedDealIds()
    val settingsFlow: Flow<AppSettings> = settingsRepository.settingsFlow

    fun buildLiveSearchUrl(store: StoreEntity, rawQuery: String): String {
        val parsed = QueryAndFilterEngine.parseQuery(rawQuery)
        val effectiveQuery = parsed.cleanQuery.ifBlank { rawQuery.trim() }
        return scraperService.buildTargetUrl(store, effectiveQuery)
    }

    /**
     * Progressive search: every enabled store is fetched concurrently and emits a [SearchEvent.StoreDone]
     * the moment it answers (or hits its own timeout), so results stream onto the screen immediately.
     */
    fun searchFlow(
        rawQuery: String,
        strictMode: Boolean,
        explicitMaxPriceSar: Double? = null,
        watchId: Long? = null,
        allowAccessories: Boolean = false,
        storeFilter: (StoreEntity) -> Boolean = { true },
        perStoreTimeoutMs: Long = PER_STORE_TIMEOUT_MS,
        /** Text listings must match; defaults to the fetched query (bundle hunting fetches "x kit" but matches "x"). */
        matchQuery: String? = null
    ): Flow<SearchEvent> = channelFlow {
        val startedAt = System.currentTimeMillis()
        val parsed = QueryAndFilterEngine.parseQuery(rawQuery)
        val effectiveQuery = parsed.cleanQuery.ifBlank { rawQuery.trim() }
        val matchingQuery = matchQuery?.let { m ->
            QueryAndFilterEngine.parseQuery(m).cleanQuery.ifBlank { m.trim() }
        } ?: effectiveQuery
        val effectiveMaxPrice = explicitMaxPriceSar ?: parsed.maxPriceSar
        val settings = settingsRepository.getSettingsSync()
        val stores = storeDao.getEnabledStoresSync().filter(storeFilter)
        val savedIds = savedDealDao.getAllSavedSync().map { it.id }.toSet()
        val ninetyDaysAgo = startedAt - NINETY_DAYS_MS
        priceHistoryDao.pruneOlderThan(ninetyDaysAgo)

        // Warm FX rates once (cached 12h) so per-store processing never waits on the network for it
        stores.map { it.currencyCode }.distinct().forEach { currencyEngine.getRateToSar(it) }

        val errorCount = AtomicInteger(0)
        stores.map { store ->
            launch {
                val storeStart = System.currentTimeMillis()
                val fetched = withTimeoutOrNull(perStoreTimeoutMs) {
                    try {
                        scraperService.fetchStoreListings(store, effectiveQuery)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        StoreFetchResult(
                            storeId = store.id,
                            liveSearchUrl = scraperService.buildTargetUrl(store, effectiveQuery),
                            listings = emptyList(),
                            errorMessage = e.localizedMessage ?: "خطأ غير متوقع"
                        )
                    }
                }
                val timedOut = fetched == null
                val result = fetched ?: StoreFetchResult(
                    storeId = store.id,
                    liveSearchUrl = scraperService.buildTargetUrl(store, effectiveQuery),
                    listings = emptyList(),
                    errorMessage = "انتهت مهلة المتجر (${perStoreTimeoutMs / 1000} ث)"
                )
                val processed = processStoreResult(
                    store = store,
                    fetchResult = result,
                    effectiveQuery = matchingQuery,
                    strictMode = strictMode,
                    effectiveMaxPrice = effectiveMaxPrice,
                    settings = settings,
                    savedIds = savedIds,
                    watchId = watchId,
                    allowAccessories = allowAccessories,
                    nowMs = startedAt
                )
                if (processed.status.outcome == StoreScanOutcome.FAILED) errorCount.incrementAndGet()
                send(
                    SearchEvent.StoreDone(
                        status = processed.status.copy(
                            elapsedMs = System.currentTimeMillis() - storeStart,
                            timedOut = timedOut
                        ),
                        deals = processed.deals
                    )
                )
            }
        }.joinAll()

        send(
            SearchEvent.Finished(
                storesScanned = stores.size,
                storesWithErrors = errorCount.get(),
                elapsedMs = System.currentTimeMillis() - startedAt
            )
        )
    }.flowOn(Dispatchers.IO)

    /** Collects the whole progressive search (used by the background watch worker). */
    suspend fun searchDeals(
        rawQuery: String,
        strictMode: Boolean,
        explicitMaxPriceSar: Double? = null,
        watchId: Long? = null
    ): SearchExecutionReport {
        val deals = mutableListOf<DealItem>()
        val statuses = mutableListOf<StoreScanStatus>()
        var finished: SearchEvent.Finished? = null
        searchFlow(rawQuery, strictMode, explicitMaxPriceSar, watchId).collect { event ->
            when (event) {
                is SearchEvent.StoreDone -> {
                    deals += event.deals
                    statuses += event.status
                }
                is SearchEvent.Finished -> finished = event
            }
        }
        val parsed = QueryAndFilterEngine.parseQuery(rawQuery)
        return SearchExecutionReport(
            deals = QueryAndFilterEngine.filterSuspiciousLowPrices(deals).sortedBy { it.breakdown.totalLandedSar },
            storeStatuses = statuses,
            storesScanned = finished?.storesScanned ?: statuses.size,
            storesWithErrors = finished?.storesWithErrors ?: statuses.count { it.outcome == StoreScanOutcome.FAILED },
            webViewFallbackUsedCount = statuses.count { it.usedWebViewFallback },
            effectiveMaxPriceSar = explicitMaxPriceSar ?: parsed.maxPriceSar
        )
    }

    private data class ProcessedStore(val status: StoreScanStatus, val deals: List<DealItem>)

    private suspend fun processStoreResult(
        store: StoreEntity,
        fetchResult: StoreFetchResult,
        effectiveQuery: String,
        strictMode: Boolean,
        effectiveMaxPrice: Double?,
        settings: AppSettings,
        savedIds: Set<String>,
        watchId: Long?,
        allowAccessories: Boolean,
        nowMs: Long
    ): ProcessedStore {
        val ninetyDaysAgo = nowMs - NINETY_DAYS_MS
        val deals = mutableListOf<DealItem>()
        val observations = mutableListOf<PriceObservationEntity>()
        var implausible = 0
        val rateToSar = currencyEngine.getRateToSar(store.currencyCode)

        for ((index, raw) in fetchResult.listings.withIndex()) {
            if (!store.isDirectProductUrl && effectiveQuery.isNotBlank()) {
                val matches = QueryAndFilterEngine.matchesListing(
                    rawQuery = effectiveQuery,
                    listingTitle = raw.title,
                    strictMode = strictMode,
                    mutedWords = settings.mutedWords,
                    allowAccessories = allowAccessories
                )
                if (!matches) continue
            }

            val isAliExpress = store.id == "aliexpress" || store.domain.contains("aliexpress", ignoreCase = true)
            val isTrusted = !isAliExpress || QueryAndFilterEngine.isAliExpressListingTrusted(
                sellerBadge = raw.sellerBadge,
                sellerRating = raw.sellerRating,
                sellerOrders = raw.sellerOrders,
                minRating = settings.aliExpressMinRating,
                minOrders = settings.aliExpressMinOrders
            )

            val listingRate = if (raw.currencyCode.equals(store.currencyCode, ignoreCase = true)) {
                rateToSar
            } else {
                currencyEngine.getRateToSar(raw.currencyCode)
            }
            val breakdown = currencyEngine.calculateLandedCost(
                itemPriceOriginal = raw.priceOriginal,
                rateToSar = listingRate,
                store = store,
                customsRatePercent = settings.customsRatePercent
            )

            // Reject misread prices (installments, cashback, points, delivery fees) far below what this product costs
            if (!QueryAndFilterEngine.isPricePlausible(raw.title, breakdown.itemPriceSar)) {
                implausible++
                continue
            }
            if (effectiveMaxPrice != null && breakdown.totalLandedSar > effectiveMaxPrice) continue

            val wasPriceSar = raw.wasPriceOriginal
                ?.takeIf { it > raw.priceOriginal }
                ?.let { origWas ->
                    currencyEngine.calculateLandedCost(
                        itemPriceOriginal = origWas,
                        rateToSar = listingRate,
                        store = store,
                        customsRatePercent = settings.customsRatePercent
                    ).totalLandedSar
                }

            val productKey = PriceHistoryAnalyzer.canonicalProductKey(store.id, raw.title)
            val history90d = priceHistoryDao.getObservationsForProduct(productKey, ninetyDaysAgo)
            val analysis = PriceHistoryAnalyzer.analyze(
                currentLandedSar = breakdown.totalLandedSar,
                wasPriceSar = wasPriceSar,
                history90d = history90d,
                nowMs = nowMs
            )

            observations += PriceObservationEntity(
                productKey = productKey,
                watchId = watchId,
                storeId = store.id,
                title = raw.title,
                landedPriceSar = breakdown.totalLandedSar,
                originalPrice = raw.priceOriginal,
                originalCurrency = raw.currencyCode,
                wasPriceSar = wasPriceSar,
                observedAt = nowMs
            )

            deals += DealItem(
                id = productKey,
                uiKey = "${productKey}_${raw.url.hashCode()}_${store.id}_$index",
                title = raw.title,
                storeId = store.id,
                storeNameAr = store.nameAr,
                url = raw.url,
                liveSearchUrl = fetchResult.liveSearchUrl,
                imageUrl = raw.imageUrl,
                isDomestic = store.isDomestic,
                originalPrice = raw.priceOriginal,
                originalCurrency = raw.currencyCode,
                wasPriceOriginal = raw.wasPriceOriginal,
                wasPriceSar = wasPriceSar,
                breakdown = breakdown,
                discountPercent = analysis.discountPercent,
                badge = analysis.badge,
                category = QueryAndFilterEngine.inferCategory(raw.title),
                sellerBadge = raw.sellerBadge,
                sellerRating = raw.sellerRating,
                sellerOrders = raw.sellerOrders,
                isAliExpressTrusted = isTrusted,
                isSaved = productKey in savedIds,
                median90dSar = analysis.median90dSar,
                min90dSar = analysis.min90dSar,
                productKey = productKey,
                specs = SpecExtractor.extract(raw.title)
            )
        }

        if (observations.isNotEmpty()) priceHistoryDao.insertObservations(observations)

        val outcome = when {
            deals.isNotEmpty() -> StoreScanOutcome.FOUND_MATCHES
            fetchResult.listings.isEmpty() && fetchResult.errorMessage != null -> StoreScanOutcome.FAILED
            else -> StoreScanOutcome.ZERO_MATCHES
        }
        return ProcessedStore(
            status = StoreScanStatus(
                storeId = store.id,
                storeNameAr = store.nameAr,
                domain = store.domain,
                liveSearchUrl = fetchResult.liveSearchUrl,
                outcome = outcome,
                matchedCount = deals.size,
                rawExtractedCount = fetchResult.listings.size,
                usedWebViewFallback = fetchResult.usedWebViewFallback,
                errorMessage = fetchResult.errorMessage,
                implausiblePriceCount = implausible
            ),
            deals = deals
        )
    }

    suspend fun enabledStoreCount(): Int = storeDao.getEnabledStoresSync().size

    fun observePriceHistoryForProduct(productKey: String): Flow<List<PriceObservationEntity>> =
        priceHistoryDao.observeObservationsForProduct(productKey, System.currentTimeMillis() - NINETY_DAYS_MS)

    /** Creates a price watch for a specific deal: alerts on any drop below today's landed price. */
    suspend fun watchDeal(deal: DealItem): Long {
        val query = deal.title
            .split(Regex("""\s+"""))
            .take(8)
            .joinToString(" ")
        return watchDao.insertWatch(
            WatchEntity(
                query = query,
                targetPriceSar = (deal.breakdown.totalLandedSar - 1.0).coerceAtLeast(1.0),
                strictMode = false
            )
        )
    }

    suspend fun toggleSaveDeal(deal: DealItem): Boolean {
        val currentlySaved = savedDealDao.isSaved(deal.id)
        if (currentlySaved) {
            savedDealDao.deleteSavedDeal(deal.id)
            return false
        } else {
            savedDealDao.insertSavedDeal(
                SavedDealEntity(
                    id = deal.id,
                    title = deal.title,
                    storeId = deal.storeId,
                    storeNameAr = deal.storeNameAr,
                    url = deal.url,
                    imageUrl = deal.imageUrl,
                    landedPriceSar = deal.breakdown.totalLandedSar,
                    itemPriceSar = deal.breakdown.itemPriceSar,
                    shippingSar = deal.breakdown.shippingSar,
                    customsSar = deal.breakdown.customsSar,
                    vatSar = deal.breakdown.vatSar,
                    wasPriceSar = deal.wasPriceSar,
                    discountPercent = deal.discountPercent,
                    badgeType = deal.badge.name,
                    isDomestic = deal.isDomestic
                )
            )
            return true
        }
    }

    suspend fun deleteSavedDeal(dealId: String) {
        savedDealDao.deleteSavedDeal(dealId)
    }

    suspend fun upsertWatch(watch: WatchEntity): Long = watchDao.insertWatch(watch)

    suspend fun deleteWatch(watchId: Long) = watchDao.deleteWatchById(watchId)

    suspend fun getEnabledWatchesSync(): List<WatchEntity> = watchDao.getEnabledWatchesSync()

    suspend fun updateWatchLastChecked(watchId: Long, checkedAt: Long) =
        watchDao.updateLastChecked(watchId, checkedAt)

    suspend fun updateWatchLastNotified(watchId: Long, priceSar: Double, checkedAt: Long) =
        watchDao.updateLastNotified(watchId, priceSar, checkedAt)

    fun observePriceHistoryForWatch(watchId: Long): Flow<List<PriceObservationEntity>> {
        val ninetyDaysAgo = System.currentTimeMillis() - 90L * 24L * 60L * 60L * 1000L
        return priceHistoryDao.observeObservationsForWatch(watchId, ninetyDaysAgo)
    }

    suspend fun setStoreEnabled(storeId: String, enabled: Boolean) =
        storeDao.setStoreEnabled(storeId, enabled)

    suspend fun updateStoreShipping(storeId: String, shippingFee: Double, threshold: Double?) =
        storeDao.updateShippingRules(storeId, shippingFee, threshold)

    suspend fun testStore(store: StoreEntity): String {
        val status = scraperService.testStore(store)
        storeDao.updateTestResult(store.id, status, System.currentTimeMillis())
        return status
    }

    suspend fun addCustomStoreOrUrl(
        nameAr: String,
        urlInput: String,
        currencyCode: String,
        isDomestic: Boolean,
        shippingFee: Double
    ) {
        val rawTrimmed = urlInput.trim()
        val trimmedUrl = if (rawTrimmed.startsWith("http://") || rawTrimmed.startsWith("https://")) {
            rawTrimmed
        } else {
            "https://$rawTrimmed"
        }
        val isDirect = !trimmedUrl.contains("{q}")
        val domain = Regex("""https?://([^/]+)""").find(trimmedUrl)?.groupValues?.get(1) ?: "custom"
        val store = StoreEntity(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            nameAr = nameAr.trim(),
            nameEn = nameAr.trim(),
            domain = domain,
            searchUrlTemplate = trimmedUrl,
            currencyCode = currencyCode.uppercase(),
            isDomestic = isDomestic,
            isEnabled = true,
            shippingFeeOriginal = shippingFee,
            freeShippingThresholdOriginal = null,
            isCustom = true,
            isDirectProductUrl = isDirect
        )
        storeDao.upsertStore(store)
    }

    suspend fun deleteCustomStore(storeId: String) = storeDao.deleteCustomStore(storeId)

    suspend fun exportBackupJson(): String {
        val backup = DealRadarBackup(
            stores = storeDao.getAllStoresSync(),
            watches = watchDao.getAllWatchesSync(),
            savedDeals = savedDealDao.getAllSavedSync(),
            settings = settingsRepository.getSettingsSync()
        )
        return backupJson.encodeToString(backup)
    }

    suspend fun importBackupJson(rawJson: String): Result<Int> {
        return try {
            val backup = backupJson.decodeFromString<DealRadarBackup>(rawJson)
            if (backup.stores.isNotEmpty()) storeDao.upsertAll(backup.stores)
            if (backup.watches.isNotEmpty()) watchDao.upsertAll(backup.watches)
            if (backup.savedDeals.isNotEmpty()) savedDealDao.upsertAll(backup.savedDeals)
            settingsRepository.restoreFromBackup(backup.settings)
            Result.success(backup.watches.size + backup.savedDeals.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
