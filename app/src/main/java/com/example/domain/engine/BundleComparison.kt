package com.example.domain.engine

import com.example.domain.model.BundleComponent
import com.example.domain.model.BundleDeal
import com.example.domain.model.BundleKind
import com.example.domain.model.ComparisonStatus
import com.example.domain.model.ComponentPriceStatus
import com.example.domain.model.ComponentRole
import com.example.domain.model.DealItem
import kotlin.math.roundToInt

/**
 * Compares a bundle with buying its parts separately using only real, matched store prices.
 * Nothing is estimated: unpriced parts stay unpriced and the result says so.
 */
object BundleComparison {

    /** Savings above this share of the separate total are treated as a mismatch, not a deal. */
    const val MAX_BELIEVABLE_SAVINGS_PERCENT = 60

    data class Result(
        val status: ComparisonStatus,
        val separateTotalSar: Double?,
        val savingsSar: Double?,
        val savingsPercent: Int?
    )

    fun compute(bundlePriceSar: Double, components: List<BundleComponent>): Result {
        val priceable = components.filter { it.status != ComponentPriceStatus.UNSPECIFIED }
        val found = components.filter { it.status == ComponentPriceStatus.FOUND && it.priceSar != null }
        if (bundlePriceSar <= 0.0 || found.isEmpty()) {
            val status = if (components.any { it.status == ComponentPriceStatus.PENDING }) {
                ComparisonStatus.NOT_CHECKED
            } else {
                ComparisonStatus.UNAVAILABLE
            }
            return Result(status, null, null, null)
        }
        val foundSum = found.sumOf { it.priceSar!! * it.quantity }
        val complete = found.size == components.size && priceable.size == components.size
        if (complete) {
            val savings = foundSum - bundlePriceSar
            val percent = ((savings / foundSum) * 100.0).roundToInt()
            if (percent > MAX_BELIEVABLE_SAVINGS_PERCENT) {
                return Result(ComparisonStatus.UNRELIABLE, foundSum, null, null)
            }
            return Result(ComparisonStatus.COMPLETE, foundSum, savings, percent)
        }
        // Partial: the priced parts alone are a lower bound on the separate cost.
        val lowerBoundSavings = foundSum - bundlePriceSar
        return if (lowerBoundSavings > 0.0) {
            val percent = ((lowerBoundSavings / foundSum) * 100.0).roundToInt()
            if (percent > MAX_BELIEVABLE_SAVINGS_PERCENT) {
                Result(ComparisonStatus.UNRELIABLE, foundSum, null, null)
            } else {
                Result(ComparisonStatus.PARTIAL, foundSum, lowerBoundSavings, percent)
            }
        } else {
            Result(ComparisonStatus.PARTIAL, foundSum, null, null)
        }
    }

    /** Re-computes [bundle]'s totals from its current component prices. */
    fun apply(bundle: BundleDeal, components: List<BundleComponent>, checkedAt: Long): BundleDeal {
        val r = compute(bundle.deal.breakdown.totalLandedSar, components)
        return bundle.copy(
            components = components,
            comparison = r.status,
            separateTotalSar = r.separateTotalSar,
            savingsSar = r.savingsSar,
            savingsPercent = r.savingsPercent,
            checkedAt = checkedAt
        )
    }

    /** True when the bundle shows exact, believable savings that are worth a notification. */
    fun hasRealSavings(bundle: BundleDeal): Boolean =
        bundle.comparison == ComparisonStatus.COMPLETE && (bundle.savingsSar ?: 0.0) > 0.0
}

/**
 * Chooses a real store price for one bundle part from live search results, rejecting other
 * products (laptops for a GPU query, kits for a board query), out-of-range prices and outliers.
 */
object ComponentPricePicker {

    private data class Bounds(val min: Double, val max: Double)

