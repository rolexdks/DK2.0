package com.dk.assistant.typewriter

/**
 * 9 दिसंबर 2026 (मालिक: "ईमेल के कुछ अक्षर लिखूँ तो सेव किए हुए ईमेल पूरे दिखें, एक टैप में पूरा भर जाए"):
 * ईमेल सुझाव - Android import नहीं -> JVM test. सूची [TwEmailSource] देता है (कॉन्टैक्ट, फ़ोन के खाते, DK के जुड़े
 * Google खाते, और पहले ईमेल-खानों में लिखे ईमेल - सब फ़ोन में ही, कहीं भेजे नहीं जाते).
 */
object TwEmails {
    private val EMAIL = Regex("^[A-Za-z0-9._%+'-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    /** "नाम@" के बाद आम डोमेन */
    val DOMAINS = listOf("gmail.com", "yahoo.com", "outlook.com", "hotmail.com", "icloud.com", "rediffmail.com", "yahoo.in")

    fun isEmail(s: String): Boolean = EMAIL.matches(s.trim())

    /** कर्सर से पहले का आख़िरी टुकड़ा (खाली जगह / , ; < तक) - ईमेल यहीं लिखा जा रहा है */
    fun token(before: String): String {
        var i = before.length
        while (i > 0 && !before[i - 1].isWhitespace() && before[i - 1] !in ",;<>()\"") i--
        return before.substring(i)
    }

    /**
     * [token] से शुरू होने वाले सेव ईमेल (पहले = सबसे ज़्यादा इस्तेमाल / सबसे भरोसेमंद, [saved] का क्रम).
     * "नाम@g" जैसा लिखा और कोई सेव ईमेल नहीं = आम डोमेन से पूरा (नाम@gmail.com).
     * [emailField] = ईमेल वाला खाना (एक अक्षर से ही सुझाव); बाकी खानों में "@" लिखने के बाद या 3+ अक्षर पर.
     */
    fun suggest(token: String, saved: List<String>, emailField: Boolean, n: Int = 3): List<String> {
        val t = token.trim().lowercase()
        if (t.isEmpty()) return if (emailField) saved.distinctBy { it.lowercase() }.take(n) else emptyList()
        if (!emailField && !t.contains('@') && t.length < 3) return emptyList()
        val out = ArrayList<String>()
        for (e in saved) {
            val l = e.lowercase()
            if (l != t && l.startsWith(t) && out.none { it.equals(e, true) }) out.add(e)
            if (out.size >= n) return out
        }
        // सेव ईमेल कम पड़े और "@" लिख दिया = आम डोमेन से पूरा
        val at = t.indexOf('@')
        if (at > 0 && out.size < n && !t.endsWith(".")) {
            val user = t.substring(0, at)
            val dom = t.substring(at + 1)
            if (user.all { it.isLetterOrDigit() || it in "._%+'-" }) {
                DOMAINS.filter { it.startsWith(dom) && it != dom }.forEach { d ->
                    val e = token.trim().substring(0, at + 1) + d
                    if (out.size < n && out.none { it.equals(e, true) }) out.add(e)
                }
            }
        }
        if (!emailField && !t.contains('@')) return out.filter { it.lowercase().startsWith(t) }
        return out
    }

    /** सेव सूची में जोड़ो (सबसे ऊपर), ज़्यादा से ज़्यादा [max] */
    fun remember(list: List<String>, e: String, max: Int = 40): List<String> {
        val v = e.trim()
        if (!isEmail(v)) return list
        return (listOf(v) + list.filter { !it.equals(v, true) }).take(max)
    }

    /** 3 खाने: बीच = सबसे संभावित (सूची का पहला), बाएँ = दूसरा, दाएँ = तीसरा. एक ही हो तो बीच में */
    fun arrange(out: List<String>): List<String> = when {
        out.size >= 2 -> listOfNotNull(out.getOrNull(1), out[0], out.getOrNull(2))
        out.size == 1 -> listOf("", out[0])
        else -> out
    }
}
