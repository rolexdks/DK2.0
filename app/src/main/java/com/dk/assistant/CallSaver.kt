package com.dk.assistant

import org.json.JSONObject
import java.io.File

/**
 * 2 दिसंबर 2026 (मालिक: "छोटे साफ़ काम पर AI की बेवजह कॉल नहीं"): code से तय - कौन-सी AI कॉल छोड़ी जा सकती है.
 * 1) मैनेजर ने छोटे साफ़ काम की पूरी समझ (spec + area असली फ़ाइल) खुद दे दी = प्रॉम्प्ट इंजीनियर के चक्कर नहीं
 * 2) CI सच में पास + छोटा बदलाव + पक्की QA जाँच साफ़ = अलग AI QA नहीं
 * 3) रिपो का नक्शा (RepoMap) फ़ाइल में सेव - वही फ़ाइलें = दोबारा नहीं बनता. JUnit: CallSaverDec2Test
 */
object CallSaver {
    const val MAX_AREA = 3
    const val MAX_ACCEPT = 4

    /** मैनेजर का JSON छोटे साफ़ काम की पूरी समझ है? (area की हर फ़ाइल सच में रिपो में हो, कोई सवाल न हो) */
    fun fastSpec(o: JSONObject?, files: Collection<String>): Boolean {
        if (o == null) return false
        if (o.optString("spec").isBlank() || o.optString("understood").isBlank()) return false
        if ((o.optJSONArray("questions")?.length() ?: 0) > 0) return false
        val area = Seven.strings(o.optJSONArray("area"))
        if (area.isEmpty() || area.size > MAX_AREA) return false
        val set = files.toHashSet()
        return area.all { a -> a.substringBefore(" - ").substringBefore(" — ").trim() in set }
    }

    /** CI पास के बाद AI QA छोड़ें? rows = (path, पहले, अब) */
    fun qaQuick(rows: List<Triple<String, String?, String?>>, hard: List<String>, acceptance: List<String>): Boolean =
        hard.isEmpty() && acceptance.size <= MAX_ACCEPT && CoderSpeed.perfQuick(rows)

    /** नक्शे की चाबी: हर फ़ाइल का path + लंबाई + hash (कुछ भी बदला = नई चाबी) */
    fun mapKey(ws: Map<String, String>, chars: Int): String {
        var h = chars.toLong()
        ws.keys.sorted().forEach { p -> h = h * 31 + p.hashCode(); h = h * 31 + ws[p]!!.length; h = h * 31 + ws[p]!!.hashCode() }
        return "${ws.size}:$h"
    }

    private const val FILE = "dk_repomap.txt"

    /** सेव नक्शा (चाबी मिली) या नया बनाकर सेव */
    fun map(ws: Map<String, String>, chars: Int, dir: File?, build: () -> String): String {
        val key = mapKey(ws, chars)
        val f = dir?.let { File(it, FILE) }
        try {
            if (f != null && f.exists()) {
                val t = f.readText()
                if (t.substringBefore('\n') == key) return t.substringAfter('\n')
            }
        } catch (e: Exception) { Quiet.note(e) }
        val m = build()
        try { f?.writeText(key + "\n" + m) } catch (e: Exception) { Quiet.note(e) }
        return m
    }
}
