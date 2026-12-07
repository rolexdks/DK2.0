package com.dk.assistant

import android.content.Context
import org.json.JSONObject

/**
 * 7 दिसंबर 2026 (मालिक: स्पीड, चरण 6c): YouTube पर बार-बार चलाए जाने वाले गानों का video ID याद (cache) -
 * दूसरी बार "भजन चलाओ" = YouTube का results पेज खोले बिना सीधे वीडियो (1-3 सेकंड बचते हैं). 14 दिन तक, ज़्यादा से ज़्यादा 200.
 * ID न मिले / देर हो = साथ-साथ तैयार search Intent (पहले जैसा). Pure हिस्सा JVM test.
 */
object YtIdCache {
    private const val PREF = "dk_yt_ids"
    const val MAX = 200
    const val TTL_MS = 14L * 24 * 60 * 60_000L
    /** ID ढूँढने की सबसे लंबी राह - फिर सीधे खोज (search Intent) */
    const val LOOKUP_MS = 3000L

    /** pure: "Arijit Singh के गाने!" और "arijit singh ke gaane" अलग; सिर्फ़ छोटे-बड़े अक्षर / चिह्न / खाली जगह एक जैसे */
    fun key(q: String): String = q.lowercase().replace(Regex("[\\p{Punct}।]+"), " ").trim().replace(Regex("\\s+"), " ")

    /** pure: YouTube video id जैसा? (11 अक्षर) */
    fun validId(id: String?): Boolean = id != null && Regex("^[A-Za-z0-9_-]{11}$").matches(id)

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun get(c: Context, q: String, now: Long = System.currentTimeMillis()): String? = try {
        val k = key(q)
        if (k.isBlank()) null
        else sp(c).getString(k, null)?.let { JSONObject(it) }?.takeIf { now - it.optLong("at") < TTL_MS }?.optString("id")?.takeIf { validId(it) }
    } catch (_: Exception) { null }

    fun put(c: Context, q: String, id: String, now: Long = System.currentTimeMillis()) {
        val k = key(q)
        if (k.isBlank() || !validId(id)) return
        try {
            val p = sp(c)
            val e = p.edit().putString(k, JSONObject().put("id", id).put("at", now).toString())
            val all = p.all
            if (all.size >= MAX) {
                // सबसे पुराने हटाओ
                all.entries.sortedBy { (_, v) -> try { JSONObject(v.toString()).optLong("at") } catch (_: Exception) { 0L } }
                    .take(all.size - MAX + 1).forEach { e.remove(it.key) }
            }
            e.apply()
        } catch (ex: Exception) { Quiet.note(ex) }
    }
}
