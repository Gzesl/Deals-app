package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface StoreDao {
    @Query("SELECT * FROM stores ORDER BY isCustom ASC, isDomestic DESC, nameAr ASC")
    fun observeAllStores(): Flow<List<StoreEntity>>

    @Query("SELECT * FROM stores WHERE isEnabled = 1 ORDER BY isCustom ASC, isDomestic DESC")
    suspend fun getEnabledStoresSync(): List<StoreEntity>

    @Query("SELECT * FROM stores")
    suspend fun getAllStoresSync(): List<StoreEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissingStores(stores: List<StoreEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStore(store: StoreEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(stores: List<StoreEntity>)

    @Query("UPDATE stores SET isEnabled = :enabled WHERE id = :storeId")
    suspend fun setStoreEnabled(storeId: String, enabled: Boolean)

    @Query("UPDATE stores SET shippingFeeOriginal = :shippingFee, freeShippingThresholdOriginal = :threshold WHERE id = :storeId")
    suspend fun updateShippingRules(storeId: String, shippingFee: Double, threshold: Double?)

    @Query("UPDATE stores SET lastTestStatus = :status, lastTestedAt = :testedAt WHERE id = :storeId")
    suspend fun updateTestResult(storeId: String, status: String, testedAt: Long)

    @Query("DELETE FROM stores WHERE id = :storeId AND isCustom = 1")
    suspend fun deleteCustomStore(storeId: String)

    @Query("DELETE FROM stores WHERE id = :storeId AND isCustom = 0")
    suspend fun deleteBuiltInById(storeId: String)
}

@Dao
interface WatchDao {
    @Query("SELECT * FROM watches ORDER BY createdAt DESC")
    fun observeAllWatches(): Flow<List<WatchEntity>>

    @Query("SELECT * FROM watches WHERE isEnabled = 1 ORDER BY createdAt DESC")
    suspend fun getEnabledWatchesSync(): List<WatchEntity>

    @Query("SELECT * FROM watches ORDER BY createdAt DESC")
    suspend fun getAllWatchesSync(): List<WatchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWatch(watch: WatchEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(watches: List<WatchEntity>)

    @Update
    suspend fun updateWatch(watch: WatchEntity)

    @Query("DELETE FROM watches WHERE id = :watchId")
    suspend fun deleteWatchById(watchId: Long)

    @Query("UPDATE watches SET lastCheckedAt = :checkedAt WHERE id = :watchId")
    suspend fun updateLastChecked(watchId: Long, checkedAt: Long)

    @Query("UPDATE watches SET lastNotifiedPriceSar = :priceSar, lastCheckedAt = :checkedAt WHERE id = :watchId")
    suspend fun updateLastNotified(watchId: Long, priceSar: Double, checkedAt: Long)
}

@Dao
interface PriceHistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertObservation(observation: PriceObservationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertObservations(observations: List<PriceObservationEntity>)

    @Query("SELECT * FROM price_observations WHERE productKey = :productKey AND observedAt >= :sinceMs ORDER BY observedAt ASC")
    suspend fun getObservationsForProduct(productKey: String, sinceMs: Long): List<PriceObservationEntity>

    @Query("SELECT * FROM price_observations WHERE productKey = :productKey AND observedAt >= :sinceMs ORDER BY observedAt ASC")
    fun observeObservationsForProduct(productKey: String, sinceMs: Long): Flow<List<PriceObservationEntity>>

    @Query("SELECT * FROM price_observations WHERE watchId = :watchId AND observedAt >= :sinceMs ORDER BY observedAt ASC")
    fun observeObservationsForWatch(watchId: Long, sinceMs: Long): Flow<List<PriceObservationEntity>>

    @Query("SELECT * FROM price_observations WHERE watchId = :watchId AND observedAt >= :sinceMs ORDER BY observedAt ASC")
    suspend fun getObservationsForWatchSync(watchId: Long, sinceMs: Long): List<PriceObservationEntity>

    @Query("SELECT * FROM price_observations WHERE observedAt >= :sinceMs ORDER BY observedAt DESC")
    suspend fun getRecentObservationsSync(sinceMs: Long): List<PriceObservationEntity>

    @Query("DELETE FROM price_observations WHERE observedAt < :cutoffMs")
    suspend fun pruneOlderThan(cutoffMs: Long)
}

@Dao
interface SavedDealDao {
    @Query("SELECT * FROM saved_deals ORDER BY savedAt DESC")
    fun observeSavedDeals(): Flow<List<SavedDealEntity>>

    @Query("SELECT id FROM saved_deals")
    fun observeSavedDealIds(): Flow<List<String>>

    @Query("SELECT * FROM saved_deals ORDER BY savedAt DESC")
    suspend fun getAllSavedSync(): List<SavedDealEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavedDeal(deal: SavedDealEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(deals: List<SavedDealEntity>)

    @Query("DELETE FROM saved_deals WHERE id = :dealId")
    suspend fun deleteSavedDeal(dealId: String)

    @Query("SELECT EXISTS(SELECT 1 FROM saved_deals WHERE id = :dealId)")
    suspend fun isSaved(dealId: String): Boolean
}

@Dao
interface CurrencyCacheDao {
    @Query("SELECT * FROM currency_rate_cache WHERE currencyCode = :code LIMIT 1")
    suspend fun getRateSync(code: String): CurrencyRateCacheEntity?

    @Query("SELECT * FROM currency_rate_cache")
    suspend fun getAllRatesSync(): List<CurrencyRateCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRates(rates: List<CurrencyRateCacheEntity>)
}
