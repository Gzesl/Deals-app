package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * Represents a configured e-commerce store (built-in or user-added custom store/URL).
 */
@Serializable
@Entity(tableName = "stores")
data class StoreEntity(
    @PrimaryKey val id: String,
    val nameAr: String,
    val nameEn: String,
    val domain: String,
    val searchUrlTemplate: String, // Contains {q} placeholder or direct product URL
    val fallbackSearchUrlTemplate: String? = null,
    val currencyCode: String,
    val isDomestic: Boolean,
    val isEnabled: Boolean = true,
    val shippingFeeOriginal: Double = 0.0,
    val freeShippingThresholdOriginal: Double? = null,
    val isCustom: Boolean = false,
    val isDirectProductUrl: Boolean = false,
    val lastTestStatus: String? = null,
    val lastTestedAt: Long? = null
)

/**
 * Represents a user-created product or search query watch for periodic tracking & chart history.
 */
@Serializable
@Entity(tableName = "watches")
data class WatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val query: String,
    val targetPriceSar: Double? = null,
    val strictMode: Boolean = true,
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val lastCheckedAt: Long? = null,
    val lastNotifiedPriceSar: Double? = null
)

/**
 * Historical landed-SAR observation used for 90-day medians, charts, and fake-discount detection.
 */
@Serializable
@Entity(
    tableName = "price_observations",
    indices = [
        Index(value = ["productKey", "observedAt"]),
        Index(value = ["watchId", "observedAt"])
    ]
)
data class PriceObservationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productKey: String,
    val watchId: Long? = null,
    val storeId: String,
    val title: String,
    val landedPriceSar: Double,
    val originalPrice: Double,
    val originalCurrency: String,
    val wasPriceSar: Double? = null,
    val observedAt: Long = System.currentTimeMillis()
)

/**
 * A deal bookmarked by the user in the Saved Deals list.
 */
@Serializable
@Entity(tableName = "saved_deals")
data class SavedDealEntity(
    @PrimaryKey val id: String,
    val title: String,
    val storeId: String,
    val storeNameAr: String,
    val url: String,
    val imageUrl: String? = null,
    val landedPriceSar: Double,
    val itemPriceSar: Double,
    val shippingSar: Double,
    val customsSar: Double,
    val vatSar: Double,
    val wasPriceSar: Double? = null,
    val discountPercent: Int = 0,
    val badgeType: String,
    val isDomestic: Boolean,
    val aiScore: Int? = null,
    val aiVerdictAr: String? = null,
    val savedAt: Long = System.currentTimeMillis()
)

/**
 * Cached currency exchange rate against SAR (valid for 12 hours).
 */
@Entity(tableName = "currency_rate_cache")
data class CurrencyRateCacheEntity(
    @PrimaryKey val currencyCode: String,
    val rateToSar: Double,
    val updatedAt: Long
)
