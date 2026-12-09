package com.dk.assistant.charge

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.Choreographer
import android.view.View

/**
 * 9 दिसंबर 2026: DK चार्जिंग एनिमेशन - कणों को चमक (neon glow) के साथ Canvas पर बनाने वाला View.
 *
 * - हर रंग का एक छोटा चमकीला बिंदु (radial gradient) थीम बदलने पर एक बार बनता है; हर फ़्रेम सिर्फ़ drawBitmap.
 * - फ़्रेम लूप में कोई allocation नहीं (RectF / Paint / Particles पहले से बने).
 * - Choreographer से vsync पर फ़्रेम; बैटरी सेवर / "कम" तीव्रता = ~30 fps और कम कण.
 * - फ़्रेम भारी पड़े (औसत > 12 ms) तो कण अपने-आप घटते.
 * - View छिपा / हटा / start() नहीं = कोई फ़्रेम नहीं (इंजन पूरी तरह रुका).
 */
class ChargeParticleView(context: Context) : View(context), Choreographer.FrameCallback {
    private val parts = Particles(MAX)
    private var theme: ChargeTheme = ChargeThemes.byId(ChargeThemes.DEFAULT_ID)
    private var sprites: Array<Bitmap> = emptyArray()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val rect = RectF()
    private var level = -1f
    private var wanted = false
    private var running = false
    private var startNs = 0L
    private var lastFrameNs = 0L
    private var pausedT = 0f
    private var slowFps = false
    private var target = 320
    private var avgMs = 0f
    private var heavyFrames = 0

    init { setBackgroundColor(Color.BLACK) }

    fun setTheme(t: ChargeTheme) {
        if (t === theme && sprites.isNotEmpty()) return
        theme = t
        sprites.forEach { it.recycle() }
        sprites = Array(t.palette.size) { sprite(t.palette[it]) }
        invalidate()
    }

    fun setLevel(f: Float) { level = f }

    /** intensity 0..2, lowPower = बैटरी सेवर चालू, small = सेटिंग वाला छोटा प्रीव्यू */
    fun configure(intensity: Int, lowPower: Boolean, small: Boolean = false) {
        var n = when (intensity) { 0 -> 180; 2 -> MAX; else -> 320 }
        if (lowPower) n /= 2
        if (small) n = n * 6 / 10
        target = n.coerceIn(MIN, MAX)
        parts.n = target
        slowFps = lowPower || intensity == 0
    }

    fun start() { wanted = true; resume() }
    fun stop() { wanted = false; pause() }

    private fun resume() {
        if (running || !wanted || windowVisibility != VISIBLE || !isAttachedToWindow) return
        if (sprites.isEmpty()) setTheme(theme)
        running = true
        startNs = System.nanoTime() - (pausedT * 1e9f).toLong()
        lastFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun pause() {
        if (!running) return
        running = false
        pausedT = (System.nanoTime() - startNs) / 1e9f
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (!isShown) { Choreographer.getInstance().postFrameCallbackDelayed(this, 250); return }   // बंद कार्ड / छिपा = कुछ नहीं बनाओ
        if (!slowFps || lastFrameNs == 0L || frameTimeNanos - lastFrameNs >= 30_000_000L) {
            lastFrameNs = frameTimeNanos
            invalidate()
        }
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (sprites.isEmpty()) return
        val t0 = System.nanoTime()
        val t = if (running) (t0 - startNs) / 1e9f else pausedT
        theme.step(parts, t, level)
        val cx = width / 2f; val cy = height / 2f
        val r = minOf(width, height) / 2f * 0.92f
        val p = parts
        for (i in 0 until p.n) {
            val al = p.a[i]
            if (al <= 0.01f) continue
            val px = cx + p.x[i] * r; val py = cy + p.y[i] * r
            val rad = maxOf(p.s[i] * r * 3f, 2f)
            rect.set(px - rad, py - rad, px + rad, py + rad)
            paint.alpha = (al.coerceAtMost(1f) * 255).toInt()
            canvas.drawBitmap(sprites[p.c[i].coerceIn(0, sprites.size - 1)], null, rect, paint)
        }
        adapt((System.nanoTime() - t0) / 1e6f)
    }

    /** भारी फ़्रेम = कण 15% कम (कम से कम MIN) */
    private fun adapt(ms: Float) {
        avgMs = avgMs * 0.9f + ms * 0.1f
        if (avgMs > 12f) heavyFrames++ else heavyFrames = 0
        if (heavyFrames > 60 && parts.n > MIN) { parts.n = maxOf(MIN, parts.n * 85 / 100); heavyFrames = 0; avgMs = 0f }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); resume() }
    override fun onDetachedFromWindow() { pause(); super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) resume() else pause()
    }

    /** एक बार में: रंग का चमकीला बिंदु - बीच सफ़ेद-सा, किनारे फीकी चमक */
    private fun sprite(color: Int): Bitmap {
        val size = 48
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val core = Color.argb(255, (Color.red(color) + 255) / 2, (Color.green(color) + 255) / 2, (Color.blue(color) + 255) / 2)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(size / 2f, size / 2f, size / 2f,
                intArrayOf(core, color, Color.argb(70, Color.red(color), Color.green(color), Color.blue(color)), Color.TRANSPARENT),
                floatArrayOf(0f, 0.22f, 0.5f, 1f), Shader.TileMode.CLAMP)
        }
        c.drawCircle(size / 2f, size / 2f, size / 2f, glow)
        return b
    }

    companion object {
        const val MAX = 480
        const val MIN = 100
    }
}
