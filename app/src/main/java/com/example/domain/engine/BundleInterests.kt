package com.example.domain.engine

/**
 * The deal areas the automatic hunter covers. Each has curated discovery queries (with the search
 * phrasing that makes stores return kits and bundles) and a title classifier for the category chips.
 */
enum class InterestCategory(
    val labelAr: String,
    /** Discovery query → phrasing sent to stores (returns kits / bundles / combos for it). */
    val seeds: List<Pair<String, String>>,
    private val pattern: Regex
) {
    PC_HARDWARE(
        "بي سي وقطع",
        listOf(
            "motherboard" to "CPU motherboard bundle",
            "gaming pc" to "gaming pc RTX",
            "DDR5" to "DDR5 RAM kit 32GB 2x16GB",
            "RTX" to "RTX graphics card bundle",
            "AM5" to "AM5 motherboard CPU RAM combo",
            "NVMe SSD" to "NVMe SSD 2TB bundle",
            "ITX case" to "SFF ITX case power supply bundle",
            "power supply" to "850W power supply modular"
        ),
        Regex(
            """\b(?:ryzen|core\s+(?:i[3579]|ultra)|intel\s+core|rtx\s?\d|gtx\s?\d|radeon|rx\s?\d{4}|ddr[45]|motherboard|mainboard|[abxz][5-9]\d0[em]?\b|am[45]\b|lga\s?\d{4}|nvme|ssd|m\.2|power\s+supply|psu|\d{3,4}\s?w\s+(?:80|gold|bronze|platinum)|atx|itx|sff|pc\s+case|gaming\s+pc|desktop\s+pc|prebuilt|graphics\s+card|gpu|cpu)\b|تجميعة|كرت شاشة|معالج|لوحة أم""",
            RegexOption.IGNORE_CASE
        )
    ),
    CONSOLES(
        "كونسول",
        listOf(
            "PS5" to "PS5 console bundle",
            "Nintendo Switch 2" to "Nintendo Switch 2 bundle",
            "Xbox Series X" to "Xbox Series X bundle",
            "Steam Deck" to "Steam Deck OLED bundle"
        ),
        Regex(
            """\b(?:ps5|ps4|playstation|dualsense|nintendo|switch\s*2|switch\s+oled|xbox|steam\s+deck|rog\s+ally|legion\s+go)\b|بلايستيشن|سويتش|اكس بوكس""",
            RegexOption.IGNORE_CASE
        )
    ),
    VR(
        "VR وملحقاتها",
        listOf(
            "Meta Quest 3" to "Meta Quest 3 bundle",
            "Quest 3S" to "Meta Quest 3S bundle",
            "PS VR2" to "PlayStation VR2 bundle",
            "Quest head strap" to "Quest 3 battery head strap",
            "VR link cable" to "Quest link cable charging dock"
        ),
        Regex(
            """\b(?:meta\s+quest|quest\s?(?:2|3s?|pro)|oculus|pico\s?(?:4|neo)|ps\s?vr\s?2?|playstation\s+vr|vision\s+pro|valve\s+index|htc\s+vive|vr\s+headset|virtual\s+reality|elite\s+strap|head\s?strap|link\s+cable|vr)\b|واقع افتراضي|كويست""",
            RegexOption.IGNORE_CASE
        )
    ),
    MAKER(
        "Raspberry Pi / Cyberdeck",
        listOf(
            "Raspberry Pi 5" to "Raspberry Pi 5 starter kit",
            "Raspberry Pi display" to "Raspberry Pi touch display kit",
            "Raspberry Pi Pico" to "Raspberry Pi Pico kit",
            "Arduino" to "Arduino starter kit",
            "ESP32" to "ESP32 kit",
            "cyberdeck" to "Raspberry Pi 5 case display keyboard kit",
            "electronics kit" to "electronics sensor kit"
        ),
        Regex(
            """\b(?:raspberry\s*pi|rpi\s?\d|pico|arduino|esp32|esp8266|micro:?bit|microcontroller|cyberdeck|pimoroni|adafruit|sparkfun|seeed|breadboard|sensor\s+kit|electronics\s+kit|soldering|gpio|hat\b|e-?ink|oled\s+display\s+module|touch\s+display|jetson|orange\s+pi|beaglebone)\b|راسبيري|اردوينو|أردوينو""",
            RegexOption.IGNORE_CASE
        )
    ),
    MONITORS_PERIPHERALS(
        "شاشات وطرفيات",
        listOf(
            "gaming monitor" to "gaming monitor 2K 165Hz",
            "OLED monitor" to "OLED gaming monitor 4K",
            "mechanical keyboard" to "mechanical keyboard mouse combo",
            "wireless gaming mouse" to "wireless gaming mouse bundle",
            "gaming headset" to "wireless gaming headset",
            "audio mixer" to "audio mixer streaming bundle"
        ),
        Regex(
            """\b(?:monitor|display\s+\d{2}|\d{2,3}\s?hz|qhd|1440p|4k\s+uhd|oled|mechanical\s+keyboard|keyboard|gaming\s+mouse|wireless\s+mouse|mouse|headset|headphones|audio\s+mixer|goxlr|microphone|streaming|webcam)\b|شاشة|كيبورد|لوحة مفاتيح|ماوس|سماعة""",
            RegexOption.IGNORE_CASE
        )
    ),
    PRINTERS_3D(
        "3D Printer",
        listOf(
            "Bambu Lab" to "Bambu Lab 3D printer AMS combo",
            "Creality K2" to "Creality K2 Plus combo",
            "Elegoo Centauri" to "Elegoo Centauri Carbon",
            "Snapmaker" to "Snapmaker U1 3D printer",
            "3D printer filament" to "PLA filament bundle"
        ),
        Regex(
            """\b(?:3d\s?printer|3d\s?printing|bambu|creality|elegoo|snapmaker|prusa|anycubic|qidi|flashforge|filament|pla\+?|petg|ams\s+combo|resin\s+printer)\b|طابعة ثلاثية|طابعة 3d""",
            RegexOption.IGNORE_CASE
        )
    );

    fun matches(text: String): Boolean = pattern.containsMatchIn(text)

    companion object {
        /** Most specific first, so "Raspberry Pi 5 + 7 inch display" is maker gear, not a monitor. */
        private val PRIORITY = listOf(PRINTERS_3D, VR, MAKER, CONSOLES, PC_HARDWARE, MONITORS_PERIPHERALS)

        fun classify(title: String, seedQuery: String = ""): InterestCategory? {
            val text = QueryAndFilterEngine.expandArabicToEnglish(QueryAndFilterEngine.normalizeDigits(title))
            return PRIORITY.firstOrNull { it.matches(text) }
                ?: seedQuery.takeIf { it.isNotBlank() }?.let { seed -> PRIORITY.firstOrNull { it.matches(seed) } }
        }

        fun fromName(name: String): InterestCategory? = entries.firstOrNull { it.name == name }
    }
}

