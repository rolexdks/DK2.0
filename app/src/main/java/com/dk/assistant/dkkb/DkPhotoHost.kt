package com.dk.assistant.dkkb

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.dk.assistant.R
import com.dk.assistant.typewriter.TwText

/**
 * 12 दिसंबर 2026 (मालिक: "अलग कीबोर्ड नहीं, थीम में DK कीबोर्ड 2 चुनें तो यही फ़ोटो वाला आए"):
 * DK Photo टाइपराइटर कीबोर्ड अब अलग Android कीबोर्ड नहीं - "DK Typewriter Keyboard" की ही सेवा के अंदर
 * थीम 2 (DK कीबोर्ड 2) का view. सेवा [com.dk.assistant.dk2kb.Dk2Switch] से `setInputView(DkPhotoHost)` करती है.
 *
 * सेवा का onStartInputView इस view तक नहीं आता, इसलिए नया खाना = [check] (दिखते ही, हर बटन के बाद, और हर [POLL_MS]).
 * ऊपर बाएँ "English ⌄" = थीम चुनने की छोटी पट्टी (DK कीबोर्ड 1 / DK कीबोर्ड 2).
 */
@SuppressLint("ViewConstructor")
class DkPhotoHost(context: Context, private val ime: Ime) : FrameLayout(context), DKTypewriterKeyboardView.Listener {
    /** सेवा से जुड़ाव (test में नकली) */
    interface Ime {
        fun ic(): InputConnection?
        fun info(): EditorInfo?
        fun pickIme()
        fun voice(): Boolean = false
        fun selectTheme(n: Int)
        /** सेवा बंद / view हटा - सेवा को बताना (Dk2Switch फिर से लगाता है) */
        fun detached(h: DkPhotoHost) {}
    }

    private val main = Handler(Looper.getMainLooper())
    val kb = DKTypewriterKeyboardView(context, this)
    private var sound: DkKbSound? = DkKbSound(context)
    private var lastShiftTap = 0L
    private var lastInfo: EditorInfo? = null
    private val dp = resources.displayMetrics.density

