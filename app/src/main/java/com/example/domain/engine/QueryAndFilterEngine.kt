package com.example.domain.engine

import com.example.domain.model.DealCategory
import com.example.domain.model.DealItem

data class ParsedQuery(
    val cleanQuery: String,
    val maxPriceSar: Double?,
    val expandedSearchQuery: String
)

/**
 * Handles Arabic-to-English query expansion, natural-language price extraction,
 * universal accessory/used-item exclusion, strict vs. loose spec matching,
 * AliExpress Seller Trust Guard, and cross-store suspiciously-low price filtering.
 */
object QueryAndFilterEngine {

    private val ARABIC_DIGIT_MAP = mapOf(
        '٠' to '0', '١' to '1', '٢' to '2', '٣' to '3', '٤' to '4',
        '٥' to '5', '٦' to '6', '٧' to '7', '٨' to '8', '٩' to '9'
    )

    private val PHRASE_TRANSLATIONS = listOf(
        "مكينة قهوة" to "coffee machine",
        "ماكينة قهوة" to "coffee machine",
        "آلة قهوة" to "coffee machine",
        "ساعة ذكية" to "smartwatch",
        "كرت شاشة" to "graphics card gpu",
        "بطاقة رسوميات" to "graphics card gpu",
        "بلايستيشن" to "playstation",
        "بلاي ستيشن" to "playstation",
        "اكس بوكس" to "xbox",
        "إكس بوكس" to "xbox",
        "لاب توب" to "laptop",
        "لابتوب" to "laptop",
        "مكنسة كهربائية" to "vacuum",
        "مكنسة لاسلكية" to "cordless vacuum",
        "معالج كمبيوتر" to "cpu processor",
        "راسبيري باي" to "raspberry pi",
        "شاشة محمولة" to "portable monitor",
        "شاشات محمولة" to "portable monitor",
        "كيبورد قابل للطي" to "foldable keyboard",
        "لوحة مفاتيح قابلة للطي" to "foldable keyboard",
        "كيبورد متنقل" to "mini keyboard",
        "لوحة مفاتيح متنقلة" to "mini keyboard",
        "ماك بوك" to "macbook",
        "بلاي ستيشن" to "playstation",
        "زد فولد" to "z fold",
        "زد فليب" to "z flip",
        "ستيم ديك" to "steam deck",
        "ون بلس" to "oneplus"
    )

    private val WORD_TRANSLATIONS = mapOf(
        "سامسونج" to "samsung",
        "جالكسي" to "galaxy",
        "جالاكسي" to "galaxy",
        "ايفون" to "iphone",
        "آيفون" to "iphone",
        "ابل" to "apple",
        "آبل" to "apple",
        "جوال" to "smartphone",
        "موبايل" to "smartphone",
        "هاتف" to "smartphone",
        "شاشة" to "monitor",
        "تلفزيون" to "tv",
        "تلفاز" to "tv",
        "مكنسة" to "vacuum",
        "سماعة" to "headset",
        "سماعات" to "headphones",
        "ساعة" to "watch",
        "مستعمل" to "used",
        "مجدد" to "refurbished",
        "قيقا" to "gb",
        "جيجا" to "gb",
        "تيرا" to "tb",
        "برو" to "pro",
        "الترا" to "ultra",
        "ألترا" to "ultra",
        "بلس" to "plus",
        "ميني" to "mini",
        "ماكس" to "max",
        "ديلونجي" to "delonghi",
        "دايسون" to "dyson",
        "سوني" to "sony",
        "نينتندو" to "nintendo",
        "سويتش" to "switch",
        "ايباد" to "ipad",
        "آيباد" to "ipad",
        "تابلت" to "tablet",
        "عطر" to "perfume",
        "قهوة" to "coffee",
        "ماك" to "mac",
        "ماكبوك" to "macbook",
        "شاومي" to "xiaomi",
        "هواوي" to "huawei",
        "لينوفو" to "lenovo",
        "اسوس" to "asus",
        "أسوس" to "asus",
        "لوجيتك" to "logitech",
        "راوتر" to "router",
        "كيبورد" to "keyboard",
        "ماوس" to "mouse",
        "طابعة" to "printer",
        "ثلاجة" to "refrigerator",
        "غسالة" to "washer",
        "مكيف" to "air conditioner",
        "سايبرديك" to "cyberdeck",
        "لابديك" to "lapdeck",
        "محول" to "hub",
        "هوب" to "hub",
        "ديكس" to "dex",
        "فولد" to "fold",
        "فليب" to "flip",
        "زد" to "z",
        "نوت" to "note",
        "بكسل" to "pixel",
        "بيكسل" to "pixel",
        "ايربودز" to "airpods",
        "إيربودز" to "airpods",
        "بادز" to "buds",
        "ريدمي" to "redmi",
        "ونبلس" to "oneplus",
        "قيمنق" to "gaming",
        "ألعاب" to "gaming"
    )

