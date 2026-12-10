package com.dk.assistant

import android.content.Intent
import android.content.res.Configuration
import android.text.InputType
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.dk.assistant.typewriter.TwClipStore
import com.dk.assistant.typewriter.TwHaptic
import com.dk.assistant.typewriter.TwKey
import com.dk.assistant.typewriter.TwKeyboardService
import com.dk.assistant.typewriter.TwKeyboardView
import com.dk.assistant.typewriter.TwLang
import com.dk.assistant.typewriter.TwLayouts
import com.dk.assistant.typewriter.TwPage
import com.dk.assistant.typewriter.TwPrefs
import com.dk.assistant.typewriter.TwSize
import com.dk.assistant.typewriter.TwSound
import com.dk.assistant.typewriter.TwTheme
import com.dk.assistant.typewriter.TwZone

/**
 * 9 दिसंबर 2026 (मालिक: "पुराना कीबोर्ड पूरा हटाओ, DK Typewriter Keyboard - Settings में बहुत सारे विकल्प"):
 * DK AI → Settings → DK Typewriter Keyboard. DK का अपना Clay रूप-रंग. चालू करना Android की अपनी स्क्रीन से
 * (DK खुद कभी चालू / default नहीं करता). हर बदलाव तुरंत सेव - कीबोर्ड अगली बार खुलते ही नया लेता है.
 */
/** स्क्रीनशॉट इजाज़त का request code */
private const val SHOT_PERM_REQ = 7_601