/** A discovery query plus the phrasing that brings back bundles for it. */
data class DiscoverySeed(val query: String, val fetchQuery: String, val category: InterestCategory?)

object InterestSeeds {
    /**
     * Discovery queries for the enabled categories, interleaved so each run touches several areas,
     * followed by the user's own interests ("اهتماماتي").
     */
    fun build(enabled: Set<InterestCategory>, custom: List<String>): List<DiscoverySeed> {
        val lists = InterestCategory.entries.filter { it in enabled }.map { cat ->
            cat.seeds.map { (q, fetch) -> DiscoverySeed(q, fetch, cat) }
        }
        val interleaved = mutableListOf<DiscoverySeed>()
        val longest = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) lists.forEach { l -> l.getOrNull(i)?.let { interleaved += it } }
        val customSeeds = custom.map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.map { q ->
            DiscoverySeed(q, BundleHunter.bundleSearchQuery(q), InterestCategory.classify(q))
        }
        // User interests are spread through the rotation instead of waiting for the end of it
        if (customSeeds.isEmpty()) return interleaved.ifEmpty { defaultFallback() }
        val out = mutableListOf<DiscoverySeed>()
        var c = 0
        interleaved.forEachIndexed { i, s ->
            out += s
            if (i % 3 == 2 && c < customSeeds.size) out += customSeeds[c++]
        }
        while (c < customSeeds.size) out += customSeeds[c++]
        return out.distinctBy { it.query.lowercase() }
    }

    private fun defaultFallback() = build(InterestCategory.entries.toSet(), emptyList())

    /** Next [count] seeds starting at [index], wrapping around; returns them and the following index. */
    fun next(seeds: List<DiscoverySeed>, index: Int, count: Int): Pair<List<DiscoverySeed>, Int> {
        if (seeds.isEmpty()) return emptyList<DiscoverySeed>() to 0
        val size = seeds.size
        val start = ((index % size) + size) % size
        val picked = (0 until count.coerceIn(1, size)).map { seeds[(start + it) % size] }
        return picked to (start + picked.size) % size
    }
}

/**
 * Keeps the automatic feed about meaningful tech: drops filler accessories (thumbstick grips, stickers,
 * generic batteries, phone cases, unbranded cables) and listings too cheap to be a real deal in their
 * category. Anything the user searched for explicitly is still allowed through.
 */
object BundleNoiseFilter {