    // Always excluded unless explicitly requested in the search query
    private val ALWAYS_JUNK_KEYWORDS_EN = listOf(
        "case", "cover", "bumper", "pouch", "sleeve", "shell", "folio",
        "screen protector", "tempered glass", "privacy glass", "hydrogel", "film",
        "skin", "decal", "sticker", "empty box", "box only", "retail box", "manual",
        "user guide", "gift card", "voucher", "keycap", "ear tip", "earpad",
        "lens protector", "camera protector", "skin wrap", "dummy phone"
    )

    private val ALWAYS_JUNK_KEYWORDS_AR = listOf(
        "كفر", "جراب", "غلاف", "حافظة", "واقي شاشة", "حماية شاشة",
        "زجاج مقوى", "استيكر", "ستيكر", "ملصق", "علبة فارغة", "كرتون فارغ",
        "دليل المستخدم", "بطاقة هدية", "حماية عدسة", "ستيكر حماية"
    )

    // Excluded for primary devices (phones, laptops, SBCs) but allowed when searching hubs/adapters/monitors/keyboards
    private val PERIPHERAL_ACCESSORY_KEYWORDS_EN = listOf(
        "cable", "charging cable", "usb cable", "charger", "wall adapter",
        "power adapter", "adapter", "dongle", "car mount", "stand",
        "mount", "holder", "tripod", "strap", "watch band", "silicone band",
        "replacement part", "spare part", "replacement filter", "dust bag",
        "brush head"
    )

    private val PERIPHERAL_ACCESSORY_KEYWORDS_AR = listOf(
        "كيبل", "كابل", "سلك", "شاحن", "محول", "قاعدة", "حامل",
        "سوار", "حزام ساعة", "فلتر بديل", "قطعة غيار", "قطع غيار"
    )

    private val USED_CONDITION_KEYWORDS = listOf(
        "used", "pre-owned", "preowned", "refurbished", "renewed", "open box",
        "open-box", "for parts", "broken", "cracked", "demo unit",
        "مستعمل", "مجدد", "معاد تجديده", "مفتوح العلبة", "تشليح"
    )

