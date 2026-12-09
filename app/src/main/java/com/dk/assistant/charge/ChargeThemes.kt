package com.dk.assistant.charge

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 9 दिसंबर 2026: DK चार्जिंग एनिमेशन का कण (dot / particle) इंजन - सिर्फ़ गणित, Android पर निर्भर नहीं.
 *
 * हर कण के 3 बीज (u, v, w : 0..1) एक बार बनते हैं. हर फ़्रेम पर थीम इन्हीं बीजों और समय t से
 * x, y (इकाई जगह: केंद्र 0,0 , किनारा ±1), चमक a (0..1), आकार s, रंग c भरती है.
 * फ़्रेम लूप में कोई नई चीज़ (allocation) नहीं बनती - सब पहले से बने FloatArray में.
 */
class Particles(val cap: Int, seed: Int = 7) {
    val x = FloatArray(cap); val y = FloatArray(cap)
    val a = FloatArray(cap); val s = FloatArray(cap); val c = IntArray(cap)
    val u = FloatArray(cap); val v = FloatArray(cap); val w = FloatArray(cap)
    /** अभी कितने कण चल रहे (cap तक) - बैटरी सेवर / तीव्रता से बदलता */
    var n = cap

    init {
        val r = java.util.Random(seed.toLong())
        for (i in 0 until cap) { u[i] = r.nextFloat(); v[i] = r.nextFloat(); w[i] = r.nextFloat() }
    }
}

abstract class ChargeTheme(val id: String, val title: String, val about: String, val palette: IntArray, val centerLogo: Boolean) {
    /** level = बैटरी 0..1 (पता न हो तो -1) */
    abstract fun step(p: Particles, t: Float, level: Float)
}

object ChargeThemes {
    const val DEFAULT_ID = "cosmic"
    private const val TAU = 6.2831855f
    private const val PI = 3.1415927f

    private fun fract(x: Float) = x - floor(x)
    private fun col(vararg c: Long) = IntArray(c.size) { c[it].toInt() }

