package com.example

import com.example.data.local.StoreEntity
import com.example.data.remote.HtmlProductParser
import com.example.data.update.UpdateCheckResult
import com.example.data.update.UpdateChecker
import com.example.data.bundles.BundleDiscovery
import com.example.data.bundles.BundleFeedMerger
import com.example.data.bundles.BundleFeedSnapshot
import com.example.data.bundles.DiscoveredBundle
import com.example.domain.engine.BundleComparison
import com.example.domain.engine.BundleHunter
import com.example.domain.engine.BundleNoiseFilter
import com.example.domain.engine.CategoryClassifier
import com.example.domain.engine.InterestCategory
import com.example.domain.engine.InterestSeeds
import com.example.domain.engine.ListingDedup
import com.example.domain.engine.ComponentPricePicker
import com.example.domain.engine.ProductSummary
import com.example.domain.model.BundleComponent
import com.example.domain.model.ComparisonStatus
import com.example.domain.model.ComponentPriceStatus
import com.example.domain.model.ComponentRole
import com.example.domain.model.BundleDeal
import com.example.domain.engine.CurrencyEngine
import com.example.domain.engine.QueryAndFilterEngine
import com.example.domain.engine.SpecExtractor
import com.example.domain.model.BundleKind
import com.example.domain.model.DealBadgeType
import com.example.domain.model.DealCategory
import com.example.domain.model.DealItem
import com.example.domain.model.LandedCostBreakdown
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
    fun `update checker compares semantic versions from release tags`() {
        assertEquals("2.0.15", UpdateChecker.versionNameFromTag("v2.0.15"))
        assertEquals("1.1.2", UpdateChecker.versionNameFromTag("v1.1-2"))
        assertTrue(UpdateChecker.compareVersions("2.0.10", "2.0.9") > 0)
        assertTrue(UpdateChecker.compareVersions("2.0.0", "1.1") > 0)
        assertEquals(0, UpdateChecker.compareVersions("2.0", "2.0.0"))

        val checker = UpdateChecker(repo = "Gzesl/Deals-app", currentVersionName = "2.0.4")
        val newer = checker.parseRelease(
            """{"tag_name":"v2.0.12","html_url":"https://github.com/Gzesl/Deals-app/releases/tag/v2.0.12","body":"- faster search",
               "assets":[{"name":"DealRadar-v2.0.12.apk","size":7340032,"browser_download_url":"https://github.com/Gzesl/Deals-app/releases/download/v2.0.12/DealRadar-v2.0.12.apk"}]}"""
        )
        assertTrue(newer is UpdateCheckResult.Available)
        newer as UpdateCheckResult.Available
        assertEquals("2.0.12", newer.info.versionName)
        assertEquals(7340032L, newer.info.apkSizeBytes)
        assertTrue(newer.info.apkUrl.endsWith(".apk"))
        assertEquals("- faster search", newer.info.notes)

        assertTrue(checker.parseRelease("""{"tag_name":"v2.0.4","assets":[]}""") is UpdateCheckResult.UpToDate)
        assertTrue(checker.parseRelease("""{"tag_name":"v1.1-2","assets":[]}""") is UpdateCheckResult.UpToDate)
        assertTrue(checker.parseRelease("""{"tag_name":"v2.1.0","assets":[]}""") is UpdateCheckResult.NoApkPublished)
    }

    // ---------- specs, bundles, aliases, customs ----------

    @Test
    fun `spec extractor reads memory storage screen and pack size`() {
        val specs = SpecExtractor.extract("Samsung Galaxy Z Fold8 5G 12GB RAM 512GB 7.6 inch Silver").associate { it.labelAr to it.value }
        assertEquals("12GB", specs["الذاكرة (RAM)"])
        assertEquals("512GB", specs["التخزين"])
        assertEquals("7.6 بوصة", specs["الشاشة"])
        assertEquals("5G", specs["الشبكة"])
        assertEquals("فضي", specs["اللون"])
        assertEquals(4, SpecExtractor.packCount("Duracell AA Batteries, 4-Pack"))
        assertNull(SpecExtractor.packCount("Raspberry Pi 5 8GB"))
    }

    @Test
    fun `bundle hunter detects kits without guessing any part price`() {
        val kit = BundleHunter.detect("Raspberry Pi 5 8GB Starter Kit with Case, 27W Power Supply, 64GB microSD", "raspberry pi 5")
        assertEquals(BundleKind.STARTER_KIT, kit!!.kind)
        val roles = kit.components.map { it.role }
        assertTrue(ComponentRole.BOARD in roles)
        assertTrue(ComponentRole.CASE in roles)
        assertTrue(ComponentRole.PSU in roles)
        assertTrue(ComponentRole.MEMORY_CARD in roles)
        assertTrue(kit.components.all { it.priceSar == null })
        assertNull(BundleHunter.detect("Raspberry Pi 5 8GB", "raspberry pi 5"))
        assertEquals(BundleKind.MULTI_PACK, BundleHunter.detect("Raspberry Pi 5 8GB (2-Pack)", "raspberry pi 5")!!.kind)

        val ranked = BundleHunter.rank(
            "raspberry pi 5 8gb",
            listOf(deal("Raspberry Pi 5 8GB", 380.0), deal("Raspberry Pi 5 8GB Starter Kit with Case, Power Supply, microSD", 450.0))
        )
        assertEquals(1, ranked.size)
        assertEquals(ComparisonStatus.NOT_CHECKED, ranked[0].comparison)
        assertNull(ranked[0].savingsSar)
        assertNull(ranked[0].separateTotalSar)
    }

    @Test
    fun `prebuilt pc is split into cpu gpu ram and storage`() {
        val title = "Gaming PC AMD Ryzen 5 5600X, RTX 2060 Super 8GB, 16GB DDR4 3200MHz RAM, 500GB NVMe SSD, 650W 80+ Bronze"
        val d = BundleHunter.detect(title, "gaming pc")!!
        assertEquals(BundleKind.PREBUILT, d.kind)
        val byRole = d.components.associateBy { it.role }
        assertEquals("Ryzen 5 5600X", byRole[ComponentRole.CPU]!!.partName)
        assertEquals("RTX 2060 Super", byRole[ComponentRole.GPU]!!.partName)
        assertEquals("16GB DDR4 3200", byRole[ComponentRole.RAM]!!.partName)
        assertEquals("500GB NVMe SSD", byRole[ComponentRole.STORAGE]!!.partName)
        assertTrue(byRole[ComponentRole.PSU]!!.partName.startsWith("650W"))

        // Without a model number the CPU cannot be priced honestly
        val vague = BundleHunter.detect("Gaming PC Ryzen 5 RTX 4060 16GB RAM 1TB SSD", "gaming pc")!!
        val cpu = vague.components.first { it.role == ComponentRole.CPU }
        assertEquals(ComponentPriceStatus.UNSPECIFIED, cpu.status)
        assertEquals(ComponentPriceStatus.UNSPECIFIED, vague.components.first { it.role == ComponentRole.RAM }.status)
    }

    @Test
    fun `comparison only uses real prices and rejects absurd savings`() {
        fun part(role: ComponentRole, price: Double?, status: ComponentPriceStatus = if (price != null) ComponentPriceStatus.FOUND else ComponentPriceStatus.NOT_FOUND) =
            BundleComponent(role, role.name, role.name, status = status, priceSar = price)

        val complete = BundleComparison.compute(
            3000.0,
            listOf(part(ComponentRole.CPU, 600.0), part(ComponentRole.GPU, 1500.0), part(ComponentRole.RAM, 200.0), part(ComponentRole.STORAGE, 180.0))
        )
        assertEquals(ComparisonStatus.COMPLETE, complete.status)
        assertEquals(2480.0, complete.separateTotalSar!!, 0.01)
        assertEquals(-520.0, complete.savingsSar!!, 0.01) // the bundle costs more: shown honestly

        // The old bug: ~22,267 SAR "separate" vs ~3,000 bundle (86%) must never be shown as savings
        val absurd = BundleComparison.compute(3100.0, listOf(part(ComponentRole.CPU, 7000.0), part(ComponentRole.GPU, 15000.0)))
        assertEquals(ComparisonStatus.UNRELIABLE, absurd.status)
        assertNull(absurd.savingsSar)

        val partial = BundleComparison.compute(3000.0, listOf(part(ComponentRole.CPU, 600.0), part(ComponentRole.GPU, null)))
        assertEquals(ComparisonStatus.PARTIAL, partial.status)
        assertNull(partial.savingsSar)

        val none = BundleComparison.compute(3000.0, listOf(part(ComponentRole.CPU, null), part(ComponentRole.CASE, null, ComponentPriceStatus.UNSPECIFIED)))
        assertEquals(ComparisonStatus.UNAVAILABLE, none.status)
        assertNull(none.separateTotalSar)
    }

    @Test
    fun `part picker rejects whole systems, laptops and out of range prices`() {
        val gpu = BundleComponent(ComponentRole.GPU, "RTX 2060 Super", "RTX 2060 Super graphics card")
        val candidates = listOf(
            deal("ASUS ROG Gaming Laptop RTX 2060 Super 16GB", 4200.0),
            deal("Gaming PC Ryzen 7 RTX 2060 Super", 22267.0),
            deal("MSI GeForce RTX 2060 Super Ventus OC 8GB Graphics Card", 1150.0),
            deal("Gigabyte RTX 2060 Super Windforce 8G", 1250.0),
            deal("RTX 2060 Super sticker", 9.0)
        )
        val picked = ComponentPricePicker.pick(gpu, candidates, bundlePriceSar = 3100.0)
        assertEquals(1150.0, picked!!.breakdown.totalLandedSar, 0.01)

        val ram = BundleComponent(ComponentRole.RAM, "16GB DDR4", "16GB DDR4 desktop RAM")
        assertNull(ComponentPricePicker.pick(ram, listOf(deal("Dell Laptop 16GB DDR4 512GB SSD", 2500.0)), 3100.0))
        val unspecified = BundleComponent(ComponentRole.CASE, "كيس", "", status = ComponentPriceStatus.UNSPECIFIED)
        assertNull(ComponentPricePicker.pick(unspecified, candidates, 3100.0))
    }

    @Test
    fun `summary lists the parts in arabic`() {
        val d = BundleHunter.detect("Gaming PC AMD Ryzen 5 5600X RTX 3060 16GB DDR4 1TB NVMe SSD", "")!!
        val summary = ProductSummary.build("Gaming PC AMD Ryzen 5 5600X RTX 3060 16GB DDR4 1TB NVMe SSD", d.kind, d.components)
        assertTrue(summary.startsWith("تجميعة كمبيوتر جاهزة"))
        assertTrue("المعالج Ryzen 5 5600X" in summary)
        assertTrue("كرت الشاشة RTX 3060" in summary)
        assertTrue("الرام 16GB DDR4" in summary)
        assertTrue("التخزين 1TB NVMe SSD" in summary)
    }

    @Test
    fun `model aliases expand common shorthand`() {
        assertTrue(QueryAndFilterEngine.matchesListing("ps5", "Sony PlayStation 5 Slim Console Digital", true, emptySet()))
        assertTrue(QueryAndFilterEngine.matchesListing("rpi5 8gb", "Raspberry Pi 5 8GB Single Board Computer", true, emptySet()))
        assertTrue(QueryAndFilterEngine.matchesListing("iphone17 pro", "Apple iPhone 17 Pro 256GB", true, emptySet()))
    }

    @Test
    fun `customs are waived under the duty free threshold but vat always applies`() {
        val engine = CurrencyEngine()
        val intl = StoreEntity(
            id = "pimoroni", nameAr = "Pimoroni", nameEn = "Pimoroni", domain = "shop.pimoroni.com",
            searchUrlTemplate = "https://shop.pimoroni.com/search?q={q}", currencyCode = "GBP", isDomestic = false,
            shippingFeeOriginal = 10.0
        )
        val cheap = engine.calculateLandedCost(itemPriceOriginal = 60.0, rateToSar = 4.8, store = intl, customsRatePercent = 5.0)
        assertTrue(cheap.customsWaived)
        assertEquals(0.0, cheap.customsSar, 0.001)
        assertEquals((60.0 + 10.0) * 4.8 * 0.15, cheap.vatSar, 0.01)
        assertEquals(4.8, cheap.fxRateToSar, 0.0001)

        val pricey = engine.calculateLandedCost(itemPriceOriginal = 600.0, rateToSar = 4.8, store = intl, customsRatePercent = 5.0)
        assertFalse(pricey.customsWaived)
        assertTrue(pricey.customsSar > 0.0)
    }

    @Test
    fun `bundle feed merges, keeps first-seen time, flags new high value and prunes stale`() {
        val now = 10_000_000_000L
        fun bundle(url: String, savings: Double?, price: Double = 400.0) = BundleDeal(
            deal = deal("Raspberry Pi 5 Kit $url", price).copy(url = url),
            kind = BundleKind.STARTER_KIT,
            components = emptyList(),
            comparison = if (savings != null) ComparisonStatus.COMPLETE else ComparisonStatus.NOT_CHECKED,
            separateTotalSar = savings?.let { price + it },
            savingsSar = savings,
            savingsPercent = savings?.let { (it / (price + it) * 100).toInt() }
        )
        val stale = DiscoveredBundle(bundle("https://old.example/kit", 10.0), "PS5", 0L, now - BundleFeedMerger.MAX_AGE_MS - 1)
        val first = BundleFeedMerger.merge(
            BundleFeedSnapshot(bundles = listOf(stale)),
            listOf(bundle("https://a.example/kit?ref=1", 80.0), bundle("https://b.example/kit", 5.0)),
            "Raspberry Pi 5",
            now
        )
        assertEquals(2, first.snapshot.bundles.size) // stale one pruned
        assertEquals(1, first.newHighValue.size)
        assertEquals("https://a.example/kit?ref=1", first.snapshot.bundles.first().bundle.deal.url) // biggest savings first

        val later = now + 3_600_000L
        val second = BundleFeedMerger.merge(first.snapshot, listOf(bundle("https://a.example/kit", 120.0)), "Raspberry Pi 5", later)
        assertEquals(2, second.snapshot.bundles.size) // same product (query string ignored) updated, not duplicated
        val updated = second.snapshot.bundles.first { it.bundle.savingsSar == 120.0 }
        assertEquals(now, updated.firstSeenAt)
        assertEquals(later, updated.lastSeenAt)
        assertTrue(second.newHighValue.isEmpty())
    }

    @Test
    fun `interest seeds interleave enabled areas, include my interests and wrap around`() {
        val all = BundleDiscovery.seeds(InterestCategory.entries.map { it.name }.toSet(), listOf("Steam Deck OLED"))
        assertEquals(InterestCategory.entries.toSet(), all.take(InterestCategory.entries.size + 1).mapNotNull { it.category }.toSet())
        assertTrue(all.any { it.query == "Steam Deck OLED" })

        val onlyPrinters = BundleDiscovery.seeds(setOf(InterestCategory.PRINTERS_3D.name), emptyList())
        assertTrue(onlyPrinters.all { it.category == InterestCategory.PRINTERS_3D })

        val (first, next) = InterestSeeds.next(all, 0, 3)
        assertEquals(all.take(3), first)
        assertEquals(3, next)
        val (wrapped, after) = InterestSeeds.next(all, all.size - 1, 2)
        assertEquals(listOf(all.last(), all.first()), wrapped)
        assertEquals(1, after)
    }

    @Test
    fun `titles are classified into interest areas`() {
        assertEquals(InterestCategory.PC_HARDWARE, InterestCategory.classify("AMD Ryzen 7 7800X3D + MSI B650 Tomahawk bundle"))
        assertEquals(InterestCategory.CONSOLES, InterestCategory.classify("PlayStation 5 Slim Console with 2 DualSense"))
        assertEquals(InterestCategory.MAKER, InterestCategory.classify("Raspberry Pi 5 8GB with 7 inch touch display kit"))
        assertEquals(InterestCategory.MONITORS_PERIPHERALS, InterestCategory.classify("LG UltraGear 27 inch QHD 180Hz gaming monitor"))
        assertEquals(InterestCategory.PRINTERS_3D, InterestCategory.classify("Bambu Lab P1S Combo with AMS"))
        assertNull(InterestCategory.classify("Kitchen blender 600W"))
    }

    @Test
    fun `noise filter drops filler accessories unless explicitly searched`() {
        assertTrue(BundleNoiseFilter.isFiller("Thumb Grips for PS5 Controller, 8 Pack"))
        assertTrue(BundleNoiseFilter.isFiller("Duracell AA Batteries, 12 Pack"))
        assertTrue(BundleNoiseFilter.isFiller("USB C Cable 3 Pack 2m"))
        assertTrue(BundleNoiseFilter.isFiller("Silicone Case for iPhone 17"))
        assertFalse(BundleNoiseFilter.isFiller("Anker USB C Cable 240W"))
        assertFalse(BundleNoiseFilter.isFiller("PS5 Slim Console with Controller and Thumb Grips"))
        assertFalse(BundleNoiseFilter.isMeaningful("Thumb Grips for PS5 Controller, 8 Pack", 39.0, InterestCategory.CONSOLES))
        assertTrue(BundleNoiseFilter.isMeaningful("Thumb Grips for PS5 Controller, 8 Pack", 39.0, InterestCategory.CONSOLES, explicitQuery = "thumb grips"))
        assertFalse(BundleNoiseFilter.isMeaningful("Raspberry Pi Pico 2 pack", 30.0, InterestCategory.MAKER))
        assertTrue(BundleNoiseFilter.isMeaningful("Raspberry Pi 5 8GB Starter Kit", 450.0, InterestCategory.MAKER))
    }

    @Test
    fun `same product across regional storefronts is shown once at the best landed cost`() {
        assertEquals(
            ListingDedup.productKey("Duracell AA 4-Pack Batteries - KSA Version"),
            ListingDedup.productKey("Duracell Batteries AA, 4 Pack")
        )
        val sa = deal("Bambu Lab A1 Mini Combo", 1499.0).copy(storeId = "amazon_sa", uiKey = "sa")
        val ae = deal("Bambu Lab A1 Mini Combo", 1420.0).copy(storeId = "amazon_ae", uiKey = "ae")
        val other = deal("Bambu Lab P1S Combo", 3200.0).copy(storeId = "amazon_sa", uiKey = "p1s")
        val kept = ListingDedup.bestPerProduct(
            listOf(sa, ae, other),
            key = { ListingDedup.retailerOf(it.storeId) + "|" + ListingDedup.productKey(it.title) },
            price = { it.breakdown.totalLandedSar }
        )
        assertEquals(listOf("ae", "p1s"), kept.map { it.uiKey })

        val now = 5_000_000L
        fun kit(store: String, price: Double) = BundleDeal(
            deal = deal("Raspberry Pi 5 Starter Kit 8GB", price).copy(storeId = store, url = "https://$store/kit", uiKey = store),
            kind = BundleKind.STARTER_KIT,
            components = emptyList()
        )
        val merged = BundleFeedMerger.merge(BundleFeedSnapshot(), listOf(kit("amazon_sa", 520.0), kit("amazon_ae", 480.0)), "Raspberry Pi 5", now)
        assertEquals(1, merged.snapshot.bundles.size)
        assertEquals(480.0, merged.snapshot.bundles.single().bundle.deal.breakdown.totalLandedSar, 0.01)
    }

    @Test
    fun `ddr5 kits are compared with buying the same sticks singly`() {
        val d = BundleHunter.detect("Corsair Vengeance 32GB (2x16GB) DDR5 6000MHz Desktop Memory Kit", "DDR5")!!
        assertEquals(BundleKind.MULTI_PACK, d.kind)
        val stick = d.components.single()
        assertEquals(ComponentRole.RAM, stick.role)
        assertEquals(2, stick.quantity)
        assertEquals("16GB DDR5 6000", stick.partName)
        // A kit listing can never be used as the single-stick price
        assertNull(ComponentPricePicker.pick(stick, listOf(deal("Kingston Fury 32GB (2x16GB) DDR5 6000 RAM", 520.0)), 600.0))
    }

    @Test
    fun `deals are auto-tagged into public categories with vr taking priority`() {
        fun c(t: String) = CategoryClassifier.classify(t)
        assertEquals(DealCategory.VR, c("Meta Quest 3 512GB"))
        assertEquals(DealCategory.VR, c("BOBOVR M3 Pro Battery Head Strap for Quest 3"))
        assertEquals(DealCategory.VR, c("Link Cable 5m for Oculus Quest 2"))
        assertEquals(DealCategory.VR, c("Quest 3 Touch Plus Controller"))
        assertEquals(DealCategory.VR, c("PlayStation VR2 Horizon Bundle"))
        assertEquals(DealCategory.VR, c("نظارة واقع افتراضي كويست 3"))
        assertEquals(DealCategory.MAKER, c("Raspberry Pi Pico 2 W"))
        assertEquals(DealCategory.GAMING, c("PS5 Slim Digital Console"))
        assertEquals(DealCategory.GAMING, c("DualSense Wireless Controller"))
        assertEquals(DealCategory.COMPUTING, c("MSI GeForce RTX 5070 12GB"))
        assertEquals(DealCategory.PERIPHERALS_AUDIO, c("LG UltraGear 27 inch QHD gaming monitor 180Hz"))
        assertEquals(DealCategory.MOBILE_TABLETS, c("Samsung Galaxy S26 Ultra 512GB"))
        assertEquals(DealCategory.MOBILE_TABLETS, c("Anker GaN Charger 65W"))
        assertEquals(DealCategory.NETWORKING, c("TP-Link Deco BE65 Wi-Fi 7 Mesh System"))
        assertEquals(DealCategory.TV_ENTERTAINMENT, c("Samsung 65 inch Neo QLED Smart TV"))
        assertEquals(DealCategory.HOME_APPLIANCES, c("Roborock S8 Robot Vacuum"))
        assertEquals(DealCategory.CAR, c("70mai 4K Dash Cam"))
        assertEquals(DealCategory.CAR, c("Baseus Car Charger 100W"))
        assertEquals(DealCategory.PERFUME_CARE, c("Dior Sauvage Eau de Parfum 100ml"))
        assertEquals(DealCategory.FASHION_SPORT, c("Nike Pegasus 41 Running Shoes"))
        assertEquals(DealCategory.GENERAL, c("Noon promo code 15% off"))
        assertEquals(DealCategory.GENERAL, c("Something unrelated"))
        assertEquals(DealCategory.VR, CategoryClassifier.suggest("quest 3"))
        assertNull(CategoryClassifier.suggest(""))
    }

    private fun deal(title: String, priceSar: Double) = DealItem(
        id = title, uiKey = title, title = title, storeId = "s", storeNameAr = "s", url = "https://x/$title",
        liveSearchUrl = "https://x", imageUrl = null, isDomestic = true, originalPrice = priceSar,
        originalCurrency = "SAR", wasPriceOriginal = null, wasPriceSar = null,
        breakdown = LandedCostBreakdown(priceSar, 0.0, 0.0, 0.0, priceSar),
        discountPercent = 0, badge = DealBadgeType.NEW_TRACKED, category = DealCategory.GENERAL
    )
}
