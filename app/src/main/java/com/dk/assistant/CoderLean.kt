package com.dk.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 2 दिसंबर 2026 (मालिक: "DK कोड एजेंट - सोलो एजेंट मास्टर प्रॉम्प्ट", नियम 2 + 3 + 4): कम API खर्च के पक्के औज़ार.
 * यहाँ कोई AI कॉल नहीं - सब सीधे कोड से (JVM test). इस्तेमाल: [SevenTeam] (solo कोडर) और [SevenRunner].
 *
 *  - [LogSlice]: build/test fail पर पूरा log नहीं, सिर्फ़ गलती वाली लाइनें + आस-पास की 20 लाइनें.
 *  - [FileDigest]: समझने वाली पहली कॉल में 2000 path की पूरी सूची नहीं - फ़ोल्डर + गिनती का छोटा नक्शा.
 *  - [AnswerCache]: एक जैसे सवाल का पहले से सेव जवाब (उसी रिपो/branch पर, 6 घंटे तक) - दोबारा AI नहीं.
 *  - [TaskSplit]: एक संदेश में कई काम (1. 2. 3. …) = काम की सूची, हर काम की हालत (शुरू नहीं / चल रहा / पूरा / फेल).
 */
object LogSlice {
    /** आस-पास कितनी लाइनें (मालिक: "एरर लाइनें और आसपास की 20 लाइनें") */
    const val AROUND = 20
    /** कुल कितने अक्षर तक (बहुत सारी गलतियाँ हों तब भी) */
    const val MAX_CHARS = 14_000
    /** कोई पहचानी गलती न मिले = log की आख़िरी इतनी लाइनें (वहीं "BUILD FAILED" / "What went wrong" होता है) */
    const val TAIL = 80

    private val ERR = Regex(
        """^e: |\berror:|Unresolved reference|\bFAILED\b|AssertionError|Exception:|What went wrong|^> Task .* FAILED|""" +
            """\.kt:\d+|\.java:\d+|STATIC CHECK|DRY-RUN|AUDIT |Expected .* but|Caused by:""",
        RegexOption.IGNORE_CASE,
    )

    fun isError(line: String): Boolean = ERR.containsMatchIn(line)

    /**
     * गलती वाली हर लाइन के ±[around] लाइनों के टुकड़े (आपस में मिले तो एक), बीच में "…".
     * छोटा log (≤ [max]) वैसे ही लौटता है.
     */
    fun around(log: String, around: Int = AROUND, max: Int = MAX_CHARS): String {
        if (log.length <= max) return log
        val lines = log.lines()
        val hits = lines.indices.filter { isError(lines[it]) }
        if (hits.isEmpty()) return lines.takeLast(TAIL).joinToString("\n").takeLast(max)
        // टुकड़े (from..to) - पास-पास वाले जोड़ो
        val parts = ArrayList<IntRange>()
        for (h in hits) {
            val a = (h - around).coerceAtLeast(0); val b = (h + around).coerceAtMost(lines.size - 1)
            val last = parts.lastOrNull()
            if (last != null && a <= last.last + 1) parts[parts.size - 1] = last.first..maxOf(last.last, b) else parts.add(a..b)
        }
        val sb = StringBuilder()
        for (r in parts) {
            val chunk = lines.subList(r.first, r.last + 1).joinToString("\n") { it.take(400) }
            if (sb.isNotEmpty()) sb.append("\n…\n")
            if (sb.length + chunk.length > max) { sb.append(chunk.take((max - sb.length).coerceAtLeast(0))).append("\n… (और गलतियाँ - पहले इन्हें ठीक करो)"); break }
            sb.append(chunk)
        }
        return sb.toString()
    }
}

object FileDigest {
    /** इतनी फ़ाइलों तक पूरी सूची ही (छोटा रिपो) */
    const val FULL_UP_TO = 150
    /** फ़ोल्डर कितने गहरे तक गिनें */
    const val DEPTH = 6
    const val MAX_DIRS = 120

    /** फ़ाइलों की छोटी तस्वीर: "app/src/main/java/com/dk/assistant/ (812 .kt)" जैसी लाइनें + ऊपर की फ़ाइलें */
    fun of(paths: List<String>): String {
        if (paths.size <= FULL_UP_TO) return paths.joinToString("\n")
        val dirs = LinkedHashMap<String, MutableMap<String, Int>>()
        val top = ArrayList<String>()
        for (p in paths) {
            val i = p.lastIndexOf('/')
            if (i < 0) { top.add(p); continue }
            val d = p.substring(0, i).split('/').take(DEPTH).joinToString("/") + "/"
            val ext = p.substringAfterLast('.', "").let { if (it.length in 1..5) ".$it" else "other" }
            dirs.getOrPut(d) { LinkedHashMap() }.merge(ext, 1, Int::plus)
        }
        val rows = dirs.entries.sortedByDescending { e -> e.value.values.sum() }.take(MAX_DIRS)
            .map { (d, m) -> d + " (" + m.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.value} ${it.key}" } + ")" }
        return (top.take(40) + rows).joinToString("\n") +
            if (dirs.size > MAX_DIRS) "\n(… ${dirs.size - MAX_DIRS} और फ़ोल्डर)" else ""
    }
}

/** एक जैसे सवाल = वही जवाब. pure हिस्सा [Core] (JVM test), फ़ाइल वाला [get]/[put] */
object AnswerCache {
    const val TTL_MS = 6 * 60 * 60_000L
    const val MAX = 40
    const val FILE = "coder_answer_cache.json"

    data class Entry(val key: String, val answer: String, val at: Long)

