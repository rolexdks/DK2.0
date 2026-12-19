package com.dk.assistant

import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import com.dk.assistant.ironlock.IronAdmin
import com.dk.assistant.kavach.Kavach
import com.dk.assistant.kavach.KavachRules

/**
 * 19 दिसंबर 2026 (मालिक): Settings → सुरक्षा → **DK कवच**.
 *  - कवच कोड: एक बार रखो -> ताले में; देखना = फ़ोन का फ़िंगरप्रिंट / फ़ेस / स्क्रीन लॉक.
 *  - DK ऊर्जा कवच: गंदी सर्च / साइट = ऐप बंद + चेतावनी.
 *  - DK ऐप किला: इंस्टॉल / अनइंस्टॉल बंद (DK AI ख़ुद भी).
 * दोनों चालू करना आसान, बंद करना सिर्फ़ कवच कोड से.
 */
internal fun SettingsActivity.secKavach() {
    fun a11yOk() = DKAccessibilityService.instance != null

    card("कवच कोड", "दोनों कवच बंद करने का गुप्त कोड — एक बार रखें, फिर DK के अंदर ताले में") { box ->
        val st = status(box)
        fun refresh() {
            st.text = UiLang.s(if (Kavach.hasCode(this)) "✓ कोड रखा है — ताले में (देखने के लिए फ़ोन का फ़िंगरप्रिंट / फ़ेस / लॉक)" else "✗ अभी कोई कोड नहीं — दोनों कवच चालू हैं; इन्हें बंद करने के लिए पहले कोड रखें")
        }
        refresh()
        row(box, button(if (Kavach.hasCode(this)) "कोड बदलें" else "कोड रखें") { kavachNewCode { refresh(); recreate() } },
            button("कोड देखें") { kavachShowCode() })
        hint(box, "कोड ${KavachRules.CODE_MIN}–${KavachRules.CODE_MAX} अंक का। रखते ही छिप जाता है — कहीं लिखा नहीं दिखता। भूल जाएँ तो \"कोड देखें\" दबाकर " +
            "फ़ोन का फ़िंगरप्रिंट / फ़ेस / स्क्रीन लॉक डालें, तभी कोड दिखेगा। 5 बार ग़लत कोड = कुछ देर रुकना पड़ेगा।")
    }

    kavachSwitchCard(KavachRules.URJA, "गंदी (अश्लील) सर्च या साइट खोलते ही वह ऐप बंद + चेतावनी — Chrome, कोई भी ब्राउज़र, YouTube, हर ऐप",
        Kavach.urja(this), ::a11yOk) { box ->
        hint(box, "सर्च खाने में ऐसा शब्द लिखना शुरू करते ही (\"xvi…\", \"porn\", \"सेक्स…\", \"bf video\", p0rn जैसी चालाकी भी) या ऐसी साइट खुलते ही: " +
            "लिखा मिटे, ऐप बंद होकर होम, और DK कहे: \"${KavachRules.URJA_WARN}\"। DK का ऐप खुला हो या बंद — चलता रहता है। " +
            "बहुत आम अक्षरों (\"se\", \"po\") पर नहीं रुकता, ताकि आम सर्च (search, portal) न रुके — जैसे ही शब्द पहचान में आए (3-4 अक्षर) तभी।")
    }

    kavachSwitchCard(KavachRules.KILA, "कोई भी ऐप इंस्टॉल / अनइंस्टॉल नहीं — DK AI ख़ुद भी नहीं — जब तक यह चालू है",
        Kavach.kila(this), ::a11yOk) { box ->
        hint(box, "अनइंस्टॉल / इंस्टॉल का खाना खुलते ही या Play Store / Settings / होम स्क्रीन में \"Install\" / \"Uninstall\" दबाते ही: खाना बंद, होम, " +
            "और चेतावनी \"${KavachRules.KILA_WARN}\"। DK की ऐप-जानकारी (Force stop / डेटा मिटाना) और DK की Accessibility बंद करने वाला पन्ना भी नहीं खुलता। " +
            "ऐप अपडेट चलते रहते हैं, DK AI का अपना अपडेट भी।")
        val admin = try { (getSystemService(android.content.Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).isAdminActive(IronAdmin.cn(this)) } catch (_: Exception) { false }
        hint(box, when {
            IronAdmin.isOwner(this) -> "✓ सबसे मज़बूत: DK डिवाइस ओनर है — Android ख़ुद इंस्टॉल / अनइंस्टॉल / Safe Mode रोकता है। (तब DK का अपडेट भी किला बंद करके)"
            admin -> "✓ DK डिवाइस एडमिन है — DK अनइंस्टॉल करने से पहले एडमिन हटाना पड़ेगा, और वह पन्ना कवच नहीं खुलने देगा।"
            else -> "और मज़बूत करें: नीचे से DK को डिवाइस एडमिन बनाएँ — तब DK को सीधे अनइंस्टॉल नहीं किया जा सकता।"
        })
        if (!admin && !IronAdmin.isOwner(this)) row(box, button("DK को डिवाइस एडमिन बनाएँ") {
            try {
                startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, IronAdmin.cn(this))
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, UiLang.s("DK ऐप किला: कवच कोड के बिना DK अनइंस्टॉल न हो")))
            } catch (e: Exception) { Quiet.note(e); toast("यह फ़ोन डिवाइस एडमिन का पन्ना नहीं खोलता") }
        })
    }
}

