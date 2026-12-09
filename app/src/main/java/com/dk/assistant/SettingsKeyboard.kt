package com.dk.assistant

import android.content.Intent
import android.text.InputType
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.dk.assistant.keyboard.DkKeyboardService
import com.dk.assistant.keyboard.KbLang
import com.dk.assistant.keyboard.KbLayouts
import com.dk.assistant.keyboard.KbPhotoActivity
import com.dk.assistant.keyboard.KbRootLayout
import com.dk.assistant.keyboard.KbStore
import com.dk.assistant.keyboard.KbTheme
import com.dk.assistant.keyboard.KbTranslate
import com.dk.assistant.keyboard.KbView
import com.dk.assistant.keyboard.Page

/**
 * 9 दिसंबर 2026 (मालिक: "DK AI → Settings → DK Voice Keyboard"): चालू करना (Android की अपनी स्क्रीन - DK खुद कभी
 * चालू / default नहीं करता), हाल, भाषाएँ, टाइपिंग, बोलकर लिखना, अनुवाद, थीम + फ़ोटो, टूलबार, आवाज़ / कंपन, प्राइवेसी, रीसेट.
 * हर बदलाव तुरंत सेव (सिर्फ़ फ़ोन में). कीबोर्ड अगली बार खुलते ही नया लेता है.
 */
