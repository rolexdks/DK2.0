package com.dk.assistant.agentic

/**
 * 1 जनवरी 2027 (मालिक, एजेंटिक चरण 6 - निजी जानकारी): Aadhaar, PAN, OTP और खाते के अंक मॉडल को भेजने से पहले छिपाओ
 * (screenshot में भी - ऐसी स्क्रीन का चित्र जाता ही नहीं, [privateShot]); log में कभी नहीं ([com.dk.assistant.DKLog.d] भी इसी से).
 *
 * जड़ (चरण 1): [com.dk.assistant.agent.core.AppAgent.mask] सिर्फ़ 12-19 अंक (कार्ड) और "OTP" वाली लाइन के अंक छिपाता था -
 * PAN नहीं, "A/c XX1234" / खाता नंबर नहीं, और DK का खुद भरा OTP अगली स्क्रीन में (बिना "OTP" शब्द वाले खाने में) मॉडल तक जाता था.
 * pure - JVM test (RedactJan01Test).
 */
object Redact {
    const val DOTS = "••••"

    /** DK ने अभी जो OTP भरा - सिर्फ़ उसे छिपाने के लिए, थोड़ी देर (कहीं सहेजा नहीं, ऐप बंद = गया) */
    private const val HIDE_MS = 15 * 60_000L
    private val hidden = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun hide(secret: String, now: Long = System.currentTimeMillis()) {
        if (secret.length >= 4) hidden[secret] = now + HIDE_MS
    }

    private fun live(now: Long): List<String> {
        hidden.entries.removeIf { it.value < now }
        return hidden.keys.toList()
    }

    private val CARD_OR_AADHAAR = Regex("(?<![\\d])(?:\\d[ -]?){11,18}\\d(?![\\d])")
    private val PAN = Regex("(?<![A-Za-z0-9])[A-Za-z]{5}\\d{4}[A-Za-z](?![A-Za-z0-9])")
    private val VID = Regex("(?<![\\d])\\d{4}\\s\\d{4}\\s\\d{4}\\s\\d{4}(?![\\d])")
    /** इस लाइन में खाता / आधार / OTP / कार्ड जैसी बात = उसके 4+ अंक छिपाओ */
    private val SECRET_LINE = Regex(
        "(\\botp\\b|ओटीपी|one[ -]?time|verification code|passcode|\\bpin\\b(?!\\s?code)|\\bm-?pin\\b|पिन(?! ?कोड)|cvv|\\bcards?\\b|कार्ड|\\ba/c\\b|account|खाता|ifsc|aadhaa?r|आधार|" +
            "\\bpan\\b|पैन|\\buan\\b|\\bvid\\b|passport|पासपोर्ट|password|पासवर्ड)",
        RegexOption.IGNORE_CASE
    )
    private val DIGITS4 = Regex("(?<![\\d])\\d[\\d -]{2,}\\d(?![\\d])")
    private val MASKED_AC = Regex("(?i)(x{2,}|\\*{2,})\\d{3,6}")

    /** pure: मॉडल / log जाने वाले text से निजी अंक हटाओ (बाकी वैसा ही). [now] = भरे हुए OTP कब तक छिपें */
    fun text(s: String, now: Long = System.currentTimeMillis()): String {
        if (s.isEmpty() || s.none { it.isDigit() }) return s
        var t = s
        for (h in live(now)) t = t.replace(h, DOTS)
        t = VID.replace(t, DOTS)
        t = CARD_OR_AADHAAR.replace(t, DOTS)
        t = PAN.replace(t) { m -> if (m.value.any { it.isLowerCase() } && m.value.any { it.isUpperCase() }) m.value else DOTS }
        t = MASKED_AC.replace(t, DOTS)
        if (SECRET_LINE.containsMatchIn(t)) t = t.lines().joinToString("\n") { l ->
            if (SECRET_LINE.containsMatchIn(l)) DIGITS4.replace(l) { m -> if (m.value.count { it.isDigit() } >= 4) DOTS else m.value } else l
        }
        return t
    }

    /** चित्र रोकने वाले शब्द - "My Account" / "Cards" जैसे आम मेनू नहीं (वरना हर ऐप में चित्र बंद); पासवर्ड वाला खाना AppAgent खुद देखता है */
    private val SHOT_LINE = Regex(
        "(\\botp\\b|ओटीपी|one[ -]?time password|verification code|aadhaa?r|आधार|\\bpan (card|number|no)\\b|पैन (कार्ड|नंबर)|\\ba/c\\b|" +
            "account (no|number)|खाता (नंबर|संख्या)|ifsc|cvv|card number|upi pin|\\bmpin\\b|passport no|पासपोर्ट नंबर)",
        RegexOption.IGNORE_CASE
    )

    /** pure: इस स्क्रीन का चित्र (screenshot) मॉडल को नहीं जाना चाहिए? (आधार / PAN / खाता / OTP / भरा हुआ OTP) */
    fun privateShot(screen: String, now: Long = System.currentTimeMillis()): Boolean =
        SHOT_LINE.containsMatchIn(screen) || PAN.containsMatchIn(screen) || CARD_OR_AADHAAR.containsMatchIn(screen) || live(now).any { screen.contains(it) }

    /** log वाली सख़्त लाइन (समय / गिनती जैसे आम अंक नहीं छिपते) */
    private val LOG_LINE = Regex("(\\botp\\b|ओटीपी|aadhaa?r|आधार|\\ba/c\\b|account (no|number)|खाता|cvv|upi pin|\\bmpin\\b)", RegexOption.IGNORE_CASE)

    /** pure: DK log (फ़ाइल / logcat / Inspector) में जाने से पहले - भरा OTP, आधार / कार्ड, PAN, खाता / OTP वाली लाइन के अंक */
    fun log(s: String, now: Long = System.currentTimeMillis()): String {
        if (s.isEmpty() || s.none { it.isDigit() }) return s   // अंक ही नहीं = कुछ छिपाना नहीं (log तेज़ रहे)
        var t = s
        for (h in live(now)) t = t.replace(h, DOTS)
        t = VID.replace(t, DOTS)
        t = CARD_OR_AADHAAR.replace(t, DOTS)
        t = PAN.replace(t) { m -> if (m.value.any { it.isLowerCase() } && m.value.any { it.isUpperCase() }) m.value else DOTS }
        t = MASKED_AC.replace(t, DOTS)
        if (LOG_LINE.containsMatchIn(t)) t = t.lines().joinToString("\n") { l ->
            if (LOG_LINE.containsMatchIn(l)) DIGITS4.replace(l) { m -> if (m.value.count { it.isDigit() } >= 4) DOTS else m.value } else l
        }
        return t
    }
}
