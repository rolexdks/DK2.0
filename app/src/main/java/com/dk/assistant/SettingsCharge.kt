package com.dk.assistant

import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.dk.assistant.charge.ChargeActivity
import com.dk.assistant.charge.ChargeLooks
import com.dk.assistant.charge.ChargeSceneView
import com.dk.assistant.charge.ChargePrefs
import com.dk.assistant.charge.ChargeThemes
import com.dk.assistant.charge.ChargeWatch

/**
 * 9 दिसंबर 2026 (मालिक: "DK Charging Animation Settings"): चालू / बंद, 10 थीम देखें-चुनें, तीव्रता,
 * स्क्रीन कितनी देर जगी रहे, डिफ़ॉल्ट पर लौटाओ. सब सिर्फ़ फ़ोन में सेव (कोई लॉगिन / इंटरनेट नहीं), बदलते ही सेव.
 */
internal fun SettingsActivity.secCharge() {
    card("DK Charging Animation Settings", "चार्जर लगते ही लॉक स्क्रीन के ऊपर चमकती एनिमेशन और करंट की धार • ऊपर स्वाइप = सामान्य लॉक स्क्रीन") { box ->
        val on = switch(box, "चार्जिंग एनिमेशन चालू", ChargePrefs.on(this))
        val st = status(box)
        fun showStatus() {
            val direct = ChargeWatch.canOpenFromBackground(android.os.Build.VERSION.SDK_INT, DKAccessibilityService.instance != null)
            st.text = when {
                !ChargePrefs.on(this) -> "✗ बंद - चार्जर लगने पर कुछ नहीं खुलेगा"
                direct -> "✓ चालू - चार्जर लगते ही (फ़ोन बंद / लॉक हो तो) स्क्रीन जागकर एनिमेशन दिखेगी"
                else -> "✓ चालू - Android 10+ पीछे से स्क्रीन खोलने नहीं देता, इसलिए एक नोटिफ़िकेशन आएगा (टैप करके देखें). सीधे खुलने के लिए DK की Accessibility चालू करें."
            }
        }
        on.setOnCheckedChangeListener { _, v -> ChargePrefs.setOn(this, v); ChargeWatch.sync(this); showStatus() }
        showStatus()
        val inUse = switch(box, "फ़ोन इस्तेमाल करते समय भी दिखाओ (default: सिर्फ़ स्क्रीन बंद / लॉक पर)", ChargePrefs.inUse(this))
        inUse.setOnCheckedChangeListener { _, v -> ChargePrefs.setInUse(this, v) }
        hint(box, "पावर बटन से स्क्रीन बंद = एनिमेशन पूरी तरह रुकती है. चार्जिंग चालू रहते पावर बटन दबाते ही फिर दिखती है. चार्जर हटते ही बंद. Always-On Display नहीं, लॉक कभी नहीं हटता.")
    }

    card("थीम चुनें (10)", "हर थीम का अपना अलग चमकता दृश्य • नीचे लाइव प्रीव्यू") { box ->
        val pv = ChargeSceneView(this)
        pv.configure(ChargePrefs.level(this), false, small = true)
        pv.setTheme(ChargeThemes.byId(ChargePrefs.theme(this)))
        pv.setLevel(0.62f)
        box.addView(pv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (260 * dp).toInt()))
        pv.start()
        val name = TextView(this).apply { textSize = 14f; setTextColor(0xFFFFFFFF.toInt()); gravity = Gravity.CENTER; setPadding(0, (6 * dp).toInt(), 0, (4 * dp).toInt()) }
        box.addView(name)
        val rows = ArrayList<TextView>()
        fun mark() {
            val cur = ChargePrefs.theme(this)
            ChargeThemes.ALL.forEachIndexed { i, t ->
                rows[i].text = (if (t.id == cur) "● " else "○ ") + "${i + 1}. ${t.title}\n   ${ChargeLooks.of(t.id).about}"
                rows[i].alpha = if (t.id == cur) 1f else 0.75f
            }
            name.text = "चुनी हुई: ${ChargeThemes.byId(cur).title}"
        }
        ChargeThemes.ALL.forEach { t ->
            val r = TextView(this).apply {
                textSize = 13.5f; setTextColor(com.dk.assistant.ui.ClayTheme.t.text)
                setPadding((6 * dp).toInt(), (8 * dp).toInt(), (6 * dp).toInt(), (8 * dp).toInt())
                setOnClickListener { ChargePrefs.setTheme(this@secCharge, t.id); pv.setTheme(t); mark(); toast("थीम सेव: ${t.title}") }
            }
            rows.add(r); box.addView(r)
        }
        mark()
        row(box,
            button("पूरी स्क्रीन पर देखें") { ChargeActivity.preview(this, ChargePrefs.theme(this)) })
    }

    card("तीव्रता और बैटरी", "कम = हल्की चमक + 30 fps • बैटरी सेवर में अपने-आप हल्की") { box ->
        val levels = listOf("0" to "कम (बैटरी सबसे कम)", "1" to "मध्यम (default)", "2" to "ज़्यादा (पूरी चमक)")
        val g = radios(box, levels, ChargePrefs.level(this).toString(), 7_100)
        g.setOnCheckedChangeListener { _, id -> ChargePrefs.setLevel(this, (id - 7_100).coerceIn(0, 2)) }
        label(box, "स्क्रीन कितनी देर जगी रहे (फिर फ़ोन का अपना टाइमआउट)")
        val secs = ChargePrefs.SHOW_SECS.map { it.toString() to (if (it == 0) "चार्जर लगे रहने तक" else if (it < 60) "$it सेकंड" else "${it / 60} मिनट") + if (it == ChargePrefs.DEF_SHOW_SEC) " (default)" else "" }
        val g2 = radios(box, secs, ChargePrefs.showSec(this).toString(), 7_200)
        g2.setOnCheckedChangeListener { _, id -> ChargePrefs.SHOW_SECS.getOrNull(id - 7_200)?.let { ChargePrefs.setShowSec(this, it) } }
    }

    card("डिफ़ॉल्ट पर लौटाओ", "थीम Cosmic Energy, तीव्रता मध्यम, चार्जर लगे रहने तक, सिर्फ़ लॉक पर") { box ->
        row(box, button("डिफ़ॉल्ट पर लौटाओ") {
            ChargePrefs.restoreDefaults(this); toast("डिफ़ॉल्ट सेटिंग लौट आई")
            startActivity(intent); finish()        // पन्ना ताज़ा
        })
    }
}
