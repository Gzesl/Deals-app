package com.example.domain.engine

import com.example.domain.model.BundleComponent
import com.example.domain.model.BundleDeal
import com.example.domain.model.BundleKind
import com.example.domain.model.ComparisonStatus
import com.example.domain.model.DealItem

/**
 * Finds kits, bundles, prebuilt PCs and multi-packs among listings and splits each into its parts.
 * Separate-purchase totals are never guessed here: every part starts unpriced and is priced from real
 * store listings by the component price lookup, then compared with [BundleComparison].
 */
object BundleHunter {

    private val IC = RegexOption.IGNORE_CASE
    private val PREBUILT_REGEX = Regex("""\b(?:gaming pc|desktop pc|prebuilt|pre-built|gaming desktop|gaming computer|tower pc|pc build)\b|تجميعة|كمبيوتر مكتبي""", IC)
    private val KIT_REGEX = Regex("""\b(?:starter kit|kit|essentials kit|desktop kit)\b|طقم|كيت""", IC)
    private val BUNDLE_REGEX = Regex("""\b(?:bundle|bundled|combo|package)\b|\s\+\s|\swith\s|باقة|حزمة|بندل|عرض\s+مع|\sمع\s""", IC)

    private val GAMING_QUERY_REGEX = Regex("""\b(?:playstation|ps5|ps4|xbox|nintendo|switch|steam deck)\b""", IC)
    private val PC_QUERY_REGEX = Regex("""\b(?:pc|gaming pc|desktop|rtx|ryzen)\b""", IC)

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
    fun detect(title: String, query: String = ""): Detection? {
        val expanded = QueryAndFilterEngine.expandArabicToEnglish(title)
        val text = " $expanded "
        val queryText = " " + QueryAndFilterEngine.expandArabicToEnglish(query) + " "
        val pack = SpecExtractor.packCount(title) ?: 1
        ComponentExtractor.ramKit(expanded)?.let { stick ->
            return Detection(BundleKind.MULTI_PACK, listOf(stick), stick.quantity)
        }
        val kind = when {
            PREBUILT_REGEX.containsMatchIn(text) || ComponentExtractor.isPc(text) &&
                ComponentExtractor.extract(expanded, BundleKind.PREBUILT, 1).size >= 3 -> BundleKind.PREBUILT
            KIT_REGEX.containsMatchIn(text) && !KIT_REGEX.containsMatchIn(queryText) -> BundleKind.STARTER_KIT
            BUNDLE_REGEX.containsMatchIn(text) -> BundleKind.BUNDLE
            pack >= 2 -> BundleKind.MULTI_PACK
            else -> return null
        }
        val components = ComponentExtractor.extract(expanded, kind, pack, query)
        // A "bundle" that splits into a single part is just a product listing with marketing words
        if (kind != BundleKind.MULTI_PACK && components.size < 2) return null
        return Detection(kind, components, pack)
    }

    /** A new, not-yet-priced bundle for [deal]. */
    fun toBundle(deal: DealItem, detection: Detection): BundleDeal =
        BundleDeal(
            deal = deal,
            kind = detection.kind,
            components = detection.components,
            packCount = detection.packCount,
            summaryAr = ProductSummary.build(deal.title, detection.kind, detection.components, detection.packCount),
            comparison = ComparisonStatus.NOT_CHECKED
        )

    /** Bundles found among [listings], cheapest first; each still needs its parts priced. */
    fun rank(query: String, listings: List<DealItem>): List<BundleDeal> =
        listings
            .mapNotNull { deal -> detect(deal.title, query)?.let { toBundle(deal, it) } }
            .distinctBy { it.deal.uiKey }
            .sortedWith(bundleOrder)

    /** Exact savings first, then lower-bound savings, then unchecked/unavailable, cheapest within each. */
    val bundleOrder: Comparator<BundleDeal> =
        compareBy<BundleDeal> {
            when {
                it.comparison == ComparisonStatus.COMPLETE && (it.savingsSar ?: 0.0) > 0.0 -> 0
                it.comparison == ComparisonStatus.PARTIAL && (it.savingsSar ?: 0.0) > 0.0 -> 1
                it.comparison == ComparisonStatus.COMPLETE -> 3
                else -> 2
            }
        }.thenByDescending { it.savingsSar ?: 0.0 }
            .thenBy { it.deal.breakdown.totalLandedSar }
}
