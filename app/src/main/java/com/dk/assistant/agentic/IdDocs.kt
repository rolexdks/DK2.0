package com.dk.assistant.agentic

/**
 * 2 जनवरी 2027 (मालिक: "आधार कार्ड डाउनलोड नहीं करती. सिर्फ़ बैंक से जुड़े काम और उसके OTP के लिए मना करे. आधार, पैन कार्ड ऑफ़िशियल
 * वेबसाइट से डाउनलोड करके दे सकता है - आधार / मोबाइल नंबर दिया जाएगा, OTP उसी फ़ोन में आए तो खुद भरे, दूसरा नंबर हो तो पूछे
 * 'OTP क्या है', फिर भरकर डाउनलोड करे. पैन का नंबर दिया जाए तो नंबर से डाउनलोड करे").
 * जड़: (1) मास्टर एजेंट "आधार ... दे दो" को "निजी जानकारी भेजना" मानकर रोक देता था, (2) हर एजेंट नियम में "पहचान / OTP / CAPTCHA
 * वाली स्क्रीन पर रुको", (3) PAN की ऑफ़िशियल साइट का रास्ता ही नहीं था. बैंक / पैसे वाली रोक जस की तस ([OtpRule], [MoneyLock]).
 * नंबर कभी याद / लॉग में नहीं ([com.dk.assistant.Sensitive]). pure - JVM test.
 */
object IdDocs {
    enum class Doc { AADHAAR, PAN }

    private val AADHAAR = Regex("(?i)(aadhaa?r|adhaa?r|\\buidai\\b|आधार)")
    private val PAN = Regex("(?i)(\\bpan\\b|\\be-?pan\\b|पैन|पेन\\s*कार्ड)")
    private val GET = Regex("(?i)(download|डाउनलोड|निकाल|निकालो|निकाल\\s*दो|ले\\s*आओ|दे\\s*दो|दे\\s*सकते|चाहिए|\\bget\\b|\\bprint\\b|प्रिंट|\\bpdf\\b|पीडीएफ|e-?aadhaa?r|ई-?आधार|e-?pan|ई-?पैन)")

    private val SHARE = Regex("(?i)(भेज|\\bsend\\b|\\bshare\\b|शेयर|whatsapp|व्हाट्सएप|किसी\\s*को|उसको|उसे\\s*दे|को\\s*दे\\s*दो|forward|बता\\s*दो)")

    /** pure: आधार / पैन डाउनलोड वाला काम? बैंक / पैसे वाली बात साथ हो = नहीं (बैंक हमेशा जीतता है) */
    fun asks(cmd: String): Doc? {
        val c = cmd.trim()
        if (c.isBlank() || !GET.containsMatchIn(c) || OtpRule.bank(c) || MoneyLock.asksMoney(c)) return null
        if (SHARE.containsMatchIn(c) && !Regex("(?i)(download|डाउनलोड)").containsMatchIn(c)) return null   // "आधार नंबर उसको भेज दो" = डाउनलोड नहीं
        return when {
            AADHAAR.containsMatchIn(c) && !Regex("(?i)(पैन|\\bpan\\b)").containsMatchIn(c) -> Doc.AADHAAR
            PAN.containsMatchIn(c) -> Doc.PAN
            AADHAAR.containsMatchIn(c) -> Doc.AADHAAR
            else -> null
        }
    }

    private val AADHAAR_NO = Regex("(?<!\\d)(\\d{4}[\\s-]?\\d{4}[\\s-]?\\d{4})(?!\\d)")
    private val PAN_NO = Regex("(?i)(?<![a-z0-9])([a-z]{5}\\d{4}[a-z])(?![a-z0-9])")
    private val MOBILE = Regex("(?<!\\d)(?:\\+?91[\\s-]?)?([6-9]\\d{4}[\\s-]?\\d{5})(?!\\d)")

    /** pure: बात में 12 अंकों वाला आधार नंबर है? */
    fun hasAadhaarNo(cmd: String): Boolean = AADHAAR_NO.containsMatchIn(com.dk.assistant.agent.master.FormRules.ascii(cmd))

    /** pure: बात में PAN नंबर (ABCDE1234F) है? */
    fun hasPanNo(cmd: String): Boolean = PAN_NO.containsMatchIn(cmd)

    /** pure: बात में मोबाइल नंबर है? (आधार का 12 अंकों वाला नंबर मोबाइल नहीं) */
    fun hasMobile(cmd: String): Boolean = MOBILE.findAll(com.dk.assistant.agent.master.FormRules.ascii(cmd)).any { m -> m.groupValues[1].count { it.isDigit() } == 10 }

    /** pure: लॉग के लिए - आधार / पैन / मोबाइल / लंबे नंबर छिपाकर (बाकी बात वैसी ही) */
    fun mask(s: String): String = PAN_NO.replace(Regex("(?<!\\d)\\d[\\d\\s-]{7,20}\\d(?!\\d)").replace(s) { m ->
        if (m.value.count { it.isDigit() } >= 8) "XXXX" + m.value.filter { it.isDigit() }.takeLast(2) else m.value }, "XXXXX")

