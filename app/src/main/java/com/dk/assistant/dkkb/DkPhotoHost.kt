package com.dk.assistant.dkkb

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
import com.dk.assistant.R
import com.dk.assistant.typewriter.TwGhostVoice
import com.dk.assistant.typewriter.TwLang
import com.dk.assistant.typewriter.TwTranslit
import com.dk.assistant.typewriter.TwPrefs
import com.dk.assistant.typewriter.TwPrivacy
import com.dk.assistant.typewriter.TwText
import com.dk.assistant.typewriter.TwVoice
import com.dk.assistant.typewriter.TwVoiceText

/**
 * 12 दिसंबर 2026 (मालिक: "अलग कीबोर्ड नहीं, थीम में DK कीबोर्ड 2 चुनें तो यही फ़ोटो वाला आए"):
 * DK Photo टाइपराइटर कीबोर्ड अब अलग Android कीबोर्ड नहीं - "DK Typewriter Keyboard" की ही सेवा के अंदर
 * DK कीबोर्ड 2 का view. 17 दिसंबर 2026: KB1 हटा - सेवा [com.dk.assistant.typewriter.TwKeyboardService] सीधे इसे दिखाती है.
 *
 * सेवा का onStartInputView इस view तक नहीं आता, इसलिए नया खाना = [check] (दिखते ही, हर बटन के बाद, और हर [POLL_MS]).
 * ऊपर बाएँ "English ⌄" = थीम चुनने की छोटी पट्टी (DK कीबोर्ड 1 / DK कीबोर्ड 2).
 * 12 दिसंबर 2026 (मालिक): 👻 = आवाज़ से टाइपिंग (KB1 वाला [TwGhostVoice]; बोला हुआ अक्षर-अक्षर खाने में),
 * ⚙ = कीबोर्ड सेटिंग, सब-मिटाओ = सारा लिखा. टाइप होते ही लिखा ऊपर की पट्टी में ([DKTypewriterKeyboardView.showTyped]).
 * 12 दिसंबर 2026 (बाद में, मालिक: "लिखा हुआ नहीं, सही शब्द का सुझाव आए - ऑटो-करेक्ट"): टाइपिंग में पट्टी पर [DkWords] के
 * 3 सुझाव (सही किया शब्द + आगे पूरा होने वाले / अगला शब्द), छूते ही वह शब्द + स्पेस. अंग्रेज़ी में स्पेस दबाने पर पक्की गलती
 * अपने-आप ठीक (KB1 वाला [com.dk.assistant.typewriter.TwPredict.fix]). पासवर्ड / incognito = न सुझाव, न सीखना ([TwPrivacy]).
 * 12 दिसंबर 2026 (मालिक: "कुछ भी कॉपी करें / स्क्रीनशॉट लें तो कीबोर्ड पर आए; OTP / नंबर वाली जगह पर सिर्फ़ नंबर"):
 * पट्टी के पहले खाने में 📋 चिप ([DkClipboard]) - छुओ = चिपकाओ (इमेज वहीं जहाँ ऐप ले सके). नंबर / फ़ोन / OTP खाना = [DkPage.PHONE].
 */
@SuppressLint("ViewConstructor")
class DkPhotoHost(context: Context, private val ime: Ime) : FrameLayout(context), DKTypewriterKeyboardView.Listener, TwVoice.Cb {
    /** सेवा से जुड़ाव (test में नकली) */
    interface Ime {
        fun ic(): InputConnection?
        fun info(): EditorInfo?
        fun pickIme()
        fun voice(): Boolean = false
        fun selectTheme(n: Int) {}
        /** कीबोर्ड छिपाना (⚙ खोलते समय) */
        fun hide() {}
        /** सेवा बंद / view हटा - सेवा को बताना */
        fun detached(h: DkPhotoHost) {}
    }

    private val main = Handler(Looper.getMainLooper())
    val kb = DKTypewriterKeyboardView(context, this)
    private var sound: DkKbSound? = DkKbSound(context)
    /** 17 दिसंबर 2026 (मालिक: "वाइब्रेशन अच्छा सा फील नहीं हो रहा, बढ़ाने का ऑप्शन"): अपना कंपन, ताक़त ⚙ पैनल से */
    val haptics = DkHaptics(context)
    /** audio hardware जगा रहे: आख़िरी टैप के इतनी देर बाद सोने दो */
    private val coolDown = Runnable { sound?.cool() }
    private var lastSpaceAt = 0L
    private var lastShiftTap = 0L
    private var lastInfo: EditorInfo? = null
    private val dp = resources.displayMetrics.density
    /** इस खाने में सुझाव / ऑटो-करेक्ट / सीखना चलें? (पासवर्ड, नंबर, incognito = नहीं) */
    private var rules = TwPrivacy.field(1, 0)
    /** इस खाने में सिर्फ़ नंबर-पैड (नंबर / फ़ोन / तारीख / OTP) */
    var numPad = false
        private set
    /** 📋 क्लिपबोर्ड / स्क्रीनशॉट चिप */
    val clipboard = DkClipboard(context) { main.post { refreshTyped() } }

    /** 22 दिसंबर 2026: 📋 पैनल का इतिहास (24 घंटे, पिन = 7 दिन) */
    val clipHistory = DkClipHistory(context)
    /** 📋 = कॉपी की हुई सब चीज़ें (बटनों की जगह) */
    val clipPanel = DkClipPanel(context, kb.serif, clipHistory, object : DkClipPanel.Cb {
        override fun paste(item: com.dk.assistant.typewriter.TwClip.Item) = pasteHistory(item)
        override fun abc() = hideClipPanel()
    })

