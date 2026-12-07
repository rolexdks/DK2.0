package com.dk.assistant

import org.json.JSONArray
import org.json.JSONObject

/**
 * 7 दिसंबर 2026 (मालिक: "कोडिंग एजेंट के हर काम का पूरा रिकॉर्ड सिर्फ़ फ़ोन में; "आगे करो" पर वहीं से जहाँ रुका था").
 * यह हिस्सा सिर्फ़ नियम (Android नहीं - unit test). रखना [CoderTaskDb] (फ़ोन का SQLite), जोड़ना [CoderTasks].
 *
 * पहले की जड़ (क्यों "कोई काम नहीं चल रहा" आता था):
 *  1. पूरे ऐप में सिर्फ़ एक चौकी (checkpoint.json) - नया काम पुराने रुके काम को मिटा देता था.
 *  2. टेस्ट पास होकर PR बनते ही चौकी साफ़ - PR की याद सिर्फ़ RAM में (CoderSession.agent), ऐप बंद = भूल गया.
 *  3. DK लाइव का task_status सिर्फ़ RAM की पिछले 1 घंटे की सूची देखता था - ऐप खुलने के बाद "nothing is running".
 *  4. "फिर से करो" / "रुका हुआ काम पूरा करो" जैसे वाक्य "आगे करो" नहीं गिने जाते थे.
 *  5. समझ "हाँ" के इंतज़ार में हो और ऐप बंद होकर (स्क्रीन खोले बिना) "आगे करो" बोला = "आगे करो" को ही नया काम मान लेता था.
 */
object CoderTaskRules {

    /** काम की हालत (मालिक के शब्द) */
    enum class St(val code: String, val hi: String, val open: Boolean) {
        RUN("run", "चल रहा", true),
        PAUSE("pause", "रुका", true),
        ERROR("error", "गलती", true),
        PR_READY("pr", "PR तैयार (मंज़ूरी का इंतज़ार)", true),
        DONE("done", "पूरा", false),
        CANCEL("cancel", "रद्द", false);
        companion object { fun of(s: String?): St = values().firstOrNull { it.code == s } ?: PAUSE }
    }

    /** बड़े चरण (कुल चरण = इतने). [Rec.done] = इनमें से कितने पूरे */
    val STEPS = listOf("काम समझना और आपकी मंज़ूरी", "backup और नई branch", "कोड बदलना", "build और tests", "PR तैयार", "आपकी मंज़ूरी से merge और APK release")

    data class Line(val role: String, val text: String)

    data class Rec(
        val id: String,
        val title: String,
        /** मालिक का पूरा मूल निर्देश - शब्दशः */
        val instruction: String,
        val status: St = St.RUN,
        val total: Int = STEPS.size,
        val done: Int = 0,
        /** अभी कौन सा चरण (और प्लान का छोटा कदम) */
        val step: String = STEPS[0],
        val files: List<String> = emptyList(),
        /** कहाँ और क्यों रुका */
        val stopWhy: String = "",
        /** गलती का असली संदेश */
        val error: String = "",
        val next: String = "",
        val branch: String = "",
        val prNum: Int = 0,
        val prUrl: String = "",
        val repo: String = "",
        /** कोडिंग स्क्रीन की बातचीत (धागा) */
        val thread: String = "",
        val created: Long = 0L,
        val updated: Long = 0L,
        /** "जल्द हटेगा" की सूचना कब दी (0 = नहीं) */
        val warned: Long = 0L,
        /** इस काम से जुड़ी मालिक और एजेंट की बातचीत */
        val chat: List<Line> = emptyList(),
        /** चौकी (CoderHistory.Checkpoint का JSON) - "आगे करो" पर ठीक उसी चरण से */
        val ck: String = "",
    )

    const val DAY = 24 * 60 * 60_000L
    const val KEEP_DAYS = 30
    /** हटने से इतने दिन पहले बताओ (मालिक: 2-3 दिन) */
    const val WARN_DAYS = 3
    const val MAX_CHAT = 200
    const val MAX_LINE = 1000
    /** कदम (s) की लाइन छोटी - असली बातें (मालिक / एजेंट / गलती) पूरी */
    const val MAX_STEP_LINE = 200
    /** चौकी का JSON इससे बड़ा = फ़ाइलों की पूरी सामग्री छोड़ो (SQLite की एक पंक्ति ~2 MB तक ही पढ़ी जाती है) */
    const val MAX_CK = 200_000

