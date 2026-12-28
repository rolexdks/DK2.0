package com.dk.assistant.dkai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * 27 दिसंबर 2026 (मालिक: "होम के 10 नए कैरेक्टर - सब पर एक ही साझा कोड से एक ही चलन"):
 * होम के बीच में चुना कैरेक्टर ([HomeAvatars.Avatar.char]). तस्वीर वही असली PNG (res/drawable-nodpi, `inScaled = false`) -
 * न दोबारा बनती, न दबती / खिंचती / कटती, न रंग बदलता. सिर्फ़ canvas पर ऊपर से असर:
 *  - नीचे नरम परछाईं (कैरेक्टर ऊपर तैरे तो छोटी / हल्की)
 *  - पीछे हल्की बैंगनी-नीली चमक (DK बोले तो तेज़)
 *  - धीमा 3D झुकाव (Camera से हल्का rotateY) + [SWAY_DEG] अंश तक दाएँ-बाएँ कोमल झुकाव
 *  - धीरे ऊपर-नीचे तैरना + साँस जैसी बहुत हल्की हलचल
 *  - DK बोले = आवाज़ के ज़ोर के साथ हल्की उछाल ([level])
 *  - छूने पर एक प्यारी छलांग ([hop]), चुनते / बदलते समय धीरे से उभरकर आना
 * फ़ोन पर बोझ कम: एक bitmap, कोई allocation हर frame में नहीं, Choreographer तभी जब view दिखे + स्क्रीन / ऐप चालू
 * ([pause] / [resume], window / visibility बदलना). "कम असर" ([SpiritFx.reduced]) = 30 fps.
 */
class HomeCharacterView(c: Context) : View(c) {
    /** 0..1 - DK की आवाज़ का ज़ोर (बोलते समय) */
    var level: () -> Float = { 0f }
    /** [FluidOrbView.SPEAK] = DK बोल रहा */
    var call: () -> Int = { -1 }
    /** नीचे संदेश वाले डिब्बे की जगह (px) - कैरेक्टर उसके ऊपर */
    var reserveBottom = 0
        set(v) { if (field != v) { field = v; glowR = -1f; shadowW = -1f; invalidate() } }

    /** 28 दिसंबर 2026: Settings › होम कैरेक्टर › आकार (%) - [HomeAvatars.charSize]; 100 = पहले जैसा */
    var sizePct = HomeAvatars.CHAR_DEF
        set(v) { val n = HomeAvatars.clampCharSize(v); if (field != n) { field = n; glowR = -1f; shadowW = -1f; invalidate() } }

    var bitmap: Bitmap? = null; private set
    var shownId: String? = null; private set

    private val dp = resources.displayMetrics.density
    private val img = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cam = Camera()
    private val mx = Matrix()
    private val dst = android.graphics.RectF()
    private var glowR = -1f
    private var shadowW = -1f

    private val t0 = SystemClock.uptimeMillis()
    private var riseAt = -1L
    private var hopAt = -1L
    private var lv = 0f
    private var paused = false
    private var ticking = false
    private var lastFrame = 0L

    /** चुना कैरेक्टर दिखाओ (उसी id पर दोबारा = कुछ नहीं). false = तस्वीर नहीं खुली */
    fun show(a: HomeAvatars.Avatar): Boolean {
        if (a.id == shownId && bitmap != null) return true
        val b = load(context, a) ?: return false
        bitmap = b; shownId = a.id; glowR = -1f; shadowW = -1f
        riseAt = SystemClock.uptimeMillis()          // चुनते समय धीरे से उभरकर
        contentDescription = a.name
        invalidate(); tick()
        return true
    }

    /** छूने पर एक प्यारी छलांग */
    fun hop() { hopAt = SystemClock.uptimeMillis(); tick() }

    fun pause() { paused = true; stop() }
    fun resume() { paused = false; tick() }

    private val frame = Choreographer.FrameCallback { now ->
        ticking = false
        val step = if (SpiritFx.reduced(context)) REDUCED_FRAME_NS else 0L
        if (now - lastFrame >= step) { lastFrame = now; invalidate() }
        tick()
    }

    private fun canRun() = !paused && isAttachedToWindow && isShown && windowVisibility == VISIBLE && bitmap != null

