package com.dk.assistant.typewriter

/**
 * 9 दिसंबर 2026 (मालिक: "सिर्फ़ एक ही पट्टी, दूसरी नहीं"): ऊपर की इकलौती पट्टी के खाने.
 * बाएँ से: ⌨ कीबोर्ड-आइकन | भाषा ▾ | (बीच) 3 सुझाव या हाथ की लहर | सब-चुनो-मिटाओ | ⚙ | 👻 (दाएँ, तस्वीर जैसा).
 *
 * 9 दिसंबर 2026 (मालिक: "टाइपिंग शुरू होते ही भाषा और सेटिंग छिपाओ, सिर्फ़ सब-मिटाओ और भूत रहें, खाली जगह में सुझाव चौड़े"):
 * [hide] 0 = पूरी पट्टी, 1 = टाइपिंग (⌨ / भाषा / ⚙ की चौड़ाई 0, बीच के सुझाव उतने चौड़े). बीच के मान = छिपने / लौटने की चाल.
 * 9 दिसंबर 2026 (मालिक: "Smart Clipboard + Screenshot"): [chipW] > 0 = बीच वाले हिस्से के सबसे आगे क्लिपबोर्ड / स्क्रीनशॉट
 * की चिप ([chip], [TwZone.CHIP]); सुझाव बाकी जगह ([words]) में. 0 = पहले जैसा.
 * Android import नहीं -> JVM test.
 */
enum class TwZone { KEYBOARD, LANGUAGE, CENTER, CLEAR, SETTINGS, GHOST, CHIP, DK }

/*
 * 12 दिसंबर 2026 (मालिक: "फ़ोटो जैसा: ऊपर Tier 1 + नीचे Tier 2; भूत के बगल में ⚙ और सब-मिटाओ रहें; टाइप करते समय बाकी
 * गायब और उसी पट्टी में टाइप किए अक्षर दिखें"): [suggest] != null = फ़ोटो रूप. तब [rect] = Tier 1 (⌨ भाषा | लहर / टाइप किया
 * टेक्स्ट | सब-मिटाओ ⚙ 👻) और [suggest] = Tier 2 (चिप + 3 सुझाव). Tier 1 का बीच छूने पर कुछ नहीं (null).
 */
/*
 * 12 दिसंबर 2026 (दूसरा बदलाव, मालिक: "सिर्फ़ एक ही flat पट्टी - बाएँ ⌨ + English ▾, बीच DKAI + लहर, दाएँ भूत + DK; ⚙ और
 * सब-मिटाओ हटाने नहीं"): [flat] = true -> एक पट्टी, दाएँ से: DK ([dk], ऐप खोलो) | 👻 | ⚙ | सब-मिटाओ. ⚙ और सब-मिटाओ
 * टाइपिंग में भी रहते हैं; टाइपिंग में सिर्फ़ ⌨ / भाषा छिपते हैं और बीच (DKAI + लहर की जगह) सुझाव / टाइप किया शब्द.
 */
class TwStrip(val rect: TwRect, val hide: Float = 0f, chipW: Float = 0f, val suggest: TwRect? = null, val flat: Boolean = false) {
    val icon: Float = if (flat) rect.h * FLAT_ICON else rect.h
    private val show = 1f - hide.coerceIn(0f, 1f)
    val keyboard = TwRect(rect.l + icon * (if (flat) 0.35f else 0.15f), rect.t, rect.l + icon * (if (flat) 0.35f else 0.15f) + icon * show, rect.b)
    val language = TwRect(keyboard.r, rect.t, keyboard.r + icon * (if (flat) 2.3f else 2.5f) * show, rect.b)
    /** DK quick-action (सिर्फ़ [flat]; नहीं तो 0 चौड़ाई, सबसे दाएँ) */
    val dk = if (flat) TwRect(rect.r - icon * 1.25f, rect.t, rect.r - icon * 0.25f, rect.b) else TwRect(rect.r, rect.t, rect.r, rect.b)
    val ghost = if (flat) TwRect(dk.l - icon * 0.9f, rect.t, dk.l, rect.b) else TwRect(rect.r - icon * 1.1f, rect.t, rect.r - icon * 0.1f, rect.b)
    val settings = TwRect(ghost.l - icon * (if (flat) 0.9f else 0.95f * show), rect.t, ghost.l, rect.b)
    val clear = TwRect(settings.l - icon * (if (flat) 0.9f else 0.95f), rect.t, settings.l, rect.b)
    val center = TwRect(language.r, rect.t, clear.l, rect.b)
    /** क्लिपबोर्ड चिप (नहीं = null) */
    /** चिप + सुझाव किस हिस्से में: फ़ोटो रूप = पूरी Tier 2, पुराना = बीच का हिस्सा */
    val chipArea: TwRect = suggest ?: TwRect(center.l, rect.t, center.r, rect.b)
    val chip: TwRect? = if (chipW > 0f) TwRect(chipArea.l, chipArea.t, chipArea.l + chipW.coerceAtMost(chipArea.w * 0.5f), chipArea.b) else null
    /** सुझाव वाला हिस्सा (चिप के बाद) */
    val words: TwRect = chip?.let { TwRect(it.r, chipArea.t, chipArea.r, chipArea.b) } ?: chipArea

