package com.dk.assistant

import android.content.Context
import kotlin.math.abs

/**
 * 17 दिसंबर 2026 (मालिक, MASTER PROMPT मॉड्यूल 1): "Venom = बहुत भारी, गहरी, गूँजती, डरावनी आवाज़ - फ़िल्म वाले Venom जैसी
 * (TTS पर real-time pitch-shift + bass boost + हल्की dark reverb/echo)".
 *
 * Gemini की Fenrir आवाज़ + VENOM का अंदाज़ (prompt) पहले से था; यह वह परत है जो बजती PCM पर सीधे लगती है ([JarvisFx] जैसी):
 *  1. पिच नीचे (~0.78x) - दो read-head वाला delay-line pitch shifter (40 ms खिड़की, त्रिकोण crossfade) - रफ़्तार वही रहती है
 *  2. बेस बढ़ाना - one-pole low-pass (~180 Hz) का हिस्सा वापस जोड़ना (low-shelf जैसा)
 *  3. अँधेरी गूँज - 3 छोटे feedback comb (37 / 53 / 79 ms), ऊँची आवाज़ कटी हुई (dark reverb)
 *  4. नरम सीमा (soft clip) - कभी फटे नहीं
 * कोई library / मॉडल नहीं (APK का साइज़ वही), CPU बहुत कम. Settings → DK का स्वभाव और मोड → "VENOM की भारी गूँज" से बंद.
 * Android import सिर्फ़ [enabled] में - [process] pure (JVM test).
 */
object VenomFx {
    const val PREF = "venom_fx"
    private const val RATE = 24000              // GeminiLive.OUT_RATE
    const val PITCH = 0.78f
    private const val WIN = RATE * 40 / 1000    // 960 samples
    private val BUF = WIN + 4

    private val delay = FloatArray(BUF)
    private var w = 0
    private var d = 0f

    // बेस
    private var lp = 0f
    private const val LP_A = 0.047f             // ~180 Hz @ 24 kHz
    private const val BASS = 0.9f

    // गूँज (comb)
    private val COMB = intArrayOf(RATE * 37 / 1000, RATE * 53 / 1000, RATE * 79 / 1000)
    private val FB = floatArrayOf(0.42f, 0.36f, 0.30f)
    private val combBuf = Array(COMB.size) { FloatArray(COMB[it]) }
    private val combPos = IntArray(COMB.size)
    private val combLp = FloatArray(COMB.size)
    private const val DAMP = 0.35f              // गूँज की ऊँची आवाज़ काटना (dark)
    private const val WET = 0.28f
    private const val DRY = 0.80f

    fun enabled(c: Context): Boolean =
        PersonaCore.current == PersonaType.VENOM && AssistantPersona.active(c) == AssistantPersona.A.VENOM && Prefs.bool(c, PREF, true)

    /** टोका / नया जवाब - पुरानी गूँज अगले जवाब में न आए */
    @Synchronized fun reset() {
        delay.fill(0f); w = 0; d = 0f; lp = 0f
        combBuf.forEach { it.fill(0f) }; combPos.fill(0); combLp.fill(0f)
    }

    /** त्रिकोण खिड़की: 0 और WIN पर 0, बीच में 1 - दो head (आधी खिड़की दूर) का जोड़ हमेशा 1 */
    fun tri(x: Float, win: Float): Float = 1f - abs(2f * x / win - 1f)

    private fun read(back: Float): Float {
        var p = w - 1 - back
        while (p < 0) p += BUF
        val i0 = p.toInt() % BUF
        val i1 = (i0 + 1) % BUF
        val f = p - p.toInt()
        return delay[i0] * (1 - f) + delay[i1] * f
    }

    /** PCM16 little-endian mono -> नया array (input नहीं बदलता) */
    @Synchronized fun process(pcm: ByteArray): ByteArray {
        val out = ByteArray(pcm.size)
        var i = 0
        val winF = WIN.toFloat()
        while (i + 1 < pcm.size) {
            val x = ((pcm[i].toInt() and 0xff) or (pcm[i + 1].toInt() shl 8)).toShort().toFloat()
            delay[w] = x; w = (w + 1) % BUF
            // 1. पिच नीचे: delay हर sample (1 - PITCH) बढ़ता है, खिड़की पार = वापस शुरू (दूसरा head उसी समय बीच में)
            d += (1f - PITCH); if (d >= winF) d -= winF
            val d2 = (d + winF / 2f) % winF
            val shifted = read(d) * tri(d, winF) + read(d2) * tri(d2, winF)
            // 2. बेस
            lp += LP_A * (shifted - lp)
            val bassy = shifted + lp * BASS
            // 3. अँधेरी गूँज
            var wet = 0f
            for (k in COMB.indices) {
                val b = combBuf[k]; val p = combPos[k]
                val o = b[p]
                combLp[k] = o * (1 - DAMP) + combLp[k] * DAMP
                b[p] = bassy + combLp[k] * FB[k]
                combPos[k] = (p + 1) % b.size
                wet += o
            }
            val y = bassy * DRY + wet * WET / COMB.size
            val v = softClip(y).toInt()
            out[i] = (v and 0xff).toByte(); out[i + 1] = (v shr 8 and 0xff).toByte()
            i += 2
        }
        if (pcm.size % 2 == 1) out[pcm.size - 1] = pcm[pcm.size - 1]
        return out
    }

    fun softClip(y: Float): Float {
        val lim = 28000f
        return when {
            y > lim -> (lim + (y - lim) / (1f + (y - lim) / 4767f)).coerceAtMost(32767f)
            y < -lim -> (-lim + (y + lim) / (1f - (y + lim) / 4767f)).coerceAtLeast(-32768f)
            else -> y
        }
    }
}
