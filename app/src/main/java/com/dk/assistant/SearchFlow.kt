package com.dk.assistant

/** 4 दिसंबर 2026 (मालिक: "सर्च बटन उसे मालूम होना चाहिए"): ऐप में खोज की सच्ची जाँच - pure (JVM test) */
object SearchFlow {
    private fun norm(s: String) = s.lowercase().replace(Regex("\\s+"), " ").trim()

    /** स्क्रीन के किसी text में पूरा [q] (छोटे-बड़े अक्षर / खाली जगह का फ़र्क नहीं) */
    fun shown(texts: List<String>, q: String): Boolean {
        val k = norm(q)
        if (k.isEmpty()) return false
        return texts.any { norm(it).contains(k) }
    }

    /** Enter के बाद स्क्रीन सच में बदली? (बहुत कम फ़र्क = नहीं) */
    fun changed(before: List<String>, after: List<String>): Boolean {
        val b = before.toSet(); val a = after.toSet()
        val diff = (a - b).size + (b - a).size
        return diff >= 3 || (a.size + b.size > 0 && diff * 5 >= maxOf(a.size, b.size))
    }
}
