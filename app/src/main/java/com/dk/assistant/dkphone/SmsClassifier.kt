package com.dk.assistant.dkphone

/**
 * SMS की श्रेणी - फ़ोन पर ही, बिना इंटरनेट (8 दिसंबर 2026)।
 * आधार: भेजने वाले का हेडर (AX-HDFCBK), जाने-पहचाने बैंक, और शब्द/लिंक के पैटर्न।
 * नियम: बैंक जैसा भेजने वाला + संदिग्ध लिंक = स्पैम (नकली बैंक संदेश)।
 */
object SmsClassifier {
    enum class Cat(val label: String) { ALL("सभी"), PERSONAL("निजी"), OTP("OTP"), BANK("बैंक"), PROMO("प्रमोशन"), SPAM("स्पैम/स्कैम") }

    data class Result(val cat: Cat, val otp: String? = null, val verified: Boolean = false, val why: String = "")

    private val HEADER = Regex("^[A-Z]{2}-([A-Z0-9]{3,9})(-[PSTG])?$")

    val BANKS = setOf(
        "HDFCBK", "HDFCBN", "ICICIB", "ICICIT", "SBIINB", "SBIPSG", "CBSSBI", "ATMSBI", "SBMSMS", "SBIBNK", "AXISBK", "AXISMR",
        "KOTAKB", "KOTAK", "PNBSMS", "PNBBNK", "BOIIND", "CANBNK", "UNIONB", "YESBNK", "IDFCFB", "INDUSB", "PAYTMB", "AIRBNK",
        "FEDBNK", "BOBTXN", "BOBSMS", "IOBCHN", "IOBBNK", "CENTBK", "UCOBNK", "IDBIBK", "RBLBNK", "AUBANK", "BOMBNK", "MAHABK",
        "INDBNK", "SCBANK", "CITIBK", "HSBCIN", "DBSBNK", "JKBANK", "KVBANK", "SIBSMS", "CSBBNK", "EQUTAS", "UJJIVN", "BANDHN",
        "DCBBNK", "KARBNK", "TMBANK", "PSBANK", "APGVBK",
    )
    val FIN = setOf(
        "PHONPE", "GPAY", "GOOGLEPAY", "AMAZONPAY", "LICIND", "NSDL", "CDSL", "ZERODHA", "GROWW", "EPFOHO", "ITDEPT", "UIDAI",
        "NPCI", "BHIMUPI", "CRED", "UPSTOX", "ANGELONE", "SBICRD", "HDFCCC", "ICICIC", "IRCTC", "GSTIND", "INCOMETAX",
    )

    private val SHORTENERS = listOf("bit.ly", "tinyurl", "goo.gl", "t.ly", "cutt.ly", "is.gd", "rb.gy", "shorturl", "ow.ly", "tiny.cc", "rebrand.ly", "s.id")
    private val BAD_TLD = Regex("\\.(xyz|top|club|online|site|info|live|icu|buzz|click|link|work|rest|fun|tk|ml|ga|cf|gq|cyou|shop|vip|loan|win|bid)(/|\\b)", RegexOption.IGNORE_CASE)
    private val URL = Regex("(https?://\\S+|www\\.\\S+|\\b[a-z0-9-]+\\.(com|in|net|org|xyz|top|club|online|site|info|live|icu|buzz|click|link|me|ly|io|co|tk|ml|ga|cf|gq|shop|vip)\\b\\S*)", RegexOption.IGNORE_CASE)
    private val RAW_IP = Regex("\\b\\d{1,3}(\\.\\d{1,3}){3}\\b")

    private val SCAM = listOf(
        "आपका खाता बंद", "खाता बंद हो जाएगा", "खाता ब्लॉक", "kyc अभी अपडेट", "kyc अपडेट करें", "केवाईसी", "इनाम जीता", "लॉटरी",
        "आपने जीता", "बिजली कनेक्शन कट", "बिजली काट", "pan card block", "account will be blocked", "account blocked", "account suspended",
        "kyc expired", "kyc update", "update your kyc", "update kyc", "complete your kyc", "you have won", "you won", "lottery", "lucky draw",
        "claim your prize", "claim now", "prize money", "electricity will be disconnected", "power will be disconnected", "work from home earn",
        "earn rs", "daily income", "part time job", "share otp", "otp share", "refund pending click", "your parcel is on hold", "customs fee",
        "aadhaar suspended", "sim will be blocked", "sim block", "income tax refund click", "reward points expire", "redeem now",
    )
    private val PROMO = listOf(
        "offer", "sale", "discount", "% off", "cashback", "coupon", "deal", "shop now", "buy now", "limited time", "free delivery",
        "ऑफ़र", "ऑफर", "छूट", "सेल", "कैशबैक", "डिस्काउंट", "मुफ़्त", "recharge now", "unsubscribe", "t&c", "tnc", "valid till",
        "plan", "data pack", "subscribe", "download app", "visit",
    )
    private val OTP_WORDS = listOf("otp", "one time password", "verification code", "verify code", "security code", "login code", "auth code",
        "code is", "ओटीपी", "सत्यापन कोड", "कोड है", "passcode", "pin is")
    private val BANK_WORDS = listOf("a/c", "acct", "account", "debited", "credited", "upi", "neft", "imps", "rtgs", "balance", "avl bal",
        "खाते", "डेबिट", "क्रेडिट", "जमा", "निकासी", "emi", "card ending", "xx")

