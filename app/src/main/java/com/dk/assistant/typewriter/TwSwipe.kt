package com.dk.assistant.typewriter

/**
 * 9 दिसंबर 2026: swipe typing (उँगली उठाए बिना अक्षरों पर फिसलना). उँगली जिन बटनों से गुज़री उनका क्रम ([path]) मिलता है;
 * शब्द = पहला अक्षर पहले बटन से, आख़िरी आख़िरी से, और बीच के अक्षर उसी क्रम में रास्ते में कहीं (दोहरे अक्षर एक बटन पर).
 * आम शब्द पहले ([words] का क्रम = कितना आम). Android import नहीं -> JVM test.
 */
object TwSwipe {
    /** रास्ते से मिलते-जुलते शब्द (सबसे अच्छा पहले) */
    fun match(path: String, words: List<String>, n: Int = 3): List<String> {
        val p = squeeze(path.lowercase())
        if (p.length < 2) return emptyList()
        val first = p.first()
        val last = p.last()
        val out = ArrayList<Pair<String, Double>>()
        words.forEachIndexed { rank, w0 ->
            val w = w0.lowercase()
            if (w.length < 2 || w.first() != first || w.last() != last) return@forEachIndexed
            if (!subsequence(squeeze(w), p)) return@forEachIndexed
            // ज़्यादा अक्षर रास्ते से मिलें = बेहतर; आम शब्द = बेहतर
            val cover = squeeze(w).length.toDouble() / p.length
            val score = cover * 3.0 + 1.0 / (1 + rank / 200.0)
            out.add(w0 to score)
        }
        return out.sortedByDescending { it.second }.map { it.first }.distinct().take(n)
    }

    private fun squeeze(s: String): String {
        val sb = StringBuilder()
        for (ch in s) if (sb.isEmpty() || sb.last() != ch) sb.append(ch)
        return sb.toString()
    }

    private fun subsequence(w: String, p: String): Boolean {
        var i = 0
        for (ch in p) { if (i < w.length && w[i] == ch) i++ }
        return i == w.length
    }
}
