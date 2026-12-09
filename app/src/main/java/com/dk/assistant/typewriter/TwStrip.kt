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
enum class TwZone { KEYBOARD, LANGUAGE, CENTER, CLEAR, SETTINGS, GHOST, CHIP }

class TwStrip(val rect: TwRect, val hide: Float = 0f, chipW: Float = 0f) {
    val icon: Float = rect.h
    private val show = 1f - hide.coerceIn(0f, 1f)
    val keyboard = TwRect(rect.l + icon * 0.15f, rect.t, rect.l + icon * 0.15f + icon * show, rect.b)
    val language = TwRect(keyboard.r, rect.t, keyboard.r + icon * 2.5f * show, rect.b)
    val ghost = TwRect(rect.r - icon * 1.1f, rect.t, rect.r - icon * 0.1f, rect.b)
    val settings = TwRect(ghost.l - icon * 0.95f * show, rect.t, ghost.l, rect.b)
    val clear = TwRect(settings.l - icon * 0.95f, rect.t, settings.l, rect.b)
    val center = TwRect(language.r, rect.t, clear.l, rect.b)
    /** क्लिपबोर्ड चिप (नहीं = null) */
    val chip: TwRect? = if (chipW > 0f) TwRect(center.l, rect.t, center.l + chipW.coerceAtMost(center.w * 0.5f), rect.b) else null
    /** सुझाव वाला हिस्सा (चिप के बाद) */
    val words: TwRect = chip?.let { TwRect(it.r, rect.t, center.r, rect.b) } ?: center

    /** ⌨ / भाषा / ⚙ अभी दिख रहे? (छूने लायक) */
    val sideButtons: Boolean get() = show > 0.5f

    /** बीच के 3 सुझाव-खाने */
    fun slot(i: Int, n: Int = 3): TwRect {
        val w = words.w / n
        return TwRect(words.l + w * i, words.t, words.l + w * (i + 1), words.b)
    }

    fun zone(x: Float, y: Float): TwZone? {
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
}
