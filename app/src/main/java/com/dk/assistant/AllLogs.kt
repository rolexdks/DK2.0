package com.dk.assistant

/**
 * 16 दिसंबर 2026 (मालिक: "पूरे ऐप का सारा लॉग एक ही जगह, एक बार में पूरा कॉपी - अलग-अलग जगह लॉग नहीं"):
 * डिबग लॉग का एक ही "लॉग" card - हर हिस्से (Live, देरी, स्पीड, मास्टर एजेंट, ऑटोनोमस, crash, बंद होने की वजह,
 * खुलने-बंद का क्रम, दबी गलतियाँ, Inspector, DK लॉग) का टेक्स्ट यहाँ जुड़ता है.
 * सब [com.dk.assistant.inspector.InspectorCore.redact] से (key / token / नंबर / OTP छिपाकर) - JVM test: AllLogsTest.
 */
object AllLogs {
    /** एक हिस्से की ज़्यादा से ज़्यादा लंबाई (आख़िरी हिस्सा रखा जाता है - सबसे नया) */
    const val PART_MAX = 6_000
    /** DK लॉग फ़ाइल की आख़िरी इतनी लाइनें (ऐप बंद होने से पहले की भी) */
    const val FILE_LINES = 600
    /** पूरा जोड़ ज़्यादा से ज़्यादा (क्लिपबोर्ड / चैट में चिपकाने लायक) */
    const val TOTAL_MAX = 120_000

    /** [Pair] = (शीर्षक, टेक्स्ट). खाली हिस्से छोड़े जाते हैं; हर हिस्सा छिपाकर और छोटा करके */
    fun join(header: String, parts: List<Pair<String, String>>): String {
        val sb = StringBuilder()
        sb.append("===== DK का पूरा लॉग =====\n").append(redact(header.trim())).append('\n')
        for ((title, body) in parts) {
            val t = body.trim()
            if (t.isEmpty()) continue
            sb.append("\n===== ").append(title).append(" =====\n")
            sb.append(redact(tail(t, if (title.startsWith(DK_LOG)) TOTAL_MAX / 2 else PART_MAX))).append('\n')
        }
        return tail(sb.toString(), TOTAL_MAX)
    }

    const val DK_LOG = "DK लॉग"

    /** लंबा हो तो आख़िरी [max] अक्षर (पूरी लाइन से शुरू) */
    fun tail(s: String, max: Int): String {
        if (s.length <= max) return s
        val cut = s.substring(s.length - max)
        val nl = cut.indexOf('\n')
        return "…(पुराना हिस्सा छोटा किया)\n" + if (nl in 0..200) cut.substring(nl + 1) else cut
    }

    /**
     * DKBug की लॉग फ़ाइल ("<ms>\t<HH:mm:ss.SSS संदेश>") की आख़िरी [n] लाइनें, बिना ms वाले हिस्से के.
     * 16 दिसंबर 2026 (मालिक: "पूरा साफ़ करता हूँ, फिर भी पुराना दिखता है"): [since] = "सब साफ़ करें" दबाने का समय -
     * उससे पहले की लाइनें नहीं दिखतीं (फ़ाइल DK Inspector के लिए बची रहती है, सिर्फ़ दिखना बंद).
     */
    fun fileTail(raw: String, n: Int = FILE_LINES, since: Long = 0L): String =
        raw.lineSequence().filter { it.isNotBlank() && afterClear(lineMs(it), since) }.toList().takeLast(n)
            .joinToString("\n") { it.substringAfter('\t') }

    /** फ़ाइल वाली लाइन का ms समय (न मिले = null) */
    fun lineMs(line: String): Long? = line.indexOf('\t').takeIf { it > 0 }?.let { line.substring(0, it).toLongOrNull() }

    /** साफ़ करने के बाद का है? ([since] = 0 = कभी साफ़ नहीं किया = सब दिखे; बिना समय वाली लाइन सिर्फ़ तब) */
    fun afterClear(at: Long?, since: Long): Boolean = since <= 0L || (at != null && at >= since)

    /** "सब साफ़ करें" दबाने का समय (Prefs) */
    const val P_CLEARED_AT = "all_logs_cleared_at"

    /**
     * 16 दिसंबर 2026 (मालिक: "रोज़ वाली लाइनों से लॉग भरा दिखता है, असली गलती कॉपी में नहीं आती, चैट की अक्षर-सीमा लग जाती है"):
     * "सिर्फ़ गलतियाँ" वाला छोटा लॉग. सामान्य गतिविधि फ़ाइल / "पूरा लॉग" में वैसी ही रहती है, यहाँ नहीं.
     */
    const val SHORT_MAX = 15_000
    /** छोटे लॉग में ज़्यादा से ज़्यादा इतनी अलग-अलग गलतियाँ (सबसे नई) */
    const val PROBLEM_GROUPS = 80

