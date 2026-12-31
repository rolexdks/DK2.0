package com.dk.assistant

import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

// SettingsActivity का हिस्सा: रूप: थीम, रंग, ORB.
// यह code पहले SettingsActivity.kt में था; सिर्फ़ जगह बदली है, व्यवहार वही (extension functions, वही state SettingsActivity में)।

// ------------------------------------------------------------ v4: दिखावट (UI कस्टमाइज़ेशन) - सिर्फ़ रंग-रूप
/**
 * डार्क / लाइट, orb, एनिमेशन (थीम के रंग अब Settings → Theme में). बदलते ही पूरा ऐप नए रूप में (पीछे खुली स्क्रीनें लौटते ही).
 * यह AI, आवाज़, prompt, API key या बातचीत/यादों को बिल्कुल नहीं छूता - सिर्फ़ ui_* पसंद.
 */
internal fun SettingsActivity.secUi() {
    val T = com.dk.assistant.ui.NeonTheme
    fun applyLook(l: com.dk.assistant.ui.NeonTheme.Look) {
        T.save(this, l)
        com.dk.assistant.ui.NeonRefresh.bars(this)
        com.dk.assistant.ui.NeonRefresh.invalidateAll(window.decorView)
    }
    // 14 नवंबर 2026 (मालिक: "सेटिंग में डार्क / लाइट थीम का मोड नहीं दिख रहा"): जड़ - यह बदलाव सिर्फ़ ⚙ लंबा दबाने वाली
    // सूची में छिपा था. अब यहाँ सबसे ऊपर - DKAI होम, मेनू, सेटिंग और DK Computer चुने रंग में
    // 27 नवंबर 2026 (मालिक): दो लिखे बटन (डार्क / लाइट) की जगह एक असली टॉगल - Profile वाले "लाइट मोड (बंद = डार्क)" जैसा ही,
    // उसी state ([com.dk.assistant.dkai.DkaiTheme.light]) से: एक बदले तो दूसरा भी (दोनों recreate पर वही पढ़ते हैं)
    card("डार्क / लाइट मोड", "DKAI होम, मेनू, सेटिंग और DK Computer का रंग") { box ->
        box.addView(lightModeSwitch { on -> com.dk.assistant.dkai.DkaiTheme.setLight(this, on); save(false); recreate() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (44 * dp).toInt()))
        hint(box, "बदलते ही यह स्क्रीन नए रंग में खुलती है; DKAI होम लौटते ही नए रंग में दिखेगा।")
    }
    // 28 दिसंबर 2026 (मालिक: "DKAI orb के अंदर ये सब ले आओ: Energy Core के रंग, गोले का आकार और रंग, Floating गोला, और गोले से
    // जुड़ी झलक व हलचल - इनके अलग खाने हटा दो, कोई सुविधा मत हटाओ"): एक ही खाना, अंदर हर हिस्से का अपना छोटा शीर्षक ([orbPart]).
    // होम के लिए एक ही साझा चुनाव (गोला या पात्र) - एक चुनो तो दूसरे से ✓ हटे ([repaintOrb] / [repaintChars])
    var repaintOrb: () -> Unit = {}
    var repaintChars: () -> Unit = {}
    card("DKAI का orb", "होम पर गोला, उसका आकार, Energy Core के रंग, साइज़-रंग, झलक, हलचल और तैरता ORB") { box ->
        repaintOrb = homeOrbPick(box) { repaintChars() }
        val orbs = com.dk.assistant.dkai.DkaiOrbs.ORBS
        val g = radios(box, orbs, com.dk.assistant.dkai.DkaiOrbs.get(this), 6600)
        g.setOnCheckedChangeListener { _, id ->
            orbs.getOrNull(id - 6600)?.let { com.dk.assistant.dkai.DkaiOrbs.set(this, it.first) }
            // 28 दिसंबर 2026: orb का आकार चुनना = होम पर गोला (पात्र से ✓ हटे)
            com.dk.assistant.dkai.HomeAvatars.chooseOrb(this); repaintOrb(); repaintChars()
        }
        hint(box, "पुराना DK orb चुना = उसका आकार \"ओर्ब और चेहरा\" वाले हिस्से से। orb सिर्फ़ यहीं से बदलता है — DKAI में orb पर टैप करने से कुछ नहीं खुलता। \"DK दोस्त 3D\" पहली बार इंटरनेट से ~${com.dk.assistant.mascot.MascotFiles.totalMb} उतारता है (APK में नहीं), तब तक यही orb।")
        // 7 दिसंबर 2026 (मालिक: "DKAI Particle-Based 3D Energy Core"): रंग के 5 तरीके - कण, लहरें, गोला, छल्ले, DK अक्षर, platform सब
        orbPart(box, "DK Energy Core के रंग", "एक रंग, दो रंग, सात रंग, इंद्रधनुष या अपना gradient")
        run {
            val E = com.dk.assistant.dkai.core.EnergyCore
            val g = radios(box, E.MODES, com.dk.assistant.dkai.core.EnergyPrefs.mode(this), 7300)
            g.setOnCheckedChangeListener { _, id ->
                E.MODES.getOrNull(id - 7300)?.let { com.dk.assistant.dkai.core.EnergyPrefs.setMode(this, it.first); toast(UiLang.s("Energy Core के रंग: ") + UiLang.s(it.second)) }
            }
            hint(box, "रंग नीचे \"ORB का साइज़ और रंग › मेरे रंग\" से आते हैं (एक रंग = पहला, दो रंग = पहले दो, gradient = सारे)। कोई रंग न चुना हो तो नीला-फ़िरोज़ी-बैंगनी। होम पर तुरंत बदलता है।")
        }
        // 23 नवंबर 2026 (मालिक): ORB / कैरेक्टर छोटा-बड़ा + ORB के अपने रंग (एक रंग, या 2 से 5 रंग मिलाकर)
        orbPart(box, "ORB का साइज़ और रंग", "ORB / कैरेक्टर छोटा-बड़ा करें, ORB को अपने रंग दें")
        run {
            orbLookCard(box)
        }
        orbPart(box, "झलक", "बदलाव यहीं तुरंत दिखता है")
        run {
            box.addView(OrbView(this).apply { previewStyle = Shapes.NEON; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (170 * dp).toInt()))
            row(box,
                Button(this).apply {
                    text = "मुख्य बटन"; isAllCaps = false; textSize = 13f; setTextColor(0xFFFFFFFF.toInt())
                    setBackgroundResource(R.drawable.btn_accent); isClickable = false
                },
                button("काँच का बटन") {}.apply { isClickable = false })
        }
        // 14 नवंबर 2026 (मालिक: "ग्लासी इफेक्ट वाला सब हटा दो, सभी जगह से"): काँच और चमक वाला कार्ड हटाया - हर स्क्रीन अब होम जैसी सपाट (PlainLook)
        orbPart(box, "एनिमेशन", "ओर्ब के छल्ले, पृष्ठभूमि की रोशनी और मेनू का खुलना")
        run {
            val g = radios(box, T.MOTIONS, T.look.motion, 6300)
            g.setOnCheckedChangeListener { _, id ->
                val v = T.MOTIONS.getOrNull(id - 6300)?.first ?: return@setOnCheckedChangeListener
                applyLook(T.look.copy(motion = v))
            }
            if (T.systemNoAnim) hint(box, "फ़ोन की सेटिंग में एनिमेशन बंद हैं — इसलिए DK अभी अपने-आप कम एनिमेशन में है।")
        }
        // नवंबर 2026 (मालिक): एक ही तैरता ORB (नीचे बीच में) - दिखे/छिपे + आकार. ORB पर दो उंगलियों से pinch भी
        orbPart(box, "तैरता ORB", "DK सुने या बोले तभी दिखे, चुप = छिप जाए — उंगली से कहीं भी खिसकाएँ")
        run {
            val on = SwitchCompat(this).apply {
                text = UiLang.s("ORB दिखाओ"); isChecked = Prefs.floatOrbOn(this@secUi); textSize = 14f
                setTextColor(0xFFFFFFFF.toInt()); setPadding((4 * dp).toInt(), (10 * dp).toInt(), 0, (6 * dp).toInt())
                setOnCheckedChangeListener { sw, v ->
                    Prefs.setFloatOrbOn(this@secUi, v)
                    if (v) OrbNotify.cancel(this@secUi)
                    DKAccessibilityService.instance?.refreshOrb()
                    // 26 दिसंबर 2026 (मालिक): "तैरने वाला विकल्प चालू करते ही पात्र चुनने की सूची खुले"
                    if (v && sw.isPressed) sw.post { pickFloatChar(sw) }
                }
            }
            box.addView(on, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            // 31 दिसंबर 2026 (मालिक): DK लाइव के दौरान ही चंदू (लैपटॉप के साथ) - बाकी समय नहीं
            box.addView(SwitchCompat(this).apply {
                text = UiLang.s("DK लाइव में चंदू (लैपटॉप के साथ)"); isChecked = Prefs.bool(this@secUi, FloatBuddy.LIVE_PREF, true); textSize = 14f
                setTextColor(0xFFFFFFFF.toInt()); setPadding((4 * dp).toInt(), (6 * dp).toInt(), 0, (6 * dp).toInt())
                setOnCheckedChangeListener { _, v ->
                    Prefs.edit(this@secUi) { putBoolean(FloatBuddy.LIVE_PREF, v) }
                    DKAccessibilityService.instance?.refreshOrb()
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val charBtn = Button(this).apply {
                isAllCaps = false; textSize = 13f
                fun label() { text = UiLang.s("तैरने वाला पात्र") + ": " + UiLang.s(FloatChar.label(Prefs.floatChar(this@secUi))) }
                label()
                setOnClickListener { v -> pickFloatChar(v) { label() } }
            }
            box.addView(charBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            // चंदू का आकार (ORB से अलग) - दो उँगलियों से pinch भी
            val blab = TextView(this).apply {
                textSize = 13f; setTextColor(0xB3FFFFFF.toInt()); setPadding((4 * dp).toInt(), (10 * dp).toInt(), 0, (4 * dp).toInt())
            }
            fun showB(v: Int) { blab.text = UiLang.s("DK चंदू का आकार") + ": $v dp" + (if (v == FloatChar.DEFAULT_DP) " (" + UiLang.s("शुरुआती") + ")" else "") }
            val bcur = Prefs.floatBuddyDp(this)
            showB(bcur); box.addView(blab)
            val bsb = SeekBar(this).apply {
                max = FloatChar.MAX_DP - FloatChar.MIN_DP; progress = bcur - FloatChar.MIN_DP
                minimumHeight = (48 * dp).toInt(); contentDescription = UiLang.s("DK चंदू का आकार")
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(b: SeekBar?, p: Int, fromUser: Boolean) {
                        val v = FloatChar.MIN_DP + p
                        showB(v)
                        if (fromUser) { Prefs.setFloatBuddyDp(this@secUi, v); DKAccessibilityService.instance?.refreshOrb() }
                    }
                    override fun onStartTrackingTouch(b: SeekBar?) {}
                    override fun onStopTrackingTouch(b: SeekBar?) {}
                })
            }
            box.addView(bsb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (48 * dp).toInt()))
            val lab = TextView(this).apply {
                textSize = 13f; setTextColor(0xB3FFFFFF.toInt()); setPadding((4 * dp).toInt(), (10 * dp).toInt(), 0, (4 * dp).toInt())
            }
            fun showSize(v: Int) { lab.text = UiLang.s("ORB का आकार") + ": $v dp" + (if (v == FloatOrbSize.DEFAULT_DP) " (" + UiLang.s("शुरुआती") + ")" else "") }
            val cur = Prefs.floatOrbDp(this)
            showSize(cur); box.addView(lab)
            val sb = SeekBar(this).apply {
                max = FloatOrbSize.MAX_DP - FloatOrbSize.MIN_DP; progress = cur - FloatOrbSize.MIN_DP
                minimumHeight = (48 * dp).toInt(); contentDescription = UiLang.s("ORB का आकार")
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(b: SeekBar?, p: Int, fromUser: Boolean) {
                        val v = FloatOrbSize.MIN_DP + p
                        showSize(v)
                        if (fromUser) { Prefs.setFloatOrbDp(this@secUi, v); DKAccessibilityService.instance?.refreshOrb() }
                    }
                    override fun onStartTrackingTouch(b: SeekBar?) {}
                    override fun onStopTrackingTouch(b: SeekBar?) {}
                })
            }
            box.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (48 * dp).toInt()))
            hint(box, "DK चंदू चुनें तो वह होम स्क्रीन पर घूमता, बैठता, सोता है — छूने पर हँसता है, खींचकर कहीं भी रखें। " +
                "पहली बार चुनने पर उसका 3D मॉडल (~${MascotFilesInfo.chanduMb}) एक बार उतरता है। स्क्रीन बंद या होम से बाहर = हरकत रुकी (बैटरी)।")
            hint(box, "DK ऐप खुला हो तब छोटा ORB नहीं दिखता। ऐप से बाहर जाते ही ORB छोटा होकर नीचे बीच में आता है और वहीं रहता है। " +
                "उस पर ✕ नहीं है — छिपाना हो तो यहाँ का स्विच बंद करें (DK का माइक, \"हे डीके\" और सेवा चलते रहते हैं)। " +
                "दो उंगलियों से फैलाएँ/सिकोड़ें तो आकार बदलता है।" +
                (if (DKAccessibilityService.instance == null) " (अभी DK की Accessibility सेवा बंद है — ORB तभी दिखेगा जब वह चालू हो।)" else ""))
        }
    }
    // 29 नवंबर 2026 (मालिक: "3D Core की ये सारी सेटिंग पूरे हटा दो, लोड बढ़ रहा है"): DK Core की अपनी सेटिंग अब नहीं -
    // Core ORB अब "ओर्ब और चेहरा › ओर्ब का आकार" की सूची में
    // 23 नवंबर 2026 (मालिक): "होम कैरेक्टर" - कोलाज के सारे आर्टवर्क छोटे प्रीव्यू के साथ (+ ऊपर वाला ORB). चुनाव सेव रहता है
    // (ऐप बंद होने के बाद भी). पहले वाला अवतार हटा; नए आर्टवर्क ऐप के अंदर हैं (डाउनलोड नहीं).
    card("होम कैरेक्टर", "होम के बीच में कौन दिखे — टैप करके चुनें, आकार छोटा-बड़ा करें") { box ->
        var prevRefresh: () -> Unit = {}
        repaintChars = homeCharacterGrid(box) { repaintOrb(); prevRefresh() }
        prevRefresh = homeCharSize(box)
        hint(box, "डिफ़ॉल्ट: पहला कैरेक्टर। चुना कैरेक्टर होम पर धीरे तैरता है, DK बोले तो हल्का उछलता है, छूने पर छलांग लगाता है।")
    }
    // 23 नवंबर 2026 (मालिक): पुराना थीम-चुनाव, थीम गैलरी और मुख्य रंग वाले कार्ड पूरी तरह हटे - रंग अब Settings → Theme से
    fun slider(box: LinearLayout, title: String, value: Int, set: (Int) -> com.dk.assistant.ui.NeonTheme.Look) {
        val lab = TextView(this).apply {
            textSize = 13f; setTextColor(0xB3FFFFFF.toInt()); setPadding((4 * dp).toInt(), (10 * dp).toInt(), 0, (4 * dp).toInt())
        }
        fun show(v: Int) { lab.text = UiLang.s(title) + ": $v%" }
        show(value); box.addView(lab)
        val sb = SeekBar(this).apply {
            max = 100; progress = value; minimumHeight = (48 * dp).toInt()
            contentDescription = UiLang.s(title)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: SeekBar?, p: Int, fromUser: Boolean) { show(p) }
                override fun onStartTrackingTouch(b: SeekBar?) {}
                override fun onStopTrackingTouch(b: SeekBar?) { applyLook(set(progress)) }
            })
        }
        box.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (48 * dp).toInt()))
    }
    // v4.x: जवाब आने से पहले बुलबुले में चलने वाला "लिख रही है" एनीमेशन
    card("टाइपिंग एनीमेशन", "जवाब आने से पहले चैट के बुलबुले में क्या चले — जो पसंद हो चुनें") { box ->
        val cur = Prefs.typingStyle(this)
        val prev = DKWorkingIndicator(this).apply { bare = true; state = WorkState.THINKING; typingPreview = cur }
        box.addView(prev, LinearLayout.LayoutParams((56 * dp).toInt(), (56 * dp).toInt()).apply { gravity = Gravity.CENTER_HORIZONTAL })
        val g = radios(box, TypingStyles.ALL, cur, 6400)
        g.setOnCheckedChangeListener { _, id ->
            val v = TypingStyles.ALL.getOrNull(id - 6400)?.first ?: return@setOnCheckedChangeListener
            Prefs.edit(this) { putString("typing_style", v) }
            prev.typingPreview = v
        }
        hint(box, "यही एनीमेशन \"सोच रहा हूँ…\" वाले बुलबुले और ऊपर के THINKING पर भी चलता है — जवाब आना शुरू होते ही रुक जाता है। \"बंद\" चुनें या ऊपर \"कम एनिमेशन\" करें तो वहाँ भी कुछ नहीं हिलता।")
        // 14 नवंबर 2026 (मालिक): DK कंप्यूटर + कोडिंग एजेंट का अलग चुनाव (डिफ़ॉल्ट छोटा कंप्यूटर)
        hint(box, "DK कंप्यूटर और कोडिंग एजेंट में (\"काम Running…\" वाला बुलबुला):")
        val curA = Prefs.typingStyleAgent(this)
        val prevA = DKWorkingIndicator(this).apply { bare = true; agent = true; state = WorkState.WORKING; typingPreview = curA }
        box.addView(prevA, LinearLayout.LayoutParams((56 * dp).toInt(), (56 * dp).toInt()).apply { gravity = Gravity.CENTER_HORIZONTAL })
        val ga = radios(box, TypingStyles.ALL, curA, 6500)
        ga.setOnCheckedChangeListener { _, id ->
            val v = TypingStyles.ALL.getOrNull(id - 6500)?.first ?: return@setOnCheckedChangeListener
            Prefs.edit(this) { putString("typing_style_agent", v) }
            prevA.typingPreview = v
        }
        hint(box, "हर जगह एक जैसा चाहिए तो ऊपर वाली सूची में भी \"छोटा कंप्यूटर\" चुन लें — तब चैट में भी वही दिखेगा।")
    }
    card("दिखावट पहले जैसी करें", "सिर्फ़ रंग-रूप शुरुआती जैसा — बातचीत, यादें, key और आवाज़ की सेटिंग नहीं मिटतीं") { box ->
        row(box, button("दिखावट रीसेट करें") {
            UiDialog(this, Glass.DIALOG)
                .setTitle("दिखावट पहले जैसी करें?")
                .setMessage("एनिमेशन और बाक़ी दिखावट शुरुआती हो जाएगी। आपका कोई डेटा नहीं मिटेगा।")
                .setPositiveButton("हाँ, रीसेट करें") { _, _ ->
                    T.resetAppearance(this)
                    toast("दिखावट शुरुआती जैसी हो गई")
                    recreate()
                }
                .setNegativeButton("नहीं", null)
                .show()
        })
    }
}

