package com.dk.assistant.keyboard

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlinx.coroutines.launch

/**
 * कीबोर्ड के पैनल (बटनों की जगह खुलते हैं, ऊँचाई वही): इमोजी, क्लिपबोर्ड + एडिट, अनुवाद, बोलकर लिखें, भाषा, थीम.
 * सब साधारण Android View - DK रंग, गोल किनारे, हल्के.
 */
internal fun DkKeyboardService.dpx(v: Float): Int = (v * resources.displayMetrics.density).toInt()

internal fun DkKeyboardService.chip(t: String, on: Boolean = false, accent: Boolean = false, click: () -> Unit): TextView = TextView(this).apply {
    text = t
    textSize = 14f
    gravity = Gravity.CENTER
    maxLines = 1
    ellipsize = TextUtils.TruncateAt.END
    setTextColor(if (accent) 0xFF06121C.toInt() else if (on) theme.accent else theme.text)
    setPadding(dpx(12f), dpx(8f), dpx(12f), dpx(8f))
    background = GradientDrawable().apply {
        cornerRadius = dpx(theme.radiusDp + 3f).toFloat()
        if (accent) {
            colors = intArrayOf(theme.accent, theme.accent2)
            orientation = GradientDrawable.Orientation.LEFT_RIGHT
        } else {
            setColor(KbView.mix(theme.key, theme.accent, if (on) 0.22f else 0f))
            setStroke(dpx(0.8f), if (on) theme.accent else theme.border)
        }
    }
    setOnClickListener {
        it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
        click()
    }
}

private fun DkKeyboardService.lp(w: Int = ViewGroup.LayoutParams.WRAP_CONTENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f) =
    LinearLayout.LayoutParams(w, h, weight).apply { setMargins(dpx(3f), dpx(3f), dpx(3f), dpx(3f)) }

private fun DkKeyboardService.rowOf(vararg v: View): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    v.forEach { addView(it, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) }
}

private fun DkKeyboardService.label(t: String, size: Float = 13f, color: Int = theme.sub): TextView = TextView(this).apply {
    text = t
    textSize = size
    setTextColor(color)
    setPadding(dpx(6f), dpx(4f), dpx(6f), dpx(4f))
}

internal fun DkKeyboardService.closePanel() {
    val c = content ?: return
    if (panelTool == KbTool.MIC) voice?.stop()
    trJob?.cancel()
    panel?.let { c.removeView(it) }
    panel = null
    panelTool = null
    keys?.visibility = View.VISIBLE
    strip?.panelTitle = null
    strip?.active = null
    updateSuggestions()
}

internal fun DkKeyboardService.openPanel(t: KbTool) {
    val c = content ?: return
    closePanel()
    commitRoman(true)
    keys?.cancelTouches()
    val v: View = when (t) {
        KbTool.EMOJI -> emojiPanel()
        KbTool.CLIP -> clipPanel()
        KbTool.TRANSLATE -> translatePanel()
        KbTool.MIC -> voicePanel() ?: return
        KbTool.LANG -> langPanel()
        KbTool.THEME -> themePanel()
        KbTool.SETTINGS -> { openSettings(); return }
    }
    // बटनों जितनी ही ऊँचाई (बटन छिपे पर जगह रहे)
    keys?.visibility = View.INVISIBLE
    c.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    panel = v
    panelTool = t
    strip?.panelTitle = t.title
    strip?.active = t
}

/** पैनल का ढाँचा: ऊपर scroll वाला हिस्सा, नीचे बटनों की पट्टी (ABC / ⌫ ...) */
private fun DkKeyboardService.frame(body: View, bottom: LinearLayout?): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dpx(4f), dpx(2f), dpx(4f), dpx(2f))
    addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    bottom?.let { addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)) }
}

private fun DkKeyboardService.abcBar(vararg extra: TextView): LinearLayout =
    rowOf(chip("ABC") { closePanel() }, *extra, chip("␣") { typeText(" ") }, chip("⌫") { deleteFromPanel() })

// ------------------------------------------------------------ इमोजी

