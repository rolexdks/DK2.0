package com.dk.assistant.agent.hybrid

import com.dk.assistant.agent.core.AppAgent

/**
 * 19 दिसंबर 2026 (मालिक: MASTER PROMPT, मॉड्यूल 1): हर बोली बात पहले तीन में से एक तरह की -
 *  - [Kind.NORMAL_CHAT]: आम सवाल / बातचीत = DK का पुराना chat / voice रास्ता (कोई बदलाव नहीं)
 *  - [Kind.WEB_OR_SEARCH]: साफ़ बोला कि वेबसाइट / ब्राउज़र / Google / वेब पर खोलो-खोजो ("Chrome pe ElevenLabs kholo", "elevenlabs.io kholo")
 *  - [Kind.APP_AUTOMATION]: किसी ऐप के अंदर कई कदम का काम ("Flipkart kholo, shoes search karo aur cart mein add karo")
 *
 * Pure (JVM test). सिर्फ़ "X सर्च करो" (बिना ब्राउज़र / ऐप) = NORMAL_CHAT, ताकि DK का पुराना "खोजकर बोलकर जवाब" वैसा ही रहे.
 */
object IntentRouter {
    enum class Kind { NORMAL_CHAT, WEB_OR_SEARCH, APP_AUTOMATION }

    private val BROWSER_WORDS = Regex(
        "(?i)\\b(chrome|browser|firefox|brave|opera|website|web site|webpage|google pe|google par|google pr|google me|google mein|" +
            "on google|web pe|web par|web me|internet pe|internet par)\\b|क्रोम|ब्राउज़र|ब्राउजर|वेबसाइट|वेब साइट|गूगल पे|गूगल पर|गूगल में|वेब पर|वेब पे|इंटरनेट पर|इंटरनेट पे",
    )

    /** amazon.in / elevenlabs.io / https://x.com जैसा पता */
    val DOMAIN = Regex("(?i)(https?://\\S+|\\b[a-z0-9][a-z0-9-]{1,62}(?:\\.[a-z0-9-]{2,62})*\\.(?:com|in|io|ai|org|net|co|app|dev|me|tv|info|xyz|gg|so|ly)\\b)")

    private val OPEN_WORDS = Regex("(?i)\\b(kholo|khol do|open|chalu karo|launch)\\b|खोलो|खोल दो|खोलकर|खोल के|चालू करो")

    /** बात में ब्राउज़र / वेबसाइट / पता है? pure */
    fun webWanted(text: String): Boolean = DOMAIN.containsMatchIn(text) || BROWSER_WORDS.containsMatchIn(text)

    /** बात में किसी खास ब्राउज़र का नाम? (तब पुराना रास्ता वही ब्राउज़र खोलता है) pure */
    fun namedBrowser(text: String): Boolean =
        Regex("(?i)\\b(chrome|firefox|brave|opera|edge browser|samsung internet)\\b|क्रोम|फ़ायरफ़ॉक्स|फायरफॉक्स|ओपेरा").containsMatchIn(text)

    fun classify(text: String): Kind {
        val t = text.trim()
        if (t.isEmpty()) return Kind.NORMAL_CHAT
        if (webWanted(t)) return Kind.WEB_OR_SEARCH
        if (AppAgent.inApp(t)) {
            val app = try { AppAgent.localIntent(t).app } catch (_: Exception) { "" }
            if (app.isNotBlank() || OPEN_WORDS.containsMatchIn(t) || Regex("(?i)\\bapp\\b|ऐप").containsMatchIn(t)) return Kind.APP_AUTOMATION
        }
        return Kind.NORMAL_CHAT
    }
}