// ------------------------------------------------------------ orb + chehra
internal fun SettingsActivity.secOrb() {
    val styles = Shapes.STYLES
    lateinit var preview: OrbView
    // 29 नवंबर 2026 (मालिक): होम पर DK Core (3D कण) चल रहा = इस सूची में भी वही चुना दिखे
    var chosen = if (com.dk.assistant.dkai.DkaiOrbs.get(this) == com.dk.assistant.dkai.DkaiOrbs.CORE) CoreOrbs.DK else Prefs.orbStyle(this)
    card("झलक", "ओर्ब पर टैप = चेहरा बनने वाला एनीमेशन") { box ->
        preview = OrbView(this).apply {
            previewStyle = chosen
            setOnClickListener { playFace(this, chosen) }
        }
        box.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (260 * dp).toInt()))
    }
    card("ओर्ब का आकार", "सब छोटे-छोटे 3D डॉट से बने हैं — जो पसंद हो चुनें। \"Core\" और \"हालत के साथ\" वाले ORB सुनते, सोचते, बोलते और रुके हुए समय अलग चाल और रंग लेते हैं (झलक में चारों बारी-बारी दिखते हैं)") { box ->
        val g = radios(box, styles, chosen, 2400)
        g.setOnCheckedChangeListener { _, id ->
            chosen = styles.getOrNull(id - 2400)?.first ?: "earth"
            Prefs.edit(this) { putString("orb_style", chosen) }
            // 29 नवंबर 2026 (मालिक: "Core वाले ORB इसी सूची में - चुनो तो होम पर वही"): DK Core = होम पर हल्का GPU वाला DK Core;
            // बाकी कोई भी = होम पर यही डॉट ORB (पुराना DK orb वाला रास्ता). कैरेक्टर की जगह ORB दिखे
            com.dk.assistant.dkai.DkaiOrbs.set(this, if (chosen == CoreOrbs.DK) com.dk.assistant.dkai.DkaiOrbs.CORE else com.dk.assistant.dkai.DkaiOrbs.CLASSIC)
            com.dk.assistant.dkai.HomeAvatars.chooseOrb(this)
            preview.previewStyle = chosen
        }
        hint(box, "यहाँ चुनते ही होम पर वही ORB दिखता है। सबसे ऊपर के 7 \"Core\" ORB DK Core जैसे हैं — हज़ारों छोटे चमकते कण, nucleus और छल्ले, और हल्के (फ़ोन पर बोझ नहीं)।")
    }
    card("किनारों की चमक", "DK सुन या बोल रहा हो तो स्क्रीन के किनारे चमकें") { box -> edgeGlowCard(box) }
    card("DK का चेहरा", "\"अपना चेहरा दिखाओ\" बोलने पर डॉट निकलकर चेहरा बनता है — आवाज़ महिला हो तो महिला चेहरा, पुरुष हो तो पुरुष") { box ->
        row(box,
            button("चेहरा दिखाओ") { playFace(preview, chosen) },
            button("बड़ी स्क्रीन पर") {
                startActivity(android.content.Intent(this, VoiceActivity::class.java).putExtra("face", true))
            })
        hint(box, "अभी की आवाज़: " + (if (Prefs.voiceGender(this) == "male") "पुरुष" else "महिला") + " — बदलने के लिए सेटिंग्स → आवाज़")
    }
}


