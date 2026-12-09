package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.DealRadarApp
import com.example.data.local.PriceObservationEntity
import com.example.data.local.SavedDealEntity
import com.example.data.local.StoreEntity
import com.example.data.local.WatchEntity
import com.example.data.prefs.AppSettings
import com.example.data.update.ApkInstaller
import com.example.data.update.AppUpdateInfo
import com.example.data.update.UpdateCheckResult
import com.example.data.update.UpdateChecker
import com.example.domain.engine.BundleComparison
import com.example.domain.engine.BundleHunter
import com.example.domain.engine.BundleNoiseFilter
import com.example.domain.engine.InterestCategory
import com.example.domain.engine.ListingDedup
import com.example.domain.engine.QueryAndFilterEngine
import com.example.domain.model.BundleDeal
import com.example.domain.model.DealBadgeType
import com.example.domain.model.DealCategory
import com.example.domain.model.DealItem
import com.example.domain.model.SearchEvent
import com.example.domain.model.StoreScanOutcome
import com.example.domain.model.StoreScanStatus
import com.example.ui.components.formatSar
import com.example.data.bundles.BundleFeedSnapshot
import com.example.data.bundles.BundleFeedStore
import com.example.data.bundles.BundleFeedMerger
import com.example.data.bundles.BundleHuntRunner
import com.example.data.bundles.ComponentPriceResolver
import com.example.data.bundles.DiscoveredBundle
import com.example.domain.model.BundleKind
import com.example.domain.model.ComparisonStatus
import com.example.domain.model.ComponentPriceStatus
import com.example.worker.BundleHuntWorker
import com.example.worker.DealCheckWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class StoreOriginFilter(val labelAr: String) {
    ALL("الكل"),
    DOMESTIC("محلي"),
    INTERNATIONAL("دولي")
}

enum class BadgeFilter(val labelAr: String) {
    ALL("كل العروض"),
    GENUINE_ONLY("تخفيض حقيقي"),
    ALL_TIME_LOW_ONLY("أدنى سعر")
}

enum class DealSort(val labelAr: String) {
    PRICE("الأرخص"),
    DISCOUNT("أعلى خصم"),
    DOMESTIC_FIRST("المحلي أولاً")
}

data class DealsFeedState(
    val queryInput: String = "",
    val strictMode: Boolean = true,
    val maxPriceInput: String = "",
    val selectedCategory: DealCategory = DealCategory.ALL,
    val originFilter: StoreOriginFilter = StoreOriginFilter.ALL,
    val badgeFilter: BadgeFilter = BadgeFilter.ALL,
    val sort: DealSort = DealSort.PRICE,
    val isSearching: Boolean = false,
    val hasSearchedOnce: Boolean = false,
    val lastQuery: String = "",
    val rawDeals: List<DealItem> = emptyList(),
    val storeStatuses: List<StoreScanStatus> = emptyList(),
    val storesTotal: Int = 0,
    val storesDone: Int = 0,
    val storesWithErrors: Int = 0,
    val elapsedMs: Long = 0L,
    val statusMessage: String? = null
) {
    val progress: Float get() = if (storesTotal == 0) 0f else storesDone.toFloat() / storesTotal
}

/** How many bundle search results get their parts priced automatically after a search. */
private const val SEARCH_RESULTS_TO_PRICE = 3

