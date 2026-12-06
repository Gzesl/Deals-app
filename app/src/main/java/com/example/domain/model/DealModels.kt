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
    RASPBERRY_PI_CYBERDECK("راسبيري باي وقطع سايبرديك", "Raspberry Pi 5 8GB"),
    PORTABLE_MONITORS_LAPDECK("شاشات محمولة ولابديك", "portable monitor USB-C"),
    MOBILE_KEYBOARDS("كيبوردات متنقلة", "foldable keyboard"),
    USBC_DEX_HUBS("محولات USB-C وDeX", "USB-C hub HDMI PD"),
    SMARTPHONES("جوالات"),
    COMPUTING("لابتوب وهاردوير"),
    GAMING("ألعاب"),
    APPLIANCES("أجهزة منزلية"),
    AUDIO_WEARABLES("سماعات وساعات"),
    OTHER("متنوع")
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

/** A detected multi-item kit/bundle/multi-pack with its savings estimate. */
@Serializable
data class BundleDeal(
    val deal: DealItem,
    val kind: BundleKind,
    val components: List<BundleComponent>,
    val packCount: Int = 1,
    /** Cheapest live single-item price of the base product (null if none found). */
    val baseSinglePriceSar: Double?,
    /** Base single price + estimated component prices bought separately. */
    val separateTotalSar: Double?,
    val savingsSar: Double?,
    val savingsPercent: Int?
)

@Serializable
enum class BundleKind(val labelAr: String) {
    STARTER_KIT("طقم بداية"),
    BUNDLE("بندل"),
    MULTI_PACK("عبوة متعددة"),
    PREBUILT("تجميعة جاهزة")
}

@Serializable
data class BundleComponent(
    val labelAr: String,
    val estimatedSar: Double
)
