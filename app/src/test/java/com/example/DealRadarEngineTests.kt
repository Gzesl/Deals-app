package com.example

import com.example.data.local.AppDatabase
import com.example.data.local.PriceObservationEntity
import com.example.data.local.StoreEntity
import com.example.data.remote.HtmlProductParser
import com.example.domain.engine.CurrencyEngine
import com.example.domain.engine.PriceHistoryAnalyzer
import com.example.domain.engine.QueryAndFilterEngine
import com.example.domain.model.DealBadgeType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DealRadarEngineTests {

    @Test
    fun `arabic query expansion and target price parsing works`() {
        val parsed = QueryAndFilterEngine.parseQuery("مكينة قهوة ديلونجي اقل من 2500 ريال")
        assertEquals(2500.0, parsed.maxPriceSar!!, 0.01)
        assertTrue(parsed.expandedSearchQuery.contains("coffee machine"))
        assertTrue(parsed.expandedSearchQuery.contains("delonghi"))
    }

    @Test
    fun `strict matching rejects base s26 and ultra when searching s26+`() {
        assertTrue(
            QueryAndFilterEngine.matchesListing(
                rawQuery = "samsung s26+",
                listingTitle = "Samsung Galaxy S26+ 256GB Titanium Black",
                strictMode = true,
                mutedWords = emptySet()
            )
        )
        assertFalse(
            QueryAndFilterEngine.matchesListing(
                rawQuery = "samsung s26+",
                listingTitle = "Samsung Galaxy S26 256GB",
                strictMode = true,
                mutedWords = emptySet()
            )
        )
        assertFalse(
            QueryAndFilterEngine.matchesListing(
                rawQuery = "samsung s26+",
                listingTitle = "Samsung Galaxy S26 Ultra 512GB",
                strictMode = true,
                mutedWords = emptySet()
            )
        )
    }

    @Test
    fun `universal accessory and used exclusion filters junk unless explicitly requested`() {
        assertFalse(
            QueryAndFilterEngine.matchesListing(
                rawQuery = "samsung s26+",
                listingTitle = "Spigen Armor Case Cover for Samsung S26+",
                strictMode = true,
                mutedWords = emptySet()
            )
        )
        assertFalse(
            QueryAndFilterEngine.matchesListing(
                rawQuery = "samsung s26+",
                listingTitle = "Samsung S26+ 256GB Refurbished Open Box",
                strictMode = true,
                mutedWords = emptySet()
            )
        )
        assertTrue(
            QueryAndFilterEngine.matchesListing(
                rawQuery = "case samsung s26+",
                listingTitle = "Spigen Case for Samsung S26+",
                strictMode = true,
                mutedWords = emptySet()
            )
        )
    }

    @Test
    fun `currency engine computes fixed peg rates and international landed SAR`() = runBlocking {
        val engine = CurrencyEngine()
        assertEquals(3.75, engine.getRateToSar("USD"), 0.0001)
        assertEquals(3.75 / 3.6725, engine.getRateToSar("AED"), 0.0001)

        val intlStore = AppDatabase.defaultStores().first { it.id == "amazon_us" }
        // Item $1000 (>= $59 free threshold -> 0 shipping), 5% customs + 15% VAT
        val breakdown = engine.calculateLandedCost(
            itemPriceOriginal = 1000.0,
            rateToSar = 3.75,
            store = intlStore,
            customsRatePercent = 5.0
        )
        assertEquals(3750.0, breakdown.itemPriceSar, 0.01)
        assertEquals(0.0, breakdown.shippingSar, 0.01)
        assertEquals(187.5, breakdown.customsSar, 0.01)
        // VAT = 15% of (3750 + 187.5) = 590.625 -> 590.63
        assertEquals(590.63, breakdown.vatSar, 0.02)
        assertEquals(4528.13, breakdown.totalLandedSar, 0.02)
    }

    @Test
    fun `price history analyzer labels all-time low, genuine drop, and fake discounts`() {
        val now = 1_750_000_000_000L
        val day = 24L * 60L * 60L * 1000L
        val history = listOf(
            PriceObservationEntity(productKey = "p1", storeId = "amazon_sa", title = "Phone", landedPriceSar = 4000.0, originalPrice = 4000.0, originalCurrency = "SAR", observedAt = now - 30 * day),
            PriceObservationEntity(productKey = "p1", storeId = "amazon_sa", title = "Phone", landedPriceSar = 4100.0, originalPrice = 4100.0, originalCurrency = "SAR", observedAt = now - 20 * day),
            PriceObservationEntity(productKey = "p1", storeId = "amazon_sa", title = "Phone", landedPriceSar = 3950.0, originalPrice = 3950.0, originalCurrency = "SAR", observedAt = now - 10 * day)
        )

        val allTimeLow = PriceHistoryAnalyzer.analyze(3700.0, 4200.0, history, now)
        assertEquals(DealBadgeType.ALL_TIME_LOW, allTimeLow.badge)

        val fakeWas = PriceHistoryAnalyzer.analyze(3980.0, 5200.0, history, now)
        assertEquals(DealBadgeType.FAKE_WAS_PRICE, fakeWas.badge)

        val newTracked = PriceHistoryAnalyzer.analyze(3980.0, null, emptyList(), now)
        assertEquals(DealBadgeType.NEW_TRACKED, newTracked.badge)
    }

    @Test
    fun `aliexpress trust guard validates badges or rating plus orders`() {
        assertTrue(QueryAndFilterEngine.isAliExpressListingTrusted("Choice", 4.2, 10, 4.7, 50))
        assertTrue(QueryAndFilterEngine.isAliExpressListingTrusted(null, 4.8, 120, 4.7, 50))
        assertFalse(QueryAndFilterEngine.isAliExpressListingTrusted(null, 4.5, 120, 4.7, 50))
        assertFalse(QueryAndFilterEngine.isAliExpressListingTrusted(null, 4.9, 12, 4.7, 50))
    }

    @Test
    fun `json-ld parser extracts schema org Product`() {
        val html = """
            <html><head>
            <script type="application/ld+json">
            {
              "@context": "https://schema.org/",
              "@type": "Product",
              "name": "DeLonghi Magnifica Evo Coffee Machine",
              "image": "https://example.com/coffee.jpg",
              "offers": {
                "@type": "Offer",
                "price": "1999.00",
                "priceCurrency": "SAR",
                "availability": "https://schema.org/InStock"
              }
            }
            </script>
            </head><body></body></html>
        """.trimIndent()
        val store = StoreEntity(
            id = "custom_1",
            nameAr = "متجر مخصص",
            nameEn = "Custom",
            domain = "example.com",
            searchUrlTemplate = "https://example.com/p/1",
            currencyCode = "SAR",
            isDomestic = true,
            isDirectProductUrl = true
        )
        val listings = HtmlProductParser.parseListings(html, store, "https://example.com/p/1")
        assertEquals(1, listings.size)
        assertEquals("DeLonghi Magnifica Evo Coffee Machine", listings[0].title)
        assertEquals(1999.0, listings[0].priceOriginal, 0.01)
        assertEquals("SAR", listings[0].currencyCode)
    }

    @Test
    fun `default stores cover 31 saudi, maker, and international stores`() {
        val stores = AppDatabase.defaultStores()
        assertEquals(31, stores.size)
        assertEquals(17, stores.count { it.isDomestic })
        assertEquals(14, stores.count { !it.isDomestic })
        assertEquals(stores.size, stores.map { it.id }.toSet().size)
        listOf(
            "geeks_valley", "rs_sa", "q_store", "amazon_sa", "noon_sa", "jarir", "extra", "infiniarc", "pcd_sa",
            "electro_sa", "xcite_sa", "carrefour_sa", "panda_sa", "microless", "amazon_us", "amazon_uk", "amazon_de",
            "amazon_ae", "newegg", "bh_photo", "aliexpress", "pimoroni", "the_pi_hut", "adafruit", "sparkfun"
        ).forEach { id -> assertTrue("missing $id", stores.any { it.id == id }) }
        stores.forEach { store ->
            assertTrue("${store.id} template needs {q}", store.isDirectProductUrl || store.searchUrlTemplate.contains("{q}"))
        }
        val qStore = stores.first { it.id == "q_store" }
        assertEquals("https://q.sa/search?q={q}", qStore.searchUrlTemplate)
        assertEquals("https://qstore.sa/search?q={q}", qStore.fallbackSearchUrlTemplate)
        assertTrue(stores.any { it.id == "rs_sa" && it.isDomestic && it.currencyCode == "SAR" })
        assertTrue(stores.any { it.id == "elecrow" && !it.isDomestic && it.currencyCode == "USD" })
        assertTrue(stores.any { it.id == "ameridroid" && !it.isDomestic && it.currencyCode == "USD" })
        assertTrue(stores.any { it.id == "microless" && !it.isDomestic })
    }

    @Test
    fun `cyberdeck and lapdeck queries preserve model numbers, capacities, and USB-C hubs`() {
        // Must keep "5" and "8GB" and reject Pi 4 8GB or Aluminum Case
        assertTrue(
            QueryAndFilterEngine.matchesListing(
                rawQuery = "Raspberry Pi 5 8GB",
                listingTitle = "Raspberry Pi 5 8GB Single Board Computer Broadcom BCM2712",
                strictMode = true,
                mutedWords = emptySet()
            )
        )
        assertFalse(
            QueryAndFilterEngine.matchesListing(
                rawQuery = "Raspberry Pi 5 8GB",
                listingTitle = "Raspberry Pi 4 Model B 8GB RAM",
                strictMode = true,
                mutedWords = emptySet()
            )
        )
        assertFalse(
            QueryAndFilterEngine.matchesListing(
                rawQuery = "Raspberry Pi 5 8GB",
                listingTitle = "Argon NEO 5 Aluminum Case for Raspberry Pi 5 8GB",
                strictMode = true,
                mutedWords = emptySet()
            )
        )

        // CrowView Note, Portable Monitor USB-C, Foldable Keyboard, USB-C hub HDMI PD
        assertTrue(
            QueryAndFilterEngine.matchesListing(
                rawQuery = "CrowView Note",
                listingTitle = "Elecrow CrowView Note 14 Inch All-in-One Portable Monitor Lapdock",
                strictMode = true,
                mutedWords = emptySet()
            )
        )
        assertTrue(
            QueryAndFilterEngine.matchesListing(
                rawQuery = "portable monitor USB-C",
                listingTitle = "UPERFECT 15.6 Portable Monitor USB-C FHD IPS Display with Stand",
                strictMode = true,
                mutedWords = emptySet()
            )
        )
        assertTrue(
            QueryAndFilterEngine.matchesListing(
                rawQuery = "foldable keyboard",
                listingTitle = "ProtoArc XK01 Foldable Bluetooth Keyboard with Touchpad",
                strictMode = true,
                mutedWords = emptySet()
            )
        )
        assertTrue(
            QueryAndFilterEngine.matchesListing(
                rawQuery = "USB-C hub HDMI PD",
                listingTitle = "Anker 7-in-1 USB-C Hub Adapter with 4K HDMI 100W Power Delivery",
                strictMode = true,
                mutedWords = emptySet()
            )
        )
    }
}
