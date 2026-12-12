package com.dk.assistant.dkkb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.dk.assistant.R

/**
 * 12 दिसंबर 2026 (मालिक: "reference photo 1:1, असली raster assets"): DK Photo टाइपराइटर कीबोर्ड.
 * परतें (नीचे से ऊपर):
 *  L1 bg_typewriter_chassis.webp - असली धातु की डंडियाँ, ऊपर खांचे, Space के नीचे स्प्रिंग (फ़ोटो)
 *  L2 ऊपर की पट्टी 46dp - off-white, नीचे #D8D8D8 रेखा. बाएँ ic_kb_theme + "English ⌄", बीच "DKAI" + ic_squiggle_line
 *     (लहर हर बटन पर हिलती), दाएँ सब-मिटाओ | ⚙ | 👻 (KB1 जैसा).
 *     12 दिसंबर 2026 (मालिक: "KB2 में भी KB1 जैसा ऊपर DKAI, ⚙, सब-मिटाओ; 👻 दबाते ही बोलो = टाइप"):
 *     पुराना दाएँ ic_dk_ai (ऐप खोलता था) हटा - उसकी जगह 👻 = आवाज़ से टाइपिंग ([Listener.onGhost]).
 *     टाइप करते ही बाएँ "English" और बीच "DKAI" धीरे से छिपते, वहीं लिखा हुआ दिखता ([showTyped]); खाना खाली = तुरंत वापस.
 *  L3 TypewriterKeyView बटन (key_*.png + typewriter_serif) - हर पंक्ति ठीक अपनी डंडियों की टोपियों पर
 *  L4 नीचे की पट्टी 38dp - 🌐 (कीबोर्ड बदलना) और 🎤
 */
@SuppressLint("ViewConstructor")
class DKTypewriterKeyboardView(context: Context, private val listener: Listener) : ViewGroup(context), TypewriterKeyView.Listener {
    interface Listener {
        fun onKey(key: DkKey, shown: String) {}
        fun onKeyDown(key: DkKey) {}
        fun onGlobe() {}
        fun onMic() {}
        fun onAi() {}
        fun onTheme() {}
        /** 👻 = आवाज़ से टाइपिंग चालू / बंद */
        fun onGhost() {}
        /** ⚙ = कीबोर्ड की सेटिंग */
        fun onSettings() {}
        /** सब-मिटाओ = खाने का सारा लिखा एक साथ */
        fun onClearAll() {}
    }

    enum class Shift { OFF, ONCE, LOCK }

    private val dp = resources.displayMetrics.density
    private fun dp(v: Float) = v * dp

    private val noScale = BitmapFactory.Options().apply { inScaled = false }
    private fun bmp(id: Int): Bitmap = BitmapFactory.decodeResource(resources, id, noScale)

    private val chassis = bmp(R.drawable.bg_typewriter_chassis)
    /** chassis फ़ोटो के नीचे का रंग - नीचे की पट्टी भी वैसी ही, कोई जोड़ न दिखे */
    private val baseColor = chassis.getPixel(chassis.width / 2, chassis.height - 2)
    /** फ़ोटो की आख़िरी पंक्ति, बाएँ-दाएँ धुँधली (डंडियों की परछाईं के धब्बे नहीं) - 1px ऊँची पट्टी */
    private val baseStrip: Bitmap = run {
        val w = chassis.width
        val row = IntArray(w)
        chassis.getPixels(row, 0, w, 0, chassis.height - 1, w, 1)
        val out = IntArray(w)
        for (x in 0 until w) {
            var r = 0; var g = 0; var b = 0; var n = 0
            for (i in maxOf(0, x - EDGE_BLUR)..minOf(w - 1, x + EDGE_BLUR)) {
                r += Color.red(row[i]); g += Color.green(row[i]); b += Color.blue(row[i]); n++
            }
            out[x] = Color.rgb(r / n, g / n, b / n)
        }
        Bitmap.createBitmap(out, w, 1, Bitmap.Config.ARGB_8888)
    }
    private val art = DkKeyArt(resources)
    val serif: Typeface? = runCatching { ResourcesCompat.getFont(context, R.font.typewriter_serif) }.getOrNull()

    private val icShift = bmp(R.drawable.ic_shift)
    private val icBack = bmp(R.drawable.ic_backspace)
    private val icEnter = bmp(R.drawable.ic_enter)
    private val icEmoji = bmp(R.drawable.ic_emoji)