    private val BOUNDS = mapOf(
        ComponentRole.CPU to Bounds(150.0, 8_000.0),
        ComponentRole.GPU to Bounds(400.0, 15_000.0),
        ComponentRole.RAM to Bounds(50.0, 3_000.0),
        ComponentRole.STORAGE to Bounds(60.0, 4_000.0),
        ComponentRole.MOTHERBOARD to Bounds(250.0, 4_000.0),
        ComponentRole.PSU to Bounds(20.0, 2_500.0),
        ComponentRole.CASE to Bounds(15.0, 2_000.0),
        ComponentRole.COOLER to Bounds(10.0, 1_500.0),
        ComponentRole.BOARD to Bounds(20.0, 2_500.0),
        ComponentRole.MEMORY_CARD to Bounds(15.0, 500.0),
        ComponentRole.CABLE to Bounds(5.0, 250.0),
        ComponentRole.CONTROLLER to Bounds(100.0, 900.0),
        ComponentRole.ACCESSORY to Bounds(5.0, 3_000.0)
    )

    private val IC = RegexOption.IGNORE_CASE
    private val WHOLE_SYSTEM = Regex(
        """\b(?:laptop|notebook|desktop|gaming\s+pc|computer|pc\s+build|prebuilt|pre-built|tower|bundle|combo|kit|set|workstation|mini\s+pc|all[\s-]in[\s-]one)\b|لابتوب|كمبيوتر|تجميعة|طقم|حزمة""",
        IC
    )
    private val USED = Regex("""\b(?:used|refurbished|renewed|open\s+box|for\s+parts|broken)\b|مستعمل|مجدد""", IC)
    private val RAM_WORDS = Regex("""\b(?:ram|memory|ddr[345]|dimm|udimm)\b|رام|ذاكرة""", IC)
    private val MULTI_STICK = Regex("""\b[2-8]\s?[x×]\s?\d{1,2}\s?GB\b|\bkit\s+of\s+[2-8]\b""", IC)
    private val LAPTOP_RAM = Regex("""\bso-?dimm\b""", IC)
    private val STORAGE_WORDS = Regex("""\b(?:ssd|nvme|m\.2|hdd|hard\s+drive|solid\s+state)\b""", IC)
    private val EXTERNAL = Regex("""\b(?:external|portable|usb\s+flash|enclosure)\b""", IC)
    private val PSU_WORDS = Regex("""\b(?:power\s+supply|psu|adapter|charger)\b|مزود|شاحن""", IC)
    private val BOARD_ACCESSORY = Regex("""\b(?:case|cover|enclosure|hat|shield|cable|charger|adapter|fan|cooler|heatsink)\b""", IC)
    private val CONSOLE_ACCESSORY = Regex("""\b(?:case|cover|skin|stand|charging\s+station|dock|controller|headset|cable)\b""", IC)

    /**
     * Picks the cheapest believable listing for [component], or null when none qualifies.
     * [bundlePriceSar] caps any single part (a part costing far more than the whole bundle is a mismatch).
     */
    fun pick(component: BundleComponent, candidates: List<DealItem>, bundlePriceSar: Double): DealItem? {
        if (component.status == ComponentPriceStatus.UNSPECIFIED || component.searchQuery.isBlank()) return null
        val bounds = BOUNDS[component.role]
        val cap = if (bundlePriceSar > 0.0) bundlePriceSar * 1.2 / component.quantity.coerceAtLeast(1) else Double.MAX_VALUE
        val matching = candidates.filter { deal ->
            val price = deal.breakdown.totalLandedSar
            price > 0.0 &&
                price <= cap &&
                (bounds == null || price in bounds.min..bounds.max) &&
                (component.role != ComponentRole.MAIN_PRODUCT || QueryAndFilterEngine.isPricePlausible(deal.title, deal.breakdown.itemPriceSar)) &&
                !USED.containsMatchIn(deal.title) &&
                titleFits(component, deal.title)
        }
        if (matching.isEmpty()) return null
        val cleaned = QueryAndFilterEngine.filterSuspiciousLowPrices(matching)
        if (cleaned.isEmpty()) return null
        val prices = cleaned.map { it.breakdown.totalLandedSar }.sorted()
        val median = prices[prices.size / 2]
        return cleaned
            .filter { cleaned.size < 3 || it.breakdown.totalLandedSar >= median * 0.5 }
            .minByOrNull { it.breakdown.totalLandedSar }
    }