    const val NONE_TEXT = "कोई रुका हुआ या अधूरा काम नहीं मिला — फ़ोन के रिकॉर्ड में सारे काम पूरे हैं। नया काम बताइए।"
    const val ASK_LINK = "यह बात पिछले अधूरे काम से जुड़ी है या नया काम है? \"उसी में\" या \"नया काम\" बोलिए।"

    // ------------------------------------------------------------------ मालिक की बात
    private fun clean(t: String) = t.removePrefix("🎤").trim().lowercase().trimEnd('.', '।', '!', '?', ' ')

    private val CONTINUE = listOf("आगे बढ़ो", "आगे बढ़ाओ", "आगे करो", "आगे चलो", "जारी रखो", "जारी करो", "वहीं से", "वहाँ से",
        "फिर से करो", "फिर से शुरू", "फिरसे करो", "दोबारा करो", "दोबारा शुरू", "continue", "resume", "aage badho", "aage karo",
        "jari rakho", "phir se karo", "dobara karo", "retry")
    private val OLD_WORK = listOf("रुका हुआ काम", "रुका काम", "अधूरा काम", "पिछला काम", "पुराना काम", "बाकी काम", "बचा हुआ काम", "जो काम रुका", "जहाँ रुका", "जहां रुका")
    private val DO_WORDS = listOf("करो", "बढ़ाओ", "बढ़ो", "पूरा", "चलाओ", "शुरू", "continue", "finish")

    /** "आगे करो", "जारी रखो", "फिर से करो", "रुका हुआ काम पूरा करो" … = पुराना काम आगे (नया काम नहीं) */
    fun isContinue(input: String): Boolean {
        val t = clean(input)
        if (t.isEmpty()) return false
        if (t.length <= 40 && CONTINUE.any { t.contains(it) }) return true
        return t.length <= 90 && OLD_WORK.any { t.contains(it) } && DO_WORDS.any { t.contains(it) }
    }

    private val NEW = listOf("नया काम", "नई काम", "अलग काम", "दूसरा काम", "new task", "naya kaam", "नया टास्क")
    fun isNewTask(input: String): Boolean = clean(input).let { t -> NEW.any { t.contains(it) } }

    private val SAME = listOf("उसी में", "उसी का", "उसी काम", "उसी से", "पुराने में", "पिछले में", "पिछले काम", "पुराना वाला", "same", "usi me", "जुड़ा", "जुड़ी")
    /** [ASK_LINK] का जवाब: true = उसी काम में, false = नया, null = साफ़ नहीं */
    fun linkAnswer(input: String): Boolean? {
        val t = clean(input)
        if (isNewTask(t) || t == "नया" || t == "new") return false
        if (SAME.any { t.contains(it) } || t == "उसी" || t == "पुराना") return true
        return null
    }

    /** कई अधूरे कामों की सूची में से चुनना: "2", "दूसरा", या शीर्षक का शब्द */
    fun pick(list: List<Rec>, input: String): Rec? {
        val t = clean(input)
        val ord = listOf("पहला" to 1, "पहले" to 1, "दूसरा" to 2, "दूसरे" to 2, "तीसरा" to 3, "तीसरे" to 3, "चौथा" to 4, "पाँचवाँ" to 5, "first" to 1, "second" to 2, "third" to 3)
        val n = Regex("""^\D{0,12}(\d{1,2})\D{0,20}$""").find(t)?.groupValues?.get(1)?.toIntOrNull()
            ?: ord.firstOrNull { t.contains(it.first) }?.second
        if (n != null) return list.getOrNull(n - 1)
        if (t.length < 3) return null
        return list.filter { r -> r.title.lowercase().contains(t) || t.contains(r.title.lowercase().take(20)) }.singleOrNull()
    }

