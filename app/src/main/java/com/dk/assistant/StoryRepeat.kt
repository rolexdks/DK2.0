package com.dk.assistant

/**
 * 30 दिसंबर 2026 (मालिक: "कोई भी चीज़ repeated नहीं होनी चाहिए ... जो बार-बार हो रही हो").
 * असली वजह: code सिर्फ़ एक ही भाग में हूबहू वही संवाद ([StoryRetention.repeated]) और हूबहू वही नरेशन लाइन
 * ([StoryReview.beatRepeats]) पकड़ता था. "आँखों में आँसू आ गए" जैसा टुकड़ा अलग-अलग लाइनों / भागों में 3-4 बार आए
 * = कोई नहीं पकड़ता था, और "दोबारा लिखो" को पता ही नहीं होता था कि कौन-सा टुकड़ा कहाँ दोहराया है.
 * यह पूरी कहानी (संवाद + नरेशन) में 4 शब्दों के दोहराए टुकड़े गिनता है.
 */
object StoryRepeat {
    /** इतने शब्दों का टुकड़ा */
    const val N = 4
    /** पूरी कहानी में इतनी बार = दोहराव (2 बार चल जाता है) */
    const val TIMES = 3
    /** एक बार में ज़्यादा से ज़्यादा इतने टुकड़े बताओ */
    const val MAX = 5

    data class Rep(val phrase: String, val count: Int, val parts: List<Int>) {
        /** सुधार किस भाग में हो: आख़िरी जगह जहाँ यह आया (पहली बार वाला वैसा ही रहे) */
        val fixPart get() = parts.lastOrNull() ?: 0
    }

    private val STOP = setOf(
        "है", "हैं", "था", "थी", "थे", "हो", "के", "की", "का", "को", "में", "से", "ने", "और", "तो", "भी", "ही", "नहीं", "न",
        "यह", "वह", "ये", "वो", "एक", "कि", "पर", "मैं", "तुम", "आप", "हम", "मुझे", "तुम्हें", "उसे", "उसने", "उसकी", "उसका",
        "उसके", "अब", "क्या", "जो", "जब", "तब", "रहा", "रही", "रहे", "गया", "गई", "गए", "कर", "दिया", "लिया", "बहुत",
        "the", "a", "an", "is", "was", "and", "to", "of", "in", "he", "she", "it", "i", "you"
    )

    /** लाइन के बोले/कहे शब्द (नाम (संकेत): / नरेशन: हटाकर) */
    private fun words(line: String): List<String> {
        val t = line.trim()
        if (t.isEmpty() || StoryCraft.isCue(t)) return emptyList()
        val body = if (StoryCraft.isNarration(t)) StoryCraft.stripNarr(t) else StoryFix.spoken(t) ?: t
        return body.lowercase().split(Regex("[^\\p{L}\\p{M}]+")).filter { it.length >= 2 }
    }

    /** पूरी कहानी के दोहराए टुकड़े (सबसे ज़्यादा बार वाले पहले, एक-दूसरे में घुसे टुकड़े एक बार) */
    fun phrases(parts: List<String>): List<Rep> {
        val count = HashMap<String, Int>()
        val where = HashMap<String, MutableList<Int>>()
        parts.forEachIndexed { i, p ->
            p.lines().forEach { l ->
                val w = words(l)
                for (j in 0..w.size - N) {
                    val g = w.subList(j, j + N)
                    if (g.count { it !in STOP } < 2) continue
                    val key = g.joinToString(" ")
                    count[key] = (count[key] ?: 0) + 1
                    where.getOrPut(key) { mutableListOf() }.add(i + 1)
                }
            }
        }
        val out = mutableListOf<Rep>()
        count.filter { it.value >= TIMES }.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .forEach { (k, v) ->
                val ws = k.split(' ').toSet()
                if (out.none { r -> r.phrase.split(' ').count { it in ws } >= N - 1 } && out.size < MAX)
                    out.add(Rep(k, v, where[k].orEmpty().distinct().sorted()))
            }
        return out
    }

    /** इस भाग [n] में आए दोहराए टुकड़े (पहले के भाग + यह भाग मिलाकर गिने) */
    fun inPart(text: String, n: Int, earlier: List<String>): List<Rep> =
        phrases(earlier.take(n - 1) + text).filter { (earlier.take(n - 1).size + 1) in it.parts }

    /** दोबारा लिखने वाली AI के लिए: ये टुकड़े फिर मत लिखो */
    fun avoidNote(parts: List<String>): String {
        val r = phrases(parts)
        if (r.isEmpty()) return ""
        return "REPEATED PHRASES already overused in this story (measured by code) - do NOT write them again in this part, use fresh words and a fresh reaction: " +
            r.joinToString("; ") { "\"${it.phrase}\" (${it.count} times, parts ${it.parts.joinToString(",")})" } + ". "
    }
}
