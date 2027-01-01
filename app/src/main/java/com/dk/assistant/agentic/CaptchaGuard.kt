package com.dk.assistant.agentic

/**
 * 1 जनवरी 2027 (मालिक, एजेंटिक चरण 5): "कैप्चा कभी न पढ़ो, न हल करो, न बायपास करो. उसे हाइलाइट करो और बोलो 'कैप्चा भरिए',
 * मालिक भर दे तो अपने-आप आगे."
 * जड़ (चरण 1): एजेंटिक चक्र में कैप्चा की कोई पहचान नहीं थी - मॉडल उसे पढ़ने / भरने की कोशिश कर सकता था.
 * pure - JVM test (CaptchaGuardJan01Test). स्क्रीन-पाठ की पंक्ति: `[id] Class "text" (desc) {flags} @x,y`.
 */
object CaptchaGuard {
    private val WORD = Regex(
        "(captcha|कैप्चा|recaptcha|hcaptcha|i'?m not a robot|i am not a robot|मैं रोबोट नहीं|not a robot|verify you are (a )?human|" +
            "are you (a )?human|are you a robot|enter the (characters|text|code) (shown|you see|in the image|above)|type the (characters|text)|" +
            "turnstile|select all (images|squares))",
        RegexOption.IGNORE_CASE
    )
    /** "This site is protected by reCAPTCHA and the Google Privacy Policy" जैसी छोटी सूचना = कैप्चा नहीं (हर लॉगिन पेज पर होती है) */
    private val PASSIVE = Regex("(protected by|privacy policy|terms of service|terms apply)", RegexOption.IGNORE_CASE)
    private fun hit(s: String): Boolean = WORD.containsMatchIn(s) && !PASSIVE.containsMatchIn(s)
    private val LINE = Regex("^\\[(\\d+)]\\s+(\\S+)(?:\\s+\"([^\"]*)\")?(?:\\s+\\(([^)]*)\\))?(?:\\s+\\{([^}]*)})?")

    const val ASK = "कैप्चा भरिए। मैं कैप्चा न पढ़ता हूँ, न भरता हूँ — आप भर दीजिए, फिर मैं अपने-आप आगे बढ़ूँगा।"
    const val ASK_SHORT = "कैप्चा भरिए"
    const val RESUMED = "कैप्चा भर गया — आगे बढ़ रहा हूँ।"
    const val TIMEOUT = "कैप्चा नहीं भरा गया, इसलिए काम यहीं रोका। कैप्चा भरकर फिर से बोलिए।"
    /** मॉडल को: कैप्चा मालिक ने भरा - उसे न पढ़ो, न बदलो */
    const val NOTE = "\nCAPTCHA: the owner filled the captcha himself. NEVER read, type into, change or solve a captcha. " +
        "If a Submit / Continue / Verify button is needed, tap it; if another captcha appears, DK will ask the owner again."
    const val WAIT_MS = 5 * 60_000L
    const val POLL_MS = 1_500L

    private data class L(val id: Int, val cls: String, val text: String, val desc: String, val flags: String)

    private fun parse(screen: String): List<L> = screen.lines().mapNotNull { l ->
        LINE.find(l.trim())?.let { m ->
            L(m.groupValues[1].toInt(), m.groupValues[2], m.groupValues[3], m.groupValues[4], m.groupValues[5])
        }
    }

    /** pure: स्क्रीन पर कैप्चा है? */
    fun seen(screen: String): Boolean = screen.lines().any { hit(it) }

    /** pure: कैप्चा का खाना (या "मैं रोबोट नहीं" वाला डिब्बा) - हाइलाइट के लिए. null = नहीं मिला */
    fun fieldId(screen: String): Int? {
        val ls = parse(screen)
        ls.firstOrNull { "edit" in it.flags && hit(it.text + " " + it.desc) }?.let { return it.id }
        val at = ls.indexOfFirst { hit(it.text + " " + it.desc) }
        if (at < 0) return null
        // कैप्चा के पास (नीचे) का पहला खाना; न हो तो वही (डिब्बा / चित्र)
        return ls.drop(at).take(6).firstOrNull { "edit" in it.flags }?.id ?: ls[at].id
    }

    private val EMPTY_HINT = Regex("(captcha|कैप्चा|enter|type|characters|code|text)", RegexOption.IGNORE_CASE)

    /** pure: मालिक ने कैप्चा भर दिया? (डिब्बे पर सही का निशान, या खाने में कुछ लिखा) */
    fun solved(screen: String): Boolean {
        val ls = parse(screen)
        if (ls.any { "checked" in it.flags && hit(it.text + " " + it.desc) }) return true
        val id = fieldId(screen) ?: return false
        val f = ls.firstOrNull { it.id == id } ?: return false
        return "edit" in f.flags && f.text.isNotBlank() && !EMPTY_HINT.containsMatchIn(f.text)
    }

    /** pure: रुककर मालिक से भरवाना है? (कैप्चा दिखा और अभी भरा नहीं) */
    fun pending(screen: String): Boolean = seen(screen) && !solved(screen)
}
