package com.dk.assistant.ui

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 16 दिसंबर 2026 (मालिक: "Voice orb को भी Liquid Orange style में बनाओ"): off-white ज़मीन में धँसी एक गोल कटोरी (dish),
 * उसके बीच तरल नारंगी बूँद (blob) जो धीरे-धीरे लहराती है + ऊपर-बाएँ सफ़ेद चमक, और सुनते / बोलते समय बाहर फैलती
 * नारंगी लहरें (ripple rings). कोई blur loop नहीं - सिर्फ़ gradient (हल्का, बैटरी कम).
 *
 * हालत: खाली = धीमी साँस, सुनना = आवाज़ के ज़ोर से लहरें, सोचना = तेज़ घूमती लहराहट, बोलना = आवाज़ के साथ उछाल.
 */
class LiquidOrb {
    private const val POINTS = LiquidWave.POINTS
    private const val DISH_K = LiquidWave.DISH_K
    private const val BLOB_K = LiquidWave.BLOB_K
    private const val RINGS = LiquidWave.RINGS
    private fun edge(a: Float, t: Float, amp: Float) = LiquidWave.edge(a, t, amp)
    private fun ringPhase(t: Float, i: Int, speed: Float) = LiquidWave.ringPhase(t, i, speed)

    enum class State { IDLE, LISTEN, THINK, SPEAK }

    private val dish = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dishIn = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val liftD = Paint(Paint.ANTI_ALIAS_FLAG)
    private val liftL = Paint(Paint.ANTI_ALIAS_FLAG)
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val inner = Paint(Paint.ANTI_ALIAS_FLAG)
    private val spec = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private val path2 = Path()
    private val m = android.graphics.Matrix()
    private var key = 0L

