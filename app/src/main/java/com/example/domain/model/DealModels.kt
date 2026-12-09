package com.example.domain.model

import kotlinx.serialization.Serializable

/**
 * Honest deal classification badges computed from 90-day Room price history and "was" price analysis.
 */
@Serializable
enum class DealBadgeType(val labelAr: String, val emoji: String) {
    ALL_TIME_LOW("أدنى سعر مسجل", "🟢"),
    GENUINE_DROP("انخفاض حقيقي", "🟢"),
    FAKE_WAS_PRICE("سعر قبل وهمي", "🔴"),
    ARTIFICIAL_HIKE("رُفع السعر قبل التخفيض", "🔴"),
    ABOVE_AVERAGE("أعلى من المعتاد", "🟠"),
    NEW_TRACKED("جديد (بدأ التتبع)", "🆕")
}

/**
 * High-level product categories for quick filtering in the Deals Feed.
 */
@Serializable
enum class DealCategory(val labelAr: String, val defaultSearchQuery: String? = null) {
    ALL("الكل"),
    VR("VR وملحقاتها", "Meta Quest 3"),
    GAMING("الألعاب والمنصات", "PS5"),
    COMPUTING("الكمبيوتر ومكوناته", "RTX 5070"),
    PERIPHERALS_AUDIO("الطرفيات والصوتيات", "gaming monitor"),
    MOBILE_TABLETS("الجوالات واللوحيات", "Galaxy S26"),
    NETWORKING("الشبكات والراوترات", "Wi-Fi 7 router"),
    TV_ENTERTAINMENT("الشاشات والترفيه", "smart TV 65"),
    HOME_APPLIANCES("الأجهزة المنزلية", "robot vacuum"),
    CAR("مستلزمات السيارات", "dash cam"),
    PERFUME_CARE("العطور والعناية الشخصية", "perfume"),
    FASHION_SPORT("الأزياء والرياضة", "running shoes"),
    MAKER("راسبيري باي والإلكترونيات", "Raspberry Pi 5"),
    GENERAL("عروض وكوبونات عامة")
}

/**
 * Full SAR landed-cost breakdown including shipping, customs, and 15% VAT for international stores.
 */
@Serializable
data class LandedCostBreakdown(
    val itemPriceSar: Double,
    val shippingSar: Double,
    val customsSar: Double,
    val vatSar: Double,
    val totalLandedSar: Double,
    /** 1 unit of the store currency in SAR (1.0 for SAR stores). */
    val fxRateToSar: Double = 1.0,
    /** True when customs were waived (shipment value under the Saudi duty-free threshold). */
    val customsWaived: Boolean = false
)

/**
 * Raw listing scraped from a store prior to filtering, currency conversion, and history analysis.
 */
data class RawScrapedListing(
    val storeId: String,
    val title: String,
    val url: String,
    val imageUrl: String? = null,
    val priceOriginal: Double,
    val currencyCode: String,
    val wasPriceOriginal: Double? = null,
    val sellerBadge: String? = null,
    val sellerRating: Double? = null,
    val sellerOrders: Int? = null,
    val availability: String? = null
)

enum class StoreScanOutcome {
    FOUND_MATCHES,
    ZERO_MATCHES,
    FAILED
}

/**
 * Live per-store scan summary shown in the Deals Feed status bar.
 */
data class StoreScanStatus(
    val storeId: String,
    val storeNameAr: String,
    val domain: String,
    val liveSearchUrl: String,
    val outcome: StoreScanOutcome,
    val matchedCount: Int,
    val rawExtractedCount: Int,
    val usedWebViewFallback: Boolean,
    val errorMessage: String? = null,
    val implausiblePriceCount: Int = 0,
    val elapsedMs: Long = 0L,
    val timedOut: Boolean = false
)

/**
 * Fully analyzed, currency-converted, and badge-labeled deal shown in the UI and notifications.
 */
@Serializable
data class DealItem(
    val id: String,
    val uiKey: String,
    val title: String,
    val storeId: String,
    val storeNameAr: String,
    val url: String,
    val liveSearchUrl: String,
    val imageUrl: String?,
    val isDomestic: Boolean,
    val originalPrice: Double,
    val originalCurrency: String,
    val wasPriceOriginal: Double?,
    val wasPriceSar: Double?,
    val breakdown: LandedCostBreakdown,
    val discountPercent: Int,
    val badge: DealBadgeType,
    val category: DealCategory,
    val sellerBadge: String? = null,
    val sellerRating: Double? = null,
    val sellerOrders: Int? = null,
    val isAliExpressTrusted: Boolean = true,
    val isSaved: Boolean = false,
    val median90dSar: Double? = null,
    val min90dSar: Double? = null,
    /** Stable key used for 90-day price history. */
    val productKey: String = id,
    val specs: List<ProductSpec> = emptyList()
)

