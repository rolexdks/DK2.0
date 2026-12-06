package com.dk.assistant.ironlock

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.dk.assistant.NeonPinPad
import kotlin.random.Random

/**
 * 6 दिसंबर 2026 (मालिक): जल्दी खोलने की 6 पहेलियाँ - एक के बाद एक, सब पूरी = [onDone].
 * 1 मैथ (3 सवाल) • 2 याददाश्त (6 अंक) • 3 टाइपिंग (वाक्य) • 4 30 बार टैप • 5 1-9 क्रम से • 6 उल्टा नंबर.
 * गलत जवाब = वही पहेली नए सवाल से. "वापस" = शुरू से ([IronPanel]).
 */
@SuppressLint("ViewConstructor")
class IronPuzzles(context: Context, private val onDone: () -> Unit) : LinearLayout(context) {
    private val d = resources.displayMetrics.density
    private val head = tv("", 14f, 0xFFFDE68A.toInt(), true)
    private val title = tv("", 20f, Color.WHITE, true)
    private val msg = tv("", 15f, 0xDDFFFFFF.toInt())
    private val body = LinearLayout(context).apply { orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
    private var step = 0

    init {
        orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        addView(head); addView(title); addView(msg.apply { setPadding(0, (8 * d).toInt(), 0, (12 * d).toInt()) })
        addView(body, LayoutParams(-1, -2))
        show()
    }

    private fun show() {
        body.removeAllViews()
        head.text = "पहेली ${step + 1}/$TOTAL"
        when (step) {
            0 -> math(0)
            1 -> memory()
            2 -> typing()
            3 -> taps()
            4 -> order()
            5 -> reverse()
            else -> onDone()
        }
    }

    private fun next() { step++; show() }

    private fun pad(onPin: (String, NeonPinPad) -> Unit) {
        val p = NeonPinPad(context, maxLen = 12, autoLen = 0)
        p.onDone = { s -> onPin(s, p) }
        body.addView(p, LayoutParams((300 * d).toInt(), -2))
    }

    private fun math(done: Int) {
        body.removeAllViews()
        val a = Random.nextInt(12, 49); val b = Random.nextInt(3, 9); val c = Random.nextInt(10, 99)
        title.text = "मैथ (${done + 1}/3)"
        msg.text = "$a × $b + $c = ?"
        pad { s, p ->
            if (s.toIntOrNull() == a * b + c) { p.grant(); if (done + 1 >= 3) next() else math(done + 1) }
            else { p.reject(); msg.text = "गलत - नया सवाल"; body.postDelayed({ math(done) }, WRONG_MS) }
        }
    }

    private fun memory() {
        val n = (1..6).joinToString("") { Random.nextInt(0, 10).toString() }
        title.text = "याददाश्त"
        msg.text = "यह नंबर याद करें: $n"
        body.postDelayed({
            if (step != 1) return@postDelayed
            msg.text = "अब वही नंबर डालें"
            pad { s, p -> if (s == n) { p.grant(); next() } else { p.reject(); msg.text = "गलत"; body.postDelayed({ show() }, WRONG_MS) } }
        }, SHOW_MS)
    }

    private fun typing() {
        val line = LINES.random()
        title.text = "टाइपिंग"
        msg.text = "बिल्कुल यही लिखें:\n\"$line\""
        val e = EditText(context).apply {
            setTextColor(Color.WHITE); setHintTextColor(0x88FFFFFF.toInt()); hint = "यहाँ लिखें"; textSize = 17f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            background = round(0x33FFFFFF); val p = (12 * d).toInt(); setPadding(p, p, p, p)
        }
        body.addView(e, LayoutParams(-1, -2))
        body.addView(btn("जाँचें") {
            if (norm(e.text.toString()) == norm(line)) {
                (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(e.windowToken, 0)
                next()
            } else msg.text = "मेल नहीं खाया - बिल्कुल यही लिखें:\n\"$line\""
        }, LayoutParams(-1, (52 * d).toInt()).apply { topMargin = (10 * d).toInt() })
        e.requestFocus()
    }

    private fun taps() {
        title.text = "$TAPS बार टैप करें"
        var n = 0
        msg.text = "0/$TAPS"
        body.addView(btn("टैप") { n++; msg.text = "$n/$TAPS"; if (n >= TAPS) next() }, LayoutParams((200 * d).toInt(), (200 * d).toInt()))
    }

    private fun order() {
        title.text = "1 से 9 तक क्रम से दबाएँ"
        msg.text = "गलत दबाया = फिर से 1 से"
        var want = 1
        val g = GridLayout(context).apply { columnCount = 3 }
        (1..9).shuffled().forEach { k ->
            val b = btn(k.toString()) {}
            b.setOnClickListener {
                if (k == want) { b.alpha = 0.3f; b.isEnabled = false; want++; if (want > 9) next() }
                else { msg.text = "गलत - फिर से 1 से"; body.postDelayed({ if (step == 4) show() }, WRONG_MS) }
            }
            g.addView(b, GridLayout.LayoutParams().apply { width = (84 * d).toInt(); height = (84 * d).toInt(); setMargins((6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt(), (6 * d).toInt()) })
        }
        body.addView(g, LayoutParams(-2, -2))
    }

    private fun reverse() {
        val n = (1..5).joinToString("") { Random.nextInt(1, 10).toString() }
        title.text = "उल्टा नंबर"
        msg.text = "$n को उल्टा करके डालें"
        pad { s, p -> if (s == n.reversed()) { p.grant(); next() } else { p.reject(); msg.text = "गलत - नया नंबर"; body.postDelayed({ show() }, WRONG_MS) } }
    }

    /** कीबोर्ड का फ़र्क (नुक़्ता, चंद्रबिंदु, खाली जगह) गलत न गिने */
    private fun norm(s: String) = s.trim().replace("\u093C", "").replace('ँ', 'ं').replace(Regex("\\s+"), " ")

    private fun tv(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = t; textSize = size; setTextColor(color); gravity = Gravity.CENTER; if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun round(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = 16 * d }

    private fun btn(t: String, click: () -> Unit) = Button(context).apply {
        text = t; isAllCaps = false; textSize = 20f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        background = round(0x44FFFFFF); stateListAnimator = null
        setOnClickListener { click() }
    }

    companion object {
        const val TOTAL = 6
        const val TAPS = 30
        private const val WRONG_MS = 700L
        private const val SHOW_MS = 3_000L
        private val LINES = listOf(
            "मैं अपना समय सही काम में लगाऊँगा",
            "फ़ोन बाद में, पहले मेरा काम",
            "थोड़ा सब्र रखो सब ठीक होगा",
            "आज का काम आज ही पूरा करूँगा"
        )
    }
}