/** ऊर्जा कवच / ऐप किला का स्विच: चालू = कोड + Accessibility चाहिए; बंद = कवच कोड */
private fun SettingsActivity.kavachSwitchCard(name: String, sub: String, on: Boolean, a11yOk: () -> Boolean, extra: (LinearLayout) -> Unit) {
    card(name, sub) { box ->
        val st = status(box)
        fun refresh(v: Boolean) { st.text = UiLang.s(if (v) "✓ चालू — बंद करने के लिए कवच कोड लगेगा" else "✗ बंद") }
        refresh(on)
        val sw = switch(box, "$name चालू", on)
        var quiet = false
        fun set(s: SwitchCompat, v: Boolean) { quiet = true; s.isChecked = v; quiet = false; refresh(v) }
        sw.setOnCheckedChangeListener { s, v ->
            if (quiet) return@setOnCheckedChangeListener
            if (v) {
                when {
                    !a11yOk() -> {
                        set(s as SwitchCompat, false); toast("पहले DK की Accessibility चालू करें — उसी से कवच चलता है")
                        try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (e: Exception) { Quiet.note(e) }
                    }
                    else -> { Kavach.on(this, name)?.let { toast(it); set(s as SwitchCompat, false) } ?: refresh(true) }
                }
            } else {
                val sc = s as SwitchCompat
                set(sc, true)            // कोड सही होने तक चालू ही
                if (!Kavach.hasCode(this)) { toast("बंद करने के लिए पहले ऊपर \"कवच कोड\" रखें"); return@setOnCheckedChangeListener }
                kavachAskCode("$name बंद करने के लिए कवच कोड") { code -> if (Kavach.off(this, name, code)) { set(sc, false); true } else false }
            }
        }
        extra(box)
    }
}

/** कोड पैड: [onCode] true = सही (dialog बंद) */
private fun SettingsActivity.kavachAskCode(title: String, onCode: (String) -> Boolean) {
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        setBackgroundColor(com.dk.assistant.ui.ClayTheme.t.surface); val p = (16 * dp).toInt(); setPadding(p, p, p, p)
    }
    val msg = TextView(this).apply { text = UiLang.s(title); setTextColor(com.dk.assistant.ui.ClayTheme.t.sub); textSize = 15f; gravity = Gravity.CENTER }
    box.addView(msg)
    val pad = NeonPinPad(this, maxLen = KavachRules.CODE_MAX)
    box.addView(pad, LinearLayout.LayoutParams((280 * dp).toInt(), -2))
    val dlg = AlertDialog.Builder(this).setView(box).setNegativeButton(UiLang.s("रद्द करें"), null).create()
    pad.onDone = { p ->
        val w = Kavach.waitLeft(this)
        when {
            w > 0 -> { msg.text = UiLang.s("बहुत बार ग़लत — ${AppLockRules.waitLabel(w)} बाद"); pad.reject() }
            onCode(p) -> { pad.grant(); dlg.dismiss(); toast("✓ सही कोड") }
            else -> { msg.text = UiLang.s("✗ ग़लत कोड"); pad.reject() }
        }
    }
    dlg.show()
}

