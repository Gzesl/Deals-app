package com.example.domain.engine

import com.example.domain.model.BundleComponent
import com.example.domain.model.BundleKind
import com.example.domain.model.ComponentPriceStatus
import com.example.domain.model.ComponentRole

/**
 * Pulls the individual parts out of a kit / bundle / prebuilt / multi-pack title (CPU, GPU, RAM incl.
 * DDR4/DDR5, SSD/NVMe, motherboard, PSU, Raspberry Pi board and accessories, consoles and controllers)
 * together with a store search query for pricing each one. Parts named only generically ("case",
 * "Ryzen 5", "16GB RAM") are kept for the description but marked [ComponentPriceStatus.UNSPECIFIED],
 * because no honest price can be matched without a model.
 */
object ComponentExtractor {

    private val IC = setOf(RegexOption.IGNORE_CASE)

    // ---- PC parts ----
    private val RYZEN = Regex("""\b(?:AMD\s+)?Ryzen\s*([3579])(?:\s+(?:PRO\s+)?(\d{4,5}[A-Z0-9]{0,3}))?\b""", IC)
    private val CORE_ULTRA = Regex("""\b(?:Intel\s+)?Core\s+Ultra\s+([579])(?:[\s-]+(\d{3}[A-Z]{0,2}))?\b""", IC)
    private val CORE_I = Regex("""\b(?:Intel\s+)?(?:Core\s+)?i([3579])(?:[\s-]?(\d{4,5}[A-Z]{0,2}))?\b""", IC)
    private val GPU_NV = Regex("""\b(?:NVIDIA\s+)?(?:GeForce\s+)?((?:RTX|GTX)\s?\d{3,4}(?:\s?Ti)?(?:\s?Super)?)\b""", IC)
    private val GPU_AMD = Regex("""\b(?:AMD\s+)?(?:Radeon\s+)?(RX\s?\d{3,4}(?:\s?XTX|\s?XT|\s?GRE)?)\b""", IC)
    private val GPU_ARC = Regex("""\b(?:Intel\s+)?(Arc\s+[AB]\d{3})\b""", IC)
    private val RAM_DDR = Regex("""\b(\d{1,3})\s?GB\s*(?:\(\s*\d\s?[x×]\s?\d{1,2}\s?GB\s*\)\s*)?(?:RAM\s*)?(DDR[345])(?:[\s-]?(\d{4}))?""", IC)
    private val RAM_PLAIN = Regex("""\b(\d{1,3})\s?GB\s*(?:of\s+)?(?:RAM|Memory)\b""", IC)
    private val DDR_ANY = Regex("""\bDDR([345])\b""", IC)
    private val STORAGE = Regex("""\b(\d{3,4}\s?GB|\d{1,2}\s?TB)\s*(?:PCIe\s*)?(?:Gen\s?\d\s*)?(M\.2\s*)?(NVMe|SSD|HDD|M\.2)(?:\s*(NVMe|SSD))?""", IC)
    private val CHIPSET = Regex("""\b([ABHXZ][3-9]\d0[EM]?)\b""", IC)
    private val PSU_W = Regex("""\b(\d{3,4})\s?W\b(?:\s*(?:80\s?\+?\s?(?:Plus\s?)?(Bronze|Gold|Platinum|Titanium)))?""", IC)
    private val PC_CONTEXT = Regex("""\b(?:pc|desktop|gaming\s+computer|computer|tower|prebuilt|pre-built|workstation|rig|pc build)\b|تجميعة|كمبيوتر""", IC)

