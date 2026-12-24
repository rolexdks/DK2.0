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
 *  - एक ही टॉगल = ऊर्जा कवच (गंदी सर्च / साइट रोक) + ऐप किला (DK की Accessibility बंद करना / DK का अनइंस्टॉल रोक), बाय डिफ़ॉल्ट चालू.
 *  - कवच कोड: डिफ़ॉल्ट 1234 (खुला दिखता है), बदलने का ऑप्शन; बदला हुआ कोड = फ़ोन के फ़िंगरप्रिंट / फ़ेस / लॉक के बाद ही दिखे.
 *  - बंद करना सिर्फ़ कवच कोड से.
 */
internal fun SettingsActivity.secKavach() {
    fun a11yOk() = DKAccessibilityService.instance != null

    card(KavachRules.NAME, "एक ही टॉगल — चालू होते ही दोनों काम: ${KavachRules.URJA} (गंदी सर्च / साइट रोक) + ${KavachRules.KILA} (DK की Accessibility बंद करना और DK का अनइंस्टॉल रोक — बाकी ऐप इंस्टॉल / अपडेट / अनइंस्टॉल हो सकें)") { box ->
        val st = status(box)
        fun refresh(v: Boolean) { st.text = UiLang.s(if (v) "✓ चालू — बंद करने के लिए कवच कोड लगेगा" else "✗ बंद") }
        val on = Kavach.enabled(this)
        refresh(on)
        val sw = switch(box, "${KavachRules.NAME} चालू", on)
        var quiet = false
        fun set(s: SwitchCompat, v: Boolean) { quiet = true; s.isChecked = v; quiet = false; refresh(v) }
        sw.setOnCheckedChangeListener { s, v ->
            if (quiet) return@setOnCheckedChangeListener
            val sc = s as SwitchCompat
            if (v) {
                Kavach.on(this)
                refresh(true)
                if (!a11yOk()) {
                    toast("DK की Accessibility चालू करें — उसी से कवच चलता है")
                    try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (e: Exception) { Quiet.note(e) }
                }
            } else {
                set(sc, true)            // कोड सही होने तक चालू ही
                kavachAskCode("${KavachRules.NAME} बंद करने के लिए कवच कोड") { code -> if (Kavach.off(this, code)) { set(sc, false); true } else false }
            }
        }
        if (!a11yOk()) hint(box, "⚠ DK की Accessibility अभी बंद है — कवच उसी से चलता है, उसे चालू करें।")
        hint(box, "${KavachRules.URJA}: सर्च खाने में ऐसा शब्द लिखना शुरू करते ही (\"xvi…\", \"porn\", \"सेक्स…\", p0rn जैसी चालाकी भी) या ऐसी साइट खुलते ही: " +
            "लिखा मिटे, ऐप बंद होकर होम, और DK कहे: \"${KavachRules.URJA_WARN}\"। आम अक्षरों (\"se\", \"po\") पर नहीं रुकता — शब्द पहचान में आते ही (3-4 अक्षर)।")
        hint(box, "${KavachRules.KILA}: सिर्फ़ दो चीज़ें रोकता है — DK की Accessibility बंद करना और DK को अनइंस्टॉल करना। " +
            "नया ऐप इंस्टॉल करना, बाकी ऐप अनइंस्टॉल करना और हर ऐप का अपडेट (DK AI का अपना अपडेट भी) आराम से चलता है। " +
            "DK का ऐप खुला हो या बंद — कवच चलता रहता है।")
        val admin = try { (getSystemService(android.content.Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).isAdminActive(IronAdmin.cn(this)) } catch (_: Exception) { false }
        hint(box, when {
            IronAdmin.isOwner(this) -> "✓ सबसे मज़बूत: DK डिवाइस ओनर है — Android ख़ुद DK का अनइंस्टॉल / Safe Mode रोकता है। DK का अपडेट कवच चालू रहते भी होता है।"
            admin -> "✓ DK डिवाइस एडमिन है — DK अनइंस्टॉल करने से पहले एडमिन हटाना पड़ेगा, और वह पन्ना कवच नहीं खुलने देगा।"
            else -> "और मज़बूत करें: DK को डिवाइस एडमिन बनाएँ — तब DK को सीधे अनइंस्टॉल नहीं किया जा सकता।"
        })
        if (!admin && !IronAdmin.isOwner(this)) row(box, button("DK को डिवाइस एडमिन बनाएँ") {
            try {
                startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, IronAdmin.cn(this))
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, UiLang.s("DK कवच: कवच कोड के बिना DK अनइंस्टॉल न हो")))
            } catch (e: Exception) { Quiet.note(e); toast("यह फ़ोन डिवाइस एडमिन का पन्ना नहीं खोलता") }
        })
    }

    card("कवच कोड", "कवच बंद करने का कोड — एक ही कोड") { box ->
        val st = status(box)
        st.text = UiLang.s(if (Kavach.isDefaultCode(this)) "अभी का कोड: ${Kavach.DEFAULT_CODE} (डिफ़ॉल्ट) — बदलना हो तो \"कोड बदलें\""
            else "✓ आपका अपना कोड रखा है — ताले में (देखने के लिए फ़ोन का फ़िंगरप्रिंट / फ़ेस / लॉक)")
        if (Kavach.isDefaultCode(this)) row(box, button("कोड बदलें") { kavachNewCode { recreate() } })
        else row(box, button("कोड बदलें") { kavachNewCode { recreate() } }, button("कोड देखें") { kavachShowCode() })
        hint(box, "नया कोड ${KavachRules.CODE_MIN}–${KavachRules.CODE_MAX} अंक का। बदलने के लिए पहले अभी वाला कोड डालें। 5 बार ग़लत कोड = कुछ देर रुकना पड़ेगा।")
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
    var old = ""
    kavachAskCode("पहले अभी वाला कवच कोड") { p -> if (Kavach.check(this, p)) { old = p; Handler(Looper.getMainLooper()).post { fresh(old) }; true } else false }
}

/** कोड देखना = पहले फ़ोन का फ़िंगरप्रिंट / फ़ेस / स्क्रीन लॉक (Android का अपना खाना) */
private fun SettingsActivity.kavachShowCode() {
    if (!Guard.secure(this)) { toast("फ़ोन में स्क्रीन लॉक (PIN / फ़िंगरप्रिंट) नहीं है — पहले फ़ोन का लॉक लगाएँ"); return }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) { toast("इस Android पर कोड देखना नहीं चलता (Android 10 या नया चाहिए)"); return }
    kavachBio()
}

@androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
private fun SettingsActivity.kavachBio() {
    try {
        val b = BiometricPrompt.Builder(this).setTitle(UiLang.s("कवच कोड देखें")).setSubtitle(UiLang.s("फ़ोन का फ़िंगरप्रिंट / फ़ेस / स्क्रीन लॉक"))
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        else { @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true) }
        b.build().authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) {
                val code = Kavach.codeAfterPhoneLock(this@kavachBio)
                val dlg = AlertDialog.Builder(this@kavachBio).setTitle(UiLang.s("कवच कोड"))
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
