package com.dk.assistant.agentic

/**
 * 31 दिसंबर 2026 (मालिक: "ब्लिंकिट ओपन करता है, डाइट कोक सर्च करता है, पर कार्ट में ऐड नहीं होता" /
 * "वेबसाइट सर्च कर देता है, ओपन नहीं करता और बोलता है ओपन कर दिया").
 *
 * जड़ 1: DK लाइव में 2+ क्रिया वाली बात ("ओपन करो… सर्च करके… ऐड कर दो") AI योजनाकार ([com.dk.assistant.TaskChain])
 * को जाती थी, जिसका नियम "कभी दो काम मत जोड़ो" है - वह एक ही ऐप के काम को 3 अलग काम बना देता था. फिर "कार्ट में
 * ऐड करो" अकेला चलता (कौन सा सामान? पता नहीं) और दोबारा कोशिश में पहले Home दबता = Blinkit ही बंद.
 * अब: एक ही ऐप / वेबसाइट के अंदर का सिलसिला ([oneFlow]) = पूरी बात एक ही काम, एक ही एजेंट को.
 *
 * जड़ 2: "X की वेबसाइट खोलो" (डोमेन नहीं बोला) = Google पर "X" खोज, और नतीजा "SEARCHED" को "हो गया" माना जाता था.
 * अब: जानी-पहचानी साइट = सीधा उसका पता ([siteUrl]); नहीं = खोज के बाद एजेंट असली साइट का लिंक खोले ([openSiteName]).
 *
 * Android import नहीं -> JVM test.
 */
object WorkFlow {
    /** "उसमें / उस पर / वहाँ" = पिछले काम (उसी ऐप) से जुड़ा अगला कदम */
    private val REF = listOf("उसमें", "उसमे", "उस में", "उस मे", "उसपे", "उस पे", "उसपर", "उस पर", "इसमें", "इसमे", "इस में", "इसपे", "इस पर",
        "वहाँ", "वहां", "वहा ", "usme", "usmein", "usmen", "us me ", "uspe", "us pe", "uspar", "us par", "isme", "wahan", "waha ", "in it", "inside it", "there")
    /** अंदर का असली काम (कार्ट / ऑर्डर / फॉर्म / बुकिंग / टिकट / लॉगिन) - यह हो तो पूरा सिलसिला एक काम */
    private val INSIDE = listOf("कार्ट", "कार्ड में", "cart", "बास्केट", "basket", "ऑर्डर", "आर्डर", "order", "खरीद", "buy", "चेकआउट", "checkout",
        "फॉर्म", "फ़ॉर्म", "form", "भर दो", "भरो", "fill", "बुक", "book", "टिकट", "ticket", "लॉगिन", "login", "log in", "साइन अप", "sign up",
        "रजिस्टर", "register", "अप्लाई", "apply", "पेमेंट", "payment", "कैश ऑन डिलीवरी", "cash on delivery", "डिलीवरी", "सुधार", "correction", "अपडेट करो")
    /** अलग-अलग (एक-दूसरे से न जुड़े) फ़ोन के काम - ये हों तो पहले जैसा बँटवारा */
    private val SEPARATE = listOf("अलार्म", "alarm", "टाइमर", "timer", "रिमाइंडर", "reminder", "टॉर्च", "torch", "flashlight", "वाईफाई", "wifi",
        "ब्लूटूथ", "bluetooth", "कॉल करो", "call karo", "फोन लगाओ", "फ़ोन लगाओ", "गाना", "song")
    private val SITE = listOf("वेबसाइट", "वेब साइट", "website", "web site", "साइट", "site")
    private val OPENW = listOf("खोलो", "खोल दो", "खोलिए", "खोल", "kholo", "khol do", "open", "ओपन", "जाओ", "go to", "visit")
    private val SEARCHW = listOf("सर्च", "search", "ढूंढ", "ढूँढ", "खोजो", "खोज", "find")
    private val DOMAIN = Regex("[a-z0-9-]+\\s*(?:\\.|डॉट|dot)\\s*(?:com|in|org|net|co|io|ai|gov|edu|info|app|dev|me)(?![a-z])")

    /** शब्द की शुरुआत से मिले ("फेसबुक" में "बुक" नहीं); अंग्रेज़ी शब्द पूरा मिले ("facebook" में "book" नहीं) */
    private fun has(t: String, l: List<String>) = l.any { w ->
        val k = w.trim()
        val ascii = k.all { it.code < 128 }
        Regex("(?<![\\p{L}\\p{M}])" + Regex.escape(k) + if (ascii) "(?![a-z])" else "").containsMatchIn(t)
    }

    /** pure: एक ही ऐप / साइट के अंदर का सिलसिला? (true = AI योजनाकार से टुकड़े नहीं, पूरी बात एक एजेंट को) */
    fun oneFlow(raw: String): Boolean {
        val t = " " + raw.lowercase().replace(Regex("\\s+"), " ").trim() + " "
        if (has(t, SEPARATE)) return false
        return has(t, INSIDE) || has(t, REF) || (has(t, SITE) && has(t, SEARCHW + listOf("टैप", "tap", "क्लिक", "click", "दबा")))
    }