    val toolbarH = dp(TOOLBAR_DP).toInt()
    val bottomH = dp(BOTTOM_DP).toInt()
    var chassisH = 0
        private set

    var page = DkPage.LETTERS
        set(v) { if (field != v) { field = v; rebuildKeys() } }
    var shift = Shift.OFF
        set(v) { if (field != v) { field = v; refreshLabels() } }
    /** Enter पर लिखा काम (Search / Send / Done / Go / Next) - null = ↵ आइकन */
    var enterText: String? = null
        set(v) { field = v; refreshLabels() }

    val keys = ArrayList<TypewriterKeyView>()

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val chassisDst = RectF()
    private val chassisSrc = Rect()

    // ---- L2 ऊपर की पट्टी ----
    private val themeBox = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(ImageView(context).apply { setImageResource(R.drawable.ic_kb_theme); scaleType = ImageView.ScaleType.FIT_CENTER },
            LinearLayout.LayoutParams(dp(26f).toInt(), dp(26f).toInt()))
        addView(TextView(context).apply {
            text = context.getString(R.string.dkkb_lang_en)
            setTextColor(TypewriterKeyView.INK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = serif
            setPadding(dp(8f).toInt(), 0, 0, 0)
        })
        setOnClickListener { listener.onTheme() }
        contentDescription = context.getString(R.string.dkkb_lang_en)
    }
    /** बीच की लहर (KB1 वाली ic_squiggle_line) - हर बटन पर हिलती */
    val coil = ImageView(context).apply {
        setImageResource(R.drawable.ic_squiggle_line)
        scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    /** बीच "DKAI" (typewriter_serif bold) + लहर */
    val brand = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        addView(TextView(context).apply {
            text = BRAND
            setTextColor(TypewriterKeyView.INK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = runCatching { ResourcesCompat.getFont(context, R.font.typewriter_serif_bold) }.getOrNull() ?: serif
            includeFontPadding = false
        })
        addView(coil, LinearLayout.LayoutParams(dp(SQUIGGLE_W_DP).toInt(), dp(SQUIGGLE_H_DP).toInt()).apply { leftMargin = dp(6f).toInt() })
        contentDescription = context.getString(R.string.dkkb_ai)
    }
    /** टाइप करते समय: अभी की पंक्ति का लिखा (बाएँ से, लंबा हो तो शुरू कटे) */
    val typed = TextView(context).apply {
        setTextColor(TypewriterKeyView.INK)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        typeface = serif
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.START
        visibility = INVISIBLE
        alpha = 0f
    }
    private fun barIcon(res: Int, desc: Int, onTap: () -> Unit) = ImageView(context).apply {
        setImageResource(res); scaleType = ImageView.ScaleType.FIT_CENTER
        val p = dp(ICON_PAD_DP).toInt(); setPadding(p, p, p, p)
        contentDescription = context.getString(desc)
        setOnClickListener { onTap() }
    }
    val clearAll = barIcon(R.drawable.ic_kb1_clear_all, R.string.dkkb_clear_all) { listener.onClearAll() }
    val settings = barIcon(R.drawable.ic_kb1_settings, R.string.dkkb_settings) { listener.onSettings() }
    val ghost = barIcon(R.drawable.ic_kb1_ghost, R.string.dkkb_ghost) { listener.onGhost() }
    // ---- L4 नीचे की पट्टी ----
    private val globe = ImageView(context).apply {
        setImageResource(R.drawable.ic_globe); scaleType = ImageView.ScaleType.FIT_CENTER
        val p = dp(8f).toInt(); setPadding(p, p, p, p)
        contentDescription = context.getString(R.string.dkkb_globe)
        setOnClickListener { listener.onGlobe() }
    }
    private val mic = ImageView(context).apply {
        setImageResource(R.drawable.ic_mic); scaleType = ImageView.ScaleType.FIT_CENTER
        val p = dp(8f).toInt(); setPadding(p, p, p, p)
        contentDescription = context.getString(R.string.dkkb_mic)
        setOnClickListener { listener.onMic() }
    }

    private val coilRot = SpringAnimation(coil, DynamicAnimation.ROTATION, 0f).apply {
        spring = SpringForce(0f).apply { stiffness = SpringForce.STIFFNESS_MEDIUM; dampingRatio = SpringForce.DAMPING_RATIO_HIGH_BOUNCY }
    }
    private val coilScale = SpringAnimation(coil, DynamicAnimation.SCALE_X, 1f).apply {
        spring = SpringForce(1f).apply { stiffness = SpringForce.STIFFNESS_MEDIUM; dampingRatio = SpringForce.DAMPING_RATIO_HIGH_BOUNCY }
    }
    private var wobbleSign = 1f

    init {
        setWillNotDraw(false)
        addView(themeBox); addView(brand); addView(typed); addView(clearAll); addView(settings); addView(ghost); addView(globe); addView(mic)
    }

    /** अभी पट्टी में लिखा दिख रहा है? (बाएँ / बीच छिपे) */
    var typingShown = false
        private set

    /**
     * लिखा हुआ ऊपर की पट्टी में. खाली = बाएँ "English" और बीच "DKAI" तुरंत वापस (बिना animation).
     * कुछ लिखा = वे दोनों धीरे से ग़ायब (FADE_MS), वहाँ लिखा दिखे. ⚙ / सब-मिटाओ / 👻 कभी नहीं छिपते.
     */
    fun showTyped(t: String) {
        if (t.isEmpty()) {
            typed.animate().cancel(); themeBox.animate().cancel(); brand.animate().cancel()
            typed.text = ""; typed.alpha = 0f; typed.visibility = INVISIBLE
            themeBox.alpha = 1f; themeBox.visibility = VISIBLE; themeBox.isEnabled = true
            brand.alpha = 1f; brand.visibility = VISIBLE
            typingShown = false
            return
        }
        typed.text = t
        if (typingShown) return
        typingShown = true
        themeBox.isEnabled = false
        typed.visibility = VISIBLE
        typed.animate().alpha(1f).setDuration(FADE_MS).start()
        themeBox.animate().alpha(0f).setDuration(FADE_MS).withEndAction { if (typingShown) themeBox.visibility = INVISIBLE }.start()
        brand.animate().alpha(0f).setDuration(FADE_MS).withEndAction { if (typingShown) brand.visibility = INVISIBLE }.start()
    }

    /** 👻 सुन रहा है: भूत लाल-सा चमके (रंग-छन्नी, कोई आकृति नहीं बनती) */
    var ghostOn = false
        set(v) {
            field = v
            if (v) ghost.setColorFilter(GHOST_ON, android.graphics.PorterDuff.Mode.SRC_ATOP) else ghost.clearColorFilter()
            if (!v) { ghost.scaleX = 1f; ghost.scaleY = 1f }
        }

    /** बोलने की ज़ोर (rms) पर भूत थोड़ा फूले */
    fun ghostLevel(rms: Float) {
        if (!ghostOn) return
        val s = 1f + (rms.coerceIn(0f, 10f) / 10f) * 0.18f
        ghost.scaleX = s; ghost.scaleY = s
    }

    /** भूत ने अक्षर टाइप किया: वही बटन (अगर है) एक पल दबा दिखे. true = बटन मिला */
    fun ghostTap(ch: String): Boolean {
        val k = keys.firstOrNull { it.key.action == DkAction.CHAR && it.key.label.equals(ch, ignoreCase = true) }
            ?: if (ch == " ") keys.firstOrNull { it.key.action == DkAction.SPACE } else null
        k ?: return false
        wobbleCoil()
        k.showPressedForShot(true)
        k.postDelayed({ k.showPressedForShot(false) }, GHOST_TAP_MS)
        return true
    }

    /** हर बटन पर ऊपर का स्प्रिंग थोड़ा दबकर-हिलकर वापस (घोस्ट मोड वाली कुंडली) */
    fun wobbleCoil() {
        wobbleSign = -wobbleSign
        coilRot.setStartVelocity(wobbleSign * COIL_SPIN).start()
        coilScale.setStartVelocity(-COIL_SQUEEZE).start()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val screenH = resources.displayMetrics.heightPixels
        chassisH = minOf(w * DkKbLayout.CHASSIS_ASPECT, screenH * MAX_CHASSIS_OF_SCREEN).toInt()
        val h = toolbarH + chassisH + bottomH
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            c.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(toolbarH, MeasureSpec.AT_MOST))
        }
        setMeasuredDimension(w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildKeys()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val side = dp(12f).toInt()
        val tb = toolbarH
        themeBox.measure(MeasureSpec.makeMeasureSpec(w / 2, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(tb, MeasureSpec.EXACTLY))
        themeBox.layout(side, 0, side + themeBox.measuredWidth, tb)
        // दाएँ से: 👻 | ⚙ | सब-मिटाओ (हर एक पट्टी जितना ऊँचा, थोड़ा कम चौड़ा)
        val iw = (tb * ICON_W).toInt()
        ghost.layout(w - side - iw, 0, w - side, tb)
        settings.layout(w - side - 2 * iw, 0, w - side - iw, tb)
        clearAll.layout(w - side - 3 * iw, 0, w - side - 2 * iw, tb)
        brand.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(tb, MeasureSpec.EXACTLY))
        val bw = brand.measuredWidth
        // बीच में; बाएँ / दाएँ बटनों से टकराए तो उनके बीच की खाली जगह के बीच
        var bl = (w - bw) / 2
        val minL = side + themeBox.measuredWidth + dp(6f).toInt(); val maxR = w - side - 3 * iw - dp(6f).toInt()
        if (bl < minL || bl + bw > maxR) bl = (minL + maxR - bw) / 2
        brand.layout(bl, 0, bl + bw, tb)
        val tr = w - side - 3 * iw - dp(4f).toInt()
        typed.measure(MeasureSpec.makeMeasureSpec(maxOf(0, tr - side), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(tb, MeasureSpec.EXACTLY))
        typed.layout(side, 0, tr, tb)
        val by = toolbarH + chassisH
        val ib = bottomH
        globe.layout(side, by, side + ib, by + ib)
        mic.layout(w - side - ib, by, w - side, by + ib)
        for (k in keys) {
            val c = k.cell
            k.measure(MeasureSpec.makeMeasureSpec(c.w.toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(c.h.toInt(), MeasureSpec.EXACTLY))
            k.layout(c.left.toInt(), c.top.toInt(), c.right.toInt(), c.bottom.toInt())
        }
    }

    /**
     * 12 दिसंबर 2026 (मालिक: "लैग न करे"): पूरा पीछे का हिस्सा (chassis फ़ोटो + नीचे की पट्टी + मुलायम जोड़ + ऊपर की पट्टी)
     * एक बार इसी नाप की एक तस्वीर में - हर बटन दबने पर सिर्फ़ एक सीधा blit, बड़ी फ़ोटो दोबारा scale नहीं होती.
     */
    private var bg: Bitmap? = null

    private fun buildBackground(w: Int, h: Int): Bitmap? {
        if (w <= 0 || h <= 0) return null
        val b = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        paintBackground(Canvas(b), w.toFloat(), h.toFloat())
        return b
    }

    private fun paintBackground(canvas: Canvas, w: Float, h: Float) {
        canvas.drawColor(baseColor)
        // L1: chassis फ़ोटो (पूरी चौड़ाई)
        chassisSrc.set(0, 0, chassis.width, chassis.height)
        chassisDst.set(0f, toolbarH.toFloat(), w, (toolbarH + chassisH).toFloat())
        canvas.drawBitmap(chassis, chassisSrc, chassisDst, paint)
        // L4 नीचे की पट्टी = फ़ोटो की आख़िरी पंक्ति का मुलायम रंग (बाएँ-दाएँ की रोशनी वैसी) - chassis और पट्टी के बीच कोई रेखा नहीं
        chassisDst.set(0f, (toolbarH + chassisH).toFloat(), w, h)
        canvas.drawBitmap(baseStrip, null, chassisDst, paint)
        // chassis के आख़िरी हिस्से पर पट्टी का रंग धीरे-धीरे चढ़ता - कोई सीधी जोड़-रेखा नहीं
        val fade = dp(FADE_DP)
        val steps = FADE_STEPS
        val bottomY = (toolbarH + chassisH).toFloat()
        for (i in 0 until steps) {
            paint.alpha = 255 * (i + 1) / (steps + 1)
            chassisDst.set(0f, bottomY - fade + fade * i / steps, w, bottomY - fade + fade * (i + 1) / steps)
            canvas.drawBitmap(baseStrip, null, chassisDst, paint)
        }
        paint.alpha = 255
        // L2: off-white पट्टी + #D8D8D8 रेखा
        paint.color = TOOLBAR_BG
        canvas.drawRect(0f, 0f, w, toolbarH.toFloat(), paint)
        paint.color = DIVIDER
        canvas.drawRect(0f, toolbarH - dp(1f), w, toolbarH.toFloat(), paint)
    }

    override fun onDraw(canvas: Canvas) {
        var b = bg
        if (b == null || b.width != width || b.height != height) { b?.recycle(); b = buildBackground(width, height); bg = b }
        if (b != null) canvas.drawBitmap(b, 0f, 0f, null) else paintBackground(canvas, width.toFloat(), height.toFloat())
    }

    /** सब बटन छोड़ो (window छिपी / हटी) */
    fun releaseAll() = keys.forEach { it.reset() }

    private fun rebuildKeys() {
        if (width == 0) return
        keys.forEach { removeView(it) }
        keys.clear()
        val wf = width.toFloat()
        val ch = chassisH.toFloat()
        val dia = DkKbLayout.keyDiameter(wf, ch)
        val unit = wf * (1 - 2 * DkKbLayout.SIDE_PAD) / 10f
        for (cell in DkKbLayout.cells(DkKbLayout.rows(page), wf, toolbarH.toFloat(), ch)) {
            val v = TypewriterKeyView(context, cell, art, serif, this)
            v.diameter = dia
            v.gap = unit - dia
            keys += v
            addView(v)
        }
        refreshLabels()
        requestLayout()
    }

    private fun refreshLabels() {
        for (v in keys) {
            val k = v.key
            v.iconTint = null
            v.icon = null
            when (k.action) {
                DkAction.SHIFT -> {
                    v.icon = icShift
                    v.iconTint = when (shift) { Shift.OFF -> null; Shift.ONCE -> TypewriterKeyView.INK; Shift.LOCK -> CAPS_RED }
                    v.contentDescription = context.getString(R.string.dkkb_shift)
                }
                DkAction.DELETE -> { v.icon = icBack; v.iconTint = Color.WHITE; v.contentDescription = context.getString(R.string.dkkb_delete) }
                DkAction.ENTER -> {
                    val t = enterText
                    if (t == null) v.icon = icEnter else v.label = t
                    v.contentDescription = t ?: context.getString(R.string.dkkb_enter)
                }
                DkAction.PAGE_EMOJI -> { v.icon = icEmoji; v.contentDescription = context.getString(R.string.dkkb_emoji) }
                DkAction.SPACE -> { v.label = ""; v.contentDescription = context.getString(R.string.dkkb_space) }
                DkAction.CHAR -> { v.label = shown(k); v.contentDescription = v.label }
                else -> { v.label = k.label; v.contentDescription = k.label }
            }
        }
    }

    /** बटन पर जो दिखे वही लिखा जाए: Shift / Caps = बड़े अक्षर */
    fun shown(k: DkKey) = if (shift != Shift.OFF && page == DkPage.LETTERS) k.label.uppercase() else k.label

    override fun onKeyDown(v: TypewriterKeyView) {
        wobbleCoil()
        listener.onKeyDown(v.key)
    }

    override fun onKeyFire(v: TypewriterKeyView) = listener.onKey(v.key, shown(v.key))

    /** preview / test: एक बटन दबा हुआ दिखाना */
    fun pressForShot(label: String, on: Boolean = true) {
        keys.firstOrNull { it.key.label == label }?.showPressedForShot(on)
    }

    companion object {
        const val TOOLBAR_DP = 46f
        const val BOTTOM_DP = 38f
        const val TOOLBAR_BG = 0xFFF7F5F0.toInt()
        const val DIVIDER = 0xFFD8D8D8.toInt()
        private const val EDGE_BLUR = 90
        private const val FADE_DP = 12f
        private const val FADE_STEPS = 16
        private const val CAPS_RED = 0xFF8B1A1A.toInt()
        const val BRAND = "DKAI"
        private const val SQUIGGLE_W_DP = 40f
        private const val SQUIGGLE_H_DP = 18f
        /** पट्टी के बटन की चौड़ाई = ऊँचाई × */
        const val ICON_W = 0.9f
        private const val ICON_PAD_DP = 11f
        const val FADE_MS = 160L
        private const val GHOST_TAP_MS = 70L
        private const val GHOST_ON = 0x66C0392B
        private const val COIL_SPIN = 140f
        private const val COIL_SQUEEZE = 2.2f
        /** लैंडस्केप / टैबलेट पर chassis स्क्रीन के 42% से ऊँचा नहीं */
        private const val MAX_CHASSIS_OF_SCREEN = 0.42f
    }
}

/** View को अपनी जगह से हटाए बिना ढूँढना (test) */
internal fun DKTypewriterKeyboardView.keyView(label: String): TypewriterKeyView? = keys.firstOrNull { it.key.label == label }