internal fun SettingsActivity.secKeyboard() {
    val sound by lazy { TwSound(this) }
    var preview: TwKeyboardView? = null
    var test: EditText? = null
    fun night() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    fun refreshPreview() {
        val v = preview ?: return
        v.theme = TwPrefs.theme(this, night())
        v.photoSkin = TwPrefs.on(this, TwPrefs.PHOTO)
        v.keyScale = TwPrefs.int(this, TwPrefs.KEY_SCALE) / 100f
        v.split = TwPrefs.on(this, TwPrefs.SPLIT)
        v.capsLabels = TwPrefs.on(this, TwPrefs.CAPS_LABELS)
        v.rows = TwLayouts.rows(TwPrefs.lang(this), TwPage.LETTERS, false, TwPrefs.on(this, TwPrefs.NUMROW), v.split)
        v.langTitle = TwPrefs.lang(this).title
        v.textTypeface = when (TwPrefs.str(this, TwPrefs.FONT)) {
            "serif" -> android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.NORMAL)
            "mono" -> android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            "sans" -> android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
            else -> null
        }
        // 9 दिसंबर 2026 (मालिक: "पहले preview स्क्रीन में दिखाओ"): क्लिपबोर्ड चालू = पट्टी में नमूना चिप
        v.chip = if (TwPrefs.on(this, TwPrefs.CLIP_HISTORY)) TwKeyboardView.Chip(-1L, "कॉपी किया टेक्स्ट", null, false) else null
        sound.load(this)
    }

    fun slider(box: LinearLayout, title: String, min: Int, max: Int, value: Int, unit: String = "", on: (Int) -> Unit): SeekBar {
        val lab = TextView(this).apply { textSize = 14f; setTextColor(com.dk.assistant.ui.ClayTheme.t.text) }
        fun show(v: Int) { lab.text = "$title: $v$unit" }
        show(value.coerceIn(min, max))
        box.addView(lab)
        val sb = SeekBar(this).apply {
            this.max = max - min; progress = value.coerceIn(min, max) - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) { show(p + min); on(p + min) } }
                override fun onStartTrackingTouch(s: SeekBar?) = Unit
                override fun onStopTrackingTouch(s: SeekBar?) = Unit
            })
        }
        box.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return sb
    }

    fun flag(box: LinearLayout, t: String, k: String) =
        switch(box, t, TwPrefs.on(this, k)).setOnCheckedChangeListener { _, v -> TwPrefs.set(this, k, v); refreshPreview() }

    // ---------------- चालू करना
    card("DK Typewriter Keyboard", "पूरे फ़ोन का असली कीबोर्ड - पुराने टाइपराइटर जैसे गोल मोती-बटन, खट-खट आवाज़, 👻 भूत-टाइपिंग. WhatsApp, Instagram, Chrome, Gmail - हर ऐप में.") { box ->
        val st = status(box)
        fun show() {
            val en = TwKeyboardService.enabled(this)
            val def = TwKeyboardService.isDefault(this)
            st.text = when {
                en && def -> "✓ चालू और अभी का कीबोर्ड (default)"
                en -> "✓ चालू - पर अभी दूसरा कीबोर्ड चुना है. नीचे \"Select Default Keyboard\" दबाएँ."
                else -> "✗ अभी चालू नहीं. \"Enable DK Typewriter Keyboard\" दबाएँ, सूची में DK Typewriter Keyboard चालू करें."
            }
        }
        show()
        box.viewTreeObserver.addOnWindowFocusChangeListener { if (it) show() }
        row(box,
            button("Enable DK Typewriter Keyboard") { runCatching { startActivity(Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS)) } },
            button("Select Default Keyboard") {
                if (!TwKeyboardService.enabled(this)) toast("पहले DK Typewriter Keyboard चालू करें")
                getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
            })
        hint(box, "Android चालू करते समय एक चेतावनी दिखाता है (\"यह कीबोर्ड आपका लिखा देख सकता है\") - हर कीबोर्ड के लिए आती है. DK आपका लिखा टेक्स्ट न सेव करता है, न कहीं भेजता है.")
        label(box, "यहाँ लिखकर आज़माएँ:")
        val e = EditText(this).apply {
            hint = "जैसे: hello, namaste aap kaise hain"
            setTextColor(com.dk.assistant.ui.ClayTheme.t.text)
            setHintTextColor(com.dk.assistant.ui.ClayTheme.t.hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            background = com.dk.assistant.ui.Clay.inset(this@secKeyboard, 18f, 3f)
            val pd = (12 * dp).toInt(); setPadding(pd, pd, pd, pd)
        }
        test = e
        box.addView(e, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    // ---------------- प्रीव्यू (दबाकर देखें)
    card("प्रीव्यू", "अभी की सेटिंग में कीबोर्ड - बटन दबाकर आवाज़ और चाल देखें") { box ->
        val holder = FrameLayout(this)
        val v = TwKeyboardView(this, object : TwKeyboardView.Listener {
            override fun onKey(k: TwKey) = Unit
            override fun onText(t: String) = Unit
            override fun onDeleteRepeat() = Unit
            override fun onCursor(steps: Int) = Unit
            override fun onSwipeWord(path: String) = Unit
            override fun onZone(z: TwZone, slot: Int, long: Boolean) = Unit
            override fun onSpaceLong() = Unit
            override fun onQuick(item: TwKeyboardView.Quick) = Unit
            override fun onOneHand(action: Int) = Unit
            override fun onResizeDone(s: TwSize) = Unit
            override fun onResizeReset(): TwSize = TwSize(220f)
            override fun press(k: TwKey) {
                sound.haptic(preview)
                sound.play(when (k.kind) {
                    com.dk.assistant.typewriter.TwKind.SPACE -> TwSound.Kind.SPACE
                    com.dk.assistant.typewriter.TwKind.ENTER -> TwSound.Kind.ENTER
                    com.dk.assistant.typewriter.TwKind.DELETE -> TwSound.Kind.DELETE
                    else -> TwSound.Kind.LETTER
                })
            }
        })
        preview = v
        holder.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(holder, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        holder.post { if (holder.width > 0) v.size = TwSize(holder.width / dp * 0.66f) }
        refreshPreview()
    }

    // ---------------- आवाज़ और कंपन
    card("आवाज़ और कंपन", "असली पुराने टाइपराइटर की खट-खट • स्पेस = भारी • ↵ = घंटी + carriage return • ⌫ = हल्का") { box ->
        flag(box, "बटन की आवाज़", TwPrefs.SOUND)
        slider(box, "आवाज़ (volume)", 0, 100, TwPrefs.int(this, TwPrefs.VOLUME), "%") { TwPrefs.set(this, TwPrefs.VOLUME, it); sound.load(this) }
        label(box, "आवाज़ का प्रकार")
        val styles = listOf(TwPrefs.STYLE_TYPEWRITER to "टाइपराइटर (खट-खट)", TwPrefs.STYLE_SOFT to "हल्की (soft)", TwPrefs.STYLE_NONE to "कोई नहीं")
        radios(box, styles, TwPrefs.str(this, TwPrefs.SOUND_STYLE), 7_300).setOnCheckedChangeListener { _, id ->
            styles.getOrNull(id - 7_300)?.let { TwPrefs.set(this, TwPrefs.SOUND_STYLE, it.first); sound.load(this); sound.play(TwSound.Kind.LETTER) }
        }
        row(box,
            button("अक्षर") { sound.load(this); sound.play(TwSound.Kind.LETTER, true) },
            button("स्पेस") { sound.play(TwSound.Kind.SPACE, true) },
            button("↵") { sound.play(TwSound.Kind.ENTER, true) },
            button("⌫") { sound.play(TwSound.Kind.DELETE, true) })
        // 9 दिसंबर 2026 (मालिक: "हल्का, मध्यम, तेज़ चुनने का विकल्प + बताओ कंपन कहाँ रुक रहा था")
        label(box, "कंपन (हर बटन पर छोटा तेज़ झटका)")
        val levels = TwHaptic.Level.values().map { it.id to it.title }
        val why = status(box)
        fun check() {
            val r = sound.haptics.diagnose()
            why.text = if (r.isEmpty()) "कंपन ठीक: सिस्टम haptic + सीधी मोटर, दोनों चालू" else r.joinToString("\n") { "• $it" }
        }
        radios(box, levels, TwPrefs.haptic(this).id, 7_400).setOnCheckedChangeListener { g, id ->
            levels.getOrNull(id - 7_400)?.let { TwPrefs.set(this, TwPrefs.HAPTIC, it.first); sound.load(this); sound.haptic(g); check() }
        }
        row(box, button("कंपन जाँचें") { b -> sound.load(this); sound.haptic(b); check() },
            button("फ़ोन की Touch feedback सेटिंग") { runCatching { startActivity(Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)) } })
        check()
    }

    // ---------------- आकार (Resize)
    card("आकार (Resize)", "Gboard जैसा: कीबोर्ड पर चौखटा + हैंडल खींचें, या यहाँ के slider") { box ->
        val tablet = resources.configuration.smallestScreenWidthDp >= 600
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val prof = TwSize.profile(tablet, land)
        val dm = resources.displayMetrics
        val wDp = dm.widthPixels / dm.density
        val hDp = dm.heightPixels / dm.density
        val rows = 4 + if (TwPrefs.on(this, TwPrefs.NUMROW)) 1 else 0
        val lim = TwSize.limits(wDp, hDp, rows)
        fun cur(): TwSize = (TwPrefs.size(this, prof, null) ?: TwSize.default(wDp, hDp, tablet, land, rows)).clamp(lim)
        status(box).text = "अभी: ${if (tablet) "टैबलेट" else "फ़ोन"} • ${if (land) "लेटा (landscape)" else "खड़ा (portrait)"} - चारों (फ़ोन/टैबलेट x खड़ा/लेटा) का आकार अलग सेव होता है."
        row(box, button("Resize (कीबोर्ड पर)") {
            TwPrefs.set(this, TwPrefs.RESIZE_PENDING, true)
            test?.let { e ->
                e.requestFocus()
                getSystemService(InputMethodManager::class.java)?.showSoftInput(e, 0)
            }
            if (!TwKeyboardService.isDefault(this)) toast("पहले DK Typewriter Keyboard चुनें - फिर किसी भी खाने में कीबोर्ड खुलते ही Resize")
            else toast("कीबोर्ड पर चौखटा: हैंडल खींचें • बीच से खिसकाएँ • Done")
        }, button("आकार Reset") { TwPrefs.clearSize(this, prof, null); toast("डिफ़ॉल्ट आकार") })
        hint(box, "कीबोर्ड पर ⚙ लंबा दबाएँ = छोटा मेन्यू (Resize, अगली भाषा, थीम, Split, एक-हाथ, Undo).")
        slider(box, "कीबोर्ड की ऊँचाई", lim.minH.toInt(), lim.maxH.toInt(), cur().heightDp.toInt(), "dp") { TwPrefs.setSize(this, prof, null, cur().copy(heightDp = it.toFloat()).clamp(lim)) }
        slider(box, "कीबोर्ड की चौड़ाई", (lim.minWFrac * 100).toInt(), 100, (cur().widthFrac * 100).toInt(), "%") { TwPrefs.setSize(this, prof, null, cur().copy(widthFrac = it / 100f).clamp(lim)) }
        slider(box, "बटन का आकार", 60, 95, TwPrefs.int(this, TwPrefs.KEY_SCALE), "%") { TwPrefs.set(this, TwPrefs.KEY_SCALE, it); refreshPreview() }
        slider(box, "नीचे की जगह (bottom padding)", 0, (lim.maxH - lim.minH).toInt().coerceAtLeast(1), cur().bottomDp.toInt(), "dp") { TwPrefs.setSize(this, prof, null, cur().copy(bottomDp = it.toFloat()).clamp(lim)) }
        flag(box, "हर ऐप के लिए अलग आकार याद रखें", TwPrefs.PER_APP)
        hint(box, "छोटे से छोटा = हर बटन करीब 40dp (आराम से दबे) • बड़े से बड़ा = पूरी चौड़ाई और स्क्रीन की 60% ऊँचाई.")
    }

    // ---------------- दिखावट
    card("दिखावट", "थीम, बटन / अँगूठी के रंग, अक्षर का फ़ॉन्ट, dark / light") { box ->
        val names = listOf(TwTheme.PEARL to "मोती (Pearl - तस्वीर जैसा)", TwTheme.BLACK to "काला (Black)", TwTheme.VINTAGE to "पुराना भूरा (Vintage brown)", TwTheme.CUSTOM to "अपने रंग")
        radios(box, names, TwPrefs.str(this, TwPrefs.THEME), 7_400).setOnCheckedChangeListener { _, id ->
            names.getOrNull(id - 7_400)?.let { TwPrefs.set(this, TwPrefs.THEME, it.first); refreshPreview() }
        }
        label(box, "अपने रंग (#RRGGBB) - लगाते ही \"अपने रंग\" थीम")
        val fBody = colorField(box, "ढाँचा (body)", TwPrefs.str(this, TwPrefs.CUSTOM_BODY))
        val fCap = colorField(box, "बटन (keycap)", TwPrefs.str(this, TwPrefs.CUSTOM_CAP))
        val fRing = colorField(box, "धातु की अँगूठी (ring)", TwPrefs.str(this, TwPrefs.CUSTOM_RING))
        row(box, button("रंग लगाएँ") {
            val b = TwTheme.color(fBody.text.toString()); val k = TwTheme.color(fCap.text.toString()); val r = TwTheme.color(fRing.text.toString())
            if (b == null || k == null || r == null) { toast("रंग #RRGGBB जैसे लिखें"); return@button }
            TwPrefs.set(this, TwPrefs.CUSTOM_BODY, TwTheme.hex(b)); TwPrefs.set(this, TwPrefs.CUSTOM_CAP, TwTheme.hex(k)); TwPrefs.set(this, TwPrefs.CUSTOM_RING, TwTheme.hex(r))
            TwPrefs.set(this, TwPrefs.THEME, TwTheme.CUSTOM)
            refreshPreview()
            toast("अपने रंग लगे")
        })
        label(box, "Dark / Light")
        val modes = listOf("light" to "Light", "dark" to "Dark", "system" to "फ़ोन जैसा (system)")
        radios(box, modes, TwPrefs.str(this, TwPrefs.MODE), 7_500).setOnCheckedChangeListener { _, id -> modes.getOrNull(id - 7_500)?.let { TwPrefs.set(this, TwPrefs.MODE, it.first); refreshPreview() } }
        label(box, "अक्षरों का फ़ॉन्ट")
        val fonts = listOf("serif_bold" to "Serif मोटा (तस्वीर जैसा)", "serif" to "Serif सामान्य", "mono" to "Typewriter Mono", "sans" to "Sans")
        radios(box, fonts, TwPrefs.str(this, TwPrefs.FONT), 7_600).setOnCheckedChangeListener { _, id -> fonts.getOrNull(id - 7_600)?.let { TwPrefs.set(this, TwPrefs.FONT, it.first); refreshPreview() } }
        flag(box, "अंग्रेज़ी अक्षर हमेशा बड़े दिखें (असली टाइपराइटर जैसे)", TwPrefs.CAPS_LABELS)
        // 10 दिसंबर 2026 (मालिक: "chrome render जैसा हूबहू"): मोती-सफ़ेद रंग पर असली फ़ोटो जैसा रूप
        flag(box, "असली फ़ोटो जैसा रूप (मोती-सफ़ेद रंग पर)", TwPrefs.PHOTO)
    }

    // ---------------- लेआउट
    card("लेआउट", "अंक-पंक्ति, एक-हाथ, split, लंबा दबाना") { box ->
        flag(box, "ऊपर अंकों की पंक्ति (1-0)", TwPrefs.NUMROW)
        flag(box, "एक-हाथ मोड", TwPrefs.ONE_HAND)
        val sides = listOf("right" to "दायाँ हाथ", "left" to "बायाँ हाथ")
        radios(box, sides, TwPrefs.str(this, TwPrefs.ONE_HAND_SIDE), 7_700).setOnCheckedChangeListener { _, id -> sides.getOrNull(id - 7_700)?.let { TwPrefs.set(this, TwPrefs.ONE_HAND_SIDE, it.first) } }
        flag(box, "Split कीबोर्ड (बीच में खाली - टैबलेट / लेटे फ़ोन पर दोनों अँगूठे)", TwPrefs.SPLIT)
        slider(box, "लंबा दबाने की देर", 200, 900, TwPrefs.int(this, TwPrefs.LONG_PRESS), " ms") { TwPrefs.set(this, TwPrefs.LONG_PRESS, it) }
        hint(box, "स्पेस पर उँगली खिसकाएँ = कर्सर • स्पेस लंबा दबाएँ = दूसरा कीबोर्ड • ⌫ दबाए रखें = लगातार मिटे • बटन लंबा दबाएँ = दूसरे अक्षर • 😊 लंबा = , . ? ! • ⇧ दो बार = CAPS LOCK")
    }

    // ---------------- टाइपिंग
    card("टाइपिंग", "सुझाव (पट्टी में 3 शब्द), ऑटो-करेक्ट, swipe") { box ->
        flag(box, "शब्द-सुझाव और अगला शब्द", TwPrefs.SUGGEST)
        flag(box, "वाक्य की शुरुआत में बड़ा अक्षर (auto-capitalization)", TwPrefs.AUTOCAP)
        flag(box, "ऑटो-करेक्ट (स्पेस पर; तुरंत ⌫ = वापस वही)", TwPrefs.AUTOCORRECT)
        flag(box, "ऑटो-विराम (दो बार स्पेस = \". \", सुझाव के बाद . , ? ! सही जगह)", TwPrefs.AUTOPUNCT)
        flag(box, "Swipe typing (उँगली उठाए बिना अक्षरों पर फिसलें - English)", TwPrefs.SWIPE)
        flag(box, "मेरे शब्द सीखो (सिर्फ़ इस फ़ोन में)", TwPrefs.LEARN)
    }

    // ---------------- भाषाएँ
    card("भाषाएँ", "पट्टी पर भाषा टैप = अगली • लंबा दबाओ = पूरी सूची") { box ->
        val on = TwPrefs.langs(this).toMutableList()
        TwLang.values().forEach { l ->
            val s = switch(box, l.title + when (l) {
                TwLang.HINGLISH -> "  (\"Namaste aap kaise hain?\" → \"नमस्ते आप कैसे हैं?\")"
                TwLang.EN -> "  (QWERTY + सुझाव + ऑटो-करेक्ट + swipe)"
                else -> "  (अपने अक्षरों के बटन)"
            }, l in on)
            s.setOnCheckedChangeListener { b, v ->
                if (v) { if (l !in on) on.add(l) } else on.remove(l)
                if (on.isEmpty()) { on.add(l); b.isChecked = true; toast("कम से कम एक भाषा चाहिए") }
                TwPrefs.setLangs(this, TwLang.values().filter { it in on })
                refreshPreview()
            }
        }
    }

    // ---------------- 👻 भूत
    card("👻 भूत-टाइपिंग", "भूत दबाएँ, बोलें - शब्द अक्षर-अक्षर खुद टाइप होते हैं, हर अक्षर का बटन दबता दिखता है") { box ->
        slider(box, "भूत की टाइपिंग रफ़्तार", 3, 40, TwPrefs.int(this, TwPrefs.GHOST_SPEED), " अक्षर/सेकंड") { TwPrefs.set(this, TwPrefs.GHOST_SPEED, it) }
        flag(box, "भूत टाइप करे तब भी खट-खट आवाज़", TwPrefs.GHOST_SOUND)
        val sherpa = runCatching { com.dk.assistant.stt.SherpaStt.ready(this) }.getOrDefault(false)
        val mic = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        status(box).text = (if (sherpa) "✓ Sherpa-ONNX (ऑफ़लाइन) तैयार - हिंदी / मराठी / Hinglish बिना इंटरनेट" else "Sherpa-ONNX मॉडल नहीं - Android बोली-पहचान चलेगी (आवाज़ → Settings → बोली-पहचान से मॉडल डाउनलोड)") + "\n" +
            (if (mic) "✓ माइक की इजाज़त है" else "✗ माइक की इजाज़त नहीं - 👻 दबाने पर माँगी जाएगी")
    }

    // ---------------- क्लिपबोर्ड / इमोजी / प्राइवेसी
    card("क्लिपबोर्ड, इमोजी, प्राइवेसी", "आपका लिखा आपका है") { box ->
        flag(box, "😊 बटन = इमोजी पैनल", TwPrefs.EMOJI)
        // 9 दिसंबर 2026 (मालिक: "Smart Clipboard + Screenshot - Settings में toggles")
        flag(box, "📋 क्लिपबोर्ड चिप: कॉपी किया टेक्स्ट पट्टी में पहली चिप (टैप = चिपकाओ, लंबा दबाना = पिछले 20)", TwPrefs.CLIP_HISTORY)
        val shotSt = status(box)
        fun showShot() {
            val on = TwPrefs.on(this, TwPrefs.SHOTS)
            val ok = TwClipStore.hasShotPermission(this)
            shotSt.text = when {
                !on -> "स्क्रीनशॉट चिप बंद"
                ok -> "✓ स्क्रीनशॉट लेकर 2 मिनट में कीबोर्ड खोलें - वह पट्टी में दिखेगा (टैप = ऐप में इमेज). गैलरी पर पीछे से कोई नज़र नहीं."
                else -> "✗ फ़ोटो पढ़ने की इजाज़त नहीं - स्क्रीनशॉट नहीं दिखेंगे"
            }
        }
        switch(box, "🖼 स्क्रीनशॉट चिप (नया स्क्रीनशॉट पट्टी में)", TwPrefs.on(this, TwPrefs.SHOTS)).setOnCheckedChangeListener { _, v ->
            TwPrefs.set(this, TwPrefs.SHOTS, v)
            // इजाज़त सिर्फ़ तभी माँगी जाती है जब यह पहली बार चालू हो
            if (v && !TwClipStore.hasShotPermission(this)) runCatching { requestPermissions(arrayOf(TwClipStore.shotPermission()), SHOT_PERM_REQ) }
            showShot()
        }
        showShot()
        label(box, "क्लिपबोर्ड अपने-आप साफ़ (📌 पिन वाले कभी नहीं)")
        val clears = TwPrefs.CLIP_CLEAR_CHOICES.map { it.toString() to TwKeyboardService.clearLabel(it) }
        radios(box, clears, TwPrefs.int(this, TwPrefs.CLIP_CLEAR_MIN).toString(), 7_500).setOnCheckedChangeListener { _, id ->
            clears.getOrNull(id - 7_500)?.let { TwPrefs.set(this, TwPrefs.CLIP_CLEAR_MIN, it.first.toInt()) }
        }
        hint(box, "• पासवर्ड / PIN खानों में: कोई सुझाव नहीं, कुछ नहीं सीखता, भूत बंद.\n• ऐप \"incognito\" माँगे = कुछ नहीं सीखता.\n• OTP / पासवर्ड जैसा कॉपी किया टेक्स्ट क्लिपबोर्ड इतिहास में नहीं रखा जाता; पासवर्ड खाने में चिप नहीं.\n• क्लिपबोर्ड और स्क्रीनशॉट सिर्फ़ इसी फ़ोन में (backup / सर्वर पर नहीं).\n• लिखा टेक्स्ट कभी लॉग, सेव या सर्वर पर नहीं जाता.")
        val size = TextView(this).apply { textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.sub) }
        box.addView(size)
        size.text = "सीखे हुए शब्दों की फ़ाइल: " + (TwPrefs.dictFile(this).takeIf { it.exists() }?.let { "${it.length() / 1024} KB" } ?: "खाली")
        row(box, button("सीखे हुए शब्द मिटाएँ") { TwPrefs.dictFile(this).delete(); size.text = "सीखे हुए शब्दों की फ़ाइल: खाली"; toast("मिटा दिया") })
    }

    card("डिफ़ॉल्ट पर लौटाओ", "आवाज़, आकार, थीम, भाषाएँ, सीखे शब्द - सब पहले जैसा") { box ->
        row(box, button("सब रीसेट करें") {
            TwPrefs.reset(this)
            toast("DK Typewriter Keyboard की सेटिंग डिफ़ॉल्ट")
            startActivity(intent); finish()
        })
    }
}

private fun SettingsActivity.colorField(box: LinearLayout, title: String, value: String): EditText {
    label(box, title)
    val e = EditText(this).apply {
        setText(value)
        isSingleLine = true
        textSize = 14f
        setTextColor(com.dk.assistant.ui.ClayTheme.t.text)
        background = com.dk.assistant.ui.Clay.inset(this@colorField, 14f, 2f)
        val pd = (10 * dp).toInt(); setPadding(pd, pd, pd, pd)
    }
    box.addView(e, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    return e
}
