package com.dk.assistant

import android.widget.LinearLayout
import com.dk.assistant.callscreen.CallScreen
import com.dk.assistant.callscreen.CallScreenCore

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
        if (!CallScreen.canTell(this)) hint(box, "ध्यान दें: कॉन्टैक्ट पढ़ने की इजाज़त नहीं - DK पता नहीं कर सकता कि नंबर सेव है, इसलिए अपने-आप नहीं उठाएगा (आवाज़-कमांड चलेगी)। ऊपर \"कॉल परमिशन दें\" दबाएँ।")
        hint(box, "कैसे चलता है: Android आम ऐप को कॉल में सीधे आवाज़ डालने नहीं देता, इसलिए DK कॉल उठाकर स्पीकर चालू करता है - DK की आवाज़ स्पीकर से कॉल में जाती है। शांत जगह पर सबसे अच्छा; हर फ़ोन पर एक जैसा नहीं।")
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
