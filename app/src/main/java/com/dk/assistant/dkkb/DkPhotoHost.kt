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
import com.dk.assistant.typewriter.TwGhostVoice
import com.dk.assistant.typewriter.TwPrefs
import com.dk.assistant.typewriter.TwStrip
import com.dk.assistant.typewriter.TwText
import com.dk.assistant.typewriter.TwVoice
import com.dk.assistant.typewriter.TwVoiceText

/**
 * 12 दिसंबर 2026 (मालिक: "अलग कीबोर्ड नहीं, थीम में DK कीबोर्ड 2 चुनें तो यही फ़ोटो वाला आए"):
 * DK Photo टाइपराइटर कीबोर्ड अब अलग Android कीबोर्ड नहीं - "DK Typewriter Keyboard" की ही सेवा के अंदर
 * थीम 2 (DK कीबोर्ड 2) का view. सेवा [com.dk.assistant.dk2kb.Dk2Switch] से `setInputView(DkPhotoHost)` करती है.
 *
 * सेवा का onStartInputView इस view तक नहीं आता, इसलिए नया खाना = [check] (दिखते ही, हर बटन के बाद, और हर [POLL_MS]).
 * ऊपर बाएँ "English ⌄" = थीम चुनने की छोटी पट्टी (DK कीबोर्ड 1 / DK कीबोर्ड 2).
 * 12 दिसंबर 2026 (मालिक): 👻 = आवाज़ से टाइपिंग (KB1 वाला [TwGhostVoice]; बोला हुआ अक्षर-अक्षर खाने में),
 * ⚙ = कीबोर्ड सेटिंग, सब-मिटाओ = सारा लिखा. टाइप होते ही लिखा ऊपर की पट्टी में ([DKTypewriterKeyboardView.showTyped]).
 */
@SuppressLint("ViewConstructor")
class DkPhotoHost(context: Context, private val ime: Ime) : FrameLayout(context), DKTypewriterKeyboardView.Listener, TwVoice.Cb {
    /** सेवा से जुड़ाव (test में नकली) */
    interface Ime {
        fun ic(): InputConnection?
        fun info(): EditorInfo?
        fun pickIme()
        fun voice(): Boolean = false
        fun selectTheme(n: Int)
        /** कीबोर्ड छिपाना (⚙ खोलते समय) */
        fun hide() {}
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
            refreshTyped()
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
        if (visibility == View.VISIBLE) { lastInfo = null; check(); refreshTyped() } else { kb.releaseAll(); themeBar.visibility = View.GONE; stopGhost() }
    }

    fun release() {
        main.removeCallbacks(poll)
        stopGhost()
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
        clearArmed = false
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
        refreshTyped()
    }

    private fun password(): Boolean {
        val t = ime.info()?.inputType ?: return false
        val v = t and android.text.InputType.TYPE_MASK_VARIATION
        return (t and android.text.InputType.TYPE_MASK_CLASS) == android.text.InputType.TYPE_CLASS_TEXT &&
            (v == android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD || v == android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                v == android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) ||
            (t and android.text.InputType.TYPE_MASK_CLASS) == android.text.InputType.TYPE_CLASS_NUMBER &&
            v == android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
    }

    /** ऊपर की पट्टी: भूत सुन रहा हो तो बोला हुआ (कच्चा), नहीं तो अभी की पंक्ति का लिखा; खाली = DKAI वापस */
    fun refreshTyped() {
        if (clearArmed) return
        val live = ghostPartial
        if (live.isNotEmpty()) { kb.showTyped(live); return }
        if (ghost?.running == true && ghostQueue.isEmpty()) { kb.showTyped(context.getString(R.string.dkkb_ghost_listen)); return }
        val before = runCatching { ime.ic()?.getTextBeforeCursor(TwStrip.TYPED_MAX, 0) }.getOrNull()?.toString().orEmpty()
        kb.showTyped(TwStrip.typedLine(before, password()))
    }

    // ------------------------------------------------------------ ⚙ / सब-मिटाओ

