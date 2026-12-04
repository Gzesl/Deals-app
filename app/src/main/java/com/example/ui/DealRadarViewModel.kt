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
import com.example.domain.model.DealBadgeType
import com.example.domain.model.DealCategory
import com.example.domain.model.DealItem
import com.example.domain.model.StoreScanStatus
import com.example.worker.DealCheckWorker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class StoreOriginFilter(val labelAr: String) {
    ALL("كل المتاجر"),
    DOMESTIC("محلي"),
    INTERNATIONAL("دولي")
}

enum class BadgeFilter(val labelAr: String) {
    ALL("كل التصنيفات"),
    GENUINE_ONLY("عروض حقيقية فقط"),
    ALL_TIME_LOW_ONLY("أدنى سعر مسجل")
}

data class DealsFeedState(
    val queryInput: String = "",
    val strictMode: Boolean = true,
    val maxPriceInput: String = "",
    val selectedCategory: DealCategory = DealCategory.ALL,
    val originFilter: StoreOriginFilter = StoreOriginFilter.ALL,
    val badgeFilter: BadgeFilter = BadgeFilter.ALL,
    val isSearching: Boolean = false,
    val hasSearchedOnce: Boolean = false,
    val rawDeals: List<DealItem> = emptyList(),
    val storeStatuses: List<StoreScanStatus> = emptyList(),
    val storesScanned: Int = 0,
    val storesWithErrors: Int = 0,
    val webViewUsedCount: Int = 0,
    val scoringDealIds: Set<String> = emptySet(),
    val statusMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class DealRadarViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as DealRadarApp
    private val repository = app.repository

    private val _dealsFeedState = MutableStateFlow(DealsFeedState())
    val dealsFeedState: StateFlow<DealsFeedState> = _dealsFeedState.asStateFlow()

    val stores: StateFlow<List<StoreEntity>> = repository.storesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watches: StateFlow<List<WatchEntity>> = repository.watchesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedDeals: StateFlow<List<SavedDealEntity>> = repository.savedDealsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = repository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private val _savedIds = repository.savedDealIdsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredDeals: StateFlow<List<DealItem>> = combine(
        _dealsFeedState,
        _savedIds
    ) { state, savedIds ->
        val savedSet = savedIds.toSet()
        state.rawDeals
            .map { it.copy(isSaved = it.id in savedSet) }
            .filter { deal ->
                val categoryOk = state.selectedCategory == DealCategory.ALL ||
                    deal.category == state.selectedCategory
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
            .sortedBy { it.breakdown.totalLandedSar }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedWatchForChart = MutableStateFlow<WatchEntity?>(null)
    val selectedWatchForChart: StateFlow<WatchEntity?> = _selectedWatchForChart.asStateFlow()

    val selectedWatchHistory: StateFlow<List<PriceObservationEntity>> = _selectedWatchForChart
        .flatMapLatest { watch ->
            if (watch == null) flowOf(emptyList())
            else repository.observePriceHistoryForWatch(watch.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _testingStoreIds = MutableStateFlow<Set<String>>(emptySet())
    val testingStoreIds: StateFlow<Set<String>> = _testingStoreIds.asStateFlow()

    private val _hasGeminiKey = MutableStateFlow(repository.secretKeyStore.hasGeminiApiKey())
    val hasGeminiKey: StateFlow<Boolean> = _hasGeminiKey.asStateFlow()

    private val _maskedGeminiKey = MutableStateFlow(computeMaskedGeminiKey())
    val maskedGeminiKey: StateFlow<String> = _maskedGeminiKey.asStateFlow()

    private val _uiBannerMessage = MutableStateFlow<String?>(null)
    val uiBannerMessage: StateFlow<String?> = _uiBannerMessage.asStateFlow()

    fun clearBannerMessage() {
        _uiBannerMessage.value = null
    }

    fun updateQueryInput(value: String) {
        _dealsFeedState.update { it.copy(queryInput = value) }
    }

    fun updateMaxPriceInput(value: String) {
        _dealsFeedState.update { it.copy(maxPriceInput = value) }
    }

    fun toggleStrictMode() {
        val nextStrict = !_dealsFeedState.value.strictMode
        _dealsFeedState.update { it.copy(strictMode = nextStrict) }
        if (_dealsFeedState.value.hasSearchedOnce && _dealsFeedState.value.queryInput.isNotBlank()) {
            searchDeals()
        }
    }

    fun selectCategory(category: DealCategory) {
        val state = _dealsFeedState.value
        val defaultQuery = category.defaultSearchQuery
        if (defaultQuery != null && (!state.hasSearchedOnce || state.queryInput.isBlank())) {
            _dealsFeedState.update {
                it.copy(
                    selectedCategory = DealCategory.ALL,
                    queryInput = defaultQuery
                )
            }
            searchDeals()
        } else {
            _dealsFeedState.update { it.copy(selectedCategory = category) }
        }
    }

    fun selectOriginFilter(filter: StoreOriginFilter) {
        _dealsFeedState.update { it.copy(originFilter = filter) }
    }

    fun selectBadgeFilter(filter: BadgeFilter) {
        _dealsFeedState.update { it.copy(badgeFilter = filter) }
    }

    fun searchWithQuickSuggestion(suggestion: String) {
        _dealsFeedState.update { it.copy(queryInput = suggestion) }
        searchDeals()
    }

    fun searchDeals() {
        val current = _dealsFeedState.value
        val query = current.queryInput.trim()
        if (query.isBlank()) {
            _uiBannerMessage.value = "يرجى إدخال اسم منتج أو عبارة بحث"
            return
        }
        val explicitMax = current.maxPriceInput.trim().toDoubleOrNull()

        viewModelScope.launch {
            _dealsFeedState.update {
                it.copy(isSearching = true, statusMessage = null)
            }
            try {
                val report = repository.searchDeals(
                    rawQuery = query,
                    strictMode = current.strictMode,
                    explicitMaxPriceSar = explicitMax
                )
                _dealsFeedState.update {
                    it.copy(
                        isSearching = false,
                        hasSearchedOnce = true,
                        rawDeals = report.deals,
                        storeStatuses = report.storeStatuses,
                        storesScanned = report.storesScanned,
                        storesWithErrors = report.storesWithErrors,
                        webViewUsedCount = report.webViewFallbackUsedCount,
                        statusMessage = "تم فحص ${report.storesScanned} متجر والعثور على ${report.deals.size} عرض مرتبة من الأرخص"
                    )
                }
            } catch (e: Throwable) {
                _dealsFeedState.update {
                    it.copy(
                        isSearching = false,
                        hasSearchedOnce = true,
                        statusMessage = "حدث خطأ أثناء الفحص: ${e.localizedMessage ?: "تحقق من اتصال الإنترنت"}"
                    )
                }
            }
        }
    }

    fun buildLiveSearchUrl(store: StoreEntity, rawQuery: String): String {
        return repository.buildLiveSearchUrl(store, rawQuery.ifBlank { "samsung" })
    }

    fun watchCurrentQuery() {
        val query = _dealsFeedState.value.queryInput.trim()
        if (query.isBlank()) return
        val maxPrice = _dealsFeedState.value.maxPriceInput.trim().toDoubleOrNull()
        val strict = _dealsFeedState.value.strictMode
        viewModelScope.launch {
            repository.upsertWatch(
                WatchEntity(
                    query = query,
                    targetPriceSar = maxPrice,
                    strictMode = strict
                )
            )
            _uiBannerMessage.value = "تمت إضافة \"$query\" إلى قائمة المراقبة"
        }
    }

    fun scoreDealWithAi(deal: DealItem) {
        if (!repository.secretKeyStore.hasGeminiApiKey()) {
            _uiBannerMessage.value = "أضف مفتاح GEMINI_API_KEY في الإعدادات لتفعيل التقييم الذكي"
            return
        }
        viewModelScope.launch {
            _dealsFeedState.update { it.copy(scoringDealIds = it.scoringDealIds + deal.uiKey) }
            val updated = repository.scoreDealWithAi(deal)
            _dealsFeedState.update { state ->
                val replaced = state.rawDeals.map { if (it.uiKey == deal.uiKey) updated else it }
                state.copy(
                    rawDeals = replaced,
                    scoringDealIds = state.scoringDealIds - deal.uiKey
                )
            }
            if (updated.aiScore == null) {
                _uiBannerMessage.value = "تعذر الحصول على تقييم Gemini — تحقق من المفتاح أو الاتصال"
            }
        }
    }

    fun toggleSaveDeal(deal: DealItem) {
        viewModelScope.launch {
            val saved = repository.toggleSaveDeal(deal)
            _uiBannerMessage.value = if (saved) "تم حفظ العرض" else "تمت إزالة العرض من المحفوظات"
        }
    }

    fun removeSavedDeal(dealId: String) {
        viewModelScope.launch {
            repository.deleteSavedDeal(dealId)
        }
    }

    fun saveWatch(existing: WatchEntity?, query: String, targetPriceSar: Double?, strictMode: Boolean) {
        if (query.isBlank()) return
        viewModelScope.launch {
            val watch = existing?.copy(
                query = query.trim(),
                targetPriceSar = targetPriceSar,
                strictMode = strictMode
            ) ?: WatchEntity(
                query = query.trim(),
                targetPriceSar = targetPriceSar,
                strictMode = strictMode
            )
            repository.upsertWatch(watch)
            _uiBannerMessage.value = if (existing == null) "تمت إضافة المراقبة" else "تم تحديث المراقبة"
        }
    }

    fun toggleWatchEnabled(watch: WatchEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.upsertWatch(watch.copy(isEnabled = enabled))
        }
    }

    fun deleteWatch(watchId: Long) {
        viewModelScope.launch {
            if (_selectedWatchForChart.value?.id == watchId) {
                _selectedWatchForChart.value = null
            }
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
        _uiBannerMessage.value = "بدأ فحص المراقبات في الخلفية الآن…"
    }

    fun setStoreEnabled(storeId: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.setStoreEnabled(storeId, enabled)
        }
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
            } catch (e: Throwable) {
                "تنبيه: ${e.localizedMessage ?: "تعذر الاتصال"}"
            }
            _testingStoreIds.update { it - store.id }
            _uiBannerMessage.value = "${store.nameAr}: $result"
        }
    }

    fun addCustomStore(
        nameAr: String,
        url: String,
        currencyCode: String,
        isDomestic: Boolean,
        shippingFee: Double
    ) {
        if (nameAr.isBlank() || url.isBlank()) return
        viewModelScope.launch {
            repository.addCustomStoreOrUrl(nameAr, url, currencyCode, isDomestic, shippingFee)
            _uiBannerMessage.value = "تمت إضافة المتجر/الرابط بنجاح"
        }
    }

    fun deleteCustomStore(storeId: String) {
        viewModelScope.launch {
            repository.deleteCustomStore(storeId)
        }
    }

    fun updateCheckInterval(minutes: Int) {
        viewModelScope.launch {
            repository.settingsRepository.setCheckIntervalMinutes(minutes)
            val updated = repository.settingsRepository.getSettingsSync()
            DealCheckWorker.schedulePeriodic(app, updated)
        }
    }

    fun setWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch {
            repository.settingsRepository.setWifiOnly(wifiOnly)
            val updated = repository.settingsRepository.getSettingsSync()
            DealCheckWorker.schedulePeriodic(app, updated)
        }
    }

    fun setBatteryNotLow(batteryNotLow: Boolean) {
        viewModelScope.launch {
            repository.settingsRepository.setBatteryNotLow(batteryNotLow)
            val updated = repository.settingsRepository.getSettingsSync()
            DealCheckWorker.schedulePeriodic(app, updated)
        }
    }

    fun addMutedWord(word: String) {
        viewModelScope.launch {
            repository.settingsRepository.addMutedWord(word)
        }
    }

    fun removeMutedWord(word: String) {
        viewModelScope.launch {
            repository.settingsRepository.removeMutedWord(word)
        }
    }

    fun updateAliExpressTrust(minRating: Double, minOrders: Int) {
        viewModelScope.launch {
            repository.settingsRepository.setAliExpressTrust(minRating, minOrders)
        }
    }

    fun updateCustomsRate(percent: Double) {
        viewModelScope.launch {
            repository.settingsRepository.setCustomsRatePercent(percent)
        }
    }

    fun saveGeminiApiKey(key: String) {
        repository.secretKeyStore.setGeminiApiKey(key)
        _hasGeminiKey.value = repository.secretKeyStore.hasGeminiApiKey()
        _maskedGeminiKey.value = computeMaskedGeminiKey()
        _uiBannerMessage.value = if (_hasGeminiKey.value) {
            "تم حفظ مفتاح Gemini مشفراً على الجهاز"
        } else {
            "تم مسح مفتاح Gemini"
        }
    }

    private fun computeMaskedGeminiKey(): String {
        val raw = repository.secretKeyStore.getGeminiApiKey()
        return if (raw.length > 8) "${raw.take(4)}••••${raw.takeLast(4)}" else raw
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
}
