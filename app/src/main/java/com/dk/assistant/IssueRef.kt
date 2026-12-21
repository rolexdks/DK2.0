package com.dk.assistant

/**
 * 21 दिसंबर 2026 (मालिक: "GitHub पर issue 724 है, कोडिंग एजेंट token की पूरी इजाज़त होने पर भी उसे ठीक नहीं कर पाता").
 *
 * जड़: एजेंट के पास GitHub issue पढ़ने का कोई रास्ता ही नहीं था - "issue 724 ठीक करो" पर उसे सिर्फ़ नंबर दिखता था,
 * issue में लिखी दिक्कत / रिपोर्ट नहीं. इसलिए वह अंदाज़े से गलत फ़ाइलें देखता या रुक जाता.
 *
 * अब: काम में issue का ज़िक्र (#724, issue 724, इशू 724, इश्यू नंबर 724…) = काम शुरू होने से पहले issue का पूरा विवरण
 * काम के साथ जुड़ता है ([block]), और PR में "Fixes #724" ([closing]) - merge होते ही GitHub issue अपने-आप बंद.
 * "PR #722" / "pull 722" वाले नंबर issue नहीं गिने जाते. Pure (Android नहीं) -> JVM test.
 */
object IssueRef {
    const val MAX_ISSUES = 3
    const val BODY_CHARS = 9_000
    const val COMMENTS = 6
    const val COMMENT_CHARS = 1_200

    private val WORD = Regex("(?i)(?:\\bissues?|\\bbug|इशू|इश्यू|इस्यू|इशु|ईशू|आईएसयू)\\s*(?:no\\.?|number|num|नंबर|नम्बर|नं\\.?|क्रमांक)?\\s*[#:]?\\s*(\\d{1,6})")
    private val HASH = Regex("#(\\d{1,6})\\b")
    private val PR_BEFORE = Regex("(?i)(?:\\bpr|\\bpull(?:\\s*request)?|पीआर|पी\\.आर\\.?)\\s*(?:no\\.?|number|नंबर|नं\\.?)?\\s*$")

    /** काम में किन issue नंबरों का ज़िक्र है (क्रम में, बिना दोहराव, ज़्यादा से ज़्यादा [MAX_ISSUES]) */
    fun numbers(task: String): List<Int> {
        val out = LinkedHashSet<Int>()
        WORD.findAll(task).forEach { m -> m.groupValues[1].toIntOrNull()?.let { out.add(it) } }
        HASH.findAll(task).forEach { m ->
            val before = task.substring(maxOf(0, m.range.first - 24), m.range.first)
            if (!PR_BEFORE.containsMatchIn(before)) m.groupValues[1].toIntOrNull()?.let { out.add(it) }
        }
        return out.filter { it > 0 }.take(MAX_ISSUES)
    }

    fun marker(n: Int) = "=== GITHUB ISSUE #$n"

    /** एजेंट के लिए issue का हिस्सा (अंग्रेज़ी निर्देश + मूल पाठ) */
    fun block(n: Int, title: String, state: String, labels: List<String>, body: String, comments: List<Pair<String, String>>): String = buildString {
        append("\n\n").append(marker(n)).append(" (").append(state.ifBlank { "open" })
        if (labels.isNotEmpty()) append(", labels: ").append(labels.joinToString())
        append("): ").append(title.trim()).append(" ===\n")
        val b = body.trim()
        append(if (b.isEmpty()) "(no description)" else if (b.length > BODY_CHARS) b.take(BODY_CHARS) + "\n…(issue text cut)" else b).append('\n')
        val last = comments.filter { it.second.isNotBlank() }.takeLast(COMMENTS)
        if (last.isNotEmpty()) {
            append("\n--- comments (latest ${last.size}) ---\n")
            last.forEach { (who, t) -> append("@").append(who.ifBlank { "user" }).append(": ").append(t.trim().take(COMMENT_CHARS)).append("\n") }
        }
        append("=== END ISSUE #$n ===\n")
        append("The user wants GitHub issue #$n handled. Read it fully, find the REAL root cause in the code (file:line) from the details above, ")
        append("fix that cause (not the symptom) and keep every old feature/test working. The PR will say \"Fixes #$n\" so merging closes the issue.")
    }

    /**
     * काम + जुड़ने वाला issue पाठ. [fetch] = GitHub से issue (null = नहीं मिला / PR है). जो issue पहले से काम में जुड़ा है
     * (\"आगे करो\" / मंज़ूरी के बाद) वह दोबारा नहीं माँगा जाता - पर नंबर फिर भी गिना जाता है (PR में Fixes के लिए).
     * @return (जोड़ने वाला पाठ, issue नंबर जो सच में issue हैं)
     */
    fun expand(task: String, fetch: (Int) -> String?): Pair<String, List<Int>> {
        val extra = StringBuilder(); val real = mutableListOf<Int>()
        for (n in numbers(task)) {
            if (task.contains(marker(n))) { real.add(n); continue }
            val t = fetch(n) ?: continue
            extra.append(t); real.add(n)
        }
        return extra.toString() to real
    }

    /** PR विवरण का आख़िरी हिस्सा: merge पर issue अपने-आप बंद */
    fun closing(nums: List<Int>): String = if (nums.isEmpty()) "" else "\n\n" + nums.distinct().joinToString("\n") { "Fixes #$it" } + "\n"
}