    // ------------------------------------------------------------------ रिकॉर्ड
    fun title(instruction: String): String =
        instruction.removePrefix("🎤").trim().lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(60).ifBlank { "कोडिंग काम" }

    fun create(id: String, instruction: String, now: Long, repo: String = "", thread: String = ""): Rec =
        Rec(id, title(instruction), instruction, St.RUN, created = now, updated = now, repo = repo, thread = thread,
            next = "आपकी बात समझकर बताना", chat = listOf(Line("u", instruction.take(MAX_LINE))))

    fun addLine(r: Rec, role: String, text: String, now: Long): Rec {
        val t = text.take(if (role == "s") MAX_STEP_LINE else MAX_LINE)
        if (text.isBlank() || r.chat.lastOrNull()?.let { it.role == role && it.text == t } == true) return r
        return r.copy(chat = (r.chat + Line(role, t)).takeLast(MAX_CHAT), updated = now)
    }

    /**
     * चौकी बदली = रिकॉर्ड में भी (हर चरण के बाद). [stage] pending/run/pause, [phase] TeamProgress का, [planSteps]/[planDone] उसके प्लान के कदम.
     * "पूरा" सिर्फ़ उस चरण को जो सच में हो चुका (phase से) - अंदाज़ा नहीं.
     */
    fun onCheckpoint(r: Rec, stage: String, phase: Int, planSteps: Int, planDone: Int, files: List<String>, branch: String,
                     prNum: Int, prUrl: String, last: String, ckJson: String, now: Long, leftHint: String = ""): Rec {
        val done = when {
            stage == "pending" -> 0
            prNum > 0 && phase >= TeamProgress.PASSED -> 5
            phase >= TeamProgress.PASSED -> 4
            phase >= TeamProgress.CODED -> 3
            phase >= TeamProgress.BRANCH || branch.isNotBlank() -> 2
            else -> 1
        }.coerceAtMost(STEPS.size)
        val plan = if (done == 2 && planSteps > 0) " (प्लान के $planSteps में से $planDone कदम)" else ""
        val crashed = last.startsWith("ऐप क्रैश")
        val st = when {
            stage == "pending" -> St.PAUSE
            stage == "run" -> St.RUN
            crashed -> St.ERROR
            r.status == St.ERROR -> St.ERROR
            else -> St.PAUSE
        }
        return r.copy(status = st, done = done, step = STEPS[done.coerceAtMost(STEPS.size - 1)] + plan,
            files = if (files.isEmpty()) r.files else files.take(60), branch = branch.ifBlank { r.branch },
            prNum = if (prNum > 0) prNum else r.prNum, prUrl = prUrl.ifBlank { r.prUrl },
            stopWhy = when {
                stage == "pending" -> "मेरी समझ पर आपकी मंज़ूरी (हाँ) का इंतज़ार"
                stage == "run" -> ""
                last.isNotBlank() -> "चरण \"${STEPS[done.coerceAtMost(STEPS.size - 1)]}\" पर रुका: ${last.take(300)}"
                else -> r.stopWhy
            },
            error = if (crashed) last.removePrefix("ऐप क्रैश:").trim().take(400) else if (stage == "run") "" else r.error,
            next = when {
                stage == "pending" -> "समझ सही हो तो \"हाँ\" बोलें, वरना सुधार बताएँ"
                stage == "run" -> STEPS[done.coerceAtMost(STEPS.size - 1)] + plan
                else -> "\"आगे करो\" बोलें — " + leftHint.ifBlank { STEPS[done.coerceAtMost(STEPS.size - 1)] } + " से आगे"
            },
            ck = ckJson, updated = now)
    }

    /** काम रुका (गलती / limit / समय / रोका). [error] = असली संदेश (खाली = गलती नहीं) */
    fun stopped(r: Rec, where: String, why: String, error: String, next: String, now: Long): Rec =
        r.copy(status = if (error.isNotBlank()) St.ERROR else St.PAUSE,
            stopWhy = ("चरण \"$where\" पर रुका: " + why).take(500), error = error.take(600),
            next = next.ifBlank { "\"आगे करो\" बोलें — \"$where\" से आगे" }, updated = now)

