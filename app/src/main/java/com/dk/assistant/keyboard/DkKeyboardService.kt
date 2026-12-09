package com.dk.assistant.keyboard

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 9 दिसंबर 2026 (मालिक: "DK Voice Keyboard - असली, पूरे फ़ोन में चलने वाला कीबोर्ड"): Android InputMethodService.
 * Settings → भाषा और इनपुट → कीबोर्ड में "DK Voice Keyboard" दिखता है; WhatsApp, Instagram, Chrome, Gmail - हर ऐप में.
 *
 * लिखना: अक्षर सीधे commit; Hinglish = रोमन अक्षर "composing" में दिखते हैं, स्पेस / चिह्न पर देवनागरी ([Translit]).
 * सुझाव / ऑटो-करेक्ट / अगला शब्द = [KbPredict] (फ़ोन में ही, सर्वर पर कुछ नहीं). पासवर्ड खाना = [KbPrivacy] (कुछ नहीं सीखता).
 * लिखा हुआ टेक्स्ट कभी लॉग / सेव नहीं होता.
 */
class DkKeyboardService : InputMethodService(), KbView.Listener, KbStrip.Listener {
    internal val main = Handler(Looper.getMainLooper())
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    internal lateinit var predict: KbPredict
    private var dictLoaded = false
    private var dictDirty = false
    internal val clips = KbClip()

    internal var lang = KbLang.EN
    internal var page = Page.LETTERS
    internal var shifted = false
    internal var capsLock = false
    private var lastShiftAt = 0L
    internal var field = KbPrivacy.field(1, 0)
    internal var theme = KbTheme()
    internal var toolbar = KbToolbar()

    // Hinglish का अभी लिखा जा रहा रोमन शब्द
    internal val roman = StringBuilder()
    // ऑटो-करेक्ट के बाद तुरंत ⌫ = वापस वही जो लिखा था
    private var undo: Pair<String, String>? = null
    private var lastSpaceAt = 0L

    internal var root: KbRootLayout? = null
    internal var keys: KbView? = null
    internal var strip: KbStrip? = null
    internal var content: FrameLayout? = null
    internal var panel: View? = null
    internal var panelTool: KbTool? = null
    internal var voice: KbVoice? = null
    internal var trJob: Job? = null
    private var suggestions: List<String> = emptyList()
    private var sugPrefix = ""

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { onClipChanged() }

    override fun onCreate() {
        super.onCreate()
        predict = KbPredict(emptyList())
        scope.launch {
            val words = withContext(Dispatchers.IO) { KbStore.baseWords(this@DkKeyboardService) }
            val p = KbPredict(words)
            withContext(Dispatchers.IO) { KbStore.loadDict(this@DkKeyboardService, p) }
            predict = p
            dictLoaded = true
            updateSuggestions()
        }
        runCatching { getSystemService(ClipboardManager::class.java)?.addPrimaryClipChangedListener(clipListener) }
    }

    override fun onDestroy() {
        runCatching { getSystemService(ClipboardManager::class.java)?.removePrimaryClipChangedListener(clipListener) }
        voice?.stop()
        saveDict()
        scope.cancel()
        super.onDestroy()
    }

    /** लैंडस्केप में भी ऐप दिखे (पूरी स्क्रीन वाला डिब्बा नहीं) */
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val r = KbRootLayout(this)
        val s = KbStrip(this).also { it.listener = this }
        val k = KbView(this).also { it.listener = this }
        val c = KbContentFrame(this)
        c.addView(k, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(s, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        r.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root = r; strip = s; keys = k; content = c
        panel = null; panelTool = null
        applyPrefs()
        return r
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        keys?.requestLayout()
    }

    /** Settings में बदला हुआ (थीम, टूलबार, भाषा) - कीबोर्ड खुलते ही नया */
    internal fun applyPrefs() {
        theme = KbStore.theme(this)
        toolbar = KbStore.toolbar(this)
        val on = KbStore.langs(this)
        if (lang !in on) lang = KbStore.lang(this)
        root?.setTheme(theme, if (theme.photo) KbStore.bgFile(this) else null)
        strip?.theme = theme
        strip?.tools = toolbar.shown
        keys?.theme = theme
        keys?.overPhoto = theme.photo && KbStore.bgFile(this).exists()
        keys?.popupOn = KbStore.on(this, KbStore.POPUP)
        refreshKeys()
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        roman.setLength(0)
        undo = null
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val ei = info ?: EditorInfo()
        if (!restarting) {
            lang = KbStore.lang(this)
            fromSubtype(currentSubtype())?.let { if (it in KbStore.langs(this)) lang = it }
        }
        field = KbPrivacy.field(ei.inputType, ei.imeOptions, KbStore.on(this, KbStore.SUGGEST), KbStore.on(this, KbStore.AUTOCORRECT))
        page = if (field.numeric) Page.PHONE else Page.LETTERS
        capsLock = false
        closePanel()
        applyPrefs()
        keys?.action = field.action
        strip?.hidden = if (field.password) setOf(KbTool.MIC, KbTool.TRANSLATE, KbTool.CLIP) else emptySet()
        autoShift()
        updateSuggestions()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        voice?.stop()
        commitRoman(convert = true)
        currentInputConnection?.finishComposingText()
        closePanel()
        keys?.cancelTouches()
        saveDict()
        super.onFinishInputView(finishingInput)
    }

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        fromSubtype(newSubtype)?.let { switchLang(it) }
    }