    /** भेजने वाले का असली नाम: AX-HDFCBK-S → HDFCBK */
    fun senderId(sender: String?): String? {
        val s = (sender ?: "").trim().uppercase()
        HEADER.matchEntire(s)?.let { return it.groupValues[1] }
        if (s.isNotEmpty() && s.none { it.isDigit() } && s.all { it.isLetter() } && s.length in 4..11) return s
        return null
    }

    fun headerSuffix(sender: String?): Char? {
        val m = HEADER.matchEntire((sender ?: "").trim().uppercase()) ?: return null
        return m.groupValues[2].removePrefix("-").firstOrNull()
    }

    fun isBankSender(sender: String?): Boolean {
        val id = senderId(sender) ?: return false
        return id in BANKS || id in FIN
    }

    fun suspiciousLink(body: String): Boolean {
        val urls = URL.findAll(body).map { it.value.lowercase() }.toList()
        if (RAW_IP.containsMatchIn(body) && body.contains("http", true)) return true
        if (urls.isEmpty()) return false
        return urls.any { u -> SHORTENERS.any { u.contains(it) } || BAD_TLD.containsMatchIn(u) || u.contains(".apk") || u.contains("@") }
    }

    fun hasLink(body: String) = URL.containsMatchIn(body)

    private val OTP_CODE = Regex("(?<![\\d₹.,])(\\d{4,8})(?![\\d.,])")

    /** OTP कोड निकालो - कीवर्ड के पास वाला 4-8 अंकों का नंबर */
    fun extractOtp(body: String): String? {
        val low = body.lowercase()
        if (OTP_WORDS.none { low.contains(it) }) return null
        val all = OTP_CODE.findAll(body).toList()
        if (all.isEmpty()) return null
        val kw = OTP_WORDS.map { low.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: 0
        return all.minByOrNull { kotlin.math.abs(it.range.first - kw) }?.groupValues?.get(1)
    }

    fun classify(sender: String?, body: String?, savedContact: Boolean = false): Result {
        val b = body ?: ""
        val low = b.lowercase()
        val bankSender = isBankSender(sender)
        val header = senderId(sender) != null
        val badLink = suspiciousLink(b)
        val scamWord = SCAM.any { low.contains(it) }

        // 1) स्पैम/स्कैम
        if (bankSender && badLink) return Result(Cat.SPAM, why = "बैंक जैसा नाम + संदिग्ध लिंक")
        if (badLink && !savedContact) return Result(Cat.SPAM, why = "संदिग्ध लिंक")
        if (scamWord && !bankSender) return Result(Cat.SPAM, why = "धोखाधड़ी वाले शब्द")
        if (scamWord && bankSender && hasLink(b)) return Result(Cat.SPAM, why = "बैंक नाम + धोखाधड़ी शब्द + लिंक")

        // 2) OTP
        extractOtp(b)?.let { return Result(Cat.OTP, otp = it, verified = bankSender, why = "OTP") }

        // 3) बैंक (सत्यापित)
        if (bankSender) return Result(Cat.BANK, verified = true, why = "सत्यापित बैंक/वित्त भेजने वाला")

        // 4) प्रमोशन
        if (headerSuffix(sender) == 'P') return Result(Cat.PROMO, why = "-P हेडर")
        if (header && PROMO.any { low.contains(it) }) return Result(Cat.PROMO, why = "प्रमोशन शब्द")
        if (header && BANK_WORDS.count { low.contains(it) } >= 2) return Result(Cat.BANK, verified = false, why = "लेन-देन जैसा संदेश")
        if (header) return Result(Cat.PROMO, why = "कंपनी का हेडर")

        // 5) निजी
        return Result(Cat.PERSONAL)
    }
}
