package com.dk.assistant.dkai.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Core के कण - हर कण अलग (अपनी जगह, बीज, परत, phase). गोला इन्हीं से बनता है: कोई काँच / ठोस गोला / तस्वीर नहीं.
 *
 * हर कण [STRIDE] float: दिशा (x, y, z - इकाई गोले पर), फिर बीज (0..1), त्रिज्या, phase (0..2π), किस्म:
 *  - [KIND_SHELL] बाहरी खोल (Fibonacci sphere - बराबर फैले), [KIND_INNER] अंदर की भराई, [KIND_DUST] बाहर की धूल,
 *  - [KIND_RING] + n = n-वाँ छल्ला (0..3) - पतले 3D छल्ले भी कणों से (मोटी रेखा नहीं, हर फ़ोन पर एक जैसे).
 * बीज तय (seed) - हर बार वही कण, इसलिए हालत बदलने पर कण वही रहते हैं (सिर्फ़ उनका रूप बदलता है).
 * Android import नहीं - JVM test ([CoreParticlesTest]).
 */
object CoreParticles {
    const val STRIDE = 7
    const val KIND_SHELL = 0f
    const val KIND_INNER = 1f
    const val KIND_DUST = 2f
    const val KIND_RING = 3f
    const val RINGS = 3
    const val SHELL_PART = 0.70f
    const val INNER_PART = 0.22f
    private val GOLDEN = (PI * (3.0 - sqrt(5.0))).toFloat()

    /** तय क्रम वाले "random" (हर फ़ोन / हर बार एक जैसे) */
    private class Rng(seed: Long) {
        private var s = seed xor 0x5DEECE66DL
        fun next(): Float { s = (s * 0x5DEECE66DL + 0xBL) and ((1L shl 48) - 1); return ((s ushr 24).toInt() and 0xFFFFFF) / 16_777_216f }
    }

    fun floatsFor(body: Int, ringPoints: Int): Int = (body + ringPoints * RINGS) * STRIDE

    /** pure: [out] (कम से कम [floatsFor]) में कण भरो. लौटाता: कुल कण */
    fun build(body: Int, ringPoints: Int, out: FloatArray, seed: Long = 20261129L): Int {
        val r = Rng(seed)
        val shell = (body * SHELL_PART).toInt()
        val inner = (body * INNER_PART).toInt()
        val dust = body - shell - inner
        var o = 0
        fun put(x: Float, y: Float, z: Float, rad: Float, kind: Float) {
            out[o] = x; out[o + 1] = y; out[o + 2] = z
            out[o + 3] = r.next(); out[o + 4] = rad; out[o + 5] = r.next() * (2f * PI.toFloat()); out[o + 6] = kind
            o += STRIDE
        }
        // बाहरी खोल: Fibonacci sphere (बराबर दूरी पर), त्रिज्या 0.93..1.0
        for (i in 0 until shell) {
            val y = 1f - (i + 0.5f) / shell * 2f
            val rr = sqrt((1f - y * y).coerceAtLeast(0f))
            val th = GOLDEN * i
            put(cos(th) * rr, y, sin(th) * rr, 0.93f + r.next() * 0.07f, KIND_SHELL)
        }
        // अंदर की भराई और बाहर की धूल: random दिशा
        repeat(inner + dust) { k ->
            val u = r.next() * 2f - 1f
            val th = r.next() * 2f * PI.toFloat()
            val rr = sqrt((1f - u * u).coerceAtLeast(0f))
            val isInner = k < inner
            val rad = if (isInner) 0.32f + sqrt(r.next()) * 0.58f else 1.05f + r.next() * 0.32f
            put(cos(th) * rr, u, sin(th) * rr, rad, if (isInner) KIND_INNER else KIND_DUST)
        }
        // छल्ले: इकाई घेरा (xz), झुकाव shader में
        for (ring in 0 until RINGS) for (i in 0 until ringPoints) {
            val th = i.toFloat() / ringPoints * 2f * PI.toFloat()
            put(cos(th), 0f, sin(th), 1.16f + ring * 0.07f + (r.next() - 0.5f) * 0.012f, KIND_RING + ring)
        }
        return o / STRIDE
    }
}
