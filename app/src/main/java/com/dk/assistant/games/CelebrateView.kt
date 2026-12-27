package com.dk.assistant.games

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 27 दिसंबर 2026 (मालिक: "जीतने पर पटाखे, रंगीन कतरनें, जश्न का संगीत"). पूरी स्क्रीन पर (छूना नीचे तक जाता है - बीच का
 * कार्ड और बटन अलग view हैं). ~7 सेकंड पटाखे, कतरनें धीरे-धीरे गिरती रहें.
 */
@SuppressLint("ViewConstructor")
class CelebrateView(c: Context) : View(c) {
    private val dp = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = Random(System.nanoTime())
    private val colors = intArrayOf(0xFFE5484D.toInt(), 0xFF30A46C.toInt(), 0xFFF5B700.toInt(), 0xFF3E7BFA.toInt(), 0xFFFF7AC6.toInt(), 0xFF8E4EC6.toInt(), 0xFFFFFFFF.toInt())

    private class Bit(var x: Float, var y: Float, var vx: Float, var vy: Float, val color: Int, var life: Float, val spark: Boolean, var rot: Float, val vr: Float, val w: Float)
    private val bits = ArrayList<Bit>()
    private var start = 0L
    private var last = 0L
    private var nextBurst = 0L

    init { isClickable = false; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun go() { start = System.currentTimeMillis(); last = start; nextBurst = start; bits.clear(); postInvalidateOnAnimation() }

    private fun burst() {
        val cx = width * (0.15f + r.nextFloat() * 0.7f); val cy = height * (0.12f + r.nextFloat() * 0.35f)
        val col = colors[r.nextInt(colors.size)]
        val n = 46
        for (i in 0 until n) {
            val a = (Math.PI * 2 * i / n).toFloat(); val s = (2.2f + r.nextFloat() * 2.4f) * dp * 60
            bits.add(Bit(cx, cy, cos(a) * s, sin(a) * s, if (r.nextInt(4) == 0) 0xFFFFFFFF.toInt() else col, 1f, true, 0f, 0f, 2.6f * dp))
        }
    }

    private fun confetti(k: Int) {
        repeat(k) {
            bits.add(Bit(r.nextFloat() * width, -10 * dp, (r.nextFloat() - 0.5f) * 60 * dp, (60 + r.nextFloat() * 90) * dp,
                colors[r.nextInt(colors.size)], 1f, false, r.nextFloat() * 360, (r.nextFloat() - 0.5f) * 540, (5 + r.nextFloat() * 5) * dp))
        }
    }

    override fun onDraw(cv: Canvas) {
        if (start == 0L || width == 0) return
        val now = System.currentTimeMillis()
        val dt = ((now - last) / 1000f).coerceIn(0f, 0.05f); last = now
        val age = now - start
        if (age < 7000 && now >= nextBurst) { burst(); nextBurst = now + 380 + r.nextInt(420) }
        if (age < 9000) confetti(if (age < 2500) 6 else 2) else if (age < 60_000 && r.nextInt(3) == 0) confetti(1)
        val it = bits.iterator()
        while (it.hasNext()) {
            val b = it.next()
            if (b.spark) { b.vy += 260 * dp * dt; b.vx *= 0.985f; b.vy *= 0.985f; b.life -= dt * 0.75f }
            else { b.vx += sin((now + b.rot * 10) / 300f) * 6 * dp * dt; b.rot += b.vr * dt; if (b.y > height + 20 * dp) b.life = 0f }
            b.x += b.vx * dt; b.y += b.vy * dt
            if (b.life <= 0f) { it.remove(); continue }
            p.color = b.color; p.alpha = (255 * b.life.coerceIn(0f, 1f)).toInt()
            if (b.spark) cv.drawCircle(b.x, b.y, b.w * (0.5f + b.life * 0.5f), p)
            else { cv.save(); cv.translate(b.x, b.y); cv.rotate(b.rot); cv.drawRect(-b.w / 2, -b.w / 4, b.w / 2, b.w / 4, p); cv.restore() }
        }
        p.alpha = 255
        if (bits.isNotEmpty() || age < 9000) postInvalidateOnAnimation()
    }
}
