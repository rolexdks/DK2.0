package com.dk.assistant

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.widget.TextView
import com.dk.assistant.rakshak.ProtectorRules
import com.dk.assistant.rakshak.Rakshak
import com.dk.assistant.rakshak.RakshakRules

/**
 * 18 दिसंबर 2026 (मालिक): Settings → सुरक्षा → DK रक्षक / **DK प्रोटेक्टर - Find My DK**.
 * चालू/बंद • भरोसेमंद नंबर (एक या ज़्यादा) • गुप्त पिन (4-6) • ट्रिगर "HELP DK" + रोकने का "STOP DK" • जवाब का संदेश •
 * लोकेशन कितनी देर पर • इजाज़तें (सेटअप में एक ही बार) • बैटरी बचत की जाँच • हाल का लॉग (पिन कभी नहीं).
 */
internal fun SettingsActivity.secRakshak() {
    lateinit var state: TextView
    fun refresh() {
        val miss = Rakshak.missing(this)
        val ex = if (Rakshak.codeOnly(this)) Rakshak.trigger(this) else ProtectorRules.example(Rakshak.trigger(this))
        state.text = UiLang.s(when {
            Rakshak.active -> "🚨 अभी चल रहा है — सायरन + लोकेशन (\"${ProtectorRules.example(Rakshak.stopWord(this))}\" या ऐप में पिन से बंद)"
            Rakshak.on(this) && miss.isEmpty() -> "✓ चालू — किसी भी फ़ोन से \"$ex\" SMS / WhatsApp / मैसेंजर पर भेजते ही काम करेगा"
            miss.isEmpty() -> "✗ बंद — सब तैयार है, बस ऊपर का स्विच चालू करें"
            else -> "✗ बंद — पहले ये पूरा करें: " + miss.joinToString(", ")
        })
    }
    fun open(i: Intent) = try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { Quiet.note(e); toast("यह सेटिंग इस फ़ोन पर नहीं खुली") }
    // ऊपर दिखाना Accessibility से (DK में SYSTEM_ALERT_WINDOW नहीं - पुराना नियम); स्क्रीन लॉक पर full-screen notification से
    fun a11yOk() = DKAccessibilityService.instance != null
    fun fullOk() = Build.VERSION.SDK_INT < 34 || try { getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent() } catch (_: Exception) { true }
    fun dndOk() = try { getSystemService(android.app.NotificationManager::class.java).isNotificationPolicyAccessGranted } catch (_: Exception) { false }
    fun advice() = ProtectorRules.advice(Rakshak.bgLocation(this), DKNotifListener.enabled(this), a11yOk(), Setup.batteryExempt(this), fullOk(), dndOk())

    card(RakshakRules.NAME, "${ProtectorRules.NAME_FULL}: फ़ोन खो जाए / कोई उठा ले तो किसी भी फ़ोन से गुप्त कोड भेजो — DK बिना लॉक खोले लोकेशन भेजेगा, सायरन बजाएगा और फ़ोन लौटाने की विनम्र अपील बोलेगा") { box ->
        state = status(box)
        val sw = switch(box, "DK प्रोटेक्टर चालू", Rakshak.on(this))
        sw.setOnCheckedChangeListener { b, on ->
            if (on) {
                val miss = Rakshak.missing(this)
                if (miss.isNotEmpty()) { b.isChecked = false; toast("पहले: " + miss.joinToString(", ")); refresh(); return@setOnCheckedChangeListener }
            }
            Rakshak.setOn(this, on); refresh()
            val adv = advice()
            if (on && adv.isNotEmpty()) toast("पूरे काम के लिए नीचे \"सब इजाज़तें एक बार में\" दबाएँ: " + adv.joinToString(", "))
        }
        hint(box, "कैसे काम करता है: किसी भी फ़ोन (अनजान भी) से इस फ़ोन पर SMS, WhatsApp या मैसेंजर में \"${ProtectorRules.example(Rakshak.trigger(this))}\" भेजो। " +
            "पिन सही = DK ताज़ा लोकेशन (Google Maps link, कितनी पुरानी है वह भी) भेजने वाले को और भरोसेमंद नंबरों को भेजेगा — जिस ऐप से कोड आया पहले उसी में, फिर SMS; " +
            "फ़ोन साइलेंट हो तब भी पूरी आवाज़ में सायरन, और बीच-बीच में बोलेगा \"यह फ़ोन आपका नहीं है… कृपया <भरोसेमंद नंबर> पर कॉल कीजिए\"। " +
            "पिन ग़लत / न हो = कुछ नहीं, कोई जवाब नहीं। बंद: \"${ProtectorRules.example(Rakshak.stopWord(this))}\" भेजो या फ़ोन पर पिन डालो।")

        // 19 दिसंबर 2026 (मालिक: "HELP DK लिखता हूँ तो कुछ नहीं होता"): सिर्फ़ गुप्त कोड से भी चले (पिन बिना) - शुरू में चालू
        val co = switch(box, "सिर्फ़ गुप्त कोड से भी चले (पिन के बिना)", Rakshak.codeOnly(this))
        co.setOnCheckedChangeListener { _, v -> Rakshak.setCodeOnly(this, v); refresh() }
        hint(box, "चालू = किसी भी नंबर से सिर्फ़ \"${Rakshak.trigger(this)}\" (DK में लिखा गुप्त कोड) भेजते ही लोकेशन + सायरन। " +
            "कोड कोई ऐसा रखें जो दूसरे न जानें (नीचे बदल सकते हैं)। बंद करना हमेशा \"${ProtectorRules.example(Rakshak.stopWord(this))}\" या फ़ोन पर पिन से। " +
            "चलते समय फ़ोन लॉक होकर स्क्रीन पूरी काली रहती है — पिन का खाना 3 सेकंड स्क्रीन दबाए रखने पर।")

        label(box, "भरोसेमंद नंबर (लोकेशन इन्हें भी जाएगी; फ़ोन लौटाने के लिए इन्हीं पर कॉल) — कॉमा से अलग, ज़्यादा से ज़्यादा ${ProtectorRules.MAX_TRUSTED}")
        val tr = field(box, "भरोसेमंद नंबर", Rakshak.trusted(this).joinToString(", "), "98xxxxxx01, 97xxxxxx02")
        tr.inputType = InputType.TYPE_CLASS_PHONE
        row(box, button("नंबर सेव") {
            val l = ProtectorRules.parseTrusted(tr.text.toString())
            if (l.isEmpty()) { toast("कम से कम एक सही नंबर (10 अंक) डालें"); return@button }
            Rakshak.setTrusted(this, l); tr.setText(l.joinToString(", ")); toast("${l.size} नंबर सेव"); refresh()
        })

        label(box, "गुप्त पिन (4-6 अंक) — सिर्फ़ आपको पता हो (फ़ोन में ताले में रखा जाता है, कहीं छपता नहीं)")
        val p1 = field(box, "नया पिन", "", "••••", secret = true, card = false)
        val p2 = field(box, "पिन दोबारा", "", "••••", secret = true, card = false)
        listOf(p1, p2).forEach { it.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD }
        row(box, button(if (Rakshak.pinSet(this)) "पिन बदलें" else "पिन सेव") {
            val a = p1.text.toString(); val b = p2.text.toString()
            when {
                !ProtectorRules.pinOk(a) -> toast("पिन 4 से 6 अंकों का हो")
                a != b -> toast("दोनों पिन एक जैसे नहीं")
                Rakshak.setPin(this, a) -> { p1.setText(""); p2.setText(""); toast("पिन सेव"); refresh() }
                else -> toast("पिन सेव नहीं हुआ")
            }
        })

        label(box, "ट्रिगर शब्द और रोकने का शब्द (पिन इनके बाद लिखा जाता है)")
        val tw = field(box, "ट्रिगर शब्द", Rakshak.trigger(this), ProtectorRules.DEFAULT_TRIGGER, card = false)
        val sp = field(box, "रोकने का शब्द", Rakshak.stopWord(this), ProtectorRules.DEFAULT_STOP, card = false)
        row(box, button("शब्द सेव") {
            if (Rakshak.setPhrases(this, tw.text.toString(), sp.text.toString())) { toast("सेव: \"${ProtectorRules.example(Rakshak.trigger(this))}\" / \"${ProtectorRules.example(Rakshak.stopWord(this))}\""); refresh() }
            else toast("2-20 अक्षर, अंक नहीं, और दोनों शब्द अलग हों")
        }, button("पहले जैसे") { Rakshak.setPhrases(this, ProtectorRules.DEFAULT_TRIGGER, ProtectorRules.DEFAULT_STOP); tw.setText(ProtectorRules.DEFAULT_TRIGGER); sp.setText(ProtectorRules.DEFAULT_STOP); refresh() })

        label(box, "जवाब का संदेश — ${ProtectorRules.T_NAME} = आपका नाम, ${ProtectorRules.T_NUMBER} = भरोसेमंद नंबर, ${ProtectorRules.T_LOC} = लोकेशन का link")
        val tm = field(box, "जवाब का संदेश", Rakshak.template(this), ProtectorRules.DEFAULT_TEMPLATE, multiLine = true, card = false)
        row(box, button("संदेश सेव") {
            if (!ProtectorRules.templateOk(tm.text.toString())) { toast("10 से 300 अक्षर का संदेश लिखें"); return@button }
            Rakshak.setTemplate(this, tm.text.toString()); toast("सेव")
        }, button("पहले जैसा") { Rakshak.setTemplate(this, ""); tm.setText(ProtectorRules.DEFAULT_TEMPLATE) })

        label(box, "लोकेशन कितनी देर पर दोबारा भेजें")
        val cur = Rakshak.interval(this)
        val bs = RakshakRules.INTERVALS.map { m -> button((if (m == cur) "✓ " else "") + "$m मिनट") { Rakshak.setInterval(this, m); toast("हर $m मिनट"); recreate() } }
        row(box, *bs.toTypedArray())

        val sim = field(box, "इस फ़ोन का अपना नंबर (वैकल्पिक — अपने ही नंबर से आया कोड अनदेखा)", Rakshak.sim(this), "98xxxxxx01", card = false)
        sim.inputType = InputType.TYPE_CLASS_PHONE
        row(box, button("अपना नंबर सेव") {
            val v = sim.text.toString()
            if (v.isNotBlank() && !RakshakRules.simOk(v)) { toast("सही 10 अंकों का नंबर डालें"); return@button }
            Rakshak.setSim(this, v); toast("सेव हो गया")
        })

        label(box, "इजाज़तें")
        val perm = status(box)
        fun permText() {
            fun t(ok: Boolean) = if (ok) "✓" else "✗"
            perm.text = UiLang.s("${t(Rakshak.smsIn(this))} SMS पढ़ना  ${t(Rakshak.smsOut(this))} SMS भेजना  ${t(Rakshak.location(this))} लोकेशन  " +
                "${t(Rakshak.bgLocation(this))} हर समय की लोकेशन  ${t(DKNotifListener.enabled(this))} Notification access (WhatsApp / मैसेंजर)  " +
                "${t(a11yOk())} Accessibility (चेतावनी ऊपर लाना, पावर मेनू, लॉक पर WhatsApp ऐप)  ${t(fullOk())} पूरी स्क्रीन का notification  ${t(Setup.batteryExempt(this))} बैटरी की रोक हटी  " +
                "${t(dndOk())} DND / साइलेंट पार  " +
                "${t(PhoneLockStore.unlockOn(this) && PhoneLockStore.hasSecret(this))} फ़ोन का PIN सेव (वैकल्पिक)")
        }
        permText()
        // सेटअप: सब इजाज़तें एक ही बार, एक के बाद एक (बार-बार पॉपअप नहीं - जो मिल चुकी वह दोबारा नहीं माँगते)
        row(box, button("सब इजाज़तें एक बार में") {
            Rakshak.markSetupAsked(this)
            val runtime = mutableListOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS, Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.CALL_PHONE)
            if (Build.VERSION.SDK_INT >= 33) runtime.add(Manifest.permission.POST_NOTIFICATIONS)
            val need = runtime.filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
            when {
                need.isNotEmpty() -> askMissing(71, *need.toTypedArray())
                Build.VERSION.SDK_INT >= 29 && !Rakshak.bgLocation(this) -> { toast("अगली स्क्रीन पर \"हर समय अनुमति दें\" चुनें"); askMissing(72, Manifest.permission.ACCESS_BACKGROUND_LOCATION) }
                !DKNotifListener.enabled(this) -> DKNotifListener.openSettings(this)
                !a11yOk() -> Setup.openAccessibility(this)
                !Setup.batteryExempt(this) -> Setup.requestBatteryExempt(this)
                !fullOk() -> open(Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", Uri.parse("package:$packageName")))
                !dndOk() -> open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                else -> toast("सब इजाज़तें मिल चुकी हैं")
            }
        }, button("ताज़ा करें") { permText(); refresh() })
        hint(box, "हर बार \"सब इजाज़तें एक बार में\" दबाने पर अगली बची हुई इजाज़त खुलती है — जो मिल चुकी, वह दोबारा नहीं माँगी जाती।")

        label(box, "बैटरी बचत से बंद न हो")
        val bat = status(box)
        bat.text = UiLang.s(if (Setup.batteryExempt(this)) "✓ बैटरी की रोक हटी है — DK प्रोटेक्टर की सेवा पीछे चलती रहेगी"
            else "✗ Android बैटरी बचाने के लिए DK को बंद कर सकता है। \"बैटरी की रोक हटाएँ\" दबाएँ → \"Allow / अनुमति दें\"।")
        row(box, button("बैटरी की रोक हटाएँ") { Setup.requestBatteryExempt(this) }, button("ऐप की बैटरी सेटिंग") {
            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        hint(box, "Xiaomi / Redmi / Oppo / Vivo / Realme / Samsung: Settings → Apps → DK → Battery → \"No restrictions / प्रतिबंध नहीं\" चुनें, और Autostart चालू करें। " +
            "रिसेंट ऐप्स में DK को ताला (🔒) लगा दें ताकि \"सब बंद करें\" से भी न रुके।")

        hint(box, "लॉक पर: सायरन, आवाज़, लोकेशन, SMS और WhatsApp / मैसेंजर का \"जवाब दें\" — किसी के लिए फ़ोन का ताला खोलना नहीं पड़ता। " +
            "SMS न जाए (रिचार्ज/नेटवर्क नहीं) तो DK WhatsApp ऐप से भेजने की कोशिश करता है — वह सिर्फ़ तब जब आपने Settings → फ़ोन लॉक / अनलॉक में अपना PIN सेव किया हो; " +
            "Android का सुरक्षित ताला DK कभी तोड़ता नहीं। पावर बटन से फ़ोन बंद होना पूरी तरह नहीं रोका जा सकता; दोबारा चालू होते ही DK प्रोटेक्टर फिर शुरू हो जाता है। " +
            "SMS का खर्च आपके प्लान के हिसाब से।")

        label(box, "हाल का हिसाब (समय • माध्यम • भेजने वाला • लोकेशन)")
        val log = status(box)
        log.text = Rakshak.log(this).take(15).joinToString("\n").ifEmpty { "अभी कुछ नहीं" }
        refresh()
    }
}
