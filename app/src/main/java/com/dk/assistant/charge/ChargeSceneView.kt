package com.dk.assistant.charge

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.Choreographer
import android.view.View

/**
 * 9 दिसंबर 2026 (मालिक की 10 तस्वीरों जैसा): पूरी चार्जिंग स्क्रीन की पृष्ठभूमि वाला एक View -
 * ऊपर चुना हुआ दृश्य (ChargeScenes), नीचे पावर / बचे समय वाले डिब्बे का चमकता किनारा, ⚡, और
 * चार्जर (स्क्रीन का नीचे वाला किनारा) से करंट की धार: डिब्बे के दोनों किनारों से होकर, ⚡ से गुज़रकर,
 * बैटरी के अंदर (जहाँ % लिखा है) जाकर गायब (ChargeFlow).
 *
 * - Choreographer से vsync पर फ़्रेम; बैटरी सेवर / "कम" तीव्रता = ~30 fps और हल्की चमक; भारी फ़्रेम = अपने-आप हल्का.
 * - View छिपा / हटा / start() नहीं = कोई फ़्रेम नहीं (स्क्रीन बंद = इंजन पूरी तरह रुका).
 */
class ChargeSceneView(context: Context) : View(context), Choreographer.FrameCallback {
    private val scenes = ChargeScenes()
    private var theme: ChargeTheme = ChargeThemes.byId(ChargeThemes.DEFAULT_ID)
    private var look: ChargeLook = ChargeLooks.of(theme.id)
    private var level = -1f
    private var amps: Double? = null
    private var wanted = false
    private var running = false
    private var startNs = 0L
    private var lastFrameNs = 0L
    private var pausedT = 0f
    private var slowFps = false
    private var avgMs = 0f
    private var heavyFrames = 0
    private val dens = resources.displayMetrics.density

    // जगहें (इस View के निर्देशांक में) - स्क्रीन बताती है; न बताए (Settings प्रीव्यू) तो पूरा View = दृश्य
    private val stage = RectF()
    private val box = RectF()
    private var hasBox = false
    private var boxR = 0f
    private val bolt = PointF()
    private var hasBolt = false
    private val target = PointF()
    private var custom = false

    private val routeL = Path(); private val routeR = Path(); private val seg = Path(); private val boltPath = Path(); private val tmp = Path()
    private var pmL: PathMeasure? = null; private var pmR: PathMeasure? = null
    private var boltAt = 0.7f
    private var builtW = -1; private var builtH = -1; private var builtId = ""
    private val fp = Paint(Paint.ANTI_ALIAS_FLAG)
    private var absorbShader: Shader? = null

    init { setBackgroundColor(Color.BLACK) }

    fun setTheme(t: ChargeTheme) {
        theme = t; look = ChargeLooks.of(t.id); builtId = ""; invalidate()
    }

    fun setLevel(f: Float) { level = f }
    fun setAmps(a: Double?) { amps = a }

    /** intensity 0..2, lowPower = बैटरी सेवर चालू, small = सेटिंग वाला छोटा प्रीव्यू */
    fun configure(intensity: Int, lowPower: Boolean, small: Boolean = false) {
        slowFps = lowPower || intensity == 0
        scenes.quality = if (lowPower || intensity == 0 || small) 0 else 1
    }

    /** स्क्रीन की असली जगहें: दृश्य, डिब्बा (+ कोने), ⚡ का बीच, % का बीच (धार यहीं समाती है) */
    fun setGeometry(stageR: RectF, boxRect: RectF?, cornerPx: Float, boltC: PointF?, pctC: PointF) {
        stage.set(stageR); custom = true
        hasBox = boxRect != null
        if (boxRect != null) box.set(boxRect)
        boxR = cornerPx
        hasBolt = boltC != null
        if (boltC != null) bolt.set(boltC)
        target.set(pctC)
        builtW = -1; invalidate()
    }

    fun start() { wanted = true; resume() }
    fun stop() { wanted = false; pause() }

    private fun resume() {
        if (running || !wanted || windowVisibility != VISIBLE || !isAttachedToWindow) return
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
        if (!isShown) { Choreographer.getInstance().postFrameCallbackDelayed(this, 250); return }
        if (!slowFps || lastFrameNs == 0L || frameTimeNanos - lastFrameNs >= 30_000_000L) {
            lastFrameNs = frameTimeNanos
            invalidate()
        }
        Choreographer.getInstance().postFrameCallback(this)
    }

