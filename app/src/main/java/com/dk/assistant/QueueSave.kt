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

    /**
     * pure: बचे काम -> JSON. 15 दिसंबर 2026: + [done] = हो चुके काम की हालत (हुआ / नहीं हुआ, क्यों), [tries] = कितनी बार
     * अपने-आप आगे चलाई (क्रैश के चक्कर में बार-बार नहीं)
     */
    fun encode(left: List<TaskQueue.Item>, now: Long, done: List<TaskQueue.Result> = emptyList(), tries: Int = 0,
               sent: Collection<String> = emptyList()): String = JSONObject().put("at", now)
        .put("items", JSONArray().apply { left.forEach { put(JSONObject().put("text", it.text).put("domain", it.domain)) } })
        .put("done", JSONArray().apply { done.forEach { put(JSONObject().put("text", it.item.text).put("ok", it.ok).put("why", it.why)) } })
        .put("tries", tries).put("sent", JSONArray().apply { sent.forEach { put(it) } }).toString()

    /** 15 दिसंबर 2026: इतनी देर के अंदर कटी सूची (क्रैश / सेवा बंद) = सेवा लौटते ही अपने-आप वहीं से आगे; पुरानी = पहले जैसा पूछना */
    const val AUTO_MS = 10 * 60_000L
    /** एक ही सूची ज़्यादा से ज़्यादा इतनी बार अपने-आप आगे (हर बार क्रैश हो तो रुक जाए) */
    const val AUTO_TRIES = 2

    /** pure: अपने-आप आगे चलाने लायक बचे काम (ताज़ा, कोशिशें बाक़ी) + अगली कोशिश की गिनती; नहीं = null */
    fun autoLeft(s: String?, now: Long): Pair<List<String>, Int>? = try {
        val o = JSONObject(s ?: "")
        val t = o.optInt("tries", 0)
        val left = decode(s, now)
        if (left.isEmpty() || now - o.optLong("at") > AUTO_MS || t >= AUTO_TRIES) null else left to t + 1
    } catch (_: Exception) { null }

    /** pure: JSON -> बचे काम (पुराना / गड़बड़ = खाली) */
    fun decode(s: String?, now: Long): List<String> = try {
        val o = JSONObject(s ?: "")
        if (now - o.optLong("at") > MAX_AGE_MS) emptyList()
        else {
            val gone = sentIn(s)
            o.optJSONArray("items")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("text")?.takeIf { t -> t.isNotBlank() && t !in gone } } }.orEmpty()
        }
    } catch (_: Exception) { emptyList() }

    /**
     * 1 जनवरी 2027 (मालिक, चरण 2: "दोबारा शुरू करने पर संदेश दो बार न जाए"): जो काम भेज / मिटा दिया गया, उसका
     * निशान. pure: JSON -> भेजे जा चुके कामों के शब्द. [decode] / [autoLeft] इन्हें दोबारा नहीं लौटाते.
     */
    fun sentIn(s: String?): Set<String> = try {
        JSONObject(s ?: "").optJSONArray("sent")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf { t -> t.isNotBlank() } }.toSet() }.orEmpty()
    } catch (_: Exception) { emptySet() }

    /** अभी चल रहा काम (कतार का या अकेला एजेंटिक) - भेजा गया तो निशान इसी पर */
    @Volatile var current: String? = null
    private val sent = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    /** यह काम इस बार पहले ही भेजा जा चुका (दूसरी कोशिश / दोबारा शुरू) */
    fun wasSent(text: String): Boolean = text in sent

    /**
     * भेजना / मिटाना सफल हुआ = तुरंत फ़ाइल में लिखो (ऐप उसी पल बंद हो जाए तब भी दोबारा न जाए).
     * फ़ाइल में काम न हो (अकेला छोटा काम) = सिर्फ़ याद में.
     */
    fun markSent(c: Context) {
        val t = current?.takeIf { it.isNotBlank() } ?: return
        if (!sent.add(t)) return
        try {
            val x = f(c).takeIf { it.exists() }?.readText() ?: return
            val o = JSONObject(x)
            val a = o.optJSONArray("sent") ?: JSONArray().also { o.put("sent", it) }
            a.put(t)
            f(c).writeText(o.toString())
        } catch (e: Exception) { Quiet.note(e) }
    }

    /** pure: फिर से चलाने वाली एक बात ("A, फिर B, फिर C") */
    fun resumeText(items: List<String>): String = items.joinToString(", फिर ")

    private fun f(c: Context) = File(c.applicationContext.filesDir, FILE)

    fun save(c: Context, left: List<TaskQueue.Item>, done: List<TaskQueue.Result> = emptyList()) {
        try { if (left.isEmpty()) clear(c) else f(c).writeText(encode(left, System.currentTimeMillis(), done, tries, synchronized(sent) { sent.toList() })) } catch (e: Exception) { Quiet.note(e) }
    }

    /** अभी चल रही सूची कितनी बार अपने-आप आगे चली (फ़ाइल में साथ लिखा जाता है) */
    @Volatile var tries = 0
    /** अभी की सूची क्रैश के बाद अपने-आप आगे चली (DK लाइव बंद हो तो सार फ़ोन की आवाज़ में) */
    @Volatile var resumed = false

    /**
     * सेवा लौटी (क्रैश / Android ने बंद की): ताज़ा कटी सूची = वहीं से आगे, बिना पूछे. return = बचे काम (नहीं = खाली).
     * चलता हुआ काम भी फिर से - कतार का एजेंट पहले स्क्रीन देखता है कि हो तो नहीं चुका.
     */
    fun autoResume(c: Context): List<String> {
        if (live) return emptyList()
        val x = try { f(c).takeIf { it.exists() }?.readText() } catch (_: Exception) { null }
        val gone = sentIn(x)
        val (left, t) = autoLeft(x, System.currentTimeMillis()) ?: return emptyList()
        tries = t; resumed = true; askedThisRun = true
        // पहले से भेजे काम दोबारा नहीं - फिर भी याद रहें (आगे की कोशिश / सहेजना इन्हें न दोहराए)
        sent.addAll(gone)
        if (gone.isNotEmpty()) DKLog.d("काम-सूची: ${gone.size} काम पहले ही भेजे जा चुके थे - दोबारा नहीं भेजे")
        return left
    }

    fun clear(c: Context) { try { f(c).delete() } catch (e: Exception) { Quiet.note(e) }; sent.clear(); current = null }

    /** 1 जनवरी 2027: अकेला लंबा एजेंटिक काम भी फ़ाइल में (ऐप बंद / क्रैश = 10 मिनट के अंदर वहीं से) */
    fun saveOne(c: Context, text: String) { current = text; save(c, listOf(TaskQueue.Item(text, "other"))) }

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
