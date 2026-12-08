package com.dk.assistant.fx

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.SweepGradient
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.RoundedCorner
import android.view.View
import androidx.core.content.ContextCompat
import com.dk.assistant.DKState
import com.dk.assistant.Prefs
import com.dk.assistant.Quiet

/**
 * v3.57 (Part 10): DK सुन/बोल रहा हो तो स्क्रीन के चारों किनारों पर चमक। छूने पर कुछ नहीं होता।
 * v4.x: रंग-बिरंगी चमक - रंग एक के बाद एक किनारों पर घूमते हैं, और चमक ठीक स्क्रीन के किनारे से
 *       चिपककर चलती है - कोनों की गोलाई के साथ-साथ (थोड़ा दूर नहीं)।
 * 7 दिसंबर 2026 (v2, मालिक): 7 रंगों की चलती लकीर - आगे "Start Point" (सिर, सबसे तेज़), पीछे-पीछे "End Point" (पूँछ, धीरे से गायब)।
 *       दोनों घड़ी की दिशा में पूरे घेरे पर - चारों किनारे + गोल कोने, कभी उछाल/reset नहीं। हालत के हिसाब से चाल/रंग/तेज़ी
 *       ([EdgeGlowRules.look]); नया notification / कॉल / गड़बड़ = पूरे घेरे की झलक ([EdgeGlowPulse]), फिर वापस पिछली चमक।
 * चमक की परतें: बाहर चौड़ी हल्की धुंध -> अंदर पतली तेज़ रेखा (ठीक किनारे पर)।
 * बैटरी: DK बंद/चुप = कुछ नहीं बनता; स्क्रीन बंद / view छिपा = frame रुकते हैं; Power saving = कम परतें, ~30 FPS।
 * Shader सिर्फ़ size/रंग-तरीका बदलने पर बनते हैं; हर frame सिर्फ़ matrix घूमती है - frame में कोई नया object नहीं।
 */