    /** थीम चुनने की पट्टी (ऊपर की पट्टी के ठीक ऊपर, कीबोर्ड के अंदर - अलग window नहीं) */
    val themeBar = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(DKTypewriterKeyboardView.TOOLBAR_BG)
        visibility = View.GONE
        val pad = (8 * dp).toInt()
        setPadding(pad, 0, pad, 0)
        isClickable = true
        addView(option(context.getString(R.string.dkkb_theme_1)) { pick(1) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        addView(option(context.getString(R.string.dkkb_theme_2_on)) { pick(2) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        addView(option("✕") { visibility = View.GONE }, LinearLayout.LayoutParams((44 * dp).toInt(), ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun option(t: String, onTap: () -> Unit) = TextView(context).apply {
        text = t
        gravity = Gravity.CENTER
        setTextColor(TypewriterKeyView.INK)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        typeface = kb.serif
        isClickable = true
        contentDescription = t
        setOnClickListener { onTap() }
    }

    private val poll = object : Runnable {
        override fun run() {
            check()
            main.postDelayed(this, POLL_MS)
        }
    }

    init {
        addView(kb, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(themeBar, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, kb.toolbarH, Gravity.TOP))
    }

    private fun pick(n: Int) {
        themeBar.visibility = View.GONE
        if (n != 2) ime.selectTheme(n)
    }

    /** सेटिंग बदली (अभी कुछ नहीं - आवाज़ फ़ोन के साइलेंट मोड से) */
    fun applyPrefs() = Unit

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        main.removeCallbacks(poll)
        main.post(poll)
    }

    override fun onDetachedFromWindow() {
        main.removeCallbacks(poll)
        kb.releaseAll()
        super.onDetachedFromWindow()
        ime.detached(this)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == View.VISIBLE) { lastInfo = null; check() } else { kb.releaseAll(); themeBar.visibility = View.GONE }
    }

    fun release() {
        main.removeCallbacks(poll)
        sound?.release()
        sound = null
    }

    /** नया खाना? (पहला अक्षर बड़ा, Enter का काम) */
    fun check() {
        val info = ime.info() ?: return
        if (info === lastInfo) return
        lastInfo = info
        kb.page = DkPage.LETTERS
        kb.enterText = DkEnter.label(context, info)
        autoShift()
    }

    /** वाक्य की शुरुआत पर अपने-आप बड़ा अक्षर (Caps Lock हो तो वैसा ही रहे) */
    private fun autoShift() {
        if (kb.shift == DKTypewriterKeyboardView.Shift.LOCK) return
        val info = ime.info() ?: return
        val caps = info.inputType != 0 && (runCatching { ime.ic()?.getCursorCapsMode(info.inputType) }.getOrNull() ?: 0) != 0
        kb.shift = if (caps) DKTypewriterKeyboardView.Shift.ONCE else DKTypewriterKeyboardView.Shift.OFF
    }

    override fun onKeyDown(key: DkKey) {
        sound?.play(
            when (key.action) {
                DkAction.SPACE -> DkKbSound.Kind.SPACE
                DkAction.DELETE -> DkKbSound.Kind.BACKSPACE
                DkAction.ENTER -> DkKbSound.Kind.RETURN
                else -> DkKbSound.Kind.KEY
            },
        )
    }

    override fun onKey(key: DkKey, shown: String) {
        check()
        val ic = ime.ic() ?: return
        when (key.action) {
            DkAction.CHAR -> {
                ic.commitText(shown, 1)
                if (kb.shift == DKTypewriterKeyboardView.Shift.ONCE) kb.shift = DKTypewriterKeyboardView.Shift.OFF
            }
            DkAction.SPACE -> { ic.commitText(" ", 1); if (kb.page == DkPage.LETTERS) autoShift() }
            DkAction.DELETE -> {
                val sel = ic.getSelectedText(0)
                if (!sel.isNullOrEmpty()) ic.commitText("", 1) else {
                    // KB1 जैसा: पूरा अक्षर / इमोजी एक बार में (आधा इमोजी कभी नहीं); कुछ न दिखे तो DEL बटन भेजो
                    val before = ic.getTextBeforeCursor(DEL_LOOKBACK, 0)
                    val n = if (before == null) 0 else TwText.deleteCount(before)
                    if (n > 0) ic.deleteSurroundingText(n, 0) else {
                        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
                        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
                    }
                }
                if (kb.page == DkPage.LETTERS) autoShift()
            }
            DkAction.ENTER -> {
                val act = DkEnter.action(ime.info())
                if (act != null) ic.performEditorAction(act) else ic.commitText("\n", 1)
                if (kb.page == DkPage.LETTERS) autoShift()
            }
            DkAction.SHIFT -> {
                val now = SystemClock.uptimeMillis()
                kb.shift = DkShift.next(kb.shift, now - lastShiftTap)
                lastShiftTap = now
            }
            DkAction.PAGE_NUM -> kb.page = DkPage.NUM
            DkAction.PAGE_SYM2 -> kb.page = DkPage.SYM2
            DkAction.PAGE_EMOJI -> kb.page = DkPage.EMOJI
            DkAction.PAGE_ABC -> { kb.page = DkPage.LETTERS; autoShift() }
        }
    }

    override fun onGlobe() = ime.pickIme()

    /** 🎤 = फ़ोन का आवाज़ वाला कीबोर्ड - न हो तो बताना */
    override fun onMic() {
        if (!ime.voice()) android.widget.Toast.makeText(context, R.string.dkkb_no_voice, android.widget.Toast.LENGTH_SHORT).show()
    }

    override fun onAi() {
        runCatching {
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(it)
            }
        }
    }

    /** "English ⌄" = थीम पट्टी खोलना / बंद करना */
    override fun onTheme() {
        themeBar.visibility = if (themeBar.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }

    companion object {
        const val POLL_MS = 700L
        private const val DEL_LOOKBACK = 16
    }
}

/** Shift: एक बार = अगला अक्षर बड़ा, 350ms में दो बार = Caps Lock, Caps Lock पर दबाना = बंद */
object DkShift {
    const val DOUBLE_TAP_MS = 350L
    fun next(cur: DKTypewriterKeyboardView.Shift, sinceLastTap: Long): DKTypewriterKeyboardView.Shift = when (cur) {
        DKTypewriterKeyboardView.Shift.LOCK -> DKTypewriterKeyboardView.Shift.OFF
        DKTypewriterKeyboardView.Shift.ONCE ->
            if (sinceLastTap <= DOUBLE_TAP_MS) DKTypewriterKeyboardView.Shift.LOCK else DKTypewriterKeyboardView.Shift.OFF
        DKTypewriterKeyboardView.Shift.OFF -> DKTypewriterKeyboardView.Shift.ONCE
    }
}

/** खाने के imeOptions से Enter का काम */
object DkEnter {
    /** null = नई पंक्ति (बहु-पंक्ति खाना / IME_FLAG_NO_ENTER_ACTION / कोई काम नहीं) */
    fun action(info: EditorInfo?): Int? {
        info ?: return null
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return null
        val act = info.imeOptions and EditorInfo.IME_MASK_ACTION
        return when (act) {
            EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_SEND, EditorInfo.IME_ACTION_DONE,
            EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_PREVIOUS -> act
            else -> null
        }
    }

    fun label(ctx: Context, info: EditorInfo?): String? = when (action(info)) {
        EditorInfo.IME_ACTION_SEARCH -> ctx.getString(R.string.dkkb_act_search)
        EditorInfo.IME_ACTION_SEND -> ctx.getString(R.string.dkkb_act_send)
        EditorInfo.IME_ACTION_DONE -> ctx.getString(R.string.dkkb_act_done)
        EditorInfo.IME_ACTION_GO -> ctx.getString(R.string.dkkb_act_go)
        EditorInfo.IME_ACTION_NEXT -> ctx.getString(R.string.dkkb_act_next)
        EditorInfo.IME_ACTION_PREVIOUS -> ctx.getString(R.string.dkkb_act_prev)
        else -> null
    }
}