    // ---- maker boards ----
    private val PI_BOARD = Regex(
        """\bRaspberry\s*Pi\s*(5|4|400|500|3\s*B\+?|3|Zero\s*2\s*W|Zero\s*W?|Pico\s*2\s*W?|Pico\s*W?|Pico)(?:\s*Model\s*B)?(?:\s*\(?\s*(\d{1,2})\s?GB\)?)?""",
        IC
    )
    private val ARDUINO = Regex("""\bArduino\s+(Uno|Mega|Nano|Leonardo|Due|Micro)(?:\s+(R\d|2560|Every|ESP32|33 BLE))?""", IC)
    private val ESP32 = Regex("""\bESP32(?:-[A-Z0-9]+)?\b""", IC)
    private val MICRO_SD = Regex("""\b(\d{2,3})\s?GB\s*(?:Class\s*10\s*)?(?:micro\s?SD(?:XC|HC)?|SD\s*card|TF(?:\s*card)?)""", IC)
    private val MICRO_SD_ANY = Regex("""\bmicro\s?SD|\bSD\s*card\b|\bTF\s*card\b|بطاقة ذاكرة|كرت ذاكرة""", IC)
    private val PSU_SMALL = Regex("""\b(?:(\d{1,3}(?:\.\d)?)\s?W\s*)?(?:USB-?C\s*)?(?:power\s+supply|power\s+adapter|charger|psu)\b|شاحن|مزود طاقة|محول طاقة""", IC)
    private val CASE_WORD = Regex("""\b(?:case|enclosure|housing|chassis)\b|كيس|علبة|كفر|حافظة""", IC)
    private val COOLER_WORD = Regex("""\b(?:active\s+cooler|cooler|cooling|fan|heat\s?sink|AIO|liquid\s+cool\w*)\b|مروحة|مبرد|تبريد""", IC)
    private val MICRO_HDMI = Regex("""\bmicro\s?-?HDMI\b""", IC)
    private val HDMI = Regex("""\bHDMI(?:\s+cable)?\b""", IC)
    private val BREADBOARD = Regex("""\bbreadboard\b""", IC)
    private val JUMPERS = Regex("""\bjumper\s+wires?\b|\bdupont\b""", IC)
    private val SENSORS = Regex("""\bsensors?\b|حساس""", IC)

    // ---- consoles ----
    private val CONSOLE = Regex(
        """\b(PlayStation\s*5(?:\s+(?:Slim|Pro))?(?:\s+Digital(?:\s+Edition)?)?|PS5(?:\s+(?:Slim|Pro))?(?:\s+Digital(?:\s+Edition)?)?|Xbox\s+Series\s+[XS]|Nintendo\s+Switch(?:\s*2|\s+OLED|\s+Lite)?|Steam\s+Deck(?:\s+OLED)?|Meta\s+Quest\s*3S?)""",
        IC
    )
    private val CONTROLLER = Regex("""\b(\d)?\s*(?:extra\s+|additional\s+|x\s?)?(?:DualSense|wireless\s+controllers?|controllers?|gamepads?|joy-?cons?)\b|يد تحكم|أيادي تحكم""", IC)
    private val GAME = Regex("""\b(?:game|games|bundle\s+edition)\b|لعبة|ألعاب""", IC)

    // ---- peripherals ----
    private val KEYBOARD = Regex("""\bkeyboard\b|كيبورد|لوحة مفاتيح""", IC)
    private val MOUSE = Regex("""\bmouse\b|ماوس|فأرة""", IC)
    private val MONITOR = Regex("""\b(\d{2}(?:\.\d)?)\s?(?:"|”|inch|in)?\s*(?:gaming\s+)?monitor\b|\bmonitor\b|شاشة""", IC)
    private val HEADSET = Regex("""\b(?:headset|headphones?)\b|سماعة""", IC)

    private val EXTRAS_SPLIT = Regex("""\s+(?:with|w/|plus|\+|incl\.?|including|&)\s+|\s*[|,]\s*|\s+-\s+|\s+مع\s+""", IC)
    private val PACK_WORDS = Regex(
        """\(?\b\d{1,2}\s?-?\s?(?:pack|pcs|pieces|count|قطع|حبات)\b\)?|\bpack\s+of\s+\d{1,2}\b|(?:^|\s)[x×]\s?\d\b""",
        IC
    )

    fun extract(title: String, kind: BundleKind, packCount: Int, contextQuery: String = ""): List<BundleComponent> {
        val text = QueryAndFilterEngine.normalizeDigits(title).replace(Regex("""\s+"""), " ").trim()
        val parts = when {
            kind == BundleKind.MULTI_PACK -> multiPack(text, packCount)
            isPc(text) -> pcParts(text)
            PI_BOARD.containsMatchIn(text) || ARDUINO.containsMatchIn(text) || ESP32.containsMatchIn(text) -> makerParts(text)
            CONSOLE.containsMatchIn(text) -> consoleParts(text)
            else -> genericParts(text, contextQuery)
        }
        return parts
            .distinctBy { it.role to it.partName.lowercase() }
            .take(10)
    }