internal fun SettingsActivity.secKeyboard() {
    var preview: KbView? = null
    var previewRoot: KbRootLayout? = null
    fun refreshPreview() {
        val t = KbStore.theme(this)
        previewRoot?.setTheme(t, if (t.photo) KbStore.bgFile(this) else null)
        preview?.theme = t
        preview?.overPhoto = t.photo && KbStore.bgFile(this).exists()
    }
    fun setTheme(t: KbTheme) { KbStore.setTheme(this, t); refreshPreview() }

    card("DK Voice Keyboard", "पूरे फ़ोन का असली कीबोर्ड - WhatsApp, Instagram, Chrome, Gmail, हर ऐप में. हिंदी, English, Hinglish, बोलकर लिखें, अनुवाद.") { box ->
        val st = status(box)
        fun show() {
            val en = DkKeyboardService.enabled(this)
            val def = DkKeyboardService.isDefault(this)
            st.text = when {
                en && def -> "✓ चालू और अभी का कीबोर्ड (default)"
                en -> "✓ चालू - पर अभी दूसरा कीबोर्ड चुना है. नीचे \"Select Default Keyboard\" दबाएँ."
                else -> "✗ अभी चालू नहीं. \"Enable DK Voice Keyboard\" दबाएँ, सूची में DK Voice Keyboard चालू करें."
            }
        }
        show()
        box.viewTreeObserver.addOnWindowFocusChangeListener { if (it) show() }
        row(box,
            button("Enable DK Voice Keyboard") { runCatching { startActivity(Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS)) } },
            button("Select Default Keyboard") {
                if (!DkKeyboardService.enabled(this)) toast("पहले DK Voice Keyboard चालू करें")
                getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
            })
        hint(box, "Android चालू करते समय एक चेतावनी दिखाता है (\"यह कीबोर्ड आपका लिखा देख सकता है\") - हर कीबोर्ड के लिए आती है. DK आपका लिखा टेक्स्ट न सेव करता है, न कहीं भेजता है (अनुवाद दबाने पर सिर्फ़ वही टेक्स्ट Gemini को).")
        label(box, "यहाँ लिखकर आज़माएँ:")
        box.addView(EditText(this).apply {
            hint = "जैसे: namaste aap kaise hain"
            setTextColor(com.dk.assistant.ui.ClayTheme.t.text)
            setHintTextColor(com.dk.assistant.ui.ClayTheme.t.hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            background = com.dk.assistant.ui.Clay.inset(this@secKeyboard, 18f, 3f)
            val pd = (12 * dp).toInt(); setPadding(pd, pd, pd, pd)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    card("प्रीव्यू", "अभी की थीम कैसी दिखेगी (बदलते ही यहाँ)") { box ->
        val r = KbRootLayout(this)
        val kv = KbView(this).apply { rows = KbLayouts.rows(KbLang.EN, Page.LETTERS, false); isEnabled = false }
        r.addView(kv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        preview = kv; previewRoot = r
        refreshPreview()
    }

    card("भाषाएँ", "कीबोर्ड पर 🌐 = अगली भाषा • लंबा दबाओ = दूसरा कीबोर्ड") { box ->
        val on = KbStore.langs(this).toMutableList()
        KbLang.values().forEach { l ->
            val s = switch(box, l.title + when (l) {
                KbLang.HINGLISH -> "  (\"Namaste aap kaise hain?\" → \"नमस्ते आप कैसे हैं?\")"
                KbLang.HI -> "  (देवनागरी बटन)"
                KbLang.EN -> "  (QWERTY + सुझाव + ऑटो-करेक्ट)"
            }, l in on)
            s.setOnCheckedChangeListener { b, v ->
                if (v) { if (l !in on) on.add(l) } else on.remove(l)
                if (on.isEmpty()) { on.add(l); b.isChecked = true; toast("कम से कम एक भाषा चाहिए") }
                KbStore.setLangs(this, KbLang.values().filter { it in on })
            }
        }
        hint(box, "अभी यही तीन भाषाएँ बनी और जाँची हुई हैं. बाकी भारतीय भाषाएँ बाद में (ढाँचा तैयार है).")
    }

    card("टाइपिंग", "सुझाव, ऑटो-करेक्ट, बड़े अक्षर") { box ->
        fun flag(t: String, k: String) = switch(box, t, KbStore.on(this, k)).setOnCheckedChangeListener { _, v -> KbStore.setFlag(this, k, v) }
        flag("शब्द-सुझाव और अगला शब्द", KbStore.SUGGEST)
        flag("ऑटो-करेक्ट (स्पेस पर; तुरंत ⌫ = वापस वही)", KbStore.AUTOCORRECT)
        flag("वाक्य की शुरुआत में बड़ा अक्षर", KbStore.AUTOCAP)
        flag("दो बार स्पेस = पूर्ण विराम (.)", KbStore.DOUBLE_SPACE)
        flag("ऊपर अंकों की पंक्ति (1-0)", KbStore.NUMROW)
        flag("दबाने पर बड़ा अक्षर दिखे (popup)", KbStore.POPUP)
        hint(box, "स्पेस पर उँगली खिसकाएँ = कर्सर चले • ⌫ दबाए रखें = लगातार मिटे • बटन लंबा दबाएँ = दूसरे अक्षर • ⇧ दो बार = CAPS LOCK")
    }

    card("बोलकर लिखें", "फ़ोन का अपना बोली-इंजन (Android SpeechRecognizer)") { box ->
        val langs = KbLang.values().map { it.id to it.title }
        val cur = KbStore.str(this, KbStore.VOICE_LANG, KbStore.lang(this).id)
        val g = radios(box, langs, cur, 7_300)
        g.setOnCheckedChangeListener { _, id -> KbLang.values().getOrNull(id - 7_300)?.let { KbStore.setStr(this, KbStore.VOICE_LANG, it.id) } }
        val mic = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val avail = android.speech.SpeechRecognizer.isRecognitionAvailable(this)
        status(box).text = (if (mic) "✓ माइक की इजाज़त है" else "✗ माइक की इजाज़त नहीं - कीबोर्ड पर माइक दबाने पर माँगी जाएगी") + "\n" +
            (if (avail) "✓ फ़ोन में बोली-इंजन है" else "✗ फ़ोन में बोली-इंजन नहीं मिला (Google ऐप / Speech Services चालू करें)")
        hint(box, "Hinglish चुनें = English में बोलें / रोमन में सुना जाए और हिंदी में लिखा जाए. ऑफ़लाइन सिर्फ़ तब जब फ़ोन के इंजन में उस भाषा का ऑफ़लाइन पैक हो - DK यह दावा खुद नहीं करता. बोलते समय DK का अपना माइक चुप रहता है.")
    }

    card("अनुवाद", "DK ट्रांसलेटर से ही - लिखा या चुना टेक्स्ट") { box ->
        switch(box, "ऑनलाइन अनुवाद (Gemini - टेक्स्ट तभी जाता है जब आप अनुवाद दबाएँ)", KbStore.on(this, KbStore.TR_NET))
            .setOnCheckedChangeListener { _, v -> KbStore.setFlag(this, KbStore.TR_NET, v) }
        label(box, "किस भाषा में (पहले से):")
        val langs = KbTranslate.LANGS.map { it to KbTranslate.label(it) }
        val g = radios(box, langs, KbStore.str(this, KbStore.TR_TO, "en"), 7_400)
        g.setOnCheckedChangeListener { _, id -> KbTranslate.LANGS.getOrNull(id - 7_400)?.let { KbStore.setStr(this, KbStore.TR_TO, it) } }
        val key = GeminiLive.key(this).isNotBlank()
        val off = com.dk.assistant.translate.TrOfflineMt.downloaded(this)
        status(box).text = (if (key) "✓ Gemini key है (ऑनलाइन अनुवाद)" else "✗ Gemini key नहीं - AI दिमाग → DK लाइव में डालें") + "\n" +
            (if (off) "✓ ऑफ़लाइन भारतीय-भाषा मॉडल डाउनलोड है (हिंदी ↔ मराठी, तमिल … ; अंग्रेज़ी नहीं)" else "ऑफ़लाइन मॉडल नहीं (DK ट्रांसलेटर की सेटिंग से डाउनलोड)")
    }

    card("थीम", "Dark, Light, AMOLED, Futuristic DK, या अपने रंग") { box ->
        val names = mapOf(KbTheme.DK to "DK (default - midnight navy + cyan)", KbTheme.DARK to "Dark", KbTheme.LIGHT to "Light",
            KbTheme.AMOLED to "AMOLED (पूरा काला)", KbTheme.FUTURE to "Futuristic DK", KbTheme.CUSTOM to "अपने रंग")
        val ids = names.keys.toList()
        val g = radios(box, ids.map { it to (names[it] ?: it) }, KbStore.theme(this).preset, 7_500)
        g.setOnCheckedChangeListener { _, id ->
            val p = ids.getOrNull(id - 7_500) ?: return@setOnCheckedChangeListener
            val cur = KbStore.theme(this)
            setTheme(if (p == KbTheme.CUSTOM) cur.copy(preset = KbTheme.CUSTOM) else cur.withPreset(KbTheme.preset(p)))
        }
        label(box, "अपने रंग (#RRGGBB) - लगाते ही \"अपने रंग\" थीम")
        val t0 = KbStore.theme(this)
        val fBg = colorField(box, "कीबोर्ड पृष्ठभूमि", t0.bg)
        val fKey = colorField(box, "बटन", t0.key)
        val fText = colorField(box, "बटन के अक्षर", t0.text)
        val fAcc = colorField(box, "चमक (accent)", t0.accent)
        row(box, button("रंग लगाएँ") {
            val cur = KbStore.theme(this)
            val bg = KbTheme.color(fBg.text.toString()); val k = KbTheme.color(fKey.text.toString())
            val tx = KbTheme.color(fText.text.toString()); val ac = KbTheme.color(fAcc.text.toString())
            if (bg == null || k == null || tx == null || ac == null) { toast("रंग #RRGGBB जैसे लिखें"); return@button }
            if (KbTheme.contrast(tx, k) < 3.0) toast("चेतावनी: अक्षर और बटन का रंग पास-पास है - पढ़ना मुश्किल होगा")
            setTheme(cur.copy(preset = KbTheme.CUSTOM, bg = bg, bg2 = KbView.mix(bg, 0xFF000000.toInt(), 0.35f), key = k,
                keySpecial = KbView.mix(k, bg, 0.4f), text = tx, accent = ac, border = (ac and 0x00FFFFFF) or 0x40000000))
        })
        fun slider(title: String, max: Int, v: Int, on: (Int) -> Unit) {
            label(box, title)
            box.addView(SeekBar(this).apply {
                this.max = max; progress = v
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) on(p) }
                    override fun onStartTrackingTouch(s: SeekBar?) = Unit
                    override fun onStopTrackingTouch(s: SeekBar?) = Unit
                })
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        slider("कीबोर्ड की ऊँचाई", 55, ((t0.height - 0.8f) * 100).toInt()) { setTheme(KbStore.theme(this).copy(height = 0.8f + it / 100f)) }
        slider("अक्षर का आकार", 50, ((t0.textScale - 0.8f) * 100).toInt()) { setTheme(KbStore.theme(this).copy(textScale = 0.8f + it / 100f)) }
        slider("बटन के कोने (गोलाई)", 24, t0.radiusDp.toInt()) { setTheme(KbStore.theme(this).copy(radiusDp = it.toFloat())) }
        slider("बटन की किनारी", 30, (t0.borderDp * 10).toInt()) { setTheme(KbStore.theme(this).copy(borderDp = it / 10f)) }
        slider("बटनों का पारदर्शीपन", 70, ((1f - t0.keyAlpha) * 100).toInt()) { setTheme(KbStore.theme(this).copy(keyAlpha = 1f - it / 100f)) }
        label(box, "फ़ॉन्ट")
        val fonts = KbTheme.FONTS.map { it to mapOf("normal" to "सामान्य", "bold" to "मोटा", "mono" to "Mono", "serif" to "Serif").getValue(it) }
        val gf = radios(box, fonts, t0.font, 7_600)
        gf.setOnCheckedChangeListener { _, id -> KbTheme.FONTS.getOrNull(id - 7_600)?.let { setTheme(KbStore.theme(this).copy(font = it)) } }
    }

    card("फ़ोटो पृष्ठभूमि", "अपनी फ़ोटो कीबोर्ड के पीछे - धुंधली / अँधेरी, हिस्सा चुनें") { box ->
        row(box,
            button("फ़ोटो चुनें / बदलें") { startActivity(Intent(this, KbPhotoActivity::class.java)) },
            button("फ़ोटो हटाएँ") {
                KbStore.bgFile(this).delete()
                setTheme(KbStore.theme(this).copy(photo = false))
                toast("फ़ोटो हटाई")
            })
        hint(box, "Android का Photo Picker - DK को पूरी गैलरी की इजाज़त नहीं चाहिए. फ़ोटो की छोटी कॉपी सिर्फ़ DK के अंदर रहती है.")
    }

    card("टूलबार", "कीबोर्ड के ऊपर के बटन - चालू / बंद, ऊपर-नीचे") { box ->
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(list)
        fun draw() {
            list.removeAllViews()
            val tb = KbStore.toolbar(this)
            tb.order.forEach { t ->
                val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
                val sw = androidx.appcompat.widget.SwitchCompat(this).apply {
                    text = t.title; isChecked = t !in tb.off; textSize = 14f; setTextColor(com.dk.assistant.ui.ClayTheme.t.text)
                    setOnCheckedChangeListener { _, v -> KbStore.setToolbar(this@secKeyboard, KbStore.toolbar(this@secKeyboard).toggle(t, v)) }
                }
                r.addView(sw, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                r.addView(button("↑") { KbStore.setToolbar(this, KbStore.toolbar(this).move(t, -1)); draw() })
                r.addView(button("↓") { KbStore.setToolbar(this, KbStore.toolbar(this).move(t, 1)); draw() })
                list.addView(r)
            }
        }
        draw()
        hint(box, "DK का कणों वाला लोगो हमेशा बाएँ. पासवर्ड खाने में माइक, अनुवाद और क्लिपबोर्ड अपने-आप छिपते हैं.")
    }

    card("आवाज़ और कंपन", null) { box ->
        switch(box, "बटन दबाने पर हल्का कंपन", KbStore.on(this, KbStore.VIBRATE)).setOnCheckedChangeListener { _, v -> KbStore.setFlag(this, KbStore.VIBRATE, v) }
        switch(box, "बटन दबाने पर आवाज़", KbStore.on(this, KbStore.SOUND)).setOnCheckedChangeListener { _, v -> KbStore.setFlag(this, KbStore.SOUND, v) }
    }

    card("प्राइवेसी", "आपका लिखा आपका है") { box ->
        switch(box, "मेरे शब्द सीखो (सिर्फ़ इस फ़ोन में, बेहतर सुझाव)", KbStore.on(this, KbStore.LEARN))
            .setOnCheckedChangeListener { _, v -> KbStore.setFlag(this, KbStore.LEARN, v) }
        switch(box, "क्लिपबोर्ड इतिहास (सिर्फ़ मेमोरी में, 30 मिनट)", KbStore.on(this, KbStore.CLIP_HISTORY))
            .setOnCheckedChangeListener { _, v -> KbStore.setFlag(this, KbStore.CLIP_HISTORY, v) }
        hint(box, "• पासवर्ड / PIN खानों में: कोई सुझाव नहीं, कुछ नहीं सीखता, माइक-अनुवाद नहीं.\n• ऐप \"incognito\" माँगे (जैसे Chrome Incognito) = कुछ नहीं सीखता.\n• लिखा टेक्स्ट कभी लॉग, सेव या सर्वर पर नहीं जाता. सिर्फ़ \"अनुवाद\" दबाने पर वही टेक्स्ट Gemini को (बंद कर सकते हैं), और \"बोलकर लिखें\" में आवाज़ फ़ोन के बोली-इंजन को.\n• OTP / पासवर्ड जैसा या \"sensitive\" कॉपी किया टेक्स्ट क्लिपबोर्ड इतिहास में नहीं रखा जाता.\n• कोई analytics नहीं.")
        val size = TextView(this).apply { textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.sub) }
        box.addView(size)
        size.text = "सीखे हुए शब्दों की फ़ाइल: " + (KbStore.dictFile(this).takeIf { it.exists() }?.let { "${it.length() / 1024} KB" } ?: "खाली")
        row(box, button("सीखे हुए शब्द मिटाएँ") { KbStore.clearDict(this); size.text = "सीखे हुए शब्दों की फ़ाइल: खाली"; toast("मिटा दिया - कीबोर्ड अगली बार खुलने पर नया") })
    }

    card("डिफ़ॉल्ट पर लौटाओ", "भाषा, थीम, फ़ोटो, टूलबार, सीखे शब्द - सब पहले जैसा") { box ->
        row(box, button("सब रीसेट करें") {
            KbStore.reset(this)
            toast("DK Voice Keyboard की सेटिंग डिफ़ॉल्ट")
            startActivity(intent); finish()
        })
    }
}

private fun SettingsActivity.colorField(box: LinearLayout, title: String, c: Int): EditText {
    label(box, title)
    val e = EditText(this).apply {
        setText(KbTheme.hex(c).let { "#" + it.substring(3) })
        isSingleLine = true
        textSize = 14f
        setTextColor(com.dk.assistant.ui.ClayTheme.t.text)
        background = com.dk.assistant.ui.Clay.inset(this@colorField, 14f, 2f)
        val pd = (10 * dp).toInt(); setPadding(pd, pd, pd, pd)
    }
    box.addView(e, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    return e
}
