package com.example.domain.engine

import com.example.domain.model.ProductSpec

/**
 * Pulls human-readable specs out of a listing title for the deal details sheet
 * (storage, memory, screen, power, refresh rate, network, colour, pack size, resolution).
 */
object SpecExtractor {

    private val GB_REGEX = Regex("""\b(\d{1,4})\s?(gb|tb)\b""")
    private val RAM_HINT_REGEX = Regex("""\b(\d{1,3})\s?gb\s?(?:ram|lpddr\d*x?|ddr\d)\b""")
    private val SCREEN_REGEX = Regex("""\b(\d{1,2}(?:\.\d)?)\s?(?:inch|inches|in\b|"|”|بوصة|انش|إنش)""")
    private val WATT_REGEX = Regex("""\b(\d{2,4})\s?w\b""")
    private val HZ_REGEX = Regex("""\b(\d{2,3})\s?hz\b""")
    private val PACK_REGEX = Regex("""\b(\d{1,2})\s?-?\s?(?:pack|pcs|pieces|count|قطع|حبات|عبوات)\b|\bpack\s+of\s+(\d{1,2})\b""")
    private val RESOLUTION_REGEX = Regex("""\b(8k|4k|qhd|2k|fhd|1080p|1440p|uhd)\b""")

    private val COLORS = listOf(
        "black" to "أسود", "white" to "أبيض", "silver" to "فضي", "gray" to "رمادي", "grey" to "رمادي",
        "blue" to "أزرق", "navy" to "كحلي", "green" to "أخضر", "red" to "أحمر", "pink" to "وردي",
        "gold" to "ذهبي", "purple" to "بنفسجي", "titanium" to "تيتانيوم", "graphite" to "جرافيت",
        "cream" to "كريمي", "yellow" to "أصفر", "orange" to "برتقالي"
    )

    fun extract(title: String): List<ProductSpec> {
        val text = QueryAndFilterEngine.normalizeDigits(title).lowercase()
        val specs = mutableListOf<ProductSpec>()

        val explicitRam = RAM_HINT_REGEX.find(text)?.groupValues?.get(1)?.toIntOrNull()
        val capacities = GB_REGEX.findAll(text).map { m ->
            val n = m.groupValues[1].toInt()
            if (m.groupValues[2] == "tb") n * 1024 else n
        }.distinct().sorted().toList()

        val ramGb = explicitRam ?: capacities.firstOrNull { it in 1..32 && capacities.size >= 2 }
            ?: capacities.singleOrNull()?.takeIf { it <= 16 }
        val storageGb = capacities.lastOrNull { it >= 32 && it != ramGb }

        ramGb?.let { specs += ProductSpec("الذاكرة (RAM)", "${it}GB") }
        storageGb?.let { specs += ProductSpec("التخزين", if (it >= 1024 && it % 1024 == 0) "${it / 1024}TB" else "${it}GB") }
        SCREEN_REGEX.find(text)?.groupValues?.get(1)?.let { specs += ProductSpec("الشاشة", "$it بوصة") }
        RESOLUTION_REGEX.find(text)?.groupValues?.get(1)?.let { specs += ProductSpec("الدقة", it.uppercase()) }
        HZ_REGEX.find(text)?.groupValues?.get(1)?.let { specs += ProductSpec("معدل التحديث", "${it}Hz") }
        WATT_REGEX.find(text)?.groupValues?.get(1)?.let { specs += ProductSpec("القدرة", "${it}W") }
        if (Regex("""\b5g\b""").containsMatchIn(text)) specs += ProductSpec("الشبكة", "5G")
        packCount(title)?.let { specs += ProductSpec("العدد", "$it قطع") }
        COLORS.firstOrNull { (en, ar) -> Regex("""\b$en\b""").containsMatchIn(text) || text.contains(ar) }
            ?.let { specs += ProductSpec("اللون", it.second) }
        return specs
    }

    /** Multi-pack quantity ("2-Pack", "3 pcs", "pack of 4", "x2"), or null for a single item. */
    fun packCount(title: String): Int? {
        val text = QueryAndFilterEngine.normalizeDigits(title).lowercase()
        PACK_REGEX.find(text)?.let { m ->
            val n = (m.groupValues[1].ifBlank { m.groupValues[2] }).toIntOrNull()
            if (n != null && n in 2..24) return n
        }
        Regex("""(?:^|\s)[x×]\s?(\d)\b""").find(text)?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in 2..12 }?.let { return it }
        return null
    }
}