    private val RAM_KIT = Regex("""\b(\d{2,3})\s?GB\s*\(?\s*([2-4])\s?[x×]\s?(\d{1,2})\s?GB\s*\)?""", IC)
    private val RAM_KIT_SHORT = Regex("""\b([2-4])\s?[x×]\s?(\d{1,2})\s?GB\b""", IC)

    /** A multi-stick memory kit ("32GB (2x16GB) DDR5-6000"), priced against buying the same sticks singly. */
    fun ramKit(text: String): BundleComponent? {
        val ddr = DDR_ANY.find(text)?.groupValues?.get(1) ?: return null
        if (isPc(text)) return null
        val (count, size) = RAM_KIT.find(text)?.let { it.groupValues[2] to it.groupValues[3] }
            ?: RAM_KIT_SHORT.find(text)?.let { it.groupValues[1] to it.groupValues[2] }
            ?: return null
        val speed = Regex("""DDR$ddr[\s-]?(\d{4})|(\d{4})\s?MHz""", IC).find(text)?.let { m ->
            m.groupValues[1].ifBlank { m.groupValues[2] }
        }.orEmpty()
        val name = "${size}GB DDR$ddr" + if (speed.isNotBlank()) " $speed" else ""
        return priced(ComponentRole.RAM, name, "${size}GB DDR$ddr ${speed.ifBlank { "" }} desktop RAM".replace(Regex("""\s+"""), " "), count.toInt())
    }

    fun isConsole(text: String): Boolean = CONSOLE.containsMatchIn(text)

    fun isPc(text: String): Boolean {
        val hasCpu = RYZEN.containsMatchIn(text) || CORE_ULTRA.containsMatchIn(text) || CORE_I.containsMatchIn(text)
        val hasGpu = GPU_NV.containsMatchIn(text) || GPU_AMD.containsMatchIn(text) || GPU_ARC.containsMatchIn(text)
        return (hasCpu && hasGpu) || ((hasCpu || hasGpu) && PC_CONTEXT.containsMatchIn(text))
    }

    private fun priced(role: ComponentRole, name: String, query: String, qty: Int = 1) =
        BundleComponent(role = role, partName = tidy(name), searchQuery = tidy(query), quantity = qty)

    private fun unspecified(role: ComponentRole, name: String, qty: Int = 1) =
        BundleComponent(
            role = role,
            partName = tidy(name),
            searchQuery = "",
            quantity = qty,
            status = ComponentPriceStatus.UNSPECIFIED
        )

    private fun tidy(s: String) = s.replace(Regex("""\s+"""), " ").trim()

    // ---------------- PC ----------------