    fun prReady(r: Rec, prNum: Int, prUrl: String, now: Long): Rec =
        r.copy(status = St.PR_READY, done = 5, step = STEPS[5], prNum = prNum, prUrl = prUrl.ifBlank { r.prUrl }, stopWhy = "PR #$prNum तैयार — आपकी मंज़ूरी का इंतज़ार",
            error = "", next = "\"हाँ, merge करो\" बोलें तो merge करके APK release करूँगा", updated = now)

    fun finished(r: Rec, now: Long): Rec = r.copy(status = St.DONE, done = STEPS.size, step = "पूरा", stopWhy = "", error = "", next = "", updated = now)

    /** ऐप बंद / फ़ोन restart / crash के बाद: "चल रहा" दिख रहा पर सच में कुछ नहीं चल रहा = रुका (कारण के साथ) */
    fun afterRestart(r: Rec, busy: Boolean, now: Long): Rec =
        if (r.status != St.RUN || busy) r
        else r.copy(status = St.PAUSE, stopWhy = r.stopWhy.ifBlank { "चरण \"${r.step}\" के बीच ऐप बंद हो गया (या फ़ोन restart हुआ)" },
            next = "\"आगे करो\" बोलें — \"${r.step}\" से आगे", updated = now)

    // ------------------------------------------------------------------ "आगे करो"
    sealed class Next {
        object None : Next()
        data class One(val r: Rec) : Next()
        data class Many(val list: List<Rec>) : Next()
    }

    fun unfinished(all: List<Rec>): List<Rec> = all.filter { it.status.open }.sortedByDescending { it.updated }

    fun decide(all: List<Rec>): Next = unfinished(all).let { u ->
        when (u.size) { 0 -> Next.None; 1 -> Next.One(u[0]); else -> Next.Many(u) }
    }

    /** मालिक को: काम क्या था, कितना हुआ, कहाँ-क्यों रुका, अब क्या करूँगा */
    fun summary(r: Rec): String = buildString {
        append("↩ फ़ोन के रिकॉर्ड से पिछला काम मिला:\n")
        append("काम: ${r.title}\n")
        append("स्थिति: ${r.status.hi} • ${r.done}/${r.total} चरण पूरे • अभी: ${r.step}\n")
        if (r.files.isNotEmpty()) append("बदली फ़ाइलें: ${r.files.take(8).joinToString()}${if (r.files.size > 8) " …" else ""}\n")
        if (r.branch.isNotBlank()) append("branch: ${r.branch}" + (if (r.prNum > 0) " • PR #${r.prNum}" else "") + "\n")
        else if (r.prNum > 0) append("PR #${r.prNum}\n")
        if (r.stopWhy.isNotBlank()) append("कहाँ और क्यों रुका: ${r.stopWhy}\n")
        if (r.error.isNotBlank()) append("गलती: ${r.error.take(300)}\n")
        append("अब: " + r.next.removePrefix("\"आगे करो\" बोलें — ").ifBlank { r.step } + " — शुरू से नहीं, इसी चरण से।")
    }

    fun listText(list: List<Rec>): String = buildString {
        append("फ़ोन में ${list.size} अधूरे काम हैं — कौन सा आगे करूँ? नंबर बोलिए:\n")
        list.take(9).forEachIndexed { i, r -> append("${i + 1}. ${r.title} — ${r.status.hi}, ${r.done}/${r.total} चरण" + (if (r.prNum > 0) ", PR #${r.prNum}" else "") + "\n") }
    }.trimEnd()

    /** पिछली बातचीत AI को (उसी काम की) */
    fun chatNote(r: Rec, maxChars: Int = 4000): String {
        val lines = r.chat.filter { it.role == "u" || it.role == "d" || it.role == "e" }.takeLast(24)
        if (lines.isEmpty()) return ""
        val body = lines.joinToString("\n") { (if (it.role == "u") "USER: " else "AGENT: ") + it.text.take(500) }.takeLast(maxChars)
        return "\n\n(SAVED CONVERSATION of this same task, from the phone record - read it, it is the real history:\n$body\n)"
    }