    /** pure: "X की वेबसाइट खोलो" (खोलने की बात, खोज की नहीं) */
    fun opensSite(raw: String): Boolean {
        val t = raw.lowercase()
        return has(t, SITE) && has(t, OPENW) && !has(t, SEARCHW)
    }

    /** pure: बोली बात में साइट का पता - डोमेन बोला (amazon.in / flipkart डॉट com) या जानी-पहचानी साइट */
    fun siteUrl(raw: String): String? {
        val t = raw.lowercase()
        DOMAIN.find(t)?.let { m -> return "https://" + m.value.replace(Regex("\\s*(?:डॉट|dot)\\s*"), ".").replace(" ", "") }
        WEB.entries.firstOrNull { e -> e.value.any { t.contains(it) } }?.let { return it.key }
        return AgenticCore.siteFor(t)
    }

    /** pure: डोमेन न हो तो साइट का नाम (Google पर "<नाम> official website" खोजने को) */
    fun openSiteName(raw: String): String {
        var s = " " + raw.lowercase() + " "
        (SITE + OPENW + listOf("की", "का", "के", "को", "में", "पर", "पे", "ब्राउज़र", "ब्राउजर", "browser", "क्रोम", "chrome", "गूगल", "google",
            "करो", "कर दो", "दो", "please", "प्लीज़", "प्लीज", "ज़रा", "जरा", "डीके", "dk")).sortedByDescending { it.length }
            .forEach { w -> s = s.replace(Regex("(?<![\\p{L}\\p{M}])" + Regex.escape(w) + "(?![\\p{L}\\p{M}])"), " ") }
        return s.replace(Regex("\\s+"), " ").trim()
    }

    /** जानी-पहचानी वेबसाइटें (हिंदी / अंग्रेज़ी नाम) -> असली पता */
    val WEB: Map<String, List<String>> = linkedMapOf(
        "https://www.amazon.in/" to listOf("amazon", "अमेज़न", "अमेजन", "अमेज़ॉन", "अमेजॉन"),
        "https://www.flipkart.com/" to listOf("flipkart", "फ्लिपकार्ट", "फ़्लिपकार्ट"),
        "https://blinkit.com/" to listOf("blinkit", "ब्लिंकिट"),
        "https://www.zeptonow.com/" to listOf("zepto", "ज़ेप्टो", "जेप्टो"),
        "https://www.myntra.com/" to listOf("myntra", "मिंत्रा"),
        "https://www.meesho.com/" to listOf("meesho", "मीशो"),
        "https://www.irctc.co.in/" to listOf("irctc", "आईआरसीटीसी", "रेलवे टिकट", "ट्रेन टिकट"),
        "https://myaadhaar.uidai.gov.in/" to listOf("aadhaar", "aadhar", "आधार", "uidai"),
        "https://www.makemytrip.com/" to listOf("makemytrip", "मेक माय ट्रिप", "मेकमायट्रिप"),
        "https://www.goibibo.com/" to listOf("goibibo", "गोइबिबो"),
        "https://www.redbus.in/" to listOf("redbus", "रेडबस", "रेड बस"),
        "https://in.bookmyshow.com/" to listOf("bookmyshow", "बुक माय शो", "बुकमायशो"),
        "https://www.youtube.com/" to listOf("youtube", "यूट्यूब"),
        "https://www.wikipedia.org/" to listOf("wikipedia", "विकिपीडिया"),
        "https://www.swiggy.com/" to listOf("swiggy", "स्विगी"),
        "https://www.zomato.com/" to listOf("zomato", "ज़ोमैटो", "जोमैटो"),
        "https://www.google.com/" to listOf("गूगल डॉट कॉम")
    )

    /** एजेंट को: खोज खुली है, अब असली साइट (पहला सही नतीजा, विज्ञापन नहीं) पर टैप करके खोलो */
    fun openSiteNote(name: String): String =
        "Google results for \"$name\" are open. The owner wants the WEBSITE itself OPENED, not a search. Tap the official website result " +
            "(not an ad, not a video) and wait until that website's own page is on screen. Only then report it opened. A search page is NOT done."

    // ------------------------------------------------------------------ DK लाइव की अपनी आवाज़ में हर कदम

    /** हर कदम DK लाइव को (वह अपनी आवाज़ में बोले) - पहले से बनी क्लिप नहीं */
    fun liveStepNote(line: String): String =
        "[PHONE WORK UPDATE - real step happening now] Say exactly these words in Hindi and nothing else: \"$line\" " +
            "(do not add, change or guess any step; no question, no small talk, never say it is finished, no tool call)."

    /**
     * 1 जनवरी 2027 (मालिक: "जो सच में हो रहा था, वही बोल रहा था"): कदम-लाइनें गिरती नहीं - क्रम से कतार में; ज़्यादा जमा हों तो
     * सबसे पुरानी हटे (पुराना कदम बहुत बाद में न बोले). pure
     */
    class StepQueue(private val max: Int = 3) {
        private val q = ArrayDeque<String>()
        @Synchronized fun add(line: String) {
            val t = line.trim()
            if (t.isEmpty() || q.lastOrNull() == t) return
            q.addLast(t)
            while (q.size > max) q.removeFirst()
        }
        @Synchronized fun next(): String? = q.removeFirstOrNull()
        @Synchronized fun size(): Int = q.size
    }

