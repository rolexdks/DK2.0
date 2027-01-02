package com.dk.assistant.speech

import org.json.JSONArray

/**
 * tinyasr_session_push / finish की JSON events - Android नहीं (JVM test).
 * commit = पक्के शब्द (जोड़ो), partial = open + tail (पिछला अधूरा बदलो), eou = p > 0.5 वाक्य पूरा, replace = सब बदलो.
 * शब्दों के बीच space, सिवाय "join": true के.
 */
object TinyEvents {
    sealed class Ev {
        data class Commit(val text: String) : Ev()
        data class Partial(val text: String) : Ev()
        data class Eou(val p: Float) : Ev()
        data class Replace(val text: String) : Ev()
    }

    /** वाक्य पूरा माना जाए (tinyasr.h: > 0.5) */
    const val EOU_P = 0.5f

    fun words(vararg arrays: JSONArray?): String {
        val sb = StringBuilder()
        for (a in arrays) {
            if (a == null) continue
            for (i in 0 until a.length()) {
                val w = a.optJSONObject(i) ?: continue
                val t = w.optString("text")
                if (t.isEmpty()) continue
                if (sb.isNotEmpty() && !w.optBoolean("join")) sb.append(' ')
                sb.append(t)
            }
        }
        return sb.toString()
    }

    fun parse(json: String?): List<Ev> {
        if (json.isNullOrBlank()) return emptyList()
        val a = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Ev>()
        for (i in 0 until a.length()) {
            val e = a.optJSONObject(i) ?: continue
            when (e.optString("type")) {
                "commit" -> out += Ev.Commit(words(e.optJSONArray("words")))
                "partial" -> out += Ev.Partial(words(e.optJSONArray("open"), e.optJSONArray("tail")))
                "eou" -> out += Ev.Eou(e.optDouble("p", 0.0).toFloat())
                "replace" -> out += Ev.Replace(words(e.optJSONArray("words")))
            }
        }
        return out
    }

    /** tinyasr_file_next के टुकड़े ({"text","start","end"}) जोड़कर पूरा लेख */
    fun fileText(json: String?): String {
        if (json.isNullOrBlank()) return ""
        val a = runCatching { JSONArray(json) }.getOrNull() ?: return ""
        return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("text")?.trim() }
            .filter { it.isNotEmpty() }.joinToString(" ")
    }

    /** पक्का + अधूरा जोड़ (बीच में एक space) */
    fun join(a: String, b: String): String = when {
        a.isBlank() -> b.trim()
        b.isBlank() -> a.trim()
        else -> a.trimEnd() + " " + b.trimStart()
    }
}