    private fun tick() {
        if (ticking || !canRun()) return
        ticking = true
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun stop() {
        if (ticking) Choreographer.getInstance().removeFrameCallback(frame)
        ticking = false
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); tick() }
    override fun onDetachedFromWindow() { stop(); super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) tick() else stop()               // स्क्रीन बंद / ऐप पीछे = रुका
    }
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) tick() else stop()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { glowR = -1f; shadowW = -1f }

    override fun onDraw(cv: Canvas) {
        val b = bitmap ?: return
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val now = SystemClock.uptimeMillis()
        val t = (now - t0) / 1000f
        val speaking = call() == FluidOrbView.SPEAK
        val target = if (speaking) (try { level() } catch (_: Exception) { 0f }).coerceIn(0f, 1f) else 0f
        lv += (target - lv) * (if (target > lv) 0.35f else 0.10f)

        val rb = reserveFor(h, reserveBottom.toFloat())
        val floor = h - rb - FLOOR_DP * dp
        val s = sizedScale(w, h - rb - (FLOOR_DP + TOP_DP) * dp, b.width.toFloat(), b.height.toFloat(), sizePct)
        val bw = b.width * s; val bh = b.height * s
        val cx = w / 2f

        val rise = riseK(if (riseAt < 0) 1f else (now - riseAt) / RISE_MS)
        val hopY = hopPx(if (hopAt < 0) 1f else (now - hopAt) / HOP_MS, dp)
        val up = floatPx(t, dp) + speakBouncePx(t, lv, dp) + hopY + (1f - rise) * RISE_DP * dp   // + = नीचे
        val lift = (-up / (FLOAT_DP * dp + HOP_DP * dp)).coerceIn(-1f, 1f)                       // ऊपर = परछाईं छोटी

        // ---- पीछे बैंगनी-नीली चमक (बोलते समय तेज़)
        if (glowR < 0f) {
            glowR = maxOf(bw, bh) * 0.62f
            glow.shader = RadialGradient(0f, 0f, glowR, intArrayOf(GLOW_IN, GLOW_MID, 0x00000000),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        }
        glow.alpha = (glowAlpha(speaking, lv, t) * rise).toInt()
        cv.save(); cv.translate(cx, floor - bh * 0.52f + up * 0.4f)
        val gk = 1f + (if (speaking) 0.06f + lv * 0.08f else 0f)
        cv.scale(gk, gk); cv.drawCircle(0f, 0f, glowR, glow); cv.restore()

        // ---- नीचे नरम परछाईं
        if (shadowW < 0f) {
            shadowW = bw * 0.42f
            shadow.shader = RadialGradient(0f, 0f, shadowW, intArrayOf(0x66000000, 0x33000000, 0x00000000),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        }
        val sk = (1f - lift * 0.18f).coerceIn(0.7f, 1.15f)
        shadow.alpha = ((0.85f - lift * 0.25f).coerceIn(0.4f, 1f) * 255 * rise).toInt()
        cv.save(); cv.translate(cx, floor); cv.scale(sk, sk * 0.16f); cv.drawCircle(0f, 0f, shadowW, shadow); cv.restore()

        // ---- कैरेक्टर: झुकाव (2D + हल्का 3D) + साँस + तैरना, पैर के पास से
        val br = breatheK(t)
        val rk = 0.92f + 0.08f * rise
        cv.save()
        cv.translate(cx, floor + up)
        cv.rotate(swayDeg(t))
        cam.save(); cam.rotateY(tiltDeg(t)); cam.getMatrix(mx); cam.restore()
        mx.preTranslate(0f, bh * 0.5f); mx.postTranslate(0f, -bh * 0.5f)    // 3D झुकाव बीच से
        cv.concat(mx)
        cv.scale(rk * (2f - br), rk * br)                                    // साँस: ऊँचाई ज़रा बढ़े, चौड़ाई ज़रा घटे (आयतन वही)
        img.alpha = (255 * rise).toInt()
        dst.set(-bw / 2f, -bh, bw / 2f, 0f)
        cv.drawBitmap(b, null, dst, img)
        cv.restore()
        if (hopAt >= 0 && now - hopAt > HOP_MS) hopAt = -1
        if (riseAt >= 0 && now - riseAt > RISE_MS) riseAt = -1
    }

    companion object {
        /** दाएँ-बाएँ झुकाव (अंश) - मालिक: 3 से 5 */
        const val SWAY_DEG = 4f
        const val SWAY_S = 5.2f
        /** धीमा 3D झुकाव (Camera rotateY, अंश) */
        const val TILT_DEG = 6f
        const val TILT_S = 7.4f
        const val FLOAT_DP = 7f
        const val FLOAT_S = 3.6f
        /** साँस: ऊँचाई में इतना हिस्सा (बहुत हल्का) */
        const val BREATH = 0.012f
        const val BREATH_S = 3.1f
        const val HOP_DP = 26f
        const val HOP_MS = 520f
        const val RISE_DP = 22f
        const val RISE_MS = 650f
        const val SPEAK_DP = 5f
        /** असली पिक्सल से ज़्यादा से ज़्यादा इतना बड़ा (फ़िल्टर चालू, फ़ाइल वही) - "मूल आकार से बहुत बड़ा मत करो" */
        const val MAX_UP = 1.5f
        const val MAX_RESERVE = 0.30f
        /** आकार की पट्टी 100% से ऊपर: असली पिक्सल के ज़्यादा से ज़्यादा 2 गुना (धुंधला न हो) */
        const val MAX_UP_BIG = 2f
        /** बड़ा करने पर चौड़ाई का इतना हिस्सा - 4° झुकाव और 3D मोड़ के लिए किनारे खाली */
        const val ROOM_W = 0.88f
        /** ऊँचाई का इतना हिस्सा - साँस (1.2%) के लिए; छलांग / तैरना ऊपर की [TOP_DP] जगह में */
        const val ROOM_H = 0.97f
        const val FLOOR_DP = 22f
        const val TOP_DP = 34f
        const val REDUCED_FRAME_NS = 33_000_000L
        const val GLOW_IN = 0x8C8B5CF6.toInt()     // बैंगनी
        const val GLOW_MID = 0x403B82F6            // नीला

        private fun wave(t: Float, period: Float) = sin(2.0 * PI * t / period).toFloat()

        /** pure: दाएँ-बाएँ झुकाव, कभी [SWAY_DEG] से ज़्यादा नहीं */
        fun swayDeg(t: Float): Float = SWAY_DEG * wave(t, SWAY_S)
        fun tiltDeg(t: Float): Float = TILT_DEG * wave(t + 1.3f, TILT_S)
        /** pure: ऊपर-नीचे तैरना (px, + = नीचे) */
        fun floatPx(t: Float, dp: Float): Float = FLOAT_DP * dp * wave(t, FLOAT_S)
        /** pure: साँस (1 ± [BREATH]) */
        fun breatheK(t: Float): Float = 1f + BREATH * wave(t, BREATH_S)
        /** pure: छलांग - 0..1 में ऊपर जाकर लौटे (px, ऊपर = -) */
        fun hopPx(p: Float, dp: Float): Float = if (p < 0f || p >= 1f) 0f else -HOP_DP * dp * sin(PI * p).toFloat()
        /** pure: उभरकर आना 0..1 (धीमा होता हुआ) */
        fun riseK(p: Float): Float { val q = p.coerceIn(0f, 1f); return 1f - (1f - q) * (1f - q) * (1f - q) }
        /** pure: DK बोले तो आवाज़ के साथ हल्की उछाल (px, ऊपर = -) */
        fun speakBouncePx(t: Float, lv: Float, dp: Float): Float = -SPEAK_DP * dp * lv * abs(wave(t, 0.42f))
        /** pure: चमक (0..255) - बोलते समय तेज़ */
        fun glowAlpha(speaking: Boolean, lv: Float, t: Float): Float =
            if (speaking) (190f + 65f * lv).coerceAtMost(255f) else 120f + 20f * wave(t, 4.4f)
        /**
         * pure: तस्वीर का पैमाना - जगह में पूरी (कभी न कटे, अनुपात वही = न खिंचे), और असली पिक्सल के [MAX_UP] गुने से
         * बड़ी नहीं. 2D झुकाव / साँस / छलांग के लिए 8% जगह छोड़ी.
         */
        /** छोटे फ़ोन: लाइव बॉक्स की आरक्षित जगह ऊँचाई का 30% से ज़्यादा नहीं - वरना कैरेक्टर बहुत छोटा (चेहरा फिर भी बॉक्स के ऊपर) */
        fun reserveFor(h: Float, reserve: Float): Float = min(reserve.coerceAtLeast(0f), h * MAX_RESERVE)

        fun scaleFor(w: Float, h: Float, bw: Float, bh: Float): Float {
            if (bw <= 0f || bh <= 0f || w <= 0f || h <= 0f) return 1f
            val fit = min(w * 0.86f / bw, h * 0.92f / bh)
            return min(fit, MAX_UP).coerceAtLeast(0.1f)
        }

        /**
         * 28 दिसंबर 2026 (मालिक: "आकार छोटा-बड़ा करने की पट्टी - पात्र का सिर या शरीर न कटे"): [pct] % पर पैमाना.
         * छोटा = [scaleFor] का उतना हिस्सा. बड़ा = तब तक जब तक पूरा कैरेक्टर (झुकाव की जगह सहित) जगह में रहे, और
         * असली पिक्सल के [MAX_UP_BIG] गुने से ज़्यादा कभी नहीं.
         */
        fun sizedScale(w: Float, h: Float, bw: Float, bh: Float, pct: Int): Float {
            val base = scaleFor(w, h, bw, bh)
            if (bw <= 0f || bh <= 0f || w <= 0f || h <= 0f) return base
            val k = HomeAvatars.clampCharSize(pct) / 100f
            if (k <= 1f) return (base * k).coerceAtLeast(0.05f)
            val room = min(w * ROOM_W / bw, h * ROOM_H / bh)
            return maxOf(base, minOf(base * k, room, MAX_UP_BIG))
        }

        /** असली पिक्सल (nodpi, `inScaled = false`), एक बार - हर id की एक ही कॉपी */
        private val mem = HashMap<String, Bitmap>()
        fun load(c: Context, a: HomeAvatars.Avatar): Bitmap? = mem[a.id] ?: try {
            val id = c.resources.getIdentifier(a.res, "drawable", c.packageName)
            if (id == 0) null else BitmapFactory.decodeResource(c.resources, id, BitmapFactory.Options().apply { inScaled = false })
        } catch (e: Throwable) { com.dk.assistant.Quiet.note(e); null }?.also { mem.clear(); mem[a.id] = it }
    }
}