    private fun pcParts(text: String): List<BundleComponent> {
        val out = mutableListOf<BundleComponent>()

        RYZEN.find(text)?.let { m ->
            val tier = m.groupValues[1]
            val model = m.groupValues[2]
            out += if (model.isNotBlank()) {
                priced(ComponentRole.CPU, "Ryzen $tier ${model.uppercase()}", "AMD Ryzen $tier ${model.uppercase()} processor")
            } else {
                unspecified(ComponentRole.CPU, "Ryzen $tier (الطراز غير محدد)")
            }
        } ?: CORE_ULTRA.find(text)?.let { m ->
            val model = m.groupValues[2]
            out += if (model.isNotBlank()) {
                priced(ComponentRole.CPU, "Core Ultra ${m.groupValues[1]} ${model.uppercase()}", "Intel Core Ultra ${m.groupValues[1]} ${model.uppercase()} processor")
            } else {
                unspecified(ComponentRole.CPU, "Core Ultra ${m.groupValues[1]} (الطراز غير محدد)")
            }
        } ?: CORE_I.find(text)?.let { m ->
            val model = m.groupValues[2]
            out += if (model.isNotBlank()) {
                priced(ComponentRole.CPU, "Core i${m.groupValues[1]}-${model.uppercase()}", "Intel Core i${m.groupValues[1]}-${model.uppercase()} processor")
            } else {
                unspecified(ComponentRole.CPU, "Core i${m.groupValues[1]} (الطراز غير محدد)")
            }
        }

        (GPU_NV.find(text) ?: GPU_AMD.find(text) ?: GPU_ARC.find(text))?.let { m ->
            val name = normalizeGpu(m.groupValues[1])
            out += priced(ComponentRole.GPU, name, "$name graphics card")
        }

        val ram = RAM_DDR.find(text)
        if (ram != null) {
            val size = ram.groupValues[1]
            val ddr = ram.groupValues[2].uppercase()
            val speed = ram.groupValues[3]
            val name = "${size}GB $ddr" + if (speed.isNotBlank()) " $speed" else ""
            out += priced(ComponentRole.RAM, name, "${size}GB $ddr desktop RAM")
        } else {
            RAM_PLAIN.find(text)?.let { m ->
                val size = m.groupValues[1].toInt()
                if (size in 4..256) {
                    val ddr = DDR_ANY.find(text)?.groupValues?.get(1)
                    out += if (ddr != null) {
                        priced(ComponentRole.RAM, "${size}GB DDR$ddr", "${size}GB DDR$ddr desktop RAM")
                    } else {
                        unspecified(ComponentRole.RAM, "${size}GB (نوع DDR غير محدد)")
                    }
                }
            }
        }

        STORAGE.findAll(text).take(2).forEach { m ->
            val cap = m.groupValues[1].replace(" ", "").uppercase()
            val tokens = listOf(m.groupValues[2], m.groupValues[3], m.groupValues[4]).joinToString(" ").uppercase()
            val type = when {
                "NVME" in tokens || "M.2" in tokens -> "NVMe SSD"
                "HDD" in tokens -> "HDD"
                else -> "SSD"
            }
            out += priced(ComponentRole.STORAGE, "$cap $type", "$cap $type")
        }

        CHIPSET.findAll(text)
            .map { it.groupValues[1].uppercase() }
            .firstOrNull { chip -> !Regex("""(RTX|GTX|RX)\s?$chip""", IC).containsMatchIn(text) }
            ?.let { chip -> out += priced(ComponentRole.MOTHERBOARD, "$chip motherboard", "$chip motherboard") }

        PSU_W.findAll(text).firstOrNull { (it.groupValues[1].toIntOrNull() ?: 0) in 300..1600 }?.let { m ->
            val rating = m.groupValues[2].takeIf { it.isNotBlank() }?.let { " 80+ ${it.replaceFirstChar(Char::uppercase)}" }.orEmpty()
            out += priced(ComponentRole.PSU, "${m.groupValues[1]}W$rating", "${m.groupValues[1]}W$rating power supply")
        }

        if (CASE_WORD.containsMatchIn(text)) out += unspecified(ComponentRole.CASE, "كيس (الطراز غير محدد)")
        if (COOLER_WORD.containsMatchIn(text)) out += unspecified(ComponentRole.COOLER, "تبريد (الطراز غير محدد)")
        out += peripherals(text)
        return out
    }

    private fun normalizeGpu(raw: String): String =
        raw.uppercase()
            .replace(Regex("""^(RTX|GTX|RX)\s?"""), "$1 ")
            .replace(Regex("""\s?TI\b"""), " Ti")
            .replace(Regex("""\s?SUPER\b"""), " Super")
            .replace(Regex("""^ARC"""), "Arc")
            .trim()

    // ---------------- maker kits ----------------