    // ---------------------------------------------------------------- 1. Cosmic Energy
    private object Cosmic : ChargeTheme("cosmic", "Cosmic Energy", "DK लोगो के चारों ओर बैंगनी-नीली ऊर्जा की घूमती कक्षा और लहरें",
        col(0xFF8B5CF6, 0xFF3B82F6, 0xFF22D3EE, 0xFFE879F9), true) {
        override fun step(p: Particles, t: Float, level: Float) {
            for (i in 0 until p.n) {
                val u = p.u[i]; val v = p.v[i]; val w = p.w[i]
                when {
                    i % 7 == 0 -> {                       // लोगो से बाहर जाती ऊर्जा की लहर
                        val ph = fract(v + t * 0.25f); val ang = u * TAU
                        val r = 0.28f + ph * 0.62f
                        p.x[i] = cos(ang) * r; p.y[i] = sin(ang) * r
                        p.a[i] = (1f - ph) * 0.7f; p.s[i] = 0.010f; p.c[i] = 3
                    }
                    i % 5 == 0 -> {                       // लोगो के पास धड़कती अंदरूनी लहर
                        val ang = u * TAU + t * 0.6f
                        val r = 0.30f + 0.04f * sin(ang * 5f - t * 3f) + 0.02f * (v - 0.5f)
                        p.x[i] = cos(ang) * r; p.y[i] = sin(ang) * r
                        p.a[i] = 0.45f + 0.45f * sin(t * 2f + u * 12f); p.s[i] = 0.011f; p.c[i] = 2
                    }
                    else -> {                             // 3 कक्षाएँ, बीच वाली उल्टी दिशा में
                        val band = i % 3
                        val r0 = 0.52f + band * 0.12f + (v - 0.5f) * 0.05f
                        val dir = if (band == 1) -1f else 1f
                        val ang = u * TAU + t * dir * 0.28f / r0
                        val r = r0 + 0.035f * sin(ang * 6f - t * 2.2f + band)
                        p.x[i] = cos(ang) * r; p.y[i] = sin(ang) * r
                        p.a[i] = 0.25f + 0.75f * (0.5f + 0.5f * sin(ang * 3f + t * 1.5f))
                        p.s[i] = 0.009f + 0.012f * w; p.c[i] = band % 2
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- 2. Liquid Battery
    private object Liquid : ChargeTheme("liquid", "Liquid Battery", "कणों से बनी बैटरी - अंदर का तरल असली चार्ज % तक भरा, ऊपर लहर और बुलबुले",
        col(0xFFE0F2FE, 0xFF38BDF8, 0xFF22D3EE, 0xFF0EA5E9), false) {
        private const val L = -0.42f; private const val R = 0.42f; private const val T = -0.78f; private const val B = 0.85f
        override fun step(p: Particles, t: Float, level: Float) {
            val lv = if (level < 0f) 0.5f else level.coerceIn(0f, 1f)
            val inB = B - 0.04f
            val base = inB - (inB - (T + 0.04f)) * lv
            val outline = p.n * 3 / 10
            for (i in 0 until p.n) {
                val u = p.u[i]; val v = p.v[i]; val w = p.w[i]
                if (i < outline) {                         // बैटरी का बाहरी ढाँचा + ऊपर का टोपा
                    if (i % 9 == 0) {
                        val q = u * 4f
                        when { q < 1f -> { p.x[i] = -0.16f + q * 0.32f; p.y[i] = -0.92f }
                            q < 2f -> { p.x[i] = 0.16f; p.y[i] = -0.92f + (q - 1f) * 0.14f }
                            q < 3f -> { p.x[i] = -0.16f; p.y[i] = -0.92f + (q - 2f) * 0.14f }
                            else -> { p.x[i] = -0.16f + (q - 3f) * 0.32f; p.y[i] = -0.92f } }
                    } else {
                        val wd = R - L; val ht = B - T; val d = u * (2 * wd + 2 * ht)
                        when { d < wd -> { p.x[i] = L + d; p.y[i] = T }
                            d < wd + ht -> { p.x[i] = R; p.y[i] = T + (d - wd) }
                            d < 2 * wd + ht -> { p.x[i] = R - (d - wd - ht); p.y[i] = B }
                            else -> { p.x[i] = L; p.y[i] = B - (d - 2 * wd - ht) } }
                    }
                    p.a[i] = 0.55f + 0.3f * sin(t * 2f + u * 30f); p.s[i] = 0.010f; p.c[i] = 0
                    continue
                }
                val x = L + 0.05f + (R - L - 0.1f) * u
                val surf = base + 0.025f * sin(x * 7f + t * 2.4f) + 0.015f * sin(x * 13f - t * 3.1f)
                if (i % 6 == 0) {                          // ऊपर उठते बुलबुले
                    val ph = fract(v + t * (0.12f + 0.1f * w))
                    p.x[i] = x + 0.02f * sin(t * 3f + u * 20f); p.y[i] = inB - ph * (inB - surf)
                    p.a[i] = 0.9f * (1f - ph * 0.5f); p.s[i] = 0.008f; p.c[i] = 2
                } else {                                   // तरल (सतह के पास ज़्यादा चमक)
                    p.x[i] = x; p.y[i] = surf + (inB - surf) * v + 0.008f * sin(t * 2f + u * 40f)
                    p.a[i] = 0.3f + 0.6f * (1f - v); p.s[i] = 0.010f + 0.008f * w; p.c[i] = if (v < 0.15f) 2 else if (w < 0.5f) 1 else 3
                }
            }
        }
    }

    // ---------------------------------------------------------------- 3. Green Nature
    private object Nature : ChargeTheme("nature", "Green Nature", "हरी ऊर्जा की गोल अंगूठी, बाहर झूमती कणों की पत्तियाँ और उड़ते बीज",
        col(0xFF22C55E, 0xFF16A34A, 0xFF86EFAC, 0xFFD9F99D), true) {
        override fun step(p: Particles, t: Float, level: Float) {
            for (i in 0 until p.n) {
                val u = p.u[i]; val v = p.v[i]; val w = p.w[i]
                val k = i % 20
                when {
                    k < 9 -> {                             // साँस लेती अंगूठी
                        val ang = u * TAU + t * 0.15f
                        val r = 0.5f + 0.03f * sin(ang * 4f + t * 0.9f) + 0.015f * (v - 0.5f)
                        p.x[i] = cos(ang) * r; p.y[i] = sin(ang) * r
                        p.a[i] = 0.4f + 0.4f * sin(ang * 2f - t); p.s[i] = 0.010f + 0.006f * w; p.c[i] = k % 2
                    }
                    k < 18 -> {                            // 6 पत्तियाँ - बीच की नस ज़्यादा चमकीली
                        val leaf = i % 6
                        val a0 = leaf * (TAU / 6f) + t * 0.15f + 0.12f * sin(t * 0.8f + leaf)
                        val sx = v; val q = u * 2f - 1f
                        val along = 0.5f + sx * 0.36f
                        val across = sin(PI * sx) * 0.11f * q + 0.05f * sx * sx * sin(t * 0.7f + leaf)
                        val ca = cos(a0); val sa = sin(a0)
                        p.x[i] = ca * along - sa * across; p.y[i] = sa * along + ca * across
                        p.a[i] = 0.3f + 0.6f * (1f - abs(q)); p.s[i] = 0.009f; p.c[i] = if (abs(q) < 0.15f) 2 else 0
                    }
                    else -> {                              // धीरे उड़ते बीज
                        val ph = fract(v + t * 0.05f)
                        p.x[i] = (u * 2f - 1f) * 0.9f + 0.05f * sin(t + u * 10f); p.y[i] = 0.95f - ph * 1.9f
                        p.a[i] = sin(PI * ph) * 0.7f; p.s[i] = 0.008f; p.c[i] = 3
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- 4. Jellyfish Flow
    private object Jelly : ChargeTheme("jelly", "Jellyfish Flow", "धड़कती जेलीफ़िश - नीचे लहराते नीले-बैंगनी कणों के रेशे",
        col(0xFF60A5FA, 0xFFA78BFA, 0xFFF0ABFC, 0xFF93C5FD), false) {
        override fun step(p: Particles, t: Float, level: Float) {
            val bob = 0.05f * sin(t * 0.9f); val pulse = 1f + 0.08f * sin(t * 1.8f)
            for (i in 0 until p.n) {
                val u = p.u[i]; val v = p.v[i]; val w = p.w[i]
                val k = i % 20
                when {
                    k < 7 -> {                             // गुंबद (bell)
                        val th = PI + u * PI; val rr = sqrt(v)
                        p.x[i] = cos(th) * 0.48f * pulse * rr
                        p.y[i] = -0.3f + sin(th) * 0.38f * (2f - pulse) * rr + bob
                        p.a[i] = 0.2f + 0.65f * rr; p.s[i] = 0.010f + 0.006f * w; p.c[i] = if (rr > 0.9f) 2 else k % 2
                    }
                    k < 19 -> {                            // 8 रेशे नीचे बहते
                        val ten = i % 8; val s = v
                        val x0 = (-0.38f + ten * (0.76f / 7f)) * pulse
                        p.x[i] = x0 * (1f - 0.25f * s) + 0.08f * s * sin(s * 7f - t * 2.6f + ten * 0.8f)
                        p.y[i] = -0.27f + bob + s * 1.05f + 0.03f * sin(t * 1.8f - s * 3f)
                        p.a[i] = (1f - s) * 0.85f; p.s[i] = 0.011f * (1f - 0.5f * s) + 0.003f; p.c[i] = if (ten % 2 == 0) 1 else 2
                    }
                    else -> {                              // पानी में तैरते छोटे कण
                        val ph = fract(v + t * 0.03f)
                        p.x[i] = u * 2f - 1f; p.y[i] = 1f - ph * 2f
                        p.a[i] = 0.2f + 0.2f * sin(t * 2f + u * 40f); p.s[i] = 0.006f; p.c[i] = 3
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- 5. Fire Storm
    private object Fire : ChargeTheme("fire", "Fire Storm", "नीचे नीली लौ से ऊपर नारंगी-लाल उठती आग और घूमता भँवर",
        col(0xFF60A5FA, 0xFFFDE047, 0xFFF97316, 0xFFEF4444), false) {
        override fun step(p: Particles, t: Float, level: Float) {
            for (i in 0 until p.n) {
                val u = p.u[i]; val v = p.v[i]; val w = p.w[i]
                if (i % 10 < 7) {                          // ऊपर उठती लपटें
                    val ph = fract(v + t * (0.35f + 0.35f * w))
                    val spread = (1f - ph) * 0.55f
                    p.x[i] = (u * 2f - 1f) * spread * (0.6f + 0.4f * sin(t * 1.3f + u * 9f)) + 0.07f * ph * sin(ph * 9f + t * 4f + u * 15f)
                    p.y[i] = 0.75f - ph * 1.45f
                    val f = 1f - ph
                    p.a[i] = f * sqrt(f) * 0.95f; p.s[i] = 0.024f * (1f - ph * 0.6f)
                    p.c[i] = when { ph < 0.12f -> 0; ph < 0.4f -> 1; ph < 0.7f -> 2; else -> 3 }
                } else {                                   // भँवर - बाहर से अंदर घूमता
                    val ph = fract(v + t * 0.3f)
                    val ang = u * TAU + t * 2.2f + ph * 4f
                    val r = 0.75f * (1f - ph) + 0.1f
                    p.x[i] = cos(ang) * r; p.y[i] = 0.6f + sin(ang) * r * 0.28f - ph * 0.25f
                    p.a[i] = ph * 0.8f; p.s[i] = 0.010f; p.c[i] = if (ph > 0.7f) 0 else 2
                }
            }
        }
    }

    // ---------------------------------------------------------------- 6. Lotus Peace
    private object Lotus : ChargeTheme("lotus", "Lotus Peace", "धीरे-धीरे खिलता और सिमटता कणों का कमल, नीचे पानी की लहरें",
        col(0xFFA855F7, 0xFFF472B6, 0xFF22D3EE, 0xFFF5D0FE), false) {
        override fun step(p: Particles, t: Float, level: Float) {
            val open = 0.5f + 0.5f * sin(t * 0.35f)
            for (i in 0 until p.n) {
                val u = p.u[i]; val v = p.v[i]
                val k = i % 4
                if (k == 3) {                              // पानी की फैलती लहर
                    val ph = fract(v + t * 0.08f); val rad = 0.15f + ph * 0.75f; val ang = u * TAU
                    p.x[i] = cos(ang) * rad; p.y[i] = 0.5f + sin(ang) * rad * 0.18f
                    p.a[i] = (1f - ph) * 0.45f; p.s[i] = 0.008f; p.c[i] = 2
                    continue
                }
                val inner = k == 2
                val petals = if (inner) 5 else 8
                val pk = i % petals
                val spread = if (inner) 0.2f + 0.35f * open else 0.35f + 0.65f * open
                val ang = -PI / 2f + ((pk - (petals - 1) / 2f) / ((petals - 1) / 2f)) * (PI * 0.55f * spread)
                val s = sqrt(v); val q = u * 2f - 1f
                val len = if (inner) 0.45f else 0.68f
                val along = s * len; val across = sin(PI * s) * (if (inner) 0.12f else 0.17f) * q
                val ca = cos(ang); val sa = sin(ang)
                p.x[i] = ca * along - sa * across; p.y[i] = 0.42f + sa * along + ca * across
                p.a[i] = 0.25f + 0.6f * s * (1f - 0.5f * abs(q)) + 0.1f * sin(t + u * 20f)
                p.s[i] = 0.010f; p.c[i] = if (s > 0.88f) 2 else if (inner) 3 else pk % 2
            }
        }
    }

    // ---------------------------------------------------------------- 7. Space Dream
    private object Space : ChargeTheme("space", "Space Dream", "तारों के बीच तैरता अंतरिक्ष यात्री, छल्ले वाला ग्रह और कक्षा के कण",
        col(0xFFFFFFFF, 0xFFFB923C, 0xFF22D3EE, 0xFFA78BFA), false) {
        override fun step(p: Particles, t: Float, level: Float) {
            val cx = 0.42f; val cy = -0.42f; val pr = 0.26f
            val ax = -0.3f + 0.03f * sin(t * 0.5f); val ay = 0.25f + 0.06f * sin(t * 0.7f)
            val rot = 0.25f * sin(t * 0.3f); val cr = cos(rot); val sr = sin(rot)
            for (i in 0 until p.n) {
                val u = p.u[i]; val v = p.v[i]; val w = p.w[i]
                val k = i % 20
                when {
                    k < 7 -> {                             // धीरे खिसकते टिमटिमाते तारे
                        p.x[i] = fract(u - t * 0.01f * (0.3f + w)) * 2f - 1f; p.y[i] = v * 2f - 1f
                        p.a[i] = 0.2f + 0.6f * (0.5f + 0.5f * sin(t * (1f + 3f * w) + u * 50f)); p.s[i] = 0.005f + 0.005f * w; p.c[i] = 0
                    }
                    k < 12 -> {                            // ग्रह (धारियाँ)
                        val r = sqrt(v) * pr; val ang = u * TAU
                        p.x[i] = cx + cos(ang) * r; p.y[i] = cy + sin(ang) * r
                        p.a[i] = 0.3f + 0.5f * (0.5f + 0.5f * sin((p.y[i] - cy) * 30f + t * 0.5f)); p.s[i] = 0.010f; p.c[i] = if (w < 0.6f) 1 else 3
                    }
                    k < 14 -> {                            // ग्रह का छल्ला (पीछे वाला हिस्सा धुँधला)
                        val ang = u * TAU + t * 0.4f
                        val ex = cos(ang) * 0.42f; val ey = sin(ang) * 0.42f * 0.25f
                        p.x[i] = cx + ex * 0.95f - ey * 0.3f; p.y[i] = cy + ex * 0.3f + ey * 0.95f
                        p.a[i] = if (sin(ang) < 0f && abs(ex) < pr) 0.08f else 0.8f; p.s[i] = 0.008f; p.c[i] = 2
                    }
                    k < 19 -> {                            // अंतरिक्ष यात्री
                        val lx: Float; val ly: Float; var col = 0
                        when (i % 10) {
                            0, 1, 2 -> { val ang = u * TAU; lx = cos(ang) * 0.12f; ly = -0.22f + sin(ang) * 0.12f }
                            3 -> { val ang = u * TAU; val rr = sqrt(v); lx = 0.02f + cos(ang) * 0.08f * rr; ly = -0.22f + sin(ang) * 0.05f * rr; col = 2 }
                            4, 5, 6 -> { lx = -0.11f + u * 0.22f; ly = -0.1f + v * 0.26f }
                            7 -> { val side = if (v < 0.5f) -1f else 1f; lx = side * (0.11f + u * 0.13f); ly = -0.06f + u * (0.12f + 0.04f * sin(t + side)) }
                            8 -> { val side = if (v < 0.5f) -1f else 1f; lx = side * (0.06f + u * 0.03f); ly = 0.16f + u * 0.2f }
                            else -> { lx = 0.11f + u * 0.5f; ly = 0.05f + 0.06f * sin(u * 8f - t * 1.5f); col = 3 }   // रस्सी
                        }
                        p.x[i] = ax + lx * cr - ly * sr; p.y[i] = ay + lx * sr + ly * cr
                        p.a[i] = if (col == 3) 0.4f * (1f - u) else 0.85f; p.s[i] = 0.009f; p.c[i] = col
                    }
                    else -> {                              // पूरे दृश्य के चारों ओर घूमते कण
                        val ang = u * TAU + t * 0.25f
                        p.x[i] = cos(ang) * 0.85f; p.y[i] = 0.1f + sin(ang) * 0.85f * 0.35f
                        p.a[i] = 0.3f + 0.5f * (0.5f + 0.5f * sin(ang)); p.s[i] = 0.008f; p.c[i] = 3
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- 8. Cyber HUD
    private object Hud : ChargeTheme("hud", "Cyber HUD", "अलग-अलग दिशा में घूमती कई डैश वाली अंगूठियाँ, निशान और स्कैन करती किरण",
        col(0xFF22D3EE, 0xFFA855F7, 0xFF3B82F6, 0xFFE0F2FE), true) {
        private val radius = floatArrayOf(0.32f, 0.48f, 0.64f, 0.80f)
        private val speed = floatArrayOf(0.6f, -0.4f, 0.25f, -0.15f)
        private val segs = floatArrayOf(3f, 8f, 24f, 2f)
        private val duty = floatArrayOf(0.7f, 0.5f, 0.6f, 0.85f)
        override fun step(p: Particles, t: Float, level: Float) {
            val sw = t * 1.6f
            for (i in 0 until p.n) {
                val u = p.u[i]; val v = p.v[i]
                val k = i % 10
                when {
                    k < 7 -> {
                        val ring = i % 4
                        val ang = u * TAU + t * speed[ring]
                        val r = radius[ring] + (v - 0.5f) * 0.014f
                        p.x[i] = cos(ang) * r; p.y[i] = sin(ang) * r
                        val on = fract(u * segs[ring]) < duty[ring]
                        val d = fract((ang - sw) / TAU); val near = (1f - min(d, 1f - d) * 8f).coerceIn(0f, 1f)
                        p.a[i] = if (on) 0.45f + 0.5f * near else 0f; p.s[i] = 0.009f; p.c[i] = ring % 3
                    }
                    k < 8 -> {                             // बाहरी निशान (ticks)
                        val idx = floor(u * 60f); val ang = idx / 60f * TAU
                        val r = 0.88f + v * (if (idx.toInt() % 5 == 0) 0.07f else 0.035f)
                        p.x[i] = cos(ang) * r; p.y[i] = sin(ang) * r
                        p.a[i] = if (idx.toInt() % 5 == 0) 0.75f else 0.35f; p.s[i] = 0.006f; p.c[i] = 3
                    }
                    else -> {                              // स्कैन किरण और उसके पीछे फीकी पूँछ
                        val ang = sw - v * 0.6f; val r = 0.1f + u * 0.8f
                        p.x[i] = cos(ang) * r; p.y[i] = sin(ang) * r
                        p.a[i] = (1f - v) * 0.9f; p.s[i] = 0.008f; p.c[i] = 0
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- 9. Time Flow
    private object Hourglass : ChargeTheme("time", "Time Flow", "रेत-घड़ी: ऊपर की रेत घटती, बीच से कण गिरते, नीचे ढेर बढ़ता",
        col(0xFF67E8F9, 0xFFFBBF24, 0xFFFDE68A, 0xFFF59E0B), false) {
        private fun hw(d: Float) = 0.04f + 0.41f * d / 0.75f   // गर्दन से d दूरी पर आधी चौड़ाई
        override fun step(p: Particles, t: Float, level: Float) {
            val ph = fract(t / 14f)
            val hTop = 0.75f * sqrt(1f - ph)
            val hBot = 0.75f * (1f - sqrt(1f - ph))
            for (i in 0 until p.n) {
                val u = p.u[i]; val v = p.v[i]
                val k = i % 20
                when {
                    k < 6 -> {                             // काँच का ढाँचा
                        when (i % 6) {
                            0 -> { p.x[i] = -0.5f + u; p.y[i] = -0.8f }
                            1 -> { p.x[i] = -0.5f + u; p.y[i] = 0.8f }
                            2 -> { p.x[i] = -(0.04f + 0.43f * (1f - u)); p.y[i] = -0.78f * (1f - u) }
                            3 -> { p.x[i] = 0.04f + 0.43f * (1f - u); p.y[i] = -0.78f * (1f - u) }
                            4 -> { p.x[i] = -(0.04f + 0.43f * u); p.y[i] = 0.78f * u }
                            else -> { p.x[i] = 0.04f + 0.43f * u; p.y[i] = 0.78f * u }
                        }
                        p.a[i] = 0.45f + 0.15f * sin(t + u * 20f); p.s[i] = 0.008f; p.c[i] = 0
                    }
                    k < 12 -> {                            // ऊपर की रेत (घटती)
                        val d = hTop * sqrt(v)
                        p.x[i] = (u * 2f - 1f) * hw(d) * 0.88f; p.y[i] = -d
                        p.a[i] = if (hTop < 0.01f) 0f else 0.65f; p.s[i] = 0.010f; p.c[i] = 1
                    }
                    k < 15 -> {                            // गिरती धार
                        val s = fract(v + t * 1.2f)
                        p.x[i] = 0.012f * sin(t * 20f + u * 30f); p.y[i] = s * (0.75f - hBot)
                        p.a[i] = if (hTop < 0.01f) 0f else 0.9f; p.s[i] = 0.008f; p.c[i] = 2
                    }
                    else -> {                              // नीचे बढ़ता ढेर
                        val d = hBot * v
                        val y = 0.75f - d
                        val mound = if (hBot > 0.001f) 1f - (d / hBot) * 0.7f else 0f
                        p.x[i] = (u * 2f - 1f) * hw(0.75f - d) * 0.88f * mound; p.y[i] = y
                        p.a[i] = if (hBot < 0.005f) 0f else 0.65f; p.s[i] = 0.010f; p.c[i] = 3
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- 10. Infinite Energy
    private object Infinity : ChargeTheme("infinity", "Infinite Energy", "∞ के रास्ते पर दौड़ते 3 ऊर्जा-धूमकेतु, पीछे फीकी चमकती पूँछ",
        col(0xFF3B82F6, 0xFFA855F7, 0xFF22D3EE, 0xFF818CF8), false) {
        override fun step(p: Particles, t: Float, level: Float) {
            val amp = 0.9f
            for (i in 0 until p.n) {
                val u = p.u[i]; val v = p.v[i]; val w = p.w[i]
                val th: Float; val alpha: Float; val size: Float; val col: Int; var jit = 0f
                if (i % 4 == 0) {                          // ∞ का फीका रास्ता
                    th = u * TAU; alpha = 0.12f + 0.08f * sin(th * 4f - t * 2f); size = 0.007f; col = 3
                } else {                                   // धूमकेतु + पूँछ
                    val k = i % 3; val d = v * v * 1.6f
                    th = t * 0.9f + k * (TAU / 3f) - d
                    alpha = (1f - d / 1.6f) * 0.95f; size = 0.024f * (1f - d / 1.6f) + 0.005f; col = k
                    jit = (w - 0.5f) * 0.05f * d
                }
                val st = sin(th); val ct = cos(th); val den = 1f + st * st
                p.x[i] = amp * ct / den; p.y[i] = amp * st * ct / den + jit
                p.a[i] = alpha; p.s[i] = size; p.c[i] = col
            }
        }
    }

    /** ठीक 10 थीमें - क्रम वही जो Settings में दिखे */
    val ALL: List<ChargeTheme> = listOf(Cosmic, Liquid, Nature, Jelly, Fire, Lotus, Space, Hud, Hourglass, Infinity)

    fun byId(id: String): ChargeTheme = ALL.firstOrNull { it.id == id } ?: Cosmic
}
