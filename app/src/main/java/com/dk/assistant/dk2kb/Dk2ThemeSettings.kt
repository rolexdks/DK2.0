package com.dk.assistant.dk2kb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.dk.assistant.SettingsActivity
import com.dk.assistant.card
import com.dk.assistant.hint
import com.dk.assistant.toast

/**
 * 11 दिसंबर 2026: कीबोर्ड सेटिंग में "थीम" - दो कार्ड (DK कीबोर्ड 1 / DK कीबोर्ड 2). दबाते ही लागू + सहेजा.
 * कीबोर्ड दोबारा चालू नहीं करना पड़ता (वही सेवा, सिर्फ़ उसका view बदलता है - [Dk2Switch]).
 */
/** सेटिंग स्क्रीन से एक line: `Dk2ThemeSettings.add(this)` */
object Dk2ThemeSettings {
    fun add(a: SettingsActivity) = a.secDk2Theme()
}

internal fun SettingsActivity.secDk2Theme() {
    card("थीम", "DK कीबोर्ड 1 या DK कीबोर्ड 2 - दबाते ही बदल जाता है") { box ->
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val cards = ArrayList<Dk2ThemeCard>()
        fun refresh() { val t = Dk2Prefs.theme(this); cards.forEach { it.picked = it.n == t } }
        for (n in 1..2) {
            val ok = n == 1 || Dk2Switch.supported()
            val c = Dk2ThemeCard(this, n, ok) {
                if (!ok) { toast("DK कीबोर्ड 2 के लिए Android 9 या नया चाहिए"); return@Dk2ThemeCard }
                Dk2Switch.select(this, n)
                refresh()
                toast(if (n == 2) "DK कीबोर्ड 2 चालू" else "DK कीबोर्ड 1 चालू")
            }
            cards += c
            row.addView(c, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                val m = (5 * dp).toInt(); setMargins(m, m, m, m)
            })
        }
        refresh()
        box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        hint(box, if (Dk2Switch.supported()) "दोनों \"DK Typewriter Keyboard\" के अंदर हैं - वही कीबोर्ड चालू रखें. DK कीबोर्ड 2 के ऊपर बाएँ बटन से भी थीम बदल सकते हैं."
            else "DK कीबोर्ड 2 के लिए Android 9 या नया ज़रूरी है - इस फ़ोन पर DK कीबोर्ड 1 ही चलेगा.")
    }
}

/** एक थीम कार्ड: छोटी तस्वीर, नाम, चुना हो तो ✓ */
@SuppressLint("ViewConstructor")
class Dk2ThemeCard(c: Context, val n: Int, private val usable: Boolean, private val onPick: () -> Unit) : View(c) {
    private val dp = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private var bmp: Bitmap? = null
    var picked = false
        set(v) { field = v; invalidate() }

    init {
        isClickable = true
        contentDescription = if (n == 2) "DK कीबोर्ड 2" else "DK कीबोर्ड 1"
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (w * 0.62f + 34 * dp).toInt())
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val r = RectF(1.5f * dp, 1.5f * dp, w - 1.5f * dp, height - 1.5f * dp)
        p.style = Paint.Style.FILL
        p.color = Color.WHITE
        c.drawRoundRect(r, 14 * dp, 14 * dp, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = (if (picked) 2.5f else 1f) * dp
        p.color = if (picked) TEAL else 0xFFD5D7DC.toInt()
        c.drawRoundRect(r, 14 * dp, 14 * dp, p)
        val th = RectF(r.left + 7 * dp, r.top + 7 * dp, r.right - 7 * dp, r.top + 7 * dp + (r.width() - 14 * dp) * 0.62f)
        if (n == 1 && bmp == null) bmp = Dk2Thumb.kb1Bitmap(context)
        if (n == 2 && bmp == null && usable) bmp = Dk2Thumb.kb2Bitmap(context, (th.width() * 2.2f).toInt().coerceIn(200, 1080).let { maxOf(it, (360 * dp).toInt()) })
        Dk2Thumb.draw(c, th, n, bmp)
        if (!usable) { p.style = Paint.Style.FILL; p.color = 0x99FFFFFF.toInt(); c.drawRect(th, p) }
        p.style = Paint.Style.FILL
        p.color = if (usable) 0xFF1E2A33.toInt() else 0xFF9AA0A6.toInt()
        p.textSize = 14 * dp
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.LEFT
        val ty = r.bottom - 11 * dp
        c.drawText(if (n == 2) "DK कीबोर्ड 2" else "DK कीबोर्ड 1", r.left + 10 * dp, ty, p)
        if (!usable) {
            p.textSize = 10 * dp; p.typeface = Typeface.DEFAULT; p.textAlign = Paint.Align.RIGHT
            c.drawText("Android 9+ ज़रूरी", r.right - 10 * dp, ty, p)
        } else if (picked) {
            val cx = r.right - 18 * dp; val cy = ty - 5 * dp; val rr = 9 * dp
            p.color = TEAL
            c.drawCircle(cx, cy, rr, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2 * dp; p.color = Color.WHITE; p.strokeCap = Paint.Cap.ROUND
            path.reset(); path.moveTo(cx - rr * 0.45f, cy); path.lineTo(cx - rr * 0.1f, cy + rr * 0.38f); path.lineTo(cx + rr * 0.5f, cy - rr * 0.35f)
            c.drawPath(path, p)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { alpha = 0.85f; return true }
            MotionEvent.ACTION_UP -> { alpha = 1f; performClick(); return true }
            MotionEvent.ACTION_CANCEL -> alpha = 1f
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean { super.performClick(); onPick(); return true }

    private companion object { const val TEAL = 0xFF17A2A0.toInt() }
}
