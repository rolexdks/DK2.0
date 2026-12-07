package com.dk.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 7 दिसंबर 2026 (मालिक: टिकाऊपन, चरण 6a): कई कामों वाली कतार ([TaskRunQueue]) फ़ाइल में - ऐप / फ़ोन बीच में बंद हुआ तो
 * दोबारा खुलने पर पूछो "पिछला काम अधूरा है, आगे करूँ?". पूरा होने / "रुको" पर फ़ाइल मिटती है. 6 घंटे से पुरानी = नहीं पूछते.
 */
object QueueSave {
    private const val FILE = "dk_task_queue.json"
    const val MAX_AGE_MS = 6 * 60 * 60_000L

    /** pure: बचे काम -> JSON */
    fun encode(left: List<TaskQueue.Item>, now: Long): String = JSONObject().put("at", now)
        .put("items", JSONArray().apply { left.forEach { put(JSONObject().put("text", it.text).put("domain", it.domain)) } }).toString()

    /** pure: JSON -> बचे काम (पुराना / गड़बड़ = खाली) */
    fun decode(s: String?, now: Long): List<String> = try {
        val o = JSONObject(s ?: "")
        if (now - o.optLong("at") > MAX_AGE_MS) emptyList()
        else o.optJSONArray("items")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("text")?.takeIf { t -> t.isNotBlank() } } }.orEmpty()
    } catch (_: Exception) { emptyList() }

    /** pure: फिर से चलाने वाली एक बात ("A, फिर B, फिर C") */
    fun resumeText(items: List<String>): String = items.joinToString(", फिर ")

    private fun f(c: Context) = File(c.applicationContext.filesDir, FILE)

    fun save(c: Context, left: List<TaskQueue.Item>) {
        try { if (left.isEmpty()) clear(c) else f(c).writeText(encode(left, System.currentTimeMillis())) } catch (e: Exception) { Quiet.note(e) }
    }

    fun clear(c: Context) { try { f(c).delete() } catch (e: Exception) { Quiet.note(e) } }

    fun pending(c: Context): List<String> = try { val x = f(c); if (x.exists()) decode(x.readText(), System.currentTimeMillis()) else emptyList() } catch (_: Exception) { emptyList() }

    @Volatile private var askedThisRun = false
    /** कतार अभी चल रही है (तब फ़ाइल = चलता काम, पूछना नहीं) */
    @Volatile var live = false

    /** MainActivity.onResume: कतार अभी नहीं चल रही और फ़ाइल में अधूरे काम = एक बार पूछो */
    fun maybeAsk(a: android.app.Activity) {
        if (askedThisRun) return
        if (live) return
        val left = pending(a)
        if (left.isEmpty()) return
        askedThisRun = true
        try {
            android.app.AlertDialog.Builder(a)
                .setTitle("पिछला काम अधूरा है")
                .setMessage("पिछला काम अधूरा है, आगे करूँ?\n\n" + left.mapIndexed { i, t -> "${i + 1}) ${t.take(60)}" }.joinToString("\n"))
                .setPositiveButton("हाँ, आगे करो") { _, _ ->
                    clear(a)
                    val s = DKAccessibilityService.instance
                    if (s == null) android.widget.Toast.makeText(a, "पहले DK की Accessibility सेवा चालू कीजिए", android.widget.Toast.LENGTH_LONG).show()
                    else s.runCommand(resumeText(left))
                }
                .setNegativeButton("नहीं, छोड़ दो") { _, _ -> clear(a) }
                .show()
        } catch (e: Exception) { Quiet.note(e) }
    }
}
