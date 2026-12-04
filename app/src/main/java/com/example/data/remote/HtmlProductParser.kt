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

/**
 * Extracts real product listings from live store HTML via:
 * 1) Schema.org Product JSON-LD (<script type="application/ld+json">)
 * 2) Store-specific DOM selectors & __NEXT_DATA__ payloads across all 16 supported stores
 * 3) OpenGraph / Meta & generic product card heuristics for custom URLs
 */
object HtmlProductParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val PRICE_REGEX = Regex(
        """([0-9٠-٩]{1,3}(?:,[0-9٠-٩]{3})*(?:\.[0-9٠-٩]{1,2})?|[0-9٠-٩]+(?:\.[0-9٠-٩]{1,2})?)"""
    )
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
                "amazon_sa", "amazon_us", "amazon_ae" -> extractAmazon(doc, store, baseUrl)
                "noon_sa" -> extractNoon(doc, store, baseUrl)
                "jarir", "stc_mystore", "elecrow" -> extractMagento(doc, store, baseUrl)
                "extra" -> extractExtra(doc, store, baseUrl)
                "q_store", "aleph_ksa", "infiniarc", "ameridroid" -> extractShopifyOrWoo(doc, store, baseUrl)
                "samsung_sa" -> extractSamsung(doc, store, baseUrl)
                "virgin_sa", "xcite_sa" -> extractCommerceTiles(doc, store, baseUrl)
                "carrefour_sa" -> extractCarrefour(doc, store, baseUrl)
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

    private fun extractAmazon(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select("div[data-component-type=s-search-result]")
        for (card in cards) {
            val title = card.selectFirst("h2 span")?.text()?.trim()
                ?: card.selectFirst("h2 a")?.text()?.trim()
                ?: continue
            val hrefRaw = card.selectFirst("h2 a")?.attr("href")
                ?: card.selectFirst("a.a-link-normal")?.attr("href")
                ?: continue
            val href = normalizeUrl(hrefRaw, baseUrl)
            val priceText = card.selectFirst(".a-price:not(.a-text-price) .a-offscreen")?.text()
                ?: card.selectFirst(".a-price-whole")?.text()
                ?: continue
            val price = parsePrice(priceText) ?: continue
            val wasPrice = card.selectFirst(".a-price.a-text-price .a-offscreen")?.text()
                ?.let(::parsePrice)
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
            val priceText = doc.selectFirst("#corePriceDisplay_desktop_feature_div .a-price .a-offscreen, #corePrice_feature_div .a-price .a-offscreen, .priceToPay .a-offscreen")?.text()
            val price = priceText?.let(::parsePrice)
            if (!productTitle.isNullOrBlank() && price != null) {
                val wasPrice = doc.selectFirst(".basisPrice .a-offscreen")?.text()?.let(::parsePrice)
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
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: continue
                    val price = obj["sale_price"]?.jsonPrimitive?.doubleOrNull
                        ?: obj["price"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val wasPrice = obj["price"]?.jsonPrimitive?.doubleOrNull?.takeIf { it > price }
                    val urlSlug = obj["url"]?.jsonPrimitive?.contentOrNull
                    val sku = obj["sku"]?.jsonPrimitive?.contentOrNull
                    val imgKey = obj["image_key"]?.jsonPrimitive?.contentOrNull
                    val itemUrl = when {
                        !urlSlug.isNullOrBlank() && !sku.isNullOrBlank() -> "https://www.noon.com/saudi-en/$urlSlug/$sku/p/"
                        !sku.isNullOrBlank() -> "https://www.noon.com/saudi-en/$sku/p/"
                        else -> baseUrl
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

        val cards = doc.select("[data-qa=product-box], a[href*='/p/']")
        for (card in cards) {
            val title = card.selectFirst("[data-qa=product-name], h2, h3")?.text()?.trim() ?: continue
            val price = card.selectFirst("strong, [data-qa=product-price]")?.text()?.let(::parsePrice) ?: continue
            val hrefRaw = (if (card.tagName() == "a") card else card.selectFirst("a"))?.attr("href").orEmpty()
            val href = if (hrefRaw.isNotBlank()) normalizeUrl(hrefRaw, baseUrl) else baseUrl
            val img = card.selectFirst("img")?.attr("src")?.takeIf { it.isNotBlank() }?.let { normalizeUrl(it, baseUrl) }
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

    private fun extractMagento(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select(".product-item, .product-tile, li.item.product, [class*=product-card]")
        for (card in cards) {
            val titleEl = card.selectFirst(".product-item-link, .product-title, h2, h3") ?: continue
            val title = titleEl.text().trim()
            if (title.length < 4) continue
            val priceAttr = card.selectFirst("[data-price-amount]")?.attr("data-price-amount")?.toDoubleOrNull()
            val price = priceAttr ?: card.selectFirst(".price-box .price, .price, [class*=price]")?.text()?.let(::parsePrice) ?: continue
            val wasPrice = card.selectFirst(".old-price .price, del, s")?.text()?.let(::parsePrice)
            val hrefRaw = (if (titleEl.tagName() == "a") titleEl else card.selectFirst("a"))?.attr("href").orEmpty()
            val href = if (hrefRaw.isNotBlank()) normalizeUrl(hrefRaw, baseUrl) else baseUrl
            val img = card.selectFirst("img")?.let {
                it.attr("data-src").ifBlank { it.attr("src") }
            }?.takeIf { it.isNotBlank() }?.let { normalizeUrl(it, baseUrl) }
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

    private fun extractExtra(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select(".c-product-card, .product-tile, [class*=product-item], [class*=ProductCard]")
        for (card in cards) {
            val title = card.selectFirst(".c-product-card__title, .product-name, h2, h3")?.text()?.trim() ?: continue
            val price = card.selectFirst(".c-price__current, .price, [class*=price]")?.text()?.let(::parsePrice) ?: continue
            val wasPrice = card.selectFirst(".c-price__old, del, s")?.text()?.let(::parsePrice)
            val hrefRaw = card.selectFirst("a")?.attr("href").orEmpty()
            val href = if (hrefRaw.isNotBlank()) normalizeUrl(hrefRaw, baseUrl) else baseUrl
            val img = card.selectFirst("img")?.let { it.attr("data-src").ifBlank { it.attr("src") } }
                ?.takeIf { it.isNotBlank() }?.let { normalizeUrl(it, baseUrl) }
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

    private fun extractShopifyOrWoo(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select(
            ".card-wrapper, .product-card, .grid__item .card, .product-item, li.product, .product-grid-item, [class*=product-card]"
        )
        for (card in cards) {
            val titleEl = card.selectFirst(
                ".card__heading a, .card__heading, .product-card__title, .woocommerce-loop-product__title, h2, h3, a[href*='/products/']"
            ) ?: continue
            val title = titleEl.text().trim()
            if (title.length < 4) continue
            val priceText = card.selectFirst(
                ".price-item--sale, .price-item--regular, .price ins, .price, [class*=price]"
            )?.text() ?: continue
            val price = parsePrice(priceText) ?: continue
            val wasPrice = card.selectFirst(".price-item--regular s, .price del, s, del")?.text()?.let(::parsePrice)
            val hrefRaw = (if (titleEl.tagName() == "a") titleEl else card.selectFirst("a"))?.attr("href").orEmpty()
            val href = if (hrefRaw.isNotBlank()) normalizeUrl(hrefRaw, baseUrl) else baseUrl
            val img = card.selectFirst("img")?.let {
                it.attr("data-src").ifBlank { it.attr("src") }
            }?.takeIf { it.isNotBlank() }?.let { normalizeUrl(it, baseUrl) }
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

    private fun extractSamsung(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select(".result-item, .product-card, .pd-g-product-card, [class*=search-result]")
        for (card in cards) {
            val title = card.selectFirst("h2, h3, .result-title, [class*=title]")?.text()?.trim() ?: continue
            val price = card.selectFirst("[class*=price]")?.text()?.let(::parsePrice) ?: continue
            val hrefRaw = card.selectFirst("a")?.attr("href").orEmpty()
            val href = if (hrefRaw.isNotBlank()) normalizeUrl(hrefRaw, baseUrl) else baseUrl
            val img = card.selectFirst("img")?.attr("src")?.takeIf { it.isNotBlank() }?.let { normalizeUrl(it, baseUrl) }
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

    private fun extractCommerceTiles(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select(
            ".product__list--item, .product-tile, .product-item, [class*=ProductTile], [class*=product-card]"
        )
        for (card in cards) {
            val title = card.selectFirst(".product__title, .name, h2, h3, [class*=title]")?.text()?.trim() ?: continue
            if (title.length < 4) continue
            val price = card.selectFirst("[class*=price], .price")?.text()?.let(::parsePrice) ?: continue
            val wasPrice = card.selectFirst("del, s, [class*=was], [class*=old]")?.text()?.let(::parsePrice)
            val hrefRaw = card.selectFirst("a")?.attr("href").orEmpty()
            val href = if (hrefRaw.isNotBlank()) normalizeUrl(hrefRaw, baseUrl) else baseUrl
            val img = card.selectFirst("img")?.let { it.attr("data-src").ifBlank { it.attr("src") } }
                ?.takeIf { it.isNotBlank() }?.let { normalizeUrl(it, baseUrl) }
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

    private fun extractCarrefour(doc: Document, store: StoreEntity, baseUrl: String): List<RawScrapedListing> {
        val out = mutableListOf<RawScrapedListing>()
        val cards = doc.select("[data-testid=product_card], [class*=ProductCard], .css-1t6f0s8, article")
        for (card in cards) {
            val title = card.selectFirst("a[data-testid=product_name], h2, h3, [class*=name]")?.text()?.trim() ?: continue
            if (title.length < 4) continue
            val price = card.selectFirst("[data-testid=product_price], [class*=price]")?.text()?.let(::parsePrice) ?: continue
            val hrefRaw = card.selectFirst("a")?.attr("href").orEmpty()
            val href = if (hrefRaw.isNotBlank()) normalizeUrl(hrefRaw, baseUrl) else baseUrl
            val img = card.selectFirst("img")?.attr("src")?.takeIf { it.isNotBlank() }?.let { normalizeUrl(it, baseUrl) }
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
        for (card in cards.take(50)) {
            val titleEl = card.selectFirst("h2, h3, h4, [class*=title], [class*=name]") ?: continue
            val title = titleEl.text().trim()
            if (title.length < 5 || title.length > 220) continue
            val priceEl = card.selectFirst("[class*=price], .price") ?: continue
            val price = parsePrice(priceEl.text()) ?: continue
            val hrefRaw = card.selectFirst("a")?.attr("href").orEmpty()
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

    fun parsePrice(raw: String): Double? {
        val normalized = QueryAndFilterEngine.normalizeDigits(raw)
        val match = PRICE_REGEX.find(normalized) ?: return null
        return match.groupValues[1].replace(",", "").toDoubleOrNull()?.takeIf { it > 0.0 }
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
