package com.example.domain.model

/**
 * Honest deal classification badges computed from 90-day Room price history and "was" price analysis.
 */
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
data class LandedCostBreakdown(
    val itemPriceSar: Double,
    val shippingSar: Double,
    val customsSar: Double,
    val vatSar: Double,
    val totalLandedSar: Double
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
    val implausiblePriceCount: Int = 0
)

/**
 * Fully analyzed, currency-converted, and badge-labeled deal shown in the UI and notifications.
 */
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
    val aiScore: Int? = null,
    val aiVerdictAr: String? = null,
    val isSaved: Boolean = false,
    val median90dSar: Double? = null,
    val min90dSar: Double? = null
)
