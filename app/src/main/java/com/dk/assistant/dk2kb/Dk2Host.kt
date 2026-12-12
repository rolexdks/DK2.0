package com.dk.assistant.dk2kb

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
import com.dk.assistant.typewriter.TwEmailSource
import com.dk.assistant.typewriter.TwEmails
import com.dk.assistant.typewriter.TwEmoji
import com.dk.assistant.typewriter.TwPermActivity
import com.dk.assistant.typewriter.TwPredict
import com.dk.assistant.typewriter.TwPrefs

/**
 * 11 दिसंबर 2026: DK कीबोर्ड 2 का "दिमाग़" - वही IME (DK कीबोर्ड 1 वाली सेवा) के अंदर लगने वाला input view.
 * लिखना, मिटाना, ⇧, भाषा, सुझाव (हिंदी + अंग्रेज़ी + ईमेल), कॉपी किया OTP, क्लिपबोर्ड, घोस्ट (बोलकर लिखना), आवाज़, कंपन.
 *
 * DK कीबोर्ड 1 की public classes सिर्फ़ पढ़कर / बुलाकर इस्तेमाल (TwPredict, TwEmails, TwEmailSource, TwEmoji, TwPermActivity,
 * TwPrefs.baseWords) - उनमें कोई बदलाव नहीं. KB1 का सीखा शब्दकोश / सेटिंग नहीं लिखी जाती.
 */
class Dk2Host(context: Context, private val ime: Ime) : FrameLayout(context), Dk2KeyboardView.Listener, Dk2Voice.Cb {
    /** सेवा से जुड़ाव (test में नकली) */
    interface Ime {
        fun ic(): InputConnection?
        fun info(): EditorInfo?
        fun nextIme()
        fun pickIme()
        fun selectTheme(n: Int)
    }

    private val main = Handler(Looper.getMainLooper())
    val kb = Dk2KeyboardView(context, this)
    private val sound = Dk2Sound(context)
    private val haptic = Dk2Haptic(context)
    private var voice: Dk2Voice? = null

    var lang = Dk2Prefs.lang(context)
        private set
    var page = K2Page.LETTERS
        private set
    var shifted = false
        private set
    var capsLock = false
        private set
    private var lastShiftAt = 0L
    private var lastInfo: EditorInfo? = null
    private var emailField = false
    private var password = false
    private var predict: TwPredict? = null
    private var emails: List<String> = emptyList()
    private val clips = ArrayList<String>()
    private var otp: String? = null
    private var partial = ""
    private val ghostQueue = ArrayDeque<String>()
    private var ghostRunning = false