    /** रास्ते: चार्जर (नीचे बीच) → डिब्बे का नीचे का किनारा → बायाँ/दायाँ किनारा → ऊपर बीच → ⚡ → % */
    private fun rebuild() {
        builtW = width; builtH = height; builtId = theme.id
        if (!custom) {
            stage.set(0f, 0f, width.toFloat(), height.toFloat())
            target.set(stage.centerX(), stage.centerY() + look.textDy * radius(stage.width(), stage.height()))
        }
        val cx = target.x; val bottom = height.toFloat()
        routeL.reset(); routeR.reset()
        if (hasBox) {
            val r = boxR.coerceAtMost(minOf(box.width(), box.height()) / 2f)
            for (side in 0..1) {
                val p = if (side == 0) routeL else routeR
                val sx = if (side == 0) box.left else box.right
                val dir = if (side == 0) 1f else -1f
                p.moveTo(cx, bottom); p.lineTo(cx, box.bottom)
                p.lineTo(sx + dir * r, box.bottom); p.quadTo(sx, box.bottom, sx, box.bottom - r)
                p.lineTo(sx, box.top + r); p.quadTo(sx, box.top, sx + dir * r, box.top)
                p.lineTo(cx, box.top); p.lineTo(cx, target.y)
            }
        } else {
            routeL.moveTo(cx, bottom); routeL.lineTo(cx, target.y)
        }
        pmL = PathMeasure(routeL, false)
        pmR = if (hasBox) PathMeasure(routeR, false) else null
        val len = pmL?.length ?: 1f
        boltAt = if (hasBolt && len > 1f) ((len - (bolt.y - target.y)) / len).coerceIn(0f, 1f) else 0.7f
        boltPath.reset()
        if (hasBolt) {
            val s = 13f * dens
            val xs = floatArrayOf(0.2f, -0.55f, -0.05f, -0.25f, 0.55f, 0.05f)
            val ys = floatArrayOf(-1f, 0.15f, 0.15f, 1f, -0.2f, -0.2f)
            for (i in xs.indices) { val x = bolt.x + xs[i] * s; val y = bolt.y + ys[i] * s; if (i == 0) boltPath.moveTo(x, y) else boltPath.lineTo(x, y) }
            boltPath.close()
        }
        val rr = radius(stage.width(), stage.height())
        absorbShader = RadialGradient(0f, 0f, maxOf(rr * 0.42f, 1f), intArrayOf(Color.WHITE, theme.palette[0], Color.TRANSPARENT),
            floatArrayOf(0f, 0.3f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        if (builtW != width || builtH != height || builtId != theme.id) rebuild()
        val t0 = System.nanoTime()
        val t = if (running) (t0 - startNs) / 1e9f else pausedT
        val r = radius(stage.width(), stage.height())
        scenes.draw(canvas, theme, stage.centerX(), stage.centerY(), r, t, level)

        val pal = theme.palette
        val cycle = ChargeFlow.cycleSec(amps)
        val w = 2.4f * dens
        if (hasBox) {                                 // डिब्बे का चमकता किनारा (धार इसी पर बहती)
            tmp.reset(); tmp.addRoundRect(box, boxR, boxR, Path.Direction.CW)
            scenes.neon(canvas, tmp, pal[0], 1.4f * dens, 0.45f)
        }
        scenes.neon(canvas, routeL, pal[2 % pal.size], w * 0.35f, 0.18f)   // करंट का फीका रास्ता
        pmR?.let { scenes.neon(canvas, routeR, pal[2 % pal.size], w * 0.35f, 0.18f) }
        // चार्जर का मुँह (नीचे)
        tmp.reset(); tmp.moveTo(target.x - 16f * dens, height - 2f * dens); tmp.lineTo(target.x + 16f * dens, height - 2f * dens)
        scenes.neon(canvas, tmp, pal[0], 3f * dens, 0.6f + 0.3f * kotlin.math.sin(t * 3f))
        for (k in 0 until ChargeFlow.PULSES) {
            val head = ChargeFlow.head(t, k, cycle)
            val sp = ChargeFlow.span(head) ?: continue
            val a = ChargeFlow.alpha(head)
            if (a <= 0.01f) continue
            val ww = w * ChargeFlow.width(head)
            pulse(canvas, pmL, sp, ww, a, pal[k % pal.size])
            pulse(canvas, pmR, sp, ww, a, pal[(k + 1) % pal.size])
        }
        if (hasBolt) {
            val g = ChargeFlow.boltGlow(t, cycle, boltAt)
            fp.shader = null; fp.style = Paint.Style.FILL; fp.color = 0xFFFDE047.toInt(); fp.alpha = (150 + 105 * g).toInt()
            canvas.drawPath(boltPath, fp)
            scenes.neon(canvas, boltPath, pal[0], 1.4f * dens, 0.6f + 0.4f * g)
        }
        val ab = ChargeFlow.absorb(t, cycle)
        if (ab > 0.01f) {                             // % के पीछे धार के समाने की रोशनी
            canvas.save(); canvas.translate(target.x, target.y)
            fp.shader = absorbShader; fp.style = Paint.Style.FILL; fp.alpha = (ab * 110).toInt()
            canvas.drawCircle(0f, 0f, r * 0.42f, fp); fp.shader = null
            canvas.restore()
        }
        adapt((System.nanoTime() - t0) / 1e6f)
    }

    private fun pulse(c: Canvas, pm: PathMeasure?, sp: Pair<Float, Float>, w: Float, a: Float, color: Int) {
        val m = pm ?: return
        val len = m.length
        seg.reset()
        if (!m.getSegment(sp.first * len, sp.second * len, seg, true)) return
        seg.rLineTo(0f, 0f)
        scenes.neon(c, seg, color, w, a)
    }

    /** भारी फ़्रेम = हल्की चमक + 30 fps */
    private fun adapt(ms: Float) {
        avgMs = avgMs * 0.9f + ms * 0.1f
        if (avgMs > 12f) heavyFrames++ else heavyFrames = 0
        if (heavyFrames > 60) { scenes.quality = 0; slowFps = true; heavyFrames = 0; avgMs = 0f }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); resume() }
    override fun onDetachedFromWindow() { pause(); super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) resume() else pause()
    }

    companion object {
        /** दृश्य का आधा आकार (px) - % वाला हिस्सा भी इसी से सरकता है */
        fun radius(w: Float, h: Float) = minOf(w, h) / 2f * 0.92f
    }
}
