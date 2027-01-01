package com.dk.assistant.agentic

/**
 * 1 जनवरी 2027 (मालिक): "आधार / पैन डाउनलोड में कैप्चा DK खुद भर सकता है, रुक के." कैप्चा दिखे = चित्र लोड होने तक रुको,
 * स्क्रीनशॉट लो (पासवर्ड / पैसे वाला पेज नहीं), AI अक्षर ध्यान से पढ़कर वैसे ही लिखे; गलत निकले = नया कैप्चा लेकर [MAX_TRY] बार तक.
 * pure - JVM test (CaptchaRuleJan01Test).
 */
object CaptchaRule {
    private val WORD = Regex(
        "(captcha|कैप्चा|i'?m not a robot|i am not a robot|मैं रोबोट नहीं|not a robot|verify you are (a )?human|" +
            "enter the (characters|text|code) (shown|you see|in the image|above)|type the (characters|text)|security code|सुरक्षा कोड)",
        RegexOption.IGNORE_CASE
    )
    /** "protected by reCAPTCHA ... Privacy Policy" जैसी सूचना = कैप्चा नहीं */
    private val PASSIVE = Regex("(protected by|privacy policy|terms of service|terms apply)", RegexOption.IGNORE_CASE)

    /** चित्र लोड होने का समय (रुक के) */
    const val LOAD_MS = 1_500L
    const val MAX_TRY = 3

    /** pure: स्क्रीन पर कैप्चा है? */
    fun seen(screen: String): Boolean = screen.lines().any { WORD.containsMatchIn(it) && !PASSIVE.containsMatchIn(it) }

    /** pure: कैप्चा के लिए स्क्रीनशॉट ले सकते हैं? पासवर्ड वाला खाना / पैसे वाला पेज / बैंक = नहीं (पैसे की रोक पहले) */
    fun shotOk(screen: String, pkg: String, hasPasswordField: Boolean): Boolean =
        seen(screen) && !hasPasswordField && !MoneyLock.payPage(screen) && !MoneyLock.moneyApp(pkg) && !OtpRule.bank(screen, pkg)

    /** AI के लिए नोट. [shot] = कैप्चा का स्क्रीनशॉट साथ है */
    fun note(shot: Boolean): String =
        if (shot) "\nCAPTCHA ON SCREEN (screenshot attached): read the captcha characters in the image very carefully (case, similar letters like 0/O, 1/l/I), " +
            "type them EXACTLY into the captcha box, then tap Submit / Send OTP / Verify. If it says wrong captcha, tap the refresh icon next to it, " +
            "wait, and try again (max $MAX_TRY times). Never say it was filled unless the screen moved on. If you cannot read it, say so honestly."
        else "\nCAPTCHA ON SCREEN but no screenshot is available (screen viewing is off). Do not guess. Tell the owner honestly: " +
            "turn on screen viewing, or fill the captcha yourself."
}
