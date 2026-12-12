package com.dk.assistant.dkkb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.dk.assistant.R
import com.dk.assistant.typewriter.TwLang
import com.dk.assistant.typewriter.TwPrefs

/**
 * 12 दिसंबर 2026 (मालिक: "KB2 में भाषा चेंज नहीं हो पा रहा - भाषा भी चेंज हो"): ऊपर "English ⌄" टैप = यह पन्ना.
 * हर भाषा (English, हिंदी, मराठी, Hinglish, ગુજરાતી, বাংলা, ਪੰਜਾਬੀ) का असली गोली-बटन (key_pill_normal.png);
 * चुनी = KB1 वाली ही सेटिंग ([TwPrefs.setLang]) में, चालू भाषाओं में न हो तो जुड़ जाती है (🌐 से बारी-बारी).
 */
@SuppressLint("ViewConstructor")
class DkLangPanel(context: Context, private val serif: Typeface?, private val cb: Cb) : ScrollView(context) {
    interface Cb {
        fun picked(l: TwLang)
        fun phoneKeyboards()
        fun close()
    }

    private val dp = resources.displayMetrics.density
    private fun px(v: Float) = (v * dp).toInt()
    private val box = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(14f), px(6f), px(14f), px(12f))
    }
    val buttons: Map<TwLang, TextView>

    init {
        setBackgroundColor(DKTypewriterKeyboardView.TOOLBAR_BG)
        isFillViewport = true
        isClickable = true
        addView(box, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(48f)
            addView(text(context.getString(R.string.dkkb_lang_title), 17f, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(text("✕", 19f).apply {
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.key_round_normal)
                contentDescription = context.getString(R.string.dkkb_panel_close)
                isClickable = true
                setOnClickListener { cb.close() }
            }, LinearLayout.LayoutParams(px(40f), px(40f)))
        })
        val m = LinkedHashMap<TwLang, TextView>()
        TwLang.values().toList().chunked(2).forEach { pair ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            pair.forEach { l ->
                val b = pill(l.title) { choose(l) }
                m[l] = b
                row.addView(b, LinearLayout.LayoutParams(0, px(PILL_H_DP), 1f).apply { setMargins(px(4f), px(4f), px(4f), px(4f)) })
            }
            if (pair.size == 1) row.addView(pill(context.getString(R.string.dkkb_lang_phone)) { cb.phoneKeyboards() },
                LinearLayout.LayoutParams(0, px(PILL_H_DP), 1f).apply { setMargins(px(4f), px(4f), px(4f), px(4f)) })
            box.addView(row)
        }
        buttons = m
        refresh()
    }

    fun refresh() {
        val cur = TwPrefs.lang(context)
        buttons.forEach { (l, b) ->
            val on = l == cur
            b.text = l.title + if (on) " ✓" else ""
            b.typeface = if (on) Typeface.create(serif, Typeface.BOLD) else serif
        }
    }

    /** भाषा चुनी: चालू सूची में जोड़ो (न हो तो), अभी की भाषा बनाओ */
    fun choose(l: TwLang) {
        val on = TwPrefs.langs(context)
        if (l !in on) TwPrefs.setLangs(context, on + l)
        TwPrefs.setLang(context, l)
        refresh()
        cb.picked(l)
    }

    private fun text(s: String, sp: Float = 15f, bold: Boolean = false) = TextView(context).apply {
        text = s
        setTextColor(TypewriterKeyView.INK)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        typeface = if (bold) Typeface.create(serif, Typeface.BOLD) else serif
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun pill(s: String, onTap: () -> Unit) = text(s, 15f).apply {
        gravity = Gravity.CENTER
        setBackgroundResource(R.drawable.key_pill_normal)
        isClickable = true
        setOnClickListener { onTap() }
    }

    companion object {
        private const val PILL_H_DP = 46f
    }
}
