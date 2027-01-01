package com.dk.assistant.agent.hybrid

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * 1 जनवरी 2027 (मालिक: "OpenAI के Skydive जैसा कर्सर DK का होना चाहिए"): Skydive का अपना अलग pointer -
 * आसमानी नीला तीर, सफ़ेद किनारा, हल्की नीली चमक; टैप पर सिरे से फैलती अंगूठी (click ripple);
 * बगल में छोटी गोली-पट्टी ([label]) जिसमें अभी का काम ("Add to cart पर टैप").
 * तीर का सिरा = view के ([tipX], [pad]) पर - window को (x - tipX, y - pad) पर रखो.
 */
@SuppressLint("ViewConstructor")
class SkyCursorView(ctx: Context, private val arrowPx: Float) : View(ctx) {
    val pad: Int = (arrowPx * 1.1f).toInt()
    private val d = ctx.resources.displayMetrics.density
    /** सिरे से बाएँ / दाएँ पट्टी की जगह (सिरा = (tipX, pad)) */
    private val side: Int = (pad + arrowPx * 0.9f + 250 * d).toInt()
    val tipX: Int get() = side
    /** true = पट्टी तीर के बाएँ (स्क्रीन के दाएँ किनारे पर) */
    var flip = false
        set(v) { if (field != v) { field = v; invalidate() } }

    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 56, 170, 255); style = Paint.Style.FILL
        maskFilter = BlurMaskFilter(arrowPx * 0.28f, BlurMaskFilter.Blur.NORMAL)
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = arrowPx * 0.085f; strokeJoin = Paint.Join.ROUND
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.rgb(56, 170, 255) }
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(232, 18, 38, 74) }
    private val pillEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * d; color = Color.argb(200, 120, 200, 255) }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 12.5f * d; isFakeBoldText = true }

    private val arrow = Path()
    private var ripple = -1f     // 0..1 = अंगूठी फैल रही है; -1 = नहीं
    private var rippleAnim: ValueAnimator? = null
    private var text = ""

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)   // BlurMaskFilter के लिए
        val s = arrowPx; val x = side.toFloat(); val y = pad.toFloat()
        // Skydive / macOS जैसा तीर: सिरा ऊपर-बाएँ, नीचे पूँछ की खाँच
        arrow.moveTo(x, y)
        arrow.lineTo(x, y + s)
        arrow.lineTo(x + s * 0.27f, y + s * 0.76f)
        arrow.lineTo(x + s * 0.46f, y + s * 1.1f)
        arrow.lineTo(x + s * 0.6f, y + s * 1.03f)
        arrow.lineTo(x + s * 0.42f, y + s * 0.7f)
        arrow.lineTo(x + s * 0.76f, y + s * 0.7f)
        arrow.close()
        fill.shader = LinearGradient(x, y, x + s * 0.7f, y + s, Color.rgb(92, 196, 255), Color.rgb(30, 120, 240), Shader.TileMode.CLAMP)
    }

    /** window की चौड़ाई / ऊँचाई (तीर + अंगूठी + पट्टी) */
    fun wantW(): Int = side * 2
    fun wantH(): Int = pad * 2 + (arrowPx * 0.6f).toInt()

    fun label(t: String) { text = t.take(30); invalidate() }

    /** टैप हुआ - सिरे से नीली अंगूठी फैलकर मिटती है */
    fun pulse() {
        rippleAnim?.cancel()
        rippleAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 520; interpolator = DecelerateInterpolator()
            addUpdateListener { ripple = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { ripple = -1f; invalidate() }
            })
            start()
        }
    }

    override fun onDetachedFromWindow() { rippleAnim?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        val x = side.toFloat(); val y = pad.toFloat()
        if (ripple >= 0f) {
            ring.strokeWidth = (1f - ripple) * 4f * d + 1f
            ring.alpha = ((1f - ripple) * 230).toInt()
            c.drawCircle(x, y, arrowPx * 0.25f + ripple * (pad - 2), ring)
        }
        c.drawPath(arrow, glow)
        c.drawPath(arrow, edge)
        c.drawPath(arrow, fill)
        if (text.isNotBlank()) {
            val tw = txt.measureText(text)
            val w = tw + 20 * d
            val l = if (flip) x - arrowPx * 0.2f - w else x + arrowPx * 0.75f
            val t = y + arrowPx * 0.62f
            val h = txt.textSize + 10 * d
            val r = RectF(l, t, l + w, t + h)
            c.drawRoundRect(r, h / 2, h / 2, pill)
            c.drawRoundRect(r, h / 2, h / 2, pillEdge)
            c.drawText(text, l + 10 * d, t + h / 2 - (txt.descent() + txt.ascent()) / 2, txt)
        }
    }
}