    private val PRICE_EXTRACTION_REGEX = Regex(
        """(?i)(?:under|below|less\s+than|max|<|<=|أقل\s+من|اقل\s+من|تحت|بحد\s+أقصى|حد\s+أقصى)\s*([0-9]+(?:[.,][0-9]+)?)\s*(?:sar|sr|ريال|ر\.س)?"""
    )
    private val TRAILING_PRICE_REGEX = Regex(
        """(?i)\b([0-9]+(?:[.,][0-9]+)?)\s*(?:sar|sr|ريال|ر\.س)\b"""
    )

    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(ARABIC_DIGIT_MAP[ch] ?: ch)
        }
        return sb.toString()
    }

    /**
     * Parses free-text Arabic/English queries and optional target/max price phrases.
     */
    fun parseQuery(rawInput: String): ParsedQuery {
        val normalized = normalizeDigits(rawInput).trim()
        var working = normalized
        var extractedPrice: Double? = null

        val prefixMatch = PRICE_EXTRACTION_REGEX.find(working)
        if (prefixMatch != null) {
            extractedPrice = prefixMatch.groupValues[1].replace(",", ".").toDoubleOrNull()
            working = working.removeRange(prefixMatch.range).trim()
        } else {
            val trailingMatch = TRAILING_PRICE_REGEX.find(working)
            if (trailingMatch != null) {
                extractedPrice = trailingMatch.groupValues[1].replace(",", ".").toDoubleOrNull()
                working = working.removeRange(trailingMatch.range).trim()
            }
        }

        val cleanQuery = working.replace(Regex("""\s+"""), " ").trim()
        val expanded = expandArabicToEnglish(cleanQuery)
        return ParsedQuery(
            cleanQuery = cleanQuery,
            maxPriceSar = extractedPrice,
            expandedSearchQuery = expanded
        )
    }

    /**
     * Expands Arabic tech/shopping terms into English equivalents while preserving model numbers and capacity specs.
     */
    fun expandArabicToEnglish(query: String): String {
        var result = normalizeDigits(query).lowercase().trim()
        for ((ar, en) in PHRASE_TRANSLATIONS) {
            if (result.contains(ar)) {
                result = result.replace(ar, en)
            }
        }
        val tokens = result.split(Regex("""\s+""")).filter { it.isNotBlank() }
        val mapped = tokens.map { token ->
            WORD_TRANSLATIONS[token] ?: MODEL_ALIASES[token] ?: token
        }
        var joined = mapped.joinToString(" ")
        // Split glued model names consistently on both query and title: "iphone17" -> "iphone 17", "pi5" -> "pi 5"
        joined = GLUED_MODEL_REGEX.replace(joined) { m -> "${m.groupValues[1]} ${m.groupValues[2]}" }
        return joined.replace(Regex("""\s+"""), " ").trim()
    }

    /** Shorthand brand/model aliases used in Saudi shopping searches. */
    private val MODEL_ALIASES = mapOf(
        "ps5" to "playstation 5",
        "ps4" to "playstation 4",
        "rpi" to "raspberry pi",
        "rpi5" to "raspberry pi 5",
        "rpi4" to "raspberry pi 4",
        "s24u" to "s24 ultra",
        "s25u" to "s25 ultra",
        "s26u" to "s26 ultra",
        "mbp" to "macbook pro",
        "mba" to "macbook air",
        "xsx" to "xbox series x",
        "xss" to "xbox series s",
        "airpod" to "airpods",
        "سويتش2" to "switch 2"
    )

    private val GLUED_MODEL_REGEX = Regex(
        """\b(iphone|ipad|galaxy|pixel|fold|flip|note|pi|rtx|gtx|rx|ryzen|switch|watch|buds|tab|redmi|mate|nova|xperia)(\d{1,4})\b"""
    )

    /**
     * Normalizes product titles/queries while keeping model numbers ("5"), "+" ("s26+"),
     * USB-C ("usbc"), and capacity specs ("8gb", "256gb", "100w") intact.
     */
    fun normalizeForMatching(text: String): String {
        return normalizeDigits(text)
            .lowercase()
            .replace(Regex("""\busb[-\s]?c\b"""), "usbc")
            .replace(Regex("""\btype[-\s]?c\b"""), "usbc")
            .replace(Regex("""(\w)\+"""), "$1plus")
            .replace("+", " plus ")
            .replace(Regex("""(\d+)\s*(gb|tb|mb|hz|mm|w|k)\b"""), "$1$2")
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    // Splits "<product> with <freebie>" bundle titles so included chargers/cases don't disqualify the product.
    private val BUNDLE_SPLIT_REGEX = Regex(
        """(?i)\s(?:with|w/|including|includes|incl\.?|bundle|plus\s+free|\+)\s|\s(?:مع|يشمل|يتضمن|\+)\s|\s\|\s"""
    )

    // "Spigen Tough Armor for Galaxy Z Fold 8" — the product is FOR the queried model, not the model itself.
    private val FOR_MODEL_REGEX = Regex(
        """(?i)\b(?:for|compatible\s+with|fits|designed\s+for|made\s+for)\b|متوافق\s+مع|متوافقة\s+مع|لجهاز|لجوال|لهاتف|مخصص\s+ل"""
    )

    private val BRAND_TOKENS = setOf(
        "samsung", "galaxy", "apple", "iphone", "google", "xiaomi", "redmi", "huawei", "honor",
        "oneplus", "sony", "lenovo", "asus", "acer", "dell", "hp", "msi", "lg", "nokia", "oppo",
        "vivo", "realme", "motorola", "anker", "ugreen", "baseus", "logitech", "microsoft"
    )

    /**
     * Determines whether a listing should be kept given query, strict/loose mode, and muted words.
     */
    fun matchesListing(
        rawQuery: String,
        listingTitle: String,
        strictMode: Boolean,
        mutedWords: Set<String>,
        allowAccessories: Boolean = false
    ): Boolean {
        if (listingTitle.isBlank()) return false
        val titleLower = normalizeDigits(listingTitle).lowercase()

        for (muted in mutedWords) {
            val m = muted.trim().lowercase()
            if (m.isNotBlank() && titleLower.contains(m)) return false
        }

        val expandedQuery = expandArabicToEnglish(rawQuery)
        val queryNorm = normalizeForMatching(expandedQuery)
        val rawNorm = normalizeForMatching(rawQuery)
        val titleNorm = normalizeForMatching(expandArabicToEnglish(listingTitle))

        // Accessory keywords only count in the title "head" (before "with ..."/"| ..." bundle extras),
        // so "Galaxy Z Fold8 512GB with 25W Charger" is still the phone itself.
        val titleHead = BUNDLE_SPLIT_REGEX.split(titleLower, limit = 2).first().ifBlank { titleLower }

        // 1. Always reject hard junk (cases, covers, screen protectors, empty boxes, stickers) unless asked
        val queryLower = rawQuery.lowercase()
        // Bundle hunting keeps kits that include cases/chargers/cables
        val queryRequestsHardJunk = allowAccessories || (ALWAYS_JUNK_KEYWORDS_EN + ALWAYS_JUNK_KEYWORDS_AR).any {
            queryLower.contains(it) || expandedQuery.contains(it)
        }
        if (!queryRequestsHardJunk) {
            if (containsWordOrPhrase(titleHead, ALWAYS_JUNK_KEYWORDS_EN) ||
                containsWordOrPhrase(titleHead, ALWAYS_JUNK_KEYWORDS_AR)
            ) {
                return false
            }
        }

        // 2. Peripheral exclusion (cables, chargers, adapters, stands) — relaxed when searching hubs/monitors/keyboards/chargers
        val isHubMonitorOrKeyboardQuery = listOf(
            "hub", "dock", "hdmi", "pd", "dex", "monitor", "display", "lapdeck",
            "lapdock", "crowview", "keyboard", "charger", "adapter", "cable",
            "هوب", "محول", "شاشة", "كيبورد", "لابديك"
        ).any { it in queryLower || it in expandedQuery }

        val queryRequestsPeripheral = allowAccessories || isHubMonitorOrKeyboardQuery ||
            (PERIPHERAL_ACCESSORY_KEYWORDS_EN + PERIPHERAL_ACCESSORY_KEYWORDS_AR).any {
                queryLower.contains(it) || expandedQuery.contains(it)
            }
        if (!queryRequestsPeripheral) {
            if (containsWordOrPhrase(titleHead, PERIPHERAL_ACCESSORY_KEYWORDS_EN) ||
                containsWordOrPhrase(titleHead, PERIPHERAL_ACCESSORY_KEYWORDS_AR)
            ) {
                return false
            }
        }

        // 3. Used / Refurbished exclusion unless explicitly requested
        val queryRequestsUsed = USED_CONDITION_KEYWORDS.any {
            queryLower.contains(it) || expandedQuery.contains(it)
        }
        if (!queryRequestsUsed && containsWordOrPhrase(titleLower, USED_CONDITION_KEYWORDS)) {
            return false
        }

        if (queryNorm.isBlank()) return true

        // Preserve single-digit model numbers (e.g., "5" in "Raspberry Pi 5 8GB")!
        val queryTokens = queryNorm.split(" ")
            .filter { (it.length >= 2 || it.any(Char::isDigit)) && it !in STOP_WORDS }
            .distinct()
        if (queryTokens.isEmpty()) return true

        val titleTokens = titleNorm.split(" ").toSet()
        val queryTokensWithSingles = queryNorm.split(" ").filter { it.isNotBlank() }

        // 4. "<accessory> for <queried model>": the queried model only appears after "for"/"compatible with"
        val queryMentionsFor = FOR_MODEL_REGEX.containsMatchIn(queryLower) || FOR_MODEL_REGEX.containsMatchIn(expandedQuery)
        if (!queryMentionsFor && !queryRequestsHardJunk && !queryRequestsPeripheral) {
            val forMatch = FOR_MODEL_REGEX.find(titleNorm)
            if (forMatch != null) {
                val anchors = queryTokens.filter { it.any(Char::isDigit) }
                    .ifEmpty { queryTokens.filter { it !in BRAND_TOKENS } }
                    .ifEmpty { queryTokens }
                val anchorPos = anchors.mapNotNull { anchor ->
                    Regex("""(?:^|\s)${Regex.escape(anchor)}""").find(titleNorm)?.range?.first
                        ?: Regex("""(?:^|\s)\p{L}*${Regex.escape(anchor)}""").find(titleNorm)?.range?.first
                }.minOrNull()
                if (anchorPos == null || forMatch.range.first < anchorPos) return false
            }
        }

        fun matchesAt(token: String): Boolean {
            if (tokenMatchesTitle(token, titleTokens, titleNorm)) return true
            // Digits glued to the preceding query word: "fold 8" ↔ "Fold8", "pi 5" ↔ "Pi5"
            if (token.all(Char::isDigit)) {
                val idx = queryTokensWithSingles.indexOf(token)
                val prev = if (idx > 0) queryTokensWithSingles[idx - 1] else null
                if (prev != null && prev.none(Char::isDigit) && "$prev$token" in titleTokens) return true
            }
            // Glued query token vs spaced title: "fold8" ↔ "Fold 8"
            val glued = Regex("""^(\p{L}+)(\d+)$""").find(token)
            if (glued != null) {
                val (letters, digits) = glued.destructured
                if (titleNorm.contains("$letters $digits")) return true
            }
            return false
        }

        if (strictMode) {
            for (token in queryTokens) {
                if (!matchesAt(token)) {
                    return false
                }
            }
            val variantTokens = listOf("ultra", "pro", "max", "mini", "fe", "lite")
            for (variant in variantTokens) {
                val queryHasVariant = variant in queryTokens || queryTokens.any { it.endsWith(variant) }
                val titleHasVariant = variant in titleTokens
                if (titleHasVariant && !queryHasVariant && queryTokens.any { it.any(Char::isDigit) }) {
                    return false
                }
            }
            val queryHasPlus = queryTokens.any { it.endsWith("plus") || it == "plus" }
            if (!queryHasPlus && ("plus" in titleTokens || titleTokens.any { it.endsWith("plus") && it != "oneplus" }) &&
                queryTokens.any { it.any(Char::isDigit) }
            ) {
                return false
            }
            return true
        } else {
            val matchedCount = queryTokens.count { matchesAt(it) }
            val rawTokens = rawNorm.split(" ")
                .filter { it.length >= 2 || it.any(Char::isDigit) }
                .distinct()
            val rawMatchedCount = rawTokens.count { it in titleTokens || titleNorm.contains(it) }
            val bestRatio = maxOf(
                matchedCount.toDouble() / queryTokens.size,
                if (rawTokens.isNotEmpty()) rawMatchedCount.toDouble() / rawTokens.size else 0.0
            )
            return bestRatio >= 0.6
        }
    }

    private fun tokenMatchesTitle(
        token: String,
        titleTokens: Set<String>,
        titleNorm: String
    ): Boolean {
        if (token in titleTokens) return true
        // Support "pd" matching "power delivery" in USB-C hub titles
        if (token == "pd" && titleNorm.contains("power delivery")) return true
        // Support "usbc" matching "usb c" or "type c" if unmerged
        if (token == "usbc" && (titleNorm.contains("usb c") || titleNorm.contains("type c"))) return true
        if (token.endsWith("plus") && token.length > 4) {
            val base = token.removeSuffix("plus")
            return titleNorm.contains("$base plus") || "$base+" in titleNorm
        }
        if (token.length >= 4 && !token.any(Char::isDigit)) {
            return titleTokens.any { it.contains(token) }
        }
        return false
    }

    private fun containsWordOrPhrase(textLower: String, phrases: List<String>): Boolean {
        return phrases.any { phrase ->
            if (phrase.contains(" ") || phrase.any { it in '\u0600'..'\u06FF' }) {
                textLower.contains(phrase)
            } else {
                Regex("""\b${Regex.escape(phrase)}\b""").containsMatchIn(textLower)
            }
        }
    }

    fun isAliExpressListingTrusted(
        sellerBadge: String?,
        sellerRating: Double?,
        sellerOrders: Int?,
        minRating: Double,
        minOrders: Int
    ): Boolean {
        val badgeLower = sellerBadge?.lowercase().orEmpty()
        val hasTrustBadge = badgeLower.contains("choice") ||
            badgeLower.contains("official") ||
            badgeLower.contains("brand+") ||
            badgeLower.contains("brand plus")
        if (hasTrustBadge) return true

        val ratingOk = (sellerRating ?: 0.0) >= minRating
        val ordersOk = (sellerOrders ?: 0) >= minOrders
        return ratingOk && ordersOk
    }

    private data class PriceFloorRule(val pattern: Regex, val minSar: Double)

    // Conservative minimum realistic NEW prices (SAR, before shipping). Anything below is almost certainly
    // an installment/cashback/points/delivery figure read as the price, or an accessory mis-titled as the device.
    private val PRICE_FLOOR_RULES = listOf(
        PriceFloorRule(Regex("""\b(?:z\s?)?fold\s?\d|\bgalaxy\s+z\s?fold|\bpixel\s?\d*\s?pro\s?fold|\bpixel\s?fold"""), 2500.0),
        PriceFloorRule(Regex("""\b(?:z\s?)?flip\s?\d|\bgalaxy\s+z\s?flip|\brazr\b"""), 1200.0),
        PriceFloorRule(Regex("""\bmacbook\b"""), 2000.0),
        PriceFloorRule(Regex("""\biphone\s?(?:1[1-9]|[2-9]\d)\b.*\bpro\b"""), 2000.0),
        PriceFloorRule(Regex("""\biphone\s?(?:1[1-9]|[2-9]\d)\b"""), 1000.0),
        PriceFloorRule(Regex("""\bgalaxy\s+s\s?\d{2}\b.*\bultra\b|\bs\s?\d{2}\s?ultra\b"""), 2000.0),
        PriceFloorRule(Regex("""\bgalaxy\s+s\s?\d{2}"""), 1000.0),
        PriceFloorRule(Regex("""\bpixel\s?\d{1,2}\b"""), 800.0),
        PriceFloorRule(Regex("""\b(?:ps5|playstation\s?5)\b"""), 1000.0),
        PriceFloorRule(Regex("""\bxbox\s+series\b"""), 900.0),
        PriceFloorRule(Regex("""\bsteam\s?deck\b"""), 1200.0),
        PriceFloorRule(Regex("""\bnintendo\s+switch\b"""), 700.0),
        PriceFloorRule(Regex("""\bipad\b"""), 700.0),
        PriceFloorRule(Regex("""\brtx\s?\d{4}\b"""), 700.0),
        PriceFloorRule(Regex("""\bapple\s+watch\b|\bgalaxy\s+watch\s?\d"""), 400.0),
        PriceFloorRule(Regex("""\b(?:laptop|notebook)\b"""), 600.0),
        PriceFloorRule(Regex("""\b(?:smartphone|5g\s+phone|android\s+phone)\b"""), 200.0),
        PriceFloorRule(Regex("""\braspberry\s+pi\s?[45]\b"""), 120.0)
    )

    /**
     * Minimum believable item price in SAR for a listing title (null when no category rule applies).
     */
    fun minimumPlausiblePriceSar(title: String): Double? {
        val norm = expandArabicToEnglish(title).lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s+]"""), " ")
            .replace(Regex("""\s+"""), " ")
        return PRICE_FLOOR_RULES.firstOrNull { it.pattern.containsMatchIn(norm) }?.minSar
    }

    /**
     * True when the item price is believable for what the title says it is.
     */
    fun isPricePlausible(title: String, itemPriceSar: Double): Boolean {
        if (itemPriceSar <= 0.0) return false
        val floor = minimumPlausiblePriceSar(title) ?: return true
        // Accessories legitimately cost less than the device they name ("Laptop Stand", "Fold 8 Case")
        val lower = normalizeDigits(title).lowercase()
        val head = BUNDLE_SPLIT_REGEX.split(lower, limit = 2).first().ifBlank { lower }
        val accessoryWords = ALWAYS_JUNK_KEYWORDS_EN + ALWAYS_JUNK_KEYWORDS_AR +
            PERIPHERAL_ACCESSORY_KEYWORDS_EN + PERIPHERAL_ACCESSORY_KEYWORDS_AR
        if (containsWordOrPhrase(head, accessoryWords)) return true
        return itemPriceSar >= floor
    }

    fun filterSuspiciousLowPrices(deals: List<DealItem>): List<DealItem> {
        if (deals.size < 2) return deals
        return deals.filter { deal ->
            val otherStorePrices = deals
                .filter { it.storeId != deal.storeId && it.breakdown.totalLandedSar > 0.0 }
                .map { it.breakdown.totalLandedSar }
            val allOtherPrices = deals
                .filter { it.uiKey != deal.uiKey && it.breakdown.totalLandedSar > 0.0 }
                .map { it.breakdown.totalLandedSar }

            // Cross-store: < 55% of other stores' median is a misread or bait listing
            val crossStoreOk = otherStorePrices.isEmpty() ||
                deal.breakdown.totalLandedSar >= median(otherStorePrices) * 0.55
            // Same search (any store, incl. same store): a wildly lower outlier (e.g. 18 vs 6,999) is a misread price
            val sameSearchOk = allOtherPrices.size < 2 ||
                deal.breakdown.totalLandedSar >= median(allOtherPrices) * 0.30
            crossStoreOk && sameSearchOk
        }
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        return if (sorted.size % 2 == 0) {
            (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
        } else {
            sorted[sorted.size / 2]
        }
    }

    fun inferCategory(title: String): DealCategory {
        val lower = title.lowercase()
        return when {
            listOf(
                "raspberry pi", "cyberdeck", "sbc", "orange pi", "radxa", "odroid",
                "nvme hat", "gpio", "crowpi", "راسبيري", "سايبرديك"
            ).any { it in lower } -> DealCategory.RASPBERRY_PI_CYBERDECK
            listOf(
                "crowview", "lapdock", "lapdeck", "nexdock", "portable monitor",
                "portable display", "touchscreen monitor", "usb-c monitor", "شاشة محمولة", "لابديك"
            ).any { it in lower } -> DealCategory.PORTABLE_MONITORS_LAPDECK
            listOf(
                "foldable keyboard", "folding keyboard", "mini keyboard", "pocket keyboard",
                "bluetooth keyboard", "mechanical keyboard", "كيبورد"
            ).any { it in lower } -> DealCategory.MOBILE_KEYBOARDS
            listOf(
                "usb-c hub", "usb c hub", "type-c hub", "hdmi pd", "dex", "docking station",
                "multiport", "usb-c to hdmi", "usb c adapter", "هوب", "ديكس"
            ).any { it in lower } -> DealCategory.USBC_DEX_HUBS
            listOf("galaxy s", "iphone", "pixel", "xiaomi", "smartphone", "جوال", "هاتف", "5g").any { it in lower } ->
                DealCategory.SMARTPHONES
            listOf("laptop", "macbook", "rtx", "ryzen", "intel", "gpu", "ssd", "monitor", "لابتوب", "شاشة", "معالج").any { it in lower } ->
                DealCategory.COMPUTING
            listOf("ps5", "playstation", "xbox", "nintendo", "switch", "steam deck", "بلايستيشن", "سويتش").any { it in lower } ->
                DealCategory.GAMING
            listOf("coffee", "espresso", "delonghi", "dyson", "vacuum", "washer", "fridge", "قهوة", "مكنسة", "ثلاجة", "مكيف").any { it in lower } ->
                DealCategory.APPLIANCES
            listOf("buds", "airpods", "headphone", "headset", "watch", "سماعة", "ساعة").any { it in lower } ->
                DealCategory.AUDIO_WEARABLES
            else -> DealCategory.OTHER
        }
    }

    private val STOP_WORDS = setOf(
        "the", "and", "for", "with", "new", "from", "in", "on", "of", "to",
        "من", "في", "على", "مع", "جديد", "أصلي", "اصلي"
    )
}
