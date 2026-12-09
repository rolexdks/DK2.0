package com.dk.assistant.typewriter

/**
 * कीबोर्ड का क्लिपबोर्ड इतिहास - सिर्फ़ मेमोरी में (फ़ाइल / सर्वर पर कभी नहीं), [MAX] आइटम, [TTL_MS] बाद अपने-आप हटे.
 * पासवर्ड जैसा / ऐप ने "sensitive" बताया = रखा ही नहीं जाता. Android import नहीं -> JVM test.
 */
class TwClip(private val now: () -> Long = System::currentTimeMillis) {
    private data class Item(val text: String, val at: Long, val pinned: Boolean = false)
    private val items = ArrayList<Item>()

    fun add(text: String?, sensitive: Boolean) {
        val t = text?.toString().orEmpty()
        if (t.isBlank() || sensitive || looksSecret(t) || t.length > MAX_LEN) return
        items.removeAll { it.text == t }
        items.add(0, Item(t, now()))
        while (items.size > MAX) items.removeAt(items.size - 1)
    }

    fun list(): List<String> {
        val n = now()
        items.removeAll { n - it.at > TTL_MS }
        return items.map { it.text }
    }

    fun remove(text: String) { items.removeAll { it.text == text } }

    fun clear() = items.clear()

    companion object {
        const val MAX = 6
        const val TTL_MS = 30 * 60 * 1000L
        const val MAX_LEN = 4000

        /** OTP / पासवर्ड जैसा दिखे (बिना जगह, अक्षर+अंक+चिह्न मिले-जुले; या सिर्फ़ 4-8 अंक) = मत रखो */
        fun looksSecret(t: String): Boolean {
            val s = t.trim()
            if (Regex("^\\d{4,8}$").matches(s)) return true
            if (s.length in 8..64 && !s.contains(' ')) {
                val kinds = listOf(s.any { it.isLowerCase() }, s.any { it.isUpperCase() }, s.any { it.isDigit() }, s.any { !it.isLetterOrDigit() }).count { it }
                if (kinds >= 3 && !s.contains("://") && !s.contains('@')) return true
            }
            return false
        }
    }
}
