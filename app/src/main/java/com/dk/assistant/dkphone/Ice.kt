package com.dk.assistant.dkphone

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** "Frosted Ice Glass" डिज़ाइन - हल्का बर्फ़ीला नीला पृष्ठभूमि, पारदर्शी सफ़ेद काँच के कार्ड */
object Ice {
    const val INK = 0xFF14233A.toInt()
    const val INK2 = 0xFF5B6B82.toInt()
    const val GREEN = 0xFF22C55E.toInt()
    const val RED = 0xFFEF4444.toInt()
    const val BLUE = 0xFF3B82F6.toInt()
    const val AMBER = 0xFFF59E0B.toInt()
    const val GLASS = 0x8CFFFFFF.toInt()
    const val GLASS_STRONG = 0xCCFFFFFF.toInt()
    const val EDGE = 0xE6FFFFFF.toInt()

    fun dp(c: Context, v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.resources.displayMetrics)
    fun dpi(c: Context, v: Int) = dp(c, v.toFloat()).toInt()

    fun background(): GradientDrawable = GradientDrawable(GradientDrawable.Orientation.TL_BR,
        intArrayOf(0xFFE6F1FF.toInt(), 0xFFF4F8FE.toInt(), 0xFFDDEBFA.toInt(), 0xFFEEF0FF.toInt()))

    fun glass(c: Context, radius: Float = 22f, fill: Int = GLASS): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(c, radius); setColor(fill); setStroke(dpi(c, 1), EDGE)
    }

    fun pill(c: Context, color: Int, radius: Float = 999f) = GradientDrawable().apply { cornerRadius = dp(c, radius); setColor(color) }

    fun circleBg(color: Int, stroke: Int = 0, strokeW: Int = 0) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL; setColor(color); if (strokeW > 0) setStroke(strokeW, stroke)
    }

    fun ripple(bg: android.graphics.drawable.Drawable) = RippleDrawable(ColorStateList.valueOf(0x3314233A), bg, null)

    fun text(c: Context, s: CharSequence, size: Float = 15f, color: Int = INK, bold: Boolean = false) = TextView(c).apply {
        text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    /** गोल बटन (आइकन + नीचे नाम) */
    fun roundButton(c: Context, icon: Int, label: String?, bg: Int = GLASS_STRONG, tint: Int = INK, size: Int = 62, onClick: (View) -> Unit): LinearLayout {
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val iv = ImageView(c).apply {
            setImageResource(icon); imageTintList = ColorStateList.valueOf(tint)
            val p = dpi(c, size / 4); setPadding(p, p, p, p)
            background = ripple(circleBg(bg, EDGE, dpi(c, 1)))
            setOnClickListener(onClick); contentDescription = label
            if (Build.VERSION.SDK_INT >= 21) elevation = dp(c, 2f)
        }
        col.addView(iv, LinearLayout.LayoutParams(dpi(c, size), dpi(c, size)))
        if (label != null) col.addView(text(c, label, 12f, INK2).apply { gravity = Gravity.CENTER; setPadding(0, dpi(c, 6), 0, 0) })
        return col
    }

    fun icon(c: Context, res: Int, tint: Int = INK, sizeDp: Int = 24) = ImageView(c).apply {
        setImageResource(res); imageTintList = ColorStateList.valueOf(tint)
        layoutParams = LinearLayout.LayoutParams(dpi(c, sizeDp), dpi(c, sizeDp))
    }

    fun circle(src: Bitmap, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val s = min(src.width, src.height)
        val sr = Rect((src.width - s) / 2, (src.height - s) / 2, (src.width + s) / 2, (src.height + s) / 2)
        cv.drawCircle(size / 2f, size / 2f, size / 2f, p)
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        cv.drawBitmap(src, sr, Rect(0, 0, size, size), p)
        return out
    }

    /** नाम से स्थिर रंग (अक्षर वाले गोले के लिए) */
    fun tintFor(key: String): IntArray {
        val sets = listOf(
            intArrayOf(0xFF60A5FA.toInt(), 0xFF2563EB.toInt()), intArrayOf(0xFF34D399.toInt(), 0xFF059669.toInt()),
            intArrayOf(0xFFF472B6.toInt(), 0xFFDB2777.toInt()), intArrayOf(0xFFA78BFA.toInt(), 0xFF7C3AED.toInt()),
            intArrayOf(0xFFFBBF24.toInt(), 0xFFD97706.toInt()), intArrayOf(0xFF22D3EE.toInt(), 0xFF0891B2.toInt()),
        )
        return sets[abs(key.hashCode()) % sets.size]
    }

    fun styleWindow(a: Activity) {
        a.window.statusBarColor = Color.TRANSPARENT
        a.window.navigationBarColor = 0xFFEAF2FC.toInt()
        @Suppress("DEPRECATION")
        a.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            (if (Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0) or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        a.window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
    }

    fun statusInset(c: Context): Int {
        val id = c.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) c.resources.getDimensionPixelSize(id) else dpi(c, 24)
    }
}