    private val problemWords = listOf(
        "गलती", "गड़बड़", "दिक्कत", "fail", "error", "exception", "crash", "anr", "timeout", "timed out",
        "नहीं हुआ", "नहीं हुई", "नहीं चला", "नहीं चली", "नहीं मिला", "नहीं मिली", "नहीं खुला", "नहीं खुली",
        "नहीं बना", "नहीं बनी", "नहीं आया", "नहीं आई", "नहीं जुड़", "नहीं पहुँच", "अधूरा", "अटक", "टूट", "रुक गया",
        "इंटरनेट नहीं", "बहुत गर्म", "thermal", "limit खत्म", "कोटा खत्म", " 429", " 401", " 403", " 500", " 503",
    )
    /** "कोई गलती नहीं" जैसी ठीक-ठाक लाइनें गलती नहीं */
    private val okWords = listOf("कोई गलती नहीं", "कोई गड़बड़ी नहीं", "गड़बड़ी दर्ज नहीं", "बिना गलती", "गलती 0", "fail 0", "— सफल")

    /** यह लाइन किसी गड़बड़ी की है? - Pure */
    fun isProblem(line: String): Boolean {
        val l = line.lowercase()
        return problemWords.any { l.contains(it) } && okWords.none { l.contains(it.lowercase()) }
    }

    /** एक जैसी गलती पहचानने की चाबी: समय हटाकर, अंक = # */
    fun sameKey(line: String): String = msgOf(line).replace(Regex("\\d+"), "#").trim()

    private fun msgOf(line: String): String = line.replaceFirst(Regex("^\\d{2}:\\d{2}:\\d{2}(\\.\\d{3})?\\s*"), "")
    private fun timeOf(line: String): String = Regex("^\\d{2}:\\d{2}:\\d{2}").find(line)?.value.orEmpty()

    /**
     * DK लॉग की सिर्फ़ गलती वाली लाइनें; एक जैसी कई बार = एक लाइन (सबसे नई) + "×N बार, पहली HH:mm:ss".
     * क्रम = आख़िरी बार कब हुई (सबसे नई नीचे). - Pure, JUnit: AllLogsShortDec16Test
     */
    fun problems(log: String, max: Int = PROBLEM_GROUPS): String {
        val groups = LinkedHashMap<String, Triple<String, String, Int>>()   // key -> (पहली बार का समय, सबसे नई लाइन, गिनती)
        for (line in log.lineSequence()) {
            if (line.isBlank() || !isProblem(line)) continue
            val k = sameKey(line)
            val old = groups.remove(k)
            groups[k] = Triple(old?.first ?: timeOf(line), line.trim(), (old?.third ?: 0) + 1)
        }
        return groups.values.toList().takeLast(max).joinToString("\n") { (first, last, n) ->
            if (n > 1) "$last  (×$n बार, पहली $first)" else last
        }
    }

    /** Android के "क्यों बंद हुआ" रिकॉर्ड में से रोज़ वाली वजहें हटाओ: आपने बंद किया / ऐप अपडेट हुआ (वजह 16, installPackageLI) */
    fun realExits(text: String): String =
        text.lineSequence().filter { l -> l.isNotBlank() && normalExits.none { l.contains(it) } }.joinToString("\n")

    private val normalExits = listOf("वजह 16 ", "installPackageLI", "आपने खुद बंद किया")

    /** छोटा लॉग जोड़ो: खाली / "सब ठीक" वाले हिस्से नहीं; कुल [SHORT_MAX] तक */
    fun joinShort(header: String, parts: List<Pair<String, String>>): String {
        val sb = StringBuilder()
        sb.append("===== DK लॉग (सिर्फ़ गलतियाँ) =====\n").append(redact(header.trim())).append('\n')
        var any = false
        for ((title, body) in parts) {
            val t = body.trim()
            if (t.isEmpty()) continue
            any = true
            sb.append("\n===== ").append(title).append(" =====\n").append(redact(tail(t, SHORT_MAX / 2))).append('\n')
        }
        if (!any) sb.append("\n✓ कोई गलती नहीं मिली (सामान्य गतिविधि \"पूरा लॉग\" में)\n")
        return tail(sb.toString(), SHORT_MAX)
    }

    fun redact(s: String): String = try { com.dk.assistant.inspector.InspectorCore.redact(s) } catch (_: Throwable) { s }
}