// 15 नवंबर 2026 (मालिक: "Wallpaper section पूरी तरह हटाओ"): वॉलपेपर का कार्ड, चित्र, गैलरी-picker और download - सब हटा.
// पीछे सिर्फ़ थीम का सादा रंग. पुराना सेव "ui_wallpaper" मान चुपचाप अनदेखा (NeonTheme.LEGACY_WALL).

/**
 * 27 नवंबर 2026: Profile और दिखावट - दोनों जगह का एक ही "लाइट मोड" टॉगल (वही रूप, वही state). चालू = लाइट, बंद = डार्क.
 * बदलते ही पूरे ऐप में ([com.dk.assistant.dkai.DkaiTheme.setLight] - सेव भी), फिर यह स्क्रीन नए रंग में.
 */
internal fun SettingsActivity.lightModeSwitch(change: (Boolean) -> Unit): SwitchCompat = SwitchCompat(this).apply {
    text = SettingsThemeMode.SWITCH; textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.sub)
    isChecked = com.dk.assistant.dkai.DkaiTheme.light
    setOnCheckedChangeListener { _, on -> if (on != com.dk.assistant.dkai.DkaiTheme.light) change(on) }
}

/** 14 नवंबर 2026: सेटिंग का डार्क / लाइट मोड (pure, JUnit) */
object SettingsThemeMode {
    const val TITLE = "डार्क / लाइट मोड"
    /** 27 नवंबर 2026: Profile और दिखावट के टॉगल का नाम (English में "Light mode (off = dark)") */
    const val SWITCH = "लाइट मोड (बंद = डार्क)"
    val ITEMS = listOf("dark" to "डार्क (गहरा)", "light" to "लाइट (उजला)")
    fun current(light: Boolean) = if (light) "light" else "dark"
    fun isLight(key: String) = key == "light"
}