data class BundlesState(
    val queryInput: String = "",
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val lastQuery: String = "",
    val storesTotal: Int = 0,
    val storesDone: Int = 0,
    val bundles: List<BundleDeal> = emptyList(),
    val originFilter: StoreOriginFilter = StoreOriginFilter.ALL,
    val kindFilter: BundleKind? = null,
    /** Interest chip at the top of the Bundles tab; null = الكل. */
    val categoryFilter: InterestCategory? = null,
    val statusMessage: String? = null,
    /** Live label while the discovery feed refreshes, e.g. "Raspberry Pi 5 (1/4)". */
    val feedProgressLabel: String? = null
) {
    val progress: Float get() = if (storesTotal == 0) 0f else storesDone.toFloat() / storesTotal
}

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val latestVersionName: String?) : UpdateUiState
    data class Available(val info: AppUpdateInfo) : UpdateUiState
    data class NoApk(val versionName: String, val releasePageUrl: String) : UpdateUiState
    data class Failed(val messageAr: String) : UpdateUiState
    data class Downloading(val info: AppUpdateInfo, val progress: Float) : UpdateUiState
    data class ReadyToInstall(val info: AppUpdateInfo, val apk: File) : UpdateUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class DealRadarViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as DealRadarApp
    private val repository = app.repository
    private val updateChecker by lazy { UpdateChecker() }

    private val _dealsFeedState = MutableStateFlow(DealsFeedState())
    val dealsFeedState: StateFlow<DealsFeedState> = _dealsFeedState.asStateFlow()

    private val _bundlesState = MutableStateFlow(BundlesState())
    val bundlesState: StateFlow<BundlesState> = _bundlesState.asStateFlow()

    private var searchJob: Job? = null
    private var bundleJob: Job? = null
    private var downloadJob: Job? = null

    val stores: StateFlow<List<StoreEntity>> = repository.storesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watches: StateFlow<List<WatchEntity>> = repository.watchesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedDeals: StateFlow<List<SavedDealEntity>> = repository.savedDealsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = repository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val savedIds: StateFlow<Set<String>> = repository.savedDealIdsFlow.map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val filteredDeals: StateFlow<List<DealItem>> = combine(_dealsFeedState, savedIds) { state, saved ->
        // The same product in Amazon.sa and Amazon.ae is shown once, at the better landed cost
        ListingDedup.bestPerProduct(
            state.rawDeals,
            key = { ListingDedup.retailerOf(it.storeId) + "|" + ListingDedup.productKey(it.title) },
            price = { it.breakdown.totalLandedSar }
        )
            .map { it.copy(isSaved = it.id in saved) }
            .filter { deal ->
                val categoryOk = state.selectedCategory == DealCategory.ALL || deal.category == state.selectedCategory
                val originOk = when (state.originFilter) {
                    StoreOriginFilter.ALL -> true
                    StoreOriginFilter.DOMESTIC -> deal.isDomestic
                    StoreOriginFilter.INTERNATIONAL -> !deal.isDomestic
                }
                val badgeOk = when (state.badgeFilter) {
                    BadgeFilter.ALL -> true
                    BadgeFilter.GENUINE_ONLY -> deal.badge == DealBadgeType.GENUINE_DROP ||
                        deal.badge == DealBadgeType.ALL_TIME_LOW
                    BadgeFilter.ALL_TIME_LOW_ONLY -> deal.badge == DealBadgeType.ALL_TIME_LOW
                }
                categoryOk && originOk && badgeOk
            }
            .let { list ->
                when (state.sort) {
                    DealSort.PRICE -> list.sortedBy { it.breakdown.totalLandedSar }
                    DealSort.DISCOUNT -> list.sortedWith(
                        compareByDescending<DealItem> { it.discountPercent }.thenBy { it.breakdown.totalLandedSar }
                    )
                    DealSort.DOMESTIC_FIRST -> list.sortedWith(
                        compareByDescending<DealItem> { it.isDomestic }.thenBy { it.breakdown.totalLandedSar }
                    )
                }
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredBundles: StateFlow<List<BundleDeal>> = combine(_bundlesState, savedIds) { state, saved ->
        ListingDedup.bestPerProduct(
            state.bundles,
            key = { ListingDedup.productKey(it.deal.title) + "#" + it.packCount },
            price = { it.deal.breakdown.totalLandedSar }
        )
            // Filler accessories only show when the search itself asked for them
            .filter { BundleNoiseFilter.isMeaningful(it.deal.title, Double.MAX_VALUE, null, explicitQuery = state.lastQuery) }
            .filter { state.categoryFilter == null || InterestCategory.classify(it.deal.title, state.lastQuery) == state.categoryFilter }
            .filter {
                when (state.originFilter) {
                    StoreOriginFilter.ALL -> true
                    StoreOriginFilter.DOMESTIC -> it.deal.isDomestic
                    StoreOriginFilter.INTERNATIONAL -> !it.deal.isDomestic
                }
            }
            .filter { state.kindFilter == null || it.kind == state.kindFilter }
            .map { it.copy(deal = it.deal.copy(isSaved = it.deal.id in saved)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // ---------- always-on bundle discovery feed ----------

    private val bundleStore = BundleFeedStore.get(app)
    private val bundleRunner by lazy { BundleHuntRunner(repository, bundleStore, componentResolver) }
    private val componentResolver by lazy { ComponentPriceResolver.create(app, repository) }
    private var feedJob: Job? = null

    val bundleFeed: StateFlow<BundleFeedSnapshot> = bundleStore.feed
    val isHuntingBundles: StateFlow<Boolean> = bundleStore.isHunting

    /** Discovered bundles filtered by origin, kind and the search box (instant, as you type). */
    val feedBundles: StateFlow<List<DiscoveredBundle>> = combine(bundleStore.feed, _bundlesState, savedIds, settings) { feed, state, saved, prefs ->
        val terms = QueryAndFilterEngine.expandArabicToEnglish(state.queryInput.trim()).lowercase()
            .split(' ').filter { it.isNotBlank() }
        feed.bundles
            .filter { d ->
                val deal = d.bundle.deal
                val originOk = when (state.originFilter) {
                    StoreOriginFilter.ALL -> true
                    StoreOriginFilter.DOMESTIC -> deal.isDomestic
                    StoreOriginFilter.INTERNATIONAL -> !deal.isDomestic
                }
                val category = d.category
                val kindOk = (state.kindFilter == null || d.bundle.kind == state.kindFilter) &&
                    (state.categoryFilter == null || category == state.categoryFilter) &&
                    // Areas switched off in "اهتماماتي" disappear from the feed right away
                    (category == null || category.name in prefs.interestCategories)
                val haystack by lazy {
                    QueryAndFilterEngine.expandArabicToEnglish("${deal.title} ${d.seedQuery} ${deal.storeNameAr}").lowercase()
                }
                originOk && kindOk && (terms.isEmpty() || terms.all { haystack.contains(it) })
            }
            .map { d -> d.copy(bundle = d.bundle.copy(deal = d.bundle.deal.copy(isSaved = d.bundle.deal.id in saved))) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Called when the Bundles tab is shown: refresh if the feed is empty or older than the hunt interval. */
    fun onBundlesTabVisible() {
        val feed = bundleStore.feed.value
        val intervalMs = settings.value.bundleIntervalHours * 60L * 60L * 1000L
        val stale = feed.lastRefreshAt == 0L || System.currentTimeMillis() - feed.lastRefreshAt > intervalMs
        if ((feed.bundles.isEmpty() || stale) && !bundleStore.isHunting.value) refreshBundleFeed(manual = false)
    }

    fun refreshBundleFeed(manual: Boolean = true) {
        if (bundleStore.isHunting.value) {
            if (manual) _uiBannerMessage.value = "التحديث جارٍ بالفعل…"
            return
        }
        feedJob?.cancel()
        feedJob = viewModelScope.launch {
            val before = bundleStore.feed.value.bundles.map { it.key }.toSet()
            try {
                val outcome = bundleRunner.hunt(seedCount = 4) { i, n, seed ->
                    _bundlesState.update { it.copy(feedProgressLabel = "$seed (${i + 1}/$n)") }
                }
                if (outcome.ran && manual) {
                    val added = bundleStore.feed.value.bundles.count { it.key !in before }
                    _uiBannerMessage.value = if (added > 0) "أُضيف $added بندل جديد" else "تم التحديث — لا بندلات جديدة الآن"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (manual) _uiBannerMessage.value = "تعذر تحديث البندلات، تحقق من الاتصال"
            } finally {
                _bundlesState.update { it.copy(feedProgressLabel = null) }
            }
        }
    }

    fun selectBundleKind(kind: BundleKind?) = _bundlesState.update { it.copy(kindFilter = kind) }

    fun selectBundleCategory(category: InterestCategory?) = _bundlesState.update { it.copy(categoryFilter = category) }

    fun setInterestCategoryEnabled(category: InterestCategory, enabled: Boolean) {
        viewModelScope.launch { repository.settingsRepository.setInterestCategoryEnabled(category.name, enabled) }
    }

    fun addCustomInterest(query: String) {
        viewModelScope.launch {
            repository.settingsRepository.addCustomInterest(query)
            _uiBannerMessage.value = "أُضيف «${query.trim()}» إلى اهتماماتي — يدخل في الصيد التلقائي القادم"
        }
    }

    fun removeCustomInterest(query: String) {
        viewModelScope.launch { repository.settingsRepository.removeCustomInterest(query) }
    }

    fun clearBundleSearch() {
        bundleJob?.cancel()
        _bundlesState.update {
            it.copy(queryInput = "", isSearching = false, hasSearched = false, bundles = emptyList(), statusMessage = null)
        }
    }

    fun setBundleInterval(hours: Int) {
        viewModelScope.launch {
            repository.settingsRepository.setBundleIntervalHours(hours)
            BundleHuntWorker.schedulePeriodic(app, repository.settingsRepository.getSettingsSync(), replace = true)
            _uiBannerMessage.value = "سيُحدَّث صيد البندلات تلقائياً كل $hours ساعة"
        }
    }

    fun setBundleNotifications(enabled: Boolean) {
        viewModelScope.launch { repository.settingsRepository.setBundleNotifications(enabled) }
    }

    private val _openBundlesRequest = MutableStateFlow(false)
    val openBundlesRequest: StateFlow<Boolean> = _openBundlesRequest.asStateFlow()

    /** From the "new bundles" notification. */
    fun requestOpenBundles() {
        _openBundlesRequest.value = true
    }

    fun consumeOpenBundlesRequest() {
        _openBundlesRequest.value = false
    }

    // ---------- deal details sheet ----------

    private val _selectedDeal = MutableStateFlow<DealItem?>(null)
    val selectedDeal: StateFlow<DealItem?> = combine(_selectedDeal, savedIds) { deal, saved ->
        deal?.copy(isSaved = deal.id in saved)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _selectedBundle = MutableStateFlow<BundleDeal?>(null)
    val selectedBundle: StateFlow<BundleDeal?> = _selectedBundle.asStateFlow()

    val selectedDealHistory: StateFlow<List<PriceObservationEntity>> = _selectedDeal
        .flatMapLatest { deal ->
            if (deal == null) flowOf(emptyList()) else repository.observePriceHistoryForProduct(deal.productKey)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** True while real store prices are being looked up for the open bundle's parts. */
    private val _bundlePricing = MutableStateFlow(false)
    val bundlePricing: StateFlow<Boolean> = _bundlePricing.asStateFlow()
    private var pricingJob: Job? = null

    fun openDealDetails(deal: DealItem, bundle: BundleDeal? = null) {
        // Plain search results can still be kits or prebuilt PCs: split them into parts too
        val resolved = bundle ?: BundleHunter.detect(deal.title)?.let { BundleHunter.toBundle(deal, it) }
        _selectedBundle.value = resolved
        _selectedDeal.value = deal
        pricingJob?.cancel()
        _bundlePricing.value = false
        if (resolved != null && resolved.comparison == ComparisonStatus.NOT_CHECKED) priceSelectedBundle(force = false)
    }

    /** Looks up real store prices for every part of the open bundle again, ignoring cached prices. */
    fun recheckBundlePrices() = priceSelectedBundle(force = true)

    private fun priceSelectedBundle(force: Boolean) {
        val bundle = _selectedBundle.value ?: return
        pricingJob?.cancel()
        _selectedBundle.value = bundle.copy(
            components = bundle.components.map {
                if (it.status == ComponentPriceStatus.UNSPECIFIED) it
                else it.copy(status = ComponentPriceStatus.PENDING, priceSar = null, sourceStoreAr = null, sourceTitle = null, sourceUrl = null)
            },
            comparison = ComparisonStatus.NOT_CHECKED,
            separateTotalSar = null,
            savingsSar = null,
            savingsPercent = null
        )
        pricingJob = viewModelScope.launch {
            _bundlePricing.value = true
            try {
                val priced = componentResolver.resolve(bundle, force)
                if (_selectedBundle.value?.deal?.uiKey == bundle.deal.uiKey) _selectedBundle.value = priced
                publishPricedBundle(priced)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                if (_selectedBundle.value?.deal?.uiKey == bundle.deal.uiKey) _selectedBundle.value = bundle
                _uiBannerMessage.value = "تعذر جلب أسعار القطع الآن، حاول مرة أخرى"
            } finally {
                _bundlePricing.value = false
            }
        }
    }

    /** Shares freshly priced parts with the discovery feed and the bundle search results. */
    private suspend fun publishPricedBundle(priced: BundleDeal) {
        bundleStore.update { BundleFeedMerger.applyPriced(it, listOf(priced)).snapshot }
        _bundlesState.update { state ->
            state.copy(
                bundles = state.bundles
                    .map { if (it.deal.uiKey == priced.deal.uiKey) priced else it }
                    .sortedWith(BundleHunter.bundleOrder)
            )
        }
    }

    fun closeDealDetails() {
        pricingJob?.cancel()
        _bundlePricing.value = false
        _selectedDeal.value = null
        _selectedBundle.value = null
    }

    // ---------- watches chart ----------

    private val _selectedWatchForChart = MutableStateFlow<WatchEntity?>(null)
    val selectedWatchForChart: StateFlow<WatchEntity?> = _selectedWatchForChart.asStateFlow()

    val selectedWatchHistory: StateFlow<List<PriceObservationEntity>> = _selectedWatchForChart
        .flatMapLatest { watch ->
            if (watch == null) flowOf(emptyList()) else repository.observePriceHistoryForWatch(watch.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _testingStoreIds = MutableStateFlow<Set<String>>(emptySet())
    val testingStoreIds: StateFlow<Set<String>> = _testingStoreIds.asStateFlow()

    private val _uiBannerMessage = MutableStateFlow<String?>(null)
    val uiBannerMessage: StateFlow<String?> = _uiBannerMessage.asStateFlow()

    fun showMessage(message: String) {
        _uiBannerMessage.value = message
    }

    fun clearBannerMessage() {
        _uiBannerMessage.value = null
    }

    // ---------- progressive deal search ----------

    fun updateQueryInput(value: String) = _dealsFeedState.update { it.copy(queryInput = value) }

    fun updateMaxPriceInput(value: String) = _dealsFeedState.update { it.copy(maxPriceInput = value) }

    fun toggleStrictMode() {
        _dealsFeedState.update { it.copy(strictMode = !it.strictMode) }
        val s = _dealsFeedState.value
        if (s.hasSearchedOnce && s.queryInput.isNotBlank()) searchDeals()
    }

    /** Filters the current results by [category] without starting a new search. */
    fun filterByCategory(category: DealCategory) {
        _dealsFeedState.update { it.copy(selectedCategory = category) }
    }

    fun selectCategory(category: DealCategory) {
        val state = _dealsFeedState.value
        val defaultQuery = category.defaultSearchQuery
        if (defaultQuery != null && (!state.hasSearchedOnce || state.queryInput.isBlank())) {
            _dealsFeedState.update { it.copy(selectedCategory = DealCategory.ALL, queryInput = defaultQuery) }
            searchDeals()
        } else {
            _dealsFeedState.update { it.copy(selectedCategory = category) }
        }
    }

    fun selectOriginFilter(filter: StoreOriginFilter) = _dealsFeedState.update { it.copy(originFilter = filter) }

    fun selectBadgeFilter(filter: BadgeFilter) = _dealsFeedState.update { it.copy(badgeFilter = filter) }

    fun selectSort(sort: DealSort) = _dealsFeedState.update { it.copy(sort = sort) }

    fun searchWithQuickSuggestion(suggestion: String) {
        _dealsFeedState.update { it.copy(queryInput = suggestion) }
        searchDeals()
    }

    fun cancelSearch() {
        searchJob?.cancel()
        _dealsFeedState.update {
            it.copy(isSearching = false, statusMessage = "تم إيقاف البحث — ${it.rawDeals.size} عرض من ${it.storesDone} متجر")
        }
    }

    fun searchDeals() {
        val current = _dealsFeedState.value
        val query = current.queryInput.trim()
        if (query.isBlank()) {
            _uiBannerMessage.value = "اكتب اسم المنتج أولاً"
            return
        }
        val explicitMax = current.maxPriceInput.trim().toDoubleOrNull()
        val origin = current.originFilter

        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val total = stores.value.count { it.isEnabled && origin.accepts(it) }
                .takeIf { it > 0 } ?: repository.enabledStoreCount()
            _dealsFeedState.update {
                it.copy(
                    isSearching = true,
                    hasSearchedOnce = true,
                    lastQuery = query,
                    rawDeals = emptyList(),
                    storeStatuses = emptyList(),
                    storesTotal = total,
                    storesDone = 0,
                    storesWithErrors = 0,
                    elapsedMs = 0L,
                    statusMessage = null
                )
            }
            val collected = mutableListOf<DealItem>()
            try {
                repository.searchFlow(
                    rawQuery = query,
                    strictMode = current.strictMode,
                    explicitMaxPriceSar = explicitMax,
                    storeFilter = { origin.accepts(it) }
                ).collect { event ->
                    when (event) {
                        is SearchEvent.StoreDone -> {
                            collected += event.deals
                            val visible = QueryAndFilterEngine.filterSuspiciousLowPrices(collected.toList())
                            _dealsFeedState.update {
                                it.copy(
                                    rawDeals = visible,
                                    storeStatuses = it.storeStatuses + event.status,
                                    storesDone = it.storesDone + 1,
                                    storesWithErrors = it.storesWithErrors +
                                        if (event.status.outcome == StoreScanOutcome.FAILED) 1 else 0
                                )
                            }
                        }
                        is SearchEvent.Finished -> _dealsFeedState.update {
                            it.copy(
                                isSearching = false,
                                storesTotal = event.storesScanned,
                                storesDone = event.storesScanned,
                                elapsedMs = event.elapsedMs,
                                statusMessage = "فحص ${event.storesScanned} متجر في ${formatSeconds(event.elapsedMs)} • ${it.rawDeals.size} عرض"
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _dealsFeedState.update {
                    it.copy(
                        isSearching = false,
                        statusMessage = "حدث خطأ أثناء البحث: ${e.localizedMessage ?: "تحقق من اتصال الإنترنت"}"
                    )
                }
            }
        }
    }

    fun buildLiveSearchUrl(store: StoreEntity, rawQuery: String): String =
        repository.buildLiveSearchUrl(store, rawQuery.ifBlank { "samsung" })

    fun watchCurrentQuery() {
        val state = _dealsFeedState.value
        val query = state.queryInput.trim()
        if (query.isBlank()) return
        viewModelScope.launch {
            repository.upsertWatch(
                WatchEntity(
                    query = query,
                    targetPriceSar = state.maxPriceInput.trim().toDoubleOrNull(),
                    strictMode = state.strictMode
                )
            )
            _uiBannerMessage.value = "تمت إضافة \"$query\" إلى المراقبة"
        }
    }

    fun watchDeal(deal: DealItem) {
        viewModelScope.launch {
            repository.watchDeal(deal)
            _uiBannerMessage.value = "سننبهك عند انخفاض السعر عن ${formatSar(deal.breakdown.totalLandedSar)}"
        }
    }

    fun toggleSaveDeal(deal: DealItem) {
        viewModelScope.launch {
            val saved = repository.toggleSaveDeal(deal)
            _uiBannerMessage.value = if (saved) "تم حفظ العرض" else "أزيل العرض من المحفوظات"
        }
    }

    fun removeSavedDeal(dealId: String) {
        viewModelScope.launch { repository.deleteSavedDeal(dealId) }
    }

    // ---------- bundle hunting ----------

    fun updateBundleQuery(value: String) = _bundlesState.update { it.copy(queryInput = value) }

    fun selectBundleOrigin(filter: StoreOriginFilter) = _bundlesState.update { it.copy(originFilter = filter) }

    fun searchBundlesWith(query: String) {
        _bundlesState.update { it.copy(queryInput = query) }
        searchBundles()
    }

    fun searchBundles() {
        val query = _bundlesState.value.queryInput.trim()
        if (query.isBlank()) {
            _uiBannerMessage.value = "اكتب المنتج الذي تبحث عن بندل له"
            return
        }
        bundleJob?.cancel()
        bundleJob = viewModelScope.launch {
            val storeCount = stores.value.count { it.isEnabled }.takeIf { it > 0 } ?: repository.enabledStoreCount()
            _bundlesState.update {
                it.copy(
                    isSearching = true,
                    hasSearched = true,
                    lastQuery = query,
                    storesTotal = storeCount * 2,
                    storesDone = 0,
                    bundles = emptyList(),
                    statusMessage = null
                )
            }
            val collected = mutableListOf<DealItem>()
            var finishedFlows = 0
            try {
                // Two streams in parallel: the product itself (kits often match it) and kit/bundle phrasing
                merge(
                    repository.searchFlow(rawQuery = query, strictMode = true, allowAccessories = true),
                    repository.searchFlow(
                        rawQuery = BundleHunter.bundleSearchQuery(query),
                        strictMode = false,
                        allowAccessories = true,
                        matchQuery = query
                    )
                ).collect { event ->
                    when (event) {
                        is SearchEvent.StoreDone -> {
                            collected += event.deals
                            val unique = collected.distinctBy { it.url.ifBlank { it.uiKey } }
                            val ranked = BundleHunter.rank(query, unique)
                            _bundlesState.update { state ->
                                // Keep part prices already looked up for bundles still in the list
                                val priced = state.bundles
                                    .filter { it.comparison != ComparisonStatus.NOT_CHECKED }
                                    .associateBy { it.deal.uiKey }
                                state.copy(
                                    bundles = ranked.map { priced[it.deal.uiKey] ?: it }.sortedWith(BundleHunter.bundleOrder),
                                    storesDone = state.storesDone + 1
                                )
                            }
                        }
                        is SearchEvent.Finished -> {
                            finishedFlows++
                            if (finishedFlows == 2) {
                                _bundlesState.update {
                                    it.copy(
                                        isSearching = false,
                                        storesDone = it.storesTotal,
                                        statusMessage = if (it.bundles.isEmpty()) {
                                            "لم نجد أطقماً أو بندلات لهذا المنتج حالياً"
                                        } else {
                                            "${it.bundles.size} بندل/طقم — نحسب الآن أسعار القطع من المتاجر"
                                        }
                                    )
                                }
                                priceTopSearchBundles()
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _bundlesState.update {
                    it.copy(isSearching = false, statusMessage = "تعذر البحث: ${e.localizedMessage ?: "خطأ في الشبكة"}")
                }
            }
        }
    }

    /** Prices the parts of the first few search results so real savings show without opening each one. */
    private suspend fun priceTopSearchBundles() {
        val targets = _bundlesState.value.bundles
            .filter { it.comparison == ComparisonStatus.NOT_CHECKED }
            .take(SEARCH_RESULTS_TO_PRICE)
        for (bundle in targets) {
            val priced = runCatching { componentResolver.resolve(bundle) }.getOrNull() ?: continue
            publishPricedBundle(priced)
        }
        if (targets.isNotEmpty()) {
            _bundlesState.update { state ->
                val real = state.bundles.count { BundleComparison.hasRealSavings(it) }
                state.copy(
                    statusMessage = "${state.bundles.size} بندل/طقم — $real منها بتوفير محسوب من أسعار حقيقية لكل قطعة"
                )
            }
        }
    }

    fun cancelBundleSearch() {
        bundleJob?.cancel()
        _bundlesState.update { it.copy(isSearching = false) }
    }

    // ---------- watches ----------

    fun saveWatch(existing: WatchEntity?, query: String, targetPriceSar: Double?, strictMode: Boolean) {
        if (query.isBlank()) return
        viewModelScope.launch {
            val watch = existing?.copy(query = query.trim(), targetPriceSar = targetPriceSar, strictMode = strictMode)
                ?: WatchEntity(query = query.trim(), targetPriceSar = targetPriceSar, strictMode = strictMode)
            repository.upsertWatch(watch)
            _uiBannerMessage.value = if (existing == null) "تمت إضافة المراقبة" else "تم تحديث المراقبة"
        }
    }

    fun toggleWatchEnabled(watch: WatchEntity, enabled: Boolean) {
        viewModelScope.launch { repository.upsertWatch(watch.copy(isEnabled = enabled)) }
    }

    fun deleteWatch(watchId: Long) {
        viewModelScope.launch {
            if (_selectedWatchForChart.value?.id == watchId) _selectedWatchForChart.value = null
            repository.deleteWatch(watchId)
        }
    }

    fun openWatchHistoryChart(watch: WatchEntity) {
        _selectedWatchForChart.value = watch
    }

    fun closeWatchHistoryChart() {
        _selectedWatchForChart.value = null
    }

    fun runImmediateBackgroundCheck() {
        DealCheckWorker.runImmediateCheck(app)
        _uiBannerMessage.value = "بدأ فحص المراقبات في الخلفية…"
    }

    // ---------- stores ----------

    fun setStoreEnabled(storeId: String, enabled: Boolean) {
        viewModelScope.launch { repository.setStoreEnabled(storeId, enabled) }
    }

    fun setStoresEnabled(storeIds: List<String>, enabled: Boolean) {
        viewModelScope.launch { storeIds.forEach { repository.setStoreEnabled(it, enabled) } }
    }

    fun updateStoreShipping(storeId: String, shippingFee: Double, threshold: Double?) {
        viewModelScope.launch {
            repository.updateStoreShipping(storeId, shippingFee, threshold)
            _uiBannerMessage.value = "تم تحديث قواعد الشحن"
        }
    }

    fun testStore(store: StoreEntity) {
        viewModelScope.launch {
            _testingStoreIds.update { it + store.id }
            val result = try {
                repository.testStore(store)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                "تنبيه: ${e.localizedMessage ?: "تعذر الاتصال"}"
            }
            _testingStoreIds.update { it - store.id }
            _uiBannerMessage.value = "${store.nameAr}: $result"
        }
    }

    fun addCustomStore(nameAr: String, url: String, currencyCode: String, isDomestic: Boolean, shippingFee: Double) {
        if (nameAr.isBlank() || url.isBlank()) return
        viewModelScope.launch {
            repository.addCustomStoreOrUrl(nameAr, url, currencyCode, isDomestic, shippingFee)
            _uiBannerMessage.value = "تمت إضافة المتجر"
        }
    }

    fun deleteCustomStore(storeId: String) {
        viewModelScope.launch { repository.deleteCustomStore(storeId) }
    }

    // ---------- settings ----------

    fun updateCheckInterval(minutes: Int) = rescheduleAfter { repository.settingsRepository.setCheckIntervalMinutes(minutes) }

    fun setWifiOnly(wifiOnly: Boolean) = rescheduleAfter { repository.settingsRepository.setWifiOnly(wifiOnly) }

    fun setBatteryNotLow(batteryNotLow: Boolean) =
        rescheduleAfter { repository.settingsRepository.setBatteryNotLow(batteryNotLow) }

    private fun rescheduleAfter(change: suspend () -> Unit) {
        viewModelScope.launch {
            change()
            val updated = repository.settingsRepository.getSettingsSync()
            DealCheckWorker.schedulePeriodic(app, updated)
            BundleHuntWorker.schedulePeriodic(app, updated, replace = true)
        }
    }

    fun addMutedWord(word: String) {
        viewModelScope.launch { repository.settingsRepository.addMutedWord(word) }
    }

    fun removeMutedWord(word: String) {
        viewModelScope.launch { repository.settingsRepository.removeMutedWord(word) }
    }

    fun updateAliExpressTrust(minRating: Double, minOrders: Int) {
        viewModelScope.launch { repository.settingsRepository.setAliExpressTrust(minRating, minOrders) }
    }

    fun updateCustomsRate(percent: Double) {
        viewModelScope.launch { repository.settingsRepository.setCustomsRatePercent(percent) }
    }

    suspend fun exportBackupJson(): String = repository.exportBackupJson()

    fun importBackupJson(jsonContent: String) {
        viewModelScope.launch {
            val result = repository.importBackupJson(jsonContent)
            _uiBannerMessage.value = result.fold(
                onSuccess = { count -> "تمت استعادة $count عنصر من النسخة الاحتياطية" },
                onFailure = { "فشل استيراد الملف: تأكد من صحة تنسيق JSON" }
            )
        }
    }

    // ---------- token-free self update ----------

    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    /** Opened from the "يتوفر تحديث جديد للتطبيق" notification: show the dialog and refresh release details. */
    fun openUpdateDialogFromNotification() {
        _showUpdateDialog.value = true
        if (_updateState.value !is UpdateUiState.Downloading && _updateState.value !is UpdateUiState.ReadyToInstall) {
            checkForUpdate(showDialog = true)
        }
    }

    fun openUpdateDialog() {
        _showUpdateDialog.value = true
    }

    fun dismissUpdateDialog() {
        _showUpdateDialog.value = false
    }

    fun checkForUpdate(showDialog: Boolean = true) {
        if (_updateState.value is UpdateUiState.Checking || _updateState.value is UpdateUiState.Downloading) return
        viewModelScope.launch {
            _updateState.value = UpdateUiState.Checking
            if (showDialog) _showUpdateDialog.value = true
            _updateState.value = when (val result = updateChecker.check()) {
                is UpdateCheckResult.Available -> {
                    _showUpdateDialog.value = true
                    UpdateUiState.Available(result.info)
                }
                is UpdateCheckResult.UpToDate -> UpdateUiState.UpToDate(result.latestVersionName)
                is UpdateCheckResult.NoApkPublished -> UpdateUiState.NoApk(result.versionName, result.releasePageUrl)
                is UpdateCheckResult.Failed -> UpdateUiState.Failed(result.messageAr)
            }
        }
    }

    fun downloadUpdate(info: AppUpdateInfo) {
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            _updateState.value = UpdateUiState.Downloading(info, 0f)
            try {
                val apk = updateChecker.downloadApk(info, ApkInstaller.updatesDir(app)) { p ->
                    _updateState.value = UpdateUiState.Downloading(info, p)
                }
                _updateState.value = UpdateUiState.ReadyToInstall(info, apk)
            } catch (e: CancellationException) {
                _updateState.value = UpdateUiState.Available(info)
                throw e
            } catch (e: Throwable) {
                _updateState.value = UpdateUiState.Failed("فشل تنزيل التحديث، تحقق من اتصالك وحاول مجدداً")
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
    }

    private fun StoreOriginFilter.accepts(store: StoreEntity): Boolean = when (this) {
        StoreOriginFilter.ALL -> true
        StoreOriginFilter.DOMESTIC -> store.isDomestic
        StoreOriginFilter.INTERNATIONAL -> !store.isDomestic
    }

    private fun formatSeconds(ms: Long): String = String.format(java.util.Locale.US, "%.1f ث", ms / 1000.0)
}
