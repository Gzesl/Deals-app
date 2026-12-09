package com.example.domain.engine

import com.example.domain.model.DealCategory

/**
 * Tags a listing (or a typed search) with the deal category it belongs to by scoring keyword rules
 * in English and Arabic. Specific terms (a headset or console model) outweigh generic ones
 * ("controller", "charger"), so "Quest 3 Elite Strap" is VR, "car charger" is a car accessory and
 * "Raspberry Pi Pico" is maker gear, not a VR headset.
 */
object CategoryClassifier {

    private class Rule(val category: DealCategory, val weight: Int, pattern: String) {
        val regex = Regex(pattern, RegexOption.IGNORE_CASE)
    }

    // \b does not work next to Arabic letters, so Arabic terms are matched as plain substrings.
    private fun en(vararg words: String) = """\b(?:${words.joinToString("|")})\b"""
    private fun ar(vararg words: String) = words.joinToString("|")

    private val RULES = listOf(
        // ---- VR & accessories: any headset mention decides the category ----
        Rule(
            DealCategory.VR, 8,
            en(
                """meta\s+quest""", """quest\s?(?:2|3s?|pro)""", "oculus", """pico\s?(?:4|neo)\w*""", """ps\s?vr\s?2?""",
                """playstation\s+vr\s?2?""", """apple\s+vision\s+pro""", "vision pro", """valve\s+index""", """htc\s+vive""",
                "vive", """vr\s+headsets?""", """vr\s+glasses""", """virtual\s+reality""", """xreal""", """viture""",
                """rokid""", """ar\s+glasses""", """bigscreen\s+beyond"""
            ) + "|" + ar("نظارة واقع افتراضي", "نظارات الواقع الافتراضي", "واقع افتراضي", "نظارة vr", "كويست", "اوكولوس", "أوكولوس")
        ),
        Rule(
            DealCategory.VR, 5,
            en(
                """vr\s+(?:strap|head\s?strap|battery|cable|lens|lenses|cover|case|stand|dock|controller|grips?|accessor(?:y|ies))""",
                """elite\s+strap""", """head\s?strap""", """battery\s+strap""", """facial\s+interface""", """face\s+cover""",
                """link\s+cable""", """prescription\s+lens(?:es)?""", """lens\s+inserts?""", """touch\s+plus""", "vr"
            ) + "|" + ar("حزام رأس", "كابل لينك", "عدسات طبية للنظارة")
        ),

        // ---- games & platforms ----
        Rule(
            DealCategory.GAMING, 5,
            en(
                "ps5", "ps4", "playstation", "dualsense", "dualshock", "xbox", "nintendo", """switch\s?2""", """switch\s+(?:oled|lite)""",
                """joy-?cons?""", """steam\s+deck""", """rog\s+ally""", """legion\s+go""", """game\s+pass""", """ps\s+plus""",
                """playstation\s+plus""", """psn\s+(?:card|gift)""", """nintendo\s+eshop""", "amiibo"
            ) + "|" + ar("بلايستيشن", "بلاي ستيشن", "سويتش", "اكس بوكس", "إكس بوكس", "نينتندو")
        ),
        Rule(
            DealCategory.GAMING, 2,
            en("""game\s+(?:disc|edition|code)""", "gamepad", """controllers?""", """video\s+games?""", """digital\s+code""", "console") +
                "|" + ar("لعبة", "ألعاب", "العاب", "يد تحكم", "جهاز ألعاب")
        ),

        // ---- computers & components ----
        Rule(
            DealCategory.COMPUTING, 5,
            en(
                """rtx\s?\d{4}""", """gtx\s?\d{3,4}""", "radeon", """rx\s?\d{4}""", "ryzen", """core\s+(?:i[3579]|ultra)""", "threadripper",
                """ddr[45]""", "nvme", """m\.2""", "ssd", "motherboard", "mainboard", """[abxz][5-9]\d0[em]?""", """cpu\s+cooler""",
                """aio\s+(?:liquid\s+)?cooler""", """pc\s+case""", """atx\s+case""", """power\s+supply""", "psu", "laptop", "notebook",
                "macbook", "chromebook", """mini\s+pc""", """gaming\s+pc""", """desktop\s+pc""", """graphics\s+card""",
                """usb-?c\s+hub""", """docking\s+station""", """external\s+(?:ssd|hard\s+drive)""", "hdd"
            ) + "|" + ar("كرت شاشة", "كرت الشاشة", "معالج", "لابتوب", "لاب توب", "هارديسك", "تجميعة", "لوحة أم", "مزود طاقة")
        ),

        // ---- peripherals & audio ----
        Rule(
            DealCategory.PERIPHERALS_AUDIO, 4,
            en(
                """gaming\s+monitor""", """portable\s+monitor""", """\d{2}(?:\.\d)?\s?(?:"|inch|in)?\s*(?:qhd|uhd|4k|2k|oled|ips)?\s*monitor""",
                "monitor", """mechanical\s+keyboard""", "keyboard", """gaming\s+mouse""", """wireless\s+mouse""", "mouse",
                "headset", "headphones?", "microphone", "mic", "webcam", """audio\s+interface""", """audio\s+mixer""", "goxlr",
                "dac", """stream\s+deck""", """mouse\s?pad""", "lapdock", "nexdock"
            ) + "|" + ar("شاشة كمبيوتر", "شاشة العاب", "شاشة ألعاب", "شاشة محمولة", "كيبورد", "لوحة مفاتيح", "ماوس", "فأرة", "سماعة رأس", "مايكروفون", "ميكروفون", "كاميرا ويب")
        ),

        // ---- phones & tablets ----
        Rule(
            DealCategory.MOBILE_TABLETS, 5,
            en(
                "iphone", """galaxy\s+(?:s|z|a|note|fold|flip)\s?\d*\w*""", """pixel\s?\d""", "xiaomi", "redmi", "poco", "oneplus",
                "honor", "smartphone", """android\s+phone""", """5g\s+phone""", "ipad", """galaxy\s+tab""", "tablet", """apple\s+watch""",
                """galaxy\s+watch""", "smartwatch", """smart\s+watch""", "airpods", """galaxy\s+buds""", "earbuds", """\btws\b""",
                """power\s?bank""", "magsafe", """wall\s+charger""", """fast\s+charger""", """gan\s+charger""", """usb-?c\s+charger"""
            ) + "|" + ar("جوال", "جوالات", "هاتف", "ايفون", "آيفون", "ايباد", "آيباد", "تابلت", "ساعة ذكية", "سماعات لاسلكية", "باور بانك", "شاحن")
        ),

        // ---- networking & smart home ----
        Rule(
            DealCategory.NETWORKING, 5,
            en(
                "router", """wi-?fi\s?[67]e?""", """mesh\s+(?:wi-?fi|system)""", """access\s+point""", "modem", "mifi",
                """5g\s+(?:router|cpe|hotspot)""", """range\s+extender""", """network\s+switch""", """gigabit\s+switch""",
                """ethernet\s+(?:switch|cable)""", """cat\s?[5678]e?""", """smart\s+(?:plug|bulb|home|lock)""",
                """security\s+camera""", """ip\s+camera""", """video\s+doorbell""", """echo\s+(?:dot|show)""", "alexa", """google\s+nest""",
                "tp-link", "deco", "asus\\s+rt-\\w+"
            ) + "|" + ar("راوتر", "رواتر", "مقوي شبكة", "مقوي واي فاي", "كاميرا مراقبة", "منزل ذكي", "مودم")
        ),

        // ---- TVs & entertainment ----
        Rule(
            DealCategory.TV_ENTERTAINMENT, 5,
            en(
                """smart\s+tv""", """(?:oled|qled|neo\s+qled|mini\s?led|4k|8k|uhd)\s+tv""", """\d{2}\s?(?:"|inch|in)\s+(?:\w+\s+)?tv""",
                "television", "soundbar", """home\s+theat(?:er|re)""", "projector", "chromecast", """fire\s+tv""", """apple\s+tv""",
                """android\s+tv\s+box""", """tv\s+box""", "roku", """bluetooth\s+speaker""", """party\s+speaker""", "tv"
            ) + "|" + ar("تلفزيون", "شاشة تلفزيون", "ساوند بار", "مسرح منزلي", "بروجكتر", "جهاز عرض", "سماعة بلوتوث")
        ),

        // ---- home appliances ----
        Rule(
            DealCategory.HOME_APPLIANCES, 5,
            en(
                """coffee\s+(?:machine|maker)""", "espresso", "nespresso", "delonghi", """de'?longhi""", """robot\s+vacuum""", "vacuum",
                "dyson", "roborock", """air\s+fryer""", "blender", "microwave", "fridge", "refrigerator", """washing\s+machine""",
                "washer", "dryer", "dishwasher", """air\s+(?:conditioner|purifier)""", "humidifier", "kettle", """steam\s+iron""", "oven",
                """stand\s+mixer""", "toaster"
            ) + "|" + ar("قهوة", "ماكينة قهوة", "مكنسة", "مكنسة روبوت", "قلاية هوائية", "خلاط", "ميكرويف", "ثلاجة", "غسالة", "نشافة", "مكيف", "منقي هواء", "غلاية", "مكواة")
        ),

        // ---- car accessories ----
        Rule(
            DealCategory.CAR, 6,
            en(
                """dash\s?cam""", """car\s+(?:charger|mount|holder|vacuum|camera|cover|seat|jump\s+starter|fridge|wash|accessor(?:y|ies))""",
                """tire\s+inflator""", """tyre\s+inflator""", """air\s+compressor""", """jump\s+starter""", "obd2?", """wireless\s+carplay""",
                "carplay", """android\s+auto""", """reverse\s+camera"""
            ) + "|" + ar("سيارة", "للسيارة", "داش كام", "كاميرا سيارة", "منفاخ", "منفاخ إطارات", "شاحن سيارة", "حامل جوال للسيارة", "اشتراك السيارة")
        ),

        // ---- perfumes & personal care ----
        Rule(
            DealCategory.PERFUME_CARE, 5,
            en(
                "perfume", """eau\s+de\s+(?:parfum|toilette|cologne)""", "edp", "edt", "cologne", "fragrance", "oud", "shaver", "trimmer",
                """hair\s+(?:dryer|straightener|clipper)""", "straightener", """electric\s+toothbrush""", """oral-?b""", """one\s?blade""",
                "epilator", "skincare", "serum", "moisturi[sz]er", "sunscreen"
            ) + "|" + ar("عطر", "عطور", "دهن عود", "بخور", "ماكينة حلاقة", "مكينة حلاقة", "مجفف شعر", "سشوار", "فرشاة أسنان", "عناية بالبشرة")
        ),

        // ---- fashion & sports ----
        Rule(
            DealCategory.FASHION_SPORT, 4,
            en(
                "shoes", "sneakers", """running\s+shoes""", "nike", "adidas", "puma", """new\s+balance""", "asics", "jacket", "hoodie",
                """t-?shirt""", "jeans", "abaya", "thobe", "backpack", "handbag", "sunglasses", "treadmill", "dumbbells?", """yoga\s+mat""",
                "bicycle", "bike", """fitness\s+(?:tracker|band)""", "football", "camping", "tent"
            ) + "|" + ar("حذاء", "أحذية", "جزمة", "ملابس", "عباية", "ثوب", "شنطة", "حقيبة", "نظارة شمسية", "رياضة", "رياضي", "دراجة", "جهاز مشي", "دمبل", "تخييم")
        ),

        // ---- Raspberry Pi & electronics ----
        Rule(
            DealCategory.MAKER, 7,
            en(
                """raspberry\s*pi""", "rpi", "arduino", "esp32", "esp8266", """micro:?bit""", "cyberdeck", """orange\s+pi""", "radxa",
                "odroid", """jetson\s+nano""", "breadboard", "gpio", """sensor\s+kit""", """soldering\s+(?:iron|station)""", "pimoroni",
                "adafruit", "sparkfun", "seeed", "crowpi", "crowview"
            ) + "|" + ar("راسبيري", "اردوينو", "أردوينو", "سايبرديك", "قطع إلكترونية", "حساسات")
        ),

        // ---- coupons & general offers ----
        Rule(
            DealCategory.GENERAL, 4,
            en("coupon", "voucher", """promo\s+code""", """discount\s+code""", """gift\s+card""", "cashback") +
                "|" + ar("كوبون", "كود خصم", "قسيمة", "بطاقة هدايا", "كاش باك")
        )
    )

    /** The best-matching category, or [DealCategory.GENERAL] when nothing specific matches. */
    fun classify(text: String): DealCategory = scores(text).maxByOrNull { it.value }?.key ?: DealCategory.GENERAL

    /** A category to suggest for a typed search, or null when the text says too little. */
    fun suggest(text: String): DealCategory? =
        text.takeIf { it.isNotBlank() }?.let { classify(it) }?.takeIf { it != DealCategory.GENERAL }

    private fun scores(text: String): Map<DealCategory, Int> {
        val normalized = QueryAndFilterEngine.normalizeDigits(text).lowercase()
        val out = LinkedHashMap<DealCategory, Int>()
        for (rule in RULES) {
            if (rule.regex.containsMatchIn(normalized)) out[rule.category] = (out[rule.category] ?: 0) + rule.weight
        }
        // A Raspberry Pi "Pico" is a microcontroller, not a Pico VR headset
        if (DealCategory.MAKER in out && Regex("""raspberry\s*pi\s+pico""").containsMatchIn(normalized)) out.remove(DealCategory.VR)
        return out
    }
}