/** पीछे धीरे तैरते धुंधले बर्फ़ीले गोले */
class IceBackdrop(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 14000; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE; interpolator = LinearInterpolator()
        addUpdateListener { t = it.animatedValue as Float; invalidate() }
    }
    init { background = Ice.background() }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    private fun blob(cv: Canvas, x: Float, y: Float, r: Float, color: Int) {
        p.shader = RadialGradient(x, y, r, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
        cv.drawCircle(x, y, r, p)
    }
    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val m = max(w, h)
        blob(cv, w * (0.15f + 0.1f * t), h * 0.12f, m * 0.45f, 0x6693C5FD)
        blob(cv, w * (0.9f - 0.12f * t), h * (0.35f + 0.08f * t), m * 0.4f, 0x55A5F3FC)
        blob(cv, w * (0.3f + 0.2f * t), h * 0.85f, m * 0.5f, 0x55C4B5FD)
        blob(cv, w * 0.8f, h * (0.9f - 0.1f * t), m * 0.3f, 0x44BAE6FD)
    }
}

/** गोल फ़ोटो / नाम के अक्षर, चाहें तो धड़कते छल्ले */
class AvatarView(c: Context) : View(c) {
    private var bmp: Bitmap? = null
    private var initials = ""
    private var colors = Ice.tintFor("")
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private var phase = 0f
    var ringColor = 0xFF60A5FA.toInt()
    private var anim: ValueAnimator? = null
    var pulse = false
        set(v) { field = v; if (v) startPulse() else { anim?.cancel(); anim = null; invalidate() } }

    fun set(b: Bitmap?, name: String?, number: String?) {
        bmp = b; initials = PhoneRules.initials(name, number); colors = Ice.tintFor(name ?: number ?: ""); invalidate()
    }

    private fun startPulse() {
        if (anim != null) return
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1800; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { phase = it.animatedValue as Float; invalidate() }
            if (isAttachedToWindow) start()
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim?.start() }
    override fun onDetachedFromWindow() { anim?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(cv: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val full = min(width, height) / 2f
        val r = if (pulse) full * 0.70f else full
        if (pulse) {
            for (k in 0 until 3) {
                val f = (phase + k / 3f) % 1f
                p.shader = null; p.style = Paint.Style.FILL
                p.color = (ringColor and 0x00FFFFFF) or (((1f - f) * 90).toInt() shl 24)
                cv.drawCircle(cx, cy, r + (full - r) * f, p)
            }
        }
        // काँच का किनारा
        p.shader = null; p.color = Ice.EDGE; cv.drawCircle(cx, cy, r + Ice.dp(context, 3f), p)
        val b = bmp
        if (b != null) {
            val sz = (r * 2).toInt().coerceAtLeast(1)
            cv.drawBitmap(Ice.circle(b, sz), cx - r, cy - r, null)
        } else {
            p.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, colors[0], colors[1], Shader.TileMode.CLAMP)
            cv.drawCircle(cx, cy, r, p); p.shader = null
            tp.textSize = r * 0.72f
            cv.drawText(initials, cx, cy - (tp.descent() + tp.ascent()) / 2, tp)
        }
    }
}

/**
 * स्वाइप स्लाइडर: बीच का अंगूठा - बाएँ खींचो = कॉल काटो (लाल), दाएँ = उठाओ (हरा)।
 */