class EdgeGlowView(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    private val box = RectF()
    private val m = Matrix()
    private val pt = FloatArray(2)
    private var corner = 0f

    // shaders: पूरा रंगीन घेरा, सुनते समय वाला नीला/सियान घेरा, और दो सफ़ेद चलती पट्टियाँ (8 दिसंबर 2026)
    private var ringShader: SweepGradient? = null
    private var listenShader: SweepGradient? = null
    private var sparkShader: SweepGradient? = null
    private var builtStyle = ""

    // चलती हालत
    private var head = EdgeGlowRules.START_CORNER   // पहली सफ़ेद पट्टी का सिर (घेरे पर 0..1) - दाएँ-ऊपर कोने से शुरू
    private var ringSpin = 0f        // पूरे घेरे का घुमाव (डिग्री)
    private var shown = 0f           // चमक आई कितनी (0..1, नरम आना-जाना)
    private var listenW = 0f         // सुनते समय वाले रंग कितने (नरम बदलाव)
    private var ringW = 0f           // नीचे वाली पूरी-घेरे धुंध
    private var bright = 0f
    private var lastT = 0L
    private var voice = -1f
    private var voiceT = 0L

    // सेटिंग (हर 1.5 s ताज़ा - हर frame SharedPreferences नहीं)
    private var enabledCache = true
    /** 8 दिसंबर 2026: Notification Glow स्विच (Edge Glow से अलग) */
    private var notifCache = true
    private var speedPct = EdgeGlowRules.SPEED_DEF
    private var intenPct = EdgeGlowRules.INTENSITY_DEF
    private var style = EdgeGlowRules.STYLE_RAINBOW
    private var reduced = false
    private var powerSave = false
    private var cacheT = 0L

    private var screenOn = true
    private var winVisible = true
    private var looping = false
    private var seenFail = 0L

    private val onState: () -> Unit = { post { refresh() } }
    private val onPulse: () -> Unit = { post { kick() } }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            screenOn = i?.action != Intent.ACTION_SCREEN_OFF
            if (screenOn) { lastT = 0L; looping = false; kick() }
        }
    }

    /** परतें: चौड़ाई (dp), तेज़ी - बाहर से अंदर. Power saving में सिर्फ़ [LITE] वाली */
    // 8 दिसंबर 2026 (मालिक: "एकदम पतला है, थोड़ा चौड़ा, अच्छा दिखे"): नरम परतें - घेरे की अलग, सफ़ेद पट्टियों की अलग
    private val layers = EdgeGlowRules.RING_LAYERS
    private val sparkLayers = EdgeGlowRules.SPARK_LAYERS

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        DKState.listen(onState)
        EdgeGlowPulse.onFire = onPulse
        seenFail = DKState.failedAt           // पुरानी गड़बड़ पर झलक नहीं
        screenOn = try { context.getSystemService(PowerManager::class.java)?.isInteractive != false } catch (_: Exception) { true }
        try {
            val f = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
            ContextCompat.registerReceiver(context, screen, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (e: Exception) { Quiet.note(e) }
        cacheT = 0L
        refresh()
    }

    override fun onDetachedFromWindow() {
        DKState.unlisten(onState)
        if (EdgeGlowPulse.onFire === onPulse) EdgeGlowPulse.onFire = null
        try { context.unregisterReceiver(screen) } catch (e: Exception) { Quiet.note(e) }
        looping = false
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(v: Int) {
        super.onWindowVisibilityChanged(v)
        winVisible = v == VISIBLE
        if (winVisible) { lastT = 0L; looping = false; kick() }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        corner = screenCorner()
        path.rewind()
        // रेखा ठीक किनारे पर: बीच की पतली तेज़ रेखा पूरी दिखे, इसलिए उसकी आधी मोटाई अंदर
        val inset = 0.9f * dp
        box.set(inset, inset, w - inset, h - inset)
        val r = (corner - inset).coerceAtLeast(0f)
        corner = r
        path.addRoundRect(box, r, r, Path.Direction.CW)
        builtStyle = ""                     // नए नाप पर shader फिर से
        buildShaders()
    }

    /** स्क्रीन के कोने की असली गोलाई (Android 12+); पुराने फ़ोन पर सिस्टम वाला नाप, वो भी न मिले तो सीधा कोना */
    private fun screenCorner(): Float {
        if (Build.VERSION.SDK_INT >= 31) {
            val ins = rootWindowInsets
            if (ins != null) {
                var best = 0
                for (pos in intArrayOf(RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT,
                        RoundedCorner.POSITION_BOTTOM_LEFT, RoundedCorner.POSITION_BOTTOM_RIGHT)) {
                    ins.getRoundedCorner(pos)?.let { if (it.radius > best) best = it.radius }
                }
                if (best > 0) return best.toFloat()
            }
        }
        return try {
            val id = android.content.res.Resources.getSystem().getIdentifier("rounded_corner_radius", "dimen", "android")
            if (id != 0) android.content.res.Resources.getSystem().getDimension(id) else 0f
        } catch (_: Exception) { 0f }
    }

    /** सिर्फ़ size / रंग-तरीका बदलने पर (frame में कभी नहीं) */
    private fun buildShaders() {
        if (width <= 0 || height <= 0 || builtStyle == style) return
        builtStyle = style
        val cx = width / 2f; val cy = height / 2f
        val p = EdgeGlowRules.palette(style)
        ringShader = SweepGradient(cx, cy, EdgeGlowRules.ringColors(p), null)
        listenShader = SweepGradient(cx, cy, EdgeGlowRules.ringColors(EdgeGlowRules.LISTEN), null)
        val (sc, sp) = EdgeGlowRules.sparkStops()
        sparkShader = SweepGradient(cx, cy, sc, sp)
    }

    private fun readPrefs(force: Boolean = false) {
        val now = SystemClock.uptimeMillis()
        if (!force && now - cacheT < 1500) return
        cacheT = now
        val c = context
        enabledCache = Prefs.edgeGlow(c)
        notifCache = Prefs.edgeGlowNotif(c)
        speedPct = Prefs.edgeGlowSpeed(c)
        intenPct = Prefs.edgeGlowIntensity(c)
        style = Prefs.edgeGlowStyle(c)
        reduced = Motion.reduced(c)
        powerSave = try { c.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true } catch (_: Exception) { false }
        if (style != builtStyle) buildShaders()
    }

    private fun refresh() {
        readPrefs()
        // DK की गड़बड़ (जवाब नहीं आया) = छोटी लाल झलक, एक बार
        val f = DKState.failedAt
        if (f != 0L && f != seenFail) { seenFail = f; if (enabledCache && System.currentTimeMillis() - f < 3000) EdgeGlowPulse.error() }
        kick()
    }

    /** कुछ दिखाना है तो frames शुरू (पहले से चल रहे हों तो कुछ नहीं) */
    private fun kick() {
        readPrefs()
        val want = EdgeGlowRules.look(enabledCache, DKState.live, DKState.shownMode()) != EdgeGlowRules.Look.OFF ||
            shown > 0f || (pulseOk() && EdgeGlowPulse.active(SystemClock.uptimeMillis()))
        if (want && !looping) { looping = true; lastT = 0L; invalidate() }
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        readPrefs()
        val now = SystemClock.uptimeMillis()
        val dt = if (lastT == 0L) 0.016f else ((now - lastT) / 1000f).coerceIn(0f, 0.05f)
        lastT = now
        val look = EdgeGlowRules.look(enabledCache, DKState.live, DKState.shownMode())
        val on = look != EdgeGlowRules.Look.OFF
        // 8 दिसंबर 2026 (मालिक): notification / कॉल की झलक Notification Glow स्विच से, गड़बड़ वाली Edge Glow से -
        // पहले यहाँ हर झलक Edge Glow स्विच से बँधी थी (Edge Glow बंद = notification की चमक भी ग़ायब)
        val kind = EdgeGlowPulse.kind
        val allowed = pulseOk(kind)
        val pulse = if (allowed) EdgeGlowPulse.level(now) else 0f
        val pulseLive = allowed && EdgeGlowPulse.active(now)

        // धीरे से आना-जाना (~250ms) + रंगों/धुंध का नरम बदलाव
        shown = if (reduced) (if (on) 1f else 0f) else approach(shown, if (on) 1f else 0f, dt * 4f)
        listenW = if (reduced) (if (look == EdgeGlowRules.Look.LISTENING) 1f else 0f) else approach(listenW, if (look == EdgeGlowRules.Look.LISTENING) 1f else 0f, dt * 3f)
        ringW = approach(ringW, EdgeGlowRules.ringUnder(look), dt * 2f)
        if (look == EdgeGlowRules.Look.SPEAKING && now - voiceT >= 33) {
            voiceT = now
            voice = try { com.dk.assistant.voice.engine.VoiceLevel.level(System.currentTimeMillis()) } catch (_: Exception) { -1f }
        } else if (look != EdgeGlowRules.Look.SPEAKING) voice = -1f
        val target = EdgeGlowRules.brightness(look, DKState.level, voice, now / 1000f, reduced)
        bright = if (reduced) target else bright + (target - bright) * (dt * 10f).coerceAtMost(1f)

        val spark = sparkShader; val ring = ringShader; val listen = listenShader
        val drawTrail = shown > 0.001f && spark != null && ring != null && listen != null
        if (drawTrail || (pulseLive && ring != null)) {
            val user = EdgeGlowRules.intensityFactor(intenPct)
            val cx = width / 2f; val cy = height / 2f
            val yScale = if (width > 0) height / width.toFloat() else 1f
            if (!reduced) {
                head = EdgeGlowRules.advance(head, dt, EdgeGlowRules.lapSeconds(if (on) look else EdgeGlowRules.Look.READY, speedPct))
                ringSpin = (ringSpin + 360f * dt / (if (pulseLive) 1.8f else 6f) * EdgeGlowRules.speedFactor(speedPct)) % 360f
            }
            val errDim = if (kind == EdgeGlowRules.Pulse.ERROR) 1f - 0.65f * pulse else 1f
            if (drawTrail) {
                if (reduced) {
                    // फ़ोन में animation बंद = स्थिर पूरा घेरा (पहले जैसा)
                    m.setRotate(0f, cx, cy); ring!!.setLocalMatrix(m)
                    layersOf(c, ring, shown * EdgeGlowRules.ringLevel(bright) * EdgeGlowRules.userLevel(user) * errDim * EdgeGlowRules.RING_FULL, 1f)
                } else {
                    // 8 दिसंबर 2026 (मालिक): चारों ओर पूरा रंग हमेशा (धीरे घूमता), ऊपर दो सफ़ेद पट्टियाँ - ठीक आमने-सामने
                    // (एक कोने पर, दूसरी उसके सीधे उलटे कोने पर), घड़ी की दिशा में एक-दूसरे के पीछे-पीछे
                    // रंग पूरा: हालत से फीका नहीं ([EdgeGlowRules.RING_MIN]); सफ़ेद पट्टियाँ हमेशा साफ़
                    val a = shown * EdgeGlowRules.ringLevel(bright) * EdgeGlowRules.userLevel(user) * errDim
                    setRing(ring!!, cx, cy); listen!!.setLocalMatrix(m)
                    if (listenW < 0.999f) layersOf(c, ring, a * EdgeGlowRules.RING_FULL * (1f - listenW), 1f)
                    if (listenW > 0.001f) layersOf(c, listen, a * EdgeGlowRules.RING_FULL * listenW, 1f)
                    EdgeGlowRules.perimeterPoint(head, box.left, box.top, box.right, box.bottom, corner, pt)
                    val ang = Math.toDegrees(kotlin.math.atan2(((pt[1] - cy) / yScale).toDouble(), (pt[0] - cx).toDouble())).toFloat()
                    m.setRotate(ang, cx, cy)
                    m.postScale(1f, yScale, cx, cy)
                    spark!!.setLocalMatrix(m)
                    val sparkA = shown * EdgeGlowRules.userLevel(user) * errDim * (0.85f + 0.15f * bright)
                    layersOf(c, spark, (sparkA * (1f + 0.15f * ringW)).coerceAtMost(1f), 1f, sparkLayers)
                }
            }
            if (pulseLive && pulse > 0.001f) {
                if (kind == EdgeGlowRules.Pulse.ERROR) {
                    paint.shader = null; paint.color = EdgeGlowRules.WARN_RED
                    layersOf(c, null, pulse * (0.55f + 0.45f * user), 1f + 0.25f * pulse)
                } else if (ring != null) {
                    // पूरा घेरा जगमगाए - चमक तेज़, थोड़ी चौड़ी, रंग तेज़ी से घूमते
                    setRing(ring, cx, cy)
                    layersOf(c, ring, pulse * (0.6f + 0.4f * user), 1f + 0.35f * pulse)
                }
            }
        }
        // आगे के frames: कुछ चल रहा हो, स्क्रीन चालू और view दिख रहा हो तभी
        val moving = (on && !reduced) || (shown > 0f && shown < 1f) || pulseLive ||
            (!reduced && (kotlin.math.abs(listenW - (if (look == EdgeGlowRules.Look.LISTENING) 1f else 0f)) > 0.001f || kotlin.math.abs(ringW - EdgeGlowRules.ringUnder(look)) > 0.005f))
        if (moving && screenOn && winVisible && isAttachedToWindow) {
            looping = true
            val gap = EdgeGlowRules.frameGapMs(powerSave)
            if (gap > 0) postInvalidateDelayed(gap) else postInvalidateOnAnimation()
        } else looping = false           // स्क्रीन बंद / छिपा / सब स्थिर - चालू होते ही kick()
    }

    private fun pulseOk(kind: EdgeGlowRules.Pulse? = EdgeGlowPulse.kind) = EdgeGlowRules.pulseShown(kind, enabledCache, notifCache)

    private fun setRing(ring: SweepGradient, cx: Float, cy: Float) {
        m.setRotate(ringSpin, cx, cy); m.postScale(1f, if (width > 0) height / width.toFloat() else 1f, cx, cy)
        ring.setLocalMatrix(m)
    }

    /** सारी परतें एक shader (null = paint का रंग) से. a = कुल तेज़ी 0..1, wide = चौड़ाई का गुणा */
    private fun layersOf(c: Canvas, sh: SweepGradient?, a: Float, wide: Float, set: Array<FloatArray> = layers) {
        if (a <= 0.003f) return
        if (sh != null) paint.shader = sh
        for (i in set.indices) {
            if (powerSave && !EdgeGlowRules.liteLayer(i, set.size)) continue
            val l = set[i]
            paint.strokeWidth = l[0] * dp * wide
            paint.alpha = (255 * l[1] * a.coerceIn(0f, 1f) * (if (powerSave && i < 3) 1.4f else 1f)).toInt().coerceIn(0, 255)
            c.drawPath(path, paint)
        }
        paint.shader = null
    }

    private fun approach(v: Float, to: Float, step: Float): Float =
        if (v < to) (v + step).coerceAtMost(to) else (v - step).coerceAtLeast(to)
}
