package com.dk.assistant.agentic

/**
 * 1 जनवरी 2027 (मालिक, एजेंटिक चरण 4 - OTP): NotificationListener से OTP सिर्फ़ तब, जब
 *  (1) मालिक ने अनुमति दी हो, (2) OTP उसी ऐप / साइट का हो जिसका काम चल रहा है, (3) काम शुरू होने के बाद आया हो.
 * बैंक / भुगतान वाला OTP कभी नहीं (न पढ़ो, न भरो). OTP न मिले या शक हो (दो अलग जगह के OTP) = मालिक से पूछो.
 * OTP खुद भरा जाता है - मॉडल को नहीं, log में नहीं, कहीं सहेजा नहीं ([Redact.hide] सिर्फ़ उसे छिपाने के लिए याद रखता है).
 *
 * जड़ (चरण 1): [AgenticMode.latestOtp] पिछले 10 मिनट की कोई भी OTP जैसी notification उठा लेता था - ऐप / समय / बैंक की कोई जाँच नहीं.
 * pure - JVM test (OtpGuardJan01Test).
 */
object OtpGuard {
    data class Note(val pkg: String, val text: String, val postTime: Long)

    enum class Why { OK, NONE, BANK, OTHER_APP, OLD, SUSPICIOUS, NO_ACCESS }
    data class Pick(val code: String?, val why: Why)

    const val MAX_AGE_MS = 10 * 60_000L

    /** बैंक / भुगतान / कार्ड वाला संदेश (ऐसा OTP कभी नहीं) */
    private val BANK = Regex(
        "(\\bbank\\b|बैंक|\\ba/?c\\b|account (no|number|ending)|खाता|\\bupi\\b|यूपीआई|transaction|\\btxn\\b|debit|credit card|debited|credited|" +
            "netbanking|net banking|नेट बैंकिंग|\\bneft\\b|\\bimps\\b|\\brtgs\\b|mandate|autopay|e-?mandate|card ending|\\bcard\\b.{0,20}\\d{4}|" +
            "payment|पेमेंट|भुगतान|\\bpay\\b|\\bpaid\\b|₹\\s?\\d|\\brs\\.?\\s?\\d|\\binr\\s?\\d|amount|राशि|wallet|वॉलेट|\\bcvv\\b|\\bmpin\\b|" +
            "hdfc|icici|\\bsbi\\b|axis|kotak|yes bank|\\bpnb\\b|canara|baroda|indusind|idfc|\\bbob\\b|paytm|phonepe|gpay|google pay|bhim|razorpay|" +
            "cashfree|billdesk|payu|visa|mastercard|rupay|\\bamex\\b)",
        RegexOption.IGNORE_CASE
    )

    /** pure: बैंक / भुगतान वाला OTP? */
    fun bank(text: String, pkg: String = ""): Boolean = BANK.containsMatchIn(text) ||
        (pkg.isNotBlank() && com.dk.assistant.PayGuardRules.looksPay(pkg, ""))

    private val COMMON = setOf("com", "in", "org", "net", "android", "app", "apps", "mobile", "www", "the", "your", "for", "and",
        "main", "lite", "google", "co", "io", "user", "client", "prod", "release", "official", "http", "https",
        // मालिक की बात के आम शब्द (हर OTP SMS में हो सकते हैं - इनसे ऐप नहीं पहचानते)
        "login", "signin", "sign", "signup", "order", "karo", "kar", "kardo", "karna", "otp", "code", "verify", "verification",
        "open", "khol", "kholo", "send", "bhej", "bhejo", "mein", "par", "account", "search", "food", "please", "book", "booking",
        "help", "number", "mobile", "phone", "message", "website", "site", "page", "cart", "enter", "dalo", "bharo", "fill")

