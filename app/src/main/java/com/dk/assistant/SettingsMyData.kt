package com.dk.assistant

import androidx.lifecycle.lifecycleScope
import com.dk.assistant.backend.BackendApi
import com.dk.assistant.backend.BackendConfig
import com.dk.assistant.backend.BackendSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ------------------------------------------------------------ 7 दिसंबर 2026 (मालिक, निजता: DPDP / GDPR - डेटा देखने और मिटाने का हक़)

private fun SettingsActivity.ask(title: String, msg: String, yes: String, go: () -> Unit) {
    androidx.appcompat.app.AlertDialog.Builder(this).setTitle(UiLang.s(title)).setMessage(UiLang.s(msg))
        .setPositiveButton(UiLang.s(yes)) { _, _ -> go() }
        .setNegativeButton(UiLang.s("रहने दें"), null).show()
}

/** Settings → ऐप के बारे में → "मेरा डेटा": सर्वर वाला देखो / मिटाओ, फ़ोन से सब मिटाओ */
internal fun SettingsActivity.myDataCard() {
    card("मेरा डेटा", "आपका डेटा, आपका हक़ — देखें या मिटाएँ") { box ->
        hint(box, "DK सर्वर पर आपकी बातचीत नहीं रहती। सिर्फ़ रोज़ की गिनती, लाइसेंस, लाइव टिकट और कोडिंग-काम की हालत रहती है।")
        row(box, button("सर्वर वाला मेरा डेटा देखें") {
            if (!BackendConfig.ready()) { toast("DK सर्वर जुड़ा नहीं — सर्वर पर आपका कुछ नहीं"); return@button }
            lifecycleScope.launch {
                val t = withContext(Dispatchers.IO) {
                    try { BackendApi.myData(this@myDataCard).toString(2) } catch (e: Exception) { "✗ " + (e.message ?: "नहीं मिला").take(160) }
                }
                androidx.appcompat.app.AlertDialog.Builder(this@myDataCard).setTitle(UiLang.s("सर्वर पर मेरा डेटा"))
                    .setMessage(t)
                    .setPositiveButton(UiLang.s("कॉपी करें")) { _, _ ->
                        (getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                            .setPrimaryClip(android.content.ClipData.newPlainText("DK data", t))
                        toast("कॉपी हो गया")
                    }
                    .setNegativeButton(UiLang.s("बंद"), null).show()
            }
        })
        row(box, button("सर्वर से मेरा डेटा मिटाएँ") {
            if (!BackendConfig.ready()) { toast("DK सर्वर जुड़ा नहीं — सर्वर पर आपका कुछ नहीं"); return@button }
            ask("सर्वर से मेरा डेटा मिटाएँ?", "DK सर्वर पर आपके नाम की रोज़ की गिनती, लाइसेंस का जुड़ाव, लाइव टिकट और कोडिंग-काम की हालत " +
                "उसी पल मिट जाएगी और आप लॉग-आउट हो जाएँगे। लाइसेंस दोबारा डालना पड़ेगा। यह वापस नहीं होगा।", "हाँ, मिटाएँ") {
                lifecycleScope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        try { BackendApi.deleteMe(this@myDataCard).optBoolean("ok") } catch (e: Exception) { DKLog.d("me/delete: ${e.message}"); false }
                    }
                    if (ok) { BackendSession.signOut(this@myDataCard); toast("✓ सर्वर से आपका डेटा मिट गया, आप लॉग-आउट") }
                    else toast("✗ अभी नहीं मिटा — इंटरनेट देखकर फिर कोशिश करें")
                }
            }
        })
        row(box, button("फ़ोन से DK का सारा डेटा मिटाएँ") {
            ask("फ़ोन से सब मिटाएँ?", "सारी API keys, याददाश्त, बातचीत, आवाज़ की पहचान और सेटिंग्स इस फ़ोन से मिट जाएँगी और ऐप बंद होगा। " +
                "पहले \"सर्वर से मेरा डेटा मिटाएँ\" दबाएँ, नहीं तो सर्वर वाला रह जाएगा। यह वापस नहीं होगा।", "हाँ, सब मिटाएँ") {
                val am = getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                if (!am.clearApplicationUserData()) toast("✗ नहीं मिटा — फ़ोन की Settings → Apps → DK → Storage → Clear data")
            }
        })
        hint(box, "उम्र: " + when (AgeGate.state(this)) {
            AgeGate.ADULT -> "18+ बताया"
            AgeGate.MINOR_OK -> "18 से कम (अभिभावक की अनुमति) — रोमांटिक (18+) बंद"
            else -> "अभी नहीं बताई"
        })
    }
}
