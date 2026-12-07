package com.dk.assistant

import android.app.Activity
import android.content.Context

/**
 * 7 दिसंबर 2026 (मालिक, निजता - भारत DPDP: 18 से कम = माता-पिता की अनुमति): पहली बार एक ही बार पूछो "18+ हैं?".
 *  - हाँ = [ADULT]. नहीं → "माता-पिता / अभिभावक की अनुमति है?" हाँ = [MINOR_OK] (रोमांटिक 18+ हमेशा बंद), नहीं = ऐप बंद.
 *  - जवाब फ़ोन में ही ([PREF]), कहीं नहीं भेजा जाता. pure हिस्सा JVM test में ([AgeGateTest]).
 */
object AgeGate {
    const val PREF = "dk_age_gate"
    const val ADULT = "adult"
    const val MINOR_OK = "minor_ok"

    /** अभी पूछना है? (कोई पक्का जवाब नहीं) */
    fun needsAsk(v: String?): Boolean = v != ADULT && v != MINOR_OK

    /** 18 से कम (अभिभावक की अनुमति से) = रोमांटिक (18+) कभी नहीं */
    fun isMinor(v: String?): Boolean = v == MINOR_OK

    // ---- Android
    fun state(c: Context): String = try { Prefs.str(c, PREF, "") } catch (_: Exception) { "" }
    fun minor(c: Context): Boolean = isMinor(state(c))

    fun save(c: Context, v: String) {
        Prefs.edit(c) { putString(PREF, v) }
        if (v == MINOR_OK) RomanticPersona.disable(c, minor = true)
    }

    /** जवाब नहीं दिया हो तो पूछो (बीच में बंद नहीं होता). @return true = पूछा */
    fun ensure(a: Activity): Boolean {
        if (!needsAsk(state(a)) || a.isFinishing) return false
        androidx.appcompat.app.AlertDialog.Builder(a)
            .setTitle(UiLang.s("आपकी उम्र"))
            .setMessage(UiLang.s("क्या आपकी उम्र 18 साल या उससे ज़्यादा है? (यह जवाब सिर्फ़ आपके फ़ोन में रहता है)"))
            .setCancelable(false)
            .setPositiveButton(UiLang.s("हाँ, मैं 18+ हूँ")) { _, _ -> save(a, ADULT) }
            .setNegativeButton(UiLang.s("नहीं")) { _, _ -> askParent(a) }
            .show()
        return true
    }

    private fun askParent(a: Activity) {
        if (a.isFinishing) return
        androidx.appcompat.app.AlertDialog.Builder(a)
            .setTitle(UiLang.s("माता-पिता / अभिभावक की अनुमति"))
            .setMessage(UiLang.s("18 साल से कम उम्र में DK सिर्फ़ माता-पिता या अभिभावक की अनुमति से इस्तेमाल करें। " +
                "अनुमति हो तो रोमांटिक (18+) मोड हमेशा बंद रहेगा। क्या उन्होंने अनुमति दी है?"))
            .setCancelable(false)
            .setPositiveButton(UiLang.s("हाँ, अनुमति है")) { _, _ -> save(a, MINOR_OK) }
            .setNegativeButton(UiLang.s("नहीं")) { _, _ -> a.finishAffinity() }
            .show()
    }
}
