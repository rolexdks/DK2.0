package com.dk.assistant.mascot

import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.pow

/**
 * 26 दिसंबर 2026 (मालिक: "चेहरे का रंग तस्वीर जैसा क्रीम करो"): चंदू की रोशनी का हिसाब. Android import नहीं.
 *
 * जड़: पहले रोशनी इतनी थी कि सामने वाले हिस्से पर मूल रंग × ~1.46 पड़ता था, ऊपर से Filament का
 * शुरुआती ACES tone mapper चटख रंग को सफ़ेद की ओर खींचता है → क्रीम चेहरा धुला-सफ़ेद दिखता था.
 * अब: रोशनी ऐसी कि सामने का हिस्सा ठीक मूल रंग (×1.0) पर रहे + Linear tone mapper (रंग जैसा है वैसा) →
 * GLB का क्रीम (252,228,200) फ़ोन पर भी वही दिखे; किनारे अपने-आप हल्के गहरे (नरम छाया).
 */
object BuddyLight {
    /** Filament camera का शुरुआती exposure (f/16, 1/125 s, ISO 100) */
    val EXPOSURE: Double = 1.0 / (1.2 * 2.0.pow(ln(16.0 * 16.0 * 125.0 * 100.0 / 100.0) / ln(2.0)))

    const val KEY_LUX = 58_500f
    const val FILL_LUX = 19_300f
    const val RIM_LUX = 41_000f
    const val IBL = 20_700f
    /** IndirectLight SH का पहला गुणांक (ऊपर BuddyView में यही) */
    const val SH0 = 0.95f

    /** दिशा (Filament: y ऊपर, camera +z पर) - रोशनी किधर जाती है */
    val KEY_DIR = floatArrayOf(0.30f, -0.50f, -0.80f)
    val FILL_DIR = floatArrayOf(-0.70f, -0.20f, -0.65f)
    val RIM_DIR = floatArrayOf(-0.35f, -0.35f, 0.87f)

    private fun facing(d: FloatArray): Double {
        val n = kotlin.math.sqrt((d[0] * d[0] + d[1] * d[1] + d[2] * d[2]).toDouble())
        return maxOf(0.0, -d[2] / n)        // सामने वाली सतह (normal +z) पर कितनी पड़े
    }

    /** सामने वाली सतह पर मूल रंग किस गुणा से दिखे (1.0 = तस्वीर जैसा). Lambert: रंग/π × lux × exposure × cos */
    fun frontGain(): Double =
        (KEY_LUX * facing(KEY_DIR) + FILL_LUX * facing(FILL_DIR) + RIM_LUX * facing(RIM_DIR)) * EXPOSURE / PI +
            SH0 * IBL * EXPOSURE
}
