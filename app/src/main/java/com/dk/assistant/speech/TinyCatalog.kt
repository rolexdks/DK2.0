package com.dk.assistant.speech

import org.json.JSONArray

/**
 * models.json (https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models.json) के नियम - Android नहीं (JVM test).
 * INTEGRATION.md: हर कोड के लिए वह entry जिसका version सबसे बड़ा हो पर tinyasr_version() से बड़ा नहीं; बराबर = पहली.
 * कोड: छोटे-बड़े अक्षर बराबर, "_" = "-".
 */
object TinyCatalog {
    const val URL = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models.json"
    const val VAD = "silero-vad"

    data class Entry(val languages: List<String>, val url: String, val version: Int) {
        /** उतरी (gzip खुली) फ़ाइल का नाम: ".../hi-mr-ur.tzf.gz" -> "hi-mr-ur.tzf" */
        val fileName: String get() = url.substringAfterLast('/').removeSuffix(".gz")
        fun has(code: String): Boolean = languages.any { norm(it) == norm(code) }
    }

    fun norm(code: String): String = code.trim().lowercase().replace('_', '-')

    fun parse(json: String): List<Entry> {
        val a = JSONArray(json)
        val out = ArrayList<Entry>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val ls = o.optJSONArray("languages") ?: continue
            val url = o.optString("model")
            if (!url.startsWith("https://")) continue
            out += Entry((0 until ls.length()).map { ls.optString(it) }.filter { it.isNotBlank() }, url, o.optInt("version", Int.MAX_VALUE))
        }
        return out
    }

    fun resolve(entries: List<Entry>, lib: Int): Map<String, Entry> {
        val best = LinkedHashMap<String, Entry>()
        for (e in entries) {
            if (e.version > lib) continue
            for (c in e.languages) {
                val k = norm(c)
                val old = best[k]
                if (old == null || e.version > old.version) best[k] = e
            }
        }
        return best
    }

    /** इस भाषा के लिए उतारनी फ़ाइलें: भाषा वाली + silero-vad (बस). कोई न मिले = खाली */
    fun needed(best: Map<String, Entry>, lang: DkSpeechLang): List<Entry> {
        val m = best[norm(lang.code)] ?: return emptyList()
        val v = best[VAD] ?: return emptyList()
        return listOf(m, v)
    }
}
