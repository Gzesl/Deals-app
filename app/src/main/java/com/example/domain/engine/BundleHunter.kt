package com.example.domain.engine

import com.example.domain.model.BundleComponent
import com.example.domain.model.BundleDeal
import com.example.domain.model.BundleKind
import com.example.domain.model.DealItem
import kotlin.math.roundToInt

/**
 * Hunts kits, bundles, prebuilt PCs and multi-packs and compares them against buying
 * the base product (cheapest live single listing) plus each extra part separately.
 * Extra-part prices are conservative typical Saudi prices and are labelled as estimates in the UI.
 */
object BundleHunter {

    private data class ComponentRule(val pattern: Regex, val labelAr: String, val estimateSar: Double)

    private val COMPONENTS = listOf(
        ComponentRule(Regex("""\b(?:case|enclosure|housing)\b|كفر|علبة|حافظة|غلاف"""), "علبة / كفر", 40.0),
        ComponentRule(Regex("""\b(?:power supply|psu|charger|power adapter|adapter)\b|شاحن|مزود طاقة|محول طاقة"""), "مزود طاقة / شاحن", 45.0),
        ComponentRule(Regex("""\b(?:micro\s?sd|sd card|memory card|tf card)\b|كرت ذاكرة|بطاقة ذاكرة"""), "بطاقة microSD", 35.0),
        ComponentRule(Regex("""\b(?:fan|cooler|heatsink|heat sink|active cooler)\b|مروحة|مبرد|مشتت"""), "تبريد / مروحة", 25.0),
        ComponentRule(Regex("""\b(?:hdmi cable|micro hdmi|hdmi)\b|كيبل hdmi|سلك hdmi"""), "كيبل HDMI", 20.0),
        ComponentRule(Regex("""\b(?:keyboard)\b|كيبورد|لوحة مفاتيح"""), "لوحة مفاتيح", 60.0),
        ComponentRule(Regex("""\b(?:mouse)\b|ماوس|فأرة"""), "ماوس", 35.0),
        ComponentRule(Regex("""\b(?:controller|dualsense|gamepad)\b|يد تحكم|جهاز تحكم"""), "يد تحكم إضافية", 280.0),
        ComponentRule(Regex("""\b(?:game|games)\b|لعبة|ألعاب"""), "لعبة", 200.0),
        ComponentRule(Regex("""\b(?:headset|headphones)\b|سماعة"""), "سماعة", 150.0),
        ComponentRule(Regex("""\b(?:camera module)\b|موديول كاميرا"""), "موديول كاميرا", 90.0),
        ComponentRule(Regex("""\b(?:sensor|sensors|breadboard|jumper wires|jumper)\b|حساسات|حساس"""), "حساسات وأسلاك", 40.0),
        ComponentRule(Regex("""\b(?:nvme|ssd)\b"""), "SSD / NVMe", 150.0),
        ComponentRule(Regex("""\b(?:screen protector|tempered glass)\b|واقي شاشة"""), "واقي شاشة", 25.0)
    )

    private val PREBUILT_REGEX = Regex("""\b(?:gaming pc|desktop pc|prebuilt|pre-built|gaming desktop|tower pc|pc build)\b|تجميعة|كمبيوتر مكتبي""")
    private val KIT_REGEX = Regex("""\b(?:starter kit|kit|essentials kit|desktop kit)\b|طقم|كيت""")
    private val BUNDLE_REGEX = Regex("""\b(?:bundle|bundled|combo|package|set)\b|\s\+\s|\swith\s|باقة|حزمة|بندل|عرض\s+مع|\sمع\s""")

    private val GAMING_QUERY_REGEX = Regex("""\b(?:playstation|ps5|ps4|xbox|nintendo|switch|steam deck)\b""")
    private val PC_QUERY_REGEX = Regex("""\b(?:pc|gaming pc|desktop|rtx|ryzen)\b""")

    /** Extra search phrasing that makes stores return kits/bundles for [query]. */
    fun bundleSearchQuery(query: String): String {
        val expanded = QueryAndFilterEngine.expandArabicToEnglish(query)
        return when {
            GAMING_QUERY_REGEX.containsMatchIn(expanded) -> "$query bundle"
            PC_QUERY_REGEX.containsMatchIn(expanded) -> "$query gaming pc"
            else -> "$query kit"
        }
    }

    data class Detection(val kind: BundleKind, val components: List<BundleComponent>, val packCount: Int)

    /** Classifies a listing as kit / bundle / prebuilt / multi-pack, or null for a plain single product. */
    fun detect(title: String, query: String): Detection? {
        val text = " " + QueryAndFilterEngine.expandArabicToEnglish(title).lowercase() + " "
        val queryText = " " + QueryAndFilterEngine.expandArabicToEnglish(query).lowercase() + " "
        val components = COMPONENTS
            .filter { it.pattern.containsMatchIn(text) && !it.pattern.containsMatchIn(queryText) }
            .map { BundleComponent(it.labelAr, it.estimateSar) }
        val pack = SpecExtractor.packCount(title) ?: 1

        val kind = when {
            PREBUILT_REGEX.containsMatchIn(text) -> BundleKind.PREBUILT
            KIT_REGEX.containsMatchIn(text) && !KIT_REGEX.containsMatchIn(queryText) -> BundleKind.STARTER_KIT
            BUNDLE_REGEX.containsMatchIn(text) && components.isNotEmpty() -> BundleKind.BUNDLE
            pack >= 2 -> BundleKind.MULTI_PACK
            components.size >= 2 -> BundleKind.BUNDLE
            else -> return null
        }
        return Detection(kind, components, pack)
    }

    /** Compares a bundle with buying the base product + parts separately. */
    fun evaluate(deal: DealItem, detection: Detection, baseSinglePriceSar: Double?): BundleDeal {
        val separate = when {
            baseSinglePriceSar == null -> null
            detection.kind == BundleKind.MULTI_PACK -> baseSinglePriceSar * detection.packCount
            detection.kind == BundleKind.PREBUILT -> null // parts vary too much to estimate honestly
            else -> baseSinglePriceSar * detection.packCount + detection.components.sumOf { it.estimatedSar }
        }
        val bundlePrice = deal.breakdown.totalLandedSar
        val savings = separate?.let { it - bundlePrice }
        val percent = if (separate != null && separate > 0.0 && savings != null) {
            ((savings / separate) * 100.0).roundToInt()
        } else {
            null
        }
        return BundleDeal(
            deal = deal,
            kind = detection.kind,
            components = detection.components,
            packCount = detection.packCount,
            baseSinglePriceSar = baseSinglePriceSar,
            separateTotalSar = separate,
            savingsSar = savings,
            savingsPercent = percent
        )
    }

    /**
     * Builds the ranked bundle list from all listings seen for a query: the cheapest plain single
     * listing that strictly matches the query is the base price; bundles are sorted by savings.
     */
    fun rank(query: String, listings: List<DealItem>): List<BundleDeal> {
        val singles = listings.filter { deal ->
            detect(deal.title, query) == null &&
                QueryAndFilterEngine.matchesListing(query, deal.title, strictMode = true, mutedWords = emptySet())
        }
        val basePrice = singles.minOfOrNull { it.breakdown.totalLandedSar }
        return listings
            .mapNotNull { deal -> detect(deal.title, query)?.let { evaluate(deal, it, basePrice) } }
            .distinctBy { it.deal.uiKey }
            .sortedWith(
                compareByDescending<BundleDeal> { it.savingsSar ?: Double.NEGATIVE_INFINITY }
                    .thenBy { it.deal.breakdown.totalLandedSar }
            )
    }
}
