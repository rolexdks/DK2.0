package com.dk.assistant.typewriter

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.FrameLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 9 दिसंबर 2026 (मालिक: "पुराना कीबोर्ड पूरा हटाओ, उसकी जगह DK Typewriter Keyboard - तस्वीर जैसा हूबहू"):
 * Android InputMethodService. Settings -> भाषा और इनपुट -> कीबोर्ड में "DK Typewriter Keyboard" - हर ऐप में.
 *
 * - लिखना: अक्षर सीधे commit; Hinglish = रोमन "composing", स्पेस पर देवनागरी ([TwTranslit]).
 * - सुझाव / ऑटो-करेक्ट / अगला शब्द / swipe = [TwPredict], [TwSwipe] (फ़ोन में ही). पासवर्ड खाना = कुछ नहीं सीखता ([TwPrivacy]).
 * - आवाज़ / कंपन = [TwSound]. भूत (👻) = [TwGhostVoice]: बोला हुआ अक्षर-अक्षर टाइप, हर अक्षर का बटन स्क्रीन पर दबता है.
 * - आकार = [TwSize] (फ़ोन/टैबलेट x खड़ा/लेटा अलग; चाहें तो हर ऐप के लिए अलग). घुमाने पर नया हिसाब, crash नहीं.
 * लिखा हुआ टेक्स्ट कभी लॉग / सेव नहीं होता.
 */
class TwKeyboardService : InputMethodService(), TwKeyboardView.Listener, TwVoice.Cb {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var predict = TwPredict(emptyList())
    private var dictLoaded = false
    private var dictDirty = false
    private val clips = TwClip()
    private var sound: TwSound? = null

    private var lang = TwLang.EN
    private var page = TwPage.LETTERS
    private var shifted = false
    private var capsLock = false
    private var lastShiftAt = 0L
    private var lastSpaceAt = 0L
    private var field = TwPrivacy.field(1, 0)
    private val roman = StringBuilder()
    private var undoFix: Pair<String, String>? = null

    private var root: FrameLayout? = null
    private var view: TwKeyboardView? = null
    private var panel: View? = null
    private var ghost: TwGhostVoice? = null
    private val ghostQueue = ArrayDeque<String>()
    private var ghostTyping = false
    private var sugList: List<String> = emptyList()
    // 9 दिसंबर 2026 (मालिक: ईमेल + Hinglish के सही सुझाव)
    private var hinglishList: List<String> = emptyList()
    private var emails: List<String> = emptyList()
    private var emailField = false
    private var emailPicks: Set<String> = emptySet()
    private var swipeRest: List<String> = emptyList()

    // सब-मिटाओ का Undo
    private var cleared: String? = null
    private val clearTimeout = Runnable { cleared = null; view?.center = TwKeyboardView.Center.SUGGEST }
    private val confirmTimeout = Runnable { if (view?.center == TwKeyboardView.Center.CONFIRM) view?.center = TwKeyboardView.Center.SUGGEST }
    private val msgTimeout = Runnable { if (view?.center == TwKeyboardView.Center.MESSAGE) view?.center = TwKeyboardView.Center.SUGGEST }

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { onClipChanged() }

    override fun onCreate() {
        super.onCreate()
        sound = TwSound(this)
        scope.launch {
            val words = withContext(Dispatchers.IO) { TwPrefs.baseWords(this@TwKeyboardService) }
            hinglishList = withContext(Dispatchers.IO) { TwPrefs.hinglishWords(this@TwKeyboardService) }
            val p = TwPredict(words)
            withContext(Dispatchers.IO) { TwPrefs.loadDict(this@TwKeyboardService, p) }
            predict = p
            dictLoaded = true
            updateSuggestions()
        }
        runCatching { getSystemService(ClipboardManager::class.java)?.addPrimaryClipChangedListener(clipListener) }
    }