/**
 * 23 नवंबर 2026 (मालिक): "होम कैरेक्टर" की जाली - हर टाइल पर आर्टवर्क का छोटा प्रीव्यू (असली पिक्सल, फ़िल्टर चालू) + नाम.
 * चुना टाइल accent से भरा (साझा कार्ड, selectable). 27 दिसंबर 2026: पहली टाइल = पहला नया कैरेक्टर (डिफ़ॉल्ट). टैप = तुरंत सेव.
 */
internal fun SettingsActivity.homeCharacterGrid(box: LinearLayout, onPick: () -> Unit = {}): () -> Unit {
    val H = com.dk.assistant.dkai.HomeAvatars
    // 27 दिसंबर 2026 (मालिक: "होम कैरेक्टर के सभी पुराने विकल्प हटाओ, साथ दी गई 10 तस्वीरें ही नए कैरेक्टर"): सिर्फ़ 10 नए
    // कैरेक्टर (ORB / Energy Core / AI महिला-पुरुष / पुराने आर्टवर्क यहाँ से हटे - "DKAI का orb" वाली अपनी सेटिंग वैसी ही)
    val items = H.list(this)
    fun current(): String = H.choice(this)
    val cols = if (com.dk.assistant.UiFitRules.isTablet(resources.configuration.smallestScreenWidthDp)) 4 else 3
    val tiles = ArrayList<Pair<String, LinearLayout>>()
    fun paint(cur: String) { for ((k, v) in tiles) v.isSelected = k == cur }
    var row: LinearLayout? = null
    items.forEachIndexed { i, a ->
        if (i % cols == 0) {
            row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * dp).toInt() })
        }
        val key = H.prefFor(a.id)
        val name = a.name
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            // 27 दिसंबर 2026 (मालिक: "चुने पर नीली परत नहीं - धँसा डिब्बा + ✓"): कार्ड एक जैसा, ऊपर-दाएँ कोने में धँसा खाना
            background = com.dk.assistant.ui.Clay.card(this@homeCharacterGrid)
            val m = (8 * dp).toInt()
            foreground = android.graphics.drawable.InsetDrawable(com.dk.assistant.ui.Clay.tick(this@homeCharacterGrid), m)
            foregroundGravity = Gravity.TOP or Gravity.END
            val p = (6 * dp).toInt(); setPadding(p, p, p, p)
            isClickable = true; isFocusable = true
            contentDescription = UiLang.s("होम कैरेक्टर: ") + name
        }
        val pic = android.widget.ImageView(this).apply {
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            val bmp = a.let { H.thumb(this@homeCharacterGrid, it) }
            if (bmp != null) setImageDrawable(android.graphics.drawable.BitmapDrawable(resources, bmp).apply { isFilterBitmap = true })
            else setImageResource(R.drawable.ic_dk)
            if (bmp == null) { val ip = (14 * dp).toInt(); setPadding(ip, ip, ip, ip) }
        }
        tile.addView(pic, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (96 * dp).toInt()).apply { val m = (2 * dp).toInt(); setMargins(m, m, m, 0) })
        tile.addView(TextView(this).apply {
            text = UiLang.s(name); textSize = 11f; gravity = Gravity.CENTER; maxLines = 2
            setTextColor(com.dk.assistant.ui.ClayTheme.t.text); setPadding(0, (4 * dp).toInt(), 0, 0)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        tile.setOnClickListener {
            H.chooseAvatar(this, a.id)
            paint(key)
            onPick()                                  // 28 दिसंबर 2026: "पात्र चुनने पर गोले से निशान हटे"
            toast(UiLang.s("होम कैरेक्टर: ") + name)
        }
        tiles.add(key to tile)
        row?.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            val m = (4 * dp).toInt(); leftMargin = m; rightMargin = m
        })
    }
    // आख़िरी पंक्ति अधूरी हो तो खाली जगह (टाइलें बराबर चौड़ी रहें)
    val left = (cols - items.size % cols) % cols
    repeat(left) { row?.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { val m = (4 * dp).toInt(); leftMargin = m; rightMargin = m }) }
    paint(current())
    // कम असर वाला मोड (कमज़ोर फ़ोन / बैटरी): लहर बंद, कम कण, धीमा frame - तस्वीर वही
    switch(box, "AI कैरेक्टर: कम असर (कमज़ोर फ़ोन / बैटरी बचाने के लिए)", com.dk.assistant.dkai.SpiritFx.reducedPref(this)).apply {
        setOnCheckedChangeListener { _, on -> com.dk.assistant.dkai.SpiritFx.setReduced(this@homeCharacterGrid, on) }
    }
    return { paint(current()) }                    // गोला चुना = कोई टाइल ✓ नहीं ([H.choice] = ORB)
}

