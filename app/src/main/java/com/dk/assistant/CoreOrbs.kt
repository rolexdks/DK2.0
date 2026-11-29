package com.dk.assistant

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 29 नवंबर 2026 (मालिक: "3D पार्टिकल Core बहुत लैग कर रहा है... prompt वाले छोटे-छोटे पार्टिकल से बने 7 ORB बनाओ और
 * ओर्ब और चेहरा › ओर्ब का आकार वाली सूची में ही डालो - बोलते / सोचते / सुनते / रुके हुए समय अलग बदलाव"):
 *
 * DK Core जैसे 7 ORB - हर एक छोटे-छोटे चमकते 3D डॉट से बना (कोई तस्वीर / काँच का गोला नहीं): बराबर फैला डॉट का खोल,
 * अंदर तैरते डॉट, चमकता nucleus और पतले झुके हुए छल्ले (वो भी डॉट से). GPU नहीं - वही हल्का [OrbView] (1400 डॉट तक,
 * खाली हालत में ~30 FPS) जो बाकी ORB चलाता है, इसलिए फ़ोन पर बोझ नहीं.
 *
 * हालत ([StateOrbs.IDLE] / LISTEN / THINK / SPEAK) के साथ आकार वही रहता है (डॉट बिखरते नहीं), पर चाल और रंग बदलते हैं:
 *  - खाली: धीमी साँस, डॉट टिमटिमाते, छल्ले धीरे घूमते
 *  - सुनना: माइक की असली आवाज़ से लहरें, छल्ले थोड़े सिमटते
 *  - सोचना: भँवर जैसी घूमती धाराएँ, अंदर के डॉट बीच की ओर आते-जाते, छल्लों पर दौड़ती रोशनी, nucleus तेज़ धड़के
 *  - बोलना: DK की बजती आवाज़ से गोला फूले, बाहर की ओर ऊर्जा की लहरें, nucleus सबसे चमकीला
 *
 * Android import नहीं - JVM test ([CoreOrbsTest]).
 */
object CoreOrbs {
    const val DK = "core_dk"
    const val THINK = "core_think"
    const val GOLD = "core_gold"
    const val LISTEN = "core_listen"
    const val NEBULA = "core_nebula"
    const val ACTIVE = "core_active"
    const val SECURE = "core_secure"

    /** Settings › ओर्ब और चेहरा › ओर्ब का आकार (सबसे ऊपर). [DK] = होम का डिफ़ॉल्ट DK Core */
    val STYLES = listOf(
        DK to "DK Core (3D कण, नीला-सुनहरा) — डिफ़ॉल्ट",
        THINK to "Thinking Core (सियान-सुनहरा, नारंगी nucleus)",
        GOLD to "Golden Core (सुनहरा-अंबर)",
        LISTEN to "Listening Core (नीला-बैंगनी)",
        NEBULA to "Nebula Core (बैंगनी-गुलाबी)",
        ACTIVE to "Active Core (हरा-फ़िरोज़ी)",
        SECURE to "Secure Core (बर्फ़ीला सफ़ेद-नीला)",
    )

    fun has(base: String?): Boolean = base != null && STYLES.any { it.first == base }

    /** कितने छल्ले (हर ORB का अपना रूप) */
    fun rings(base: String?): Int = when (base) {
        GOLD, LISTEN, ACTIVE -> 2
        SECURE -> 1
        else -> 3
    }

    /**
     * हालत के रंग (ARGB): खाली / सुनना / सोचना / बोलना - हर हालत अलग. पहला = मुख्य रंग, दूसरा = चमकते डॉट.
     * रंग मालिक के prompt की हालतों से (Thinking = सियान-नीला-सुनहरा, Speaking = सुनहरा-अंबर, Listening = नीला-बैंगनी...).
     */
    fun colors(base: String?, st: Int): IntArray? {
        val p = PALETTE[base] ?: return null
        val i = st.coerceIn(0, 3) * 2
        return intArrayOf(p[i], p[i + 1])
    }

    private fun argb(v: Long) = v.toInt()
    private val PALETTE = mapOf(
        DK to intArrayOf(argb(0xFF22D3EE), argb(0xFFE8B54A), argb(0xFF3B82F6), argb(0xFFC4B5FD), argb(0xFF1D4ED8), argb(0xFFFACC15), argb(0xFFFF9F1C), argb(0xFFFFE066)),
        THINK to intArrayOf(argb(0xFF0EA5E9), argb(0xFFFACC15), argb(0xFF22D3EE), argb(0xFFFFFFFF), argb(0xFF1E40AF), argb(0xFFFF8A1F), argb(0xFF06B6D4), argb(0xFFFFC83D)),
        GOLD to intArrayOf(argb(0xFFF59E0B), argb(0xFFFFF3D6), argb(0xFFFFB703), argb(0xFF5EEBFF), argb(0xFFFF7A00), argb(0xFFFFE066), argb(0xFFFFC300), argb(0xFFFFFFFF)),
        LISTEN to intArrayOf(argb(0xFF3B82F6), argb(0xFFC7D2FE), argb(0xFF2563EB), argb(0xFF22D3EE), argb(0xFF8B5CF6), argb(0xFF67E8F9), argb(0xFF0EA5E9), argb(0xFFF1F5FF)),
        NEBULA to intArrayOf(argb(0xFF7C3AED), argb(0xFFE9D5FF), argb(0xFF3B5BFF), argb(0xFFFF2BD6), argb(0xFFB026FF), argb(0xFFFF7AE6), argb(0xFFFF2BD6), argb(0xFFFFFFFF)),
        ACTIVE to intArrayOf(argb(0xFF10B981), argb(0xFFE6FFF4), argb(0xFF00E5FF), argb(0xFF22FF88), argb(0xFF16A34A), argb(0xFFFFC83D), argb(0xFF00C2FF), argb(0xFFB9FFE6)),
        SECURE to intArrayOf(argb(0xFF7DD3FC), argb(0xFFFFFFFF), argb(0xFF22D3EE), argb(0xFFE0F7FF), argb(0xFF1E3A8A), argb(0xFFBFEFFF), argb(0xFFBAE6FD), argb(0xFFF0FDFF)),
    )

    // ------------------------------------------------------------ बनावट (चारों हालत में एक ही - डॉट वही रहते हैं)
    private val GOLDEN = (PI * (3 - sqrt(5.0))).toFloat()
    private const val TAU = (2 * PI).toFloat()
    private const val SHELL_R = 0.88f
    private const val NUC_R = 0.15f
    private fun frac(v: Float) = v - floor(v)
    private fun hash(k: Int): Float = frac(sin(k * 12.9898f + 78.233f) * 43758.547f)

    /** anc: nucleus = -2, खोल = 0..1 (टिमटिमाने का phase), अंदर = 2..3, छल्ला k = 10*(k+1) + u */
    const val NUC_ANC = -2f

    /** pure: [c] में Core भरो ([Cloud.n] तक). [base] = कौन सा ORB (छल्लों की गिनती) */
    fun build(c: Cloud, base: String?) {
        val n = c.n
        val rings = rings(base)
        val nuc = (n * 0.05f).toInt().coerceAtLeast(1)
        val ringDots = if (n < 60) 0 else (n * (0.06f * rings)).toInt()
        val inner = (n * 0.15f).toInt()
        val shell = (n - nuc - inner - ringDots).coerceAtLeast(1)
        val p = FloatArray(3)
        for (i in 0 until nuc) { fib(i, nuc, p); if (!c.add(p[0] * NUC_R, p[1] * NUC_R, p[2] * NUC_R, 1, NUC_ANC)) return }
        for (i in 0 until shell) {
            fib(i, shell, p)
            if (!c.add(p[0] * SHELL_R, p[1] * SHELL_R, p[2] * SHELL_R, if (hash(i) < 0.14f) 1 else 0, hash(i + 7) * 0.999f)) return
        }
        for (i in 0 until inner) {
            fib((i * 7) % inner.coerceAtLeast(1), inner.coerceAtLeast(1), p)
            val rr = 0.25f + 0.5f * hash(i + 31)
            if (!c.add(p[0] * rr, p[1] * rr, p[2] * rr, 4, 2f + hash(i + 53) * 0.999f)) return
        }
        if (rings > 0 && ringDots > 0) {
            val per = (ringDots / rings).coerceAtLeast(1)
            for (k in 0 until rings) for (j in 0 until per) {
                val u = (j + 0.5f) / per
                ringAt(k, u, 1f, p)
                if (!c.add(p[0], p[1], p[2], if (j % 6 == 0) 1 else 4, 10f * (k + 1) + u.coerceAtMost(0.999f))) return
            }
        }
        // बचे = खोल पर ही (कभी (0,0,0) का गुच्छा नहीं)
        var j = 0
        while (c.count < n) { fib(j % shell, shell, p); c.add(p[0] * SHELL_R, p[1] * SHELL_R, p[2] * SHELL_R, 0, hash(j + 91) * 0.999f); j++ }
        c.tilt = 0.32f; c.spin = 0.45f
    }

    private fun fib(i: Int, n: Int, out: FloatArray) {
        val yy = 1f - 2f * (i + 0.5f) / n; val rr = sqrt((1f - yy * yy).coerceAtLeast(0f)); val th = GOLDEN * i
        out[0] = cos(th) * rr; out[1] = yy; out[2] = sin(th) * rr
    }

    // छल्लों का झुकाव (x के चारों ओर, फिर z के चारों ओर) - तीन अलग दिशा, एक-दूसरे को काटते हुए
    private val RING_TX = floatArrayOf(1.25f, 1.05f, -0.75f)
    private val RING_TZ = floatArrayOf(0.15f, -0.95f, 0.7f)
    private val RING_TXC = FloatArray(3) { cos(RING_TX[it]) }; private val RING_TXS = FloatArray(3) { sin(RING_TX[it]) }
    private val RING_TZC = FloatArray(3) { cos(RING_TZ[it]) }; private val RING_TZS = FloatArray(3) { sin(RING_TZ[it]) }

    /** छल्ला [k] पर [u] (0..1) वाली जगह, [scale] = छल्ला थोड़ा बड़ा / छोटा */
    private fun ringAt(k: Int, u: Float, scale: Float, out: FloatArray) {
        val r = (1.08f + 0.07f * k) * scale
        val th = u * TAU
        val x = cos(th) * r; val z = sin(th) * r
        // x अक्ष पर झुकाव
        val y1 = -z * RING_TXS[k]; val z1 = z * RING_TXC[k]
        // z अक्ष पर
        out[0] = x * RING_TZC[k] - y1 * RING_TZS[k]
        out[1] = x * RING_TZS[k] + y1 * RING_TZC[k]
        out[2] = z1
    }

    // ------------------------------------------------------------ हर frame की चाल
    /**
     * [st] = हालत (0 खाली, 1 सुनना, 2 सोचना, 3 बोलना). [t] = एनीमेशन समय, [amp] = असली आवाज़ 0..1.
     * out[0..2] = नई जगह, out[3] = चमक (1 = सामान्य). कोई allocation नहीं (हर frame, हर डॉट).
     */
    fun move(st: Int, x: Float, y: Float, z: Float, a: Float, t: Float, amp: Float, out: FloatArray) {
        out[0] = x; out[1] = y; out[2] = z; out[3] = 1f
        val am = amp.coerceIn(0f, 1f)
        when {
            a <= -1.5f -> {                       // nucleus
                val s = when (st) {
                    1 -> 1f + 0.1f * sin(t * 2f) + 0.35f * am
                    2 -> 1f + 0.22f * sin(t * 4.4f)
                    3 -> 1.15f + 0.6f * am
                    else -> 1f + 0.12f * sin(t * 1.6f)
                }
                out[0] = x * s; out[1] = y * s; out[2] = z * s
                out[3] = when (st) { 3 -> 1.5f + 0.7f * am; 2 -> 1.3f + 0.5f * (0.5f + 0.5f * sin(t * 4.4f)); else -> 1.15f + 0.25f * sin(t * 1.6f) }
            }
            a < 1f -> shell(st, x, y, z, a, t, am, out)
            a < 3f -> {                           // अंदर के डॉट
                val ph = a - 2f
                val f = when (st) {
                    1 -> 1f - 0.18f * am * (0.5f + 0.5f * sin(t * 6f + ph * TAU))
                    2 -> 0.45f + 0.55f * (0.5f + 0.5f * sin(t * 2.2f + ph * TAU))          // बीच की ओर आना-जाना
                    3 -> 1f + 0.28f * am
                    else -> 1f + 0.12f * sin(t * 0.8f + ph * TAU)
                }
                out[0] = x * f; out[1] = y * f; out[2] = z * f
                out[3] = 0.7f + 0.4f * sin(t * 1.7f + ph * 9f)
            }
            else -> {                             // छल्ले
                val k = (floor(a / 10f).toInt() - 1).coerceIn(0, 2)
                val u0 = a - 10f * (k + 1)
                val dir = if (k % 2 == 0) 1f else -1f
                val sp = when (st) { 1 -> 0.06f + 0.1f * am; 2 -> 0.2f + 0.05f * k; 3 -> 0.1f + 0.1f * am; else -> 0.035f }
                val u = frac(u0 + t * sp * dir)
                val scale = when (st) { 1 -> 1f - 0.06f * am; 3 -> 1f + 0.08f * am; 2 -> 1f + 0.02f * sin(t * 3f + k); else -> 1f }
                ringAt(k, u, scale, out)
                out[3] = if (st == 2) {
                    val head = frac(t * 0.45f + k * 0.33f); var d = abs(u - head); if (d > 0.5f) d = 1f - d
                    0.45f + 1.25f * exp(-d * d / 0.004f)
                } else 0.65f + 0.35f * sin(u * TAU * 3f + t * 1.2f) + (if (st == 3) 0.5f * am else 0f)
            }
        }
    }

    private fun shell(st: Int, x: Float, y: Float, z: Float, a: Float, t: Float, am: Float, out: FloatArray) {
        when (st) {
            1 -> {                                // सुनना: आवाज़ से लहरें
                val w = sin(y * 6f + t * 5f)
                val s = 1f + (0.02f + 0.1f * am) * w
                out[0] = x * s; out[1] = y * s; out[2] = z * s
                out[3] = 0.55f + (0.35f + 0.5f * am) * (0.5f + 0.5f * w)
            }
            2 -> {                                // सोचना: भँवर जैसी धाराएँ + दौड़ती ऊर्जा
                val ang = 0.6f * sin(t * 0.8f + y * 3f)
                val cs = cos(ang); val sn = sin(ang)
                val s = 1f + 0.05f * sin(t * 3f + a * TAU)
                out[0] = (x * cs + z * sn) * s; out[1] = y * s; out[2] = (-x * sn + z * cs) * s
                val sweep = sin(t * 1.3f) * SHELL_R
                out[3] = 0.55f + 1.0f * exp(-(y - sweep) * (y - sweep) / 0.02f)
            }
            3 -> {                                // बोलना: आवाज़ से फूले, बाहर की ओर लहरें
                val w = 0.5f + 0.5f * sin(t * 6f - (y + 1f) * 4f)
                val s = 1.04f + (0.06f + 0.16f * am) * w
                out[0] = x * s; out[1] = y * s; out[2] = z * s
                out[3] = 0.7f + 0.8f * w * (0.5f + 0.6f * am)
            }
            else -> {                             // खाली: धीमी साँस + टिमटिमाहट
                val s = 1f + 0.02f * sin(t * 1.2f + y * 2f)
                out[0] = x * s; out[1] = y * s; out[2] = z * s
                val tw = 0.5f + 0.5f * sin(t * 1.5f + a * TAU)
                out[3] = 0.6f + 0.6f * tw * tw
            }
        }
    }
}