    /** "समझाओ X क्या करता है?" और "समझाओ x क्या करता है" = एक ही सवाल */
    fun norm(q: String): String = q.lowercase().replace(Regex("""[\s\p{Punct}।?!॥]+"""), " ").trim()

    fun key(repo: String, branch: String, q: String) = "$repo|$branch|" + norm(q)

    object Core {
        fun find(all: List<Entry>, key: String, now: Long): String? = all.lastOrNull { it.key == key && now - it.at in 0 until TTL_MS }?.answer
        fun add(all: List<Entry>, e: Entry, now: Long): List<Entry> =
            (all.filter { it.key != e.key && now - it.at in 0 until TTL_MS } + e).takeLast(MAX)
        fun json(all: List<Entry>): String = JSONArray().apply { all.forEach { put(JSONObject().put("k", it.key).put("a", it.answer).put("t", it.at)) } }.toString()
        fun parse(s: String): List<Entry> = try {
            val a = JSONArray(s)
            (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { Entry(it.optString("k"), it.optString("a"), it.optLong("t")) } }
                .filter { it.key.isNotBlank() && it.answer.isNotBlank() }
        } catch (_: Exception) { emptyList() }
    }

    @Volatile var dir: File? = null
    private val lock = Any()

    private fun file(): File? = dir?.let { File(it, FILE) }

    fun get(key: String, now: Long = System.currentTimeMillis()): String? = synchronized(lock) {
        val f = file() ?: return null
        try { if (f.exists()) Core.find(Core.parse(f.readText()), key, now) else null } catch (e: Exception) { Quiet.note(e); null }
    }

    fun put(key: String, answer: String, now: Long = System.currentTimeMillis()) = synchronized(lock) {
        val f = file() ?: return
        if (answer.isBlank()) return
        try {
            val old = if (f.exists()) Core.parse(f.readText()) else emptyList()
            f.writeText(Core.json(Core.add(old, Entry(key, answer.take(20_000), now), now)))
        } catch (e: Exception) { Quiet.note(e) }
    }
}

/** एक संदेश में कई काम: "1. …\n2. …" / "- …\n- …" (कम से कम 2) */
object TaskSplit {
    const val MIN_ITEMS = 2
    const val MAX_ITEMS = 30
    const val NOT_STARTED = "शुरू नहीं हुआ"
    const val RUNNING = "चल रहा है"
    const val DONE = "पूरा"
    const val FAILED = "फेल"

    private val ITEM = Regex("""^\s*(?:\d{1,2}[.)]|[-•*])\s+(.{6,})$""")
    /** 4 दिसंबर 2026 (मालिक का prompt "चरण 2 — …", "परीक्षा 1: …", "Step 3: …" - पहले ये हिस्से सूची में आते ही नहीं थे) */
    private val HEAD = Regex("""^\s*(?:#+\s*)?((?:चरण|भाग|हिस्सा|परीक्षा|step|part|test)\s*(?:\d{1,2}\s*[:—–.)-]?|[:—–])\s*.{4,})$""", RegexOption.IGNORE_CASE)
    private val INLINE = Regex("""(?=(?:चरण|भाग|हिस्सा|step|part)\s*\d{1,2}\s*[:—–.)-])""", RegexOption.IGNORE_CASE)

    data class Item(val no: Int, val text: String, val status: String = NOT_STARTED)

    fun split(task: String): List<Item> {
        var items = task.lines().mapNotNull { l -> ITEM.find(l)?.groupValues?.get(1)?.trim() ?: HEAD.find(l)?.groupValues?.get(1)?.trim() }
        // एक ही लाइन में बोला गया लंबा काम ("… चरण 1: … चरण 2: …") = चरण पर टुकड़े
        if (items.size < MIN_ITEMS) items = task.split(INLINE).map { it.trim() }.filter { HEAD.matches(it.lineSequence().firstOrNull().orEmpty()) && it.length >= 6 }
            .map { it.replace(Regex("\\s+"), " ").take(400) }
        if (items.size < MIN_ITEMS) return emptyList()
        return items.take(MAX_ITEMS).mapIndexed { i, t -> Item(i + 1, t) }
    }

    fun mark(list: List<Item>, status: String): List<Item> = list.map { it.copy(status = status) }

    /** AI के लिए: पहली बार में ही पूरी सूची (हर काम अलग, एक-एक करके, कोई छूटे नहीं) */
    fun forAi(list: List<Item>): String = if (list.isEmpty()) "" else
        "TASK LIST (${list.size} separate tasks in ONE request - read all first, group the ones that touch the same files, then do EVERY one; none may be skipped):\n" +
            list.joinToString("\n") { "T${it.no}. ${it.text}" } + "\nIn your DONE summary write one line per task: T<n>: done / not done + why.\n"

    /** स्क्रीन / बैकएंड के लिए */
    fun hindi(list: List<Item>): String = list.joinToString("\n") { "${it.no}. ${it.text.take(80)} — ${it.status}" }

    /** DONE के सारांश से हर काम की हालत ("T2: not done …" = फेल, बाकी = पूरा) */
    fun fromSummary(list: List<Item>, summary: String, ok: Boolean): List<Item> = list.map { i ->
        val line = summary.lines().firstOrNull { Regex("""^\s*T${i.no}\s*[:.)-]""").containsMatchIn(it) }.orEmpty().lowercase()
        val bad = line.contains("not done") || line.contains("नहीं") || line.contains("fail")
        i.copy(status = if (!ok || bad) FAILED else DONE)
    }

    fun json(list: List<Item>): String = JSONArray().apply { list.forEach { put(JSONObject().put("no", it.no).put("text", it.text).put("status", it.status)) } }.toString()
}