private fun DkKeyboardService.emojiPanel(): View {
    val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val sv = ScrollView(this).apply { addView(grid); isVerticalScrollBarEnabled = false }
    val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val hs = HorizontalScrollView(this).apply { addView(tabs); isHorizontalScrollBarEnabled = false }
    val recent = KbEmoji.parseRecent(KbStore.str(this, KbStore.EMOJI_RECENT, ""))
    val cats = (if (recent.isNotEmpty()) listOf("🕘" to recent) else emptyList()) + KbEmoji.CATS
    fun show(list: List<String>) {
        grid.removeAllViews()
        val cols = 8
        list.chunked(cols).forEach { chunk ->
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEach { e ->
                r.addView(TextView(this).apply {
                    text = e
                    textSize = 24f
                    gravity = Gravity.CENTER
                    setPadding(0, dpx(6f), 0, dpx(6f))
                    setOnClickListener {
                        typeText(e)
                        val nr = KbEmoji.pushRecent(KbEmoji.parseRecent(KbStore.str(this@emojiPanel, KbStore.EMOJI_RECENT, "")), e)
                        KbStore.setStr(this@emojiPanel, KbStore.EMOJI_RECENT, nr.joinToString(" "))
                    }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            repeat(cols - chunk.size) { r.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
            grid.addView(r)
        }
        sv.scrollTo(0, 0)
    }
    cats.forEach { (icon, list) -> tabs.addView(chip(icon) { show(list) }, lp()) }
    show(cats.first().second)
    val body = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(hs)
        addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }
    return frame(body, abcBar())
}

// ------------------------------------------------------------ क्लिपबोर्ड + एडिट

private fun DkKeyboardService.clipPanel(): View {
    var selecting = false
    fun arrow(code: Int) {
        val ic = ic() ?: return
        val meta = if (selecting) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        val now = android.os.SystemClock.uptimeMillis()
        if (selecting) ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, 0, meta))
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta))
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, meta))
        if (selecting) ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, 0, 0))
    }
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    lateinit var selChip: TextView
    selChip = chip("चुनना: बंद") {
        selecting = !selecting
        selChip.text = if (selecting) "चुनना: चालू" else "चुनना: बंद"
        selChip.setTextColor(if (selecting) theme.accent else theme.text)
    }
    col.addView(rowOf(
        chip("सब चुनें") { ic()?.performContextMenuAction(android.R.id.selectAll) },
        chip("कॉपी") { ic()?.performContextMenuAction(android.R.id.copy) },
        chip("काटें") { ic()?.performContextMenuAction(android.R.id.cut) },
        chip("चिपकाएँ") { ic()?.performContextMenuAction(android.R.id.paste) },
    ))
    col.addView(rowOf(
        chip("⇤") { arrow(KeyEvent.KEYCODE_MOVE_HOME) }, chip("◀") { arrow(KeyEvent.KEYCODE_DPAD_LEFT) },
        chip("▲") { arrow(KeyEvent.KEYCODE_DPAD_UP) }, chip("▼") { arrow(KeyEvent.KEYCODE_DPAD_DOWN) },
        chip("▶") { arrow(KeyEvent.KEYCODE_DPAD_RIGHT) }, chip("⇥") { arrow(KeyEvent.KEYCODE_MOVE_END) },
    ))
    col.addView(rowOf(selChip))
    val hist = clips.list()
    if (!KbStore.on(this, KbStore.CLIP_HISTORY)) {
        col.addView(label("क्लिपबोर्ड इतिहास बंद है (Settings → DK Voice Keyboard → प्राइवेसी)"))
    } else if (hist.isEmpty()) {
        col.addView(label("अभी कुछ कॉपी नहीं हुआ. इतिहास सिर्फ़ मेमोरी में, 30 मिनट तक; पासवर्ड / OTP / sensitive कभी नहीं रखा जाता."))
    } else {
        col.addView(label("हाल में कॉपी किया (टैप = लिखो)"))
        hist.forEach { t ->
            col.addView(chip(t.replace('\n', ' ').take(80)) { typeText(t) }.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL },
                lp(ViewGroup.LayoutParams.MATCH_PARENT))
        }
        col.addView(chip("इतिहास साफ़ करें") { clips.clear(); openPanel(KbTool.CLIP) }, lp())
    }
    return frame(ScrollView(this).apply { addView(col) }, abcBar())
}

// ------------------------------------------------------------ अनुवाद

