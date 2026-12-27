package com.dk.assistant.games

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.dk.assistant.UiLang
import com.dk.assistant.ui.Clay
import com.dk.assistant.ui.ClayTheme

/** Game Hub के छोटे UI टुकड़े - ऐप वाला Clay रूप (रंग / गोलाई / उभार थीम के साथ) */
internal object GameUi {
    fun dp(a: Activity, v: Float) = (v * a.resources.displayMetrics.density + 0.5f).toInt()

    fun text(a: Activity, t: String, size: Float, bold: Boolean = false, color: Int = ClayTheme.t.text) = TextView(a).apply {
        text = UiLang.s(t); textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        UiLang.keep(this)
    }

    /**
     * उभरा बटन; [main] = accent से भरा (काम वाला: खेलें / योजना दिखाओ).
     * 27 दिसंबर 2026 (मालिक: "सभी बटनों का आकार, गोलाई, छाया 'with friend' जैसी; पीछे चौकोर घेरा / धुँधली चमक नहीं; दबाने पर
     * सिर्फ़ रंग ज़रा गहरा"): नीला मुख्य बटन = साझा [Clay.accent] (मुलायम), बाकी = दबा हुआ chip.
     */
    fun button(a: Activity, t: String, main: Boolean = false, onClick: () -> Unit) = TextView(a).apply {
        text = UiLang.s(t); textSize = 15f; gravity = Gravity.CENTER
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(if (main) ClayTheme.t.onAccent else ClayTheme.t.text)
        background = if (main) Clay.accent(a, 18f, 4f) else Clay.chip(a, 18f, 4f)
        minHeight = dp(a, 50f); val p = dp(a, 16f); setPadding(p, dp(a, 10f), p, dp(a, 10f))
        isClickable = true; isFocusable = true
        UiLang.keep(this)
        setOnClickListener { onClick() }
    }

    /**
     * एक पंक्ति में कई विकल्प (DK के साथ / दोस्त के साथ, आसान / मध्यम / कठिन).
     * 27 दिसंबर 2026 (मालिक: "ये चयन हैं - नीला भराव हटाकर धँसा डिब्बा और निशान"): हर विकल्प एक जैसा chip, दाईं ओर धँसा
     * चौकोर खाना, ✓ सिर्फ़ चुने पर. लंबा नाम अगली पंक्ति में (कटे नहीं).
     */
    fun <T> choices(a: Activity, label: String, opts: List<Pair<T, String>>, cur: T, onPick: (T) -> Unit): LinearLayout {
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(a, 10f), 0, 0) }
        col.addView(text(a, label, 13f, bold = true, color = ClayTheme.t.sub))
        val row = FitRow(a, dp(a, 8f)).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(a, 6f), 0, 0) }
        val views = ArrayList<TextView>()
        var sel = cur
        fun paint() = views.forEachIndexed { i, v ->
            val on = opts[i].first == sel
            v.background = Clay.chip(a, 16f, 3f)
            v.setTextColor(ClayTheme.t.text)
            v.setCompoundDrawablesRelative(null, null, Clay.tick(a, on), null)
            v.isSelected = on
            v.contentDescription = UiLang.s(opts[i].second) + if (on) ", " + UiLang.s("चुना हुआ") else ""
        }
        opts.forEachIndexed { i, (k, t) ->
            val v = TextView(a).apply {
                text = UiLang.s(t); textSize = 14f; gravity = Gravity.CENTER; setTypeface(typeface, Typeface.BOLD)
                minHeight = dp(a, 48f); val p = dp(a, 10f); setPadding(p, dp(a, 8f), p, dp(a, 8f))
                compoundDrawablePadding = dp(a, 6f)
                isClickable = true; isFocusable = true
                UiLang.keep(this)
                setOnClickListener { sel = k; paint(); onPick(k) }
            }
            views.add(v)
            row.addView(v, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = dp(a, 8f) })
        }
        paint()
        col.addView(row)
        return col
    }

    fun gap(a: Activity, h: Float) = View(a).apply { layoutParams = LinearLayout.LayoutParams(1, dp(a, h)) }
}

/**
 * 27 दिसंबर 2026 (मालिक: "लिखावट कार्ड से बाहर / कटे नहीं"; बड़े अक्षर पर "Medium" "Mediu m" बनकर टूट रहा था):
 * बराबर हिस्से में किसी विकल्प का सबसे लंबा शब्द + ✓ डिब्बा न समाए, तो विकल्प एक के नीचे एक (पूरी चौड़ाई).
 */
internal class FitRow(c: android.content.Context, private val gapPx: Int) : LinearLayout(c) {
    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws) - paddingLeft - paddingRight
        if (MeasureSpec.getMode(ws) != MeasureSpec.UNSPECIFIED && childCount > 1) {
            val share = (w - gapPx * (childCount - 1)) / childCount
            val stack = (0 until childCount).any { i -> needs(getChildAt(i) as? TextView) > share }
            val o = if (stack) VERTICAL else HORIZONTAL
            if (o != orientation) {
                orientation = o
                for (i in 0 until childCount) getChildAt(i).layoutParams = LayoutParams(if (stack) -1 else 0, -2, if (stack) 0f else 1f).apply {
                    if (i > 0) { if (stack) topMargin = gapPx else marginStart = gapPx }
                }
            }
        }
        super.onMeasure(ws, hs)
    }

    private fun needs(v: TextView?): Int {
        v ?: return 0
        val word = v.text.toString().split(Regex("\\s+")).maxOfOrNull { v.paint.measureText(it) } ?: 0f
        return (word + v.totalPaddingStart + v.totalPaddingEnd).toInt() + 2   // totalPadding = padding + ✓ डिब्बा
    }
}