/** 28 दिसंबर 2026: "DKAI का orb" खाने के अंदर हर हिस्से का छोटा शीर्षक (पहले यही अलग-अलग खाने थे) */
internal fun SettingsActivity.orbPart(box: LinearLayout, title: String, sub: String) {
    box.addView(View(this).apply { setBackgroundColor(com.dk.assistant.ui.ClayTheme.t.sub and 0x33FFFFFF) },
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (1 * dp).toInt().coerceAtLeast(1)).apply { topMargin = (16 * dp).toInt() })
    box.addView(TextView(this).apply {
        text = UiLang.s(title); textSize = 15f; setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(com.dk.assistant.ui.ClayTheme.t.text); setPadding((4 * dp).toInt(), (10 * dp).toInt(), 0, 0)
    })
    box.addView(TextView(this).apply {
        text = UiLang.s(sub); textSize = 12f; setTextColor(com.dk.assistant.ui.ClayTheme.t.gray)
        setPadding((4 * dp).toInt(), (2 * dp).toInt(), 0, (4 * dp).toInt())
    })
}

/**
 * 28 दिसंबर 2026 (मालिक: "मुख्य पन्ने के लिए एक ही साझा चुनाव: गोला या पात्र. गोला चुनने पर पात्र से सही का निशान हटे"):
 * "होम पर यही गोला" वाला चुनने लायक डिब्बा - वही धँसा ✓ ([com.dk.assistant.ui.Clay.tick]) जो कैरेक्टर टाइल पर. लौटाता है: ✓ दोबारा रंगो.
 */
internal fun SettingsActivity.homeOrbPick(box: LinearLayout, onPick: () -> Unit): () -> Unit {
    val H = com.dk.assistant.dkai.HomeAvatars
    val tile = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = com.dk.assistant.ui.Clay.card(this@homeOrbPick)
        val m = (8 * dp).toInt()
        foreground = android.graphics.drawable.InsetDrawable(com.dk.assistant.ui.Clay.tick(this@homeOrbPick), m)
        foregroundGravity = Gravity.TOP or Gravity.END
        val p = (10 * dp).toInt(); setPadding(p, p, (40 * dp).toInt(), p)
        isClickable = true; isFocusable = true
        contentDescription = UiLang.s("होम पर गोला (orb) दिखाओ")
    }
    tile.addView(android.widget.ImageView(this).apply {
        setImageResource(R.drawable.ic_dk); scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, LinearLayout.LayoutParams((44 * dp).toInt(), (44 * dp).toInt()))
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding((10 * dp).toInt(), 0, 0, 0) }
    col.addView(TextView(this).apply {
        text = UiLang.s("होम पर गोला (orb)"); textSize = 15f; setTypeface(typeface, android.graphics.Typeface.BOLD)
        setTextColor(com.dk.assistant.ui.ClayTheme.t.text)
    })
    col.addView(TextView(this).apply {
        text = UiLang.s("चुनें तो होम के बीच में कैरेक्टर की जगह नीचे चुना orb दिखे"); textSize = 12f
        setTextColor(com.dk.assistant.ui.ClayTheme.t.gray)
    })
    tile.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    fun paint() { tile.isSelected = H.orbChosen(this) }
    tile.setOnClickListener {
        H.chooseOrb(this); paint(); onPick()
        toast(UiLang.s("होम पर: गोला (orb)"))
    }
    box.addView(tile, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = (6 * dp).toInt(); bottomMargin = (6 * dp).toInt()
    })
    paint()
    return { paint() }
}