/** A spec extracted from the listing title, e.g. ("التخزين", "512GB"). */
@Serializable
data class ProductSpec(val labelAr: String, val value: String)

/** Progressive search events: one per store as it responds, then a final summary. */
sealed class SearchEvent {
    data class StoreDone(
        val status: StoreScanStatus,
        val deals: List<DealItem>
    ) : SearchEvent()

    data class Finished(
        val storesScanned: Int,
        val storesWithErrors: Int,
        val elapsedMs: Long
    ) : SearchEvent()
}

/**
 * A detected kit / bundle / prebuilt / multi-pack. Savings are only ever computed from real matched
 * store prices of the individual components (see [ComparisonStatus]); nothing is guessed.
 */
@Serializable
data class BundleDeal(
    val deal: DealItem,
    val kind: BundleKind,
    val components: List<BundleComponent>,
    val packCount: Int = 1,
    /** Short Arabic description built from the listing title and extracted parts. */
    val summaryAr: String = "",
    val comparison: ComparisonStatus = ComparisonStatus.NOT_CHECKED,
    /** Sum of the components that have a real price (quantity included). */
    val separateTotalSar: Double? = null,
    val savingsSar: Double? = null,
    val savingsPercent: Int? = null,
    val checkedAt: Long = 0L
)

@Serializable
enum class BundleKind(val labelAr: String) {
    STARTER_KIT("طقم بداية"),
    BUNDLE("بندل"),
    MULTI_PACK("عبوة متعددة"),
    PREBUILT("تجميعة جاهزة")
}

@Serializable
enum class ComparisonStatus(val labelAr: String) {
    /** Component prices not looked up yet. */
    NOT_CHECKED("لم تُقارن الأسعار بعد"),
    /** Every component has a real price: savings are exact. */
    COMPLETE("مقارنة كاملة"),
    /** Some components have no real price: savings shown only as a lower bound, if any. */
    PARTIAL("مقارنة جزئية"),
    /** No component could be priced. */
    UNAVAILABLE("لا تتوفر أسعار منفصلة"),
    /** Matched prices make the bundle look implausibly cheap; savings are hidden. */
    UNRELIABLE("مقارنة غير موثوقة")
}

@Serializable
enum class ComponentRole(val labelAr: String, val isAccessory: Boolean = false) {
    MAIN_PRODUCT("المنتج الأساسي"),
    CPU("المعالج"),
    GPU("كرت الشاشة"),
    RAM("الرام"),
    STORAGE("التخزين"),
    MOTHERBOARD("اللوحة الأم"),
    PSU("مزود الطاقة", isAccessory = true),
    CASE("الكيس / العلبة", isAccessory = true),
    COOLER("التبريد", isAccessory = true),
    BOARD("اللوحة / الجهاز"),
    MEMORY_CARD("بطاقة الذاكرة", isAccessory = true),
    CABLE("الكيبل", isAccessory = true),
    CONTROLLER("يد التحكم", isAccessory = true),
    GAME("اللعبة", isAccessory = true),
    KEYBOARD("لوحة المفاتيح", isAccessory = true),
    MOUSE("الماوس", isAccessory = true),
    MONITOR("الشاشة", isAccessory = true),
    HEADSET("السماعة", isAccessory = true),
    ACCESSORY("ملحق", isAccessory = true)
}

@Serializable
enum class ComponentPriceStatus {
    /** Waiting for a lookup. */
    PENDING,
    /** A real, sanity-checked store price was matched. */
    FOUND,
    /** Searched, but no plausible matching listing was found. */
    NOT_FOUND,
    /** The listing does not name a specific model, so no honest price can be matched. */
    UNSPECIFIED
}

@Serializable
data class BundleComponent(
    val role: ComponentRole,
    /** Model/part name as written in the listing, e.g. "RTX 2060 Super" or "16GB DDR4". */
    val partName: String,
    /** Store search used to price it; blank when the part is unspecified. */
    val searchQuery: String,
    val quantity: Int = 1,
    val status: ComponentPriceStatus = ComponentPriceStatus.PENDING,
    /** Real landed SAR price for one unit, from [sourceStoreAr]. */
    val priceSar: Double? = null,
    val sourceStoreAr: String? = null,
    val sourceTitle: String? = null,
    val sourceUrl: String? = null
) {
    val labelAr: String get() = role.labelAr
}