private fun DkKeyboardService.translatePanel(): View {
    val ic = ic()
    val sel = ic?.getSelectedText(0)?.toString().orEmpty()
    val fromSelection = sel.isNotBlank()
    val src = if (fromSelection) sel else fieldText()
    var from = KbStore.str(this, KbStore.TR_FROM, "auto")
    var to = KbStore.str(this, KbStore.TR_TO, if (lang == KbLang.EN) "hi" else "en")
    var result = ""
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val fromChip = chip("") {}
    val toChip = chip("") {}
    val status = label("", 13f, theme.sub)
    val out = label("", 16f, theme.text).apply { setTextIsSelectable(false) }
    val choose = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val chooseScroll = HorizontalScrollView(this).apply { addView(choose); visibility = View.GONE; isHorizontalScrollBarEnabled = false }
    fun names() {
        fromChip.text = "से: " + if (from == "auto") "अपने-आप" else (com.dk.assistant.translate.TrLang.of(from)?.hi ?: from)
        toChip.text = "में: " + (com.dk.assistant.translate.TrLang.of(to)?.hi ?: to)
    }
    lateinit var run: () -> Unit
    fun picker(forFrom: Boolean) {
        choose.removeAllViews()
        val list = (if (forFrom) listOf("auto") else emptyList()) + KbTranslate.LANGS
        list.forEach { code ->
            val cur = if (forFrom) from else to
            choose.addView(chip(if (code == "auto") "अपने-आप" else KbTranslate.label(code), on = code == cur) {
                if (forFrom) from = code else to = code
                KbStore.setStr(this, KbStore.TR_FROM, from)
                KbStore.setStr(this, KbStore.TR_TO, to)
                chooseScroll.visibility = View.GONE
                names()
                run()
            }, lp())
        }
        chooseScroll.visibility = View.VISIBLE
    }
    fromChip.setOnClickListener { picker(true) }
    toChip.setOnClickListener { picker(false) }
    val swap = chip("⇄") {
        val f = if (from == "auto") KbTranslate.detect(src.ifBlank { "a" }) else from
        from = to
        to = f
        KbStore.setStr(this, KbStore.TR_FROM, from)
        KbStore.setStr(this, KbStore.TR_TO, to)
        names()
        run()
    }
    names()
    col.addView(rowOf(fromChip, swap, toChip).apply { (getChildAt(1).layoutParams as LinearLayout.LayoutParams).weight = 0.35f })
    col.addView(chooseScroll)
    col.addView(label((if (fromSelection) "चुना हुआ: " else "लिखा हुआ: ") + src.ifBlank { "(खाली - पहले कुछ लिखें या चुनें)" }.replace('\n', ' ').take(160), 12.5f).apply {
        maxLines = 2; ellipsize = TextUtils.TruncateAt.END
    })
    col.addView(out)
    col.addView(status)
    val copy = chip("कॉपी") { if (result.isNotEmpty()) { copyText(result); status.text = "कॉपी हो गया" } }
    val replace = chip("बदलें", accent = true) {
        val c = ic() ?: return@chip
        if (result.isEmpty()) return@chip
        if (fromSelection) {
            c.commitText(result, 1)
        } else {
            c.beginBatchEdit()
            c.performContextMenuAction(android.R.id.selectAll)
            c.commitText(result, 1)
            c.endBatchEdit()
        }
        closePanel()
    }
    val insert = chip("जोड़ें") {
        val c = ic() ?: return@chip
        if (result.isEmpty()) return@chip
        val before = c.getTextBeforeCursor(1, 0)?.toString().orEmpty()
        c.commitText((if (before.isNotEmpty() && !before.last().isWhitespace()) " " else "") + result, 1)
        closePanel()
    }
    val again = chip("फिर से") { run() }
    run = {
        trJob?.cancel()
        result = ""
        out.text = ""
        if (src.isBlank()) {
            status.text = "अनुवाद के लिए पहले कुछ लिखें या टेक्स्ट चुनें"
        } else {
            status.text = "अनुवाद हो रहा है…"
            trJob = scope.launch {
                when (val r = KbTranslator.translate(this@translatePanel, src, from, to, KbStore.on(this@translatePanel, KbStore.TR_NET))) {
                    is KbTranslator.Out.Ok -> {
                        result = r.text
                        out.text = r.text
                        status.text = if (r.offline) "ऑफ़लाइन (DK ट्रांसलेटर मॉडल) • असली टेक्स्ट तब तक वैसा ही जब तक \"बदलें\" न दबाएँ" else "DK ट्रांसलेटर (ऑनलाइन) • असली टेक्स्ट तब तक वैसा ही जब तक \"बदलें\" न दबाएँ"
                    }
                    is KbTranslator.Out.Fail -> status.text = r.msg
                }
            }
        }
    }
    run()
    return frame(ScrollView(this).apply { addView(col) }, rowOf(copy, again, insert, replace))
}

