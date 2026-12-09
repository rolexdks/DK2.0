package com.dk.assistant

/**
 * 9 दिसंबर 2026 (मालिक): "मेरा Instagram खोलो, मेरी लास्ट रील पर जो कमेंट आए हैं, ऊपर से 10 या 12 कमेंट का
 * रिप्लाई खुद देखकर दे दो" - एक-एक करके, ध्यान से.
 *
 * हर कमेंट कतार का अलग काम (domain = "igreply", message = कमेंट नंबर) - फ़ोन एजेंट के एक चक्कर (20 कदम) में
 * एक ही रिप्लाई, इसलिए 10-12 रिप्लाई भी पूरे होते हैं. दो रिप्लाई के बीच होम नहीं (कमेंट वाली स्क्रीन खुली रहे).
 * कमेंट करना सिर्फ़ इसी साफ़ हुक्म पर (कतार का आम नियम "कमेंट मत करो" यहाँ नहीं - [note]).
 * Android import नहीं -> JVM test ([IgReplyTest]).
 */
object IgReply {
    const val DOMAIN = "igreply"
    const val DEFAULT_N = 10
    const val MAX_N = 15

    private val IG = Regex("(इंस्टाग्राम|इंस्टा|instagram|\\binsta\\b)", RegexOption.IGNORE_CASE)
    private val COMMENT = Regex("(कमेंट|कॉमेंट|कमेंट्स|comment|टिप्पणी)", RegexOption.IGNORE_CASE)
    private val REPLY = Regex("(रिप्लाई|रिप्लाइ|reply|replies|जवाब|उत्तर)", RegexOption.IGNORE_CASE)
    private val POSTISH = Regex("(रील|reel|पोस्ट|post|वीडियो|video)", RegexOption.IGNORE_CASE)
    /** "कमेंट पढ़कर बताओ" (रिप्लाई नहीं) / "रिप्लाई मत करो" = यह काम नहीं */
    private val NOT = Regex("((रिप्लाई|reply|जवाब)\\s*(मत|नहीं|nahi|mat)|don'?t\\s+reply)", RegexOption.IGNORE_CASE)

    private val HI_NUM = mapOf(
        // "एक" / "दो" नहीं - "एक-एक करके", "रिप्लाई दे दो" में आते हैं
        "तीन" to 3, "चार" to 4, "पाँच" to 5, "पांच" to 5, "छह" to 6, "छः" to 6, "सात" to 7, "आठ" to 8, "नौ" to 9,
        "दस" to 10, "ग्यारह" to 11, "बारह" to 12, "तेरह" to 13, "चौदह" to 14, "पंद्रह" to 15, "पन्द्रह" to 15, "बीस" to 20
    )

    /** रिप्लाई का हुक्म है? कितने कमेंट (null = नहीं) */
    fun count(text: String): Int? {
        val t = text.trim()
        if (!IG.containsMatchIn(t) || !COMMENT.containsMatchIn(t) || !REPLY.containsMatchIn(t) || NOT.containsMatchIn(t)) return null
        if (!POSTISH.containsMatchIn(t)) return null
        val t2 = t.map { c -> if (c in '०'..'९') '0' + (c - '०') else c }.joinToString("")
        // "10 या 12" = पहला नंबर (कम वाला - ध्यान से, ज़्यादा नहीं)
        val n = Regex("\\d{1,2}").findAll(t2).mapNotNull { it.value.toIntOrNull() }.firstOrNull { it in 1..50 }
            ?: t2.split(Regex("[\\s,।]+")).firstNotNullOfOrNull { HI_NUM[it] }
            ?: DEFAULT_N
        return n.coerceIn(1, MAX_N)
    }

    fun items(n: Int): List<TaskQueue.Item> = (1..n).map { k ->
        TaskQueue.Item("Instagram की आख़िरी रील पर ऊपर से कमेंट नंबर $k का रिप्लाई करो", DOMAIN, message = k.toString())
    }