/**
 * 28 दिसंबर 2026 (मालिक: "Home character में आकार छोटा-बड़ा करने की पट्टी और झलक जोड़ो. पात्र का सिर या शरीर न कटे"):
 * वही [com.dk.assistant.dkai.HomeCharacterView] (वही तस्वीर, वही हलचल) झलक में + आकार की पट्टी (60%..140%).
 * पैमाना [com.dk.assistant.dkai.HomeCharacterView.sizedScale] - जगह से बड़ा कभी नहीं.
 */
internal fun SettingsActivity.homeCharSize(box: LinearLayout): () -> Unit {
    val H = com.dk.assistant.dkai.HomeAvatars
    val prev = com.dk.assistant.dkai.HomeCharacterView(this).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        sizePct = H.charSize(this@homeCharSize)
    }
    fun show() {
        val id = H.chosenId(this) ?: H.DEFAULT_ID          // गोला चुना हो तब भी झलक में पहला कैरेक्टर
        H.byId(this, id)?.let { prev.show(it) }
    }
    label(box, UiLang.s("झलक"))
    box.addView(prev, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (240 * dp).toInt()))
    val lab = TextView(this).apply {
        textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.sub); setPadding((4 * dp).toInt(), (10 * dp).toInt(), 0, (4 * dp).toInt())
    }
    fun showLab(v: Int) { lab.text = UiLang.s("कैरेक्टर का आकार") + ": $v%" + (if (v == H.CHAR_DEF) " (" + UiLang.s("शुरुआती") + ")" else "") }
    val cur = H.charSize(this)
    showLab(cur); box.addView(lab)
    val sb = SeekBar(this).apply {
        max = H.CHAR_MAX - H.CHAR_MIN; progress = cur - H.CHAR_MIN
        minimumHeight = (48 * dp).toInt(); contentDescription = UiLang.s("कैरेक्टर का आकार")
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(b: SeekBar?, p: Int, fromUser: Boolean) {
                val v = H.CHAR_MIN + p
                showLab(v); prev.sizePct = v
                if (fromUser) H.setCharSize(this@homeCharSize, v)
            }
            override fun onStartTrackingTouch(b: SeekBar?) {}
            override fun onStopTrackingTouch(b: SeekBar?) {}
        })
    }
    box.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (48 * dp).toInt()))
    hint(box, "बड़ा करने पर भी पूरा कैरेक्टर दिखता है — सिर या पैर नहीं कटते; जगह खत्म होने पर (या असली तस्वीर के 2 गुने पर) और बड़ा नहीं होता।")
    show()
    prev.setOnClickListener { prev.hop() }
    return { show() }                               // नया कैरेक्टर चुना = झलक में वही
}

/**
 * 23 नवंबर 2026 (मालिक): "ORB का साइज़ और रंग" - ऊपर चलती झलक, साइज़ की पट्टी (60%..140%), चुने रंग (1 से 5),
 * तैयार रंग (टैप = जोड़ें), तैयार मेल (एक टैप), अपना कोई भी रंग (रंग / गहराई / चमक), और "पहले जैसे रंग".
 * हर बदलाव तुरंत सेव - होम पर लौटते ही वही दिखे.
 */