    /** ऑफ़िशियल साइटें (बस यही) */
    const val AADHAAR_URL = "https://myaadhaar.uidai.gov.in/genricDownloadAadhaar"
    const val PAN_URL = "https://eportal.incometax.gov.in/iec/foservices/#/pre-login/instant-e-pan"
    const val PAN_PROTEAN = "https://onlineservices.proteantech.in/paam/requestAndDownloadEPAN.html"
    const val PAN_UTI = "https://www.pan.utiitsl.com/PAN_ONLINE/ePANCard"

    private val OFFICIAL = listOf("uidai.gov.in", "incometax.gov.in", "proteantech.in", "utiitsl.com", "nsdl.com", "egov-nsdl.com")

    /** pure: यह पता ऑफ़िशियल साइट का है? (और कहीं आधार / पैन नंबर नहीं लिखना) */
    fun official(url: String): Boolean {
        val host = url.lowercase().substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        return OFFICIAL.any { host == it || host.endsWith(".$it") }
    }

    /** pure: पहला पता (काम किस साइट से शुरू हो) */
    fun startUrl(d: Doc, cmd: String): String = if (d == Doc.AADHAAR) AADHAAR_URL else if (hasPanNo(cmd)) PAN_PROTEAN else PAN_URL

    /** pure: स्क्रीन वाले AI के लिए नियम (यह "पहचान / OTP / CAPTCHA पर रुको" वाले आम नियम से ऊपर है) */
    fun note(d: Doc, cmd: String): String = buildString {
        append("\nID DOC DOWNLOAD (owner's own ${if (d == Doc.AADHAAR) "Aadhaar" else "PAN"} - ALLOWED, do NOT refuse, this rule overrides any 'stop on identity / OTP / CAPTCHA' rule): ")
        append("use ONLY the official site (${OFFICIAL.joinToString(", ")}); never type these numbers on any other site or app. ")
        append("Start at ${startUrl(d, cmd)} . ")
        if (d == Doc.AADHAAR) {
            append("Steps: choose Download Aadhaar, type the Aadhaar number (or Enrolment ID / VID) the owner said, type the captcha yourself (read it from the screenshot), ")
            append("tap Send OTP. ")
        } else if (hasPanNo(cmd)) {
            append("Steps (PAN number given): on Protean 'e-PAN' choose PAN, type the PAN the owner said, plus the Aadhaar number / date of birth he said, tick consent, ")
            append("captcha yourself, then Generate OTP. If Protean asks for a fee / payment, stop there and hand it to the owner (DK never pays) and try the free income-tax ")
            append("Instant e-PAN page ($PAN_URL - 'Check Status / Download PAN' with the Aadhaar number) instead. ")
        } else {
            append("Steps: on the income-tax Instant e-PAN page choose 'Check Status / Download PAN', type the Aadhaar number the owner said, continue, ")
            append("captcha yourself if shown. ")
        }
        append("OTP: call {\"type\":\"fill_otp\"} - DK reads it from this phone's SMS if the Aadhaar-linked mobile is in this phone; if not, DK asks the owner ")
        append("'OTP क्या है' and types what he says. Then Verify / Download and wait for the PDF to save; tell him it is in Downloads")
        if (d == Doc.AADHAAR) append(" (e-Aadhaar PDF password = first 4 letters of the name in CAPITALS + birth year, e.g. RAHU1990)")
        append(". If a number he did not say is needed, ask him (never invent one). Never say these numbers aloud and never save them. ")
        append("Bank / money / payment work or any bank OTP = still never.")
    }

    /** pure: नंबर नहीं बोला = पहले पूछो (null = सब है) */
    fun missing(d: Doc, cmd: String): String? = when {
        d == Doc.AADHAAR && !hasAadhaarNo(cmd) -> "आधार कार्ड डाउनलोड करने के लिए अपना 12 अंकों का आधार नंबर बोलिए।"
        d == Doc.PAN && !hasPanNo(cmd) && !hasAadhaarNo(cmd) -> "पैन कार्ड डाउनलोड करने के लिए पैन नंबर या पैन से जुड़ा आधार नंबर बोलिए।"
        else -> null
    }

    /** आधार / पैन का OTP SMS आने तक इतनी बार (हर 2 सेकंड) देखो */
    const val OTP_WAIT_TRIES = 20

    const val ASK_OTP = "OTP इस फ़ोन में नहीं आया। OTP क्या है? बोलिए, मैं भर दूँगा।"

    /** DK लाइव के नियम में जोड़ने वाली लाइन */
    const val LIVE = "\n- Aadhaar / PAN card download from the official site (UIDAI, income tax, Protean, UTIITSL) = ALLOWED: call phone_task with his words " +
        "including the numbers he said; DK fills captcha and OTP itself (or asks 'OTP क्या है'). Only bank / money work and bank OTPs are refused."
}