    private fun makerParts(text: String): List<BundleComponent> {
        val out = mutableListOf<BundleComponent>()
        var boardName = ""
        PI_BOARD.find(text)?.let { m ->
            val model = m.groupValues[1].replace(Regex("""\s+"""), " ").trim()
            val ram = m.groupValues[2]
            boardName = "Raspberry Pi $model"
            val name = boardName + if (ram.isNotBlank()) " ${ram}GB" else ""
            out += priced(ComponentRole.BOARD, name, name)
        } ?: ARDUINO.find(text)?.let { m ->
            boardName = "Arduino ${m.groupValues[1]}" + m.groupValues[2].takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
            out += priced(ComponentRole.BOARD, boardName, "$boardName board")
        } ?: ESP32.find(text)?.let { m ->
            boardName = m.value.uppercase()
            out += priced(ComponentRole.BOARD, "$boardName development board", "$boardName development board")
        }
        val isPi = boardName.startsWith("Raspberry Pi")
        val head = BundleHunterText.head(text)
        val extras = text.removePrefix(head)

        PSU_SMALL.find(extras.ifBlank { text })?.takeIf { extras.isNotBlank() || CASE_WORD.containsMatchIn(text) }?.let { m ->
            val watts = m.groupValues[1]
            val name = "مزود طاقة" + if (watts.isNotBlank()) " ${watts}W" else ""
            out += if (isPi) {
                priced(ComponentRole.PSU, name, "$boardName ${if (watts.isNotBlank()) "${watts}W " else ""}power supply")
            } else {
                unspecified(ComponentRole.PSU, "$name (الطراز غير محدد)")
            }
        }
        if (CASE_WORD.containsMatchIn(extras.ifBlank { text })) {
            out += if (isPi) priced(ComponentRole.CASE, "علبة $boardName", "$boardName case")
            else unspecified(ComponentRole.CASE, "علبة (الطراز غير محدد)")
        }
        MICRO_SD.find(text)?.let { m ->
            out += priced(ComponentRole.MEMORY_CARD, "microSD ${m.groupValues[1]}GB", "${m.groupValues[1]}GB microSD card")
        } ?: run {
            if (MICRO_SD_ANY.containsMatchIn(extras)) out += unspecified(ComponentRole.MEMORY_CARD, "بطاقة microSD (السعة غير محددة)")
        }
        if (COOLER_WORD.containsMatchIn(extras)) {
            out += if (isPi && boardName.contains(" 5")) priced(ComponentRole.COOLER, "Active Cooler", "Raspberry Pi 5 active cooler")
            else if (isPi) priced(ComponentRole.COOLER, "مروحة تبريد", "Raspberry Pi fan heatsink")
            else unspecified(ComponentRole.COOLER, "تبريد")
        }
        when {
            MICRO_HDMI.containsMatchIn(text) -> out += priced(ComponentRole.CABLE, "كيبل Micro HDMI", "micro HDMI to HDMI cable")
            HDMI.containsMatchIn(extras) -> out += priced(ComponentRole.CABLE, "كيبل HDMI", "HDMI cable")
        }
        if (BREADBOARD.containsMatchIn(text)) out += priced(ComponentRole.ACCESSORY, "Breadboard", "830 point breadboard")
        if (JUMPERS.containsMatchIn(text)) out += priced(ComponentRole.ACCESSORY, "أسلاك Jumper", "jumper wires")
        if (SENSORS.containsMatchIn(text)) out += unspecified(ComponentRole.ACCESSORY, "حساسات متنوعة")
        out += peripherals(extras)
        return out
    }

    // ---------------- consoles ----------------

    private fun consoleParts(text: String): List<BundleComponent> {
        val out = mutableListOf<BundleComponent>()
        val console = CONSOLE.find(text)!!.value.replace(Regex("""\s+"""), " ").trim()
        out += priced(ComponentRole.MAIN_PRODUCT, console, "$console console")
        val head = BundleHunterText.head(text)
        val extras = text.removePrefix(head)
        CONTROLLER.find(extras)?.let { m ->
            val qty = m.groupValues[1].toIntOrNull()?.coerceIn(1, 4) ?: 1
            val query = when {
                Regex("""ps5|playstation""", IC).containsMatchIn(console) -> "DualSense wireless controller"
                Regex("""xbox""", IC).containsMatchIn(console) -> "Xbox wireless controller"
                Regex("""switch""", IC).containsMatchIn(console) -> "Nintendo Switch Pro Controller"
                else -> ""
            }
            out += if (query.isNotBlank()) priced(ComponentRole.CONTROLLER, query.removeSuffix(" wireless controller") + " controller", query, qty)
            else unspecified(ComponentRole.CONTROLLER, "يد تحكم", qty)
        }
        if (GAME.containsMatchIn(extras)) out += unspecified(ComponentRole.GAME, "لعبة مرفقة (العنوان غير محدد)")
        out += peripherals(extras)
        return out
    }