    /** DK लाइव के task_status को: फ़ोन में बचे अधूरे काम (ताकि "कुछ नहीं चल रहा" झूठ न बने) */
    fun liveFacts(all: List<Rec>): String {
        val u = unfinished(all)
        if (u.isEmpty()) return ""
        return "Saved on the phone, NOT finished (coding agent): " + u.take(5).joinToString("; ") { r ->
            "\"${r.title}\" - ${r.status.code} (${r.status.hi}), ${r.done}/${r.total} steps done, now at: ${r.step}" +
                (if (r.prNum > 0) ", PR #${r.prNum}" else "") + (if (r.stopWhy.isNotBlank()) ", stopped because: ${r.stopWhy.take(160)}" else "")
        } + ". Do NOT say nothing is running/pending. Tell the user the coding agent continues it from the same step when they say \"आगे करो\" (call coding_task with \"आगे करो\")."
    }

    // ------------------------------------------------------------------ सफ़ाई
    data class Sweep(val delete: List<String>, val warn: List<Rec>)

    /** रद्द = हटाओ; आखिरी बदलाव से 30 दिन = हटाओ; 27वें दिन से (एक बार) = बताओ */
    fun sweep(all: List<Rec>, now: Long): Sweep {
        val del = ArrayList<String>(); val warn = ArrayList<Rec>()
        for (r in all) {
            val age = now - r.updated
            when {
                r.status == St.CANCEL -> del.add(r.id)
                age >= KEEP_DAYS * DAY -> del.add(r.id)
                r.status.open && age >= (KEEP_DAYS - WARN_DAYS) * DAY && r.warned < r.updated -> warn.add(r)
            }
        }
        return Sweep(del, warn)
    }

    fun daysLeft(r: Rec, now: Long): Int = ((r.updated + KEEP_DAYS * DAY - now + DAY - 1) / DAY).toInt().coerceAtLeast(0)

    fun warnText(r: Rec, now: Long): String =
        "अधूरा काम \"${r.title}\" ${daysLeft(r, now)} दिन में फ़ोन से अपने-आप हट जाएगा। रखना है तो \"आगे करो\" बोलें।"

    // ------------------------------------------------------------------ JSON
    fun metaJson(r: Rec): String = JSONObject().put("id", r.id).put("title", r.title).put("ins", r.instruction).put("st", r.status.code)
        .put("total", r.total).put("done", r.done).put("step", r.step).put("files", JSONArray(r.files)).put("why", r.stopWhy)
        .put("err", r.error).put("next", r.next).put("branch", r.branch).put("pr", r.prNum).put("prUrl", r.prUrl).put("repo", r.repo)
        .put("thread", r.thread).put("created", r.created).put("updated", r.updated).put("warned", r.warned).toString()

    fun chatJson(l: List<Line>): String = JSONArray().apply { l.forEach { put(JSONObject().put("r", it.role).put("t", it.text)) } }.toString()

    fun chat(s: String?): List<Line> = try {
        val a = JSONArray(s ?: "[]"); (0 until a.length()).map { a.getJSONObject(it).let { o -> Line(o.optString("r"), o.optString("t")) } }
    } catch (_: Exception) { emptyList() }

    fun rec(meta: String?, chat: String? = null, ck: String? = null): Rec? = if (meta.isNullOrBlank()) null else try {
        val o = JSONObject(meta)
        val f = o.optJSONArray("files")
        Rec(o.getString("id"), o.optString("title"), o.optString("ins"), St.of(o.optString("st")), o.optInt("total", STEPS.size), o.optInt("done"),
            o.optString("step"), if (f == null) emptyList() else (0 until f.length()).map { f.optString(it) }, o.optString("why"), o.optString("err"),
            o.optString("next"), o.optString("branch"), o.optInt("pr"), o.optString("prUrl"), o.optString("repo"), o.optString("thread"),
            o.optLong("created"), o.optLong("updated"), o.optLong("warned"), chat(chat), ck.orEmpty())
    } catch (_: Exception) { null }
}