    const val STEP_GAP_MS = 1_500L

    /** एजेंटिक मोड में DK लाइव phone_task का इतनी देर इंतज़ार करे, फिर \"कर रहा हूँ\" + हर कदम बोले */
    const val AGENTIC_WAIT_MS = 1_200L

    /**
     * 1 जनवरी 2027 (मालिक: "बीच में मत रोकना", चरण 1 की जड़): एजेंटिक काम 2 मिनट (SiteWork.waitMs) पर `job.cancel()` से कट जाता था -
     * 4 काम वाला आदेश आधे में मर जाता. अब एजेंटिक में 30 मिनट तक (मालिक का "रोको" पहले की तरह तुरंत). बाकी मोड वैसे ही.
     */
    const val AGENTIC_LATE_MS = 30 * 60_000L

    /** pure: phone_task का काम कितनी देर चलने दें, फिर रोकें */
    fun lateWaitMs(agentic: Boolean, normal: Long): Long = if (agentic) maxOf(normal, AGENTIC_LATE_MS) else normal

    /** एजेंटिक मोड में phone_task शुरू हुआ (अभी पूरा नहीं): DK लाइव सिर्फ़ "ठीक है" बोले, फिर असली कदम ही (वीडियो जैसा) */
    const val AGENTIC_STARTED = "STARTED - it is NOT finished yet. Say only \"ठीक है।\" (nothing more) and then stay quiet: every real step comes to you " +
        "as a PHONE WORK UPDATE (say exactly those words) and the final result as a SYSTEM NOTE. Never say anything is opened, searched, added or done before that note."

    /** pure: यह कदम-बोल अभी भेजें? ([toolBusy] = कोई tool अभी जवाब का इंतज़ार कर रहा = मॉडल बोल नहीं सकता) */
    fun stepDue(toolBusy: Boolean, speaking: Boolean, lastAt: Long, now: Long, userTurn: Boolean = false): Boolean =
        !toolBusy && !speaking && !userTurn && now - lastAt >= STEP_GAP_MS

    /**
     * 1 जनवरी 2027 (issues #789, #794 - "session अटका"): एजेंटिक कदम का text तब भी चला जाता था जब मालिक बोल रहा था /
     * उसकी बात का जवाब अभी शुरू नहीं हुआ था / Gemini जवाब बना रहा था. बीच में आया text Gemini के लिए नई बारी = मालिक की
     * आवाज़ वाली बारी पर न लिखावट न जवाब -> 4s बाद "session अटका" -> connection बदला (बातचीत बीच में कटी).
     * true = मालिक की बारी चल रही है, कदम कतार में रुके (बाद में क्रम से). pure
     */
    fun userTurnOpen(inSpeech: Boolean, generating: Boolean, turnActive: Boolean, endpointAt: Long, eventAt: Long): Boolean =
        inSpeech || generating || (turnActive && endpointAt > 0L && eventAt == 0L)

    // ------------------------------------------------------------------ खुली वेबसाइट पर क्या दिख रहा है

    /** ब्राउज़र का अपना ढाँचा (पता-पट्टी, टैब, मेन्यू) - पेज की चीज़ नहीं */
    private val CHROME_UI = listOf("search or type web address", "search or type url", "tab switcher", "more options", "new tab", "customize and control",
        "home", "refresh", "reload", "bookmark", "address bar", "विकल्प", "टैब", "translate")

    /** pure: स्क्रीन की पंक्तियाँ -> पेज पर दिखी चीज़ें (दोहराव, ब्राउज़र-ढाँचा, लंबा कूड़ा हटाकर; 25 तक) */
    fun pageLines(lines: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (raw in lines) {
            val l = raw.replace(Regex("\\s+"), " ").trim()
            if (l.length < 2 || l.length > 140) continue
            val k = l.lowercase()
            if (CHROME_UI.any { k == it || k.startsWith(it) }) continue
            if (k.startsWith("http") || Regex("^[a-z0-9.-]+\\.(com|in|org|net|co|io|gov)(/\\S*)?$").matches(k)) continue
            out.add(l)
            if (out.size >= 25) break
        }
        return out.toList()
    }

    /** DK लाइव के लिए: साइट खुली + जो दिखा (सच्ची स्क्रीन), मालिक को छोटे में बताओ और आगे पूछो */
    fun pageNote(result: String, seen: List<String>): String =
        "DONE - the website is OPEN on the phone screen ($result). What the page shows right now (top to bottom, real screen text): " +
            seen.joinToString(" | ") + ". Tell the owner in 2-4 short Hindi sentences which website is open and what is visible on it " +
            "(main sections, buttons, search box, forms), then ask what he wants to do next. Mention only what is listed here."
}