    private val FILLER = Regex(
        """\b(?:thumb\s?(?:stick)?\s?(?:grips?|caps?|covers?|extenders?)|thumbsticks?|analog\s+(?:caps?|grips?)|joystick\s+caps?|grip\s+caps?|stick\s+(?:caps?|grips?|extenders?)|""" +
            """stickers?|decals?|skins?\s+(?:for|sticker)|vinyl\s+skin|faceplate\s+skin|""" +
            """aa\s+batter(?:y|ies)|aaa\s+batter(?:y|ies)|alkaline|button\s+cells?|cr2032|batteries\b|""" +
            """phone\s+(?:case|cover)|iphone\s+(?:case|cover)|galaxy\s+(?:case|cover)|silicone\s+(?:case|cover|sleeve)|""" +
            """screen\s+protectors?|tempered\s+glass|keychains?|lanyards?|dust\s+(?:covers?|plugs?)|cleaning\s+(?:kit|cloth)|""" +
            """charging\s+cables?\s+\d\s?pack|usb\s+cables?\s+\d\s?pack|cable\s+ties|zip\s+ties|""" +
            """controller\s+(?:grips?|covers?|skins?|silicone)|trigger\s+(?:caps?|extenders?|stops?)|""" +
            """jumper\s+caps?|replacement\s+(?:buttons?|springs?)|""" +
            """dummy|toy|keyring|poster|mouse\s?pad\s+\d\s?pack)\b|ملصق|ستيكر|بطاريات|بطارية|كفر جوال|غطاء جوال|واقي شاشة|مقابض""",
        RegexOption.IGNORE_CASE
    )
    private val UNBRANDED_CABLE = Regex("""^\s*(?:\d\s?(?:pack|pcs)\s+)?(?:usb|hdmi|type-?c|lightning|micro\s?usb|dupont|jumper)[\w\s\-/.,]*\bcables?\b""", RegexOption.IGNORE_CASE)
    private val KNOWN_CABLE_BRANDS = Regex("""\b(?:anker|ugreen|belkin|baseus|apple|samsung|cable\s+matters|startech)\b""", RegexOption.IGNORE_CASE)

    /** Minimum landed price for a listing to count as a deal worth surfacing automatically. */
    fun minimumValueSar(category: InterestCategory?): Double = when (category) {
        InterestCategory.PC_HARDWARE -> 150.0
        InterestCategory.CONSOLES -> 150.0
        InterestCategory.VR -> 60.0
        InterestCategory.MAKER -> 40.0
        InterestCategory.MONITORS_PERIPHERALS -> 100.0
        InterestCategory.PRINTERS_3D -> 120.0
        null -> 60.0
    }

    fun isFiller(title: String): Boolean {
        // Judge the product itself, not its extras: "PS5 Slim with thumb grips" is still a console bundle
        val t = BundleHunterText.head(QueryAndFilterEngine.normalizeDigits(title)).ifBlank { title }
        if (FILLER.containsMatchIn(t)) return true
        return UNBRANDED_CABLE.containsMatchIn(t) && !KNOWN_CABLE_BRANDS.containsMatchIn(t)
    }

    /**
     * True when a listing belongs in the automatic feed. [explicitQuery] is what the user typed, if
     * anything: searching for "AA batteries" or "thumb grips" still shows them.
     */
    fun isMeaningful(title: String, landedSar: Double, category: InterestCategory?, explicitQuery: String = ""): Boolean {
        if (explicitQuery.isNotBlank() && isFiller(explicitQuery)) return true
        if (isFiller(title)) return false
        return landedSar >= minimumValueSar(category)
    }
}

/**
 * Recognises the same product listed in several storefronts (Amazon.sa / Amazon.ae, or the same
 * kit in two stores) so the feed shows it once, at the best landed cost.
 */
object ListingDedup {
    private val REGION_NOISE = Regex(
        """\b(?:ksa|uae|saudi(?:\s+arabia)?|international|global|middle\s+east|arabic|english|version|edition|official|original|genuine|new|brand\s+new|free\s+shipping|amazon|noon|sa|ae|us|uk|eu|with\s+warranty|warranty|1\s+year|2\s+years?)\b""",
        RegexOption.IGNORE_CASE
    )

    /** Order-insensitive identity of a title, e.g. "Duracell AA 4-Pack Batteries" == "Duracell Batteries AA, 4 Pack". */
    fun productKey(title: String): String {
        val text = QueryAndFilterEngine.normalizeDigits(title).lowercase()
            .replace(Regex("""(\d+)\s*-?\s*(gb|tb|w|hz|mm|pack|pcs|inch|in)\b"""), "$1$2")
            .let { REGION_NOISE.replace(it, " ") }
            .replace(Regex("""[^\p{L}\p{N}.+]"""), " ")
        val tokens = text.split(' ')
            .map { it.trim('.', '+') }
            .filter { it.length >= 2 || it.any(Char::isDigit) }
            .distinct()
            .take(14)
            .sorted()
        return tokens.joinToString(" ")
    }

    /** Store family, so "amazon_sa" and "amazon_ae" count as regional storefronts of one retailer. */
    fun retailerOf(storeId: String): String = storeId.substringBefore('_')

    /** Keeps one item per product key: the one with the lowest [price]. Order of first appearance is kept. */
    fun <T> bestPerProduct(items: List<T>, key: (T) -> String, price: (T) -> Double): List<T> {
        val best = LinkedHashMap<String, T>()
        for (item in items) {
            val k = key(item)
            val current = best[k]
            if (current == null || price(item) < price(current)) best[k] = item
        }
        // Preserve the original ordering of whichever item survived
        val survivors = best.values.toHashSet()
        return items.filter { it in survivors }.distinct()
    }
}