    /** ⌨ / भाषा / ⚙ अभी दिख रहे? (छूने लायक) */
    val sideButtons: Boolean get() = show > 0.5f

    /** बीच के 3 सुझाव-खाने */
    fun slot(i: Int, n: Int = 3): TwRect {
        val w = words.w / n
        return TwRect(words.l + w * i, words.t, words.l + w * (i + 1), words.b)
    }

    fun zone(x: Float, y: Float): TwZone? {
        if (flat) {
            if (y < rect.t - rect.h * 0.3f || y > rect.b + rect.h * 0.2f) return null
            return when {
                x < keyboard.r -> if (sideButtons) TwZone.KEYBOARD else TwZone.CENTER
                x < language.r -> if (sideButtons) TwZone.LANGUAGE else TwZone.CENTER
                chip != null && x >= chip.l && x < chip.r -> TwZone.CHIP
                x < clear.l -> TwZone.CENTER
                x < settings.l -> TwZone.CLEAR
                x < ghost.l -> TwZone.SETTINGS
                x < dk.l -> TwZone.GHOST
                else -> TwZone.DK
            }
        }
        if (suggest != null) {
            if (y < rect.t - rect.h * 0.3f || y > suggest.b + suggest.h * 0.2f) return null
            if (y >= rect.b) return if (chip != null && x >= chip.l && x < chip.r) TwZone.CHIP else TwZone.CENTER
            return when {
                x < keyboard.r -> if (sideButtons) TwZone.KEYBOARD else null
                x < language.r -> if (sideButtons) TwZone.LANGUAGE else null
                x < clear.l -> null
                x < settings.l -> TwZone.CLEAR
                x < ghost.l -> if (sideButtons) TwZone.SETTINGS else TwZone.GHOST
                else -> TwZone.GHOST
            }
        }
        if (y < rect.t - rect.h * 0.3f || y > rect.b + rect.h * 0.2f) return null
        return when {
            x < keyboard.r -> if (sideButtons) TwZone.KEYBOARD else TwZone.CENTER
            x < language.r -> if (sideButtons) TwZone.LANGUAGE else TwZone.CENTER
            chip != null && x >= chip.l && x < chip.r -> TwZone.CHIP
            x < clear.l -> TwZone.CENTER
            x < settings.l -> TwZone.CLEAR
            x < ghost.l -> if (sideButtons) TwZone.SETTINGS else TwZone.GHOST
            else -> TwZone.GHOST
        }
    }

    fun slotAt(x: Float, n: Int = 3): Int = (((x - words.l) / words.w) * n).toInt().coerceIn(0, n - 1)

    companion object {
        /** खाने से कितने अक्षर पढ़ें (पट्टी में आख़िरी हिस्सा ही दिखता है) */
        const val TYPED_MAX = 80
        /** flat पट्टी: एक आइकन-खाना = पट्टी की ऊँचाई का इतना */
        const val FLAT_ICON = 0.8f

        /** पट्टी में दिखने वाली लाइन: कर्सर वाली लाइन का हिस्सा; password खाने में हर अक्षर की जगह बिंदु */
        fun typedLine(before: String, password: Boolean): String {
            val line = before.substringAfterLast('\n')
            return if (password) "•".repeat(line.codePointCount(0, line.length)) else line
        }
    }
}
