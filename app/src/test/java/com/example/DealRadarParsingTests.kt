package com.example

import com.example.data.local.StoreEntity
import com.example.data.remote.HtmlProductParser
import com.example.data.update.UpdateCheckResult
import com.example.data.update.UpdateChecker
import com.example.domain.engine.QueryAndFilterEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for misread prices (e.g. "18 ر.س" for a Galaxy Z Fold 8) and
 * over-aggressive filtering (Amazon "19 items extracted but filtered out").
 */
class DealRadarParsingTests {

    private fun store(id: String, currency: String = "SAR") = StoreEntity(
        id = id,
        nameAr = id,
        nameEn = id,
        domain = "example.com",
        searchUrlTemplate = "https://example.com/search?q={q}",
        currencyCode = currency,
        isDomestic = true
    )

    // ---------- price text parsing ----------

    @Test
    fun `price parser ignores installments cashback points percent and dates`() {
        assertEquals(6999.0, HtmlProductParser.parsePrice("SAR 6,999.00")!!, 0.01)
        assertEquals(6999.0, HtmlProductParser.parsePrice("-18% SAR 6,999")!!, 0.01)
        assertEquals(6999.0, HtmlProductParser.parsePrice("SAR 583/month SAR 6,999")!!, 0.01)
        assertEquals(6999.0, HtmlProductParser.parsePrice("Pay 4 payments of SAR 1,750 or SAR 6,999")!!, 0.01)
        assertEquals(6999.0, HtmlProductParser.parsePrice("Earn 18 points · 6,999 SAR")!!, 0.01)
        assertEquals(6999.0, HtmlProductParser.parsePrice("Get it by 18 Dec 6,999 ر.س")!!, 0.01)
        assertEquals(6999.0, HtmlProductParser.parsePrice("Save SAR 18 now SAR 6,999")!!, 0.01)
        assertEquals(6999.0, HtmlProductParser.parsePrice("٦٬٩٩٩٫٠٠ ر.س")!!, 0.01)
        assertEquals(1999.0, HtmlProductParser.parsePrice("1999.00")!!, 0.01)
        assertNull(HtmlProductParser.parsePrice("SAR 18/mo with Tabby"))
        assertNull(HtmlProductParser.parsePrice("18% OFF"))
        assertNull(HtmlProductParser.parsePrice("Galaxy S26 256GB 5G"))
    }

    // ---------- card extraction ----------

    @Test
    fun `noon card picks selling price not installment or cashback`() {
        val html = """
            <html><body>
            <div data-qa="product-box">
              <a href="/saudi-en/galaxy-z-fold8/N123/p/">
                <div data-qa="product-name" title="Samsung Galaxy Z Fold8 5G 512GB Silver Shadow">Samsung Galaxy Z Fold8 5G 512GB Silver Shadow</div>
              </a>
              <div class="installment">Pay SAR 18/mo with Tabby</div>
              <div class="cashback">18 SAR cashback</div>
              <div data-qa="product-price"><span>SAR</span> <strong>6,999</strong></div>
              <div class="oldPrice">7,999</div>
              <span class="discount">18% off</span>
            </div>
            </body></html>
        """.trimIndent()
        val listings = HtmlProductParser.parseListings(html, store("noon_sa"), "https://www.noon.com/saudi-en/search/?q=fold")
        assertEquals(1, listings.size)
        assertEquals(6999.0, listings[0].priceOriginal, 0.01)
        assertEquals(7999.0, listings[0].wasPriceOriginal!!, 0.01)
        assertTrue(listings[0].url.startsWith("https://www.noon.com/saudi-en/galaxy-z-fold8"))
    }

    @Test
    fun `amazon card uses buy box price and skips other offers`() {
        val html = """
            <html><body>
            <div data-component-type="s-search-result" data-asin="B0FOLD8">
              <h2><a href="/dp/B0FOLD8"><span>Samsung Galaxy Z Fold8 AI Phone, 512GB, Android Smartphone</span></a></h2>
              <div data-cy="price-recipe">
                <span class="a-price"><span class="a-offscreen">SAR 6,899.00</span></span>
                <span class="a-price a-text-price"><span class="a-offscreen">SAR 7,999.00</span></span>
              </div>
              <div data-cy="secondary-offer-recipe" class="a-color-secondary">
                <span class="a-price"><span class="a-offscreen">SAR 18.00</span></span>
              </div>
            </div>
            </body></html>
        """.trimIndent()
        val listings = HtmlProductParser.parseListings(html, store("amazon_sa"), "https://www.amazon.sa/s?k=fold")
        assertEquals(1, listings.size)
        assertEquals(6899.0, listings[0].priceOriginal, 0.01)
        assertEquals(7999.0, listings[0].wasPriceOriginal!!, 0.01)
        assertEquals("https://www.amazon.sa/dp/B0FOLD8", listings[0].url)
    }

    @Test
    fun `magento final price wins over old price`() {
        val html = """
            <html><body><ol>
            <li class="item product product-item">
              <a class="product-item-link" href="https://www.jarir.com/sa-en/fold8.html">Samsung Galaxy Z Fold 8 512GB Blue</a>
              <span data-price-type="oldPrice" data-price-amount="7999"><span class="price">7,999 SAR</span></span>
              <span data-price-type="finalPrice" data-price-amount="6799"><span class="price">6,799 SAR</span></span>
            </li>
            </ol></body></html>
        """.trimIndent()
        val listings = HtmlProductParser.parseListings(html, store("jarir"), "https://www.jarir.com/sa-en/catalogsearch/result?q=fold")
        assertEquals(1, listings.size)
        assertEquals(6799.0, listings[0].priceOriginal, 0.01)
    }