/** नया कोड: (पुराना कोड) -> नया -> दोबारा */
private fun SettingsActivity.kavachNewCode(done: () -> Unit) {
    fun fresh(old: String?) {
        var first = ""
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(com.dk.assistant.ui.ClayTheme.t.surface); val p = (16 * dp).toInt(); setPadding(p, p, p, p)
        }
        val msg = TextView(this).apply {
            text = UiLang.s("नया कवच कोड (${KavachRules.CODE_MIN}–${KavachRules.CODE_MAX} अंक), फिर OK"); setTextColor(com.dk.assistant.ui.ClayTheme.t.sub); textSize = 15f; gravity = Gravity.CENTER
        }
        box.addView(msg)
        val pad = NeonPinPad(this, maxLen = KavachRules.CODE_MAX)
        box.addView(pad, LinearLayout.LayoutParams((280 * dp).toInt(), -2))
        val dlg = AlertDialog.Builder(this).setView(box).setNegativeButton(UiLang.s("रद्द करें"), null).create()
        pad.onDone = { p ->
            when {
                first.isEmpty() && !KavachRules.codeOk(p) -> { msg.text = UiLang.s("${KavachRules.CODE_MIN}–${KavachRules.CODE_MAX} अंक डालें"); pad.reject() }
                first.isEmpty() && AppLockRules.weakPin(p) -> { msg.text = UiLang.s("बहुत आसान (1111 / 1234) — दूसरा डालें"); pad.reject() }
                first.isEmpty() -> { first = p; msg.text = UiLang.s("वही कोड दोबारा डालें") }
                p != first -> { first = ""; msg.text = UiLang.s("✗ दोनों अलग — फिर से नया कोड"); pad.reject() }
                else -> {
                    val err = Kavach.setCode(this, p, old)
                    if (err != null) { msg.text = UiLang.s(err); pad.reject() } else { pad.grant(); dlg.dismiss(); toast("✓ कवच कोड ताले में रखा"); done() }
                }
            }
        }
        dlg.show()
    }
    if (!Kavach.hasCode(this)) { fresh(null); return }
    var old = ""
    kavachAskCode("पहले अभी वाला कवच कोड") { p -> if (Kavach.check(this, p)) { old = p; Handler(Looper.getMainLooper()).post { fresh(old) }; true } else false }
}

/** कोड देखना = पहले फ़ोन का फ़िंगरप्रिंट / फ़ेस / स्क्रीन लॉक (Android का अपना खाना) */
private fun SettingsActivity.kavachShowCode() {
    if (!Kavach.hasCode(this)) { toast("अभी कोई कोड नहीं रखा"); return }
    if (!Guard.secure(this)) { toast("फ़ोन में स्क्रीन लॉक (PIN / फ़िंगरप्रिंट) नहीं है — पहले फ़ोन का लॉक लगाएँ"); return }
    if (Build.VERSION.SDK_INT < 29) { toast("इस Android पर कोड देखना नहीं चलता (Android 10 या नया चाहिए)"); return }
    try {
        val b = BiometricPrompt.Builder(this).setTitle(UiLang.s("कवच कोड देखें")).setSubtitle(UiLang.s("फ़ोन का फ़िंगरप्रिंट / फ़ेस / स्क्रीन लॉक"))
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        else { @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true) }
        b.build().authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) {
                val code = Kavach.codeAfterPhoneLock(this@kavachShowCode)
                val dlg = AlertDialog.Builder(this@kavachShowCode).setTitle(UiLang.s("कवच कोड"))
                    .setMessage(if (code.isBlank()) UiLang.s("कोड पढ़ा नहीं जा सका — नया कोड रखें") else code)
                    .setPositiveButton(UiLang.s("ठीक है"), null).create()
                dlg.show()
                Handler(Looper.getMainLooper()).postDelayed({ if (dlg.isShowing) dlg.dismiss() }, 20_000)   // 20 सेकंड बाद फिर छिपे
            }
            override fun onAuthenticationError(code: Int, msg: CharSequence?) {
                if (code != BiometricPrompt.BIOMETRIC_ERROR_CANCELED && code != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED) toast("${msg ?: "रद्द"}")
            }
        })
    } catch (e: Exception) { Quiet.note(e); toast("फ़ोन का लॉक नहीं खुला") }
}
