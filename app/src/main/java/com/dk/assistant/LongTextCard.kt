package com.dk.assistant

import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 30 नवंबर 2026 (मालिक): चैट में लंबा जवाब ([LongText.isLong]) = पूरा टेक्स्ट नहीं; यह कार्ड - शीर्षक, "यह काफ़ी लंबा है…",
 * छोटा हिस्सा, और "डॉक में खोलो" / "फ़ाइल में सेव करो" / "दोनों". सामान्य चैट, DK कंप्यूटर और DKAI चैट - तीनों यही लेते हैं.
 */
object LongTextCard {
    fun build(c: Context, text: String, maxW: Int): View {
        val dp = c.resources.displayMetrics.density
        val title = LongText.title(text)
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundResource(R.drawable.glass_bubble_dk)
            val ph = (14 * dp).toInt(); val pv = (12 * dp).toInt(); setPadding(ph, pv, ph, pv)
            minimumWidth = (maxW * 0.6f).toInt()
        }
        box.addView(TextView(c).apply {
            this.text = title; textSize = 16f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt()); maxLines = 2; this.maxWidth = maxW
        })
        box.addView(TextView(c).apply {
            this.text = UiLang.s(LongText.SAY) + "\n" + UiLang.s("(लगभग ${LongText.words(text)} शब्द)")
            textSize = 13.5f; setTextColor(0xFFFFE0A3.toInt()); setPadding(0, (6 * dp).toInt(), 0, (6 * dp).toInt()); this.maxWidth = maxW
        })
        box.addView(TextView(c).apply {
            this.text = LongText.preview(text); textSize = 14f; setTextColor(0xCCFFFFFF.toInt()); setLineSpacing(0f, 1.2f); setTextIsSelectable(true); this.maxWidth = maxW
        })
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, (10 * dp).toInt(), 0, 0) }
        fun btn(t: String, accent: Boolean, go: () -> Unit) = Button(c).apply {
            this.text = UiLang.s(t); isAllCaps = false; textSize = 13.5f; setTextColor(0xFFFFFFFF.toInt())
            setBackgroundResource(if (accent) R.drawable.btn_accent else R.drawable.glass_pill)
            minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
            val ph = (14 * dp).toInt(); setPadding(ph, (6 * dp).toInt(), ph, (6 * dp).toInt())
            setOnClickListener { try { go() } catch (e: Exception) { Quiet.note(e); UiLang.toast(c, "नहीं खुल पाया", android.widget.Toast.LENGTH_SHORT).show() } }
        }
        fun lp() = LinearLayout.LayoutParams(-2, (42 * dp).toInt()).apply { marginEnd = (8 * dp).toInt() }
        row.addView(btn("डॉक में खोलो", true) { LongTextActivity.open(c, text, title, LongText.Choice.DOC) }, lp())
        row.addView(btn("फ़ाइल में सेव करो", false) { LongTextActivity.open(c, text, title, LongText.Choice.FILE) }, lp())
        row.addView(btn("दोनों", false) { LongTextActivity.open(c, text, title, LongText.Choice.BOTH) }, lp())
        box.addView(HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(row) })
        return box
    }

    /** आपने पहले से बताया था (डॉक / फ़ाइल / दोनों, pdf / word / txt) = पूछे बिना वही - एक जवाब पर एक बार */
    private val acted = java.util.Collections.synchronizedSet(HashSet<Long>())

    fun autoAct(c: Context, text: String, msgTime: Long, userAsk: String, now: Long = System.currentTimeMillis()): Boolean {
        val ch = LongText.choiceFrom(userAsk) ?: return false
        if (now - msgTime > 90_000 || !acted.add(msgTime)) return false
        DKLog.d("लंबा टेक्स्ट: आपने पहले बताया (${ch.name}) - सीधे वही")
        LongTextActivity.open(c, text, LongText.title(text), ch, LongText.formatFrom(userAsk))
        return true
    }
}
