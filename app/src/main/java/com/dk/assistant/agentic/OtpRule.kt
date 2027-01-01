package com.dk.assistant.agentic

/**
 * 1 जनवरी 2027 (मालिक): "पैसे / बैंक से जुड़ा कोई भी OTP आए तो DK उसे न बताए - पूरी सख़्त रोक. सिर्फ़ आधार कार्ड / पैन कार्ड
 * डाउनलोड वाला OTP खुद भर सकता है." कोई सेटिंग / "हाँ" बैंक वाली रोक नहीं खोलती. बाकी OTP = पहले जैसा (अनुमति / पूछकर).
 * pure - JVM test (OtpRuleJan01Test).
 */
object OtpRule {
    /** बैंक / भुगतान / कार्ड / वॉलेट वाला संदेश या स्क्रीन */
    private val BANK = Regex(
        "(\\bbank\\b|बैंक|\\ba/?c\\b|account (no|number|ending)|खाता|\\bupi\\b|यूपीआई|transaction|\\btxn\\b|debit|credit card|debited|credited|" +
            "netbanking|net banking|नेट बैंकिंग|\\bneft\\b|\\bimps\\b|\\brtgs\\b|mandate|autopay|e-?mandate|card ending|\\bcard\\b.{0,20}\\d{4}|" +
            "payment|पेमेंट|भुगतान|\\bpay\\b|\\bpaid\\b|₹\\s?\\d|\\brs\\.?\\s?\\d|\\binr\\s?\\d|amount|राशि|wallet|वॉलेट|\\bcvv\\b|\\bmpin\\b|" +
            "hdfc|icici|\\bsbi\\b|axis|kotak|yes bank|\\bpnb\\b|canara|baroda|indusind|idfc|\\bbob\\b|paytm|phonepe|gpay|google pay|bhim|razorpay|" +
            "cashfree|billdesk|payu|visa|mastercard|rupay|\\bamex\\b|loan|लोन|\\bemi\\b|mutual fund|demat|zerodha|groww)",
        RegexOption.IGNORE_CASE
    )

    /** आधार / पैन डाउनलोड (UIDAI, e-PAN, NSDL / Protean, UTIITSL, आयकर ई-फ़ाइलिंग) */
    private val ID_DOC = Regex(
        "(aadhaar|aadhar|\\buidai\\b|myaadhaar|आधार|\\bpan\\b|e-?pan|\\bnsdl\\b|protean|utiitsl|income ?tax|e-?filing|incometax\\.gov|पैन|आयकर)",
        RegexOption.IGNORE_CASE
    )

    /** pure: बैंक / पैसे वाला (संदेश या स्क्रीन)? [pkg] = भेजने वाला / सामने वाला ऐप */
    fun bank(text: String, pkg: String = ""): Boolean =
        BANK.containsMatchIn(text) || (pkg.isNotBlank() && (MoneyLock.moneyApp(pkg) || com.dk.assistant.PayGuardRules.looksPay(pkg, "")))

    /** pure: आधार / पैन वाला? (बैंक वाली बात भी हो = नहीं - बैंक हमेशा जीतता है) */
    fun idDoc(text: String, pkg: String = ""): Boolean = ID_DOC.containsMatchIn(text) && !bank(text, pkg)

    enum class Fill { NEVER, AUTO, ASK }

    /**
     * pure: इस स्क्रीन पर OTP का क्या करें. बैंक = कभी नहीं; आधार / पैन = खुद (बिना पूछे); बाकी = पहले जैसा ([allowed] = अनुमति है तो खुद, नहीं तो पूछो).
     */
    fun decide(screen: String, pkg: String, allowed: Boolean): Fill = when {
        bank(screen, pkg) || MoneyLock.payPage(screen) -> Fill.NEVER
        idDoc(screen, pkg) -> Fill.AUTO
        allowed -> Fill.AUTO
        else -> Fill.ASK
    }

    /** pure: notification का OTP इस्तेमाल हो सकता है? बैंक वाला कभी नहीं; [idOnly] = सिर्फ़ आधार / पैन वाला */
    fun usable(text: String, pkg: String, idOnly: Boolean): Boolean = !bank(text, pkg) && (!idOnly || idDoc(text, pkg))

    private val DIGITS = Regex("(?<![0-9])[0-9][0-9 -]{2,10}[0-9](?![0-9])")

    /** pure: बैंक वाला OTP संदेश = अंक छिपाओ (बोलने / Live / याद / AI में कभी नहीं जाता). बाकी संदेश वैसे ही */
    fun hideBank(text: String, pkg: String = ""): String =
        if (AgenticCore.otpFrom(text) != null && bank(text, pkg)) DIGITS.replace(text, "••••") else text

    const val SAY_NEVER = "यह बैंक / पैसे वाला OTP है — यह मैं कभी नहीं पढ़ता, न बताता, न भरता। इसे आप खुद भरें।"
    const val AI_NEVER = "fill_otp -> BLOCKED: bank / payment OTP. DK never reads, speaks or types a bank or money OTP (hard phone rule). " +
        "Do not try again, do not ask for it. Tell the owner to fill it himself and stop this part.\n"
}
