package com.dk.assistant.dk20

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator
import com.dk.assistant.dk20.Dk20Core.Eye
import kotlin.math.cos
import kotlin.math.sin

/**
 * 22 दिसंबर 2026 (spec §18 "DK Eye"): बादाम जैसी पलक के अंदर छह काँच जैसी परतों वाली आँख, बीच में "DK".
 * सब Canvas पर (कोई image / library नहीं). हिसाब [Dk20Core.openness] / [Dk20Core.aperture] / [Dk20Core.color] में.
 * फ़ोन में "Remove animations" = आँख स्थिर ([reduced]). दिखना बंद (detach) = animation बंद.
 */
class DkEyeView(c: Context) : View(c) {
    var state: Eye = Eye.DORMANT
        set(v) { field = v; target = Dk20Core.openness(v); contentDescription = "DK Eye: ${v.name}"; invalidate() }

    private var open = 0f
    private var target = 0f
    private var phase = 0f
    private var spin = 0f
    private val reduced = !ValueAnimator.areAnimatorsEnabled()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val lid = Path()
    private val plate = Path()
    private val oval = RectF()
    private val inner = RectF()
    private var anim: ValueAnimator? = null

    init { contentDescription = "DK Eye"; isClickable = true }

    /** पलक झपकना (हामी) */
    fun blink() {
        if (reduced) return
        ValueAnimator.ofFloat(1f, 0f, 1f).apply {
            duration = 260
            addUpdateListener { open = Dk20Core.openness(state) * (it.animatedValue as Float); invalidate() }
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (reduced) { open = target; return }
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 4000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                open += (target - open) * 0.12f
                spin = (spin + if (state == Eye.ADVANCED) 0.6f else 0.08f) % 360f
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() { anim?.cancel(); anim = null; super.onDetachedFromWindow() }

    override fun onDraw(cv: Canvas) {
        super.onDraw(cv)
        if (reduced) open = target
        val w = width.toFloat(); val h = height.toFloat()
        val s = minOf(w, h * 1.7f)
        val cx = w / 2f; val cy = h / 2f
        val half = s * 0.46f
        val col = Dk20Core.color(state)
        // पलक: दो वक्र; बंद = एक पतली लकीर
        val lift = s * 0.26f * open
        lid.reset(); lid.moveTo(cx - half, cy)
        lid.quadTo(cx, cy - lift * 2f, cx + half, cy); lid.quadTo(cx, cy + lift * 2f, cx - half, cy); lid.close()
        line.color = col; line.strokeWidth = s * 0.012f; line.alpha = 230
        if (open < 0.04f) { cv.drawLine(cx - half, cy, cx + half, cy, line); return }
        cv.save(); cv.clipPath(lid)
        val r = s * 0.30f * open.coerceAtLeast(0.55f)
        val hole = r * Dk20Core.aperture(state, phase, reduced)
        drawPlates(cv, cx, cy, r, hole, col, spin, 150)
        if (state == Eye.ADVANCED) {
            drawPlates(cv, cx, cy, r * 0.82f, hole, Color.WHITE, -spin * 1.4f, 70)
            // बाहर फैलती बारीक circuit लकीरें
            line.strokeWidth = s * 0.004f; line.alpha = 160
            for (i in 0 until 12) {
                val a = Math.toRadians((i * 30 + spin / 2).toDouble())
                val x1 = cx + (r * 1.02f * cos(a)).toFloat(); val y1 = cy + (r * 1.02f * sin(a)).toFloat()
                val x2 = cx + (r * 1.45f * cos(a)).toFloat(); val y2 = cy + (r * 1.45f * sin(a)).toFloat()
                cv.drawLine(x1, y1, x2, y2, line); fill.color = col; fill.alpha = 200; cv.drawCircle(x2, y2, s * 0.008f, fill)
            }
        }
        // पुतली: "DK"
        fill.color = 0xFF0B1220.toInt(); fill.alpha = 255; cv.drawCircle(cx, cy, hole.coerceAtLeast(r * 0.16f), fill)
        txt.color = col; txt.textSize = hole.coerceAtLeast(r * 0.16f) * 0.8f
        cv.drawText("DK", cx, cy - (txt.descent() + txt.ascent()) / 2f, txt)
        cv.restore()
        // पलक की लकीर; हरा / पीला किनारा
        line.strokeWidth = s * (if (state == Eye.SUCCESS || state == Eye.WARNING) 0.02f else 0.012f); line.alpha = 255
        cv.drawPath(lid, line)
    }

    /** छह overlapping, पारदर्शी (frosted) परतें - छेद [hole] से बाहर [r] तक */
    private fun drawPlates(cv: Canvas, cx: Float, cy: Float, r: Float, hole: Float, col: Int, rot: Float, alpha: Int) {
        oval.set(cx - r, cy - r, cx + r, cy + r)
        inner.set(cx - hole, cy - hole, cx + hole, cy + hole)
        for (i in 0 until Dk20Core.PLATES) {
            val start = rot + i * (360f / Dk20Core.PLATES)
            plate.reset(); plate.arcTo(oval, start, 78f, true); plate.arcTo(inner, start + 78f + 22f, -78f - 22f, false); plate.close()
            fill.color = col; fill.alpha = alpha / 2 + (i % 2) * 25
            cv.drawPath(plate, fill)
            line.color = col; line.strokeWidth = r * 0.012f; line.alpha = alpha
            cv.drawPath(plate, line)
        }
    }
}
