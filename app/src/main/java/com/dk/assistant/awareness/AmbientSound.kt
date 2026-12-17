package com.dk.assistant.awareness

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * 17 दिसंबर 2026 (मालिक का MASTER PROMPT, Module 6): कमरे की आवाज़ पहचान - फ़ोन पर ही, बिना ML model (कोई MB नहीं).
 * 3 s PCM (16 kHz) -> 50 ms के टुकड़े -> हर टुकड़े का RMS, zero-crossing, 3 बैंड (Goertzel: 200 Hz / 1 kHz / 4 kHz).
 * फिर सीधे नियम:
 *  - SILENT: बहुत धीमा.  - TYPING: छोटे-छोटे तेज़ झटके (बहुत से onset), ऊँची आवाज़ वाला बैंड.
 *  - FAN: लगातार एक-सा (कम उतार-चढ़ाव), नीचा / बीच का बैंड, कोई झटके नहीं.
 *  - TV / बातचीत: आवाज़ का 3-8 बार/सेकंड उतार-चढ़ाव (बोलने जैसा), बीच का बैंड.
 *  - NOISY: बहुत तेज़.  न पक्का हो = ROOM (आम कमरे का शोर).
 * आवाज़ कहीं सेव / भेजी नहीं जाती - सिर्फ़ नतीजा (एक शब्द).
 */
object AmbientSound {
    enum class Kind(val hi: String, val en: String) {
        SILENT("शांत कमरा", "quiet room"), TYPING("टाइपिंग", "typing"), FAN("पंखा / AC", "fan or AC hum"),
        TV("TV / बातचीत", "TV or people talking"), NOISY("बहुत शोर", "very noisy"), ROOM("आम कमरे का शोर", "normal room noise")
    }
    data class Result(val kind: Kind, val db: Int, val onsetsPerSec: Double, val variation: Double, val speechLike: Double)

    const val RATE = 16_000
    private const val FRAME = 800                 // 50 ms

    fun rms(x: ShortArray, from: Int, n: Int): Double { var s = 0.0; for (i in from until from + n) { val v = x[i].toDouble(); s += v * v }; return sqrt(s / n) }

    fun zcr(x: ShortArray, from: Int, n: Int): Double { var z = 0; for (i in from + 1 until from + n) if ((x[i] >= 0) != (x[i - 1] >= 0)) z++; return z.toDouble() / n }

    /** Goertzel - एक आवृत्ति की ताक़त */
    fun goertzel(x: ShortArray, from: Int, n: Int, hz: Double, rate: Int = RATE): Double {
        val k = 2 * cos(2 * PI * hz / rate); var s1 = 0.0; var s2 = 0.0
        for (i in from until from + n) { val s = x[i] + k * s1 - s2; s2 = s1; s1 = s }
        return sqrt((s1 * s1 + s2 * s2 - k * s1 * s2).coerceAtLeast(0.0)) / n
    }

    fun db(r: Double): Int = if (r <= 1.0) 20 else (20 * kotlin.math.log10(r / 32768.0) + 94).toInt().coerceIn(20, 110)

    fun classify(pcm: ShortArray, rate: Int = RATE): Result {
        val frames = pcm.size / FRAME
        if (frames < 4) return Result(Kind.SILENT, 20, 0.0, 0.0, 0.0)
        val e = DoubleArray(frames) { rms(pcm, it * FRAME, FRAME) }
        val mean = e.average().coerceAtLeast(1.0)
        val sd = sqrt(e.map { (it - mean) * (it - mean) }.average())
        val variation = sd / mean
        // झटके: पिछले टुकड़े से 2.2x से ज़्यादा उछाल
        var onsets = 0
        for (i in 1 until frames) if (e[i] > e[i - 1] * 2.2 && e[i] > 300) onsets++
        val secs = frames * FRAME.toDouble() / rate
        val ops = onsets / secs
        // बोलने जैसा: ऊर्जा का धीमा उतार-चढ़ाव (मध्यम variation) + बीच का बैंड हावी
        var low = 0.0; var mid = 0.0; var high = 0.0; var z = 0.0
        for (i in 0 until frames) { val f = i * FRAME; low += goertzel(pcm, f, FRAME, 200.0, rate); mid += goertzel(pcm, f, FRAME, 1000.0, rate); high += goertzel(pcm, f, FRAME, 4000.0, rate); z += zcr(pcm, f, FRAME) }
        val tot = (low + mid + high).coerceAtLeast(1e-9)
        val speechLike = (mid / tot) * (if (variation in 0.35..1.6) 1.0 else 0.4)
        val d = db(mean)
        val kind = when {
            d < 38 -> Kind.SILENT
            d >= 80 -> Kind.NOISY
            ops >= 3.0 && variation > 0.6 && high / tot > 0.2 -> Kind.TYPING
            variation < 0.25 && ops < 0.7 && (low + mid) / tot > 0.6 -> Kind.FAN
            speechLike > 0.4 && ops < 3.0 -> Kind.TV
            else -> Kind.ROOM
        }
        return Result(kind, d, ops, variation, speechLike)
    }

    /** Live को एक लाइन */
    fun line(r: Result): String = "ROOM SOUND (on-device, ~${r.db} dB): ${r.kind.en}. Use it gently: e.g. typing = user busy (keep answers short), " +
        "fan = speak a bit louder/clear, TV = ask if he wants it quieter, silent = calm voice."
}