    // ---------------- multi-pack / generic ----------------

    private fun multiPack(text: String, packCount: Int): List<BundleComponent> {
        val single = PACK_WORDS.replace(text, " ")
            .let { BundleHunterText.head(it) }
            .split(' ')
            .filter { it.isNotBlank() }
            .take(9)
            .joinToString(" ")
        return listOf(priced(ComponentRole.MAIN_PRODUCT, single, single, qty = packCount.coerceAtLeast(2)))
    }

    private fun genericParts(text: String, contextQuery: String): List<BundleComponent> {
        val out = mutableListOf<BundleComponent>()
        val head = BundleHunterText.head(text).split(' ').filter { it.isNotBlank() }.take(8).joinToString(" ")
        if (head.isNotBlank()) out += priced(ComponentRole.MAIN_PRODUCT, head, head)
        EXTRAS_SPLIT.split(text.removePrefix(BundleHunterText.head(text)))
            .map { it.trim() }
            .filter { it.length in 3..60 }
            .take(5)
            .forEach { segment ->
                val words = segment.split(' ').filter { it.isNotBlank() }
                // Only extras with a concrete spec (e.g. "25W Charger", "128GB microSD") can be priced honestly
                out += if (segment.any(Char::isDigit) && words.size in 2..6) {
                    priced(ComponentRole.ACCESSORY, segment, segment)
                } else {
                    unspecified(ComponentRole.ACCESSORY, segment)
                }
            }
        return out
    }

    private fun peripherals(text: String): List<BundleComponent> {
        val out = mutableListOf<BundleComponent>()
        if (KEYBOARD.containsMatchIn(text)) out += unspecified(ComponentRole.KEYBOARD, "لوحة مفاتيح (الطراز غير محدد)")
        if (MOUSE.containsMatchIn(text)) out += unspecified(ComponentRole.MOUSE, "ماوس (الطراز غير محدد)")
        if (MONITOR.containsMatchIn(text)) out += unspecified(ComponentRole.MONITOR, "شاشة (الطراز غير محدد)")
        if (HEADSET.containsMatchIn(text)) out += unspecified(ComponentRole.HEADSET, "سماعة (الطراز غير محدد)")
        return out
    }
}

/** Title helpers shared by the extractor and the summary builder. */
object BundleHunterText {
    private val HEAD_SPLIT = Regex("""\s+(?:with|w/|plus|\+|incl\.?|including|bundle|kit|combo|&)\s+|\s*[|,(\[]\s*|\s+-\s+|\s+مع\s+""", RegexOption.IGNORE_CASE)

    /** The product part of a listing title, before "with ...", "+ ...", "| ...", "(...)". */
    fun head(text: String): String = HEAD_SPLIT.split(text, limit = 2).first().trim()

    private val NOISE = Regex(
        """\b(?:new|brand new|original|official|hot sale|free shipping|fast shipping|best seller|limited offer|2024|2025|2026)\b|[★☆✅🔥⚡️]+""",
        RegexOption.IGNORE_CASE
    )

    /** Listing title without promo noise, duplicated separators or shouting, capped for display. */
    fun cleanTitle(title: String): String {
        val noNoise = NOISE.replace(title, " ")
            .replace(Regex("""\s*[|]+\s*"""), " | ")
            .replace(Regex("""([,\-|])\s*\1+"""), "$1")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', ',', '|', '-')
        val words = noNoise.split(' ')
        val decapped = words.joinToString(" ") { w ->
            if (w.length > 4 && w.all { !it.isLetter() || it.isUpperCase() } && w.any(Char::isLetter) &&
                !w.any(Char::isDigit)
            ) w.lowercase().replaceFirstChar(Char::uppercase) else w
        }
        return if (decapped.length > 160) decapped.take(157).trimEnd() + "…" else decapped
    }
}
