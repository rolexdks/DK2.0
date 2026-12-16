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

    fun redact(s: String): String = try { com.dk.assistant.inspector.InspectorCore.redact(s) } catch (_: Throwable) { s }
}
