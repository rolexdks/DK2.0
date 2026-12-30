package com.dk.assistant.dkkb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/**
 * 12 दिसंबर 2026: एक असली टाइपराइटर बटन. दबाते ही _pressed PNG + 3.5dp नीचे + 0.95 छोटा (35ms, पियानो की तरह),
 * छोड़ने पर AndroidX SpringAnimation (STIFFNESS_HIGH + MEDIUM_BOUNCY) से उछलकर वापस.
 */
@SuppressLint("ViewConstructor")
class TypewriterKeyView(
    context: Context,
    val cell: DkKbLayout.Cell,
    private val art: DkKeyArt,
    private val serif: Typeface?,
    private val listener: Listener,
) : View(context) {
    interface Listener {
        /** उँगली लगते ही (आवाज़ / कंपन / स्प्रिंग हिलाना) */
        fun onKeyDown(v: TypewriterKeyView)
        /** बटन का काम (⌫ लंबा दबाने पर बार-बार) */
        fun onKeyFire(v: TypewriterKeyView)
        /** 17 दिसंबर 2026: ⌫ दबाए रखा - हर दोहराव पर (आवाज़ / कंपन), [onKeyFire] से ठीक पहले */
        fun onKeyRepeat(v: TypewriterKeyView) {}
        /** 17 दिसंबर 2026: उँगली उठी (रॉड छूटकर वापस अटकती है - हल्की धातु की खटक) */
        fun onKeyUp(v: TypewriterKeyView) {}
        /** लंबा दबाया ([hint] वाले बटन): विकल्प दिखे तो true */
        fun onLongPress(v: TypewriterKeyView): Boolean = false
        /** विकल्प खुले हैं, उँगली खिसकी ([x] = स्क्रीन पर) */
        fun onLongMove(v: TypewriterKeyView, x: Float) {}
        /** विकल्प खुले थे, उँगली उठी: [commit] = चुना हुआ लिखो, false = बिना लिखे बंद */
        fun onLongUp(v: TypewriterKeyView, commit: Boolean) {}
        /** Space / ⌫ पर उँगली खिसकाई: Space = cursor कितने खाने (+ दाएँ / - बाएँ), ⌫ = कितने शब्द (कुल) */
        fun onSlide(v: TypewriterKeyView, total: Int) {}
        /** खिसकाना ख़त्म: [commit] = ⌫ के चुने शब्द मिटाओ */
        fun onSlideEnd(v: TypewriterKeyView, commit: Boolean) {}
    }

    val key get() = cell.key
    /** "." = धातु का बटन (वीडियो जैसा) */
    // 30 दिसंबर 2026 (मालिक: नया वीडियो): वीडियो में "." भी बाकी अक्षरों जैसा सफ़ेद गोल बटन है (छोटा गहरा बिंदु) - स्लेटी धातु नहीं
    val metal get() = false
    private val dp = resources.displayMetrics.density

    /** गोल बटन का व्यास (px) - पूरे कीबोर्ड में एक जैसा */
    var diameter = 0f
    /** दो बटनों के बीच की दरार (px) - लंबे बटन उतने ही छोटे */
    var gap = 0f
    var label: String = key.label
        set(v) { field = v; invalidate() }
    var icon: Bitmap? = null
        set(v) { field = v; invalidate() }
    /** आइकन का रंग (⌫ पर सफ़ेद, Caps Lock पर गहरा लाल) - null = PNG जैसा है */
    var iconTint: Int? = null
        set(v) { field = v; paintIcon.colorFilter = v?.let { PorterDuffColorFilter(it, PorterDuff.Mode.SRC_IN) }; invalidate() }

    /**
     * 17 दिसंबर 2026 (मालिक: "QWERTYUIOP प्रेस एंड होल्ड करके रखता है तो नंबर आता है 1, 2, 3"): लंबा दबाने का पहला
     * विकल्प - बटन के ऊपर-दाएँ कोने में छोटा (Gboard का "Long press for symbols"). null = लंबा दबाने पर कुछ नहीं.
     */
    var hint: String? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    private val paintHint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    /** अक्षर का साइज़ (⚙ लंबा दबाने वाले पैनल से; 1 = सामान्य) */
    var textScale = 1f
        set(v) { field = v; invalidate() }

    var down = false
        private set

    /** अक्षर का रंग (Darkmatter = हल्का; ⌫ पर हमेशा सफ़ेद) */
    var ink = INK
        set(v) { field = v; invalidate() }

    /**
     * 17 दिसंबर 2026 (मालिक: "ONLY its connected rod plunges 15%-20%, 45ms AccelerateInterpolator; release 90ms
     * DecelerateInterpolator, independent animations per rod"): इस बटन की अपनी रॉड कितनी नीचे (0 = आराम, 1 = पूरी दबी - [DKTypewriterKeyboardView.rodTravel]).
     * हर बटन का अपना animator - एक की रॉड दूसरे को नहीं रोकती, तेज़ टाइपिंग में कोई रॉड अटकती नहीं.
     */
    var rod = 0f
        private set
    private val rodAnim = android.animation.ValueAnimator().apply {
        addUpdateListener { rod = it.animatedValue as Float; moveParent.run() }
    }

    private fun moveRod(to: Float, ms: Long, ease: android.animation.TimeInterpolator) {
        rodAnim.cancel()
        if (!isAttachedToWindow || android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) { rod = to; moveParent.run(); return }
        rodAnim.setFloatValues(rod, to)
        rodAnim.duration = ms
        rodAnim.interpolator = ease
        rodAnim.start()
    }

    /** 17 दिसंबर 2026 (मालिक: "Visually darken the ⇧ keycap to show it is locked"): Caps Lock पर ⇧ की टोपी गहरी */
    var locked = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private val lockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LOCK_SHADE }

    /**
     * 30 दिसंबर 2026 (मालिक, Part 3: "Shift चालू हो तो दबा और स्लेटी रहे, अक्षर बड़े"): वीडियो में ⇧ चालू = बटन नीचे ही
     * टिका, चेहरा स्लेटी (183,183,192 - दबे अक्षर 206 से भी गहरा), घेरा गहरा. उँगली छोड़ने पर भी ऊपर नहीं आता.
     */
    var held = false
        set(v) {
            if (field == v) return
            field = v
            if (!down && !upPending) goRest(if (v) PRESS_MS else 0L)
            invalidate()
        }
    private val heldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = HELD_SHADE }
    /** 30 दिसंबर 2026 (मालिक: "Shift वाला frame एक बार और check करो"): वीडियो में ⇧ चालू = chrome घेरे की चमक बुझी, घेरा गहरा */
    private val heldRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = HELD_RING_SHADE; style = Paint.Style.STROKE }
    private val ringRect = RectF()

    /** आराम की जगह: ⇧ चालू हो तो नीचे टिका */
    private fun restY() = if (held) pressTravel() else 0f
    private fun restScale() = if (held) PRESS_SCALE else 1f

    /** 30 दिसंबर 2026 (spec: 0-75ms नीचे, 75-150ms दबी रहे, 150-250ms वापस): छोड़ा, पर अभी दबा ही दिख रहा */
    internal var upPending = false
        private set
    /** दबने के [MIN_HOLD_MS] बाद तक true - घड़ी नहीं पढ़ते, उसी looper पर टाइमर (जो animations चलाता है) */
    private var holding = false
    private val holdDone = Runnable { holding = false; if (upPending) { upPending = false; goRest(0L) } }

    /**
     * 29 दिसंबर 2026 (मालिक: "key नीचे जाए, व्यास का 12-15%... वीडियो जैसा सेम टू सेम"): वीडियो में अक्षर व्यास का ~11%
     * नीचे खिसकता है. पहले हमेशा 7dp - Keyboard Size बदलने पर छोटा/बड़ा बटन भी उतना ही, अब व्यास के हिसाब से.
     */
    fun pressTravel(): Float = if (diameter > 0f) diameter * PRESS_OF_DIAMETER else PRESS_DP * dp

    /** हर frame पर पीछे की डंडी / परछाईं भी साथ खिसके (बटन और डंडी एक ही animation से) */
    private val moveParent = Runnable { (parent as? View)?.invalidate() }

    // ANTI_ALIAS नहीं: टुकड़ों के किनारे धुँधले होकर जोड़ पर रेखा बनाते. PNG के अपने किनारे पहले से मुलायम हैं
    private val paintArt = Paint(Paint.FILTER_BITMAP_FLAG)
    /** 30 दिसंबर 2026: वीडियो का ⌫ लाल (200,54,63) - PNG का (224,49,52) ज़्यादा चटक; सिर्फ़ लाल हिस्सा (R-G) नरम, स्लेटी रिंग वही */
    private val paintRed = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = android.graphics.ColorMatrixColorFilter(floatArrayOf(0.863f, 0.137f, 0f, 0f, 0f, 0.0286f, 0.9714f, 0f, 0f, 0f, 0.063f, -0.063f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
    }
    private val faceTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FACE_TINT }
    private val pressTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PRESS_TINT }
    private val paintIcon = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val paintText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK
        textAlign = Paint.Align.CENTER
    }
    private val body = RectF()
    private val iconDst = RectF()

    // 12 दिसंबर 2026 (मालिक: "लिखते ही DK AI keeps stopping"): पहले SpringForce बिना final position (खाली constructor) था -
    // उँगली उठाते ही start() पर IllegalStateException ("Final position of the spring must be set") = ऐप बंद.
    // अब हर spring की मंज़िल साफ़: नीचे खिसकना 0, आकार 1.
    private val springY = SpringAnimation(this, DynamicAnimation.TRANSLATION_Y).apply {
        spring = bouncy(0f)
        addUpdateListener { _, _, _ -> moveParent.run() }
    }
    private val springSX = SpringAnimation(this, DynamicAnimation.SCALE_X).apply { spring = bouncy(1f) }
    private val springSY = SpringAnimation(this, DynamicAnimation.SCALE_Y).apply { spring = bouncy(1f) }

    private fun bouncy(rest: Float) = SpringForce(rest).apply {
        stiffness = SpringForce.STIFFNESS_HIGH
        dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
    }

    private val repeater = object : Runnable {
        override fun run() {
            if (!down) return
            // 17 दिसंबर 2026 (मालिक: "टैप करके रखते हैं तो आवाज़ नहीं करता, एक साथ हटते चले जाता है"): जड़ - आवाज़ सिर्फ़
            // उँगली लगते ही ([onKeyDown]) बजती थी, दोहराव पर सिर्फ़ [onKeyFire] (काम) - अब हर हटे अक्षर पर अपनी खटक
            listener.onKeyRepeat(this@TypewriterKeyView)
            listener.onKeyFire(this@TypewriterKeyView)
            postDelayed(this, REPEAT_MS)
        }
    }

    /** बटन की बॉडी (View के अपने निर्देशांक में) */
    fun bodyRect(out: RectF = RectF()): RectF {
        val cxv = cell.artCx - cell.left
        val cyv = height / 2f
        val w = if (key.art == DkArt.ROUND) diameter else (cell.artW - gap).coerceAtLeast(diameter)
        val h = when (key.art) {
            DkArt.ROUND -> diameter
            DkArt.SPACE -> diameter * SPACE_H
            else -> diameter * PILL_H
        }
        out.set(cxv - w / 2f, cyv - h / 2f, cxv + w / 2f, cyv + h / 2f)
        return out
    }

    override fun onDraw(canvas: Canvas) {
        bodyRect(body)
        // 30 दिसंबर 2026: वीडियो में "." स्लेटी धातु का बटन
        val shownDown = down || upPending || held
        if (metal) art.drawMetal(canvas, shownDown, body, paintArt) else art.draw(canvas, key.art, shownDown, body, if (key.art == DkArt.RED && !art.darkmatter) paintRed else paintArt)
        // 30 दिसंबर 2026 (मालिक: वीडियो जैसा रंग): वीडियो का चेहरा (229,230,237) - PNG का (240,241,248) थोड़ा ज़्यादा सफ़ेद;
        // दबने पर वीडियो (192,193,202) और रिंग भी गहरी. सिर्फ़ हल्की परत, PNG वही
        if (key.art != DkArt.RED && !art.darkmatter) {
            val r = body.height() / 2f
            // Shift चालू (held) की अपनी परत पहले से वीडियो जैसी (194) - उस पर दोहरी नहीं
            if (shownDown) {
                if (!(held && !down)) canvas.drawRoundRect(body, r, r, pressTintPaint)
            } else {
                val ins = r * FACE_RING_OF_R
                ringRect.set(body); ringRect.inset(ins, ins)
                canvas.drawRoundRect(ringRect, r - ins, r - ins, faceTintPaint)
            }
        }
        if (held && !down) {
            val r = body.height() / 2f
            canvas.drawRoundRect(body, r, r, heldPaint)
            val sw = body.height() * HELD_RING_OF_H
            heldRingPaint.strokeWidth = sw
            ringRect.set(body); ringRect.inset(sw / 2f, sw / 2f)
            canvas.drawRoundRect(ringRect, r - sw / 2f, r - sw / 2f, heldRingPaint)
        }
        if (locked) { val r = body.height() / 2f; canvas.drawRoundRect(body, r, r, lockPaint) }
        val ic = icon
        if (ic != null) {
            val s = diameter * if (key.art == DkArt.ROUND) ICON else ICON_WIDE
            val ratio = ic.width.toFloat() / ic.height
            iconDst.set(body.centerX() - s * ratio / 2f, body.centerY() - s / 2f, body.centerX() + s * ratio / 2f, body.centerY() + s / 2f)
            canvas.drawBitmap(ic, null, iconDst, paintIcon)
            return
        }
        if (label.isBlank()) return
        val emoji = label.codePointAt(0) > EMOJI_MIN
        paintText.typeface = if (emoji) null else serif
        paintText.textSize = diameter * when {
            emoji -> 0.40f
            key.art != DkArt.ROUND -> 0.38f
            label.length > 1 -> 0.32f
            else -> 0.46f
        } * textScale
        // 12 दिसंबर 2026: अक्षर का साइज़ 200% तक - बड़ा हो तब भी बटन की चौड़ाई से बाहर नहीं
        val maxW = body.width() * MAX_TEXT_OF_BODY
        val tw = paintText.measureText(label)
        if (tw > maxW && tw > 0f) paintText.textSize = paintText.textSize * maxW / tw
        paintText.color = if (key.art == DkArt.RED) Color.WHITE else ink
        val fm = paintText.fontMetrics
        canvas.drawText(label, body.centerX(), body.centerY() - (fm.ascent + fm.descent) / 2f, paintText)
        drawHint(canvas)
    }

    /** कोने का छोटा संकेत (टोपी के गोल किनारे के अंदर, अक्षर से न टकराए) */
    private fun drawHint(canvas: Canvas) {
        val h = hint ?: return
        val r = body.height() / 2f
        paintHint.typeface = serif
        paintHint.textSize = diameter * HINT_SIZE * textScale.coerceAtMost(HINT_MAX_SCALE)
        paintHint.color = ink
        paintHint.alpha = HINT_ALPHA
        val fm = paintHint.fontMetrics
        canvas.drawText(h, body.centerX() + r * HINT_DX, body.centerY() - r * HINT_DY - (fm.ascent + fm.descent) / 2f, paintHint)
    }

    // ---- 17 दिसंबर 2026 (मालिक: "जितना भी कीबोर्ड के फीचर होते हैं, इसमें डालो"): लंबा दबाना, Space पर खिसकाकर cursor,
    // ⌫ से बाएँ खिसकाकर पूरे शब्द मिटाना (Gboard: "Gesture cursor control", "Gesture delete")
    private var downX = 0f
    /** लंबा दबाने के विकल्प खुले हैं */
    var longShown = false
        private set
    /** Space / ⌫ पर उँगली खिसक रही है */
    var sliding = false
        private set
    private var slideTotal = 0
    private val longRunnable = Runnable { if (down && !sliding && listener.onLongPress(this)) longShown = true }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX; longShown = false; sliding = false; slideTotal = 0
                press()
                if (hint != null) postDelayed(longRunnable, LONG_MS)
            }
            MotionEvent.ACTION_MOVE -> move(e.rawX)
            MotionEvent.ACTION_UP -> finish(commit = true)
            MotionEvent.ACTION_CANCEL -> finish(commit = false)
        }
        return true
    }

    private fun finish(commit: Boolean) {
        removeCallbacks(longRunnable)
        when {
            longShown -> { longShown = false; listener.onLongUp(this, commit); release(fire = false) }
            sliding -> { sliding = false; listener.onSlideEnd(this, commit); release(fire = false) }
            else -> release(fire = commit && !key.repeats)
        }
    }

    /** उँगली खिसकी: विकल्प चुनना / Space पर cursor / ⌫ पर शब्द */
    fun move(x: Float) {
        if (!down) return
        if (longShown) { listener.onLongMove(this, x); return }
        val dx = x - downX
        val space = key.action == DkAction.SPACE
        if (!space && key.action != DkAction.DELETE) return
        if (!sliding) {
            if (kotlin.math.abs(dx) < SLIDE_START_DP * dp || (!space && dx > 0f)) return
            sliding = true
            removeCallbacks(repeater); removeCallbacks(longRunnable)
        }
        val total = if (space) (dx / (CURSOR_STEP_DP * dp)).toInt() else (-dx / (WORD_STEP_DP * dp)).toInt().coerceAtLeast(0) + 1
        if (total != slideTotal) { slideTotal = total; listener.onSlide(this, total) }
    }

    /** दबाना (टेस्ट / preview भी इसी से) */
    fun press() {
        if (down) return
        down = true
        removeCallbacks(holdDone); upPending = false
        holding = isAttachedToWindow
        if (holding) postDelayed(holdDone, MIN_HOLD_MS)
        // 17 दिसंबर 2026 (मालिक: "टैप करता हूँ तो कभी-कभी लैग करता है, साउंड कभी बाद में सुनाई देता है... तुरंत"): जड़ -
        // पहले animation बनाना + system का haptic (binder call) + रॉड का animator पहले, आवाज़ सबसे आख़िर में.
        // अब उँगली लगते ही पहला काम आवाज़ ([Listener.onKeyDown]), फिर कंपन / animation.
        listener.onKeyDown(this)
        springY.cancel(); springSX.cancel(); springSY.cancel()
        // 14 दिसंबर 2026 (मालिक: "6-8dp नीचे, तेज़"): 7dp, 45ms, शुरू में तेज़ (Decelerate) - टाइपराइटर की तरह झटके से नीचे
        animate().translationY(pressTravel()).scaleX(PRESS_SCALE).scaleY(PRESS_SCALE).setDuration(PRESS_MS)
            .setInterpolator(PRESS_EASE).setUpdateListener { moveParent.run() }.start()
        moveRod(1f, ROD_DOWN_MS, ROD_DOWN_EASE)
        invalidate()
        (parent as? android.view.View)?.invalidate()
        if (key.repeats) {
            listener.onKeyFire(this)
            postDelayed(repeater, REPEAT_START_MS)
        }
    }

    fun release(fire: Boolean) {
        if (!down) return
        down = false
        removeCallbacks(repeater)
        removeCallbacks(longRunnable)
        listener.onKeyUp(this)
        // 30 दिसंबर 2026 (spec: "75-150ms दबी रहे: चेहरा #C8C8D0, घेरा गहरा... 150-250ms वापस ऊपर"): बहुत तेज़ टैप पर भी
        // बटन 150ms तक दबा दिखे, फिर ऊपर. window के बाहर / दूसरे thread पर सीधे अपनी जगह.
        val live = isAttachedToWindow && android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
        if (live && holding) upPending = true else goRest(0L)
        invalidate()
        (parent as? android.view.View)?.invalidate()
        if (fire) listener.onKeyFire(this)
    }

    /** आराम की जगह पर जाना ([restY]): ऊपर spring से, ⇧ चालू हो तो [downMs] में नीचे टिकना */
    private fun goRest(downMs: Long) {
        val live = isAttachedToWindow && android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
        moveRod(0f, ROD_UP_MS, ROD_UP_EASE)
        if (!live) { settle(); invalidate(); return }
        animate().cancel()
        if (held) {
            springY.cancel(); springSX.cancel(); springSY.cancel()
            animate().translationY(restY()).scaleX(restScale()).scaleY(restScale()).setDuration(maxOf(downMs, 1L))
                .setInterpolator(PRESS_EASE).setUpdateListener { moveParent.run() }.start()
        } else {
            springY.spring.finalPosition = 0f; springSX.spring.finalPosition = 1f; springSY.spring.finalPosition = 1f
            runCatching { springY.start(); springSX.start(); springSY.start() }.onFailure { settle() }
        }
        invalidate()
        (parent as? android.view.View)?.invalidate()
    }

    private fun settle() {
        springY.cancel(); springSX.cancel(); springSY.cancel()
        translationY = restY(); scaleX = restScale(); scaleY = restScale()
        moveParent.run()
    }

    /** window से हटते समय / छिपते समय: दबा हुआ न रह जाए, ⌫ का दोहराना रुके */
    fun reset() {
        down = false
        removeCallbacks(holdDone); holding = false; upPending = false
        if (longShown) { longShown = false; listener.onLongUp(this, false) }
        if (sliding) { sliding = false; listener.onSlideEnd(this, false) }
        removeCallbacks(repeater)
        removeCallbacks(longRunnable)
        animate().cancel()
        rodAnim.cancel(); rod = 0f
        settle()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(repeater)
        if (upPending) { removeCallbacks(holdDone); holding = false; upPending = false; settle() }
        rodAnim.cancel(); rod = 0f
        super.onDetachedFromWindow()
    }

    /** recording / preview: दबने का बीच का हाल (0 = आराम, 1 = पूरा दबा) - बिना आवाज़ */
    internal fun poseForShot(p: Float) {
        down = p > 0.35f
        translationY = p * pressTravel()
        rodAnim.cancel(); rod = p
        scaleX = 1f - (1f - PRESS_SCALE) * p
        scaleY = scaleX
        invalidate()
        (parent as? android.view.View)?.invalidate()
    }

    /** preview के लिए: बिना आवाज़ / animation के दबा हुआ दिखाना */
    fun showPressedForShot(on: Boolean) {
        down = on
        removeCallbacks(holdDone); holding = false; upPending = false
        translationY = if (on || held) pressTravel() else 0f
        rodAnim.cancel(); rod = if (on) 1f else 0f
        scaleX = if (on || held) PRESS_SCALE else 1f
        scaleY = scaleX
        invalidate()
        (parent as? android.view.View)?.invalidate()
    }

    companion object {
        /** spec: Typography #262320 */
        const val INK = 0xFF262320.toInt()
        /** Darkmatter बटन / गहरी पट्टी पर हल्का लिखा */
        const val INK_LIGHT = 0xFFEDE7DC.toInt()
        /**
         * 13 दिसंबर 2026: 3.5 → 2dp. 14 दिसंबर 2026 (मालिक: "6 से 8 dp नीचे, असली गहराई, flat रंग नहीं"): 2 → 7dp,
         * साथ में परछाईं सिकुड़कर गहरी ([DKTypewriterKeyboardView]) और पीछे की डंडी उतनी ही नीचे.
         */
        const val PRESS_DP = 7f
        /** वीडियो: दबने पर बटन व्यास का इतना नीचे (spec 12-15%) */
        // 30 दिसंबर 2026 (मालिक: वीडियो जैसा): वीडियो में बटन 197% पर ~6px (व्यास का ~9%) नीचे - 12% पर 8.2px था
        const val PRESS_OF_DIAMETER = 0.089f
        private val PRESS_EASE = android.view.animation.DecelerateInterpolator(1.6f)
        /** अक्षर बटन की चौड़ाई का ज़्यादा से ज़्यादा इतना */
        const val MAX_TEXT_OF_BODY = 0.86f
        const val PRESS_SCALE = 0.97f
        /** 30 दिसंबर 2026 (spec: "0-75ms नीचे... 150-250ms वापस ऊपर"): पहले 45 / 45 / 90ms */
        const val PRESS_MS = 75L
        /** रॉड: नीचे 75ms (Accelerate, झटके से), ऊपर 100ms (Decelerate, स्प्रिंग जैसी) */
        const val ROD_DOWN_MS = 75L
        const val ROD_UP_MS = 100L
        /** छोटे से छोटा टैप भी इतनी देर (दबने की शुरुआत से) दबा दिखे */
        const val MIN_HOLD_MS = 150L
        /** ⇧ चालू: दबे चेहरे (206,207,216) को वीडियो जितना (183,183,192) - ~11% काला */
        // 30 दिसंबर 2026: वीडियो के ⇧ चालू frame (5.3s, 8.3s, 8.8s, 10.4s) में चेहरा (194,195,204) - दबी PNG 206 × 0.94.
        // पहले 0x1E (= 180, वीडियो से गहरा)
        const val HELD_SHADE = 0x0F000000
        /** घेरा: वीडियो में ऊपर की चमक 178 → ~138 (×0.75), घेरा टोपी की ऊँचाई का ~11% */
        const val HELD_RING_SHADE = 0x40000000
        const val HELD_RING_OF_H = 0.11f
        val ROD_DOWN_EASE = android.view.animation.AccelerateInterpolator()
        val ROD_UP_EASE = android.view.animation.DecelerateInterpolator()
        /** Caps Lock पर ⇧ टोपी के ऊपर गहरी परत */
        const val LOCK_SHADE = 0x14000000
        /** लंबा दबाना: इतनी देर बाद विकल्प (Gboard ~300ms) */
        const val LONG_MS = 320L
        /** Space / ⌫ पर इतना खिसकाओ तब खिसकाना शुरू (छोटा हिलना = साधारण टैप) */
        const val SLIDE_START_DP = 14f
        /** Space: हर इतने dp पर cursor एक खाना */
        const val CURSOR_STEP_DP = 9f
        /** ⌫: हर इतने dp पर एक शब्द और */
        const val WORD_STEP_DP = 26f
        /** कोने का संकेत: व्यास का हिस्सा, बीच से दूरी (त्रिज्या का हिस्सा), फीकापन */
        private const val HINT_SIZE = 0.20f
        private const val HINT_MAX_SCALE = 1.3f
        private const val HINT_DX = 0.50f
        private const val HINT_DY = 0.50f
        private const val HINT_ALPHA = 150
        const val REPEAT_START_MS = 400L
        const val REPEAT_MS = 55L
        /** लंबे बटन की ऊँचाई = गोल बटन का 90%; Space = 78% */
        const val PILL_H = 0.90f
        const val SPACE_H = 0.78f
        /** चेहरे पर काली परत (वीडियो 229 / PNG 240) और दबने पर (192 / 206) */
        const val FACE_TINT = 0x0C000000
        const val PRESS_TINT = 0x11000000
        /** रिंग की मोटाई = त्रिज्या का ~20% - परत सिर्फ़ अंदर के चेहरे पर */
        const val FACE_RING_OF_R = 0.19f
        private const val ICON = 0.50f
        private const val ICON_WIDE = 0.62f
        private const val EMOJI_MIN = 0x2100
    }
}