    override fun onSettings() {
        stopGhost()
        runCatching {
            context.startActivity(Intent(context, com.dk.assistant.SettingsActivity::class.java).putExtra("section", "keyboard").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { com.dk.assistant.Quiet.note(it) }
        ime.hide()
    }

    /** बहुत लंबा लिखा हो ([LONG_CONFIRM] से ज़्यादा) तो दूसरी बार दबाने पर ही मिटे */
    private var clearArmed = false
    private val disarm = Runnable { clearArmed = false; refreshTyped() }

    override fun onClearAll() {
        val ic = ime.ic() ?: return
        val t = runCatching { ic.getTextBeforeCursor(CLEAR_LOOK, 0)?.toString().orEmpty() + ic.getTextAfterCursor(CLEAR_LOOK, 0)?.toString().orEmpty() }.getOrDefault("")
        if (t.isEmpty()) { clearArmed = false; refreshTyped(); return }
        if (t.length > LONG_CONFIRM && !clearArmed) {
            clearArmed = true
            kb.showTyped(context.getString(R.string.dkkb_clear_confirm, t.length))
            main.removeCallbacks(disarm); main.postDelayed(disarm, CONFIRM_MS)
            return
        }
        clearArmed = false
        main.removeCallbacks(disarm)
        ic.beginBatchEdit()
        ic.performContextMenuAction(android.R.id.selectAll)
        ic.commitText("", 1)
        ic.endBatchEdit()
        sound?.play(DkKbSound.Kind.BACKSPACE)
        if (kb.page == DkPage.LETTERS) autoShift()
        refreshTyped()
    }

    // ------------------------------------------------------------ 👻 आवाज़ से टाइपिंग

    private var ghost: TwGhostVoice? = null
    private var ghostPartial = ""
    private val ghostQueue = ArrayDeque<String>()
    private var ghostTyping = false
    private val ghostRun = Runnable { ghostTick() }

    val ghostListening: Boolean get() = ghost?.running == true

    /** 👻 दबाया: सुन रहा हो तो बंद, नहीं तो बोलना शुरू - बोला हुआ सीधे खाने में टाइप */
    override fun onGhost() {
        if (ghost?.running == true) { stopGhost(); return }
        if (password()) { toast(R.string.dkkb_ghost_password); return }
        if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            runCatching { context.startActivity(Intent(context, com.dk.assistant.typewriter.TwPermActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            toast(R.string.dkkb_ghost_mic)
            return
        }
        val g = ghost ?: TwGhostVoice(context, this).also { ghost = it }
        ghostPartial = ""
        kb.ghostOn = true
        runCatching { g.start(TwPrefs.lang(context)) }.onFailure { com.dk.assistant.Quiet.note(it); kb.ghostOn = false }
        refreshTyped()
    }

    fun stopGhost() {
        ghost?.stop()
        ghostPartial = ""
        kb.ghostOn = false
        refreshTyped()
    }

    override fun ready() { ghostPartial = ""; refreshTyped() }
    override fun level(rms: Float) = kb.ghostLevel(rms)
    override fun partial(t: String) { if (kb.ghostOn) { ghostPartial = t; refreshTyped() } }

    override fun final(t: String) {
        ghostPartial = ""
        val ic = ime.ic() ?: return
        val before = runCatching { ic.getTextBeforeCursor(64, 0) }.getOrNull()?.toString().orEmpty() + ghostQueue.joinToString("")
        val shaped = TwVoiceText.shape(t, TwPrefs.lang(context), before)
        if (shaped.isEmpty()) { refreshTyped(); return }
        var i = 0
        while (i < shaped.length) {
            val cp = shaped.codePointAt(i)
            ghostQueue.addLast(String(Character.toChars(cp)))
            i += Character.charCount(cp)
        }
        if (!ghostTyping) ghostTick()
    }

    /** भूत अक्षर-अक्षर टाइप करे - वही बटन दबा दिखे, टाइपराइटर की आवाज़ */
    private fun ghostTick() {
        val ch = ghostQueue.removeFirstOrNull()
        if (ch == null) { ghostTyping = false; refreshTyped(); return }
        ghostTyping = true
        val ic = ime.ic()
        if (ic == null) { ghostQueue.clear(); ghostTyping = false; return }
        ic.commitText(ch, 1)
        kb.ghostTap(ch)
        if (ch.isNotBlank() || ch == " ") sound?.play(if (ch == " ") DkKbSound.Kind.SPACE else DkKbSound.Kind.KEY)
        refreshTyped()
        main.postDelayed(ghostRun, GHOST_CHAR_MS)
    }

    override fun error(msg: String, fatal: Boolean) {
        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
        if (fatal) { kb.ghostOn = false; ghostPartial = ""; refreshTyped() }
    }

    override fun stopped() { kb.ghostOn = false; ghostPartial = ""; refreshTyped() }

    private fun toast(id: Int) = android.widget.Toast.makeText(context, id, android.widget.Toast.LENGTH_SHORT).show()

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
        const val LONG_CONFIRM = 300
        private const val CLEAR_LOOK = 5000
        private const val CONFIRM_MS = 4000L
        private const val GHOST_CHAR_MS = 45L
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