    @Test
    fun `shopify sale price wins over compare-at price`() {
        val html = """
            <html><body>
            <div class="card-wrapper">
              <h3 class="card__heading"><a href="/products/fold8">Samsung Galaxy Z Fold 8 256GB</a></h3>
              <div class="price__sale">
                <s class="price-item price-item--regular">7,499.00 SAR</s>
                <span class="price-item price-item--sale">6,499.00 SAR</span>
              </div>
            </div>
            </body></html>
        """.trimIndent()
        val listings = HtmlProductParser.parseListings(html, store("q_store"), "https://qstore.sa/search?q=fold")
        assertEquals(1, listings.size)
        assertEquals(6499.0, listings[0].priceOriginal, 0.01)
        assertEquals(7499.0, listings[0].wasPriceOriginal!!, 0.01)
        assertEquals("https://qstore.sa/products/fold8", listings[0].url)
    }

    // ---------- plausibility ----------

    @Test
    fun `implausible device prices are rejected but accessories are not`() {
        assertFalse(QueryAndFilterEngine.isPricePlausible("Samsung Galaxy Z Fold 8 512GB", 18.0))
        assertFalse(QueryAndFilterEngine.isPricePlausible("سامسونج جالكسي زد فولد 8", 18.0))
        assertTrue(QueryAndFilterEngine.isPricePlausible("Samsung Galaxy Z Fold8 512GB", 6999.0))
        assertFalse(QueryAndFilterEngine.isPricePlausible("Apple iPhone 17 Pro Max 256GB", 120.0))
        assertFalse(QueryAndFilterEngine.isPricePlausible("PlayStation 5 Slim Console", 49.0))
        assertTrue(QueryAndFilterEngine.isPricePlausible("Laptop Stand Aluminium", 79.0))
        assertTrue(QueryAndFilterEngine.isPricePlausible("Raspberry Pi 5 8GB", 389.0))
        assertTrue(QueryAndFilterEngine.isPricePlausible("Foldable Bluetooth Keyboard", 89.0))
    }

    // ---------- matching ----------

    @Test
    fun `glued model numbers and arabic titles match`() {
        assertTrue(
            QueryAndFilterEngine.matchesListing(
                "samsung galaxy z fold 8", "Samsung Galaxy Z Fold8 AI Phone, 512GB, Android Smartphone", true, emptySet()
            )
        )
        assertTrue(
            QueryAndFilterEngine.matchesListing(
                "سامسونج زد فولد 8", "Samsung Galaxy Z Fold 8 5G 256GB", true, emptySet()
            )
        )
        assertTrue(
            QueryAndFilterEngine.matchesListing(
                "samsung z fold 8", "سامسونج جالكسي زد فولد 8 ذاكرة 512 جيجا", true, emptySet()
            )
        )
        assertFalse(
            QueryAndFilterEngine.matchesListing(
                "samsung galaxy z fold 8", "Samsung Galaxy Z Fold7 512GB", true, emptySet()
            )
        )
    }

    @Test
    fun `bundled extras do not disqualify the product but accessories for the model do`() {
        assertTrue(
            QueryAndFilterEngine.matchesListing(
                "galaxy z fold 8", "Samsung Galaxy Z Fold8 512GB with 25W Charger and Case", true, emptySet()
            )
        )
        assertFalse(
            QueryAndFilterEngine.matchesListing(
                "galaxy z fold 8", "Spigen Tough Armor for Samsung Galaxy Z Fold 8", true, emptySet()
            )
        )
        assertFalse(
            QueryAndFilterEngine.matchesListing(
                "galaxy z fold 8", "Slim Shockproof Galaxy Z Fold 8 Case", true, emptySet()
            )
        )
        assertFalse(
            QueryAndFilterEngine.matchesListing(
                "galaxy z fold 8", "Samsung 45W Charger Compatible with Galaxy Z Fold 8", true, emptySet()
            )
        )
    }

    @Test
    fun `price floors only apply to known device classes`() {
        assertTrue(QueryAndFilterEngine.minimumPlausiblePriceSar("Galaxy Z Fold 8") != null)
        assertNull(QueryAndFilterEngine.minimumPlausiblePriceSar("Anker USB-C Hub 7-in-1"))
    }

    // ---------- token-free self update ----------

    @Test
    fun `update checker reads release tag and apk asset`() {
        assertEquals(3, UpdateChecker.parseVersionCode("v1.2-3"))
        assertEquals("1.2", UpdateChecker.parseVersionName("v1.2-3"))
        assertNull(UpdateChecker.parseVersionCode("latest"))

        val checker = UpdateChecker(repo = "Gzesl/Deals-app", currentVersionCode = 2)
        val newer = checker.parseRelease(
            """{"tag_name":"v1.2-3","html_url":"https://github.com/Gzesl/Deals-app/releases/tag/v1.2-3","body":"fixes",
               "assets":[{"name":"DealRadar-v1.2-3.apk","browser_download_url":"https://github.com/Gzesl/Deals-app/releases/download/v1.2-3/DealRadar-v1.2-3.apk"}]}"""
        )
        assertTrue(newer is UpdateCheckResult.Available)
        newer as UpdateCheckResult.Available
        assertEquals(3, newer.info.versionCode)
        assertTrue(newer.info.apkUrl.endsWith(".apk"))

        val same = checker.parseRelease("""{"tag_name":"v1.1-2","assets":[]}""")
        assertTrue(same is UpdateCheckResult.UpToDate)
    }
}