    override fun onDestroy() {
        runCatching { getSystemService(ClipboardManager::class.java)?.removePrimaryClipChangedListener(clipListener) }
        stopGhost()
        saveDict()
        sound?.release()
        scope.cancel()
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val r = object : FrameLayout(this) {}
        val v = TwKeyboardView(this, this)
        r.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM))
        r.setOnApplyWindowInsetsListener { _, ins ->
            v.navInset = navBottom(ins)
            ins
        }
        root = r
        view = v
        panel = null
        applyPrefs()
        return r
    }

    @Suppress("DEPRECATION")
    private fun navBottom(ins: WindowInsets): Int =
        if (Build.VERSION.SDK_INT >= 30) ins.getInsets(WindowInsets.Type.navigationBars()).bottom else ins.systemWindowInsetBottom

    /** ऐप सिर्फ़ कीबोर्ड वाला हिस्सा ढका माने; छूना सिर्फ़ कीबोर्ड पर (तैरते / एक-हाथ में बाकी जगह ऐप की) */
    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        val r = root ?: return
        val v = view ?: return
        if (!v.isLaidOut) return
        val top = v.top + v.kb.top.toInt()
        outInsets.contentTopInsets = if (v.resizing) v.top + v.height - v.navInset - (v.size.heightDp * resources.displayMetrics.density).toInt() else top
        outInsets.visibleTopInsets = outInsets.contentTopInsets
        if (v.resizing || panel != null) {
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_FRAME
        } else {
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
            val l = if (v.oneHand != 0) 0 else v.kb.left.toInt()
            val rr = if (v.oneHand != 0) r.width else v.kb.right.toInt()
            outInsets.touchableRegion.set(l, top, rr, r.height)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // घुमाया / टैबलेट-मोड: उसी प्रोफ़ाइल का आकार (crash नहीं, view खुद नया हिसाब करता है)
        main.post { applySize(); view?.requestLayout() }
    }

    // ------------------------------------------------------------ सेटिंग लागू

    private fun nightUi() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun applyPrefs() {
        val v = view ?: return
        val on = TwPrefs.langs(this)
        if (lang !in on) lang = TwPrefs.lang(this)
        v.theme = TwPrefs.theme(this, nightUi())
        v.keyScale = TwPrefs.int(this, TwPrefs.KEY_SCALE) / 100f
        v.split = TwPrefs.on(this, TwPrefs.SPLIT)
        v.oneHand = if (TwPrefs.on(this, TwPrefs.ONE_HAND)) (if (TwPrefs.str(this, TwPrefs.ONE_HAND_SIDE) == "left") -1 else 1) else 0
        v.longPressMs = TwPrefs.int(this, TwPrefs.LONG_PRESS).toLong().coerceIn(200L, 900L)
        v.swipeOn = TwPrefs.on(this, TwPrefs.SWIPE)
        v.capsLabels = TwPrefs.on(this, TwPrefs.CAPS_LABELS)
        v.textTypeface = font(TwPrefs.str(this, TwPrefs.FONT))
        sound?.load(this)
        refreshKeys()
        applySize()
    }

    private fun font(id: String): Typeface = when (id) {
        "serif" -> Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        "mono" -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        "sans" -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        else -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }

    private fun tablet() = resources.configuration.smallestScreenWidthDp >= 600
    private fun land() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    private fun profile() = TwSize.profile(tablet(), land())
    private fun app(): String? = currentInputEditorInfo?.packageName

    private fun screenDp(): Pair<Float, Float> {
        val dm = resources.displayMetrics
        return dm.widthPixels / dm.density to dm.heightPixels / dm.density
    }

    private fun applySize() {
        val v = view ?: return
        val (w, h) = screenDp()
        val rows = v.rows.size
        val lim = TwSize.limits(w, h, rows)
        v.limits = lim
        v.setScreen(h)
        val saved = TwPrefs.size(this, profile(), app())
        v.size = (saved ?: TwSize.default(w, h, tablet(), land(), rows)).clamp(lim)
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        roman.setLength(0)
        undoFix = null
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val ei = info ?: EditorInfo()
        if (!restarting) {
            lang = TwPrefs.lang(this)
            fromSubtype(currentSubtype())?.let { if (it in TwPrefs.langs(this)) lang = it }
        }
        field = TwPrivacy.field(ei.inputType, ei.imeOptions, TwPrefs.on(this, TwPrefs.SUGGEST), TwPrefs.on(this, TwPrefs.AUTOCORRECT))
        emailField = (ei.inputType and TwPrivacy.CLASS_MASK) == TwPrivacy.CLASS_TEXT &&
            (ei.inputType and TwPrivacy.VAR_MASK).let { it == TwPrivacy.VAR_EMAIL || it == TwPrivacy.VAR_WEB_EMAIL }
        if (field.suggest) scope.launch {
            emails = withContext(Dispatchers.IO) { runCatching { TwEmailSource.load(this@TwKeyboardService) }.getOrDefault(emptyList()) }
            updateSuggestions()
        }
        page = if (field.numeric) TwPage.PHONE else TwPage.LETTERS
        capsLock = false
        closePanel()
        applyPrefs()
        view?.langTitle = lang.title
        autoShift()
        updateSuggestions()
        if (TwPrefs.on(this, TwPrefs.RESIZE_PENDING)) {
            TwPrefs.set(this, TwPrefs.RESIZE_PENDING, false)
            main.postDelayed({ view?.startResize() }, 250)
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        // ईमेल-खाने में लिखा ईमेल अगली बार सुझाव के लिए (सिर्फ़ फ़ोन में; पासवर्ड / incognito में नहीं)
        if (emailField && field.learn && TwPrefs.on(this, TwPrefs.LEARN)) runCatching {
            ic()?.let { fieldText(it) }?.trim()?.takeIf { TwEmails.isEmail(it) }?.let { TwPrefs.rememberEmail(this, it) }
        }
        stopGhost()
        commitRoman(convert = true)
        currentInputConnection?.finishComposingText()
        closePanel()
        view?.let { if (it.resizing) it.stopResize(true) }
        saveDict()
        super.onFinishInputView(finishingInput)
    }

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        fromSubtype(newSubtype)?.let { switchLang(it) }
    }

    private fun currentSubtype(): InputMethodSubtype? = runCatching { getSystemService(InputMethodManager::class.java)?.currentInputMethodSubtype }.getOrNull()

    @Suppress("DEPRECATION")
    private fun fromSubtype(s: InputMethodSubtype?): TwLang? = s?.let { TwLang.fromSubtype(it.extraValue, if (Build.VERSION.SDK_INT >= 24) it.languageTag.ifEmpty { it.locale } else it.locale) }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (roman.isNotEmpty() && (candidatesStart < 0 || newSelStart != candidatesEnd || newSelEnd != newSelStart)) {
            roman.setLength(0)
            currentInputConnection?.finishComposingText()
        }
        if (oldSelStart != newSelStart) undoFix = null
        main.removeCallbacks(sugRun)
        main.postDelayed(sugRun, 40)
    }

    private val sugRun = Runnable { updateSuggestions() }

    private fun ic(): InputConnection? = currentInputConnection

    // ------------------------------------------------------------ बटन

    override fun press(k: TwKey) {
        sound?.haptic(view)
        sound?.play(when (k.kind) {
            TwKind.SPACE -> TwSound.Kind.SPACE
            TwKind.ENTER -> TwSound.Kind.ENTER
            TwKind.DELETE -> TwSound.Kind.DELETE
            else -> TwSound.Kind.LETTER
        })
    }

    override fun onKey(k: TwKey) {
        if (view?.center == TwKeyboardView.Center.CONFIRM) view?.center = TwKeyboardView.Center.SUGGEST
        when (k.kind) {
            TwKind.SHIFT -> shiftTap()
            TwKind.DELETE -> delete()
            TwKind.ENTER -> enter()
            TwKind.SPACE -> space()
            TwKind.SYMBOLS -> { commitRoman(true); page = TwPage.SYMBOLS; refreshKeys() }
            TwKind.MORE -> { page = TwPage.SYMBOLS2; refreshKeys() }
            TwKind.LETTERS -> { page = if (field.numeric && page != TwPage.PHONE && page != TwPage.LETTERS) TwPage.PHONE else TwPage.LETTERS; refreshKeys() }
            TwKind.EMOJI -> if (TwPrefs.on(this, TwPrefs.EMOJI)) openEmoji(false) else typeText(",")
            TwKind.LETTER -> typeText(if (shifted || capsLock) k.text.let { if (it.length == 1) it.uppercase() else it } else k.text)
        }
    }

    override fun onText(t: String) {
        sound?.play(TwSound.Kind.LETTER)
        typeText(t)
    }

    override fun onDeleteRepeat() {
        sound?.play(TwSound.Kind.DELETE)
        delete()
    }

    override fun onSpaceLong() {
        getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
    }

    override fun onCursor(steps: Int) {
        commitRoman(true)
        val ic = ic() ?: return
        val ex = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (ex?.text != null && ex.selectionStart >= 0) {
            val pos = (ex.selectionEnd + steps).coerceIn(0, ex.text.length)
            ic.setSelection(ex.startOffset + pos, ex.startOffset + pos)
        } else {
            val code = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
            repeat(kotlin.math.abs(steps).coerceAtMost(40)) { sendDownUpKeyEvents(code) }
        }
        updateSuggestions()
    }

    override fun onSwipeWord(path: String) {
        val ic = ic() ?: return
        if (!lang.latin || !dictLoaded) { typeText(path.last().toString()); return }
        val m = TwSwipe.match(path, predict.vocabulary(), 4)
        if (m.isEmpty()) return
        commitRoman(true)
        var w = m.first()
        if (shifted || capsLock) w = if (capsLock) w.uppercase() else w.replaceFirstChar { it.uppercase() }
        val before = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
        val pre = if (before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
        ic.commitText("$pre$w ", 1)
        learn(null, w)
        swipeRest = m.drop(1).take(3)
        if (shifted && !capsLock) { shifted = false; refreshKeys() }
        lastSpaceAt = 0
        view?.suggestions = swipeRest
        sugList = swipeRest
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

    private fun typeText(s: String) {
        val ic = ic() ?: return
        undoFix = null
        swipeRest = emptyList()
        if (lang == TwLang.HINGLISH && page == TwPage.LETTERS && s.length == 1 && s[0].isLetter() && s[0].code < 128 && !field.password && !field.numeric) {
            roman.append(s)
            ic.setComposingText(roman, 1)
        } else {
            if (roman.isNotEmpty()) commitRoman(convert = !isWordChar(s))
            if (!isWordChar(s)) learnLastWord(ic)
            // auto-punctuation: "शब्द ." -> "शब्द. " (चिह्न से पहले की खाली जगह हटे, बाद में आए)
            if (TwPrefs.on(this, TwPrefs.AUTOPUNCT) && !field.password && s.length == 1 && s[0] in ".,?!;:" && lastSpaceAt == AUTO_SPACE) {
                val b = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
                if (b == " ") { ic.deleteSurroundingText(1, 0); ic.commitText("$s ", 1); lastSpaceAt = AUTO_SPACE; autoShift(); updateSuggestions(); return }
            }
            ic.commitText(s, 1)
        }
        lastSpaceAt = 0
        if (shifted && !capsLock) { shifted = false; refreshKeys() }
        if (!isWordChar(s)) autoShift()
        updateSuggestions()
    }

    private fun commitRoman(convert: Boolean) {
        if (roman.isEmpty()) return
        val w = roman.toString()
        roman.setLength(0)
        ic()?.commitText(if (convert) TwTranslit.word(w) else w, 1)
    }

    private fun delete() {
        val ic = ic() ?: return
        undoFix?.let { (orig, fixed) ->
            undoFix = null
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
            val n = if (before == null) 0 else TwText.deleteCount(before)
            if (n > 0) ic.deleteSurroundingText(n, 0) else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
        lastSpaceAt = 0
        if (!capsLock) autoShift()
        updateSuggestions()
    }

    private fun enter() {
        val ic = ic() ?: return
        commitRoman(true)
        learnLastWord(ic)
        undoFix = null
        when {
            field.action != 0 -> ic.performEditorAction(field.action)
            field.multiLine -> { ic.commitText("\n", 1); autoShift() }
            else -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
        lastSpaceAt = 0
        updateSuggestions()
    }

    private fun space() {
        val ic = ic() ?: return
        val now = System.currentTimeMillis()
        swipeRest = emptyList()
        if (roman.isNotEmpty()) {
            commitRoman(true)
            ic.commitText(" ", 1)
            lastSpaceAt = now
            autoShift(); updateSuggestions()
            return
        }
        // दो बार स्पेस = ". "
        if (TwPrefs.on(this, TwPrefs.AUTOPUNCT) && now - lastSpaceAt < DOUBLE_TAP_MS && lang != TwLang.HI && lang != TwLang.MR && !field.password) {
            val b = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
            if (b.length == 2 && b[1] == ' ' && b[0].isLetterOrDigit()) {
                ic.deleteSurroundingText(1, 0)
                ic.commitText(". ", 1)
                lastSpaceAt = 0
                autoShift(); updateSuggestions()
                return
            }
        }
        val word = currentWord(ic)
        val fixed = if (field.autocorrect && lang == TwLang.EN && word.isNotEmpty() && dictLoaded) predict.fix(word) else null
        if (fixed != null && fixed != word) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(word.length, 0)
            ic.commitText("$fixed ", 1)
            ic.endBatchEdit()
            undoFix = word to fixed
            learn(prevWord(ic, fixed.length + 1), fixed)
        } else {
            learnLastWord(ic)
            ic.commitText(" ", 1)
        }
        lastSpaceAt = now
        autoShift()
        updateSuggestions()
    }

    private fun currentWord(ic: InputConnection): String {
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
        if (w.isNotEmpty()) learn(prevWord(ic, w.length), w)
    }

    private fun learn(prev: String?, w: String) {
        if (!field.learn || !TwPrefs.on(this, TwPrefs.LEARN) || !dictLoaded) return
        predict.learn(prev, w)
        dictDirty = true
    }

    private fun saveDict() {
        if (!dictDirty || !dictLoaded) return
        dictDirty = false
        val p = predict
        scope.launch(Dispatchers.IO) { TwPrefs.saveDict(this@TwKeyboardService, p) }
    }

    private fun autoShift() {
        if (capsLock) return
        val ic = ic()
        val want = page == TwPage.LETTERS && lang.latin && lang != TwLang.HINGLISH && field.autoCap && TwPrefs.on(this, TwPrefs.AUTOCAP) &&
            ic != null && ic.getCursorCapsMode(currentInputEditorInfo?.inputType ?: 0) != 0
        if (want != shifted) { shifted = want; refreshKeys() }
    }

    private fun switchLang(l: TwLang) {
        commitRoman(true)
        lang = l
        TwPrefs.setLang(this, l)
        page = if (field.numeric) TwPage.PHONE else TwPage.LETTERS
        shifted = false
        capsLock = false
        view?.langTitle = l.title
        refreshKeys()
        applySize()
        autoShift()
        updateSuggestions()
        if (ghost?.running == true) { stopGhost(); startGhost() }
    }

    private fun refreshKeys() {
        val v = view ?: return
        val numRow = TwPrefs.on(this, TwPrefs.NUMROW)
        val before = v.rows.size
        v.rows = TwLayouts.rows(lang, page, shifted || capsLock, numRow, TwPrefs.on(this, TwPrefs.SPLIT))
        v.shift = if (capsLock) 2 else if (shifted) 1 else 0
        v.langTitle = lang.title
        if (before != v.rows.size) applySize()
    }

    // ------------------------------------------------------------ सुझाव

    private fun updateSuggestions() {
        val v = view ?: return
        if (swipeRest.isNotEmpty()) return
        val ic = ic()
        if (ic == null || !field.suggest || page == TwPage.PHONE || !TwPrefs.on(this, TwPrefs.SUGGEST)) {
            sugList = emptyList(); v.suggestions = emptyList(); return
        }
        // ईमेल: सेव ईमेल पूरे (एक टैप में भरें)
        emailPicks = emptySet()
        if (roman.isEmpty() && (emailField || field.suggest)) {
            val tok = TwEmails.token(ic.getTextBeforeCursor(96, 0)?.toString().orEmpty())
            if (emailField || tok.contains('@')) {
                val es = TwEmails.suggest(tok, emails, emailField)
                if (es.isNotEmpty()) {
                    emailPicks = es.toSet()
                    sugList = TwEmails.arrange(es)
                    v.suggestions = sugList
                    return
                }
            }
        }
        val out: List<String> = if (roman.isNotEmpty()) {
            val w = roman.toString()
            predict.hinglish(w, TwTranslit.options(w), hinglishList) { TwTranslit.word(it) }
        } else {
            val word = currentWord(ic)
            when {
                !dictLoaded -> emptyList()
                word.isEmpty() -> predict.next(prevWord(ic, 0), 3)
                else -> {
                    val fix = if (field.autocorrect && lang == TwLang.EN) predict.fix(word) else null
                    val list = predict.suggest(word, prevWord(ic, word.length), 3).toMutableList()
                    if (fix != null) { list.remove(fix); list.add(0, fix) }
                    if (fix != null && fix != word) (list.take(2) + "\"$word\"").distinct() else list.take(3)
                }
            }
        }
        // बीच वाले खाने में सबसे अच्छा (Gboard जैसा): [2, 1, 3]
        sugList = TwEmails.arrange(out)
        v.suggestions = sugList
    }

    private fun pickSuggestion(s0: String) {
        val ic = ic() ?: return
        if (s0.isEmpty()) return
        val literal = s0.length > 2 && s0.startsWith("\"") && s0.endsWith("\"")
        val pick = if (literal) s0.substring(1, s0.length - 1) else s0
        undoFix = null
        sound?.play(TwSound.Kind.LETTER)
        if (pick in emailPicks) {
            // ईमेल: लिखा टुकड़ा हटाकर पूरा ईमेल (ईमेल-खाने में बाद में खाली जगह नहीं)
            val tok = TwEmails.token(ic.getTextBeforeCursor(96, 0)?.toString().orEmpty())
            ic.beginBatchEdit()
            if (tok.isNotEmpty()) ic.deleteSurroundingText(tok.length, 0)
            ic.commitText(if (emailField) pick else "$pick ", 1)
            ic.endBatchEdit()
            emailPicks = emptySet()
            updateSuggestions()
            return
        }
        if (swipeRest.isNotEmpty()) {
            // swipe का दूसरा शब्द: पिछला swipe वाला शब्द बदलो
            val b = ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
            val last = Regex("(\\S+) $").find(b)?.groupValues?.get(1)
            if (last != null) ic.deleteSurroundingText(last.length + 1, 0)
            ic.commitText("$pick ", 1)
            swipeRest = emptyList()
        } else if (roman.isNotEmpty()) {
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
        lastSpaceAt = AUTO_SPACE
        autoShift()
        updateSuggestions()
    }

    // ------------------------------------------------------------ पट्टी

    override fun onZone(z: TwZone, slot: Int, long: Boolean) {
        val v = view ?: return
        sound?.haptic(view)
        when (z) {
            TwZone.KEYBOARD -> if (long) getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
                else if (panel != null) closePanel() else requestHideSelf(0)
            TwZone.LANGUAGE -> if (long) openLanguages() else switchLang(TwLang.next(lang, TwPrefs.langs(this)))
            TwZone.CENTER -> when (v.center) {
                TwKeyboardView.Center.SUGGEST -> if (!long) sugList.getOrNull(slot)?.let { pickSuggestion(it) }
                    else sugList.getOrNull(slot)?.trim('"')?.takeIf { it.isNotEmpty() && dictLoaded }?.let { w ->
                        predict.forget(w); dictDirty = true; saveDict(); message("\"$w\" शब्दकोश से हटाया"); updateSuggestions()
                    }
                TwKeyboardView.Center.CONFIRM -> doClearAll()
                TwKeyboardView.Center.UNDO -> undoClear()
                TwKeyboardView.Center.GHOST -> stopGhost()
                TwKeyboardView.Center.MESSAGE -> v.center = TwKeyboardView.Center.SUGGEST
            }
            TwZone.CLEAR -> clearAll()
            TwZone.SETTINGS -> if (long) v.openQuick() else openSettings()
            TwZone.GHOST -> if (ghost?.running == true || ghostTyping) stopGhost() else startGhost()
        }
    }

    override fun onQuick(item: TwKeyboardView.Quick) {
        when (item) {
            TwKeyboardView.Quick.RESIZE -> view?.startResize()
            TwKeyboardView.Quick.NEXT_LANG -> switchLang(TwLang.next(lang, TwPrefs.langs(this)))
            TwKeyboardView.Quick.THEME -> {
                val ids = listOf(TwTheme.PEARL, TwTheme.BLACK, TwTheme.VINTAGE)
                val cur = TwPrefs.str(this, TwPrefs.THEME)
                TwPrefs.set(this, TwPrefs.THEME, ids[(ids.indexOf(cur) + 1).mod(ids.size)])
                applyPrefs()
            }
            TwKeyboardView.Quick.SPLIT -> { TwPrefs.set(this, TwPrefs.SPLIT, !TwPrefs.on(this, TwPrefs.SPLIT)); applyPrefs() }
            TwKeyboardView.Quick.ONE_HAND -> { TwPrefs.set(this, TwPrefs.ONE_HAND, !TwPrefs.on(this, TwPrefs.ONE_HAND)); applyPrefs() }
            TwKeyboardView.Quick.UNDO -> if (cleared != null) undoClear() else {
                ic()?.let { ic ->
                    val t = android.os.SystemClock.uptimeMillis()
                    ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Z, 0, KeyEvent.META_CTRL_ON))
                    ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_Z, 0, KeyEvent.META_CTRL_ON))
                }
            }
        }
    }

    override fun onOneHand(action: Int) {
        if (action == 0) TwPrefs.set(this, TwPrefs.ONE_HAND_SIDE, if (TwPrefs.str(this, TwPrefs.ONE_HAND_SIDE) == "left") "right" else "left")
        else TwPrefs.set(this, TwPrefs.ONE_HAND, false)
        applyPrefs()
    }

    override fun onResizeDone(s: TwSize) {
        TwPrefs.setSize(this, profile(), app(), s)
        message("आकार सेव (${if (tablet()) "टैबलेट" else "फ़ोन"} • ${if (land()) "लेटा" else "खड़ा"})")
    }

    override fun onResizeReset(): TwSize {
        TwPrefs.clearSize(this, profile(), app())
        val (w, h) = screenDp()
        return TwSize.default(w, h, tablet(), land(), view?.rows?.size ?: 4).clamp(TwSize.limits(w, h, view?.rows?.size ?: 4))
    }

    private fun message(t: String) {
        val v = view ?: return
        v.centerText = t
        v.center = TwKeyboardView.Center.MESSAGE
        main.removeCallbacks(msgTimeout)
        main.postDelayed(msgTimeout, 2200)
    }

    private fun openSettings() {
        runCatching {
            startActivity(Intent(this, com.dk.assistant.SettingsActivity::class.java).putExtra("section", "keyboard").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        requestHideSelf(0)
    }

    // ------------------------------------------------------------ सब चुनो + मिटाओ

    private fun fieldText(ic: InputConnection): String? {
        val et = ic.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = 100_000 }, 0)
        return et?.text?.toString()
    }

    private fun clearAll() {
        val ic = ic() ?: return
        commitRoman(true)
        val t = fieldText(ic) ?: (ic.getTextBeforeCursor(5000, 0)?.toString().orEmpty() + ic.getTextAfterCursor(5000, 0)?.toString().orEmpty())
        if (t.isEmpty()) { message("खाना पहले से खाली है"); return }
        if (t.length > LONG_CONFIRM) {
            view?.centerText = "सब ${t.length} अक्षर मिटाएँ? यहाँ टैप = हाँ"
            view?.center = TwKeyboardView.Center.CONFIRM
            main.removeCallbacks(confirmTimeout)
            main.postDelayed(confirmTimeout, 4000)
        } else doClearAll()
    }

    private fun doClearAll() {
        val ic = ic() ?: return
        main.removeCallbacks(confirmTimeout)
        val t = fieldText(ic)
        ic.beginBatchEdit()
        if (t != null) {
            ic.setSelection(0, t.length)
            ic.commitText("", 1)
        } else {
            ic.performContextMenuAction(android.R.id.selectAll)
            ic.commitText("", 1)
        }
        ic.endBatchEdit()
        cleared = t.takeUnless { field.password }
        sound?.play(TwSound.Kind.DELETE)
        val v = view ?: return
        if (cleared != null) {
            v.centerText = "सब मिटाया • Undo"
            v.center = TwKeyboardView.Center.UNDO
            main.removeCallbacks(clearTimeout)
            main.postDelayed(clearTimeout, UNDO_MS)
        } else v.center = TwKeyboardView.Center.SUGGEST
        autoShift()
    }

    private fun undoClear() {
        val t = cleared ?: return
        cleared = null
        main.removeCallbacks(clearTimeout)
        ic()?.commitText(t, 1)
        view?.center = TwKeyboardView.Center.SUGGEST
        updateSuggestions()
    }

    // ------------------------------------------------------------ पैनल

    private fun openEmoji(clip: Boolean) {
        commitRoman(true)
        val v = view ?: return
        val recent = TwEmoji.parseRecent(TwPrefs.str(this, TwPrefs.EMOJI_RECENT))
        val clipsOn = TwPrefs.on(this, TwPrefs.CLIP_HISTORY) && !field.password
        showPanel(TwPanels.emoji(this, v.theme, recent, if (clipsOn) clips.list() else null, clip,
            onEmoji = { e ->
                sound?.play(TwSound.Kind.LETTER); sound?.haptic(view)
                ic()?.commitText(e, 1)
                TwPrefs.set(this, TwPrefs.EMOJI_RECENT, TwEmoji.pushRecent(TwEmoji.parseRecent(TwPrefs.str(this, TwPrefs.EMOJI_RECENT)), e).joinToString(" "))
            },
            onClip = { t -> ic()?.commitText(t, 1); closePanel() },
            onClearClips = { clips.clear() },
            onDelete = { sound?.play(TwSound.Kind.DELETE); delete() },
            onClose = { closePanel() }))
    }

    private fun openLanguages() {
        val v = view ?: return
        showPanel(TwPanels.languages(this, v.theme, TwPrefs.langs(this), lang,
            onPick = { l ->
                val on = TwPrefs.langs(this)
                if (l !in on) TwPrefs.setLangs(this, on + l)
                closePanel(); switchLang(l)
            },
            onManage = { closePanel(); openSettings() },
            onClose = { closePanel() }))
    }

    private fun showPanel(p: View) {
        val r = root ?: return
        val v = view ?: return
        closePanel()
        val rect = v.panelRect()
        val lp = FrameLayout.LayoutParams(rect.width().toInt(), rect.height().toInt())
        lp.leftMargin = rect.left.toInt()
        lp.topMargin = v.top + rect.top.toInt()
        r.addView(p, lp)
        panel = p
    }

    private fun closePanel() {
        panel?.let { root?.removeView(it) }
        panel = null
    }

    // ------------------------------------------------------------ क्लिपबोर्ड

    private fun onClipChanged() {
        if (!TwPrefs.on(this, TwPrefs.CLIP_HISTORY) || field.password) return
        runCatching {
            val cm = getSystemService(ClipboardManager::class.java) ?: return
            val clip = cm.primaryClip ?: return
            val sensitive = clip.description?.extras?.getBoolean(EXTRA_IS_SENSITIVE, false) == true
            clips.add(clip.getItemAt(0)?.text?.toString(), sensitive)
        }
    }

    // ------------------------------------------------------------ 👻 भूत

    private fun hasMic() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun startGhost() {
        val v = view ?: return
        if (field.password) { message("पासवर्ड खाने में भूत बंद है"); return }
        if (!hasMic()) {
            runCatching { startActivity(Intent(this, TwPermActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            message("माइक की इजाज़त दें, फिर 👻 दबाएँ")
            return
        }
        commitRoman(true)
        val g = ghost ?: TwGhostVoice(this, this).also { ghost = it }
        v.ghostOn = true
        v.centerText = ""
        g.start(lang)
    }

    private fun stopGhost() {
        ghost?.stop()
        view?.ghostOn = false
        view?.centerText = ""
    }

    override fun ready() { view?.centerText = "" }
    override fun level(rms: Float) { view?.ghostLevel = rms }
    override fun partial(t: String) { if (view?.ghostOn == true) view?.centerText = t }

    override fun final(t: String) {
        val ic = ic() ?: return
        val before = ic.getTextBeforeCursor(64, 0)
        val queued = ghostQueue.joinToString("")
        val shaped = TwVoiceText.shape(t, lang, (before?.toString().orEmpty()) + queued)
        if (shaped.isEmpty()) return
        view?.centerText = ""
        // अक्षर-अक्षर (code point; देवनागरी मात्रा अपने अक्षर के साथ भी चल जाती है)
        var i = 0
        while (i < shaped.length) {
            val cp = shaped.codePointAt(i)
            ghostQueue.addLast(String(Character.toChars(cp)))
            i += Character.charCount(cp)
        }
        if (!ghostTyping) ghostTick()
    }

    private val ghostRun = Runnable { ghostTick() }

    private fun ghostTick() {
        val ch = ghostQueue.removeFirstOrNull()
        if (ch == null) { ghostTyping = false; return }
        ghostTyping = true
        val ic = ic()
        if (ic == null) { ghostQueue.clear(); ghostTyping = false; return }
        ic.commitText(ch, 1)
        val hit = view?.ghostTap(ch) == true
        if (TwPrefs.on(this, TwPrefs.GHOST_SOUND) && (ch.isNotBlank() || ch == " ")) {
            sound?.play(if (ch == " ") TwSound.Kind.SPACE else TwSound.Kind.LETTER, force = true)
        }
        if (hit) sound?.haptic(view)
        val cps = TwPrefs.int(this, TwPrefs.GHOST_SPEED).coerceIn(3, 40)
        main.postDelayed(ghostRun, (1000L / cps).coerceAtLeast(25L))
        if (ghostQueue.isEmpty()) main.postDelayed({ updateSuggestions(); autoShift() }, 1000L / cps + 10)
    }

    override fun error(msg: String, fatal: Boolean) {
        message(msg)
        if (fatal) view?.ghostOn = false
    }

    override fun stopped() {
        view?.ghostOn = false
        if (view?.center != TwKeyboardView.Center.MESSAGE) view?.centerText = ""
    }

    companion object {
        const val DOUBLE_TAP_MS = 350L
        const val DEL_LOOKBACK = 16
        const val LONG_CONFIRM = 300
        const val UNDO_MS = 5000L
        /** सुझाव चुनने के बाद अपने-आप लगी खाली जगह (auto-punctuation इसे पहचानता है) */
        private const val AUTO_SPACE = -1L
        const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"

        fun enabled(c: Context): Boolean {
            val imm = c.getSystemService(InputMethodManager::class.java) ?: return false
            return imm.enabledInputMethodList.any { it.packageName == c.packageName && it.serviceName == TwKeyboardService::class.java.name }
        }

        fun isDefault(c: Context): Boolean {
            val id = android.provider.Settings.Secure.getString(c.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
            val cn = android.content.ComponentName.unflattenFromString(id) ?: return false
            return cn.packageName == c.packageName && cn.className == TwKeyboardService::class.java.name
        }
    }
}
