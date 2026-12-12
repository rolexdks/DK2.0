package com.dk.assistant.typewriter

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * 9 दिसंबर 2026 (मालिक: "तस्वीर जैसा हूबहू + Gboard जैसा Resize"): DK Typewriter Keyboard का पूरा view.
 *
 * - कला [TwArt] से (vector, हर आकार में साफ़), जगहें [TwGeometry] से, ऊपर की इकलौती पट्टी [TwStrip].
 * - दबाना: बटन टाइपबार समेत 35ms में ~5dp नीचे + 0.94 छोटा (ease-out), छोड़ने पर 55ms में spring जैसा वापस (हल्का उछाल), छाया छोटी-गहरी / बड़ी.
 * - Resize: view ऊपर तक लंबा, ऊपर धुँधला (dim) हिस्सा, कीबोर्ड के चारों ओर गोल चौखटा + गोल हैंडल (ऊपर / नीचे / बाएँ /
 *   दाएँ / कोने), बीच से खींचो = पूरा कीबोर्ड खिसकाओ, "Reset" / "Done". खींचते समय हर frame नया [TwGeometry] = live preview.
 * - नीचे navigation bar की जगह [navInset] छोड़ी जाती है (कीबोर्ड नीचे से कटे / दबे नहीं).
 */
@SuppressLint("ViewConstructor")
class TwKeyboardView(context: Context, private val cb: Listener) : View(context), TwArt.Keys {
    interface Listener {
        fun onKey(k: TwKey)
        fun onText(t: String)
        fun onDeleteRepeat()
        fun onCursor(steps: Int)
        fun onSwipeWord(path: String)
        fun onZone(z: TwZone, slot: Int, long: Boolean)
        fun onSpaceLong()
        fun onQuick(item: Quick)
        fun onOneHand(action: Int)
        fun onResizeDone(s: TwSize)
        fun onResizeReset(): TwSize
        fun press(k: TwKey)
    }

    enum class Quick(val title: String) {
        RESIZE("Resize"), NEXT_LANG("अगली भाषा"), THEME("थीम बदलें"), SPLIT("Split कीबोर्ड"), ONE_HAND("एक-हाथ मोड"), UNDO("Undo")
    }

    enum class Center { SUGGEST, GHOST, CONFIRM, UNDO, MESSAGE, OFFER }

    private val dp = resources.displayMetrics.density
    val art = TwArt(TwTheme.preset(TwTheme.PEARL), null, context.assets)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rf = RectF()

    // ---- बाहर से
    var rows: List<List<TwKey>> = TwLayouts.rows(TwLang.EN, TwPage.LETTERS, false)
        set(v) { field = v; geo = null; invalidate() }
    var theme: TwTheme = TwTheme.preset(TwTheme.PEARL)
        set(v) { field = v; art.setTheme(v); geo = null; invalidate() }
    var keyScale = TwGeometry.DEFAULT_KEY_SCALE
        set(v) { field = v; geo = null; invalidate() }
    var split = false
        set(v) { field = v; geo = null; invalidate() }
    var size = TwSize(260f)
        set(v) { field = v; geo = null; requestLayout(); invalidate() }
    var limits = TwSize.Limits(150f, 500f, 0.4f, 200f)
    var oneHand = 0 // 0 बंद, -1 बाएँ, 1 दाएँ
        set(v) { field = v; geo = null; requestLayout(); invalidate() }
    var navInset = 0
        set(v) { if (field != v) { field = v; requestLayout() } }
    var longPressMs = 380L
    var swipeOn = true
    override var shift = 0
        set(v) { field = v; photo?.refreshLabels(this); invalidate() }
    override var capsLabels = true
        set(v) { field = v; photo?.refreshLabels(this) }

    /**
     * 12 दिसंबर 2026 (मालिक: "DK कीबोर्ड 1 = reference फ़ोटो 1:1, हर बटन की अपनी हिलती रॉड"): असली फ़ोटो वाली परतें
     * ([TwPhotoLayers], इस view के ठीक पीछे). null = पुराना vector रूप. यह view तब सिर्फ़ ऊपर की पट्टियों पर आइकन / अक्षर
     * लिखता है और छूना सँभालता है; बटन + रॉड की चाल परतें करती हैं.
     */
    var photo: TwPhotoLayers? = null
        set(v) { field = v; geo = null; requestLayout(); invalidate() }
    val photoOn: Boolean get() = photo != null

    /**
     * 12 दिसंबर 2026 (मालिक: "टाइप करते समय वह सब गायब, उसी पट्टी में जो टाइप करेगा वह अक्षर दिखे"): खाने में कर्सर से पहले का
     * टेक्स्ट (सेवा देती है; password खाने में बिंदु). फ़ोटो रूप में टाइपिंग के समय Tier 1 के बीच यही दिखता है.
     */
    var typedText = ""
        set(v) { if (field != v) { field = v; invalidate() } }
    var langTitle = "English"
    var suggestions: List<String> = emptyList()
        set(v) { field = v; invalidate() }
    var center = Center.SUGGEST
        set(v) { field = v; invalidate() }
    var centerText = ""
        set(v) { field = v; invalidate() }
    var ghostOn = false
        set(v) { field = v; if (v) center = Center.GHOST else if (center == Center.GHOST) center = Center.SUGGEST; invalidate() }
    var ghostLevel = 0f

    /**
     * 9 दिसंबर 2026 (मालिक: "Smart Clipboard + Screenshot"): पट्टी में सुझावों से पहले की चिप - कॉपी किया टेक्स्ट
     * (📋 + serif टेक्स्ट) या स्क्रीनशॉट का छोटा चित्र. नई चिप बाएँ से फिसलकर आती है ([CHIP_IN_MS]).
     */
    class Chip(val id: Long, val text: String, val thumb: Bitmap?, val shot: Boolean)
    var chip: Chip? = null
        set(v) {
            if (v?.id != field?.id) chipAt = SystemClock.uptimeMillis()
            field = v
            invalidate()
        }
    private var chipAt = 0L
    private val chipPath = Path()
    var textTypeface: Typeface? = null
        set(v) { field = v; art.setTypeface(v); invalidate() }

    // ---- 9 दिसंबर 2026 (मालिक: "टाइपिंग के समय सिर्फ़ सब-मिटाओ और भूत, रुकते ही बाकी बटन वापस")
    /** अभी टाइपिंग चल रही (आख़िरी बटन [TYPING_IDLE_MS] के अंदर) */
    var typing = false
        private set
    private var hideFrom = 0f
    private var hideAt = 0L
    // मुख्य Looper वाला Handler: View.postDelayed जुड़ने से पहले रुका रहता है, यह हमेशा चलता है
    private val idleHandler = Handler(Looper.getMainLooper())
    private val idle = Runnable { if (fieldHasText != true) setTyping(false) }

