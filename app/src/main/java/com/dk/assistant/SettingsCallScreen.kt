package com.dk.assistant

import android.widget.LinearLayout
import com.dk.assistant.callscreen.CallScreen
import com.dk.assistant.callscreen.CallScreenCore
import com.dk.assistant.callscreen.CallTap
import com.dk.assistant.callscreen.CallTapCore

/** 19 दिसंबर 2026 (मालिक): डीके कॉलर आईडी - चालू/बंद (शुरू में बंद), घंटी कितनी देर बजती है, सहेजे संदेश */
internal fun SettingsActivity.callScreenCard() {
    card("डीके कॉलर आईडी (कॉल स्क्रीनिंग)", "DK आपका डिजिटल असिस्टेंट बनकर कॉल उठाए, पूछे क्या काम है, ज़रूरी हो तो आपसे जोड़े, नहीं तो संदेश ले") { box ->
        flagSwitch(box, "डीके कॉलर आईडी चालू", com.dk.assistant.plus.FeatureFlags.CALL_SCREEN)
        val owner = CallScreenCore.ownerWho(Prefs.userName(this))
        hint(box, "उठाते ही DK कहेगा: \"${CallScreenCore.greeting(Prefs.userName(this))}\"" +
            if (owner.isBlank()) " (Settings में अपना नाम लिखें तो DK आपका नाम लेकर बोलेगा)" else "")
        hint(box, "अनजान नंबर: घंटी शुरू होने के ${CallScreenCore.UNKNOWN_PICK_MS / 1000} सेकंड में DK उठाएगा। सेव कॉन्टैक्ट: घंटी बजने देगा; आप न उठाएँ तो घंटी कटने से करीब ${CallScreenCore.BEFORE_END_SEC} सेकंड पहले उठाकर संदेश लेगा। घंटी के समय बोलें \"डीके, कॉल उठाकर बात करो\" = तुरंत।")
        hint(box, "डिलीवरी या ज़रूरी बात = \"कृपया रुकिए, मैं आपको जोड़ रहा हूँ\", फिर फ़ोन ज़ोर से काँपेगा और सूचना आएगी - फ़ोन उठाकर बात करें (कॉल चालू रहती है)। सामान्य / स्पैम = \"अभी व्यस्त हैं\", संदेश लेकर कॉल ख़त्म।")
        hint(box, "DK अपनी तरफ़ से कोई जानकारी नहीं देता - न आप कहाँ हैं, न कब फ़्री, न पता, न OTP / PIN। सिर्फ़ SIM कॉल; WhatsApp वगैरह की कॉल पहले जैसी।")
        callScreenPermsAndRoute(box)
        label(box, "आपके फ़ोन पर घंटी कितनी देर बजती है (कैरियर पर निर्भर)")
        val secs = CallScreenCore.RING_SECS.map { it.toString() to "$it सेकंड" }
        radios(box, secs, CallScreen.ringSec(this).toString(), 7250)
            .setOnCheckedChangeListener { _, id -> CallScreenCore.RING_SECS.getOrNull(id - 7250)?.let { CallScreen.setRingSec(this, it); toast("सेव कॉन्टैक्ट: ${CallScreenCore.savedPickMs(it) / 1000} सेकंड बाद DK उठाएगा") } }
        label(box, "हाल के कॉल संदेश (फ़ोन पर ही)")
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun refresh() {
            list.removeAllViews()
            val all = CallScreen.all(this)
            if (all.isEmpty()) hint(list, "अभी कोई संदेश नहीं।")
            val fmt = java.text.SimpleDateFormat("d MMM, h:mm a", java.util.Locale("hi", "IN"))
            all.sortedByDescending { it.at }.take(10).forEach { hint(list, "${fmt.format(java.util.Date(it.at))} • ${CallScreenCore.ownerNote(it)}") }
        }
        box.addView(list)
        row(box, button("सारे संदेश मिटाएँ") { CallScreen.clear(this); toast("कॉल संदेश मिटा दिए"); refresh() })
        refresh()
    }
}

/**
 * 20 दिसंबर 2026 (मालिक: "कॉन्टैक्ट का परमिशन देने का ऑप्शन नहीं है"; "DK की आवाज़ सीधे कॉलर तक जाए"):
 * इसी कार्ड में इजाज़तें (कॉल / कॉन्टैक्ट / माइक) और कॉल का सीधा रास्ता (Shizuku) - हालत + बटन.
 */
