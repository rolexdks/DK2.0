package com.dk.assistant

import android.Manifest
import android.text.InputType
import android.widget.TextView
import com.dk.assistant.rakshak.Rakshak
import com.dk.assistant.rakshak.RakshakRules

/**
 * 18 दिसंबर 2026 (मालिक): Settings → सुरक्षा → DK रक्षक (Find My DK).
 * इस फ़ोन का SIM नंबर • सीक्रेट PIN • लोकेशन कितनी देर पर • कोड-शब्द (वैकल्पिक) • इजाज़तें • चालू/बंद • हाल का log.
 */
internal fun SettingsActivity.secRakshak() {
    lateinit var state: TextView
    fun refresh() {
        val miss = Rakshak.missing(this)
        state.text = UiLang.s(when {
            Rakshak.active -> "🚨 अभी चल रहा है — सायरन + लोकेशन (PIN से बंद होगा)"
            Rakshak.on(this) && miss.isEmpty() -> "✓ चालू — किसी भी नंबर से \"${RakshakRules.triggerText(Rakshak.code(this))}\" SMS या WhatsApp आते ही काम करेगा"
            miss.isEmpty() -> "✗ बंद — सब तैयार है, बस ऊपर का स्विच चालू करें"
            else -> "✗ बंद — पहले ये पूरा करें: " + miss.joinToString(", ")
        })
    }
    card(RakshakRules.NAME, "चोरी/गुम हुए फ़ोन पर दूसरे फ़ोन से \"HELP\" SMS भेजो — DK उसी नंबर पर लोकेशन भेजेगा और फ़ोन पूरी आवाज़ में बजेगा") { box ->
        state = status(box)
        val sw = switch(box, "DK रक्षक चालू", Rakshak.on(this))
        sw.setOnCheckedChangeListener { b, on ->
            if (on) {
                val miss = Rakshak.missing(this)
                if (miss.isNotEmpty()) { b.isChecked = false; toast("पहले: " + miss.joinToString(", ")); refresh(); return@setOnCheckedChangeListener }
            }
            Rakshak.setOn(this, on); refresh()
        }
        hint(box, "कैसे काम करता है: किसी भी दूसरे फ़ोन से इस फ़ोन के नंबर पर सिर्फ़ \"HELP\" (या हेल्प / मदद) लिखकर SMS भेजो। " +
            "DK उसी नंबर पर SMS में लोकेशन (Google Maps link) भेजेगा, इंटरनेट हो तो WhatsApp पर भी; फ़ोन सायरन की तरह पूरी आवाज़ में बजेगा और बीच-बीच में बोलेगा " +
            "\"यह फ़ोन आपका नहीं है, लौटा दीजिए\"। सीक्रेट PIN डाले बिना न आवाज़ कम होगी, न बंद होगा। हर कुछ मिनट पर नई लोकेशन जाती रहेगी।")

        val sim = field(box, "इस फ़ोन का चालू SIM नंबर", Rakshak.sim(this), "98xxxxxx01")
        sim.inputType = InputType.TYPE_CLASS_PHONE
        row(box, button("नंबर सेव") {
            val v = sim.text.toString()
            if (!RakshakRules.simOk(v)) { toast("सही 10 अंकों का नंबर डालें"); return@button }
            Rakshak.setSim(this, v); toast("सेव हो गया"); refresh()
        })

        label(box, "सीक्रेट PIN (4-8 अंक) — सिर्फ़ आपको पता हो")
        val p1 = field(box, "नया PIN", "", "••••", secret = true, card = false)
        val p2 = field(box, "PIN दोबारा", "", "••••", secret = true, card = false)
        listOf(p1, p2).forEach { it.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD }
        row(box, button(if (Rakshak.pinSet(this)) "PIN बदलें" else "PIN सेव") {
            val a = p1.text.toString(); val b = p2.text.toString()
            when {
                !RakshakRules.pinOk(a) -> toast("PIN 4 से 8 अंकों का हो")
                a != b -> toast("दोनों PIN एक जैसे नहीं")
                Rakshak.setPin(this, a) -> { p1.setText(""); p2.setText(""); toast("PIN सेव"); refresh() }
                else -> toast("PIN सेव नहीं हुआ")
            }
        })

        label(box, "लोकेशन कितनी देर पर दोबारा भेजें")
        val cur = Rakshak.interval(this)
        val bs = RakshakRules.INTERVALS.map { m -> button((if (m == cur) "✓ " else "") + "$m मिनट") { Rakshak.setInterval(this, m); toast("हर $m मिनट"); recreate() } }
        row(box, *bs.toTypedArray())

        val code = field(box, "कोड-शब्द (वैकल्पिक, सुझाया गया)", Rakshak.code(this), "जैसे: tiger")
        hint(box, "कोड-शब्द डालोगे तो सिर्फ़ \"HELP tiger\" जैसे SMS पर ही चालू होगा — कोई अनजान व्यक्ति सिर्फ़ \"HELP\" भेजकर आपकी लोकेशन नहीं ले पाएगा। खाली = सिर्फ़ \"HELP\".")
        row(box, button("कोड सेव") { Rakshak.setCode(this, code.text.toString()); code.setText(Rakshak.code(this)); toast("सेव"); refresh() })

        label(box, "इजाज़तें")
        val perm = status(box)
        fun permText() {
            fun t(ok: Boolean) = if (ok) "✓" else "✗"
            perm.text = UiLang.s("${t(Rakshak.smsIn(this))} SMS पढ़ना  ${t(Rakshak.smsOut(this))} SMS भेजना  ${t(Rakshak.location(this))} लोकेशन  " +
                "${t(Rakshak.bgLocation(this))} पीछे से लोकेशन (हमेशा)  ${t(DKAccessibilityService.instance != null)} Accessibility (WhatsApp + पावर मेनू)  " +
                "${t(DKNotifListener.enabled(this))} Notification access (WhatsApp पर HELP)  ${t(PhoneLockStore.unlockOn(this) && PhoneLockStore.hasSecret(this))} फ़ोन का PIN सेव (लॉक पर WhatsApp)")
        }
        permText()
        row(box, button("SMS + लोकेशन इजाज़त") {
            askMissing(71, Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        }, button("हमेशा लोकेशन") {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                if (!Rakshak.location(this)) toast("पहले साधारण लोकेशन इजाज़त दें")
                else askMissing(72, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
        })
        row(box, button("Notification access") { DKNotifListener.openSettings(this) }, button("फ़ोन PIN सेव") { toast("Settings → फ़ोन लॉक / अनलॉक में PIN सेव करें") })
        row(box, button("DND पार करना") {
            try { startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) } catch (e: Exception) { Quiet.note(e) }
        }, button("ताज़ा करें") { permText(); refresh() })

        hint(box, "WhatsApp: किसी ने WhatsApp पर HELP लिखा = जवाब उसी WhatsApp notification से (लॉक पर भी, ऐप खोले बिना; Notification access चाहिए)। " +
            "SMS पर HELP आया और SMS नहीं गया (रिचार्ज/नेटवर्क नहीं) या पहली बार = DK फ़ोन खुद खोलकर WhatsApp पर लोकेशन भेजेगा और तुरंत फिर लॉक करेगा — " +
            "इसके लिए इंटरनेट, Accessibility और Settings → फ़ोन लॉक / अनलॉक में फ़ोन का PIN सेव चाहिए (PIN सेव नहीं = फ़ोन खुलते ही भेजेगा)। " +
            "पावर बटन से फ़ोन बंद होना पूरी तरह नहीं रोका जा सकता (DK पावर मेनू तुरंत बंद करता है); दोबारा चालू होते ही DK रक्षक फिर शुरू हो जाता है। SMS भेजने का खर्च आपके प्लान के हिसाब से।")

        label(box, "हाल का हिसाब")
        val log = status(box)
        log.text = Rakshak.log(this).takeLast(12).reversed().joinToString("\n").ifEmpty { "अभी कुछ नहीं" }
        refresh()
    }
}