    /** कतार में आई बात: Instagram रिप्लाई = हर कमेंट अलग काम */
    fun expand(item: TaskQueue.Item): List<TaskQueue.Item> {
        if (item.kind != TaskQueue.Kind.NORMAL || item.domain == DOMAIN) return listOf(item)
        val n = count(item.text) ?: return listOf(item)
        return items(n)
    }

    fun isItem(item: TaskQueue.Item) = item.domain == DOMAIN

    fun number(item: TaskQueue.Item): Int = item.message.toIntOrNull() ?: 1

    /** दो रिप्लाई के बीच होम नहीं - कमेंट वाली स्क्रीन वहीं रहे (पिछला ठीक चला हो तभी) */
    fun keepScreen(prev: TaskQueue.Item, next: TaskQueue.Item, prevOk: Boolean) = prevOk && isItem(prev) && isItem(next)

    /** पिछले रिप्लाई के नतीजे से "@नाम" (उसे दोबारा जवाब नहीं) */
    fun who(detail: String): String? = Regex("@([A-Za-z0-9._]{2,30})").find(detail)?.groupValues?.get(1)

    /**
     * एजेंट का नोट (कतार का "कमेंट मत करो" वाला आम नियम इसकी जगह). [k] = कौन-सा कमेंट, [done] = जिन्हें जवाब दे दिया.
     */
    fun note(k: Int, done: List<String>): String = buildString {
        append("THIS IS ONE TASK FROM A LIST: the owner himself asked DK to reply to the comments on HIS OWN latest Instagram reel, one by one. ")
        append("Now reply to ONLY ONE comment: number $k from the top. Steps: ")
        append("1) If the comments of the latest reel are already open on screen, continue there. Otherwise open Instagram -> his own profile (bottom-right profile icon) -> ")
        append("the Reels tab -> the FIRST (newest) reel -> tap the comment icon. ")
        append("2) Count comments from the top (only top-level comments by OTHER people; skip his own comments, pinned replies by him, and comments he already replied to). ")
        if (done.isNotEmpty()) append("Already replied in this list (skip these accounts): ${done.joinToString(", ") { "@$it" }}. ")
        append("Scroll the comment list slowly only if comment $k is not visible. ")
        append("3) Read that comment fully. Tap its \"Reply\" button, write ONE short, polite, warm reply (max 15 words) that fits what the comment says, ")
        append("in the same language / script the commenter used (Hindi, Hinglish or English). No links, no phone numbers, no promises, no personal details, nothing rude; ")
        append("a thank-you for praise, a short honest answer for a question. If the comment is abusive, spam or only a link, do NOT reply - skip it and finish with \"छोड़ दिया\". ")
        append("4) Tap Post / send once and check the reply appears. Do not like, follow, delete, pin, report or open other posts. ")
        append("Final reply in Hindi exactly like: \"@<username> के कमेंट \\\"<short comment>\\\" का रिप्लाई दिया: \\\"<your reply>\\\"\". ")
        append("If there is no comment number $k (fewer comments), finish with \"कमेंट नंबर $k नहीं है\".")
    }

    /** पिछले किसी रिप्लाई में "कमेंट नंबर N नहीं है" = आगे के कमेंट भी नहीं (बेकार चक्कर नहीं) */
    fun noMore(results: List<TaskQueue.Result>): Boolean = results.any { isItem(it.item) && Regex("कमेंट नंबर \\d+ नहीं है").containsMatchIn(it.detail) }

    /** कतार का सार: "Instagram पर 10 में से 9 कमेंट का रिप्लाई दिया" (null = यह काम कतार में नहीं था) */
    fun summaryLine(results: List<TaskQueue.Result>): String? {
        val r = results.filter { isItem(it.item) }
        if (r.isEmpty()) return null
        val ok = r.count { it.ok && !Regex("(छोड़ दिया|नहीं है)").containsMatchIn(it.detail) }
        return "Instagram की आख़िरी रील पर ${r.size} में से $ok कमेंट का रिप्लाई दिया।"
    }
}