private fun SettingsActivity.callScreenPermsAndRoute(box: LinearLayout) {
    val status = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun granted(p: String) = androidx.core.content.ContextCompat.checkSelfPermission(this, p) == android.content.pm.PackageManager.PERMISSION_GRANTED
    fun refresh() {
        status.removeAllViews()
        val contacts = CallScreen.canTell(this)
        val phone = granted(android.Manifest.permission.READ_PHONE_STATE) && granted(android.Manifest.permission.ANSWER_PHONE_CALLS)
        val mic = granted(android.Manifest.permission.RECORD_AUDIO)
        hint(status, "इजाज़तें: कॉन्टैक्ट ${if (contacts) "✓" else "✗"} • कॉल उठाना ${if (phone) "✓" else "✗"} • माइक ${if (mic) "✓" else "✗"}" +
            if (contacts && phone) "" else " - नीचे \"कॉल व कॉन्टैक्ट की इजाज़त दें\" दबाइए (बिना कॉन्टैक्ट के DK नहीं जानता कि नंबर सेव है, इसलिए अपने-आप नहीं उठाएगा)।")
        val r = CallTap.ready(this)
        hint(status, "DK की आवाज़ सीधे कॉल में: ${CallTapCore.hint(r)}")
        CallTap.lastProbe(this).takeIf { it.isNotBlank() && r != CallTapCore.Ready.READY }?.let { hint(status, "पिछली जाँच: $it") }
        if (r != CallTapCore.Ready.READY && CallTap.speakerMode(this))
            hint(status, "अभी पुराना स्पीकर वाला तरीका चालू है - ज़्यादातर फ़ोन पर कॉलर को DK की आवाज़ नहीं पहुँचती।")
        if (r != CallTapCore.Ready.READY && !CallTap.speakerMode(this))
            hint(status, "जब तक यह तैयार न हो, DK अपने-आप कॉल नहीं उठाएगा (पहले वह उठाकर चुप रहता और ~20 सेकंड में कॉल कट जाती थी)।")
    }
    box.addView(status)
    refresh()
    row(box, button("कॉल व कॉन्टैक्ट की इजाज़त दें") {
        val need = (CallManager.PERMS + android.Manifest.permission.RECORD_AUDIO).filter { p -> !granted(p) }
        if (need.isEmpty()) { toast("सारी इजाज़तें पहले से हैं"); refresh() }
        else {
            // पहले "फिर कभी न पूछें" चुना हो तो Android डिब्बा नहीं दिखाता - तब ऐप की सेटिंग खोलो
            val blocked = need.all { p -> !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(this, p) } &&
                getSharedPreferences("dk_call_screen", android.content.Context.MODE_PRIVATE).getBoolean("perm_asked", false)
            getSharedPreferences("dk_call_screen", android.content.Context.MODE_PRIVATE).edit().putBoolean("perm_asked", true).apply()
            if (blocked) openAppDetails() else androidx.core.app.ActivityCompat.requestPermissions(this, need.toTypedArray(), 12)
        }
    }, button("ऐप सेटिंग खोलें") { openAppDetails() })
    label(box, "कॉल का सीधा रास्ता (Shizuku से - Android 13+)")
    hint(box, "Android आम ऐप को कॉल में आवाज़ डालने नहीं देता। Shizuku (मुफ़्त ऐप, फ़ोन पर ही, बिना PC) से DK एक छोटा सिस्टम-मददगार चलाता है: DK की आवाज़ सीधे कॉलर के फ़ोन में, कॉलर की आवाज़ सीधे DK तक - आपके फ़ोन के स्पीकर / ईयरपीस से कुछ नहीं बजेगा। फ़ोन बंद-चालू होने पर Shizuku दोबारा Start करना पड़ता है।")
    row(box, button("जाँचें") {
        val st = try { SecureGrant.state(this) } catch (_: Throwable) { SecureGrantRules.Shz.NOT_INSTALLED }
        fun runProbe() = Thread {
            val txt = try { CallTap.probe(this) } catch (e: Throwable) { e.message ?: "गलती" }
            runOnUiThread { toast(txt.take(120)); refresh() }
        }.apply { isDaemon = true }.start()
        when (st) {
            SecureGrantRules.Shz.NO_PERMISSION -> SecureGrant.askShizuku { ok -> runOnUiThread { if (ok) runProbe() else { toast("Shizuku की इजाज़त नहीं मिली"); refresh() } } }
            SecureGrantRules.Shz.READY -> { toast("जाँच रहा हूँ…"); runProbe() }
            else -> { toast(SecureGrantRules.hint(st).take(120)); refresh() }
        }
    }, button("Shizuku लो / खोलें") {
        val pkg = SecureGrantRules.SHIZUKU_PKG
        val open = packageManager.getLaunchIntentForPackage(pkg)
        try {
            startActivity(open ?: android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$pkg")))
        } catch (_: Exception) {
            try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))) } catch (e: Exception) { toast("Play Store नहीं खुला") }
        }
    })
    val sw = switch(box, "पुराना स्पीकर वाला तरीका (सीधा रास्ता न हो तब)", CallTap.speakerMode(this))
    sw.setOnCheckedChangeListener { _, on -> CallTap.setSpeakerMode(this, on); refresh() }
    hint(box, "स्पीकर वाला तरीका: DK कॉल उठाकर अपनी आवाज़ आपके फ़ोन के स्पीकर पर बजाता है। ज़्यादातर फ़ोन की गूँज-रोक (echo cancel) उसे कॉल से काट देती है - कॉलर को सुनाई नहीं देता। शुरू में बंद।")
}

private fun SettingsActivity.openAppDetails() {
    try {
        startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName"))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        toast("\"Permissions / अनुमतियाँ\" में कॉन्टैक्ट, फ़ोन और माइक्रोफ़ोन चालू कीजिए")
    } catch (e: Exception) { toast("सेटिंग नहीं खुली") }
}
