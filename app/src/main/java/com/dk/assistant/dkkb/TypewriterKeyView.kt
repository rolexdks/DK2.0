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
import android.view.HapticFeedbackConstants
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
    }

    val key get() = cell.key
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

    /** हर frame पर पीछे की डंडी / परछाईं भी साथ खिसके (बटन और डंडी एक ही animation से) */
    private val moveParent = Runnable { (parent as? View)?.invalidate() }

    // ANTI_ALIAS नहीं: टुकड़ों के किनारे धुँधले होकर जोड़ पर रेखा बनाते. PNG के अपने किनारे पहले से मुलायम हैं
    private val paintArt = Paint(Paint.FILTER_BITMAP_FLAG)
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
        art.draw(canvas, key.art, down, body, paintArt)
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
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> press()
            MotionEvent.ACTION_UP -> release(fire = !key.repeats)
            MotionEvent.ACTION_CANCEL -> release(fire = false)
        }
        return true
    }

    /** दबाना (टेस्ट / preview भी इसी से) */
    fun press() {
        if (down) return
        down = true
        springY.cancel(); springSX.cancel(); springSY.cancel()
        // 14 दिसंबर 2026 (मालिक: "6-8dp नीचे, तेज़"): 7dp, 45ms, शुरू में तेज़ (Decelerate) - टाइपराइटर की तरह झटके से नीचे
        animate().translationY(PRESS_DP * dp).scaleX(PRESS_SCALE).scaleY(PRESS_SCALE).setDuration(PRESS_MS)
            .setInterpolator(PRESS_EASE).setUpdateListener { moveParent.run() }.start()
        moveRod(1f, ROD_DOWN_MS, ROD_DOWN_EASE)
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        listener.onKeyDown(this)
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
        animate().cancel()
        moveRod(0f, ROD_UP_MS, ROD_UP_EASE)
        // spring सिर्फ़ main thread पर और window में हो तब; वरना सीधे अपनी जगह (कभी crash नहीं)
        if (isAttachedToWindow && android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            runCatching { springY.start(); springSX.start(); springSY.start() }.onFailure { settle() }
        } else settle()
        invalidate()
        (parent as? android.view.View)?.invalidate()
        if (fire) listener.onKeyFire(this)
    }

    private fun settle() {
        springY.cancel(); springSX.cancel(); springSY.cancel()
        translationY = 0f; scaleX = 1f; scaleY = 1f
        moveParent.run()
    }

    /** window से हटते समय / छिपते समय: दबा हुआ न रह जाए, ⌫ का दोहराना रुके */
    fun reset() {
        down = false
        removeCallbacks(repeater)
        animate().cancel()
        rodAnim.cancel(); rod = 0f
        settle()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(repeater)
        rodAnim.cancel(); rod = 0f
        super.onDetachedFromWindow()
    }

    /** preview के लिए: बिना आवाज़ / animation के दबा हुआ दिखाना */
    fun showPressedForShot(on: Boolean) {
        down = on
        translationY = if (on) PRESS_DP * dp else 0f
        rodAnim.cancel(); rod = if (on) 1f else 0f
        scaleX = if (on) PRESS_SCALE else 1f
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
        private val PRESS_EASE = android.view.animation.DecelerateInterpolator(1.6f)
        /** अक्षर बटन की चौड़ाई का ज़्यादा से ज़्यादा इतना */
        const val MAX_TEXT_OF_BODY = 0.86f
        const val PRESS_SCALE = 0.97f
        const val PRESS_MS = 45L
        /** रॉड: नीचे 45ms (Accelerate, झटके से), ऊपर 90ms (Decelerate, स्प्रिंग जैसी) */
        const val ROD_DOWN_MS = 45L
        const val ROD_UP_MS = 90L
        val ROD_DOWN_EASE = android.view.animation.AccelerateInterpolator()
        val ROD_UP_EASE = android.view.animation.DecelerateInterpolator()
        /** Caps Lock पर ⇧ टोपी के ऊपर गहरी परत */
        const val LOCK_SHADE = 0x66000000
        const val REPEAT_START_MS = 400L
        const val REPEAT_MS = 55L
        /** लंबे बटन की ऊँचाई = गोल बटन का 90%; Space = 78% */
        const val PILL_H = 0.90f
        const val SPACE_H = 0.78f
        private const val ICON = 0.50f
        private const val ICON_WIDE = 0.62f
        private const val EMOJI_MIN = 0x2100
    }
}
