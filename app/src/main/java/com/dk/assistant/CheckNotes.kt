package com.dk.assistant

import org.json.JSONArray

/**
 * 2 दिसंबर 2026 (मालिक: "GitHub के अपने tool इस्तेमाल करो, AI कम"): fail हुए check की GitHub Checks API annotations -
 * पक्की "फ़ाइल:लाइन: गलती" (lint/detekt/compiler/test के problem matcher). log के ऊपर रखी जाती हैं ताकि डिबग में
 * पूरा log पढ़ने/खोजने के चक्कर न लगें. JUnit: CheckNotesDec2Test
 */
object CheckNotes {
    const val HEADER = "CHECK ANNOTATIONS (exact file:line from GitHub Checks):"
    const val MAX = 30

    /** /check-runs/{id}/annotations का जवाब -> "path:line: [level] message" (सिर्फ़ असली फ़ाइल वाली, failure/warning) */
    fun format(a: JSONArray?): List<String> = (0 until (a?.length() ?: 0)).mapNotNull { i ->
        val o = a!!.optJSONObject(i) ?: return@mapNotNull null
        val path = o.optString("path")
        val level = o.optString("annotation_level")
        if (path.isBlank() || path == ".github" || level == "notice") return@mapNotNull null
        val line = o.optInt("start_line", 0)
        "$path:$line: [$level] " + o.optString("message").lines().first().trim().take(220)
    }

    /** log के ऊपर जोड़ो (कुछ न मिले = log वैसा ही) */
    fun prefix(notes: List<String>, log: String): String =
        if (notes.isEmpty()) log else HEADER + "\n" + notes.distinct().take(MAX).joinToString("\n") + "\n\n" + log
}
