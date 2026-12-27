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

    /** उभरा बटन; [main] = accent से भरा */
    fun button(a: Activity, t: String, main: Boolean = false, onClick: () -> Unit) = TextView(a).apply {
        text = UiLang.s(t); textSize = 15f; gravity = Gravity.CENTER
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(if (main) ClayTheme.t.onAccent else ClayTheme.t.text)
        background = if (main) Clay.accent(a, 18f) else Clay.chip(a, 18f, 4f, selectable = true)
        minHeight = dp(a, 50f); val p = dp(a, 16f); setPadding(p, dp(a, 10f), p, dp(a, 10f))
        isClickable = true; isFocusable = true
        UiLang.keep(this)
        setOnClickListener { onClick() }
    }

    /** एक पंक्ति में कई विकल्प - चुना हुआ accent से भरा (नीला ✓ नहीं: यह चिप-पट्टी है, सूची नहीं) */
    fun <T> choices(a: Activity, label: String, opts: List<Pair<T, String>>, cur: T, onPick: (T) -> Unit): LinearLayout {
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(a, 10f), 0, 0) }
        col.addView(text(a, label, 13f, bold = true, color = ClayTheme.t.sub))
        val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(a, 6f), 0, 0) }
        val views = ArrayList<TextView>()
        var sel = cur
        fun paint() = views.forEachIndexed { i, v ->
            val on = opts[i].first == sel
            v.background = if (on) Clay.accent(a, 16f) else Clay.chip(a, 16f, 3f, selectable = true)
            v.setTextColor(if (on) ClayTheme.t.onAccent else ClayTheme.t.text)
            v.isSelected = on
            v.contentDescription = UiLang.s(opts[i].second) + if (on) ", " + UiLang.s("चुना हुआ") else ""
        }
        opts.forEachIndexed { i, (k, t) ->
            val v = TextView(a).apply {
                text = UiLang.s(t); textSize = 14f; gravity = Gravity.CENTER; setTypeface(typeface, Typeface.BOLD)
                minHeight = dp(a, 44f); val p = dp(a, 8f); setPadding(p, 0, p, 0)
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