    /** काम का ऐप / साइट पहचानने वाले शब्द: सामने वाले ऐप का पैकेज + नाम + मालिक की बात के अंग्रेज़ी शब्द. pure */
    fun brandWords(pkg: String, appLabel: String, goal: String): Set<String> {
        val out = mutableSetOf<String>()
        pkg.lowercase().split('.', '_', '-').filter { it.length >= 3 && it !in COMMON }.forEach { out.add(it) }
        (appLabel + " " + goal).lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 4 && it !in COMMON }.forEach { out.add(it) }
        return out
    }

    /** pure: notification इसी काम के ऐप / साइट की? (ऐप की अपनी notification, या SMS में उसका नाम / sender ID) */
    fun belongs(n: Note, pkg: String, brands: Set<String>): Boolean {
        if (pkg.isNotBlank() && n.pkg == pkg) return true
        val t = n.text.lowercase().replace(Regex("[^a-z0-9]+"), " ")
        val words = t.split(' ').filter { it.isNotBlank() }
        // "AX-SWIGGY" / "swiggy" / "myntra.com" - पूरा शब्द मिले, या sender ID में छिपा (\"jmswiggy\")
        return brands.any { b -> words.any { w -> w == b || (b.length >= 5 && w.contains(b)) } }
    }

    /**
     * pure: काम के लिए OTP चुनो. [taskStart] = यह काम कब शुरू हुआ, [pkg] = काम वाला ऐप (सामने वाला), [brands] = [brandWords].
     * एक से ज़्यादा अलग OTP मिलें = [Why.SUSPICIOUS] (मालिक से पूछो).
     */
    fun pick(notes: List<Note>, taskStart: Long, now: Long, pkg: String, brands: Set<String>): Pick {
        val fresh = notes.filter { it.postTime in taskStart..now && now - it.postTime <= MAX_AGE_MS }
        val withOtp = fresh.mapNotNull { n -> AgenticCore.otpFrom(n.text)?.let { n to it } }
        if (withOtp.isEmpty()) {
            val old = notes.any { it.postTime < taskStart && AgenticCore.otpFrom(it.text) != null }
            return Pick(null, if (old) Why.OLD else Why.NONE)
        }
        val safe = withOtp.filter { (n, _) -> !bank(n.text, n.pkg) }
        if (safe.isEmpty()) return Pick(null, Why.BANK)
        val mine = safe.filter { (n, _) -> belongs(n, pkg, brands) }
        if (mine.isEmpty()) return Pick(null, Why.OTHER_APP)
        // अलग-अलग जगह से अलग OTP (दोनों इसी काम के लगें) = शक - मालिक से पूछो; इसी ऐप का दोबारा भेजा OTP = सबसे नया
        val codes = mine.map { it.second }.distinct()
        val srcs = mine.map { it.first.pkg }.distinct()
        if (codes.size > 1 && srcs.size > 1) return Pick(null, Why.SUSPICIOUS)
        val best = mine.maxByOrNull { it.first.postTime }!!
        return Pick(best.second, Why.OK)
    }

    /** मालिक को बताने वाली लाइन (OTP के अंक कभी नहीं) */
    fun askLine(why: Why): String = when (why) {
        Why.BANK -> "यह बैंक या भुगतान वाला OTP लगता है — वह मैं कभी नहीं पढ़ता, न भरता। कृपया खुद भर दीजिए।"
        Why.OTHER_APP -> "जो OTP आया है वह इस ऐप का नहीं लगता, इसलिए नहीं भरा। OTP बोलिए या खुद भर दीजिए।"
        Why.OLD -> "काम शुरू होने के बाद कोई नया OTP नहीं आया। OTP बोलिए या खुद भर दीजिए।"
        Why.NO_ACCESS -> "OTP पढ़ने की अनुमति (Notification access) बंद है, इसलिए खुद नहीं भर सकता। OTP बोलिए या खुद भर दीजिए।"
        Why.SUSPICIOUS -> "एक से ज़्यादा OTP दिख रहे हैं, पक्का नहीं कौन-सा सही है। OTP बोलिए या खुद भर दीजिए।"
        else -> "OTP का मैसेज नहीं मिला। OTP बोलिए या खुद भर दीजिए।"
    }
}