    /**
     * 11 दिसंबर 2026 (मालिक: "टाइप करते समय भाषा / सेटिंग छिपें, खाना खाली होते ही सब वापस"): सेवा बताती है कि खाने में
     * टेक्स्ट है या नहीं. true = पट्टी छोटी ही रहे (रुकने पर भी), false = तुरंत पूरी पट्टी. null = पता नहीं (पहले जैसा: रुकते ही वापस).
     */
    var fieldHasText: Boolean? = null
        set(v) {
            if (field == v) return
            field = v
            when (v) {
                false -> { idleHandler.removeCallbacks(idle); setTyping(false) }
                true -> setTyping(true)
                null -> Unit
            }
        }

    /** बटन दबा = टाइपिंग; [TYPING_IDLE_MS] तक कुछ न दबे = पूरी पट्टी वापस */
    fun noteTyping() {
        setTyping(true)
        idleHandler.removeCallbacks(idle)
        idleHandler.postDelayed(idle, TYPING_IDLE_MS)
    }

    private fun setTyping(on: Boolean) {
        if (typing == on) return
        hideFrom = hideNow()
        hideAt = SystemClock.uptimeMillis()
        typing = on
        invalidate()
    }

    /** पट्टी कितनी छिपी (0 पूरी .. 1 टाइपिंग) - [HIDE_MS] की चाल */
    fun hideNow(): Float {
        val target = if (typing) 1f else 0f
        if (hideAt == 0L) return target
        val u = ((SystemClock.uptimeMillis() - hideAt) / HIDE_MS.toFloat()).coerceIn(0f, 1f)
        if (u >= 1f) return target
        postInvalidateOnAnimation()
        val e = 1f - (1f - u) * (1f - u)
        return hideFrom + (target - hideFrom) * e
    }

    // ---- अंदर
    private var geo: TwGeometry? = null
    private var strip: TwStrip? = null
    /** अभी की पट्टी (टेस्ट / चिप की जगह) */
    fun stripNow(): TwStrip? = strip
    /** कीबोर्ड view में कहाँ (px) */
    val kb = RectF()
    private var downAt = LongArray(0)
    private var upAt = LongArray(0)
    private var upFrom = FloatArray(0)
    private var held = BooleanArray(0)

    // ---------------- माप ----------------

    private fun kbHeightPx(): Float = size.heightDp * dp
    private fun bottomPx(): Float = size.bottomDp * dp

    var resizing = false
        private set
    private var work = size
    private var screenHdp = 800f