internal fun SettingsActivity.orbLookCard(box: LinearLayout) {
    val L = com.dk.assistant.dkai.OrbLook
    val px = { v: Float -> (v * dp).toInt() }
    // झलक: चलता ORB (रंग हर फ़्रेम सेव से पढ़ता है) + DK वेव ऑर्ब आर्टवर्क अपने रंगों में
    val stage = android.widget.FrameLayout(this)
    val live = com.dk.assistant.dkai.FluidOrbView(this).apply { style = { com.dk.assistant.dkai.DkaiOrbs.get(this@orbLookCard) } }
    val art = android.widget.ImageView(this).apply {
        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    // 27 दिसंबर 2026: पुराना "DK वेव ऑर्ब" आर्टवर्क हटा (मालिक: होम के पुराने कैरेक्टर हटाओ) - ऑर्ब वाला आर्टवर्क न हो तो सिर्फ़ चलता ORB
    val wave = com.dk.assistant.dkai.HomeAvatars.BUNDLED.firstOrNull { it.orb }
    val raw = wave?.let { com.dk.assistant.dkai.HomeAvatars.thumb(this, it) }
    fun paintArt() {
        val b = raw ?: return
        art.setImageDrawable(android.graphics.drawable.BitmapDrawable(resources, L.recolor(b, L.colors(this))).apply { isFilterBitmap = true })
    }
    val pics = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    stage.addView(live, android.widget.FrameLayout.LayoutParams(px(130f), px(130f), Gravity.CENTER))
    pics.addView(stage, LinearLayout.LayoutParams(0, px(190f), 1f))
    if (raw != null) pics.addView(art, LinearLayout.LayoutParams(0, px(150f), 1f))
    box.addView(pics, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(190f)))
    fun sizePreview(v: Int) { live.layoutParams = (live.layoutParams as android.widget.FrameLayout.LayoutParams).apply { width = px(130f * L.factor(v)); height = width } }

    // ---- साइज़
    val sizeLab = TextView(this).apply { textSize = 14f; setTextColor(com.dk.assistant.ui.ClayTheme.t.text); setPadding(px(4f), px(10f), 0, 0) }
    fun showSize(v: Int) { sizeLab.text = UiLang.s("साइज़") + ": $v%" + if (v == L.DEF_SIZE) UiLang.s(" (पहले जैसा)") else "" }
    val cur = L.size(this)
    showSize(cur); sizePreview(cur); box.addView(sizeLab)
    val bar = SeekBar(this).apply {
        max = L.MAX_SIZE - L.MIN_SIZE; progress = cur - L.MIN_SIZE; contentDescription = UiLang.s("ORB और कैरेक्टर का साइज़")
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(b: SeekBar?, p: Int, fromUser: Boolean) { val v = L.MIN_SIZE + p; showSize(v); sizePreview(v) }
            override fun onStartTrackingTouch(b: SeekBar?) {}
            override fun onStopTrackingTouch(b: SeekBar?) { L.setSize(this@orbLookCard, L.MIN_SIZE + progress) }
        })
    }
    box.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(48f)))
    row(box,
        button("छोटा") { val v = L.clampSize(L.size(this) - 10); L.setSize(this, v); bar.progress = v - L.MIN_SIZE },
        button("100%") { L.setSize(this, L.DEF_SIZE); bar.progress = L.DEF_SIZE - L.MIN_SIZE },
        button("बड़ा") { val v = L.clampSize(L.size(this) + 10); L.setSize(this, v); bar.progress = v - L.MIN_SIZE })

    // ---- चुने रंग
    label(box, "मेरे रंग (1 से 5 तक — एक रंग या कई रंग मिलाकर)")
    val chosen = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    box.addView(chosen, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(48f)))
    lateinit var refresh: () -> Unit
    fun dot(col: Int, size: Float, ring: Boolean) = View(this).apply {
        background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(col)
            setStroke(px(if (ring) 2f else 1f), if (ring) com.dk.assistant.ui.ClayTheme.t.text else 0x40FFFFFF)
        }
        layoutParams = LinearLayout.LayoutParams(px(size), px(size)).apply { val m = px(4f); setMargins(m, m, m, m) }
    }
    fun set(cols: List<Int>) {
        if (cols.isEmpty()) L.clearColors(this) else L.setColors(this, cols.take(L.MAX_COLORS))
        refresh()
    }
    refresh = {
        chosen.removeAllViews()
        val cols = L.colors(this)
        if (cols.isEmpty()) chosen.addView(TextView(this).apply {
            text = UiLang.s("अभी: ORB के अपने रंग (थीम वाले)"); textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.gray)
        })
        cols.forEachIndexed { i, col ->
            chosen.addView(dot(col, 36f, true).apply {
                contentDescription = UiLang.s("रंग ") + (i + 1) + UiLang.s(" — टैप करके हटाएँ")
                setOnClickListener { set(L.colors(this@orbLookCard).toMutableList().also { it.removeAt(i) }); toast("रंग हटाया") }
            })
        }
        paintArt()
    }
    refresh()
    hint(box, "किसी रंग पर टैप = वह रंग हटे। नीचे से रंग टैप करें = जुड़ जाए (ज़्यादा से ज़्यादा 5)।")

    // ---- तैयार रंग (टैप = जोड़ें)
    val cols = 6
    L.SWATCHES.chunked(cols).forEach { line ->
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        line.forEach { col ->
            r.addView(dot(col, 34f, false).apply {
                contentDescription = UiLang.s("रंग जोड़ें")
                setOnClickListener { addOrbColor(col, ::set) }
            })
        }
        box.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    row(box,
        button("अपना रंग बनाएँ") { customColor { addOrbColor(it, ::set) } },
        button("पहले जैसे रंग") { set(emptyList()); toast("ORB के अपने रंग वापस") })

    // ---- तैयार मेल
    label(box, "तैयार मेल (एक टैप)")
    L.PRESETS.chunked(2).forEach { pair ->
        row(box, *pair.map { (name, list) ->
            // उसी मेल की पट्टी + नाम (टैप = यही रंग)
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = com.dk.assistant.ui.Clay.chip(this@orbLookCard, 20f, 4f)
                isClickable = true; isFocusable = true; contentDescription = UiLang.s("रंग का मेल: ") + UiLang.s(name)
                setPadding(0, px(7f), 0, px(3f))
                addView(View(this@orbLookCard).apply {
                    background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                        if (list.size == 1) intArrayOf(list[0], list[0]) else list.toIntArray()).apply { cornerRadius = 4 * dp }
                }, LinearLayout.LayoutParams(px(64f), px(6f)))
                addView(TextView(this@orbLookCard).apply {
                    text = UiLang.s(name); textSize = 13f; gravity = Gravity.CENTER
                    setTextColor(com.dk.assistant.ui.ClayTheme.t.text); setPadding(0, px(3f), 0, 0)
                })
                setOnClickListener { set(list); toast(UiLang.s("रंग: ") + UiLang.s(name)) }
            }
        }.toTypedArray())
    }
    hint(box, "रंग चलते ORB, ऑर्ब वाले आर्टवर्क और पीछे की रोशनी / वेव पर लगते हैं; कैरेक्टर (लड़की) की तस्वीर हमेशा असली रंग में रहती है। " +
        "साइज़ 100% = कैरेक्टर पूरा दिखे; 100% से बड़ा करने पर फ़ोन में आर्टवर्क के किनारे स्क्रीन से बाहर जा सकते हैं।")
}

private fun SettingsActivity.addOrbColor(col: Int, set: (List<Int>) -> Unit) {
    val L = com.dk.assistant.dkai.OrbLook
    val now = L.colors(this)
    if (now.size >= L.MAX_COLORS) { toast("ज़्यादा से ज़्यादा 5 रंग — पहले कोई रंग हटाएँ"); return }
    set(now + col)
}

/** अपना कोई भी रंग: रंग (hue) / गहराई / चमक की तीन पट्टियाँ + झलक */
private fun SettingsActivity.customColor(done: (Int) -> Unit) {
    val hsv = floatArrayOf(200f, 0.85f, 1f)
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = (18 * dp).toInt(); setPadding(p, p, p, 0) }
    val sw = View(this)
    fun paint() { sw.background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 14 * dp; setColor(android.graphics.Color.HSVToColor(hsv)) } }
    paint()
    box.addView(sw, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (56 * dp).toInt()))
    fun bar(title: String, max: Int, start: Int, on: (Int) -> Unit) {
        box.addView(TextView(this).apply { text = UiLang.s(title); textSize = 13f; setPadding(0, (10 * dp).toInt(), 0, 0) })
        box.addView(SeekBar(this).apply {
            this.max = max; progress = start; contentDescription = UiLang.s(title)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: SeekBar?, p: Int, fromUser: Boolean) { on(p); paint() }
                override fun onStartTrackingTouch(b: SeekBar?) {}
                override fun onStopTrackingTouch(b: SeekBar?) {}
            })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (44 * dp).toInt()))
    }
    bar("रंग", 360, 200) { hsv[0] = it.toFloat() }
    bar("गहराई", 100, 85) { hsv[1] = it / 100f }
    bar("चमक", 100, 100) { hsv[2] = it / 100f }
    android.app.AlertDialog.Builder(this).setTitle(UiLang.s("अपना रंग")).setView(box)
        .setPositiveButton(UiLang.s("जोड़ें")) { _, _ -> done(android.graphics.Color.HSVToColor(hsv)) }
        .setNegativeButton(UiLang.s("रद्द करें"), null).show()
}



/**
 * 7 दिसंबर 2026 (मालिक): वही पुराना "किनारों की चमक" कार्ड - अब 7 रंगों की चलती लकीर (Start Point आगे, End Point पीछे),
 * Notification Glow, चाल, तेज़ी और रंग-तरीका. कोई अलग पन्ना नहीं. हर बदलाव तुरंत सेव ([com.dk.assistant.fx.EdgeGlowView] ~1.5 s में ले लेता है).
 */
