package com.dk.assistant

import android.content.Intent
import android.text.InputType
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.dk.assistant.typewriter.TwClipStore
import com.dk.assistant.typewriter.TwKeyboardService
import com.dk.assistant.typewriter.TwLang
import com.dk.assistant.typewriter.TwPrefs

/**
 * 9 दिसंबर 2026: DK AI → Settings → DK Typewriter Keyboard. चालू करना Android की अपनी स्क्रीन से
 * (DK खुद कभी चालू / default नहीं करता). हर बदलाव तुरंत सेव - कीबोर्ड अगली बार खुलते ही नया लेता है.
 * 17 दिसंबर 2026 (मालिक: "KB1 को पूरी तरह से हटा दो. KB2 ही रखो"): सिर्फ़ वे विकल्प जो DK कीबोर्ड 2 सच में पढ़ता है.
 * आवाज़, कंपन, अक्षर / बटन का साइज़, ऊँचाई, भूत की रफ़्तार, Cream / Darkmatter = कीबोर्ड पर ⚙ लंबा दबाएँ.
 */
/** स्क्रीनशॉट इजाज़त का request code */
private const val SHOT_PERM_REQ = 7_601

internal fun SettingsActivity.secKeyboard() {
    var test: EditText? = null
    fun flag(box: LinearLayout, t: String, k: String) =
        switch(box, t, TwPrefs.on(this, k)).setOnCheckedChangeListener { _, v -> TwPrefs.set(this, k, v) }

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

    // आवाज़, कंपन, साइज़, ऊँचाई, भूत की रफ़्तार, थीम = DK कीबोर्ड 2 के अंदर (⚙ लंबा दबाएँ)
    card("कीबोर्ड की अपनी सेटिंग", "आवाज़, कंपन, अक्षर और बटन का साइज़, ऊँचाई, भूत की रफ़्तार, Cream / Darkmatter") { box ->
        hint(box, "कीबोर्ड खोलें और ऊपर ⚙ लंबा दबाएँ - ये सब वहीं बदलते हैं और तुरंत दिखते हैं.")
    }

    // ---------------- टाइपिंग
    card("टाइपिंग", "सुझाव, ऑटो-करेक्ट, शब्द सीखना") { box ->
        flag(box, "शब्द-सुझाव और अगला शब्द", TwPrefs.SUGGEST)
        flag(box, "ऑटो-करेक्ट (English, स्पेस पर)", TwPrefs.AUTOCORRECT)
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
            }
        }
    }

    // ---------------- क्लिपबोर्ड / इमोजी / प्राइवेसी
    card("क्लिपबोर्ड, इमोजी, प्राइवेसी", "आपका लिखा आपका है") { box ->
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
        hint(box, "• पासवर्ड / PIN खानों में: कोई सुझाव नहीं, कुछ नहीं सीखता, भूत बंद.\n• ऐप \"incognito\" माँगे = कुछ नहीं सीखता.\n• OTP / पासवर्ड जैसा कॉपी किया टेक्स्ट क्लिपबोर्ड इतिहास में नहीं रखा जाता; पासवर्ड खाने में चिप नहीं.\n• क्लिपबोर्ड और स्क्रीनशॉट सिर्फ़ इसी फ़ोन में (backup / सर्वर पर नहीं).\n• लिखा टेक्स्ट कभी लॉग, सेव या सर्वर पर नहीं जाता.")
        val size = TextView(this).apply { textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.sub) }
        box.addView(size)
        size.text = "सीखे हुए शब्दों की फ़ाइल: " + (TwPrefs.dictFile(this).takeIf { it.exists() }?.let { "${it.length() / 1024} KB" } ?: "खाली")
        row(box, button("सीखे हुए शब्द मिटाएँ") { TwPrefs.dictFile(this).delete(); size.text = "सीखे हुए शब्दों की फ़ाइल: खाली"; toast("मिटा दिया") })
    }

    card("डिफ़ॉल्ट पर लौटाओ", "भाषाएँ, सुझाव, क्लिपबोर्ड, सीखे शब्द - सब पहले जैसा") { box ->
        row(box, button("सब रीसेट करें") {
            TwPrefs.reset(this)
            toast("DK Typewriter Keyboard की सेटिंग डिफ़ॉल्ट")
            startActivity(intent); finish()
        })
    }
}