    fun setScreen(hDp: Float) { screenHdp = hDp }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val s = if (resizing) work else size
        val h = if (resizing) (screenHdp * TwSize.MAX_H_FRAC * dp + bottomExtraForResize() + navInset).toInt()
        else (s.heightDp * dp + s.bottomDp * dp + navInset).toInt()
        setMeasuredDimension(w, h)
    }

    private fun bottomExtraForResize() = 40f * dp

    /** कीबोर्ड की जगह + geometry (बदलाव पर ही नई) */
    private fun ensure(): TwGeometry {
        val s = if (resizing) work else size
        var wf = s.widthFrac
        var ox = s.offsetX
        if (oneHand != 0 && !resizing) { wf = min(wf, ONE_HAND_FRAC); ox = oneHand.toFloat() }
        val W = width.toFloat()
        val fw = W * wf
        val left = TwSize(s.heightDp, wf, ox, s.bottomDp).leftPx(W)
        val kh = s.heightDp * dp
        val bottom = height - navInset - s.bottomDp * dp - (if (resizing) bottomExtraForResize() / 2f else 0f)
        val top = bottom - kh
        val changed = abs(kb.left - left) > 0.5f || abs(kb.top - top) > 0.5f || abs(kb.width() - fw) > 0.5f || abs(kb.height() - kh) > 0.5f
        kb.set(left, top, left + fw, bottom)
        var g = geo
        if (g == null || changed) {
            g = TwGeometry(fw, kh, dp, rows, keyScale, split, photo = photoOn)
            geo = g
            strip = TwStrip(g.strip, suggest = g.suggest)
            if (downAt.size != g.keys.size) {
                downAt = LongArray(g.keys.size); upAt = LongArray(g.keys.size); upFrom = FloatArray(g.keys.size); held = BooleanArray(g.keys.size)
            }
        }
        if (g !== synced) { synced = g; photo?.sync(this, g) }
        return g
    }

    /** किस geometry पर फ़ोटो परतें आख़िरी बार लगीं */
    private var synced: TwGeometry? = null

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val p = photo ?: return
        p.post { if (photo === p) { synced = null; ensure() } }
    }

    fun geometry(): TwGeometry = ensure()

    // ---------------- दबने की चाल ----------------

    override fun press(i: Int): Float {
        if (i >= downAt.size) return 0f
        val now = SystemClock.uptimeMillis()
        return if (held[i]) {
            val u = ((now - downAt[i]) / DOWN_MS.toFloat()).coerceIn(0f, 1f)
            if (u < 1f) postInvalidateOnAnimation()
            1f - (1f - u) * (1f - u)
        } else {
            if (upAt[i] == 0L) return 0f
            val u = ((now - upAt[i]) / UP_MS.toFloat())
            if (u >= 1f) { upAt[i] = 0L; return 0f }
            postInvalidateOnAnimation()
            // spring: घटता हुआ cos (हल्का ऊपर उछलकर ठहरता है)
            upFrom[i] * (exp(-4.2f * u) * cos(u * PI.toFloat() * 1.35f)) * (1f - u * 0.15f)
        }
    }

    private fun down(i: Int) {
        if (i !in held.indices) return
        held[i] = true
        downAt[i] = SystemClock.uptimeMillis()
        photo?.press(i, true)
        invalidate()
    }

    private fun up(i: Int) {
        if (i !in held.indices || !held[i]) return
        upFrom[i] = press(i).coerceAtLeast(0.35f)
        held[i] = false
        upAt[i] = SystemClock.uptimeMillis()
        photo?.press(i, false)
        invalidate()
    }

    /** भूत: बिना छुए यह बटन दबाओ-छोड़ो (आवाज़ सेवा देती है). true = बटन मिला */
    fun ghostTap(ch: String): Boolean {
        val g = ensure()
        val target = ch.lowercase()
        val i = g.keys.indexOfFirst {
            (it.key.letter && it.key.text.lowercase() == target) || (it.key.kind == TwKind.SPACE && ch == " ") || (it.key.kind == TwKind.ENTER && ch == "\n")
        }
        if (i < 0) return false
        down(i)
        postDelayed({ up(i) }, GHOST_HOLD_MS)
        return true
    }

    // ---------------- चित्र ----------------

    override fun onDraw(c: Canvas) {
        val g = ensure()
        val t = theme
        if (resizing) {
            paint.color = 0x99000000.toInt()
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        }
        // नीचे navigation bar वाली जगह ढाँचे के रंग से (कीबोर्ड ज़मीन से जुड़ा दिखे)
        if (navInset > 0 && !resizing && size.bottomDp <= 0f && oneHand == 0) {
            paint.color = photo?.baseColor ?: t.body2
            c.drawRect(kb.left, height - navInset - g.corner, kb.right, height.toFloat(), paint)
        }
        c.save()
        c.translate(kb.left, kb.top)
        // 12 दिसंबर 2026 (मालिक: "खाली / Done = तुरंत पूरी पट्टी वापस"): फ़ोटो रूप में खाना खाली = कभी छिपी नहीं
        val hd = if (photoOn && typedText.isEmpty() && !ghostOn) 0f else hideNow()
        val cw = chipWidth(g)
        if (strip?.hide != hd || strip?.rect != g.strip || (strip?.chip?.w ?: 0f) != cw || strip?.flat != photoOn) strip = TwStrip(g.strip, hd, cw, g.suggest, photoOn)
        if (photoOn) drawPhotoStrip(c, g)
        else {
            art.draw(c, g, this)
            drawStrip(c, g)
        }
        alts?.let { drawAlts(c, g, it) }
        if (quickOpen) drawQuick(c, g)
        c.restore()
        if (oneHand != 0 && !resizing) drawOneHand(c)
        if (resizing) drawResize(c)
    }

    private fun drawStrip(c: Canvas, g: TwGeometry) {
        val s = strip ?: return
        val t = theme
        val ink = t.stripInk
        val cy = s.rect.cy
        val ic = s.icon * 0.3f
        val show = 1f - s.hide
        if (show > 0.04f) {
            // टाइपिंग में ⌨ / भाषा / ⚙ धीरे-धीरे गायब (चौड़ाई + रंग दोनों)
            c.save()
            c.clipRect(s.rect.l, s.rect.t, s.language.r, s.rect.b)
            art.keyboardIcon(c, s.keyboard.cx, cy, ic * show, fade(t.accent, show))
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            paint.color = fade(ink, show)
            paint.textAlign = Paint.Align.LEFT
            paint.textSize = s.icon * 0.36f
            val maxW = s.icon * 2.5f - s.icon * 0.55f
            var title = langTitle
            while (title.length > 2 && paint.measureText(title) > maxW) title = title.dropLast(1)
            val tw = paint.measureText(title)
            c.drawText(title, s.language.l + s.icon * 0.05f, cy - (paint.descent() + paint.ascent()) / 2f, paint)
            art.caret(c, s.language.l + s.icon * 0.05f + tw + s.icon * 0.2f, cy, s.icon * 0.09f, fade(ink, show))
            c.restore()
            paint.textAlign = Paint.Align.CENTER
            // फोटो: "English ▾" के बाद पतली खड़ी रेखा
            paint.color = fade((ink and 0xFFFFFF) or 0x40000000, show)
            c.drawRect(s.center.l, s.rect.t + s.rect.h * 0.25f, s.center.l + max(1f, dp * 0.8f), s.rect.b - s.rect.h * 0.25f, paint)
        }
        // बीच
        val ce = s.center
        when (center) {
            // 9 दिसंबर 2026 (मालिक): लहर आम समय में बिल्कुल नहीं - सिर्फ़ भूत (आवाज़ से टाइपिंग) चालू होने पर
            Center.SUGGEST -> if (suggestions.isNotEmpty() || s.chip != null) {
                chip?.let { drawChip(c, s, it) }
                paint.textSize = s.icon * 0.4f
                val isPhone = rows.any { r -> r.any { k -> k.out.contains("1") || k.out.contains("ABC") } }
                for (i in 0 until 3) {
                    val r = s.slot(i)
                    if (isPhone) {
                        // फोटो 2: टिकट/स्टाम्प जैसा बॉडर्र वाले डिब्बे
                        rf.set(r.l + dp * 2, r.t + dp * 2, r.r - dp * 2, r.b - dp * 2)
                        paint.color = 0x22000000
                        c.drawRoundRect(rf, dp * 4, dp * 4, paint)
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = max(1f, dp * 1.2f)
                        paint.color = (ink and 0xFFFFFF) or 0x66000000
                        c.drawRoundRect(rf, dp * 4, dp * 4, paint)
                        paint.style = Paint.Style.FILL
                    } else if (i > 0) {
                        paint.color = (ink and 0xFFFFFF) or 0x33000000
                        c.drawRect(r.l, r.t + r.h * 0.25f, r.l + max(1f, dp * 0.8f), r.b - r.h * 0.25f, paint)
                    }
                    val w = suggestions.getOrNull(i) ?: continue
                    paint.color = ink
                    paint.typeface = Typeface.create(if (isPhone) Typeface.MONOSPACE else Typeface.SANS_SERIF, if (i == 1 || isPhone) Typeface.BOLD else Typeface.NORMAL)
                    c.drawText(ellipsize(w, r.w * 0.92f), r.cx, cy - (paint.descent() + paint.ascent()) / 2f, paint)
                }
            }
            Center.GHOST -> {
                // लहर हमेशा तस्वीर वाली जगह (बीच में), बोलते समय आवाज़ के साथ चलती. बोला हुआ अक्षर-अक्षर खाने में टाइप होता है.
                val ph = (SystemClock.uptimeMillis() % 100000L) / 140f
                art.squiggle(c, ce.cx, cy, min(ce.w * 0.55f, s.icon * 4f), s.icon * 0.6f, ink, ph, ghostLevel)
                postInvalidateOnAnimation()
            }
            Center.CONFIRM, Center.UNDO, Center.MESSAGE, Center.OFFER -> {
                paint.color = ink
                paint.textSize = s.icon * 0.34f
                paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                c.drawText(ellipsize(centerText, ce.w * 0.95f), ce.cx, cy - (paint.descent() + paint.ascent()) / 2f, paint)
            }
        }
        art.selectAllDeleteIcon(c, s.clear.cx, cy, ic * 0.95f, ink)
        if (show > 0.04f) art.gearIcon(c, s.settings.cx, cy, ic * 1.05f * show, fade(ink, show))
        if (ghostOn) {
            paint.color = (t.accent and 0xFFFFFF) or 0x33000000
            c.drawCircle(s.ghost.cx, cy, s.icon * 0.42f, paint)
        }
        art.ghostIcon(c, s.ghost.cx, cy, ic * 1.05f, if (ghostOn) t.accent else ink, ghostOn)
    }

    // ---------------- फ़ोटो रूप: ऊपर की दो पट्टियों पर असली PNG आइकन + अक्षर ----------------

    private val noScale = BitmapFactory.Options().apply { inScaled = false }
    private val photoIcons = HashMap<Int, Bitmap?>()
    private fun pic(id: Int): Bitmap? = photoIcons.getOrPut(id) { runCatching { BitmapFactory.decodeResource(resources, id, noScale) }.getOrNull() }
    private val picPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val picDst = RectF()
    private val picTints = HashMap<Int, PorterDuffColorFilter>()

    /** PNG आइकन [h] ऊँचाई (या [maxW] चौड़ाई) में, बीच ([cx], [cy]) पर. [tint] = null -> PNG का अपना रंग */
    private fun drawPic(c: Canvas, id: Int, cx: Float, cy: Float, h: Float, alpha: Float, tint: Int? = null, maxW: Float = Float.MAX_VALUE, sx: Float = 1f, sy: Float = 1f) {
        if (alpha <= 0.02f || h <= 0f) return
        val b = pic(id) ?: return
        var hh = h
        var ww = h * b.width / b.height
        if (ww > maxW) { ww = maxW; hh = ww * b.height / b.width }
        ww *= sx; hh *= sy
        picDst.set(cx - ww / 2f, cy - hh / 2f, cx + ww / 2f, cy + hh / 2f)
        picPaint.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
        picPaint.colorFilter = tint?.let { t -> picTints.getOrPut(t) { PorterDuffColorFilter(t, PorterDuff.Mode.SRC_IN) } }
        c.drawBitmap(b, null, picDst, picPaint)
    }

    /**
     * 12 दिसंबर 2026 (मालिक: "सिर्फ़ एक flat पट्टी ~46dp"): बाएँ ic_kb1_theme + "English ▾" | बीच "DKAI" + ic_squiggle_line |
     * दाएँ सब-मिटाओ, ⚙ (मालिक: ये दोनों हटाने नहीं), ic_kb1_ghost, ic_kb1_dk (DK ऐप खोलो).
     * टाइपिंग (खाने में टेक्स्ट): ⌨ / भाषा / "DKAI ~" धीरे-धीरे गायब, बीच में सुझाव (टाइप किया शब्द भी) पतली रेखाओं के बीच.
     * खाना खाली = तुरंत पहले जैसी पट्टी. भूत (आवाज़) चालू = बीच में उछलती लहर + बोला हुआ.
     */
    private fun drawPhotoStrip(c: Canvas, @Suppress("UNUSED_PARAMETER") g: TwGeometry) {
        val s = strip ?: return
        val ink = TwPhotoKeyView.INK
        val r1 = s.rect
        val cy = r1.cy
        val ih = r1.h * 0.5f
        val show = 1f - s.hide
        val sans = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        if (show > 0.04f) {
            c.save()
            c.clipRect(r1.l, r1.t, s.language.r, r1.b)
            drawPic(c, com.dk.assistant.R.drawable.ic_kb1_theme, s.keyboard.cx, cy, ih * 0.62f, show, maxW = s.keyboard.w * 0.78f)
            paint.typeface = sans
            paint.color = fade(ink, show)
            paint.textAlign = Paint.Align.LEFT
            paint.textSize = r1.h * 0.32f
            var title = "$langTitle ▾"
            val maxW = s.language.w - r1.h * 0.1f
            while (title.length > 3 && paint.measureText(title) > maxW) title = title.dropLast(3) + " ▾"
            c.drawText(title, s.language.l + r1.h * 0.06f, cy - (paint.descent() + paint.ascent()) / 2f, paint)
            c.restore()
            paint.textAlign = Paint.Align.CENTER
        }
        val ce = s.center
        when (center) {
            Center.GHOST -> {
                // भूत (आवाज़ से टाइपिंग): लहर आवाज़ के साथ उछलती, बोला हुआ उसके बगल में
                val ph = (SystemClock.uptimeMillis() % 100000L) / 140f
                val wob = 1f + 0.35f * ghostLevel.coerceIn(0f, 1f) * kotlin.math.sin(ph)
                drawPic(c, com.dk.assistant.R.drawable.ic_squiggle_line, ce.cx, cy, r1.h * 0.5f, 1f, maxW = ce.w * 0.5f, sy = wob)
                postInvalidateOnAnimation()
            }
            Center.SUGGEST -> {
                if (show > 0.02f) drawBrand(c, ce, cy, r1.h, show)
                if (show < 0.98f) {
                    chip?.let { drawChip(c, s, it) }
                    val a = 1f - show
                    paint.textSize = r1.h * 0.36f
                    val list = suggestions.ifEmpty { typedWord().takeIf { it.isNotEmpty() }?.let { listOf("", it, "") } ?: emptyList() }
                    for (i in 0 until 3) {
                        val r = s.slot(i)
                        if (i > 0 && list.isNotEmpty()) {
                            paint.color = fade((ink and 0xFFFFFF) or 0x38000000, a)
                            c.drawRect(r.l, r.t + r.h * 0.26f, r.l + max(1f, dp * 0.7f), r.b - r.h * 0.26f, paint)
                        }
                        val w = list.getOrNull(i)?.takeIf { it.isNotEmpty() } ?: continue
                        paint.color = fade(ink, a)
                        paint.typeface = Typeface.create(Typeface.SANS_SERIF, if (i == 1) Typeface.BOLD else Typeface.NORMAL)
                        c.drawText(ellipsize(w, r.w * 0.9f), r.cx, cy - (paint.descent() + paint.ascent()) / 2f, paint)
                    }
                }
            }
            else -> {
                paint.color = ink
                paint.textSize = r1.h * 0.32f
                paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                c.drawText(ellipsize(centerText, ce.w * 0.95f), ce.cx, cy - (paint.descent() + paint.ascent()) / 2f, paint)
            }
        }
        // दाएँ: सब-मिटाओ | ⚙ | भूत | DK - चारों हमेशा
        drawPic(c, com.dk.assistant.R.drawable.ic_kb1_clear_all, s.clear.cx, cy, ih * 0.56f, 1f, ink, maxW = s.clear.w * 0.6f)
        drawPic(c, com.dk.assistant.R.drawable.ic_kb1_settings, s.settings.cx, cy, ih * 0.74f, 1f, ink, maxW = s.settings.w * 0.66f)
        if (ghostOn) {
            paint.color = (theme.accent and 0xFFFFFF) or 0x33000000
            c.drawCircle(s.ghost.cx, cy, r1.h * 0.36f, paint)
        }
        drawPic(c, com.dk.assistant.R.drawable.ic_kb1_ghost, s.ghost.cx, cy, ih * 0.8f, 1f, if (ghostOn) theme.accent else ink)
        drawPic(c, com.dk.assistant.R.drawable.ic_kb1_dk, s.dk.cx, cy, ih * 0.78f, 1f, ink, maxW = s.dk.w * 0.7f)
    }

    /** "DKAI" (serif, गाढ़ा) के ठीक बाद हाथ की लहर - पूरा जोड़ा बीच में */
    private fun drawBrand(c: Canvas, ce: TwRect, cy: Float, h: Float, alpha: Float) {
        paint.typeface = textTypeface?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)
        paint.textSize = h * 0.36f
        paint.textAlign = Paint.Align.LEFT
        val label = BRAND
        val tw = paint.measureText(label)
        val b = pic(com.dk.assistant.R.drawable.ic_squiggle_line)
        var sh = h * 0.46f
        var sw = if (b != null) sh * b.width / b.height else 0f
        val gap = h * 0.12f
        val room = ce.w * 0.92f - tw - gap
        if (sw > room && sw > 0f) { sh *= (room / sw).coerceAtLeast(0f); sw = room.coerceAtLeast(0f) }
        val total = tw + gap + sw
        val x0 = ce.cx - total / 2f
        paint.color = fade(TwPhotoKeyView.INK, alpha)
        c.drawText(label, x0, cy - (paint.descent() + paint.ascent()) / 2f, paint)
        paint.textAlign = Paint.Align.CENTER
        if (sw > 1f) drawPic(c, com.dk.assistant.R.drawable.ic_squiggle_line, x0 + tw + gap + sw / 2f, cy, sh, alpha, maxW = sw)
    }

    /** कर्सर के ठीक पहले वाला शब्द ([typedText] का आख़िरी हिस्सा) */
    private fun typedWord(): String = typedText.trimEnd().substringAfterLast(' ').takeLast(24)

    /** चिप की चौड़ाई (0 = नहीं): चित्र = छोटा चौकोर, टेक्स्ट = नाप के हिसाब से (बीच के आधे से ज़्यादा नहीं) */
    private fun chipWidth(g: TwGeometry): Float {
        val ch = chip ?: return 0f
        if (center != Center.SUGGEST) return 0f
        val h = g.strip.h
        if (ch.thumb != null) return h * 1.7f
        paint.typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        paint.textSize = h * 0.32f
        return (paint.measureText(ch.text.take(24)) + h * 1.0f).coerceIn(h * 1.8f, h * 4.2f)
    }

    /** टाइपराइटर जैसी चिप: क्रीम भराव, चाँदी (क्रोम) किनारा, 📋 आइकन + serif टेक्स्ट, या स्क्रीनशॉट चित्र */
    private fun drawChip(c: Canvas, s: TwStrip, ch: Chip) {
        val r0 = s.chip ?: return
        val t = theme
        val u = ((SystemClock.uptimeMillis() - chipAt) / CHIP_IN_MS.toFloat()).coerceIn(0f, 1f)
        if (u < 1f) postInvalidateOnAnimation()
        val e = 1f - (1f - u) * (1f - u) * (1f - u)
        val area = s.chipArea
        val dx = -(r0.r - area.l) * (1f - e)
        val padY = r0.h * 0.16f
        val l = r0.l + r0.h * 0.08f + dx; val r = r0.r - r0.h * 0.12f + dx
        val tp = r0.t + padY; val b = r0.b - padY
        val rad = (b - tp) * 0.32f
        c.save()
        c.clipRect(area.l, area.t, area.r, area.b)
        // छाया
        paint.shader = null
        paint.color = 0x30000000
        c.drawRoundRect(l, tp + dp * 1.2f, r, b + dp * 1.2f, rad, rad, paint)
        // क्रोम किनारा (छाया का हल्का alpha आगे न जाए)
        paint.color = 0xFF000000.toInt()
        paint.shader = LinearGradient(0f, tp, 0f, b, intArrayOf(0xFFFFFFFF.toInt(), 0xFFB9B9B6.toInt(), 0xFF6E6E6B.toInt(), 0xFFDADAD7.toInt()),
            floatArrayOf(0f, 0.4f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(l, tp, r, b, rad, rad, paint)
        paint.shader = null
        val bw = max(1.5f, dp * 1.6f)
        val x0 = l + bw; val y0 = tp + bw; val x1 = r - bw; val y1 = b - bw
        if (ch.thumb != null) {
            chipPath.reset()
            chipPath.addRoundRect(RectF(x0, y0, x1, y1), rad * 0.8f, rad * 0.8f, Path.Direction.CW)
            c.save()
            c.clipPath(chipPath)
            val bm = ch.thumb
            // बीच से भरो (crop)
            val sc = max((x1 - x0) / bm.width, (y1 - y0) / bm.height)
            val w = bm.width * sc; val h = bm.height * sc
            c.drawBitmap(bm, null, RectF((x0 + x1 - w) / 2f, (y0 + y1 - h) / 2f, (x0 + x1 + w) / 2f, (y0 + y1 + h) / 2f), paint)
            c.restore()
        } else {
            paint.shader = LinearGradient(0f, y0, 0f, y1, intArrayOf(TwTheme.mix(t.strip, 0xFFFFFFFF.toInt(), 0.7f), TwTheme.mix(t.strip, 0xFF000000.toInt(), 0.04f)),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
            c.drawRoundRect(x0, y0, x1, y1, rad * 0.8f, rad * 0.8f, paint)
            paint.shader = null
            val ih = y1 - y0
            val iconX = x0 + ih * 0.5f
            art.clipIcon(c, iconX, (y0 + y1) / 2f + ih * 0.03f, ih * 0.3f, t.stripInk)
            paint.color = t.stripInk
            paint.typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
            paint.textSize = area.h * 0.32f
            paint.textAlign = Paint.Align.LEFT
            val tx = iconX + ih * 0.42f
            c.drawText(ellipsize(ch.text.replace('\n', ' '), x1 - tx - ih * 0.25f), tx, (y0 + y1) / 2f - (paint.descent() + paint.ascent()) / 2f, paint)
            paint.textAlign = Paint.Align.CENTER
        }
        c.restore()
    }

    private fun ellipsize(t: String, w: Float): String {
        if (paint.measureText(t) <= w) return t
        var s = t
        while (s.length > 1 && paint.measureText("$s…") > w) s = s.dropLast(1)
        return "$s…"
    }

    private fun fade(c: Int, a: Float): Int = (((c ushr 24) * a.coerceIn(0f, 1f)).toInt() shl 24) or (c and 0xFFFFFF)

    // ---- लंबा दबाना: दूसरे अक्षर
    private class Alts(val keyIndex: Int, val items: List<String>, val rect: RectF, var sel: Int)
    private var alts: Alts? = null

    private fun openAlts(i: Int) {
        val g = ensure()
        val k = g.keys[i]
        val items = k.key.alts.map { if (k.key.letter && shift > 0) it.uppercase() else it }
        if (items.isEmpty()) return
        val cell = max(g.capD * 1.05f, 36f * dp)
        val perRow = max(1, min(items.size, ((g.w * 0.95f) / cell).toInt()))
        val rowsN = (items.size + perRow - 1) / perRow
        val w = cell * min(items.size, perRow)
        val h = cell * rowsN
        var l = k.cap.cx - w / 2f
        l = l.coerceIn(g.w * 0.02f, g.w * 0.98f - w)
        val top = max(0f, k.cap.t - h - g.capD * 0.15f)
        alts = Alts(i, items, RectF(l, top, l + w, top + h), 0)
        invalidate()
    }

    private fun altAt(a: Alts, x: Float, y: Float): Int {
        val cols = min(a.items.size, max(1, (a.rect.width() / cellW(a)).toInt()))
        val cw = a.rect.width() / cols
        val rowsN = (a.items.size + cols - 1) / cols
        val ch = a.rect.height() / rowsN
        val col = ((x - a.rect.left) / cw).toInt().coerceIn(0, cols - 1)
        val row = ((y - a.rect.top) / ch).toInt().coerceIn(0, rowsN - 1)
        return (row * cols + col).coerceIn(0, a.items.size - 1)
    }

    private fun cellW(a: Alts): Float {
        val g = ensure()
        return max(g.capD * 1.05f, 36f * dp).coerceAtMost(a.rect.width())
    }

    private fun drawAlts(c: Canvas, g: TwGeometry, a: Alts) {
        val t = theme
        val r = a.rect
        paint.color = 0x55000000
        c.drawRoundRect(r.left + dp, r.top + dp * 3, r.right + dp, r.bottom + dp * 3, dp * 14, dp * 14, paint)
        paint.color = TwTheme.mix(t.strip, 0xFFFFFFFF.toInt(), 0.4f)
        c.drawRoundRect(r, dp * 14, dp * 14, paint)
        val cols = min(a.items.size, max(1, (r.width() / cellW(a)).toInt()))
        val cw = r.width() / cols
        val rowsN = (a.items.size + cols - 1) / cols
        val ch = r.height() / rowsN
        paint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        paint.textSize = min(cw, ch) * 0.5f
        a.items.forEachIndexed { i, s ->
            val cx = r.left + cw * (i % cols + 0.5f)
            val cy = r.top + ch * (i / cols + 0.5f)
            if (i == a.sel) { paint.color = t.accent; c.drawCircle(cx, cy, min(cw, ch) * 0.42f, paint) }
            paint.color = if (i == a.sel) 0xFFFFFFFF.toInt() else t.stripInk
            c.drawText(s, cx, cy - (paint.descent() + paint.ascent()) / 2f, paint)
        }
    }

    // ---- ⚙ लंबा दबाना: छोटा मेन्यू
    var quickOpen = false
        private set
    private val quickRect = RectF()

    fun openQuick() {
        val g = ensure()
        val w = min(g.w * 0.62f, 240f * dp)
        val rowH = max(34f * dp, (g.h - g.strip.b) / (Quick.values().size + 0.6f)).coerceAtMost(46f * dp)
        val h = rowH * Quick.values().size + dp * 8
        val l = g.strip.r - w
        val top = g.strip.b + dp * 4
        quickRect.set(l, top, l + w, min(g.h - dp * 4, top + h))
        quickOpen = true
        invalidate()
    }

    fun closeQuick() { quickOpen = false; invalidate() }

    private fun drawQuick(c: Canvas, g: TwGeometry) {
        val t = theme
        val r = quickRect
        paint.color = 0x33000000
        c.drawRect(0f, g.strip.b, g.w, g.h, paint)
        paint.color = 0x66000000
        c.drawRoundRect(r.left + dp, r.top + dp * 3, r.right + dp, r.bottom + dp * 3, dp * 16, dp * 16, paint)
        paint.color = TwTheme.mix(t.strip, 0xFFFFFFFF.toInt(), 0.35f)
        c.drawRoundRect(r, dp * 16, dp * 16, paint)
        val items = Quick.values()
        val rowH = (r.height() - dp * 8) / items.size
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        paint.textSize = min(rowH * 0.4f, 16f * dp)
        paint.textAlign = Paint.Align.LEFT
        items.forEachIndexed { i, q ->
            val y = r.top + dp * 4 + rowH * (i + 0.5f)
            if (i > 0) { paint.color = 0x1A000000; c.drawRect(r.left + dp * 14, y - rowH / 2f, r.right - dp * 14, y - rowH / 2f + max(1f, dp * 0.7f), paint) }
            paint.color = t.stripInk
            val label = when (q) {
                Quick.SPLIT -> q.title + if (split) "  ✓" else ""
                Quick.ONE_HAND -> q.title + if (oneHand != 0) "  ✓" else ""
                else -> q.title
            }
            c.drawText(label, r.left + dp * 18, y - (paint.descent() + paint.ascent()) / 2f, paint)
        }
        paint.textAlign = Paint.Align.CENTER
    }

    // ---- एक-हाथ: खाली तरफ़ दो गोल बटन (तरफ़ बदलो / पूरा करो)
    private val ohSwap = RectF()
    private val ohFull = RectF()

    private fun drawOneHand(c: Canvas) {
        val free = if (oneHand > 0) RectF(0f, kb.top, kb.left, kb.bottom) else RectF(kb.right, kb.top, width.toFloat(), kb.bottom)
        if (free.width() < 24f * dp) return
        val r = min(free.width() * 0.36f, 22f * dp)
        val cx = free.centerX()
        ohSwap.set(cx - r, free.centerY() - r * 2.6f, cx + r, free.centerY() - r * 0.6f)
        ohFull.set(cx - r, free.centerY() + r * 0.6f, cx + r, free.centerY() + r * 2.6f)
        paint.color = TwTheme.mix(theme.body, 0xFF000000.toInt(), 0.06f)
        c.drawRect(free, paint)
        for ((i, rr) in listOf(ohSwap, ohFull).withIndex()) {
            paint.color = theme.strip
            c.drawCircle(rr.centerX(), rr.centerY(), r, paint)
            paint.color = theme.stripInk
            paint.textSize = r * 0.9f
            paint.typeface = Typeface.DEFAULT_BOLD
            c.drawText(if (i == 0) (if (oneHand > 0) "‹" else "›") else "⤢", rr.centerX(), rr.centerY() - (paint.descent() + paint.ascent()) / 2f, paint)
        }
    }

    // ---------------- Resize ----------------

    private enum class Handle { NONE, TOP, BOTTOM, LEFT, RIGHT, TL, TR, BL, BR, MOVE, RESET, DONE }
    private var handle = Handle.NONE
    private var hx = 0f
    private var hy = 0f
    private var startSize = size
    private var startKb = RectF()
    private val resetBtn = RectF()
    private val doneBtn = RectF()

    fun startResize() {
        closeQuick()
        alts = null
        work = size
        resizing = true
        geo = null
        requestLayout()
        invalidate()
    }

    fun stopResize(save: Boolean) {
        if (!resizing) return
        resizing = false
        if (save) { size = work; cb.onResizeDone(work) }
        geo = null
        requestLayout()
        invalidate()
    }

    private fun drawResize(c: Canvas) {
        val t = theme
        val pad = 6f * dp
        val fr = RectF(kb.left + pad * 0.5f, kb.top - pad, kb.right - pad * 0.5f, kb.bottom + pad)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f * dp
        paint.color = 0xFFFFFFFF.toInt()
        c.drawRoundRect(fr, 18f * dp, 18f * dp, paint)
        paint.style = Paint.Style.FILL
        val hr = 9f * dp
        handles(fr).forEach { (_, x, y) ->
            paint.color = 0x55000000
            c.drawCircle(x, y + dp, hr + dp, paint)
            paint.color = 0xFFFFFFFF.toInt()
            c.drawCircle(x, y, hr, paint)
            paint.color = t.accent
            c.drawCircle(x, y, hr * 0.55f, paint)
        }
        // ऊपर: संकेत + Reset / Done
        val bw = 104f * dp
        val bh = 40f * dp
        val by = max(bh * 0.6f, fr.top - bh - 22f * dp)
        resetBtn.set(width / 2f - bw - 8 * dp, by, width / 2f - 8 * dp, by + bh)
        doneBtn.set(width / 2f + 8 * dp, by, width / 2f + bw + 8 * dp, by + bh)
        paint.textSize = 15f * dp
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        paint.color = 0xFFFFFFFF.toInt()
        c.drawRoundRect(resetBtn, bh / 2f, bh / 2f, paint)
        paint.color = t.accent
        c.drawRoundRect(doneBtn, bh / 2f, bh / 2f, paint)
        paint.color = 0xFF1B1B1B.toInt()
        c.drawText("Reset", resetBtn.centerX(), resetBtn.centerY() - (paint.descent() + paint.ascent()) / 2f, paint)
        paint.color = 0xFFFFFFFF.toInt()
        c.drawText("Done", doneBtn.centerX(), doneBtn.centerY() - (paint.descent() + paint.ascent()) / 2f, paint)
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 13f * dp
        val info = "हैंडल खींचें = आकार • बीच से खींचें = जगह   (${work.heightDp.toInt()}dp x ${(work.widthFrac * 100).toInt()}%)"
        if (by - 26 * dp > 0) c.drawText(ellipsize(info, width * 0.94f), width / 2f, by - 12 * dp, paint)
        else c.drawText(ellipsize(info, width * 0.94f), width / 2f, by + bh + 16 * dp, paint)
    }

    private fun handles(fr: RectF): List<Triple<Handle, Float, Float>> = listOf(
        Triple(Handle.TOP, fr.centerX(), fr.top), Triple(Handle.BOTTOM, fr.centerX(), fr.bottom),
        Triple(Handle.LEFT, fr.left, fr.centerY()), Triple(Handle.RIGHT, fr.right, fr.centerY()),
        Triple(Handle.TL, fr.left, fr.top), Triple(Handle.TR, fr.right, fr.top), Triple(Handle.BL, fr.left, fr.bottom), Triple(Handle.BR, fr.right, fr.bottom),
    )

    private fun resizeTouch(e: MotionEvent): Boolean {
        val x = e.x
        val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val pad = 6f * dp
                val fr = RectF(kb.left + pad * 0.5f, kb.top - pad, kb.right - pad * 0.5f, kb.bottom + pad)
                val grab = 26f * dp
                handle = when {
                    resetBtn.contains(x, y) -> Handle.RESET
                    doneBtn.contains(x, y) -> Handle.DONE
                    else -> handles(fr).filter { hypot(it.second - x, it.third - y) < grab }.minByOrNull { hypot(it.second - x, it.third - y) }?.first
                        ?: if (fr.contains(x, y)) Handle.MOVE else Handle.NONE
                }
                hx = x; hy = y
                startSize = work
                startKb.set(kb)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = (x - hx) / dp
                val dy = (y - hy) / dp
                val W = width / dp
                val s0 = startSize
                var hgt = s0.heightDp
                var bottom = s0.bottomDp
                var l = startKb.left / dp
                var r = startKb.right / dp
                when (handle) {
                    Handle.TOP -> hgt -= dy
                    Handle.BOTTOM -> { hgt += dy; bottom -= dy }
                    Handle.LEFT -> l += dx
                    Handle.RIGHT -> r += dx
                    Handle.TL -> { hgt -= dy; l += dx }
                    Handle.TR -> { hgt -= dy; r += dx }
                    Handle.BL -> { hgt += dy; bottom -= dy; l += dx }
                    Handle.BR -> { hgt += dy; bottom -= dy; r += dx }
                    Handle.MOVE -> { l += dx; r += dx; bottom -= dy }
                    else -> return true
                }
                // चौड़ाई सीमा
                val minW = limits.minWFrac * W
                if (r - l < minW) { if (handle == Handle.LEFT || handle == Handle.TL || handle == Handle.BL) l = r - minW else r = l + minW }
                if (handle == Handle.MOVE) {
                    val w = r - l
                    if (l < 0) { l = 0f; r = w }
                    if (r > W) { r = W; l = W - w }
                }
                l = l.coerceAtLeast(0f); r = r.coerceAtMost(W)
                val wf = ((r - l) / W).coerceIn(limits.minWFrac, 1f)
                val free = W - (r - l)
                val ox = if (free < 0.5f) 0f else ((l / (free / 2f)) - 1f).coerceIn(-1f, 1f)
                hgt = hgt.coerceIn(limits.minH, limits.maxH)
                if (handle == Handle.BOTTOM || handle == Handle.BL || handle == Handle.BR) bottom = s0.bottomDp + (s0.heightDp - hgt)
                work = TwSize(hgt, wf, ox, bottom.coerceIn(0f, max(0f, limits.maxH - hgt) + 40f))
                geo = null
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                when (handle) {
                    Handle.RESET -> if (resetBtn.contains(x, y)) { work = cb.onResizeReset(); geo = null; invalidate() }
                    Handle.DONE -> if (doneBtn.contains(x, y)) stopResize(true)
                    else -> Unit
                }
                handle = Handle.NONE
            }
            MotionEvent.ACTION_CANCEL -> handle = Handle.NONE
        }
        return true
    }

    // ---------------- छूना ----------------

    private class Ptr(val id: Int, var key: Int, val zone: TwZone?, val x0: Float, val y0: Float, val at: Long) {
        var long = false
        var cursor = false
        var cursorX = 0f
        var swipe = false
        val path = StringBuilder()
        var lastLetter = -1
        var repeat: Runnable? = null
        var longRun: Runnable? = null
    }

    private val ptrs = HashMap<Int, Ptr>()

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (resizing) return resizeTouch(e)
        val g = ensure()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                val id = e.getPointerId(i)
                val x = e.getX(i)
                val y = e.getY(i)
                if (quickOpen) {
                    val lx = x - kb.left; val ly = y - kb.top
                    if (quickRect.contains(lx, ly)) {
                        val items = Quick.values()
                        val row = ((ly - quickRect.top - dp * 4) / ((quickRect.height() - dp * 8) / items.size)).toInt().coerceIn(0, items.size - 1)
                        closeQuick()
                        cb.onQuick(items[row])
                    } else closeQuick()
                    return true
                }
                if (oneHand != 0) {
                    if (ohSwap.contains(x, y)) { cb.onOneHand(0); return true }
                    if (ohFull.contains(x, y)) { cb.onOneHand(1); return true }
                }
                // दूसरी उँगली आई = पहली वाला अक्षर पक्का (तेज़ टाइपिंग)
                if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN) ptrs.values.toList().forEach { p ->
                    if (!p.long && !p.cursor && !p.swipe && p.zone == null && p.key >= 0 && g.keys[p.key].key.kind != TwKind.SHIFT) finish(p, commit = true)
                }
                val lx = x - kb.left
                val ly = y - kb.top
                if (lx < 0 || lx > g.w || ly < 0 || ly > g.h) return true
                val zone = strip?.takeIf { ly < g.stripBottom + g.strip.h * 0.15f }?.zone(lx, ly)
                if (zone == null && ly < g.stripBottom && photoOn) return true
                val k = if (zone == null) g.keys.indexOf(g.hit(lx, ly) ?: return true) else -1
                val p = Ptr(id, k, zone, x, y, SystemClock.uptimeMillis())
                ptrs[id] = p
                if (k >= 0) {
                    down(k)
                    noteTyping()
                    val key = g.keys[k].key
                    cb.press(key)
                    if (key.letter) { p.lastLetter = k; p.path.append(key.text.lowercase()) }
                    if (key.kind == TwKind.DELETE) {
                        val r = object : Runnable { override fun run() { cb.onDeleteRepeat(); postDelayed(this, REPEAT_MS) } }
                        p.repeat = r
                        postDelayed(r, REPEAT_START_MS)
                    }
                }
                val lr = Runnable { onLong(p) }
                p.longRun = lr
                postDelayed(lr, if (zone != null) STRIP_LONG_MS else longPressMs)
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) {
                val p = ptrs[e.getPointerId(i)] ?: continue
                move(p, e.getX(i), e.getY(i), g)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                val p = ptrs[e.getPointerId(i)] ?: return true
                move(p, e.getX(i), e.getY(i), g)
                finish(p, commit = true)
            }
            MotionEvent.ACTION_CANCEL -> ptrs.values.toList().forEach { finish(it, commit = false) }
        }
        return true
    }

    private fun move(p: Ptr, x: Float, y: Float, g: TwGeometry) {
        if (p.zone != null) return
        if (p.key < 0) return
        val key = g.keys[p.key].key
        alts?.let { a ->
            if (a.keyIndex == p.key) {
                val s = altAt(a, x - kb.left, y - kb.top)
                if (s != a.sel) { a.sel = s; invalidate() }
            }
            return
        }
        val dx = x - p.x0
        // स्पेस पर बाएँ-दाएँ फिसलना = कर्सर
        if (key.kind == TwKind.SPACE) {
            if (!p.cursor && abs(dx) > g.pitch * 0.6f) { p.cursor = true; p.cursorX = x; p.longRun?.let { removeCallbacks(it) } }
            if (p.cursor) {
                val step = g.pitch * 0.45f
                val n = ((x - p.cursorX) / step).toInt()
                if (n != 0) { cb.onCursor(n); p.cursorX += n * step }
            }
            return
        }
        // swipe typing: अक्षर से अक्षर
        if (swipeOn && key.letter && !p.long) {
            val h = g.hit(x - kb.left, y - kb.top)
            val hi = if (h == null) -1 else g.keys.indexOf(h)
            if (hi >= 0 && hi != p.lastLetter && g.keys[hi].key.letter) {
                if (!p.swipe && hypot(x - p.x0, y - p.y0) > g.pitch * 0.9f) {
                    p.swipe = true
                    p.longRun?.let { removeCallbacks(it) }
                    up(p.key)
                }
                if (p.swipe) {
                    p.lastLetter = hi
                    p.path.append(g.keys[hi].key.text.lowercase())
                    down(hi); postDelayed({ up(hi) }, 60)
                }
            }
        }
    }

    private fun onLong(p: Ptr) {
        if (ptrs[p.id] !== p || p.cursor || p.swipe) return
        val g = geo ?: return
        p.long = true
        if (p.zone != null) {
            val slot = strip?.slotAt(p.x0 - kb.left) ?: 0
            cb.onZone(p.zone, slot, true)
            return
        }
        if (p.key < 0) return
        val k = g.keys[p.key].key
        when {
            k.kind == TwKind.SPACE -> cb.onSpaceLong()
            k.kind == TwKind.DELETE -> Unit
            k.alts.isNotEmpty() -> openAlts(p.key)
            else -> p.long = false
        }
    }

    private fun finish(p: Ptr, commit: Boolean) {
        ptrs.remove(p.id)
        p.longRun?.let { removeCallbacks(it) }
        p.repeat?.let { removeCallbacks(it) }
        val g = geo ?: return
        if (p.zone != null) {
            if (commit && !p.long) cb.onZone(p.zone, strip?.slotAt(p.x0 - kb.left) ?: 0, false)
            return
        }
        if (p.key < 0) return
        up(p.key)
        if (!commit) { alts = null; return }
        val key = g.keys[p.key].key
        val a = alts
        when {
            a != null && a.keyIndex == p.key -> { alts = null; invalidate(); cb.onText(a.items[a.sel]) }
            p.cursor -> Unit
            p.swipe -> if (p.path.length >= 2) cb.onSwipeWord(p.path.toString())
            p.long && key.kind == TwKind.SPACE -> Unit
            key.kind == TwKind.DELETE && p.long -> Unit
            else -> cb.onKey(key)
        }
    }

    /** पैनल (इमोजी / क्लिपबोर्ड / भाषाएँ) किस जगह खुलें: पट्टी के नीचे से कीबोर्ड के नीचे तक */
    fun panelRect(): RectF {
        val g = ensure()
        return RectF(kb.left + g.tray.l, kb.top + g.stripBottom + g.strip.h * 0.1f, kb.left + g.tray.r, kb.top + g.tray.b)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        idleHandler.removeCallbacks(idle)
        photo?.resetAll()
        ptrs.values.forEach { p -> p.longRun?.let { removeCallbacks(it) }; p.repeat?.let { removeCallbacks(it) } }
        ptrs.clear()
    }

    companion object {
        // 11 दिसंबर 2026 (मालिक: "पूरा नीचे, छोड़ते ही हल्के उछाल से ऊपर, कुल 60-90ms"): 35 + 55 = 90ms
        const val DOWN_MS = 35L
        const val UP_MS = 55L
        const val GHOST_HOLD_MS = 70L
        const val REPEAT_START_MS = 420L
        const val REPEAT_MS = 55L
        const val STRIP_LONG_MS = 450L
        const val CHIP_IN_MS = 280L
        const val ONE_HAND_FRAC = 0.8f
        /** इतनी देर कुछ न दबे = टाइपिंग रुकी, ⌨ / भाषा / ⚙ वापस */
        const val TYPING_IDLE_MS = 1600L
        const val HIDE_MS = 180L
        /** flat पट्टी के बीच का ब्रांड (मालिक की spec) */
        const val BRAND = "DKAI"
    }
}
