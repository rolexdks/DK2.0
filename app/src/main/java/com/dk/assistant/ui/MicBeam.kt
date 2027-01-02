package com.dk.assistant.ui

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * 2 जनवरी 2027 (मालिक: "हर टाइपिंग खाने पर, जहाँ माइक से बोलकर लिखा जाता है, घूमती रोशनी वाला घेरा"):
 * Compose वाले `Modifier.micBeam` जैसा ही असर, View वाली स्क्रीन के लिए (DK में Compose नहीं है).
 * - sweepGradient (पारदर्शी → नारंगी FFB347 → सफ़ेद → पारदर्शी), 2 सेकंड में एक चक्कर, 2.5dp का गोल-कोने वाला घेरा
 * - घेरा खाने के background के अपने आकार (Outline) पर - खाने का नाप / डिज़ाइन नहीं बदलता (view.overlay पर बनता है)
 * - [set] true सिर्फ़ तब जब माइक सच में सुन रहा हो; false / खाना स्क्रीन से हटा = उसी पल गायब
 * इस्तेमाल: `val beam = MicBeam.on(खाना)` फिर `beam.set(इस खाने का माइक सुन रहा है)`. DK कीबोर्ड में नहीं.
 */
class MicBeam private constructor(private val host: View, private val fallbackRadiusDp: Float) {
    private val ring = RingDrawable()
    private var anim: ValueAnimator? = null

    /** घूमने वाला animator (टेस्ट): चालू घेरे पर है, बंद पर null */
    internal val spin: ValueAnimator? get() = anim

    /** रोशनी का कोण (टेस्ट में सीधे घुमाकर देखने को) */
    internal var angle: Float
        get() = ring.angle
        set(v) { ring.angle = v }

    /** अभी दिख रहा है? */
    var shown = false
        private set

    private val layout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (shown) fit() }
    private val attach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) = set(false)   // स्क्रीन छोड़ी = तुरंत हटे
    }

    init {
        host.addOnAttachStateChangeListener(attach)
    }

    fun set(on: Boolean) {
        val want = MicBeamRules.show(on, host.isAttachedToWindow)
        if (want == shown) return
        shown = want
        if (want) {
            fit()
            host.overlay.add(ring)
            host.addOnLayoutChangeListener(layout)
            anim = ValueAnimator.ofFloat(0f, MicBeamRules.FULL_TURN).apply {
                duration = MicBeamRules.PERIOD_MS
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener { ring.angle = it.animatedValue as Float }
                start()
            }
        } else {
            anim?.cancel(); anim = null
            host.removeOnLayoutChangeListener(layout)
            host.overlay.remove(ring)
        }
    }

    /** background का असली आकार (परछाईं की जगह छोड़कर) - न मिले तो पूरा खाना + [fallbackRadiusDp] */
    private fun fit() {
        val dp = host.resources.displayMetrics.density
        val o = Outline()
        val r = Rect()
        var radius = fallbackRadiusDp * dp
        val bg = host.background
        if (bg != null && host.width > 0) {
            bg.setBounds(0, 0, host.width, host.height)
            bg.getOutline(o)
        }
        if (bg != null && o.getRect(r) && !r.isEmpty) radius = o.radius.coerceAtLeast(0f)
        else r.set(0, 0, host.width, host.height)
        ring.bounds = Rect(0, 0, host.width, host.height)
        ring.shape(RectF(r), radius, MicBeamRules.STROKE_DP * dp)
    }

    private class RingDrawable : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path().apply { fillType = Path.FillType.EVEN_ODD }
        private val box = RectF()
        private val m = Matrix()
        private var shader: SweepGradient? = null
        var angle = 0f
            set(v) { field = v; invalidateSelf() }

        fun shape(outer: RectF, r: Float, w: Float) {
            box.set(outer)
            path.reset()
            path.addRoundRect(outer, r, r, Path.Direction.CW)
            val inner = RectF(outer.left + w, outer.top + w, outer.right - w, outer.bottom - w)
            val ri = (r - w).coerceAtLeast(0f)
            path.addRoundRect(inner, ri, ri, Path.Direction.CW)
            shader = SweepGradient(outer.centerX(), outer.centerY(), MicBeamRules.COLORS, null)
            paint.shader = shader
            invalidateSelf()
        }

        override fun draw(c: Canvas) {
            val s = shader ?: return
            m.setRotate(angle, box.centerX(), box.centerY())
            s.setLocalMatrix(m)
            c.drawPath(path, paint)
        }

        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { paint.colorFilter = cf }
        @Deprecated("Drawable API", ReplaceWith("PixelFormat.TRANSLUCENT"))
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    companion object {
        /** खाने पर घेरा तैयार (बंद) - [set] से चालू/बंद */
        fun on(host: View, fallbackRadiusDp: Float = MicBeamRules.RADIUS_DP) = MicBeam(host, fallbackRadiusDp)
    }
}

/** घेरे के नियम (JVM टेस्ट) */
object MicBeamRules {
    const val PERIOD_MS = 2000L
    const val FULL_TURN = 360f
    const val STROKE_DP = 2.5f
    const val RADIUS_DP = 24f
    const val ORANGE = 0xFFFFB347.toInt()
    val COLORS = intArrayOf(Color.TRANSPARENT, ORANGE, Color.WHITE, Color.TRANSPARENT)

    /** माइक सच में सुन रहा + खाना स्क्रीन पर = दिखे */
    fun show(listening: Boolean, attached: Boolean) = listening && attached
}
