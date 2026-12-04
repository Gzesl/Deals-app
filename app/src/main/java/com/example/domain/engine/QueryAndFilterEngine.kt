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
        "لوحة مفاتيح متنقلة" to "mini keyboard"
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
        "ديكس" to "dex"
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
            WORD_TRANSLATIONS[token] ?: token
        }
        return mapped.joinToString(" ").replace(Regex("""\s+"""), " ").trim()
    }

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

    /**
     * Determines whether a listing should be kept given query, strict/loose mode, and muted words.
     */
    fun matchesListing(
        rawQuery: String,
        listingTitle: String,
        strictMode: Boolean,
        mutedWords: Set<String>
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

        // 1. Always reject hard junk (cases, covers, screen protectors, empty boxes, stickers) unless asked
        val queryLower = rawQuery.lowercase()
        val queryRequestsHardJunk = (ALWAYS_JUNK_KEYWORDS_EN + ALWAYS_JUNK_KEYWORDS_AR).any {
            queryLower.contains(it) || expandedQuery.contains(it)
        }
        if (!queryRequestsHardJunk) {
            if (containsWordOrPhrase(titleLower, ALWAYS_JUNK_KEYWORDS_EN) ||
                containsWordOrPhrase(titleLower, ALWAYS_JUNK_KEYWORDS_AR)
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

        val queryRequestsPeripheral = isHubMonitorOrKeyboardQuery ||
            (PERIPHERAL_ACCESSORY_KEYWORDS_EN + PERIPHERAL_ACCESSORY_KEYWORDS_AR).any {
                queryLower.contains(it) || expandedQuery.contains(it)
            }
        if (!queryRequestsPeripheral) {
            if (containsWordOrPhrase(titleLower, PERIPHERAL_ACCESSORY_KEYWORDS_EN) ||
                containsWordOrPhrase(titleLower, PERIPHERAL_ACCESSORY_KEYWORDS_AR)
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

        if (strictMode) {
            for (token in queryTokens) {
                if (!tokenMatchesTitle(token, titleTokens, titleNorm)) {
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
            if (!queryHasPlus && ("plus" in titleTokens || titleTokens.any { it.endsWith("plus") }) &&
                queryTokens.any { it.any(Char::isDigit) }
            ) {
                return false
            }
            return true
        } else {
            val matchedCount = queryTokens.count { tokenMatchesTitle(it, titleTokens, titleNorm) }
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

    fun filterSuspiciousLowPrices(deals: List<DealItem>): List<DealItem> {
        if (deals.size < 2) return deals
        return deals.filter { deal ->
            val otherStorePrices = deals
                .filter { it.storeId != deal.storeId && it.breakdown.totalLandedSar > 0.0 }
                .map { it.breakdown.totalLandedSar }
                .sorted()
            if (otherStorePrices.isEmpty()) {
                true
            } else {
                val median = if (otherStorePrices.size % 2 == 0) {
                    (otherStorePrices[otherStorePrices.size / 2 - 1] + otherStorePrices[otherStorePrices.size / 2]) / 2.0
                } else {
                    otherStorePrices[otherStorePrices.size / 2]
                }
                deal.breakdown.totalLandedSar >= median * 0.55
            }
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
