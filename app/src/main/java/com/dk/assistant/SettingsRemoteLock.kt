package com.dk.assistant

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.dk.assistant.remotelock.RemoteLock
import com.dk.assistant.remotelock.RemoteLockRules

/**
 * 24 दिसंबर 2026 (मालिक): Settings → सुरक्षा → **DK रिमोट लॉक**.
 * किसी भी फ़ोन से WhatsApp पर "DK LOCK <कोड>" = यह फ़ोन लॉक, "DK UNLOCK <कोड>" = अनलॉक. कोड अपना अलग (4-8 अंक).
 */
internal fun SettingsActivity.secRemoteLock() {
    lateinit var state: TextView
    fun refresh() {
        val miss = RemoteLock.missing(this)
        state.text = UiLang.s(when {
            RemoteLock.on(this) && miss.isEmpty() -> "✓ चालू — किसी भी फ़ोन से WhatsApp पर \"${RemoteLockRules.LOCK_WORD} <कोड>\" / \"${RemoteLockRules.UNLOCK_WORD} <कोड>\""
            RemoteLock.on(this) -> "⚠️ चालू, पर बाकी है: " + miss.joinToString(", ")
            miss.isEmpty() -> "✗ बंद — सब तैयार है, बस स्विच चालू करें"
            else -> "✗ बंद — पहले: " + miss.joinToString(", ")
        })
    }

    card(RemoteLockRules.NAME, "किसी भी फ़ोन से WhatsApp पर मैसेज भेजकर यह फ़ोन लॉक / अनलॉक करें") { box ->
        state = status(box)
        val sw = switch(box, "${RemoteLockRules.NAME} चालू", RemoteLock.on(this))
        sw.setOnCheckedChangeListener { b, on ->
            if (on && !RemoteLock.hasCode(this)) {
                b.isChecked = false; toast("पहले नीचे \"रिमोट लॉक कोड\" रखें"); refresh(); return@setOnCheckedChangeListener
            }
            RemoteLock.setOn(this, on); refresh()
        }
        hint(box, "कैसे: किसी भी फ़ोन से इस फ़ोन के WhatsApp पर भेजें —\n" +
            "• \"${RemoteLockRules.LOCK_WORD} 4826\" → स्क्रीन लॉक\n" +
            "• \"${RemoteLockRules.UNLOCK_WORD} 4826\" → फ़ोन अनलॉक\n" +
            "(4826 की जगह आपका रिमोट लॉक कोड। \"dklock 4826\", \"Dk Lock 4826\", \"डीके लॉक 4826\" भी चलेगा।) " +
            "काम होते ही DK उसी चैट में जवाब देगा — \"फ़ोन लॉक कर दिया\" / \"अनलॉक कर दिया\"। " +
            "ग़लत कोड = कोई जवाब नहीं; ${RemoteLockRules.MAX_WRONG} बार ग़लत = वह नंबर 1 घंटा अनदेखा। ग्रुप के मैसेज नहीं। " +
            "कोड वाला मैसेज DK न बोलकर पढ़ता है, न याद रखता है।")
        val nc = switch(box, "लॉक बिना कोड भी (सिर्फ़ \"${RemoteLockRules.LOCK_WORD}\")", RemoteLock.lockNoCode(this))
        nc.setOnCheckedChangeListener { _, v -> RemoteLock.setLockNoCode(this, v) }
        hint(box, "चालू = सिर्फ़ \"${RemoteLockRules.LOCK_WORD}\" लिखकर भी फ़ोन लॉक हो जाएगा (कोई भी भेजे तो बस लॉक होगा — खुलेगा नहीं)। " +
            "अनलॉक के लिए कोड हमेशा ज़रूरी।")
        refresh()
    }

    card("रिमोट लॉक कोड", "फ़ोन के PIN से अलग अपना कोड — मैसेज में यही लिखें") { box ->
        val st = status(box)
        st.text = UiLang.s(if (RemoteLock.hasCode(this)) "✓ कोड रखा है (ताले में — कहीं दिखता नहीं)" else "✗ अभी कोई कोड नहीं")
        row(box, button(if (RemoteLock.hasCode(this)) "कोड बदलें" else "कोड रखें") { remoteNewCode { recreate() } })
        hint(box, "कोड ${RemoteLockRules.CODE_MIN}–${RemoteLockRules.CODE_MAX} अंक का। बदलने के लिए पहले पुराना कोड डालें। " +
            "फ़ोन का स्क्रीन-लॉक PIN यहाँ मत डालिए — कोई और कोड रखिए।")
    }

    card("रिमोट लॉक के लिए ज़रूरी", "WhatsApp पढ़ना • Accessibility • अनलॉक के लिए फ़ोन का PIN") { box ->
        val ok = { b: Boolean -> if (b) "✓" else "✗" }
        val pin = PhoneLockStore.hasSecret(this)
        hint(box, "${ok(DKNotifListener.enabled(this))} Notification access — WhatsApp का मैसेज पढ़ने के लिए\n" +
            "${ok(DKAccessibilityService.instance != null)} DK की Accessibility — स्क्रीन लॉक / अनलॉक करने के लिए\n" +
            "${ok(pin)} फ़ोन का PIN / पैटर्न DK में सेव — अनलॉक के लिए (लॉक के लिए ज़रूरी नहीं)")
        row(box, button("Notification access") { DKNotifListener.openSettings(this) },
            button("फ़ोन का PIN सेव") { startActivity(Intent(this, SettingsActivity::class.java).putExtra("section", "phonelock")) })
    }
}

