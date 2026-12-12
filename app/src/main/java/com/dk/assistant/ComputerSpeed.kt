package com.dk.assistant

import org.json.JSONObject

/**
 * 12 दिसंबर 2026 (मालिक: "DK कंप्यूटर रिसर्च में बहुत स्लो - जितना फास्ट हो सके उतना, अच्छे तरीके से").
 *
 * जड़ (ComputerAgent.run की जाँच): हर कदम = एक पूरा AI चक्कर (जवाब में 5-30 सेकंड). "web_search" में एक बार में सिर्फ़ एक
 * query - 4 अलग कोण से खोज = 4 AI चक्कर + 4 खोजें एक के बाद एक. योजना (makePlan) भी उसी भारी मॉडल पर. वही query दोबारा
 * (जाँच के बाद / सहायकों में) = फिर से पूरी खोज.
 *
 * इलाज: [queries] = एक कदम में कई खोजें (सब एक साथ, ComputerAgent में), [cached] = वही खोज 10 मिनट तक दोबारा नहीं,
 * योजना हल्के मॉडल पर (न चले = वही भारी). Pure हिस्सा JUnit से.
 */
object ComputerSpeed {
    /** एक कदम में इतनी खोजें तक */
    const val MAX_QUERIES = 5

    /** {"query":"..."} या {"queries":["...","..."]} (दोनों भी) → खोजें (खाली/दोहराई नहीं) */
    fun queries(a: JSONObject): List<String> {
        val out = LinkedHashSet<String>()
        a.optString("query").trim().takeIf { it.isNotBlank() }?.let { out.add(it) }
        val arr = a.optJSONArray("queries")
        if (arr != null) for (i in 0 until arr.length()) arr.optString(i).trim().takeIf { it.isNotBlank() }?.let { out.add(it) }
        return out.distinctBy { it.lowercase() }.take(MAX_QUERIES)
    }

    const val CACHE_MS = 10 * 60_000L
    private const val CACHE_MAX = 40
    private val cache = LinkedHashMap<String, Pair<Long, String>>()

    /** खोज का पक्का नतीजा 10 मिनट तक याद (गलती कभी याद नहीं - अगली बार फिर खोज) */
    fun cached(q: String, n: Int, now: () -> Long = System::currentTimeMillis, run: () -> String): String {
        val k = q.trim().lowercase() + "|" + n
        synchronized(cache) { cache[k]?.let { (t, v) -> if (now() - t < CACHE_MS) return v else cache.remove(k) } }
        val v = run()
        synchronized(cache) {
            cache[k] = now() to v
            while (cache.size > CACHE_MAX) cache.remove(cache.keys.first())
        }
        return v
    }

    internal fun clear() = synchronized(cache) { cache.clear() }
}