    /**
     * [lvl] = माइक की आवाज़ (0..1), [voice] = DK की बोली का ज़ोर (null = बोल नहीं रहा). [still] = कम एनीमेशन.
     * लौटाता है: अगला frame कितने ms में (0 = हर frame).
     */
    fun draw(c: Canvas, w: Float, h: Float, t: Float, st: State, lvl: Float, voice: Float?, still: Boolean, dpx: Float): Long {
        if (w <= 0f || h <= 0f) return 400L
        val k = ClayTheme.t
        val cx = w / 2f; val cy = h / 2f
        val D = minOf(w, h) * DISH_K
        val amp = when (st) {
            State.LISTEN -> lvl
            State.SPEAK -> voice ?: (0.35f + 0.25f * sin(t * 8f))
            State.THINK -> 0.35f
            State.IDLE -> 0.05f
        }.coerceIn(0f, 1f)
        val tt = if (still) 0f else t * (if (st == State.THINK) 2.4f else 1f)
        val pulse = if (still) 1f else 1f + when (st) {
            State.LISTEN -> lvl * 0.10f
            State.SPEAK -> (voice ?: 0.3f) * 0.08f
            State.THINK -> 0.03f * sin(t * 5.6f)
            State.IDLE -> 0.015f * sin(t * 1.4f)
        }
        val R = D * BLOB_K * pulse

        val nk = (w.toLong() shl 40) xor (h.toLong() shl 20) xor ClayTheme.version.toLong()
        if (nk != key) {
            key = nk
            // कटोरी के बाहर उभरा किनारा: ऊपर-बाएँ सफ़ेद, नीचे-दाएँ गर्म धूसर (नरम - gradient से, blur नहीं)
            val d0 = minOf(w, h) * DISH_K
            dishIn.shader = LinearGradient(cx0(w) - d0, cy0(h) - d0, cx0(w) + d0, cy0(h) + d0,
                intArrayOf(k.shadowDark, NeonTheme.alpha(k.shadowDark, 0), NeonTheme.alpha(k.shadowLight, 0), k.shadowLight),
                floatArrayOf(0f, 0.45f, 0.55f, 1f), Shader.TileMode.CLAMP)
            liftD.shader = RadialGradient(0f, 0f, 1f, intArrayOf(k.shadowDark, NeonTheme.alpha(k.shadowDark, 0)), floatArrayOf(0.86f, 1f), Shader.TileMode.CLAMP)
            dish.color = k.well
            halo.shader = RadialGradient(0f, 0f, 1f, intArrayOf(k.glow, NeonTheme.alpha(k.glow, 0x22), NeonTheme.alpha(k.glow, 0)), floatArrayOf(0.45f, 0.75f, 1f), Shader.TileMode.CLAMP)
            liftL.shader = RadialGradient(0f, 0f, 1f, intArrayOf(k.shadowLight, NeonTheme.alpha(k.shadowLight, 0)), floatArrayOf(0.86f, 1f), Shader.TileMode.CLAMP)
            body.shader = RadialGradient(0f, 0f, 1f,
                intArrayOf(0xFFFFB27A.toInt(), k.accentTop, k.accentBottom, 0xFFD9431F.toInt()),
                floatArrayOf(0f, 0.38f, 0.78f, 1f), Shader.TileMode.CLAMP)
            inner.shader = RadialGradient(0f, 0f, 1f, intArrayOf(0x66FFD2B0, 0x00FFD2B0), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
            spec.shader = RadialGradient(0f, 0f, 1f, intArrayOf(0xCCFFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        }
        val off = D * 0.06f
        // 1. कटोरी का उभरा घेरा (दो नरम परछाइयाँ)
        val L = D * 1.12f
        m.setScale(L, L); m.postTranslate(cx + off, cy + off); liftD.shader.setLocalMatrix(m)
        c.drawCircle(cx + off, cy + off, L, liftD)
        m.setScale(L, L); m.postTranslate(cx - off, cy - off); liftL.shader.setLocalMatrix(m)
        c.drawCircle(cx - off, cy - off, L, liftL)
        // 2. कटोरी (धँसी): भरा रंग + अंदर की परछाईं (ऊपर-बाएँ गहरी, नीचे-दाएँ उजली)
        c.drawCircle(cx, cy, D, dish)
        dishIn.strokeWidth = D * 0.10f
        c.drawCircle(cx, cy, D - dishIn.strokeWidth / 2f, dishIn)
        // 3. लहरें: सुनते / बोलते / सोचते समय बूँद से कटोरी के किनारे तक फैलती नारंगी रेखाएँ
        val small = D < 40f * dpx
        if (st != State.IDLE && !still && !small) {
            val sp = if (st == State.THINK) 0.9f else 0.55f + amp * 0.6f
            for (i in 0 until RINGS) {
                val ph = ringPhase(t, i, sp)
                val rr = R + (D * 0.98f - R) * ph
                ring.strokeWidth = dpx * (2.2f - 1.2f * ph)
                ring.color = NeonTheme.alpha(k.accentTop, ((1f - ph) * (0x70 + 0x60 * amp)).toInt())
                c.drawCircle(cx, cy, rr, ring)
            }
        }
        // 4. नारंगी चमक (glow 30%)
        m.setScale(R * 1.55f, R * 1.55f); m.postTranslate(cx, cy); halo.shader.setLocalMatrix(m)
        c.drawCircle(cx, cy, R * 1.55f, halo)
        // 5. तरल बूँद
        blob(path, cx, cy, R, tt, amp)
        m.setScale(R * 1.25f, R * 1.25f); m.postTranslate(cx - R * 0.28f, cy - R * 0.32f); body.shader.setLocalMatrix(m)
        c.drawPath(path, body)
        // अंदर का हल्का तरल भँवर (उल्टी दिशा में)
        if (!small) blob(path2, cx + R * 0.10f * sin(tt * 0.8f), cy + R * 0.08f * cos(tt * 0.6f), R * 0.55f, -tt * 1.3f, amp)
        m.setScale(R * 0.6f, R * 0.6f); m.postTranslate(cx, cy); inner.shader.setLocalMatrix(m)
        if (!small) c.drawPath(path2, inner)
        // 6. ऊपर-बाएँ की सफ़ेद चमक (gloss)
        m.setScale(R * 0.42f, R * 0.30f); m.postTranslate(cx - R * 0.36f, cy - R * 0.44f); spec.shader.setLocalMatrix(m)
        c.drawCircle(cx - R * 0.36f, cy - R * 0.44f, R * 0.42f, spec)

        return when {
            still -> if (st == State.IDLE) 400L else 120L
            st == State.IDLE -> 33L
            else -> 0L
        }
    }

    private fun cx0(w: Float) = w / 2f
    private fun cy0(h: Float) = h / 2f

    private fun blob(p: Path, cx: Float, cy: Float, r: Float, t: Float, amp: Float) {
        p.rewind()
        for (i in 0..POINTS) {
            val a = (i % POINTS) * (2f * PI.toFloat() / POINTS)
            val e = r * edge(a, t, amp)
            val x = cx + cos(a) * e; val y = cy + sin(a) * e
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
    }
}

/** [LiquidOrb] का pure गणित (Paint नहीं - JVM test में चलता है) */
object LiquidWave {
    /** बूँद के किनारे के बिंदु (जितने ज़्यादा, उतना चिकना) */
    const val POINTS = 64
    /** कटोरी की त्रिज्या = छोटी भुजा × यह */
    const val DISH_K = 0.40f
    /** बूँद की त्रिज्या = कटोरी × यह */
    const val BLOB_K = 0.62f
    /** लहरें (एक साथ) */
    const val RINGS = 3

    /** pure (JVM test): कोण [a] पर बूँद का किनारा - 1 के आसपास, [amp] जितना लहराए (कभी 0.75 से कम / 1.25 से ज़्यादा नहीं) */
    fun edge(a: Float, t: Float, amp: Float): Float {
        val w = 0.055f * sin(3f * a + t * 1.3f) + 0.035f * sin(5f * a - t * 1.9f) + 0.02f * sin(2f * a + t * 0.7f)
        return (1f + w * (0.6f + amp * 2.2f)).coerceIn(0.75f, 1.25f)
    }

    /** pure: लहर का फैलाव 0..1 (समय + क्रम से) */
    fun ringPhase(t: Float, i: Int, speed: Float): Float {
        val x = t * speed + i.toFloat() / RINGS
        return x - kotlin.math.floor(x)
    }

}