/** नया कोड: (पुराना कोड) → नया → दोबारा */
private fun SettingsActivity.remoteNewCode(done: () -> Unit) {
    fun pad(title: String, onCode: (NeonPinPad, TextView, AlertDialog, String) -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(com.dk.assistant.ui.ClayTheme.t.surface); val p = (16 * dp).toInt(); setPadding(p, p, p, p)
        }
        val msg = TextView(this).apply { text = UiLang.s(title); setTextColor(com.dk.assistant.ui.ClayTheme.t.sub); textSize = 15f; gravity = Gravity.CENTER }
        box.addView(msg)
        val pp = NeonPinPad(this, maxLen = RemoteLockRules.CODE_MAX)
        box.addView(pp, LinearLayout.LayoutParams((280 * dp).toInt(), -2))
        val dlg = AlertDialog.Builder(this).setView(box).setNegativeButton(UiLang.s("रद्द करें"), null).create()
        pp.onDone = { p -> onCode(pp, msg, dlg, p) }
        dlg.show()
    }
    fun fresh(old: String?) {
        var first = ""
        pad("नया रिमोट लॉक कोड (${RemoteLockRules.CODE_MIN}–${RemoteLockRules.CODE_MAX} अंक), फिर OK") { pp, msg, dlg, p ->
            when {
                first.isEmpty() && !RemoteLockRules.codeOk(p) -> { msg.text = UiLang.s("${RemoteLockRules.CODE_MIN}–${RemoteLockRules.CODE_MAX} अंक डालें"); pp.reject() }
                first.isEmpty() && AppLockRules.weakPin(p) -> { msg.text = UiLang.s("बहुत आसान (1111 / 1234) — दूसरा डालें"); pp.reject() }
                first.isEmpty() -> { first = p; msg.text = UiLang.s("वही कोड दोबारा डालें") }
                p != first -> { first = ""; msg.text = UiLang.s("✗ दोनों अलग — फिर से नया कोड"); pp.reject() }
                else -> {
                    val err = RemoteLock.setCode(this, p, old)
                    if (err != null) { msg.text = UiLang.s(err); pp.reject() }
                    else { pp.grant(); dlg.dismiss(); toast("✓ रिमोट लॉक कोड रखा"); done() }
                }
            }
        }
    }
    if (!RemoteLock.hasCode(this)) { fresh(null); return }
    var tries = 0
    pad("पहले अभी वाला रिमोट लॉक कोड") { pp, msg, dlg, p ->
        when {
            RemoteLock.check(this, p) -> { pp.grant(); dlg.dismiss(); Handler(Looper.getMainLooper()).post { fresh(p) } }
            ++tries >= RemoteLockRules.MAX_WRONG -> { dlg.dismiss(); toast("बहुत बार ग़लत — बाद में कोशिश करें") }
            else -> { msg.text = UiLang.s("✗ ग़लत कोड"); pp.reject() }
        }
    }
}