class SwipeAnswerView(c: Context, private val onAnswer: () -> Unit, private val onDecline: () -> Unit) : FrameLayout(c) {
    private val thumb = ImageView(c)
    private var downX = 0f
    private var done = false
    private val hint = ValueAnimator.ofFloat(-1f, 1f).apply {
        duration = 1400; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
        addUpdateListener { if (!dragging && !done) thumb.translationX = (it.animatedValue as Float) * Ice.dp(c, 10f) }
    }
    private var dragging = false

    init {
        background = Ice.glass(c, 999f, 0x99FFFFFF.toInt())
        val h = Ice.dpi(c, 76)
        val left = LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL; orientation = LinearLayout.HORIZONTAL
            addView(ImageView(c).apply { setImageResource(com.dk.assistant.R.drawable.dkp_call_end); imageTintList = ColorStateList.valueOf(Color.WHITE)
                val p = Ice.dpi(c, 14); setPadding(p, p, p, p); background = Ice.circleBg(Ice.RED) }, LinearLayout.LayoutParams(Ice.dpi(c, 60), Ice.dpi(c, 60)))
            addView(Ice.text(c, "  काटें", 13f, Ice.RED, true))
        }
        val right = LinearLayout(c).apply {
            gravity = Gravity.CENTER_VERTICAL; orientation = LinearLayout.HORIZONTAL
            addView(Ice.text(c, "उठाएँ  ", 13f, 0xFF15803D.toInt(), true))
            addView(ImageView(c).apply { setImageResource(com.dk.assistant.R.drawable.dkp_call); imageTintList = ColorStateList.valueOf(Color.WHITE)
                val p = Ice.dpi(c, 14); setPadding(p, p, p, p); background = Ice.circleBg(Ice.GREEN) }, LinearLayout.LayoutParams(Ice.dpi(c, 60), Ice.dpi(c, 60)))
        }
        addView(left, LayoutParams(LayoutParams.WRAP_CONTENT, h, Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = Ice.dpi(c, 8) })
        addView(right, LayoutParams(LayoutParams.WRAP_CONTENT, h, Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = Ice.dpi(c, 8) })
        thumb.setImageResource(com.dk.assistant.R.drawable.dkp_call)
        thumb.imageTintList = ColorStateList.valueOf(Ice.BLUE)
        val p = Ice.dpi(c, 16); thumb.setPadding(p, p, p, p)
        thumb.background = Ice.circleBg(Color.WHITE, 0xFFBFDBFE.toInt(), Ice.dpi(c, 2)); thumb.elevation = Ice.dp(c, 6f)
        thumb.contentDescription = "खींचें: बाएँ काटें, दाएँ उठाएँ"
        addView(thumb, LayoutParams(Ice.dpi(c, 64), Ice.dpi(c, 64), Gravity.CENTER))
        minimumHeight = Ice.dpi(c, 80)
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); hint.start() }
    override fun onDetachedFromWindow() { hint.cancel(); super.onDetachedFromWindow() }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (done) return false
        val lim = width / 2f - thumb.width / 2f - Ice.dp(context, 6f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dragging = true; downX = e.x - thumb.translationX; parent?.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_MOVE -> {
                val dx = (e.x - downX).coerceIn(-lim, lim); thumb.translationX = dx
                val f = abs(dx) / lim
                thumb.imageTintList = ColorStateList.valueOf(if (dx > 0) blend(Ice.BLUE, Ice.GREEN, f) else blend(Ice.BLUE, Ice.RED, f))
                thumb.rotation = if (dx < 0) 135f * f else 0f
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                val dx = thumb.translationX
                when {
                    dx > lim * 0.6f -> { done = true; thumb.animate().translationX(lim).setDuration(120).start(); onAnswer() }
                    dx < -lim * 0.6f -> { done = true; thumb.animate().translationX(-lim).setDuration(120).start(); onDecline() }
                    else -> { thumb.animate().translationX(0f).rotation(0f).setDuration(200).start(); thumb.imageTintList = ColorStateList.valueOf(Ice.BLUE) }
                }
            }
        }
        return true
    }

    fun reset() { done = false; thumb.translationX = 0f; thumb.rotation = 0f; thumb.imageTintList = ColorStateList.valueOf(Ice.BLUE) }

    private fun blend(a: Int, b: Int, f: Float): Int {
        val t = f.coerceIn(0f, 1f)
        return Color.rgb((Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(), (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())
    }
}