    /**
     * 22 दिसंबर 2026 (मालिक: "पासवर्ड वाली जगह पर सेव पासवर्ड भी दिखें"): फ़ोन के Autofill (Google / Samsung पासवर्ड मैनेजर)
     * के सुझाव - ऊपर की पट्टी में ([showInline], Android 11+). पासवर्ड DK कभी पढ़ता / रखता नहीं - चिप Autofill खुद बनाता और भरता है.
     */
    val inlineStrip = android.widget.HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        visibility = View.GONE
        setBackgroundColor(DKTypewriterKeyboardView.TOOLBAR_BG)
        addView(android.widget.LinearLayout(context).apply { orientation = android.widget.LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL })
    }
    private val inlineRow get() = inlineStrip.getChildAt(0) as ViewGroup

    /** ⚙ लंबा दबाने पर: कीबोर्ड के अंदर की पूरी सेटिंग (बटनों के ऊपर, ऊपर की पट्टी के नीचे) */
    val panel = DkSettingsPanel(context, kb.serif, object : DkSettingsPanel.Cb {
        override fun changed() = applyPrefs()
        override fun fullSettings() = onSettings()
        override fun close() = hidePanel()
    })

    /** 😊 = पूरा इमोजी पन्ना (ऊपर कैटेगरी) */
    val emojiPanel = DkEmojiPanel(context, kb.serif, object : DkEmojiPanel.Cb {
        override fun emoji(e: String) { commitRoman(); ime.ic()?.commitText(e, 1); click(DkKbSound.Kind.KEY); refreshTyped() }
        override fun delete() { click(DkKbSound.Kind.BACKSPACE); onKey(DkKey("del", DkAction.DELETE), "") }
        override fun space() { click(DkKbSound.Kind.SPACE); onKey(DkKey(" ", DkAction.SPACE), " ") }
        override fun abc() { hideEmoji(); kb.page = DkPage.LETTERS; autoShift() }
    })

    /** "English ⌄" = भाषा चुनना */
    val langPanel = DkLangPanel(context, kb.serif, object : DkLangPanel.Cb {
        override fun picked(l: TwLang) { setLang(l); hideLang() }
        override fun phoneKeyboards() { hideLang(); ime.pickIme() }
        override fun close() = hideLang()
    })

    /**
     * ऊँचाई हमेशा कीबोर्ड जितनी: पैनल (इमोजी / भाषा / सेटिंग) उसी जगह में खिसकते हैं, कीबोर्ड लंबा नहीं होता
     * (इमोजी की जाली बहुत लंबी है - AT_MOST में वह पूरी स्क्रीन ले लेती).
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        kb.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val h = kb.measuredHeight
        val ph = MeasureSpec.makeMeasureSpec(maxOf(0, h - kb.toolbarH), MeasureSpec.EXACTLY)
        for (v in listOf(panel, emojiPanel, langPanel, clipPanel)) if (v.visibility != View.GONE) v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), ph)
        setMeasuredDimension(w, h)
    }

    private fun click(k: DkKbSound.Kind) {
        if (soundOn) { warm(); sound?.play(k) }
        if (kb.vibrate) haptics.tap(heavy = k != DkKbSound.Kind.KEY)
    }

    /** audio hardware जगाओ (और [WARM_MS] बाद सोने दो) - पहली खटक भी तुरंत */
    private fun warm() {
        if (!soundOn) return
        sound?.warm()
        main.removeCallbacks(coolDown)
        main.postDelayed(coolDown, WARM_MS)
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
        addView(panel, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply { topMargin = kb.toolbarH })
        panel.visibility = View.GONE
        for (v in listOf(emojiPanel, langPanel, clipPanel)) {
            addView(v, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply { topMargin = kb.toolbarH })
            v.visibility = View.GONE
        }
        addView(inlineStrip, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, kb.toolbarH))
        clipboard.onNew = { c ->
            if (c.image == null) c.text?.let { clipHistory.addText(it) }
            else if (!c.shot) { clipHistory.keepImage = c.image; clipHistory.addImage(c.image, false) }
        }
        applyPrefs()
        DkWords.load(context) { main.post { refreshTyped() } }
    }

    private var soundOn = true
    private var doubleSpace = true
    private var ghostCps = com.dk.assistant.dk2kb.Dk2Prefs.GHOST_SPEEDS[1]

    /** ⚙ पैनल की सहेजी सेटिंग लगाना (अक्षर का साइज़, ऊँचाई, आवाज़, कंपन, भूत की रफ़्तार) */
    fun applyPrefs() {
        val P = com.dk.assistant.dk2kb.Dk2Prefs
        kb.letterPct = P.letter(context)
        kb.heightPct = P.height(context)
        kb.keyPct = P.keys(context)
        kb.sizePct = P.size(context)
        kb.vibrate = P.vibrate(context)
        haptics.enabled = kb.vibrate
        haptics.strength = P.vibe(context)
        kb.longPress = P.longPress(context)
        doubleSpace = P.doubleSpace(context)
        soundOn = P.sound(context)
        sound?.volume = P.volume(context) / 100f
        sound?.let { s ->
            val soft = DkKbSound.Soft.values()
            s.softLetters = soft[P.soft(context, P.SOFT_LETTERS)]
            s.softReturn = soft[P.soft(context, P.SOFT_RETURN)]
            s.softNum = soft[P.soft(context, P.SOFT_NUM)]
            s.softDelete = soft[P.soft(context, P.SOFT_DELETE)]
            s.playInSilent = P.soundInSilent(context)
        }
        if (!soundOn) sound?.cool()
        ghostCps = P.ghostSpeed(context)
        kb.lang = TwPrefs.lang(context)
        // 14 दिसंबर 2026: दो परत वाली थीम (बटन की टोपी + Match Dark Mode)
        kb.darkmatter = P.darkmatter(context)
        kb.darkMode = P.matchDark(context)
    }

    // ------------------------------------------------------------ भाषा

    /** भाषा बदलना (KB1 वाली ही सेटिंग) - बटन उसी भाषा के, 👻 भी उसी भाषा में सुनता है */
    fun setLang(l: TwLang) {
        commitRoman()
        TwPrefs.setLang(context, l)
        kb.page = basePage()
        kb.lang = l
        autoShift()
    }

    override fun onGlobeLong() = ime.pickIme()

    /** "English ⌄" = भाषा का पन्ना */
    override fun onTheme() {
        hideAllPanels()
        langPanel.refresh()
        langPanel.visibility = View.VISIBLE
        langPanel.bringToFront()
    }

    fun hideLang() { langPanel.visibility = View.GONE }

    fun showEmoji() {
        hideAllPanels()
        commitRoman()
        emojiPanel.open()
        emojiPanel.visibility = View.VISIBLE
        emojiPanel.bringToFront()
    }

    fun hideEmoji() { emojiPanel.visibility = View.GONE }

    private fun hideAllPanels() { hidePanel(); hideLang(); hideEmoji(); hideClipPanel() }

    // ------------------------------------------------------------ 📋 कॉपी की हुई चीज़ें (22 दिसंबर 2026)

    /** 📋 छुआ: बटन हटें, सारी कॉपी दिखें; दोबारा छुआ = वापस बटन */
    override fun onClipPanel() {
        if (clipPanel.visibility == View.VISIBLE) { hideClipPanel(); return }
        hideAllPanels()
        stopGhost()
        commitRoman()
        click(DkKbSound.Kind.KEY)
        clipPanel.refresh()
        clipPanel.visibility = View.VISIBLE
        clipPanel.bringToFront()
    }

    fun hideClipPanel() { clipPanel.visibility = View.GONE }

    /** पैनल की पंक्ति छुई = वहीं चिपके (नंबर खाने में सिर्फ़ कोड), फिर वापस बटन */
    fun pasteHistory(item: com.dk.assistant.typewriter.TwClip.Item) {
        val ic = ime.ic() ?: return
        click(DkKbSound.Kind.KEY)
        if (item.isImage) item.image?.let { pasteImage(it, item.shot) }
        else ic.commitText(if (numPad) DkClipboard.code(item.text) ?: return else item.text, 1)
        hideClipPanel()
        refreshTyped()
    }

    /** Autofill के सुझाव (पासवर्ड / ईमेल / नाम) - खाली = छिपा */
    fun showInline(views: List<View>) {
        val row = inlineRow
        row.removeAllViews()
        if (views.isEmpty()) { inlineStrip.visibility = View.GONE; return }
        val m = (4 * dp).toInt()
        for (v in views) row.addView(v, android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = m; rightMargin = m })
        // दाएँ के बटन (📋 सब-मिटाओ ⚙ 👻) खुले रहें
        (inlineStrip.layoutParams as LayoutParams).rightMargin = (kb.toolbarH * DKTypewriterKeyboardView.ICON_W * 4).toInt() + (12 * dp).toInt()
        inlineStrip.visibility = View.VISIBLE
        inlineStrip.bringToFront()
        inlineStrip.requestLayout()
    }

    // ------------------------------------------------------------ ईमेल सुझाव (22 दिसंबर 2026)

    /** फ़ोन के / सेव / पहले लिखे ईमेल ([com.dk.assistant.typewriter.TwEmailSource]) - कीबोर्ड दिखने पर पीछे से, 5 मिनट में एक बार */
    @Volatile var savedEmails: List<String> = emptyList()
    private var emailsAt = -EMAIL_REFRESH_MS
    private var pendingEmail: String? = null

    private fun loadEmails() {
        val now = SystemClock.uptimeMillis()
        if (now - emailsAt < EMAIL_REFRESH_MS) return
        emailsAt = now
        Thread {
            val l = runCatching { com.dk.assistant.typewriter.TwEmailSource.load(context) }.getOrDefault(emptyList())
            main.post { savedEmails = l; refreshTyped() }
        }.apply { isDaemon = true; name = "dk-kb2-emails" }.start()
    }

    /** ईमेल वाला खाना (TYPE_TEXT_VARIATION_EMAIL_ADDRESS / WEB_EMAIL_ADDRESS) */
    fun emailField(): Boolean {
        val t = ime.info()?.inputType ?: return false
        val v = t and android.text.InputType.TYPE_MASK_VARIATION
        return (t and android.text.InputType.TYPE_MASK_CLASS) == android.text.InputType.TYPE_CLASS_TEXT &&
            (v == android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || v == android.text.InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
    }

    /** कर्सर के पहले लिखे टुकड़े से शुरू होने वाले पूरे ईमेल (ईमेल-खाने में खाली पर भी सेव वाले) */
    fun emailSuggestions(before: String): List<String> {
        if (password() || numPad) return emptyList()
        return com.dk.assistant.typewriter.TwEmails.suggest(com.dk.assistant.typewriter.TwEmails.token(before), savedEmails, emailField())
    }

    /** ईमेल-खाने में पूरा ईमेल लिखा = खाना छोड़ने पर याद (incognito / सीखना बंद = नहीं) */
    private fun flushEmail() {
        val e = pendingEmail ?: return
        pendingEmail = null
        runCatching { TwPrefs.rememberEmail(context, e) }
        if (savedEmails.none { it.equals(e, true) }) savedEmails = listOf(e) + savedEmails
    }

    // ------------------------------------------------------------ Hinglish: रोमन लिखो, स्पेस पर देवनागरी

    /** अभी लिखा जा रहा रोमन शब्द (खाने में रेखांकित "composing") */
    var roman = StringBuilder()
        private set

    private fun hinglish() = kb.lang == TwLang.HINGLISH && kb.page == DkPage.LETTERS && !password() && !emailField()

    /** रोमन शब्द पूरा = देवनागरी में बदलकर पक्का */
    fun commitRoman() {
        if (roman.isEmpty()) return
        val w = roman.toString()
        roman.clear()
        ime.ic()?.commitText(TwTranslit.word(w), 1)
    }

    override fun onSettingsPanel() {
        stopGhost()
        hideLang(); hideEmoji()
        panel.refresh()
        panel.visibility = View.VISIBLE
        panel.bringToFront()
    }

    fun hidePanel() { panel.visibility = View.GONE }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        main.removeCallbacks(poll)
        main.post(poll)
        clipboard.start()
    }

    override fun onDetachedFromWindow() {
        main.removeCallbacks(poll)
        clipboard.stop()
        kb.releaseAll()
        super.onDetachedFromWindow()
        ime.detached(this)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == View.VISIBLE) { lastInfo = null; check(); clipboard.onShown(); loadEmails(); refreshTyped(); warm() } else {
            flushEmail(); showInline(emptyList())
            kb.releaseAll(); hideAllPanels(); roman.clear(); stopGhost(); DkWords.save(context)
            main.removeCallbacks(coolDown); sound?.cool()
        }
    }

    fun release() {
        main.removeCallbacks(poll)
        main.removeCallbacks(coolDown)
        stopGhost()
        sound?.release()
        sound = null
        haptics.release()
    }

    /** नया खाना? (पहला अक्षर बड़ा, Enter का काम) */
    fun check() {
        val info = ime.info() ?: return
        if (info === lastInfo) return
        lastInfo = info
        flushEmail()
        rules = TwPrivacy.field(info.inputType, info.imeOptions, TwPrefs.on(context, TwPrefs.SUGGEST), TwPrefs.on(context, TwPrefs.AUTOCORRECT))
        numPad = DkNumPad.wants(info.inputType, info.hintText?.toString(), info.label?.toString(), info.fieldName)
        roman.clear()
        hideEmoji()
        kb.page = basePage()
        kb.enterText = DkEnter.label(context, info)
        autoShift()
    }

    /** खाने का अपना पन्ना: नंबर / OTP = सिर्फ़ अंक, बाकी = अक्षर */
    private fun basePage() = if (numPad) DkPage.PHONE else DkPage.LETTERS

    /** वाक्य की शुरुआत पर अपने-आप बड़ा अक्षर (Caps Lock हो तो वैसा ही रहे) */
    private fun autoShift() {
        if (kb.shift == DKTypewriterKeyboardView.Shift.LOCK) return
        val info = ime.info() ?: return
        val caps = info.inputType != 0 && (runCatching { ime.ic()?.getCursorCapsMode(info.inputType) }.getOrNull() ?: 0) != 0
        kb.shift = if (caps) DKTypewriterKeyboardView.Shift.ONCE else DKTypewriterKeyboardView.Shift.OFF
    }

    /**
     * 17 दिसंबर 2026 (मालिक: "जैसे ही टैप किया तो साउंड उसी टाइम बजना चाहिए, तुरंत"): उँगली लगते ही पहला काम - आवाज़,
     * फिर कंपन (अलग thread पर, आवाज़ को नहीं रोकता). बटन का animation इसके बाद ([TypewriterKeyView.press]).
     */
    override fun onKeyDown(key: DkKey) {
        val heavy = key.action == DkAction.SPACE || key.action == DkAction.DELETE || key.action == DkAction.ENTER
        if (soundOn) {
            sound?.play(
                when (key.action) {
                    DkAction.SPACE -> DkKbSound.Kind.SPACE
                    DkAction.DELETE -> DkKbSound.Kind.BACKSPACE
                    DkAction.ENTER -> DkKbSound.Kind.RETURN
                    DkAction.SHIFT -> DkKbSound.Kind.SHIFT
                    else -> DkKbSound.Kind.KEY
                },
                // 29 दिसंबर 2026: 123 / ABC / #+= / 😀 = video वाली "123" की अपनी आवाज़
                num = key.action == DkAction.PAGE_NUM || key.action == DkAction.PAGE_ABC || key.action == DkAction.PAGE_SYM2 || key.action == DkAction.PAGE_EMOJI,
            )
            warm()
        }
        if (kb.vibrate) haptics.tap(heavy = heavy)
    }

    /** उँगली उठी = रॉड छूटकर वापस अटकी (बहुत हल्की धातु की खटक) */
    override fun onKeyUp(key: DkKey) {
        if (soundOn) sound?.play(DkKbSound.Kind.RELEASE)
    }

    override fun onKeyRepeat(key: DkKey) {
        if (soundOn && key.action == DkAction.DELETE) sound?.playRepeat()
        if (kb.vibrate) haptics.tap(light = true)
    }

    override fun onLongOpen() { if (kb.vibrate) haptics.tap(light = true) }

    // ---- 17 दिसंबर 2026 (मालिक: "जितना भी कीबोर्ड के फीचर होते हैं, इसमें डालो"): Gboard जैसा -
    // Space पर उँगली खिसकाओ = cursor चले; ⌫ से बाएँ खिसकाओ = पीछे के पूरे शब्द चुने, उँगली उठाओ = मिटे

    override fun onCursor(delta: Int) {
        commitRoman()
        val ic = ime.ic() ?: return
        // पहले सीधे cursor रखो (हर app में, बिना key event); text न मिले तो ← / → key
        val et = ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
        if (et?.text != null && et.selectionStart == et.selectionEnd && et.selectionStart >= 0) {
            val to = (et.selectionStart + delta).coerceIn(0, et.text.length)
            ic.setSelection(et.startOffset + to, et.startOffset + to)
            if (kb.vibrate) haptics.tap(light = true)
            return
        }
        val code = if (delta > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        repeat(kotlin.math.abs(delta)) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        if (kb.vibrate) haptics.tap(light = true)
    }

    /** ⌫ खिसकाना: शुरू में cursor कहाँ था (खाने में) और उसके पहले का लिखा */
    private var wordStarted = false
    private var wordAnchor = -1
    private var wordBefore = ""
    private var wordLen = 0

    override fun onDeleteWords(words: Int) {
        val ic = ime.ic() ?: return
        if (!wordStarted) {
            wordStarted = true
            commitRoman()
            wordBefore = ic.getTextBeforeCursor(WORD_LOOKBACK, 0)?.toString().orEmpty()
            wordAnchor = runCatching { ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) }.getOrNull()
                ?.let { it.startOffset + it.selectionEnd } ?: -1
        }
        val n = wordsBack(wordBefore, words)
        if (n == wordLen) return
        wordLen = n
        if (wordAnchor >= 0) ic.setSelection(wordAnchor - n, wordAnchor)
        if (kb.vibrate) haptics.tap(light = true)
    }

    override fun onDeleteWordsEnd(commit: Boolean) {
        val ic = ime.ic()
        if (ic != null && wordLen > 0) {
            when {
                !commit -> if (wordAnchor >= 0) ic.setSelection(wordAnchor, wordAnchor)
                wordAnchor >= 0 -> ic.commitText("", 1)
                else -> ic.deleteSurroundingText(wordLen, 0)
            }
            if (commit && soundOn) sound?.play(DkKbSound.Kind.BACKSPACE)
        }
        wordStarted = false; wordAnchor = -1; wordBefore = ""; wordLen = 0
        if (kb.page == DkPage.LETTERS) autoShift()
        refreshTyped()
    }

    override fun onKey(key: DkKey, shown: String) {
        check()
        val ic = ime.ic() ?: return
        clearArmed = false
        if (key.action != DkAction.SPACE) lastSpaceAt = 0L
        when (key.action) {
            DkAction.CHAR -> {
                if (hinglish() && shown.length == 1 && shown[0].code < 128 && shown[0].isLetter()) {
                    roman.append(shown); ic.setComposingText(roman, 1)
                } else { commitRoman(); ic.commitText(shown, 1) }
                if (kb.shift == DKTypewriterKeyboardView.Shift.ONCE) kb.shift = DKTypewriterKeyboardView.Shift.OFF
            }
            DkAction.SPACE -> {
                val now = SystemClock.uptimeMillis()
                val before = if (doubleSpace && roman.isEmpty() && !password()) ic.getTextBeforeCursor(2, 0)?.toString().orEmpty() else ""
                if (now - lastSpaceAt < DOUBLE_SPACE_MS && periodAfter(before)) {
                    // 17 दिसंबर 2026: Space दो बार = पूर्ण विराम (Gboard जैसा) - "शब्द " → "शब्द. " (हिंदी में "। ")
                    ic.deleteSurroundingText(1, 0)
                    ic.commitText(if (kb.lang == TwLang.HI) "। " else ". ", 1)
                    lastSpaceAt = 0L
                } else {
                    if (roman.isEmpty()) autoFixOrLearn(ic) else commitRoman()
                    ic.commitText(" ", 1)
                    lastSpaceAt = now
                }
                if (kb.page == DkPage.LETTERS) autoShift()
            }
            DkAction.DELETE -> if (roman.isNotEmpty()) {
                roman.setLength(roman.length - 1)
                if (roman.isEmpty()) ic.commitText("", 1) else ic.setComposingText(roman, 1)
            } else {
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
                commitRoman()
                val act = DkEnter.action(ime.info())
                if (act != null) ic.performEditorAction(act) else ic.commitText("\n", 1)
                if (kb.page == DkPage.LETTERS) autoShift()
            }
            DkAction.SHIFT -> {
                val now = SystemClock.uptimeMillis()
                kb.shift = DkShift.next(kb.shift, now - lastShiftTap)
                lastShiftTap = now
            }
            DkAction.PAGE_NUM -> { commitRoman(); kb.page = DkPage.NUM }
            DkAction.PAGE_SYM2 -> kb.page = DkPage.SYM2
            DkAction.PAGE_EMOJI -> showEmoji()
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

    /**
     * ऊपर की पट्टी: भूत सुन रहा हो तो बोला हुआ (कच्चा); नहीं तो शब्द-सुझाव ([DkWords.suggestions]) -
     * सुझाव बंद वाले खाने (पासवर्ड / नंबर) में पहले जैसा लिखा. खाना खाली = DKAI वापस.
     */
    fun refreshTyped() {
        if (clearArmed) return
        val live = ghostPartial
        if (live.isNotEmpty()) { kb.showTyped(live); return }
        val before = runCatching { ime.ic()?.getTextBeforeCursor(TwText.TYPED_MAX, 0) }.getOrNull()?.toString().orEmpty()
        val line = TwText.typedLine(before, password())
        val clip = clipShow()
        // 22 दिसंबर 2026 (मालिक: "ईमेल के कुछ अक्षर लिखते ही पूरा ईमेल आए"): ईमेल-खाना = सिर्फ़ पूरे ईमेल;
        // बाकी खाने: "@" लिखा = ईमेल, 3+ अक्षर पर मेल खाता सेव ईमेल = आख़िरी खाने में
        val emails = emailSuggestions(before)
        if (emailField()) {
            val tok = com.dk.assistant.typewriter.TwEmails.token(before)
            if (rules.learn && com.dk.assistant.typewriter.TwEmails.isEmail(tok)) pendingEmail = tok
            if (emails.isNotEmpty() || line.isEmpty()) { kb.showTyped(line, emails, clip); return }
        } else if (emails.isNotEmpty() && com.dk.assistant.typewriter.TwEmails.token(before).contains('@')) { kb.showTyped(line, emails, clip); return }
        if (!suggestOn()) { if (clip != null) kb.showTyped(line, emptyList(), clip) else kb.showTyped(line); return }
        if (line.isEmpty() && clip == null) { kb.showTyped(line); return }
        val bar = if (line.isEmpty()) emptyList() else barSuggestions(before)
        val mail = emails.firstOrNull()
        kb.showTyped(line, if (mail != null && bar.isNotEmpty()) bar.take(DkWords.SLOTS - 1) + mail else bar, clip)
    }

    /** पट्टी के 3 खाने: "लिखा हुआ" + 2 अनुमान ([DkWords.bar]) */
    fun barSuggestions(before: String = runCatching { ime.ic()?.getTextBeforeCursor(TwText.TYPED_MAX, 0) }.getOrNull()?.toString().orEmpty()): List<String> {
        val lit = if (hinglish() && roman.isNotEmpty()) roman.toString() else DkWords.currentWord(before)
        // 22 दिसंबर 2026: Hinglish = रोमन + 3 हिंदी (चौथा खाना)
        val slots = if (hinglish() && roman.isNotEmpty()) DkWords.HI_SLOTS else DkWords.SLOTS
        return DkWords.bar(currentSuggestions(before), lit, kb.lang == TwLang.EN, slots)
    }

    /** पट्टी की 📋 चिप (नहीं = null). नंबर / OTP खाने में सिर्फ़ कॉपी किया कोड (अंक) */
    private fun clipShow(): DKTypewriterKeyboardView.Clip? {
        val c = clipboard.current() ?: return null
        if (c.isImage) {
            if (numPad || password()) return null
            return DKTypewriterKeyboardView.Clip(context.getString(if (c.shot) R.string.dkkb_clip_shot else R.string.dkkb_clip_image), clipboard.thumb)
        }
        val t = c.text ?: return null
        if (numPad) return DkClipboard.code(t)?.let { DKTypewriterKeyboardView.Clip(it) }
        return DKTypewriterKeyboardView.Clip(DkClipboard.preview(t))
    }

    /** 📋 चिप छुई: टेक्स्ट = वहीं चिपके (नंबर खाने में सिर्फ़ कोड); इमेज = ऐप ले सके तो सीधे, नहीं तो फ़ोन के क्लिपबोर्ड में */
    override fun onClip() {
        val c = clipboard.current() ?: return
        val ic = ime.ic() ?: return
        click(DkKbSound.Kind.KEY)
        commitRoman()
        if (!c.isImage) {
            val t = c.text ?: return
            ic.commitText(if (numPad) DkClipboard.code(t) ?: return else t, 1)
            clipboard.used(c)
            refreshTyped()
            return
        }
        val path = c.image ?: return
        pasteImage(path, c.shot)
        clipboard.used(c)
        refreshTyped()
    }

    /** इमेज: ऐप ले सके तो सीधे, नहीं तो फ़ोन के क्लिपबोर्ड में */
    private fun pasteImage(path: String, shot: Boolean) {
        val ic = ime.ic() ?: return
        val mime = com.dk.assistant.typewriter.TwClipStore.mime(path)
        val ei = ime.info()
        val accepts = ei != null && androidx.core.view.inputmethod.EditorInfoCompat.getContentMimeTypes(ei).any { android.content.ClipDescription.compareMimeTypes(mime, it) }
        val ok = accepts && runCatching {
            val uri = com.dk.assistant.typewriter.TwClipStore.uri(context, path)
            val info = androidx.core.view.inputmethod.InputContentInfoCompat(uri,
                android.content.ClipDescription(context.getString(if (shot) R.string.dkkb_clip_shot else R.string.dkkb_clip_image), arrayOf(mime)), null)
            androidx.core.view.inputmethod.InputConnectionCompat.commitContent(ic, ei!!, info,
                androidx.core.view.inputmethod.InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
        }.getOrDefault(false)
        if (!ok) runCatching {
            // ऐप सीधे इमेज नहीं लेता: फ़ोन के क्लिपबोर्ड में रखो - ऐप में लंबा दबाकर चिपकाएँ (जहाँ चल सके)
            val uri = com.dk.assistant.typewriter.TwClipStore.uri(context, path)
            clipboard.markSelfCopy()
            context.getSystemService(android.content.ClipboardManager::class.java)
                ?.setPrimaryClip(android.content.ClipData.newUri(context.contentResolver, context.getString(R.string.dkkb_clip_image), uri))
            toast(R.string.dkkb_clip_no_image)
        }.onFailure { com.dk.assistant.Quiet.note(it) }
    }

    override fun onClipLong() {
        clipboard.current()?.let { clipboard.used(it) }
        refreshTyped()
    }

    private fun suggestOn() = rules.suggest && !password() && kb.page == DkPage.LETTERS

    /** अभी के सुझाव (test भी) */
    fun currentSuggestions(before: String = runCatching { ime.ic()?.getTextBeforeCursor(TwText.TYPED_MAX, 0) }.getOrNull()?.toString().orEmpty()): List<String> =
        DkWords.suggestions(DkWords.predict, DkWords.hinglish, if (hinglish()) roman.toString() else "", before,
            rules.autocorrect, kb.lang == TwLang.EN)

    /** सुझाव छुआ: अधूरा शब्द (या रोमन) उसी से बदलो + स्पेस */
    override fun onSuggestion(word: String) {
        val ic = ime.ic() ?: return
        click(DkKbSound.Kind.KEY)
        if (com.dk.assistant.typewriter.TwEmails.isEmail(word)) { pickEmail(ic, word); return }
        val literal = word.length > 2 && word.startsWith("\"") && word.endsWith("\"")
        val pick = if (literal) word.substring(1, word.length - 1) else word
        if (roman.isNotEmpty()) {
            roman.clear()
            ic.commitText("$pick ", 1)
        } else {
            val before = ic.getTextBeforeCursor(WORD_LOOK, 0)?.toString().orEmpty()
            val cur = DkWords.currentWord(before)
            ic.beginBatchEdit()
            if (cur.isNotEmpty()) ic.deleteSurroundingText(cur.length, 0)
            ic.commitText("$pick ", 1)
            ic.endBatchEdit()
            if (rules.learn) DkWords.learn(context, DkWords.prevWord(before, cur.length), pick)
        }
        if (kb.shift == DKTypewriterKeyboardView.Shift.ONCE) kb.shift = DKTypewriterKeyboardView.Shift.OFF
        autoShift()
        refreshTyped()
    }

    /** ईमेल सुझाव छुआ: लिखा टुकड़ा ("ra" / "ram@g") पूरे ईमेल से बदले; ईमेल-खाने में पीछे स्पेस नहीं */
    private fun pickEmail(ic: InputConnection, email: String) {
        commitRoman()
        val before = ic.getTextBeforeCursor(TwText.TYPED_MAX, 0)?.toString().orEmpty()
        val tok = com.dk.assistant.typewriter.TwEmails.token(before)
        ic.beginBatchEdit()
        if (tok.isNotEmpty() && email.lowercase().startsWith(tok.lowercase())) ic.deleteSurroundingText(tok.length, 0)
        ic.commitText(if (emailField()) email else "$email ", 1)
        ic.endBatchEdit()
        if (rules.learn) pendingEmail = email
        if (kb.shift == DKTypewriterKeyboardView.Shift.ONCE) kb.shift = DKTypewriterKeyboardView.Shift.OFF
        refreshTyped()
    }

    /** सुझाव लंबा दबाया = अपने सीखे शब्दों से हटाना */
    override fun onSuggestionLong(word: String) {
        DkWords.forget(word.trim('"'))
        refreshTyped()
    }

    /** स्पेस से पहले: अंग्रेज़ी में पक्की गलती ठीक (ऑटो-करेक्ट), नहीं तो शब्द सीखना */
    private fun autoFixOrLearn(ic: InputConnection) {
        if (kb.page != DkPage.LETTERS || password()) return
        val before = ic.getTextBeforeCursor(WORD_LOOK, 0)?.toString() ?: return
        val word = DkWords.currentWord(before)
        if (word.isEmpty()) return
        val p = DkWords.predict ?: return
        val fixed = if (rules.autocorrect && kb.lang == TwLang.EN) p.fix(word) else null
        val prev = DkWords.prevWord(before, word.length)
        if (fixed != null && fixed != word) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(word.length, 0)
            ic.commitText(fixed, 1)
            ic.endBatchEdit()
        }
        if (rules.learn) DkWords.learn(context, prev, fixed ?: word)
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
        if (soundOn) sound?.play(DkKbSound.Kind.BACKSPACE)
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

    /**
     * 14 दिसंबर 2026 (मालिक: "👻 पर टैप करके बोलें तो जब तक यूज़र खुद 👻 दोबारा टैप न करे, तब तक लिखता ही रहे"):
     * [ghostWanted] = यूज़र ने 👻 चालू किया है. बोली-इंजन बीच में रुके (चुप्पी, एक वाक्य पूरा, थोड़ी गड़बड़) तो अपने-आप
     * [GHOST_RESTART_MS] बाद फिर सुनना - 👻 हिलता ही रहता है. बंद सिर्फ़: 👻 दोबारा टैप, कीबोर्ड छिपा / पासवर्ड खाना,
     * या सच में ठीक न होने वाली गड़बड़ी (माइक की इजाज़त नहीं, भाषा नहीं, बार-बार तुरंत बंद).
     */
    var ghostWanted = false
        internal set
    private var ghostRestarts = 0
    private var ghostRestartAt = 0L
    private val ghostRestart = Runnable {
        if (!ghostWanted) return@Runnable
        if (password() || !kb.isShown && kb.isAttachedToWindow) { stopGhost(); return@Runnable }
        runCatching { ghost?.start(TwPrefs.lang(context)) }.onFailure { com.dk.assistant.Quiet.note(it); stopGhost() }
    }

    /** 👻 दबाया: सुन रहा हो तो बंद, नहीं तो बोलना शुरू - बोला हुआ सीधे खाने में टाइप */
    override fun onGhost() {
        if (ghostWanted || ghost?.running == true) { stopGhost(); return }
        if (password()) { toast(R.string.dkkb_ghost_password); return }
        commitRoman()
        if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            runCatching { context.startActivity(Intent(context, com.dk.assistant.typewriter.TwPermActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            toast(R.string.dkkb_ghost_mic)
            return
        }
        val g = ghost ?: TwGhostVoice(context, this).also { ghost = it }
        ghostPartial = ""
        kb.ghostOn = true
        ghostWanted = true
        ghostRestarts = 0
        runCatching { g.start(TwPrefs.lang(context)) }.onFailure { com.dk.assistant.Quiet.note(it); kb.ghostOn = false; ghostWanted = false }
        refreshTyped()
    }

    /** 2 जनवरी 2027: 👻 लंबा दबाया = सुनने की भाषा अगली (हिंदी + English → English → मराठी + English → उर्दू), याद रहती है */
    override fun onGhostLong() {
        val l = com.dk.assistant.speech.DkSpeechPrefs.cycle(context)
        android.widget.Toast.makeText(context, "सुनने की भाषा: ${l.title}", android.widget.Toast.LENGTH_SHORT).show()
        // सुन रहा हो = रोको; stopped() खुद नई भाषा से फिर शुरू करता है (ghostWanted)
        if (ghostWanted && ghost?.running == true) ghost?.stop()
    }

    fun stopGhost() {
        ghostWanted = false
        main.removeCallbacks(ghostRestart)
        ghost?.stop()
        ghostPartial = ""
        kb.ghostOn = false
        refreshTyped()
    }

    override fun ready() { ghostPartial = ""; refreshTyped() }
    override fun level(rms: Float) = kb.ghostLevel(rms)
    override fun partial(t: String) { if (kb.ghostOn) { ghostRestarts = 0; ghostPartial = t; refreshTyped() } }

    override fun final(t: String) {
        ghostRestarts = 0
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
        // बटन मिला = वह सच में दबता है (उसी से सामान्य टाइपिंग वाली आवाज़ + कंपन); नहीं मिला (जैसे , . ?) = सिर्फ़ खट
        if (!kb.ghostTap(ch) && ch.isNotBlank() && soundOn) sound?.play(DkKbSound.Kind.KEY)
        refreshTyped()
        main.postDelayed(ghostRun, (1000L / ghostCps).coerceAtLeast(GHOST_MIN_MS))
    }

    override fun error(msg: String, fatal: Boolean) {
        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
        if (fatal) { ghostWanted = false; main.removeCallbacks(ghostRestart); kb.ghostOn = false; ghostPartial = ""; refreshTyped() }
    }

    override fun stopped() {
        ghostPartial = ""
        if (ghostWanted) {
            // इंजन खुद रुका, यूज़र ने नहीं = फिर सुनो (👻 चालू ही दिखे). बहुत जल्दी-जल्दी बार-बार रुके = सच में गड़बड़ी, बंद
            val now = android.os.SystemClock.uptimeMillis()
            if (now - ghostRestartAt > GHOST_RESTART_WINDOW_MS) ghostRestarts = 0
            ghostRestartAt = now
            if (++ghostRestarts <= GHOST_MAX_RESTARTS) {
                main.removeCallbacks(ghostRestart)
                main.postDelayed(ghostRestart, GHOST_RESTART_MS)
                refreshTyped()
                return
            }
            ghostWanted = false
            toast(R.string.dkkb_ghost_failed)
        }
        kb.ghostOn = false
        refreshTyped()
    }

    private fun toast(id: Int) = android.widget.Toast.makeText(context, id, android.widget.Toast.LENGTH_SHORT).show()


    override fun onAi() {
        runCatching {
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(it)
            }
        }
    }


    companion object {
        const val POLL_MS = 700L
        /** इतनी देर कोई टैप नहीं = audio hardware को सोने दो */
        const val WARM_MS = 30_000L
        /** दो Space इतने ms के अंदर = ". " */
        const val DOUBLE_SPACE_MS = 600L
        private const val WORD_LOOKBACK = 1000

        /** "शब्द " के बाद ही ". " (दो Space पहले से हों / विराम हो तो नहीं) */
        fun periodAfter(before: String): Boolean =
            before.length == 2 && before[1] == ' ' && !before[0].isWhitespace() && before[0] !in ".,!?।:;"

        /** पीछे के [words] शब्द (उनके बाद की खाली जगह समेत) कितने अक्षर */
        fun wordsBack(before: String, words: Int): Int {
            var i = before.length
            repeat(words) {
                while (i > 0 && before[i - 1].isWhitespace()) i--
                while (i > 0 && !before[i - 1].isWhitespace()) i--
            }
            return before.length - i
        }
        const val LONG_CONFIRM = 300
        private const val CLEAR_LOOK = 5000
        private const val CONFIRM_MS = 4000L
        /** भूत के दो अक्षरों के बीच कम से कम (बटन दबकर वापस दिखे) */
        const val GHOST_MIN_MS = 30L
        /** 👻 अपने-आप फिर सुनने से पहले रुकना; इतनी देर में इतनी बार से ज़्यादा तुरंत रुके = बंद */
        const val GHOST_RESTART_MS = 250L
        const val GHOST_MAX_RESTARTS = 8
        const val GHOST_RESTART_WINDOW_MS = 15_000L
        private const val DEL_LOOKBACK = 16
        private const val WORD_LOOK = 64
        private const val EMAIL_REFRESH_MS = 5 * 60_000L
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
