package com.dk.assistant.dkkb

import com.dk.assistant.typewriter.TwPrivacy

/**
 * 12 दिसंबर 2026 (मालिक: "OTP डालने वाली जगह पर कीपैड पर सिर्फ़ नंबर आएँ, अक्षर लिखने वाला नहीं"):
 * किस खाने में KB2 सीधे नंबर-पैड ([DkPage.PHONE]) खोले. Android import नहीं -> JVM test.
 *  - ऐप ने खाना नंबर / फ़ोन / तारीख बताया (नंबर-पासवर्ड / PIN भी).
 *  - टेक्स्ट खाना, पर उसका hint / label / नाम OTP / PIN / सत्यापन कोड वाला (कई ऐप OTP खाने को टेक्स्ट बताते हैं).
 *    ईमेल / पासवर्ड (अक्षर वाले) खाने कभी नहीं.
 */
object DkNumPad {
    private val OTP = Regex(
        "(?i)(\\botp\\b|one[\\s-]?time|\\bpasscode\\b|\\bpin\\b|verification\\s*code|security\\s*code|sms\\s*code|confirmation\\s*code|" +
            "\\b[4-8][\\s-]?digit|otp_?code|sms_?otp|ओटीपी|सत्यापन\\s*कोड|पिन)",
    )

    fun wants(inputType: Int, hint: String? = null, label: String? = null, name: String? = null): Boolean {
        val cls = inputType and TwPrivacy.CLASS_MASK
        if (cls == TwPrivacy.CLASS_NUMBER || cls == TwPrivacy.CLASS_PHONE || cls == TwPrivacy.CLASS_DATETIME) return true
        if (cls != TwPrivacy.CLASS_TEXT) return false
        val v = inputType and TwPrivacy.VAR_MASK
        // ईमेल / लिंक / अक्षर वाला पासवर्ड / बहु-पंक्ति = अक्षर ही चाहिए
        if (v == TwPrivacy.VAR_EMAIL || v == TwPrivacy.VAR_WEB_EMAIL || v == TwPrivacy.VAR_URI) return false
        if (v == TwPrivacy.VAR_PASSWORD || v == TwPrivacy.VAR_WEB_PASSWORD || v == TwPrivacy.VAR_VISIBLE_PASSWORD) return false
        if (inputType and TwPrivacy.FLAG_MULTI_LINE != 0) return false
        return listOfNotNull(hint, label, name).any { OTP.containsMatchIn(it) }
    }
}