    private fun currentSubtype(): InputMethodSubtype? = runCatching { getSystemService(InputMethodManager::class.java)?.currentInputMethodSubtype }.getOrNull()

    @Suppress("DEPRECATION")
    private fun fromSubtype(s: InputMethodSubtype?): KbLang? = s?.let { KbLang.fromSubtype(it.extraValue, if (Build.VERSION.SDK_INT >= 24) it.languageTag.ifEmpty { it.locale } else it.locale) }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // कर्सर कहीं और (उँगली से) = अधूरा Hinglish शब्द वैसा ही छोड़ो
        if (roman.isNotEmpty() && (candidatesStart < 0 || newSelStart != candidatesEnd || newSelEnd != newSelStart)) {
            roman.setLength(0)
            currentInputConnection?.finishComposingText()
        }
        if (oldSelStart != newSelStart) undo = null
        main.removeCallbacks(sugRun)
        main.postDelayed(sugRun, 40)
    }

    private val sugRun = Runnable { updateSuggestions() }

    // ------------------------------------------------------------ बटन

    internal fun ic(): InputConnection? = currentInputConnection

    override fun onPress(k: Key) {
        if (KbStore.on(this, KbStore.VIBRATE)) {
            keys?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
        }
        if (KbStore.on(this, KbStore.SOUND)) {
            val fx = when (k.code) {
                Codes.DELETE -> AudioManager.FX_KEYPRESS_DELETE
                Codes.ENTER -> AudioManager.FX_KEYPRESS_RETURN
                Codes.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR
                else -> AudioManager.FX_KEYPRESS_STANDARD
            }
            getSystemService(AudioManager::class.java)?.playSoundEffect(fx, -1f)
        }
    }

    override fun onKey(k: Key) {
        when (k.code) {
            Codes.SHIFT -> shiftTap()
            Codes.DELETE -> delete()
            Codes.ENTER -> enter()
            Codes.SPACE -> space()
            Codes.LANG -> switchLang(KbLang.next(lang, KbStore.langs(this)))
            Codes.SYMBOLS -> { commitRoman(true); page = Page.SYMBOLS; refreshKeys() }
            Codes.MORE_SYMBOLS -> { page = Page.SYMBOLS2; refreshKeys() }
            Codes.LETTERS -> { page = Page.LETTERS; refreshKeys() }
            Codes.EMOJI -> openPanel(KbTool.EMOJI)
            else -> typeText(if (shifted || capsLock) k.text.let { if (it.length == 1) it.uppercase() else it } else k.text)
        }
    }

    override fun onText(s: String) = typeText(s)

    override fun onDeleteRepeat() = delete()

    override fun onLangLong() {
        getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
    }

    override fun onCursor(steps: Int) {
        commitRoman(true)
        val ic = ic() ?: return
        // पहले सीधे InputConnection से (हर ऐप में भरोसेमंद), न मिले तो ← → कुंजी
        val ex = ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
        if (ex?.text != null && ex.selectionStart >= 0) {
            val len = ex.text.length
            val pos = (ex.selectionEnd + steps).coerceIn(0, len)
            ic.setSelection(ex.startOffset + pos, ex.startOffset + pos)
        } else {
            val code = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
            repeat(kotlin.math.abs(steps).coerceAtMost(40)) { sendDownUpKeyEvents(code) }
        }
        updateSuggestions()
    }

    private fun shiftTap() {
        val now = System.currentTimeMillis()
        when {
            capsLock -> { capsLock = false; shifted = false }
            shifted && now - lastShiftAt < DOUBLE_TAP_MS -> { capsLock = true; shifted = true }
            else -> shifted = !shifted
        }
        lastShiftAt = now
        refreshKeys()
    }

    private fun isWordChar(s: String) = s.isNotEmpty() && s.all { it.isLetterOrDigit() || it == '\'' || Character.getType(it) == Character.NON_SPACING_MARK.toInt() || Character.getType(it) == Character.COMBINING_SPACING_MARK.toInt() }

    internal fun typeText(s: String) {
        val ic = ic() ?: return
        undo = null
        if (lang == KbLang.HINGLISH && page == Page.LETTERS && s.length == 1 && s[0].isLetter() && s[0].code < 128 && !field.password && !field.numeric) {
            roman.append(s)
            ic.setComposingText(roman, 1)
        } else {
            if (roman.isNotEmpty()) commitRoman(convert = !isWordChar(s))
            if (!isWordChar(s)) learnLastWord(ic)
            ic.commitText(s, 1)
        }
        if (shifted && !capsLock) {
            shifted = false
            refreshKeys()
        }
        if (!isWordChar(s)) autoShift()
        updateSuggestions()
    }

    /** Hinglish का रोमन शब्द पक्का करो - convert = देवनागरी में, नहीं तो वैसा ही */
    internal fun commitRoman(convert: Boolean) {
        if (roman.isEmpty()) return
        val ic = ic()
        val w = roman.toString()
        roman.setLength(0)
        if (ic == null) return
        ic.commitText(if (convert) Translit.word(w) else w, 1)
    }

    private fun delete() {
        val ic = ic() ?: return
        // ऑटो-करेक्ट के तुरंत बाद ⌫ = जो लिखा था वही
        undo?.let { (orig, fixed) ->
            undo = null
            val before = ic.getTextBeforeCursor(fixed.length + 1, 0)?.toString().orEmpty()
            if (before == "$fixed ") {
                ic.deleteSurroundingText(fixed.length + 1, 0)
                ic.commitText(orig, 1)
                updateSuggestions()
                return
            }
        }
        if (roman.isNotEmpty()) {
            roman.setLength(roman.length - 1)
            if (roman.isEmpty()) ic.commitText("", 1) else ic.setComposingText(roman, 1)
            updateSuggestions()
            return
        }
        val sel = ic.getSelectedText(0)
        if (!sel.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            val before = ic.getTextBeforeCursor(DEL_LOOKBACK, 0)
            val n = if (before == null) 0 else KbText.deleteCount(before)
            // कुछ ऐप (टर्मिनल वगैरह) पीछे का टेक्स्ट नहीं बताते - तब असली ⌫ कुंजी
            if (n > 0) ic.deleteSurroundingText(n, 0) else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
        if (!capsLock) autoShift()
        updateSuggestions()
    }

    private fun enter() {
        val ic = ic() ?: return
        commitRoman(true)
        learnLastWord(ic)
        undo = null
        if (field.action != 0) {
            ic.performEditorAction(field.action)
        } else if (field.multiLine) {
            ic.commitText("\n", 1)
            autoShift()
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
        updateSuggestions()
    }

    private fun space() {
        val ic = ic() ?: return
        val now = System.currentTimeMillis()
        if (roman.isNotEmpty()) {
            commitRoman(true)
            ic.commitText(" ", 1)
            lastSpaceAt = now
            autoShift()
            updateSuggestions()
            return
        }
        // दो बार स्पेस = ". "
        if (KbStore.on(this, KbStore.DOUBLE_SPACE) && now - lastSpaceAt < DOUBLE_TAP_MS && lang != KbLang.HI && !field.password) {
            val b = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
            if (b.length == 2 && b[1] == ' ' && b[0].isLetterOrDigit()) {
                ic.deleteSurroundingText(1, 0)
                ic.commitText(". ", 1)
                lastSpaceAt = 0
                autoShift()
                updateSuggestions()
                return
            }
        }
        lastSpaceAt = now
        val word = currentWord(ic)
        val fixed = if (field.autocorrect && lang == KbLang.EN && word.isNotEmpty() && dictLoaded) predict.correction(word) else null
        if (fixed != null && fixed != word) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(word.length, 0)
            ic.commitText("$fixed ", 1)
            ic.endBatchEdit()
            undo = word to fixed
            learn(prevWord(ic, fixed.length + 1), fixed)
        } else {
            learnLastWord(ic)
            ic.commitText(" ", 1)
        }
        autoShift()
        updateSuggestions()
    }

    /** कर्सर से पहले का अधूरा शब्द */
    internal fun currentWord(ic: InputConnection): String {
        val b = ic.getTextBeforeCursor(48, 0)?.toString().orEmpty()
        var i = b.length
        while (i > 0 && isWordChar(b[i - 1].toString())) i--
        return b.substring(i)
    }

    private fun prevWord(ic: InputConnection, skip: Int): String? {
        val b = ic.getTextBeforeCursor(64 + skip, 0)?.toString().orEmpty().dropLast(skip).trimEnd()
        if (b.isEmpty() || !isWordChar(b.last().toString())) return null
        return Regex("[\\p{L}\\p{M}\\p{N}']+$").find(b)?.value
    }

    private fun learnLastWord(ic: InputConnection) {
        val w = currentWord(ic)
        if (w.isEmpty()) return
        learn(prevWord(ic, w.length), w)
    }

    private fun learn(prev: String?, w: String) {
        if (!field.learn || !KbStore.on(this, KbStore.LEARN) || !dictLoaded) return
        predict.learn(prev, w)
        dictDirty = true
    }

    private fun saveDict() {
        if (!dictDirty || !dictLoaded) return
        dictDirty = false
        val p = predict
        val text = p.export()
        scope.launch(Dispatchers.IO) {
            runCatching {
                val f = KbStore.dictFile(this@DkKeyboardService)
                val tmp = java.io.File(f.parentFile, f.name + ".tmp")
                tmp.writeText(text)
                tmp.renameTo(f)
            }
        }
    }

    private fun autoShift() {
        if (capsLock) return
        val ic = ic()
        val want = page == Page.LETTERS && lang == KbLang.EN && field.autoCap && KbStore.on(this, KbStore.AUTOCAP) &&
            ic != null && ic.getCursorCapsMode(currentInputEditorInfo?.inputType ?: 0) != 0
        if (want != shifted) {
            shifted = want
            refreshKeys()
        }
    }

    internal fun switchLang(l: KbLang) {
        commitRoman(true)
        lang = l
        KbStore.setLang(this, l)
        page = if (field.numeric) Page.PHONE else Page.LETTERS
        shifted = false
        capsLock = false
        autoShift()
        refreshKeys()
        updateSuggestions()
    }

    internal fun refreshKeys() {
        val k = keys ?: return
        var rows = KbLayouts.rows(lang, page, shifted || capsLock)
        if (page == Page.LETTERS && lang != KbLang.HI && KbStore.on(this, KbStore.NUMROW)) {
            rows = listOf("1234567890".map { Key(it.toString()) }) + rows.map { r -> r.map { it.copy(hint = "") } }
        }
        k.rows = rows
        k.shifted = shifted
        k.capsLock = capsLock
        k.requestLayout()
    }

    // ------------------------------------------------------------ सुझाव

    internal fun updateSuggestions() {
        val s = strip ?: return
        val ic = ic()
        if (ic == null || !field.suggest || page == Page.PHONE) {
            suggestions = emptyList(); s.suggestions = emptyList(); s.primary = -1
            return
        }
        val out: List<String>
        var primary = -1
        if (roman.isNotEmpty()) {
            val w = roman.toString()
            val deva = Translit.options(w)
            out = (deva + "\"$w\"").distinct().take(3)
            primary = 0
            sugPrefix = w
        } else {
            val word = currentWord(ic)
            sugPrefix = word
            if (!dictLoaded) {
                out = emptyList()
            } else if (word.isEmpty()) {
                out = predict.next(prevWord(ic, 0), 3)
            } else {
                val fix = if (field.autocorrect && lang == KbLang.EN) predict.correction(word) else null
                val list = predict.suggest(word, prevWord(ic, word.length), 3).toMutableList()
                if (fix != null) {
                    list.remove(fix)
                    list.add(0, fix)
                    primary = 0
                }
                // जो लिखा वही (बदलना न चाहें) - उद्धरण में
                out = if (fix != null && fix != word) (list.take(2) + "\"$word\"").distinct() else list.take(3)
            }
        }
        suggestions = out
        s.suggestions = out
        s.primary = primary
    }

    override fun onSuggestion(i: Int, s: String) {
        val ic = ic() ?: return
        val literal = s.length > 2 && s.startsWith("\"") && s.endsWith("\"")
        val pick = if (literal) s.substring(1, s.length - 1) else s
        undo = null
        if (roman.isNotEmpty()) {
            roman.setLength(0)
            ic.commitText("$pick ", 1)
            if (literal) learn(null, pick)
        } else {
            val word = currentWord(ic)
            ic.beginBatchEdit()
            if (word.isNotEmpty()) ic.deleteSurroundingText(word.length, 0)
            ic.commitText("$pick ", 1)
            ic.endBatchEdit()
            learn(prevWord(ic, pick.length + 1), pick)
        }
        lastSpaceAt = 0
        autoShift()
        updateSuggestions()
    }

    /** सुझाव पर लंबा दबाना = अपने शब्दकोश से हटाओ */
    override fun onSuggestionLong(i: Int, s: String) {
        val w = s.trim('"')
        if (!dictLoaded) return
        predict.forget(w)
        dictDirty = true
        saveDict()
        android.widget.Toast.makeText(this, "\"$w\" अपने शब्दकोश से हटाया", android.widget.Toast.LENGTH_SHORT).show()
        updateSuggestions()
    }

    // ------------------------------------------------------------ टूलबार

    override fun onLogo() {
        // DK गोला = टूल / सुझाव के बीच: अभी के सुझाव हटाओ ताकि टूल दिखें
        if (panel != null) closePanel() else { strip?.suggestions = emptyList() }
    }

    override fun onTool(t: KbTool) {
        when (t) {
            KbTool.SETTINGS -> openSettings()
            else -> if (panelTool == t) closePanel() else openPanel(t)
        }
    }

    override fun onHide() {
        if (panel != null) {
            if (panelTool == KbTool.MIC) voice?.stop()
            closePanel()
        } else {
            requestHideSelf(0)
        }
    }

    internal fun openSettings() {
        runCatching {
            startActivity(Intent(this, com.dk.assistant.SettingsActivity::class.java).putExtra("section", "keyboard").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        requestHideSelf(0)
    }

    internal fun hasMic(): Boolean = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** ⌫ / ABC जैसे बटन पैनल के अंदर से */
    internal fun deleteFromPanel() = delete()

    // ------------------------------------------------------------ क्लिपबोर्ड

    private fun onClipChanged() {
        if (!KbStore.on(this, KbStore.CLIP_HISTORY) || field.password) return
        runCatching {
            val cm = getSystemService(ClipboardManager::class.java) ?: return
            val clip = cm.primaryClip ?: return
            val sensitive = clip.description?.extras?.getBoolean(EXTRA_IS_SENSITIVE, false) == true
            val t = clip.getItemAt(0)?.text?.toString()
            clips.add(t, sensitive)
        }
    }

    internal fun copyText(t: String) {
        val cm = getSystemService(ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(ClipData.newPlainText("DK Keyboard", t))
    }

    /** पूरा लिखा टेक्स्ट (अनुवाद के लिए) */
    internal fun fieldText(): String {
        val ic = ic() ?: return ""
        val et = ic.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = 4000 }, 0)
        return et?.text?.toString() ?: (ic.getTextBeforeCursor(2000, 0)?.toString().orEmpty() + ic.getTextAfterCursor(2000, 0)?.toString().orEmpty())
    }

    companion object {
        const val DOUBLE_TAP_MS = 350L
        const val DEL_LOOKBACK = 16
        /** ClipDescription.EXTRA_IS_SENSITIVE (API 33) - नाम सीधे नहीं ले सकते (minSdk 26) */
        const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"

        fun enabled(c: Context): Boolean {
            val imm = c.getSystemService(InputMethodManager::class.java) ?: return false
            return imm.enabledInputMethodList.any { it.packageName == c.packageName && it.serviceName == DkKeyboardService::class.java.name }
        }

        fun isDefault(c: Context): Boolean {
            val id = android.provider.Settings.Secure.getString(c.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
            val cn = android.content.ComponentName.unflattenFromString(id) ?: return false
            return cn.packageName == c.packageName && cn.className == DkKeyboardService::class.java.name
        }
    }
}
