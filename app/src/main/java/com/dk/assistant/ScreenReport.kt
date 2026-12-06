package com.dk.assistant

import kotlinx.coroutines.delay

/**
 * 6 दिसंबर 2026 (मालिक: "YouTube पे जाओ, पंप मशीन का सॉन्ग सर्च करो और बताओ कौन सा है" = टाइम लग रहा है - फटाक से होना चाहिए).
 * जड़: सर्च तो तेज़ रास्ते (बिना AI) से तुरंत होता था, पर "बताओ कौन सा है" वाला बचा हिस्सा पूरे AI एजेंट ([AgentRunner]) को जाता था -
 * हर कदम पर स्क्रीन + AI = कई सेकंड. अब यह अलग छोटा एजेंट: DK लाइव काम देता है -> यह स्क्रीन थमते ही (AI के बिना)
 * ऊपर के नतीजे पढ़ता है -> तुरंत रिपोर्ट DK लाइव को -> DK लाइव एक लाइन में बताता है.
 * [ScreenReportRules] pure (JVM test), पढ़ना [read] में.
 */
object ScreenReportRules {
    /** "बताओ" वाले शब्द */
    private val TELL = listOf("बताओ", "बता दो", "बताना", "बोलो", "बताइए", "बताएं", "bata", "batao", "tell me", "tell")
    /** क्या बताना है - स्क्रीन पर क्या है */
    private val WHAT = listOf("कौन सा", "कौन-सा", "कौनसा", "कौन से", "कौन-से", "कौन", "क्या", "नाम", "पहला", "पहले", "ऊपर", "kaun", "kya", "which", "what", "name")
    /** ये हों तो सिर्फ़ पढ़कर बताना नहीं - कुछ करना भी है (एजेंट) */
    private val DO = listOf("चलाओ", "चला दो", "प्ले", "play", "क्लिक", "click", "दबाओ", "खोलो", "खोल दो", "open", "डालो", "कार्ट", "cart", "भेजो",
        "send", "खरीद", "buy", "ऑर्डर", "order", "डाउनलोड", "download", "सब्सक्राइब", "subscribe", "लाइक", "like", "शेयर", "share")

    private fun has(t: String, w: List<String>) = w.any { t.contains(it) }

    /** आख़िरी टुकड़ा सिर्फ़ "बताओ कौन सा है / कौन सा गाना आ रहा है"? */
    fun isTellAsk(tail: String): Boolean {
        val t = tail.lowercase().trim()
        if (t.isBlank() || has(t, DO)) return false
        return has(t, TELL) && has(t, WHAT) || (has(t, listOf("कौन सा", "कौन-सा", "कौनसा")) && has(t, listOf("आ रहा", "आया", "दिख", "है")))
    }

    /** पूरी बात: पहला हिस्सा सर्च / खोलना, आख़िरी "बताओ कौन सा है" */
    fun wantsReport(req: String): Boolean {
        val parts = LocalRouter.clausesOf(req)
        return parts.size >= 2 && isTellAsk(parts.last())
    }

    /** YouTube / दुकान की स्क्रीन के बटन-शब्द - नतीजे नहीं */
    private val CHROME = setOf("search", "home", "shorts", "subscriptions", "you", "library", "all", "videos", "live", "playlists", "channels",
        "filters", "cast", "notifications", "more options", "action menu", "back", "navigate up", "clear", "voice search", "search youtube",
        "सर्च", "होम", "शॉर्ट्स", "सदस्यताएं", "आप", "सभी", "वीडियो", "फ़िल्टर", "unwatched", "watched", "recently uploaded", "for you")

    private val NOISE = Regex("(?i)^(\\d+[.,]?\\d*\\s*[kmb]?\\s*(views|व्यूज़|बार देखा गया|subscribers)|\\d+\\s*(seconds?|minutes?|hours?|days?|weeks?|months?|years?)\\s*ago|\\d{1,2}:\\d{2}(:\\d{2})?|•.*)$")

    /**
     * स्क्रीन के लिखे (ऊपर से नीचे) -> असली नतीजों के नाम (पहले [max]).
     * YouTube का वीडियो-डिब्बा अक्सर "नाम - 3 minutes - Go to channel - ... - play video" लिखता है: पहला हिस्सा ही.
     */
    fun titles(lines: List<String>, query: String = "", max: Int = 5): List<String> {
        val q = query.lowercase().trim()
        val out = LinkedHashSet<String>()
        for (raw in lines) {
            val first = raw.split(" - ", " – ", "\n").first().trim()
            val t = first.trim().trimEnd('.', '…')
            val low = t.lowercase()
            if (t.length < 6 || t.length > 140) continue
            if (low in CHROME || NOISE.matches(t) || (q.isNotBlank() && low == q)) continue
            if (!t.any { it.isLetter() }) continue
            if (low.startsWith("go to channel") || low.startsWith("play video") || low.startsWith("more options") || low.contains("search for")) continue
            out.add(t)
            if (out.size >= max) break
        }
        return out.toList()
    }

    /** DK लाइव को रिपोर्ट */
    fun note(did: String, titles: List<String>): String =
        "DONE_AND_READ: $did. ON THE SCREEN NOW (top results, read directly from the screen, first = top): " +
            titles.mapIndexed { i, t -> "${i + 1}) $t" }.joinToString("; ") +
            ". Tell the user in ONE short Hindi line which one is on top (the first) and, if useful, the next one. Do not call any tool for this."
}

object ScreenReport {
    /** स्क्रीन थमने का ज़्यादा से ज़्यादा इंतज़ार */
    const val SETTLE_MS = 2_500L

    /** स्क्रीन थमते ही ऊपर से नीचे लिखे / बताए नाम (AI नहीं) */
    suspend fun read(svc: DKAccessibilityService, query: String): List<String> {
        try { svc.waitSettle(svc.currentPackage(), newApp = false, maxMs = SETTLE_MS) } catch (e: Exception) { Quiet.note(e) }
        repeat(3) { attempt ->
            val lines = try {
                svc.readScreen()
                svc.elements.sortedBy { it.bounds.top }.flatMap { e ->
                    listOfNotNull(e.node.text?.toString(), e.node.contentDescription?.toString()).filter { it.isNotBlank() }
                }
            } catch (e: Exception) { Quiet.note(e); emptyList() }
            val t = ScreenReportRules.titles(lines, query)
            if (t.isNotEmpty()) return t
            if (attempt < 2) delay(400)
        }
        return emptyList()
    }
}