internal fun SettingsActivity.edgeGlowCard(box: LinearLayout) {
    Prefs.migrateEdgeGlowV2(this)
    val R0 = com.dk.assistant.fx.EdgeGlowRules
    switch(box, "Edge Glow — 7 रंगों की चलती चमक, स्क्रीन के चारों किनारों और कोनों पर घड़ी की दिशा में", Prefs.edgeGlow(this))
        .setOnCheckedChangeListener { _, on -> Prefs.edit(this) { putBoolean("edge_glow", on) }; DKState.refresh() }
    switch(box, "Notification Glow — नया notification या आती कॉल आए तो पूरे किनारे पर एक झलक", Prefs.edgeGlowNotif(this))
        .setOnCheckedChangeListener { _, on -> Prefs.edit(this) { putBoolean(Prefs.EDGE_GLOW_NOTIF, on) } }
    if (!DKNotifListener.enabled(this)) {
        hint(box, "Notification Glow के लिए DK को \"Notification access\" चाहिए (कॉल की झलक फ़ोन की इजाज़त से भी चलती है)।")
        row(box, button("Notification access खोलें") { DKNotifListener.openSettings(this) })
    }
    fun bar(title: String, min: Int, max: Int, value: Int, fmt: (Int) -> String, save: (Int) -> Unit) {
        val lab = android.widget.TextView(this).apply {
            textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.sub)
            setPadding((4 * dp).toInt(), (10 * dp).toInt(), 0, (2 * dp).toInt())
        }
        fun show(v: Int) { lab.text = UiLang.s(title) + ": " + fmt(v) }
        show(value); box.addView(lab)
        box.addView(SeekBar(this).apply {
            this.max = max - min; progress = (value - min).coerceIn(0, max - min); minimumHeight = (44 * dp).toInt()
            contentDescription = UiLang.s(title)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: SeekBar?, p: Int, fromUser: Boolean) { show(p + min) }
                override fun onStartTrackingTouch(b: SeekBar?) {}
                override fun onStopTrackingTouch(b: SeekBar?) { save(progress + min) }
            })
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    bar("चमक की चाल", R0.SPEED_MIN, R0.SPEED_MAX, Prefs.edgeGlowSpeed(this), { String.format(java.util.Locale.US, "%.1fx", it / 100f) }) {
        v -> Prefs.edit(this) { putInt(Prefs.EDGE_GLOW_SPEED, v) } }
    bar("चमक की तेज़ी", R0.INTENSITY_MIN, R0.INTENSITY_MAX, Prefs.edgeGlowIntensity(this), { "$it%" }) {
        v -> Prefs.edit(this) { putInt(Prefs.EDGE_GLOW_INTENSITY, v) } }
    label(box, "रंग-तरीका")
    val g = radios(box, R0.STYLES, Prefs.edgeGlowStyle(this), 2480)
    g.setOnCheckedChangeListener { _, id ->
        val v = R0.STYLES.getOrNull(id - 2480)?.first ?: R0.STYLE_RAINBOW
        Prefs.edit(this) { putString(Prefs.EDGE_GLOW_STYLE, v) }
    }
    row(box, button("झलक देखें (notification जैसी)") {
        com.dk.assistant.fx.EdgeGlowPulse.notification(this)
        if (DKAccessibilityService.instance == null) android.widget.Toast.makeText(this, UiLang.s("चमक के लिए DK की Accessibility सेवा चालू होनी चाहिए"), android.widget.Toast.LENGTH_SHORT).show()
    })
    hint(box, "DK बंद = कोई चमक नहीं। तैयार = धीमी हल्की चमक, सुन रहा = नीली/सियान, सोच रहा = इंद्रधनुष, बोल रहा = आवाज़ के साथ, काम कर रहा = लगातार इंद्रधनुष, गड़बड़ = छोटी लाल झलक। चमक छूने पर कुछ नहीं करती — नीचे का ऐप वैसे ही चलता है। फ़ोन में animation बंद हों तो चमक स्थिर रहती है; बैटरी सेवर में हल्की।")
}

/** 26 दिसंबर 2026: Settings के संदेश के लिए चंदू कितने MB (पहली बार) */
internal object MascotFilesInfo {
    val chanduMb: String get() = String.format(java.util.Locale.US, "%.0f MB",
        com.dk.assistant.mascot.MascotFiles.CHANDU_ASSETS.sumOf { it.bytes } / 1_048_576.0)
}

/** 26 दिसंबर 2026 (मालिक): तैरने वाला पात्र चुनने की सूची - ORB / DK चंदू (3D). चंदू की फ़ाइलें न हों तो उतारो */
internal fun SettingsActivity.pickFloatChar(anchor: View, after: () -> Unit = {}) {
    val ids = FloatChar.ALL
    com.dk.assistant.ui.PickBox.show(anchor, {
        val cur = Prefs.floatChar(this)
        listOf(com.dk.assistant.ui.PickBox.Item(UiLang.s("तैरने वाला पात्र चुनें"), header = true)) +
            ids.map { id ->
                val sub = when (id) {
                    FloatChar.CHANDU -> UiLang.s("होम स्क्रीन पर चलता-फिरता 3D पात्र") +
                        (if (com.dk.assistant.mascot.MascotNative.ready(this, com.dk.assistant.mascot.MascotFiles.CHANDU)) "" else " • " + UiLang.s("पहली बार ~${MascotFilesInfo.chanduMb} उतरेगा"))
                    else -> UiLang.s("DK सुने या बोले तभी दिखे")
                }
                com.dk.assistant.ui.PickBox.Item(UiLang.s(FloatChar.label(id)), sub, id == cur)
            }
    }) { i ->
        val id = ids.getOrNull(i - 1) ?: return@show
        Prefs.setFloatChar(this, id)
        if (!Prefs.floatOrbOn(this)) Prefs.setFloatOrbOn(this, true)
        if (id == FloatChar.CHANDU && !com.dk.assistant.mascot.MascotNative.ready(this, com.dk.assistant.mascot.MascotFiles.CHANDU)) {
            toast("DK चंदू का 3D मॉडल उतर रहा है (~${MascotFilesInfo.chanduMb}) — तैयार होते ही होम स्क्रीन पर आएगा")
            com.dk.assistant.mascot.MascotNative.fetch(this, com.dk.assistant.mascot.MascotFiles.CHANDU) { ok ->
                if (!ok) toast("DK चंदू नहीं उतरा: " + com.dk.assistant.mascot.MascotNative.why.take(80))
                DKAccessibilityService.instance?.refreshOrb()
            }
        } else toast(UiLang.s(FloatChar.label(id)) + " " + UiLang.s("चुना"))
        DKAccessibilityService.instance?.refreshOrb()
        after()
    }
}
