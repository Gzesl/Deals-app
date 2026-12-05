package com.example.data.repository

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.PriceObservationEntity
import com.example.data.local.SavedDealEntity
import com.example.data.local.StoreEntity
import com.example.data.local.WatchEntity
import com.example.data.prefs.AppSettings
import com.example.data.prefs.SecretKeyStore
import com.example.data.prefs.SettingsRepository
import com.example.data.remote.GeminiDealScorer
import com.example.data.remote.StoreFetchResult
import com.example.data.remote.StoreScraperService
import com.example.data.remote.WebViewFetcher
import com.example.domain.engine.CurrencyEngine
import com.example.domain.engine.PriceHistoryAnalyzer
import com.example.domain.engine.QueryAndFilterEngine
import com.example.domain.model.DealItem
import com.example.domain.model.StoreScanOutcome
import com.example.domain.model.StoreScanStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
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
    private val appContext = context.applicationContext
    private val db = AppDatabase.getInstance(appContext)
    private val storeDao = db.storeDao()
    private val watchDao = db.watchDao()
    private val priceHistoryDao = db.priceHistoryDao()
    private val savedDealDao = db.savedDealDao()
    private val currencyCacheDao = db.currencyCacheDao()

    val settingsRepository = SettingsRepository(appContext)
    val secretKeyStore = SecretKeyStore(appContext)
    private val okHttpClient = StoreScraperService.defaultOkHttpClient()
    private val webViewFetcher = WebViewFetcher(appContext)
    private val scraperService = StoreScraperService(webViewFetcher, okHttpClient)
    val currencyEngine = CurrencyEngine(okHttpClient, currencyCacheDao)
    private val geminiScorer = GeminiDealScorer(secretKeyStore, okHttpClient)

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

    suspend fun searchDeals(
        rawQuery: String,
        strictMode: Boolean,
        explicitMaxPriceSar: Double? = null,
        watchId: Long? = null
    ): SearchExecutionReport = coroutineScope {
        val parsed = QueryAndFilterEngine.parseQuery(rawQuery)
        val effectiveQuery = parsed.cleanQuery.ifBlank { rawQuery.trim() }
        val effectiveMaxPrice = explicitMaxPriceSar ?: parsed.maxPriceSar

        val settings = settingsRepository.getSettingsSync()
        val enabledStores = storeDao.getEnabledStoresSync()
        val savedIds = savedDealDao.getAllSavedSync().map { it.id }.toSet()
        val nowMs = System.currentTimeMillis()
        val ninetyDaysAgo = nowMs - 90L * 24L * 60L * 60L * 1000L

        priceHistoryDao.pruneOlderThan(ninetyDaysAgo)

        val fetchResults = enabledStores.map { store ->
            async {
                val result = try {
                    scraperService.fetchStoreListings(store, effectiveQuery)
                } catch (e: Throwable) {
                    StoreFetchResult(
                        storeId = store.id,
                        liveSearchUrl = scraperService.buildTargetUrl(store, effectiveQuery),
                        listings = emptyList(),
                        errorMessage = e.localizedMessage ?: "خطأ غير متوقع"
                    )
                }
                store to result
            }
        }.awaitAll()

        val allProcessedDeals = mutableListOf<DealItem>()
        val storeStatuses = mutableListOf<StoreScanStatus>()
        val newObservations = mutableListOf<PriceObservationEntity>()
        var errorCount = 0
        var webViewCount = 0
        var itemCounter = 0

        for ((store, fetchResult) in fetchResults) {
            if (fetchResult.usedWebViewFallback) webViewCount++
            var matchedForStore = 0
            var implausibleForStore = 0

            for (raw in fetchResult.listings) {
                if (!store.isDirectProductUrl && effectiveQuery.isNotBlank()) {
                    val matches = QueryAndFilterEngine.matchesListing(
                        rawQuery = effectiveQuery,
                        listingTitle = raw.title,
                        strictMode = strictMode,
                        mutedWords = settings.mutedWords
                    )
                    if (!matches) continue
                }

                val isAliExpress = store.id == "aliexpress" || store.domain.contains("aliexpress", ignoreCase = true)
                val isTrusted = if (isAliExpress) {
                    QueryAndFilterEngine.isAliExpressListingTrusted(
                        sellerBadge = raw.sellerBadge,
                        sellerRating = raw.sellerRating,
                        sellerOrders = raw.sellerOrders,
                        minRating = settings.aliExpressMinRating,
                        minOrders = settings.aliExpressMinOrders
                    )
                } else {
                    true
                }

                val rateToSar = currencyEngine.getRateToSar(raw.currencyCode)
                val breakdown = currencyEngine.calculateLandedCost(
                    itemPriceOriginal = raw.priceOriginal,
                    rateToSar = rateToSar,
                    store = store,
                    customsRatePercent = settings.customsRatePercent
                )

                // Reject misread prices (installments, cashback, points, delivery fees) far below what this product costs
                if (!QueryAndFilterEngine.isPricePlausible(raw.title, breakdown.itemPriceSar)) {
                    implausibleForStore++
                    continue
                }

                if (effectiveMaxPrice != null && breakdown.totalLandedSar > effectiveMaxPrice) {
                    continue
                }

                val wasPriceSar = raw.wasPriceOriginal
                    ?.takeIf { it > raw.priceOriginal }
                    ?.let { origWas ->
                        currencyEngine.calculateLandedCost(
                            itemPriceOriginal = origWas,
                            rateToSar = rateToSar,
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

                newObservations += PriceObservationEntity(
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

                matchedForStore++
                itemCounter++
                val uniqueUiKey = "${productKey}_${raw.url.hashCode()}_$itemCounter"

                allProcessedDeals += DealItem(
                    id = productKey,
                    uiKey = uniqueUiKey,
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
                    min90dSar = analysis.min90dSar
                )
            }

            val outcome = when {
                matchedForStore > 0 -> StoreScanOutcome.FOUND_MATCHES
                fetchResult.listings.isEmpty() && fetchResult.errorMessage != null -> {
                    errorCount++
                    StoreScanOutcome.FAILED
                }
                else -> StoreScanOutcome.ZERO_MATCHES
            }

            storeStatuses += StoreScanStatus(
                storeId = store.id,
                storeNameAr = store.nameAr,
                domain = store.domain,
                liveSearchUrl = fetchResult.liveSearchUrl,
                outcome = outcome,
                matchedCount = matchedForStore,
                rawExtractedCount = fetchResult.listings.size,
                usedWebViewFallback = fetchResult.usedWebViewFallback,
                errorMessage = fetchResult.errorMessage,
                implausiblePriceCount = implausibleForStore
            )
        }

        if (newObservations.isNotEmpty()) {
            priceHistoryDao.insertObservations(newObservations)
        }

        // Hide suspicious listings (< 55% of other stores' median, or a wild outlier within this search),
        // and sort flat by lowest Landed SAR across ALL stores
        val safeDeals = QueryAndFilterEngine.filterSuspiciousLowPrices(allProcessedDeals)
            .sortedBy { it.breakdown.totalLandedSar }

        SearchExecutionReport(
            deals = safeDeals,
            storeStatuses = storeStatuses,
            storesScanned = enabledStores.size,
            storesWithErrors = errorCount,
            webViewFallbackUsedCount = webViewCount,
            effectiveMaxPriceSar = effectiveMaxPrice
        )
    }

    suspend fun scoreDealWithAi(deal: DealItem): DealItem {
        val result = geminiScorer.scoreDeal(deal) ?: return deal
        return deal.copy(
            aiScore = result.score,
            aiVerdictAr = result.verdict_ar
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
                    isDomestic = deal.isDomestic,
                    aiScore = deal.aiScore,
                    aiVerdictAr = deal.aiVerdictAr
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