    fun titleFits(component: BundleComponent, title: String): Boolean {
        val t = QueryAndFilterEngine.normalizeDigits(title)
        if (!QueryAndFilterEngine.matchesListing(component.searchQuery.coreTerms(component.role), t, strictMode = true, mutedWords = emptySet(), allowAccessories = component.role.isAccessory)) {
            return false
        }
        return when (component.role) {
            ComponentRole.CPU, ComponentRole.GPU, ComponentRole.MOTHERBOARD -> !WHOLE_SYSTEM.containsMatchIn(t)
            ComponentRole.RAM -> RAM_WORDS.containsMatchIn(t) && !WHOLE_SYSTEM.containsMatchIn(t) && !LAPTOP_RAM.containsMatchIn(t) &&
                !MULTI_STICK.containsMatchIn(t)
            ComponentRole.STORAGE -> STORAGE_WORDS.containsMatchIn(t) && !WHOLE_SYSTEM.containsMatchIn(t) && !EXTERNAL.containsMatchIn(t)
            ComponentRole.PSU -> PSU_WORDS.containsMatchIn(t) && !WHOLE_SYSTEM.containsMatchIn(t)
            ComponentRole.BOARD -> !WHOLE_SYSTEM.containsMatchIn(t) && !BOARD_ACCESSORY.containsMatchIn(BundleHunterText.head(t))
            ComponentRole.MAIN_PRODUCT -> !WHOLE_SYSTEM.containsMatchIn(t) && !Regex("""\b(?:with)\b|\s\+\s""", IC).containsMatchIn(t) &&
                !(ComponentExtractor.isConsole(component.partName) && CONSOLE_ACCESSORY.containsMatchIn(t))
            else -> !Regex("""\b(?:bundle|combo|kit)\b""", IC).containsMatchIn(t)
        }
    }

    /** The identifying words of a part query, without generic nouns that stores phrase differently. */
    private fun String.coreTerms(role: ComponentRole): String {
        val generic = Regex(
            """\b(?:processor|graphics card|desktop ram|power supply|development board|board|console|wireless controller|controller|card|cable|case)\b""",
            IC
        )
        val stripped = generic.replace(this, " ").replace(Regex("""\s+"""), " ").trim()
        return stripped.ifBlank { this }
    }
}

/** Builds a short Arabic description of a listing and, for bundles, of what it contains. */
object ProductSummary {

    private val KIND_INTRO = mapOf(
        BundleKind.PREBUILT to "تجميعة كمبيوتر جاهزة",
        BundleKind.STARTER_KIT to "طقم يجمع الجهاز مع ملحقاته",
        BundleKind.BUNDLE to "بندل يضم المنتج مع إضافات",
        BundleKind.MULTI_PACK to "عبوة متعددة"
    )

    fun build(title: String, kind: BundleKind?, components: List<BundleComponent>, packCount: Int = 1): String {
        val clean = BundleHunterText.cleanTitle(title)
        if (kind == null || components.isEmpty()) return clean
        val intro = KIND_INTRO[kind] ?: "بندل"
        return when (kind) {
            BundleKind.MULTI_PACK -> "$intro من $packCount قطع: ${components.first().partName}."
            else -> {
                val parts = components.joinToString("، ") { c ->
                    val qty = if (c.quantity > 1) " ×${c.quantity}" else ""
                    "${c.labelAr} ${c.partName}$qty"
                }
                "$intro: $parts."
            }
        }
    }
}
