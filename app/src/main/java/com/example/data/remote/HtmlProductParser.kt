package com.example.data.remote

import com.example.data.local.StoreEntity
import com.example.domain.engine.QueryAndFilterEngine
import com.example.domain.model.RawScrapedListing
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Extracts real product listings from live store HTML via:
 * 1) Schema.org Product JSON-LD (<script type="application/ld+json">)
 * 2) Store-specific DOM selectors & __NEXT_DATA__ payloads across all 16 supported stores
 * 3) OpenGraph / Meta & generic product card heuristics for custom URLs
 */
object HtmlProductParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val RATING_REGEX = Regex("""([3-5]\.[0-9])""")
    private val ORDERS_REGEX = Regex("""([0-9,]+)\+?\s*(?:sold|orders?|طلب|مبيعات)""", RegexOption.IGNORE_CASE)

    fun isBotBlocked(statusCode: Int, html: String): Boolean {
        if (statusCode in listOf(403, 429, 503)) return true
        if (html.length < 500) return true
        val lower = html.lowercase()
        val markers = listOf(
            "robot check",
            "enter the characters you see below",
            "cf-browser-verification",
            "attention required! | cloudflare",
            "just a moment...",
            "px-captcha",
            "verify you are human",
            "access denied",
            "enable javascript and cookies to continue"
        )
        return markers.any { it in lower }
    }

    fun parseListings(html: String, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        if (html.isBlank()) return emptyList()
        return try {
            val safeHtml = if (html.length > 3_000_000) html.substring(0, 3_000_000) else html
            val doc = Jsoup.parse(safeHtml, baseUrl)
            val results = mutableListOf<RawScrapedListing>()

            // 1. Schema.org Product JSON-LD
            results += extractFromJsonLd(doc, store, baseUrl)

            // 2. Store-specific extractors
            results += when (store.id) {
                "amazon_sa", "amazon_us", "amazon_ae", "amazon_uk", "amazon_de" -> extractAmazon(doc, store, baseUrl)
                "noon_sa" -> extractNoon(doc, store, baseUrl)
                "jarir", "stc_mystore", "elecrow" -> extractMagento(doc, store, baseUrl)
                "extra" -> extractExtra(doc, store, baseUrl)
                "q_store", "aleph_ksa", "infiniarc", "ameridroid", "geeks_valley", "pcd_sa", "electro_sa",
                "the_pi_hut", "pimoroni" -> extractShopifyOrWoo(doc, store, baseUrl)
                "samsung_sa" -> extractSamsung(doc, store, baseUrl)
                "virgin_sa", "xcite_sa" -> extractCommerceTiles(doc, store, baseUrl)
                "carrefour_sa", "panda_sa" -> extractCarrefour(doc, store, baseUrl)
                "rs_sa" -> extractRsComponents(doc, store, baseUrl)
                "microless" -> extractMicroless(doc, store, baseUrl)
                "aliexpress" -> extractAliExpress(doc, store, baseUrl)
                "newegg" -> extractNewegg(doc, store, baseUrl)
                else -> emptyList()
            }

            // 3. Embedded __NEXT_DATA__ deep extraction for modern React/Next.js storefronts
            if (results.isEmpty()) {
                results += extractFromNextData(doc, store, baseUrl)
            }

            // 4. OpenGraph / product meta tags (great for direct product URLs)
            if (results.isEmpty() || store.isDirectProductUrl) {
                extractMetaProduct(doc, store, baseUrl)?.let { results += it }
            }

            // 5. Generic card heuristics
            if (results.isEmpty()) {
                results += extractGenericProductCards(doc, store, baseUrl)
            }

            results
                .filter { it.title.isNotBlank() && it.priceOriginal > 0.0 && it.url.startsWith("http") }
                .distinctBy { "${it.storeId}|${it.title.lowercase().take(50)}|${it.priceOriginal}|${it.url}" }
                .take(30)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun extractFromJsonLd(
        doc: Document,
        store: StoreEntity,
        baseUrl: String
    ): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val scripts = doc.select("script[type=application/ld+json]")
        for (script in scripts) {
            val raw = script.data().trim()
            if (raw.isBlank()) continue
            try {
                val root = json.parseToJsonElement(raw)
                collectJsonLdProducts(root, store, baseUrl, out)
            } catch (_: Exception) {
            }
        }
        return out
    }

    private fun collectJsonLdProducts(
        element: JsonElement,
        store: StoreEntity,
        baseUrl: String,
        out: MutableList<RawScrapedListing>
    ) {
        when (element) {
            is JsonArray -> element.forEach { collectJsonLdProducts(it, store, baseUrl, out) }
            is JsonObject -> {
                val type = element["@type"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
                if (type.contains("product")) {
                    val name = element["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val image = when (val imgEl = element["image"]) {
                        is JsonArray -> imgEl.firstOrNull()?.jsonPrimitive?.contentOrNull
                        is JsonObject -> imgEl["url"]?.jsonPrimitive?.contentOrNull
                        else -> imgEl?.jsonPrimitive?.contentOrNull
                    }
                    val offers = element["offers"]
                    val offerObj = when (offers) {
                        is JsonArray -> offers.firstOrNull()?.jsonObject
                        is JsonObject -> offers
                        else -> null
                    }
                    val price = offerObj?.get("price")?.jsonPrimitive?.doubleOrNull
                        ?: offerObj?.get("lowPrice")?.jsonPrimitive?.doubleOrNull
                        ?: offerObj?.get("price")?.jsonPrimitive?.contentOrNull?.let(::parsePrice)
                    val currency = offerObj?.get("priceCurrency")?.jsonPrimitive?.contentOrNull
                        ?.uppercase()?.takeIf { it.length == 3 } ?: store.currencyCode
                    val url = offerObj?.get("url")?.jsonPrimitive?.contentOrNull
                        ?: element["url"]?.jsonPrimitive?.contentOrNull
                        ?: baseUrl
                    val availability = offerObj?.get("availability")?.jsonPrimitive?.contentOrNull
                    val rating = element["aggregateRating"]?.jsonObject
                        ?.get("ratingValue")?.jsonPrimitive?.doubleOrNull

                    if (name.isNotBlank() && price != null && price > 0.0) {
                        out += RawScrapedListing(
                            storeId = store.id,
                            title = name,
                            url = normalizeUrl(url, baseUrl),
                            imageUrl = image?.let { normalizeUrl(it, baseUrl) },
                            priceOriginal = price,
                            currencyCode = currency,
                            sellerRating = rating,
                            availability = availability
                        )
                    }
                }
                element["@graph"]?.let { collectJsonLdProducts(it, store, baseUrl, out) }
                element["itemListElement"]?.let { collectJsonLdProducts(it, store, baseUrl, out) }
                element["item"]?.let { collectJsonLdProducts(it, store, baseUrl, out) }
            }
            else -> Unit
        }
    }

    private fun originOf(baseUrl: String): String =
        Regex("""^(https?://[^/]+)""").find(baseUrl)?.groupValues?.get(1).orEmpty()

    private fun cardImage(card: Element, baseUrl: String): String? =
        card.selectFirst("img")?.let { img ->
            img.attr("data-src").ifBlank { img.attr("src") }.ifBlank { img.attr("srcset").substringBefore(" ") }
        }?.takeIf { it.isNotBlank() && !it.startsWith("data:") }?.let { normalizeUrl(it, baseUrl) }

    private fun cardHref(card: Element, preferred: Element?, baseUrl: String): String {
        val raw = (if (card.tagName() == "a") card else null)?.attr("href")
            ?: preferred?.takeIf { it.tagName() == "a" }?.attr("href")
            ?: card.selectFirst("a[href]")?.attr("href")
        return raw?.takeIf { it.isNotBlank() }?.let { normalizeUrl(it, baseUrl) } ?: baseUrl
    }

    private fun cardTitle(card: Element, selectors: String): Pair<Element, String>? {
        val el = card.selectFirst(selectors) ?: return null
        val text = el.attr("title").ifBlank { el.text() }.trim()
        return if (text.length >= 4) el to text else null
    }

    private fun extractAmazon(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val origin = originOf(baseUrl)
        val cards = doc.select("div[data-component-type=s-search-result], div.s-result-item[data-asin]")
        for (card in cards) {
            val asin = card.attr("data-asin")
            if (asin.isBlank()) continue
            val title = card.selectFirst("h2 span")?.text()?.trim()?.takeIf { it.length >= 4 }
                ?: card.selectFirst("h2")?.attr("aria-label")?.trim()?.takeIf { it.length >= 4 }
                ?: card.selectFirst("h2")?.text()?.trim()?.takeIf { it.length >= 4 }
                ?: continue
            val hrefRaw = card.selectFirst("h2 a, a.a-link-normal[href*='/dp/'], a[href*='/dp/']")?.attr("href")
            val href = hrefRaw?.takeIf { it.isNotBlank() }?.let { normalizeUrl(it, baseUrl) }
                ?: "$origin/dp/$asin"
            // Main buy-box price only — never "other offers", per-month, or coupon figures
            val priceText = card.selectFirst("[data-cy=price-recipe] .a-price:not(.a-text-price) .a-offscreen")?.text()
                ?: card.selectFirst(".a-price[data-a-size=xl] .a-offscreen, .a-price[data-a-size=l] .a-offscreen")?.text()
                ?: card.select(".a-price:not(.a-text-price) .a-offscreen")
                    .firstOrNull { !isNonPriceElement(it, card) }?.text()
                ?: continue
            val price = parsePrice(priceText) ?: parsePlainNumber(priceText) ?: continue
            val wasPrice = card.selectFirst(".a-price.a-text-price .a-offscreen")?.text()?.let(::parsePlainNumber)
                ?.takeIf { it > price }
            val imageUrl = card.selectFirst("img.s-image")?.attr("src")?.let { normalizeUrl(it, baseUrl) }

            out += RawScrapedListing(
                storeId = store.id,
                title = title,
                url = href,
                imageUrl = imageUrl,
                priceOriginal = price,
                currencyCode = store.currencyCode,
                wasPriceOriginal = wasPrice
            )
        }
        if (out.isEmpty()) {
            val productTitle = doc.selectFirst("#productTitle")?.text()?.trim()
            val priceText = doc.selectFirst("#corePriceDisplay_desktop_feature_div .priceToPay .a-offscreen, #corePrice_feature_div .a-price .a-offscreen, .priceToPay .a-offscreen, #corePriceDisplay_desktop_feature_div .a-price .a-offscreen")?.text()
            val price = priceText?.let { parsePrice(it) ?: parsePlainNumber(it) }
            if (!productTitle.isNullOrBlank() && price != null) {
                val wasPrice = doc.selectFirst(".basisPrice .a-offscreen")?.text()?.let(::parsePlainNumber)
                val img = doc.selectFirst("#landingImage")?.attr("src")?.let { normalizeUrl(it, baseUrl) }
                out += RawScrapedListing(
                    storeId = store.id,
                    title = productTitle,
                    url = baseUrl,
                    imageUrl = img,
                    priceOriginal = price,
                    currencyCode = store.currencyCode,
                    wasPriceOriginal = wasPrice
                )
            }
        }
        return out
    }

    private fun extractNoon(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        doc.selectFirst("script#__NEXT_DATA__")?.data()?.let { raw ->
            try {
                val root = json.parseToJsonElement(raw)
                val hits = findJsonArraysByKey(root, "hits")
                for (hit in hits) {
                    val obj = hit as? JsonObject ?: continue
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.length >= 4 } ?: continue
                    val sku = obj["sku"]?.jsonPrimitive?.contentOrNull
                    if (sku.isNullOrBlank()) continue // non-product hits (banners, brands, suggestions)
                    val listPrice = jsonNumber(obj["price"])
                    val salePrice = jsonNumber(obj["sale_price"])
                    val price = (salePrice?.takeIf { it > 0.0 } ?: listPrice) ?: continue
                    val wasPrice = listPrice?.takeIf { it > price }
                    val urlSlug = obj["url"]?.jsonPrimitive?.contentOrNull
                    val imgKey = obj["image_key"]?.jsonPrimitive?.contentOrNull
                    val itemUrl = when {
                        !urlSlug.isNullOrBlank() -> "https://www.noon.com/saudi-en/$urlSlug/$sku/p/"
                        else -> "https://www.noon.com/saudi-en/$sku/p/"
                    }
                    val imageUrl = imgKey?.let { "https://f.nooncdn.com/p/$it.jpg" }
                    out += RawScrapedListing(
                        storeId = store.id,
                        title = name,
                        url = itemUrl,
                        imageUrl = imageUrl,
                        priceOriginal = price,
                        currencyCode = store.currencyCode,
                        wasPriceOriginal = wasPrice
                    )
                }
            } catch (_: Exception) {
            }
        }
        if (out.isNotEmpty()) return out

        val cards = doc.select(
            "[data-qa=product-box], [data-qa^=product-block], [class*=ProductBoxLinkHandler], [class*=productContainer]"
        ).ifEmpty { doc.select("a[href*='/p/']") }
        for (card in cards) {
            val (titleEl, title) = cardTitle(
                card,
                "[data-qa=product-name], [class*=productTitle], [class*=ProductDetailsSection_title], [class*=title], h2, h3"
            ) ?: continue
            // noon shows "SAR 6,999", plus Tabby/Tamara "SAR 583/mo", cashback and "-18%" badges in the same card
            val price = extractCardPrice(
                card,
                "[data-qa=product-price] strong, [data-qa=product-price] [class*=amount], [data-qa=product-price], " +
                    "strong[class*=amount], [class*=sellingPrice], [class*=Price_amount], [class*=price] strong, [class*=price]"
            ) ?: continue
            out += RawScrapedListing(
                storeId = store.id,
                title = title,
                url = cardHref(card, titleEl, baseUrl),
                imageUrl = cardImage(card, baseUrl),
                priceOriginal = price,
                currencyCode = store.currencyCode,
                wasPriceOriginal = extractCardOldPrice(card)?.takeIf { it > price }
            )
        }
        return out
    }

    private fun extractMagento(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select(".product-item, .product-tile, li.item.product, [class*=product-card], [class*=ProductCard]")
        for (card in cards) {
            val (titleEl, title) = cardTitle(
                card,
                ".product-item-link, .product-item-name, .product-title, [class*=product-title], [class*=productTitle], h2, h3"
            ) ?: continue
            val price = extractCardPrice(
                card,
                ".special-price .price, [data-price-type=finalPrice] .price, .price-final_price .price, " +
                    ".price-box .price, [class*=price__current], [class*=final-price], .price, [class*=price]"
            ) ?: continue
            out += RawScrapedListing(
                storeId = store.id,
                title = title,
                url = cardHref(card, titleEl, baseUrl),
                imageUrl = cardImage(card, baseUrl),
                priceOriginal = price,
                currencyCode = store.currencyCode,
                wasPriceOriginal = extractCardOldPrice(card)?.takeIf { it > price }
            )
        }
        return out
    }

    private fun extractExtra(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select(".c-product-card, .product-tile, [class*=product-item], [class*=ProductCard], [class*=product-card]")
        for (card in cards) {
            val (titleEl, title) = cardTitle(
                card,
                ".c-product-card__title, [class*=product-name], [class*=product-title], [class*=title], h2, h3"
            ) ?: continue
            val price = extractCardPrice(
                card,
                ".c-price__current, [class*=price__current], [class*=selling], [class*=sale-price], .price, [class*=price]"
            ) ?: continue
            out += RawScrapedListing(
                storeId = store.id,
                title = title,
                url = cardHref(card, titleEl, baseUrl),
                imageUrl = cardImage(card, baseUrl),
                priceOriginal = price,
                currencyCode = store.currencyCode,
                wasPriceOriginal = extractCardOldPrice(card)?.takeIf { it > price }
            )
        }
        return out
    }

    private fun extractShopifyOrWoo(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select(
            ".card-wrapper, .product-card, .grid__item .card, .product-item, li.product, .product-grid-item, " +
                "[class*=product-card], [class*=productCard], .grid-product"
        )
        for (card in cards) {
            val (titleEl, title) = cardTitle(
                card,
                ".card__heading a, .card__heading, .product-card__title, .woocommerce-loop-product__title, " +
                    "[class*=product-title], [class*=product__title], h2, h3, a[href*='/products/']"
            ) ?: continue
            val price = extractCardPrice(
                card,
                ".price-item--sale, .price__sale .price-item, .price ins .amount, .price ins, " +
                    ".price-item--regular, .woocommerce-Price-amount, .price, [class*=price]"
            ) ?: continue
            out += RawScrapedListing(
                storeId = store.id,
                title = title,
                url = cardHref(card, titleEl, baseUrl),
                imageUrl = cardImage(card, baseUrl),
                priceOriginal = price,
                currencyCode = store.currencyCode,
                wasPriceOriginal = extractCardOldPrice(card)?.takeIf { it > price }
            )
        }
        return out
    }

    private fun extractSamsung(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select(
            ".result-item, .product-card, .pd-g-product-card, [class*=product-card], [class*=search-result], [class*=ProductCard]"
        )
        for (card in cards) {
            val (titleEl, title) = cardTitle(
                card,
                "[class*=product-card__name], [class*=card__name], .result-title, h2, h3, [class*=name], [class*=title]"
            ) ?: continue
            val price = extractCardPrice(
                card,
                "[class*=price-current], [class*=promotion-price], [class*=price__current], [class*=current-price], [class*=price]"
            ) ?: continue
            out += RawScrapedListing(
                storeId = store.id,
                title = title,
                url = cardHref(card, titleEl, baseUrl),
                imageUrl = cardImage(card, baseUrl),
                priceOriginal = price,
                currencyCode = store.currencyCode,
                wasPriceOriginal = extractCardOldPrice(card)?.takeIf { it > price }
            )
        }
        return out
    }

    private fun extractCommerceTiles(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select(
            ".product__list--item, .product-list__item, .product-tile, .product-item, [class*=ProductTile], " +
                "[class*=product-card], [class*=productCard]"
        )
        for (card in cards) {
            val (titleEl, title) = cardTitle(
                card,
                ".product__title, .product-list__name, [class*=product-name], .name, h2, h3, [class*=title]"
            ) ?: continue
            val price = extractCardPrice(
                card,
                "[class*=price--current], [class*=currentPrice], [class*=price__value], [class*=price__number], .price, [class*=price]"
            ) ?: continue
            out += RawScrapedListing(
                storeId = store.id,
                title = title,
                url = cardHref(card, titleEl, baseUrl),
                imageUrl = cardImage(card, baseUrl),
                priceOriginal = price,
                currencyCode = store.currencyCode,
                wasPriceOriginal = extractCardOldPrice(card)?.takeIf { it > price }
            )
        }
        return out
    }

    private fun extractCarrefour(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select("[data-testid=product_card], [data-testid*=product-card], [class*=ProductCard], article")
        for (card in cards) {
            val (titleEl, title) = cardTitle(
                card,
                "a[data-testid=product_name], [data-testid*=product_name], [data-testid*=product-name], h2, h3, [class*=name]"
            ) ?: continue
            val price = extractCardPrice(
                card,
                "[data-testid=product_price], [data-testid*=price], [class*=price]"
            ) ?: continue
            out += RawScrapedListing(
                storeId = store.id,
                title = title,
                url = cardHref(card, titleEl, baseUrl),
                imageUrl = cardImage(card, baseUrl),
                priceOriginal = price,
                currencyCode = store.currencyCode,
                wasPriceOriginal = extractCardOldPrice(card)?.takeIf { it > price }
            )
        }
        return out
    }

    private fun extractRsComponents(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select("[data-qa=product-tile], [class*=ProductCard], .product-tile, article")
        for (card in cards) {
            val title = card.selectFirst("[data-qa=product-tile-title], a[href*='/web/p/'], h2, h3")?.text()?.trim() ?: continue
            if (title.length < 4) continue
            val price = card.selectFirst("[data-qa=product-tile-price], [class*=price]")?.text()?.let(::parsePrice) ?: continue
            val hrefRaw = card.selectFirst("a[href*='/web/p/'], a")?.attr("href").orEmpty()
            val href = if (hrefRaw.isNotBlank()) normalizeUrl(hrefRaw, baseUrl) else baseUrl
            val img = card.selectFirst("img")?.let { it.attr("data-src").ifBlank { it.attr("src") } }
                ?.takeIf { it.isNotBlank() }?.let { normalizeUrl(it, baseUrl) }
            out += RawScrapedListing(
                storeId = store.id,
                title = title,
                url = href,
                imageUrl = img,
                priceOriginal = price,
                currencyCode = store.currencyCode
            )
        }
        return out
    }

    private fun extractMicroless(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select(".product-item, .product, .product-grid-item, [class*=product-item]")
        for (card in cards) {
            val titleEl = card.selectFirst(".product-title a, .product-title, h2, h3, .name a") ?: continue
            val title = titleEl.text().trim()
            if (title.length < 4) continue
            val priceText = card.selectFirst(".price-new, .product-price, .price, [class*=price]")?.text() ?: continue
            val price = parsePrice(priceText) ?: continue
            val wasPrice = card.selectFirst(".price-old, del, s")?.text()?.let(::parsePrice)
            val currency = if (priceText.contains("$") || priceText.contains("USD", ignoreCase = true)) {
                "USD"
            } else {
                store.currencyCode
            }
            val hrefRaw = (if (titleEl.tagName() == "a") titleEl else card.selectFirst("a"))?.attr("href").orEmpty()
            val href = if (hrefRaw.isNotBlank()) normalizeUrl(hrefRaw, baseUrl) else baseUrl
            val img = card.selectFirst("img")?.let { it.attr("data-src").ifBlank { it.attr("src") } }
                ?.takeIf { it.isNotBlank() }?.let { normalizeUrl(it, baseUrl) }
            out += RawScrapedListing(
                storeId = store.id,
                title = title,
                url = href,
                imageUrl = img,
                priceOriginal = price,
                currencyCode = currency,
                wasPriceOriginal = wasPrice
            )
        }
        return out
    }

    private fun extractAliExpress(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select("[class*=search-card-item], [class*=list--gallery] > div, a[href*='/item/']")
        for (card in cards) {
            val fullText = card.text()
            val title = card.selectFirst("h1, h3, [class*=title]")?.text()?.trim()
                ?.takeIf { it.length >= 6 } ?: continue
            val priceText = card.selectFirst("[class*=price-sale], [class*=multi--price-sale], [class*=price]")?.text()
                ?: fullText
            val price = parsePrice(priceText) ?: continue
            val wasPrice = card.selectFirst("[class*=price-original], del, s")?.text()?.let(::parsePrice)
            val anchor = if (card.tagName() == "a") card else card.selectFirst("a[href*='/item/'], a")
            val hrefRaw = anchor?.attr("href").orEmpty()
            val href = if (hrefRaw.isNotBlank()) normalizeUrl(hrefRaw, baseUrl) else baseUrl
            val img = card.selectFirst("img")?.attr("src")?.takeIf { it.isNotBlank() }?.let { normalizeUrl(it, baseUrl) }

            val badge = when {
                fullText.contains("Choice", ignoreCase = true) -> "Choice"
                fullText.contains("Official Store", ignoreCase = true) -> "Official Store"
                fullText.contains("Brand+", ignoreCase = true) -> "Brand+"
                else -> null
            }
            val rating = RATING_REGEX.find(fullText)?.groupValues?.get(1)?.toDoubleOrNull()
            val orders = ORDERS_REGEX.find(fullText)?.groupValues?.get(1)
                ?.replace(",", "")?.toIntOrNull()

            out += RawScrapedListing(
                storeId = store.id,
                title = title,
                url = href,
                imageUrl = img,
                priceOriginal = price,
                currencyCode = store.currencyCode,
                wasPriceOriginal = wasPrice,
                sellerBadge = badge,
                sellerRating = rating,
                sellerOrders = orders
            )
        }
        return out
    }

    private fun extractNewegg(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select(".item-cell, .item-container")
        for (card in cards) {
            val title = card.selectFirst(".item-title")?.text()?.trim() ?: continue
            val price = card.selectFirst(".price-current")?.text()?.let(::parsePrice) ?: continue
            val wasPrice = card.selectFirst(".price-was")?.text()?.let(::parsePrice)
            val hrefRaw = card.selectFirst(".item-title")?.attr("href").orEmpty()
            val href = if (hrefRaw.isNotBlank()) normalizeUrl(hrefRaw, baseUrl) else baseUrl
            val img = card.selectFirst(".item-img img")?.attr("src")?.takeIf { it.isNotBlank() }?.let { normalizeUrl(it, baseUrl) }
            out += RawScrapedListing(
                storeId = store.id,
                title = title,
                url = href,
                imageUrl = img,
                priceOriginal = price,
                currencyCode = store.currencyCode,
                wasPriceOriginal = wasPrice
            )
        }
        return out
    }

    private fun extractFromNextData(
        doc: Document,
        store: StoreEntity,
        baseUrl: String
    ): List<RawScrapedListing> {
        val raw = doc.selectFirst("script#__NEXT_DATA__")?.data() ?: return emptyList()
        val out = mutableListOf<RawScrapedListing>()
        try {
            val root = json.parseToJsonElement(raw)
            collectProductLikeJsonObjects(root, store, baseUrl, out)
        } catch (_: Exception) {
        }
        return out.take(25)
    }

    private fun collectProductLikeJsonObjects(
        element: JsonElement,
        store: StoreEntity,
        baseUrl: String,
        out: MutableList<RawScrapedListing>
    ) {
        if (out.size >= 25) return
        when (element) {
            is JsonArray -> element.forEach { collectProductLikeJsonObjects(it, store, baseUrl, out) }
            is JsonObject -> {
                val title = (element["name"] ?: element["title"] ?: element["productName"])
                    ?.jsonPrimitive?.contentOrNull?.trim()
                val priceEl = element["salePrice"] ?: element["sale_price"] ?: element["price"] ?: element["finalPrice"]
                val price = when (priceEl) {
                    is JsonObject -> priceEl["value"]?.jsonPrimitive?.doubleOrNull
                        ?: priceEl["amount"]?.jsonPrimitive?.doubleOrNull
                        ?: priceEl["price"]?.jsonPrimitive?.doubleOrNull
                    else -> priceEl?.jsonPrimitive?.doubleOrNull
                        ?: priceEl?.jsonPrimitive?.contentOrNull?.let(::parsePrice)
                }
                if (!title.isNullOrBlank() && title.length >= 6 && price != null && price > 0.0) {
                    val urlField = (element["url"] ?: element["slug"] ?: element["link"])?.jsonPrimitive?.contentOrNull
                    val imgField = (element["image"] ?: element["imageUrl"] ?: element["thumbnail"])?.jsonPrimitive?.contentOrNull
                    out += RawScrapedListing(
                        storeId = store.id,
                        title = title,
                        url = urlField?.let { normalizeUrl(it, baseUrl) } ?: baseUrl,
                        imageUrl = imgField?.let { normalizeUrl(it, baseUrl) },
                        priceOriginal = price,
                        currencyCode = store.currencyCode
                    )
                }
                for ((_, v) in element) {
                    if (v is JsonObject || v is JsonArray) {
                        collectProductLikeJsonObjects(v, store, baseUrl, out)
                    }
                }
            }
            else -> Unit
        }
    }

    private fun extractMetaProduct(
        doc: Document,
        store: StoreEntity,
        baseUrl: String
    ): RawScrapedListing? {
        val title = doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?: doc.selectFirst("h1")?.text()?.trim()
            ?: doc.title().trim()
        val priceStr = doc.selectFirst("meta[property=product:price:amount]")?.attr("content")
            ?: doc.selectFirst("meta[itemprop=price]")?.attr("content")
            ?: doc.selectFirst("[itemprop=price]")?.attr("content")
            ?: doc.selectFirst("[itemprop=price]")?.text()
        val price = priceStr?.let(::parsePrice) ?: return null
        val currency = doc.selectFirst("meta[property=product:price:currency]")?.attr("content")
            ?.uppercase()?.takeIf { it.length == 3 } ?: store.currencyCode
        val img = doc.selectFirst("meta[property=og:image]")?.attr("content")?.takeIf { it.isNotBlank() }
        return RawScrapedListing(
            storeId = store.id,
            title = title,
            url = baseUrl,
            imageUrl = img?.let { normalizeUrl(it, baseUrl) },
            priceOriginal = price,
            currencyCode = currency
        )
    }

    private fun extractGenericProductCards(
        doc: Document,
        store: StoreEntity,
        baseUrl: String
    ): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select("article, [class*=product], [class*=card], [class*=item]")
        for (card in cards.take(80)) {
            val (titleEl, title) = cardTitle(card, "h2, h3, h4, [class*=title], [class*=name]") ?: continue
            if (title.length < 5 || title.length > 220) continue
            val price = extractCardPrice(card, "[itemprop=price], [class*=price], .price") ?: continue
            out += RawScrapedListing(
                storeId = store.id,
                title = title,
                url = cardHref(card, titleEl, baseUrl),
                imageUrl = cardImage(card, baseUrl),
                priceOriginal = price,
                currencyCode = store.currencyCode,
                wasPriceOriginal = extractCardOldPrice(card)?.takeIf { it > price }
            )
        }
        return out
    }

    // Currency markers that make an adjacent number a real price.
    private val CURRENCY_PREFIX_REGEX = Regex(
        """(?:sar|s\.r|sr|ر\.?\s?س|ريال|usd|us\$|\$|aed|د\.?\s?إ|درهم|eur|€|gbp|£)\s*$"""
    )
    private val CURRENCY_SUFFIX_REGEX = Regex(
        """^\s*(?:sar|s\.r|sr|ر\.?\s?س|ريال|usd|\$|aed|د\.?\s?إ|درهم|eur|€|gbp|£)"""
    )
    private val PRICE_NUMBER_REGEX = Regex("""\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?""")

    // Number followed by these is NOT the item price: "18%", "SAR 583/month", "x 4", "1,200 points", "18 Dec"
    private val REJECT_AFTER_REGEX = Regex(
        """^\s*(?:%|٪|/|per\b|a\s+month|month|mo\b|mos\b|monthly|شهر|شهري|بالشهر|x\b|×|payments?\b|installments?\b|دفعات|أقساط|اقساط|قسط|""" +
            """points?\b|pts\b|نقطة|نقاط|cashback|كاش|off\b|خصم|reviews?\b|ratings?\b|تقييم|مراجع|sold\b|orders?\b|طلب|مبيع|""" +
            """items?\b|pcs\b|قطع|days?\b|يوم|أيام|ايام|hours?\b|hrs?\b|ساع|mins?\b|دقيق|""" +
            """jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|يناير|فبراير|مارس|أبريل|ابريل|مايو|يونيو|يوليو|أغسطس|اغسطس|سبتمبر|أكتوبر|اكتوبر|نوفمبر|ديسمبر|""" +
            """gb\b|tb\b|mah\b|w\b|hz\b|inch|"|mp\b)""",
        RegexOption.IGNORE_CASE
    )

    // Number preceded by these is NOT the item price: "Save SAR 500", "4 payments of SAR 1,750", "Earn 18 points", "Delivery SAR 18", "Was 7,999"
    private val REJECT_BEFORE_REGEX = Regex(
        """(?:\bsave|\bsaving|وفر|توفير|cashback|كاش\s?باك|استرداد|\bearn|اكسب|احصل\s+على|\bpoints?|نقاط|\boff|خصم|""" +
            """delivery|\bshipping|توصيل|شحن|\bfee|رسوم|payments?\s+of|installments?\s+of|\bof|دفعات|أقساط|اقساط|قسط|شهري|""" +
            """\bby|\bx|×|\brated|تقييم|\bwas|\bbefore|كان|قبل|\bmonthly)\s*$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Context-aware price parser: skips installment, cashback, points, %-discount, delivery-date and "was" numbers,
     * and prefers numbers adjacent to a currency marker (SAR / ر.س / ريال / $ / AED ...).
     */
    fun parsePrice(raw: String): Double? {
        val text = QueryAndFilterEngine.normalizeDigits(raw)
            .replace('\u066C', ',') // Arabic thousands separator ٬
            .replace('\u066B', '.') // Arabic decimal separator ٫
            .replace('\u00A0', ' ')
            .lowercase()
            .let(::normalizeEuropeanDecimals)
        if (text.isBlank()) return null

        var firstPlain: Double? = null
        var prevNumberEnd = 0
        for (m in PRICE_NUMBER_REGEX.findAll(text)) {
            val start = m.range.first
            val endExcl = m.range.last + 1
            // Context before this number stops at the previous number ("SAR 583/month SAR 6,999")
            val before = text.substring(maxOf(prevNumberEnd, start - 28), start)
            prevNumberEnd = endExcl
            val afterRaw = text.substring(endExcl, minOf(text.length, endExcl + 24))

            // Numbers glued to letters are model numbers/specs ("s26", "5g", "256gb"), not prices
            val prevChar = text.getOrNull(start - 1)
            val nextChar = text.getOrNull(endExcl)
            val currencyBefore = CURRENCY_PREFIX_REGEX.containsMatchIn(before)
            val currencyAfter = CURRENCY_SUFFIX_REGEX.containsMatchIn(afterRaw)
            if (prevChar != null && prevChar.isLetterOrDigit() && !currencyBefore) continue
            if (nextChar != null && nextChar.isLetter() && !currencyAfter) continue

            // Look past an adjacent currency token for "/month", "points", etc.
            val after = CURRENCY_SUFFIX_REGEX.replaceFirst(afterRaw, "")
            if (REJECT_AFTER_REGEX.containsMatchIn(after)) continue
            val beforeNoCurrency = CURRENCY_PREFIX_REGEX.replace(before, "").trimEnd()
            if (REJECT_BEFORE_REGEX.containsMatchIn(beforeNoCurrency)) continue

            val value = m.value.replace(",", "").toDoubleOrNull()?.takeIf { it > 0.0 } ?: continue
            if (currencyBefore || currencyAfter) return value
            if (firstPlain == null) firstPlain = value
        }
        return firstPlain
    }

    /** "1.299,00 €" -> "1299.00 €" (only when the text is in euros, so "1,299" SAR stays a thousands separator). */
    private fun normalizeEuropeanDecimals(text: String): String {
        if (!text.contains('€') && !text.contains("eur")) return text
        return text
            .replace(Regex("""(\d{1,3}(?:\.\d{3})+),(\d{1,2})\b""")) { m ->
                m.groupValues[1].replace(".", "") + "." + m.groupValues[2]
            }
            .replace(Regex("""\b(\d+),(\d{2})\b""")) { m -> m.groupValues[1] + "." + m.groupValues[2] }
    }

    // Class-name tokens that mark an element as NOT the current selling price
    private val NON_PRICE_CLASS_TOKENS = setOf(
        "old", "was", "strike", "strikethrough", "striked", "crossed", "before", "compare",
        "installment", "installments", "instalment", "instalments", "tabby", "tamara", "emi", "monthly",
        "cashback", "points", "loyalty", "percent", "percentage", "delivery", "shipping", "rating",
        "ratings", "reviews", "saving", "savings", "secondary"
    )

    private fun isNonPriceElement(el: Element, card: Element): Boolean {
        var cur: Element? = el
        var depth = 0
        while (cur != null && depth < 6) {
            val tag = cur.tagName().lowercase()
            if (tag == "del" || tag == "s" || tag == "strike") return true
            if (hasNonPriceClass(cur)) return true
            if (cur == card) break
            cur = cur.parent()
            depth++
        }
        return false
    }

    /**
     * Picks the current selling price inside a product card, ignoring old/was, installment, cashback and badge elements.
     */
    private fun extractCardPrice(card: Element, selectors: String): Double? {
        card.select("[data-price-type=finalPrice][data-price-amount], [data-price-amount]")
            .firstOrNull { !isNonPriceElement(it, card) && it.attr("data-price-type") != "oldPrice" }
            ?.attr("data-price-amount")?.toDoubleOrNull()?.takeIf { it > 0.0 }
            ?.let { return it }
        // Selectors are tried in priority order (jsoup would otherwise return document order)
        for (selector in selectors.split(",").map { it.trim() }.filter { it.isNotEmpty() }) {
            for (el in card.select(selector)) {
                if (isNonPriceElement(el, card)) continue
                val content = el.attr("content").takeIf { it.isNotBlank() }
                val value = (content?.let(::parsePrice)) ?: parsePrice(sellingPriceText(el))
                if (value != null) return value
            }
        }
        return null
    }

    /** Element text without struck-through / old / installment / cashback children. */
    private fun sellingPriceText(el: Element): String {
        val copy = el.clone()
        copy.select("del, s, strike").remove()
        copy.select("*").filter { child -> child !== copy && hasNonPriceClass(child) }.forEach { it.remove() }
        return copy.text()
    }

    private fun hasNonPriceClass(el: Element): Boolean =
        (el.className() + " " + el.attr("data-qa") + " " + el.attr("data-testid"))
            .split(Regex("""[^A-Za-z]+|(?<=[a-z])(?=[A-Z])"""))
            .any { it.isNotBlank() && it.lowercase() in NON_PRICE_CLASS_TOKENS }

    private fun extractCardOldPrice(card: Element): Double? {
        return card.select(
            "[data-price-type=oldPrice][data-price-amount], .old-price .price, del, s, strike, " +
                "[class*=oldPrice], [class*=old-price], [class*=was-price], [class*=wasPrice], [class*=compare]"
        ).firstNotNullOfOrNull { el ->
            el.attr("data-price-amount").toDoubleOrNull() ?: el.text().let(::parsePlainNumber)
        }
    }

    // For strike-through prices: no context filtering, just the first sane number.
    private fun parsePlainNumber(raw: String): Double? {
        val text = QueryAndFilterEngine.normalizeDigits(raw).replace('\u066C', ',').replace('\u066B', '.')
        return PRICE_NUMBER_REGEX.find(text)?.value?.replace(",", "")?.toDoubleOrNull()?.takeIf { it > 0.0 }
    }

    private fun normalizeUrl(rawUrl: String, baseUrl: String): String {
        val trimmed = rawUrl.trim()
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> {
                val origin = Regex("""^(https?://[^/]+)""").find(baseUrl)?.groupValues?.get(1).orEmpty()
                if (origin.isNotBlank()) "$origin$trimmed" else baseUrl
            }
            else -> {
                val origin = Regex("""^(https?://[^/]+)""").find(baseUrl)?.groupValues?.get(1).orEmpty()
                if (origin.isNotBlank()) "$origin/$trimmed" else baseUrl
            }
        }
    }

    private fun jsonNumber(el: JsonElement?): Double? = when (el) {
        null -> null
        is JsonObject -> jsonNumber(el["value"] ?: el["amount"] ?: el["price"])
        is JsonArray -> null
        else -> el.jsonPrimitive.doubleOrNull ?: el.jsonPrimitive.contentOrNull?.let(::parsePlainNumber)
    }

    private fun findJsonArraysByKey(element: JsonElement, key: String): List<JsonElement> {
        val found = mutableListOf<JsonElement>()
        when (element) {
            is JsonObject -> {
                for ((k, v) in element) {
                    if (k == key && v is JsonArray) {
                        found.addAll(v)
                    } else {
                        found.addAll(findJsonArraysByKey(v, key))
                    }
                }
            }
            is JsonArray -> element.forEach { found.addAll(findJsonArraysByKey(it, key)) }
            else -> Unit
        }
        return found
    }
}