// ------------------------------------------------------------ बोलकर लिखें

private fun DkKeyboardService.voicePanel(): View? {
    if (!hasMic()) {
        runCatching { startActivity(Intent(this, KbPermActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        android.widget.Toast.makeText(this, "बोलकर लिखने के लिए माइक की इजाज़त दें, फिर माइक फिर दबाएँ", android.widget.Toast.LENGTH_LONG).show()
        return null
    }
    var vLang = KbLang.of(KbStore.str(this, KbStore.VOICE_LANG, lang.id)) ?: lang
    val orb = KbOrbView(this).apply { theme = this@voicePanel.theme }
    val live = label("", 16f, theme.text).apply { gravity = Gravity.CENTER; maxLines = 3; ellipsize = TextUtils.TruncateAt.START }
    val status = label("तैयार हो रहा है…", 13f, theme.sub).apply { gravity = Gravity.CENTER }
    var lastFinal: String? = null
    var lastFinalAt = 0L
    var partialShown = false
    var before: CharSequence? = null
    val cb = object : KbVoice.Cb {
        override fun ready() { status.text = "बोलिए… (" + vLang.title + ")"; orb.listening = true }
        override fun level(rms: Float) { orb.level = rms }
        override fun partial(t: String) {
            val c = ic() ?: return
            if (!partialShown) before = c.getTextBeforeCursor(2, 0)
            val shaped = KbVoiceText.shape(t, vLang, before)
            live.text = t
            c.setComposingText(shaped, 1)
            partialShown = true
        }
        override fun final(t: String) {
            val c = ic() ?: return
            val now = System.currentTimeMillis()
            if (KbVoiceText.isDuplicate(lastFinal, t, now - lastFinalAt)) {
                if (partialShown) { c.setComposingText("", 1); c.finishComposingText(); partialShown = false }
                return
            }
            val b = if (partialShown) before else c.getTextBeforeCursor(2, 0)
            // अधूरा (composing) सीधे पक्के टेक्स्ट से बदलो - दोहराव नहीं
            c.commitText(KbVoiceText.shape(t, vLang, b), 1)
            partialShown = false
            lastFinal = t
            lastFinalAt = now
            live.text = t
        }
        override fun error(msg: String, fatal: Boolean) { status.text = msg; orb.listening = false }
        override fun stopped() {
            orb.listening = false
            strip?.listening = false
            // अधूरा (partial) पक्का - बोला हुआ खोए नहीं
            if (partialShown) { ic()?.finishComposingText(); partialShown = false }
            if (!status.text.startsWith("इंटरनेट") && !status.text.contains("नहीं")) status.text = "रुका - माइक फिर दबाएँ"
        }
    }
    val v = KbVoice(this, cb)
    voice = v
    fun start() {
        status.text = "तैयार हो रहा है…"
        strip?.listening = true
        v.start(vLang.speech.let { if (vLang == KbLang.HINGLISH) "en-IN" else it })
    }
    val langRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    fun langs() {
        langRow.removeAllViews()
        KbLang.values().forEach { l ->
            langRow.addView(chip(l.title, on = l == vLang) {
                if (l == vLang) return@chip
                vLang = l
                KbStore.setStr(this, KbStore.VOICE_LANG, l.id)
                langs()
                v.stop()
                main.postDelayed({ if (panelTool == KbTool.MIC) start() }, 250)
            }, lp())
        }
    }
    langs()
    val body = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        addView(HorizontalScrollView(this@voicePanel).apply { addView(langRow); isHorizontalScrollBarEnabled = false })
        addView(orb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(live, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    val stop = chip("रोको", accent = true) { if (v.isRunning) v.stop() else start() }
    val cancel = chip("रद्द") {
        // सिर्फ़ अभी का अधूरा हटे - पहले से लिखा कभी नहीं
        if (partialShown) { ic()?.setComposingText("", 1); ic()?.finishComposingText(); partialShown = false }
        v.stop()
        closePanel()
    }
    start()
    return frame(body, rowOf(cancel, chip("⌫") { deleteFromPanel() }, stop))
}

// ------------------------------------------------------------ भाषा

private fun DkKeyboardService.langPanel(): View {
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(label("कीबोर्ड की भाषा (🌐 टैप = अगली, लंबा दबाओ = दूसरा कीबोर्ड)"))
    KbStore.langs(this).forEach { l ->
        col.addView(chip((if (l == lang) "● " else "○ ") + l.title, on = l == lang) { switchLang(l); closePanel() }.apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }, lp(ViewGroup.LayoutParams.MATCH_PARENT))
    }
    col.addView(rowOf(
        chip("दूसरा कीबोर्ड चुनें") { getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.showInputMethodPicker() },
        chip("भाषा सेटिंग") { openSettings() },
    ))
    return frame(ScrollView(this).apply { addView(col) }, null)
}

// ------------------------------------------------------------ थीम

private fun DkKeyboardService.themePanel(): View {
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val names = mapOf(KbTheme.DK to "DK (default)", KbTheme.DARK to "Dark", KbTheme.LIGHT to "Light", KbTheme.AMOLED to "AMOLED", KbTheme.FUTURE to "Futuristic DK")
    col.addView(label("थीम (टैप = तुरंत लगे)"))
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    KbTheme.PRESETS.forEach { p ->
        row.addView(chip(names[p.preset] ?: p.preset, on = theme.preset == p.preset) {
            KbStore.setTheme(this, theme.withPreset(p))
            applyPrefs()
            openPanel(KbTool.THEME)
        }.apply {
            setTextColor(p.text)
            background = GradientDrawable().apply {
                cornerRadius = dpx(p.radiusDp + 3f).toFloat(); setColor(p.key); setStroke(dpx(1.5f), if (theme.preset == p.preset) p.accent else p.bg)
            }
        }, lp())
    }
    col.addView(HorizontalScrollView(this).apply { addView(row); isHorizontalScrollBarEnabled = false })
    col.addView(rowOf(
        chip(if (theme.photo) "फ़ोटो बदलें" else "फ़ोटो लगाएँ") {
            runCatching { startActivity(Intent(this, KbPhotoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            requestHideSelf(0)
        },
        chip("फ़ोटो हटाएँ") {
            KbStore.bgFile(this).delete()
            KbStore.setTheme(this, theme.copy(photo = false))
            applyPrefs()
            openPanel(KbTool.THEME)
        },
    ))
    col.addView(rowOf(chip("पूरी थीम सेटिंग (रंग, ऊँचाई, फ़ॉन्ट…)") { openSettings() }))
    return frame(ScrollView(this).apply { addView(col) }, abcBar())
}

/** बोलते समय DK का कणों वाला गोला - आवाज़ के साथ फैले / सिकुड़े */
internal class KbOrbView(c: android.content.Context) : View(c) {
    var theme = KbTheme()
    var listening = false
        set(v) { field = v; invalidate() }
    var level = 0f
        set(v) { field = field * 0.6f + v * 0.4f; invalidate() }
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private var phase = 0f

    override fun onDraw(cv: android.graphics.Canvas) {
        val r = kotlin.math.min(width, height) * (0.28f + (if (listening) level * 0.12f else 0f))
        phase += if (listening) 0.05f else 0.01f
        KbIcons.orb(cv, width / 2f, height / 2f, r, theme.accent, theme.accent2, p, phase)
        if (listening) {
            p.style = android.graphics.Paint.Style.STROKE
            p.strokeWidth = 2f * resources.displayMetrics.density
            p.color = theme.accent
            p.alpha = (60 + 120 * level).toInt().coerceIn(0, 255)
            cv.drawCircle(width / 2f, height / 2f, r * 1.25f, p)
            p.style = android.graphics.Paint.Style.FILL
            p.alpha = 255
            postInvalidateOnAnimation()
        }
    }
}
