package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        StoreEntity::class,
        WatchEntity::class,
        PriceObservationEntity::class,
        SavedDealEntity::class,
        CurrencyRateCacheEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun storeDao(): StoreDao
    abstract fun watchDao(): WatchDao
    abstract fun priceHistoryDao(): PriceHistoryDao
    abstract fun savedDealDao(): SavedDealDao
    abstract fun currencyCacheDao(): CurrencyCacheDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(appContext: Context): AppDatabase {
            lateinit var db: AppDatabase
            db = Room.databaseBuilder(
                appContext,
                AppDatabase::class.java,
                "deal_radar.db"
            )
                .fallbackToDestructiveMigration(dropAllTables = true)
                .addCallback(object : Callback() {
                    override fun onCreate(supportDb: SupportSQLiteDatabase) {
                        super.onCreate(supportDb)
                        CoroutineScope(Dispatchers.IO).launch {
                            syncDefaultStores(db.storeDao())
                        }
                    }

                    override fun onOpen(supportDb: SupportSQLiteDatabase) {
                        super.onOpen(supportDb)
                        CoroutineScope(Dispatchers.IO).launch {
                            syncDefaultStores(db.storeDao())
                        }
                    }
                }).build()
            return db
        }

        private suspend fun syncDefaultStores(storeDao: StoreDao) {
            val defaults = defaultStores()
            val existingById = storeDao.getAllStoresSync().associateBy { it.id }
            val merged = defaults.map { def ->
                val existing = existingById[def.id]
                if (existing == null) {
                    def
                } else {
                    def.copy(
                        isEnabled = existing.isEnabled,
                        shippingFeeOriginal = existing.shippingFeeOriginal,
                        freeShippingThresholdOriginal = existing.freeShippingThresholdOriginal,
                        lastTestStatus = existing.lastTestStatus,
                        lastTestedAt = existing.lastTestedAt
                    )
                }
            }
            storeDao.upsertAll(merged)
            // Remove legacy built-in iherb if still uncustomized
            if (existingById.containsKey("iherb") && existingById["iherb"]?.isCustom == false) {
                storeDao.deleteBuiltInById("iherb")
            }
        }

        /**
         * Built-in catalogue: 17 Saudi stores (general, electronics, maker/Raspberry Pi) and
         * 14 trusted international stores (landed cost adds shipping, customs and 15% VAT).
         */
        fun defaultStores(): List<StoreEntity> = listOf(
            // Saudi stores (SAR)
            StoreEntity(
                id = "amazon_sa",
                nameAr = "أمازون السعودية",
                nameEn = "Amazon Saudi Arabia",
                domain = "amazon.sa",
                searchUrlTemplate = "https://www.amazon.sa/s?k={q}&language=en_AE",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 12.0,
                freeShippingThresholdOriginal = 100.0
            ),
            StoreEntity(
                id = "noon_sa",
                nameAr = "نون السعودية",
                nameEn = "Noon Saudi Arabia",
                domain = "noon.com/saudi-en",
                searchUrlTemplate = "https://www.noon.com/saudi-en/search/?q={q}",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 12.0,
                freeShippingThresholdOriginal = 100.0
            ),
            StoreEntity(
                id = "jarir",
                nameAr = "مكتبة جرير",
                nameEn = "Jarir Bookstore",
                domain = "jarir.com",
                searchUrlTemplate = "https://www.jarir.com/sa-en/catalogsearch/result?q={q}",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 19.0,
                freeShippingThresholdOriginal = 200.0
            ),
            StoreEntity(
                id = "extra",
                nameAr = "إكسترا",
                nameEn = "eXtra Stores",
                domain = "extra.com",
                searchUrlTemplate = "https://www.extra.com/en-sa/search/?q={q}",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 25.0,
                freeShippingThresholdOriginal = 299.0
            ),
            StoreEntity(
                id = "q_store",
                nameAr = "كيو ستور (Q-Store)",
                nameEn = "Q / Q-Store",
                domain = "q.sa / qstore.sa",
                searchUrlTemplate = "https://q.sa/search?q={q}",
                fallbackSearchUrlTemplate = "https://qstore.sa/search?q={q}",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 19.0,
                freeShippingThresholdOriginal = 299.0
            ),
            StoreEntity(
                id = "aleph_ksa",
                nameAr = "ألف (Aleph Apple)",
                nameEn = "Aleph KSA",
                domain = "alephksa.com",
                searchUrlTemplate = "https://alephksa.com/search?q={q}",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 0.0,
                freeShippingThresholdOriginal = 0.0
            ),
            StoreEntity(
                id = "samsung_sa",
                nameAr = "متجر سامسونج السعودية",
                nameEn = "Samsung Saudi Store",
                domain = "samsung.com/sa",
                searchUrlTemplate = "https://www.samsung.com/sa/search/?searchvalue={q}",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 0.0,
                freeShippingThresholdOriginal = 0.0
            ),
            StoreEntity(
                id = "virgin_sa",
                nameAr = "فيرجن ميجاستور",
                nameEn = "Virgin Megastore KSA",
                domain = "virginmegastore.sa",
                searchUrlTemplate = "https://www.virginmegastore.sa/en/search?text={q}",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 20.0,
                freeShippingThresholdOriginal = 250.0
            ),
            StoreEntity(
                id = "carrefour_sa",
                nameAr = "كارفور السعودية",
                nameEn = "Carrefour Saudi Arabia",
                domain = "carrefourksa.com",
                searchUrlTemplate = "https://www.carrefourksa.com/mafsau/en/v4/search?keyword={q}",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 15.0,
                freeShippingThresholdOriginal = 150.0
            ),
            StoreEntity(
                id = "stc_mystore",
                nameAr = "متجر STC (Mystore)",
                nameEn = "STC Mystore",
                domain = "mystore.com.sa",
                searchUrlTemplate = "https://mystore.com.sa/en/catalogsearch/result/?q={q}",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 0.0,
                freeShippingThresholdOriginal = 0.0
            ),
            StoreEntity(
                id = "xcite_sa",
                nameAr = "إكسايت السعودية",
                nameEn = "X-cite Saudi",
                domain = "xcite.com.sa",
                searchUrlTemplate = "https://www.xcite.com.sa/search?q={q}",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 20.0,
                freeShippingThresholdOriginal = 250.0
            ),
            StoreEntity(
                id = "infiniarc",
                nameAr = "إنفيني آرك (Infiniarc)",
                nameEn = "Infiniarc KSA",
                domain = "infiniarc.com",
                searchUrlTemplate = "https://www.infiniarc.com/en/search?q={q}",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 29.0,
                freeShippingThresholdOriginal = 500.0
            ),
            StoreEntity(
                id = "rs_sa",
                nameAr = "آر إس السعودية (RS)",
                nameEn = "RS Components Saudi Arabia",
                domain = "sa.rsdelivers.com",
                searchUrlTemplate = "https://sa.rsdelivers.com/search?queryTerm={q}",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 0.0,
                freeShippingThresholdOriginal = 0.0
            ),
            StoreEntity(
                id = "geeks_valley",
                nameAr = "وادي العباقرة (Geeks Valley)",
                nameEn = "Geeks Valley",
                domain = "geeksvalley.com",
                searchUrlTemplate = "https://geeksvalley.com/?s={q}&post_type=product",
                fallbackSearchUrlTemplate = "https://geeksvalley.com/search?q={q}",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 25.0,
                freeShippingThresholdOriginal = 300.0
            ),
            StoreEntity(
                id = "pcd_sa",
                nameAr = "بي سي دي (PCD)",
                nameEn = "PCD Saudi",
                domain = "pcd.com.sa",
                searchUrlTemplate = "https://pcd.com.sa/search?q={q}",
                fallbackSearchUrlTemplate = "https://pcd.com.sa/?s={q}&post_type=product",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 30.0,
                freeShippingThresholdOriginal = 500.0
            ),
            StoreEntity(
                id = "electro_sa",
                nameAr = "إلكترو (Electro)",
                nameEn = "Electro KSA",
                domain = "electro.sa",
                searchUrlTemplate = "https://electro.sa/search?q={q}",
                fallbackSearchUrlTemplate = "https://www.electro.sa/?s={q}&post_type=product",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 25.0,
                freeShippingThresholdOriginal = 300.0
            ),
            StoreEntity(
                id = "panda_sa",
                nameAr = "بنده (Panda)",
                nameEn = "Panda",
                domain = "panda.sa",
                searchUrlTemplate = "https://www.panda.sa/en/search?q={q}",
                currencyCode = "SAR",
                isDomestic = true,
                isEnabled = true,
                shippingFeeOriginal = 15.0,
                freeShippingThresholdOriginal = 150.0
            ),
            // International Major & Maker/SBC Stores (auto-converted to Landed SAR + shipping + customs + 15% VAT)
            StoreEntity(
                id = "aliexpress",
                nameAr = "علي إكسبريس",
                nameEn = "AliExpress",
                domain = "aliexpress.com",
                searchUrlTemplate = "https://www.aliexpress.com/wholesale?SearchText={q}",
                currencyCode = "USD",
                isDomestic = false,
                isEnabled = true,
                shippingFeeOriginal = 4.99,
                freeShippingThresholdOriginal = 10.0
            ),
            StoreEntity(
                id = "amazon_us",
                nameAr = "أمازون أمريكا",
                nameEn = "Amazon US",
                domain = "amazon.com",
                searchUrlTemplate = "https://www.amazon.com/s?k={q}",
                currencyCode = "USD",
                isDomestic = false,
                isEnabled = true,
                shippingFeeOriginal = 18.0,
                freeShippingThresholdOriginal = 59.0
            ),
            StoreEntity(
                id = "amazon_ae",
                nameAr = "أمازون الإمارات",
                nameEn = "Amazon UAE",
                domain = "amazon.ae",
                searchUrlTemplate = "https://www.amazon.ae/s?k={q}&language=en_AE",
                currencyCode = "AED",
                isDomestic = false,
                isEnabled = true,
                shippingFeeOriginal = 25.0,
                freeShippingThresholdOriginal = 200.0
            ),
            StoreEntity(
                id = "newegg",
                nameAr = "نيوإيج العالمي",
                nameEn = "Newegg Global",
                domain = "newegg.com",
                searchUrlTemplate = "https://www.newegg.com/p/pl?d={q}",
                currencyCode = "USD",
                isDomestic = false,
                isEnabled = true,
                shippingFeeOriginal = 24.0,
                freeShippingThresholdOriginal = null
            ),
            StoreEntity(
                id = "elecrow",
                nameAr = "إيليكرو (Elecrow)",
                nameEn = "Elecrow",
                domain = "elecrow.com",
                searchUrlTemplate = "https://www.elecrow.com/catalogsearch/result/?q={q}",
                currencyCode = "USD",
                isDomestic = false,
                isEnabled = true,
                shippingFeeOriginal = 15.0,
                freeShippingThresholdOriginal = null
            ),
            StoreEntity(
                id = "ameridroid",
                nameAr = "أميريدرويد (Ameridroid)",
                nameEn = "Ameridroid",
                domain = "ameridroid.com",
                searchUrlTemplate = "https://ameridroid.com/search?q={q}",
                currencyCode = "USD",
                isDomestic = false,
                isEnabled = true,
                shippingFeeOriginal = 22.0,
                freeShippingThresholdOriginal = null
            ),
            StoreEntity(
                id = "microless",
                nameAr = "مايكروليس (Microless)",
                nameEn = "Microless",
                domain = "uae.microless.com",
                searchUrlTemplate = "https://uae.microless.com/search/?query={q}",
                currencyCode = "AED",
                isDomestic = false,
                isEnabled = true,
                shippingFeeOriginal = 35.0,
                freeShippingThresholdOriginal = 500.0
            ),
            StoreEntity(
                id = "amazon_uk",
                nameAr = "أمازون بريطانيا",
                nameEn = "Amazon UK",
                domain = "amazon.co.uk",
                searchUrlTemplate = "https://www.amazon.co.uk/s?k={q}",
                currencyCode = "GBP",
                isDomestic = false,
                isEnabled = true,
                shippingFeeOriginal = 15.0,
                freeShippingThresholdOriginal = null
            ),
            StoreEntity(
                id = "amazon_de",
                nameAr = "أمازون ألمانيا",
                nameEn = "Amazon Germany",
                domain = "amazon.de",
                searchUrlTemplate = "https://www.amazon.de/s?k={q}&language=en_GB",
                currencyCode = "EUR",
                isDomestic = false,
                isEnabled = true,
                shippingFeeOriginal = 18.0,
                freeShippingThresholdOriginal = null
            ),
            StoreEntity(
                id = "bh_photo",
                nameAr = "بي آند إتش (B&H)",
                nameEn = "B&H Photo Video",
                domain = "bhphotovideo.com",
                searchUrlTemplate = "https://www.bhphotovideo.com/c/search?q={q}",
                currencyCode = "USD",
                isDomestic = false,
                isEnabled = true,
                shippingFeeOriginal = 30.0,
                freeShippingThresholdOriginal = null
            ),
            StoreEntity(
                id = "the_pi_hut",
                nameAr = "ذا باي هت (The Pi Hut)",
                nameEn = "The Pi Hut",
                domain = "thepihut.com",
                searchUrlTemplate = "https://thepihut.com/search?q={q}",
                currencyCode = "GBP",
                isDomestic = false,
                isEnabled = true,
                shippingFeeOriginal = 18.0,
                freeShippingThresholdOriginal = null
            ),
            StoreEntity(
                id = "pimoroni",
                nameAr = "بيموروني (Pimoroni)",
                nameEn = "Pimoroni",
                domain = "shop.pimoroni.com",
                searchUrlTemplate = "https://shop.pimoroni.com/search?q={q}",
                currencyCode = "GBP",
                isDomestic = false,
                isEnabled = true,
                shippingFeeOriginal = 16.0,
                freeShippingThresholdOriginal = null
            ),
            StoreEntity(
                id = "adafruit",
                nameAr = "أدافروت (Adafruit)",
                nameEn = "Adafruit",
                domain = "adafruit.com",
                searchUrlTemplate = "https://www.adafruit.com/search?q={q}",
                currencyCode = "USD",
                isDomestic = false,
                isEnabled = true,
                shippingFeeOriginal = 25.0,
                freeShippingThresholdOriginal = null
            ),
            StoreEntity(
                id = "sparkfun",
                nameAr = "سباركفن (SparkFun)",
                nameEn = "SparkFun",
                domain = "sparkfun.com",
                searchUrlTemplate = "https://www.sparkfun.com/search/results?term={q}",
                currencyCode = "USD",
                isDomestic = false,
                isEnabled = true,
                shippingFeeOriginal = 25.0,
                freeShippingThresholdOriginal = null
            )
        )
    }
}
