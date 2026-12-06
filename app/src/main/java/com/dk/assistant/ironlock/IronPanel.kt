package com.dk.assistant.ironlock

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.dk.assistant.NeonPinPad

/**
 * 6 दिसंबर 2026 (मालिक): आयरन लॉक की पूरी स्क्रीन - ऊपर से नीचे:
 * इमरजेंसी बैज ("इमरजेंसी: 5/5") • बड़ा "DK आयरन लॉक" • चलता काउंटडाउन • "इमरजेंसी उपयोग" • (छोटे: सीक्रेट पिन / पहेली) • "फ़ोन करें".
 * अलग रंग (गहरा लोहा-लाल). ओवरले ([IronOverlay]) और Device Owner वाली [IronLockActivity] दोनों यही इस्तेमाल करते हैं.
 * बैक बटन यहीं खा लिया जाता है.
 */
@SuppressLint("ViewConstructor")
class IronPanel(context: Context) : FrameLayout(context) {
    private val d = resources.displayMetrics.density
    private val main = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
    private val badge = text("", 15f, Color.WHITE, bold = true).apply {
        background = round(0x33FFFFFF, 18f); val p = (14 * d).toInt(); setPadding(p, (6 * d).toInt(), p, (6 * d).toInt())
    }
    private val count = text("--:--:--", 54f, Color.WHITE, bold = true).apply { typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
    private val sub = text("फ़ोन इतने समय बाद खुलेगा", 15f, 0xCCFFFFFF.toInt())
    private val emgBtn = btn("इमरजेंसी उपयोग", 0xFFF59E0B.toInt(), 0xFF1F1300.toInt())
    private val puzzleLink = text("पहेलियाँ हल करके जल्दी खोलें", 14f, 0xFFFDE68A.toInt()).apply { setPadding(0, (10 * d).toInt(), 0, (4 * d).toInt()) }
    private val pinLink = text("सीक्रेट पिन", 13f, 0x99FFFFFF.toInt()).apply { setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt()) }
    private val callBtn = btn("फ़ोन करें", 0xFF22C55E.toInt(), Color.WHITE)
    private val page = FrameLayout(context)
    private var last: IronLock.State? = null

    var onEmergency: (() -> Unit)? = null
    var onCall: (() -> Unit)? = null
    var onPin: ((String, NeonPinPad, TextView) -> Unit)? = null
    var onPuzzleDone: (() -> Unit)? = null

    init {
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF2A0A0A.toInt(), 0xFF5B1010.toInt(), 0xFF111827.toInt()))
        isClickable = true; isFocusable = true; isFocusableInTouchMode = true
        val p = (22 * d).toInt(); main.setPadding(p, (40 * d).toInt(), p, (28 * d).toInt())
        main.addView(badge, LinearLayout.LayoutParams(-2, -2))
        main.addView(text("DK आयरन लॉक", 34f, Color.WHITE, bold = true).apply { setPadding(0, (22 * d).toInt(), 0, 0); letterSpacing = 0.04f })
        main.addView(View(context), LinearLayout.LayoutParams(1, 0, 1f))
        main.addView(count)
        main.addView(sub)
        main.addView(View(context), LinearLayout.LayoutParams(1, 0, 1f))
        main.addView(emgBtn, LinearLayout.LayoutParams(-1, (58 * d).toInt()))
        main.addView(puzzleLink)
        main.addView(pinLink)
        main.addView(callBtn, LinearLayout.LayoutParams(-1, (58 * d).toInt()).apply { topMargin = (8 * d).toInt() })
        addView(main, LayoutParams(-1, -1))
        addView(page, LayoutParams(-1, -1))
        page.visibility = View.GONE
        emgBtn.setOnClickListener { onEmergency?.invoke() }
        callBtn.setOnClickListener { onCall?.invoke() }
        pinLink.setOnClickListener { showPin() }
        puzzleLink.setOnClickListener { showPuzzles() }
    }

    /** बैक / होम वाली key यहीं रुकती है */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) back()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun back() { if (page.visibility == View.VISIBLE) showMain() }

    fun update(s: IronLock.State) {
        last = s
        badge.text = IronRules.badge(s.emgLeft, s.emgMax)
        count.text = IronRules.clock(s.left)
        val can = s.emgLeft > 0
        emgBtn.isEnabled = can; emgBtn.alpha = if (can) 1f else 0.4f
        emgBtn.text = if (can) "इमरजेंसी उपयोग (${s.emgLeft} बचे)" else "आज के इमरजेंसी उपयोग खत्म"
        puzzleLink.visibility = if (s.puzzle) View.VISIBLE else View.GONE
    }

    fun showMain() { page.removeAllViews(); page.visibility = View.GONE; main.visibility = View.VISIBLE }

    private fun showPage(v: View) {
        page.removeAllViews()
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; val p = (20 * d).toInt(); setPadding(p, (36 * d).toInt(), p, p) }
        box.addView(v, LinearLayout.LayoutParams(-1, -2))
        box.addView(text("← वापस", 15f, 0xCCFFFFFF.toInt()).apply { setPadding(0, (18 * d).toInt(), 0, 0); setOnClickListener { showMain() } })
        page.addView(ScrollView(context).apply { isFillViewport = true; addView(box) }, LayoutParams(-1, -1))
        page.visibility = View.VISIBLE; main.visibility = View.GONE
    }

    private fun showPin() {
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val msg = text("सीक्रेट इमरजेंसी पिन डालें", 17f, Color.WHITE, bold = true).apply { minLines = 2 }
        box.addView(msg)
        val pad = NeonPinPad(context, autoLen = 0)
        pad.onDone = { p -> onPin?.invoke(p, pad, msg) }
        box.addView(pad, LinearLayout.LayoutParams((300 * d).toInt(), -2))
        showPage(box)
    }

    private fun showPuzzles() {
        if (last?.puzzle != true) return
        showPage(IronPuzzles(context) { onPuzzleDone?.invoke() })
    }

    private fun text(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = t; textSize = size; setTextColor(color); gravity = Gravity.CENTER
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun round(color: Int, r: Float) = GradientDrawable().apply { setColor(color); cornerRadius = r * d }

    private fun btn(t: String, bg: Int, fgc: Int) = Button(context).apply {
        text = t; isAllCaps = false; textSize = 18f; setTextColor(fgc); typeface = Typeface.DEFAULT_BOLD
        background = round(bg, 29f); stateListAnimator = null
    }
}