    init {
        addView(kb, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM))
        setOnApplyWindowInsetsListener { _, ins -> kb.navInset = navBottom(ins); ins }
        applyPrefs()
        refreshKeys()
        Thread({
            val p = runCatching { TwPredict(TwPrefs.baseWords(context) + extraWords(context)) }.getOrNull()
            main.post { predict = p; updateSuggestions() }
        }, "dk2-words").start()
    }

    @Suppress("DEPRECATION")
    private fun navBottom(ins: WindowInsets): Int =
        if (Build.VERSION.SDK_INT >= 30) ins.getInsets(WindowInsets.Type.navigationBars()).bottom else ins.systemWindowInsetBottom

    private fun extraWords(c: Context): List<String> = runCatching {
        c.assets.open("kb2/words_hi_mr.txt").bufferedReader().use { TwPredict.parseList(it.readText()) }
    }.getOrDefault(emptyList())

    fun applyPrefs() {
        sound.enabled = Dk2Prefs.sound(context)
        haptic.enabled = Dk2Prefs.haptic(context)
        kb.soundOn = sound.enabled
        kb.hapticOn = haptic.enabled
        kb.scale = Dk2Prefs.scale(context)
        kb.widthFrac = Dk2Prefs.width(context)
        kb.theme = Dk2Prefs.KB2
    }

    // ------------------------------------------------------------ जीवन-चक्र (सेवा का कोड नहीं छूते - View के संकेतों से)
    private val poll = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            if (windowVisibility == View.VISIBLE && isShown) check()
            main.postDelayed(this, POLL_MS)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        runCatching { context.getSystemService(ClipboardManager::class.java)?.addPrimaryClipChangedListener(clipListener) }
        main.removeCallbacks(poll)
        main.post(poll)
    }

    override fun onDetachedFromWindow() {
        main.removeCallbacks(poll)
        runCatching { context.getSystemService(ClipboardManager::class.java)?.removePrimaryClipChangedListener(clipListener) }
        stopGhost()
        super.onDetachedFromWindow()
        Dk2Switch.detached(this)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == View.VISIBLE) { lastInfo = null; check() }
        else { stopGhost(); kb.panel = Dk2KeyboardView.Panel.NONE; ime.ic()?.finishComposingText() }
    }

    fun release() {
        stopGhost()
        sound.release()
    }

    /** नया खाना? टेक्स्ट है? (हर [POLL_MS] + हर बटन के बाद) */
    fun check() {
        val info = ime.info()
        if (info != null && info !== lastInfo) { lastInfo = info; newField(info) }
        val ic = ime.ic()
        val typing = ic != null && (!ic.getTextBeforeCursor(1, 0).isNullOrEmpty() || !ic.getTextAfterCursor(1, 0).isNullOrEmpty())
        if (kb.typing != typing) kb.typing = typing
    }

    private fun newField(ei: EditorInfo) {
        val cls = ei.inputType and InputType.TYPE_MASK_CLASS
        val v = ei.inputType and InputType.TYPE_MASK_VARIATION
        val numeric = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME
        emailField = cls == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || v == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
        password = (cls == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)) ||
            (cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        page = if (numeric) K2Page.NUMBERS else K2Page.LETTERS
        capsLock = false
        shifted = false
        kb.panel = Dk2KeyboardView.Panel.NONE
        stopGhost()
        refreshKeys()
        autoShift()
        if (!password) Thread({
            val e = runCatching { TwEmailSource.load(context) }.getOrDefault(emptyList())
            main.post { emails = e; updateSuggestions() }
        }, "dk2-emails").start()
        refreshOtp()
        updateSuggestions()
    }

    private fun refreshKeys() {
        val sh = shifted || capsLock
        kb.rows = Dk2Layout.rows(lang, page, sh)
        kb.otherRows = if (page == K2Page.LETTERS) Dk2Layout.rows(lang, page, !sh) else null
        kb.shift = if (capsLock) 2 else if (shifted) 1 else 0
        kb.langTitle = lang.title
        kb.clearThumb()
        updateChip()
    }

    private fun autoShift() {
        if (!lang.latin || page != K2Page.LETTERS || capsLock) return
        val ic = ime.ic() ?: return
        val ei = ime.info() ?: return
        val want = ei.inputType != 0 && ic.getCursorCapsMode(ei.inputType) != 0 && !password && !emailField
        if (want != shifted) { shifted = want; refreshKeys() }
    }

    // ------------------------------------------------------------ बटन
    override fun onDown(k: K2Key) {
        sound.play(when (k.kind) {
            K2Kind.SPACE -> Dk2Sound.Kind.SPACE
            K2Kind.ENTER -> Dk2Sound.Kind.ENTER
            K2Kind.DELETE -> Dk2Sound.Kind.DELETE
            else -> Dk2Sound.Kind.LETTER
        })
        haptic.tap(kb, k.kind == K2Kind.SPACE || k.kind == K2Kind.ENTER)
    }

    override fun onKey(k: K2Key) {
        if (ghostRunning) stopGhost()
        val ic = ime.ic()
        when (k.kind) {
            K2Kind.LETTER -> commit(k.text)
            K2Kind.SPACE -> commit(" ")
            K2Kind.DELETE -> delete(ic)
            K2Kind.ENTER -> enter(ic)
            K2Kind.SHIFT -> {
                val t = System.currentTimeMillis()
                if (capsLock) { capsLock = false; shifted = false }
                else if (shifted && t - lastShiftAt < 350) { capsLock = true }
                else shifted = !shifted
                lastShiftAt = t
                refreshKeys()
                return
            }
            K2Kind.NUM -> { page = K2Page.NUMBERS; refreshKeys(); refreshOtp(); return }
            K2Kind.ABC -> { page = K2Page.LETTERS; refreshKeys(); autoShift(); return }
            K2Kind.EMOJI -> { onPanel(Dk2KeyboardView.Panel.EMOJI); return }
        }
        after()
    }

    /** चुना हुआ हो = वही मिटे; नहीं तो पीछे का एक अक्षर (emoji = पूरा); खाना कुछ न बताए = DEL बटन भेजो */
    private fun delete(ic: InputConnection?) {
        ic ?: return
        if (!ic.getSelectedText(0).isNullOrEmpty()) { ic.commitText("", 1); return }
        val before = ic.getTextBeforeCursor(2, 0)
        if (before.isNullOrEmpty()) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
            return
        }
        val n = if (before.length == 2 && Character.isSurrogatePair(before[0], before[1])) 2 else 1
        ic.deleteSurroundingText(n, 0)
    }

    private fun commit(t: String) {
        val ic = ime.ic() ?: return
        ic.commitText(t, 1)
        if (shifted && !capsLock && lang.latin) { shifted = false; refreshKeys() }
    }

    private fun enter(ic: InputConnection?) {
        ic ?: return
        val ei = ime.info()
        val action = (ei?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val noAction = ((ei?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        val multi = ((ei?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        if (!noAction && !multi && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) ic.performEditorAction(action)
        else {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }
    }

    private fun after() {
        check()
        autoShift()
        updateSuggestions()
    }

    override fun onText(t: String) {
        if (ghostRunning) stopGhost()
        ime.ic()?.commitText(t, 1)
        after()
    }

    override fun onDeleteRepeat() {
        sound.play(Dk2Sound.Kind.DELETE)
        onKey(K2Key("⌫", K2Kind.DELETE))
    }

    // ------------------------------------------------------------ सुझाव (हिंदी + अंग्रेज़ी + ईमेल)
    private fun currentWord(): Pair<String, String?> {
        val before = ime.ic()?.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        val tok = TwEmails.token(before)
        val rest = before.dropLast(tok.length).trimEnd()
        val prev = rest.split(' ', '\n').lastOrNull()?.takeIf { it.isNotEmpty() }
        return tok to prev
    }

    fun updateSuggestions() {
        if (password || ghostRunning || page == K2Page.NUMBERS) { kb.suggestions = emptyList(); return }
        val (tok, prev) = currentWord()
        val mail = TwEmails.suggest(tok, emails, emailField)
        if (mail.isNotEmpty() && (emailField || tok.contains('@') || tok.length >= 3)) { kb.suggestions = mail; return }
        if (tok.isEmpty() && !kb.typing) { kb.suggestions = emptyList(); return }
        kb.suggestions = predict?.suggest(tok, prev, 3)?.filter { it != tok }.orEmpty()
    }

    override fun onSuggestion(t: String) {
        val ic = ime.ic() ?: return
        val (tok, _) = currentWord()
        ic.beginBatchEdit()
        if (tok.isNotEmpty()) ic.deleteSurroundingText(tok.length, 0)
        ic.commitText(if (TwEmails.isEmail(t)) t else "$t ", 1)
        ic.endBatchEdit()
        after()
    }

    // ------------------------------------------------------------ OTP + क्लिपबोर्ड
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { onClip() }

    private fun clipText(): String? = runCatching {
        context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    }.getOrNull()

    private fun onClip() {
        val t = clipText()?.trim().orEmpty()
        if (t.isEmpty()) return
        clips.remove(t)
        clips.add(0, t)
        while (clips.size > MAX_CLIPS) clips.removeAt(clips.lastIndex)
        otp = Dk2Otp.find(t)
        updateChip()
    }

    private fun refreshOtp() {
        if (otp == null) otp = Dk2Otp.find(clipText().orEmpty())
        updateChip()
    }

    private fun updateChip() {
        kb.chip = if (page == K2Page.NUMBERS && otp != null) "OTP  ${otp}" else null
    }

    override fun onChip() {
        val o = otp ?: return
        ime.ic()?.commitText(o, 1)
        otp = null
        updateChip()
        after()
    }

    override fun onClearAll() {
        val ic = ime.ic() ?: return
        ic.beginBatchEdit()
        val ok = ic.performContextMenuAction(android.R.id.selectAll)
        if (ok && !ic.getSelectedText(0).isNullOrEmpty()) ic.commitText("", 1)
        else ic.deleteSurroundingText(Int.MAX_VALUE / 2, Int.MAX_VALUE / 2)
        ic.endBatchEdit()
        after()
    }

    // ------------------------------------------------------------ पट्टी / पॉपअप
    override fun onLang() {
        lang = K2Lang.next(lang)
        Dk2Prefs.setLang(context, lang)
        shifted = false; capsLock = false
        if (page != K2Page.LETTERS) page = K2Page.LETTERS
        refreshKeys()
        autoShift()
        updateSuggestions()
    }

    override fun onGlobe(long: Boolean) { if (long) ime.pickIme() else ime.nextIme() }

    override fun onMic() = onGhost()

    override fun onTheme(n: Int) {
        if (n == Dk2Prefs.KB2) { kb.panel = Dk2KeyboardView.Panel.NONE; return }
        kb.panel = Dk2KeyboardView.Panel.NONE
        ime.selectTheme(n)
    }

    override fun onSound(on: Boolean) { Dk2Prefs.setSound(context, on); sound.enabled = on }
    override fun onHaptic(on: Boolean) { Dk2Prefs.setHaptic(context, on); haptic.enabled = on; if (on) haptic.tap(kb) }

    override fun onPanel(p: Dk2KeyboardView.Panel) {
        when (p) {
            Dk2KeyboardView.Panel.CLIP -> {
                clipText()?.trim()?.takeIf { it.isNotEmpty() && it !in clips }?.let { clips.add(0, it) }
                kb.clips = clips.toList()
            }
            Dk2KeyboardView.Panel.EMOJI -> kb.emoji = TwEmoji.CATS.flatMap { it.second }
            else -> Unit
        }
        kb.panel = p
    }

    override fun onResize(scale: Float, width: Float, done: Boolean) {
        if (done) Dk2Prefs.setSize(context, scale, width)
        kb.clearThumb()
    }

    // ------------------------------------------------------------ घोस्ट (बोलकर लिखना)
    override fun onGhost() {
        if (ghostRunning) { stopGhost(); return }
        if (password) { flash("पासवर्ड खाने में घोस्ट बंद है"); return }
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            runCatching { context.startActivity(Intent(context, TwPermActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            flash("माइक की इजाज़त दें, फिर घोस्ट दबाएँ")
            return
        }
        ime.ic()?.finishComposingText()
        partial = ""
        ghostRunning = true
        kb.suggestions = emptyList()
        kb.ghostLevel = 0f
        kb.ghostOn = true
        (voice ?: Dk2Voice(context, this).also { voice = it }).start(lang)
    }

    fun stopGhost() {
        if (!ghostRunning) return
        ghostRunning = false
        voice?.stop()
        ime.ic()?.finishComposingText()
        partial = ""
        ghostQueue.clear()
        kb.ghostOn = false
        kb.ghostLevel = 0f
    }

    override fun level(v: Float) { kb.ghostLevel = v }

    /** बोलते-बोलते: खाने में तुरंत (composing), और नए अक्षरों की चाबियाँ अपने-आप धँसें */
    override fun partial(t: String) {
        if (!ghostRunning) return
        val add = Dk2Ghost.added(partial, t)
        partial = t
        ime.ic()?.setComposingText(t, 1)
        queueKeys(add)
        kb.typing = true
    }

    override fun final(t: String) {
        if (!ghostRunning) return
        val add = Dk2Ghost.added(partial, t)
        val ic = ime.ic()
        ic?.setComposingText(t, 1)
        ic?.finishComposingText()
        ic?.commitText(" ", 1)
        partial = ""
        queueKeys("$add ")
        kb.typing = true
    }

    override fun error(msg: String) { flash(msg) }

    override fun stopped() {
        if (ghostRunning) { ghostRunning = false; ime.ic()?.finishComposingText(); kb.ghostOn = false }
    }

    private fun queueKeys(s: String) {
        for (ch in Dk2Ghost.chars(s)) if (ghostQueue.size < MAX_GHOST_QUEUE) ghostQueue.addLast(ch)
        if (ghostQueue.isNotEmpty()) { main.removeCallbacks(ghostStep); main.post(ghostStep) }
    }

    private val ghostStep = object : Runnable {
        override fun run() {
            val ch = ghostQueue.removeFirstOrNull() ?: return
            Dk2Ghost.pressFor(ch, kb.geo, kb.otherRows)?.let { p ->
                kb.ghostPress(p.cell, p.depth)
                sound.play(when (p.cell.key.kind) { K2Kind.SPACE -> Dk2Sound.Kind.SPACE; K2Kind.ENTER -> Dk2Sound.Kind.ENTER; else -> Dk2Sound.Kind.LETTER })
                if (p.depth >= 1f) haptic.tap(kb)
            }
            if (ghostQueue.isNotEmpty()) main.postDelayed(this, if (ghostQueue.size > 12) 28 else GHOST_STEP_MS)
        }
    }

    private val clearMsg = Runnable { kb.message = null }

    private fun flash(m: String) {
        kb.message = m
        main.removeCallbacks(clearMsg)
        main.postDelayed(clearMsg, 2600)
    }

    companion object {
        const val POLL_MS = 350L
        const val MAX_CLIPS = 12
        const val MAX_GHOST_QUEUE = 120
        const val GHOST_STEP_MS = 55L
    }
}

/** कॉपी किया OTP पहचानो (4-8 अंक). Android import नहीं -> JVM test */
object Dk2Otp {
    private val CODE = Regex("(?<![0-9])([0-9]{4,8})(?![0-9])")
    private val HINT = Regex("(?i)(otp|code|कोड|पासवर्ड|verification|one.time|pin)")

    fun find(t: String): String? {
        val s = t.trim()
        if (s.isEmpty() || s.length > 300) return null
        // सिर्फ़ अंक कॉपी किए (जैसे "482913") = पक्का OTP
        if (s.all { it.isDigit() } && s.length in 4..8) return s
        val m = CODE.findAll(s).map { it.groupValues[1] }.toList()
        if (m.isEmpty() || !HINT.containsMatchIn(s)) return null
        return m.firstOrNull { it.length == 6 } ?: m.first()
    }
}
