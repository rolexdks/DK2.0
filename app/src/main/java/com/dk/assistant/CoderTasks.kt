package com.dk.assistant

import android.content.Context
import java.util.concurrent.Executors

/**
 * 7 दिसंबर 2026 (मालिक: "काम की याददाश्त फ़ोन में"): कोडिंग एजेंट के कामों का रिकॉर्ड - नियम [CoderTaskRules], रखना [CoderTaskDb].
 * सिर्फ़ फ़ोन का SQLite. यहाँ से कोई नेटवर्क कॉल नहीं (सिवाय सफ़ाई में GitHub से "PR बंद/merge हुआ?" पूछना - वह भी रिकॉर्ड भेजे बिना).
 *
 * कौन लिखता है:
 *  - [create]       काम मिलते ही, कुछ भी शुरू करने से पहले (SevenRunner.start)
 *  - [onCheckpoint] हर चरण के बाद (CoderHistory.saveCheckpoint - branch, फ़ाइलें, प्लान के कदम, PR)
 *  - [onLine]       इस काम की हर बात (CoderSession.add)
 *  - [stopped]      गलती / API limit / समय / रोका - असली संदेश और अगला कदम
 *  - [onCrash]      ऐप crash (उसी पल, इसी धागे पर)
 *  - [prReady] / [finished] / [cancel] / [onMerged]
 */
object CoderTasks {
    private const val ACTIVE = "coder_task_active"
    private const val SWEEP_AT = "coder_task_sweep_at"
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "coder-tasks").apply { isDaemon = true } }
    @Volatile private var ctx: Context? = null
    @Volatile private var activeMem: String? = null
    /** test: घड़ी */
    @Volatile internal var clock: () -> Long = { System.currentTimeMillis() }

    /** ऐप खुलते ही (DKApp): DK लाइव को फ़ोन के अधूरे काम पता हों + पीछे सफ़ाई */
    fun install(c: Context) {
        val app = c.applicationContext
        ctx = app
        TaskStatus.saved = { try { CoderTaskRules.liveFacts(CoderTaskDb.all(app)) } catch (e: Exception) { Quiet.note(e); "" } }
        io.execute { try { sweep(app, force = true) } catch (e: Exception) { Quiet.note(e) } }
    }

    // ------------------------------------------------------------------ अभी वाला काम
    fun activeId(c: Context): String =
        activeMem ?: Prefs.str(c, ACTIVE, "").also { activeMem = it }

    fun setActive(c: Context, id: String) {
        activeMem = id
        Prefs.edit(c) { putString(ACTIVE, id) }
    }

    fun clearActive(c: Context) = setActive(c, "")

    fun active(c: Context): CoderTaskRules.Rec? = activeId(c).takeIf { it.isNotBlank() }?.let { CoderTaskDb.get(c, it) }

    /** अभी वाला काम, अगर अधूरा हो */
    fun activeOpen(c: Context): CoderTaskRules.Rec? = active(c)?.takeIf { it.status.open }

    fun all(c: Context): List<CoderTaskRules.Rec> = CoderTaskDb.all(c)
    fun get(c: Context, id: String): CoderTaskRules.Rec? = CoderTaskDb.get(c, id)

    private fun change(c: Context, id: String, f: (CoderTaskRules.Rec) -> CoderTaskRules.Rec?) {
        if (id.isBlank()) return
        synchronized(this) {
            val r = CoderTaskDb.get(c, id) ?: return
            val n = f(r) ?: return
            if (n != r) CoderTaskDb.put(c, n)
        }
    }

    private fun changeActive(c: Context, f: (CoderTaskRules.Rec) -> CoderTaskRules.Rec?) = change(c, activeId(c), f)

    // ------------------------------------------------------------------ लिखना
    /** नया काम: रिकॉर्ड पहले (मूल निर्देश शब्दशः), फिर कुछ और */
    fun create(c: Context, instruction: String): CoderTaskRules.Rec {
        val now = clock()
        val r = CoderTaskRules.create("k" + now.toString(36) + (100..999).random(), instruction, now, Prefs.ghRepo(c), CoderHistory.current)
        CoderTaskDb.put(c, r)
        setActive(c, r.id)
        return r
    }

    /** कोडिंग स्क्रीन की हर बात - अभी वाले अधूरे काम में (फ़ाइल की पूरी सामग्री "f" नहीं) */
    fun onLine(role: String, text: String) {
        val c = ctx ?: return
        if (role == "f" || role == "c") return
        val id = activeId(c)
        if (id.isBlank()) return
        io.execute { try { change(c, id) { r -> if (r.status.open) CoderTaskRules.addLine(r, role, text, clock()) else null } } catch (e: Exception) { Quiet.note(e) } }
    }

    /** चौकी बदली = हर चरण के बाद रिकॉर्ड भी */
    fun onCheckpoint(c: Context, k: CoderHistory.Checkpoint) {
        try {
            val id = k.rec.ifBlank { activeId(c) }
            if (id.isBlank()) return
            val p = TeamProgress.parse(k.team)
            var json = CoderHistory.Logic.ckJson(k)
            if (json.length > CoderTaskRules.MAX_CK) json = CoderHistory.Logic.ckJson(k.copy(staged = emptyMap()))
            change(c, id) { r ->
                if (!r.status.open && r.status != CoderTaskRules.St.DONE) null
                else CoderTaskRules.onCheckpoint(r, k.stage, p?.phase ?: TeamProgress.NONE, p?.steps?.size ?: 0, p?.stepsDone ?: 0,
                    k.staged.keys.toList().ifEmpty { p?.changes?.keys?.toList().orEmpty() }, k.branch, k.prNum, k.prUrl, k.last, json, clock(),
                    p?.hindi().orEmpty().takeIf { it != "शुरुआत से" }.orEmpty())
            }
        } catch (e: Exception) { Quiet.note(e) }
    }

    fun stopped(c: Context, where: String, why: String, error: String, next: String = "") =
        changeActive(c) { r -> if (r.status.open) CoderTaskRules.stopped(r, where.ifBlank { r.step }, why, error, next, clock()) else null }

    fun prReady(c: Context, pr: Int, url: String) = changeActive(c) { CoderTaskRules.prReady(it, pr, url, clock()) }

    /** काम पूरा (PR नहीं - जवाब / नॉर्मल मोड का कोड). 30 दिन बाद अपने-आप हटेगा */
    fun finished(c: Context) { changeActive(c) { if (it.status == CoderTaskRules.St.PR_READY) null else CoderTaskRules.finished(it, clock()) }; clearActive(c) }

    /** रद्द = रिकॉर्ड हटाओ */
    fun cancel(c: Context) { activeId(c).takeIf { it.isNotBlank() }?.let { CoderTaskDb.delete(c, it) }; clearActive(c) }

    /** PR merge हुआ = उस PR वाला रिकॉर्ड अपने-आप हटाओ */
    fun onMerged(c: Context, repo: String, pr: Int) {
        if (pr <= 0) return
        all(c).filter { it.prNum == pr && (it.repo.isBlank() || repo.isBlank() || it.repo.equals(repo, ignoreCase = true)) }.forEach { r ->
            CoderTaskDb.delete(c, r.id)
            if (r.id == activeId(c)) clearActive(c)
        }
    }

    /** ऐप crash - इसी पल लिखो */
    fun onCrash(c: Context, e: Throwable) {
        try {
            val why = (e.javaClass.simpleName + (e.message?.let { ": " + it.take(200) } ?: "")).replace('\n', ' ')
            changeActive(c) { r -> if (r.status == CoderTaskRules.St.RUN) CoderTaskRules.stopped(r, r.step, "ऐप क्रैश हो गया", why, "", clock()) else null }
        } catch (x: Throwable) { Quiet.note(x) }
    }

    /** ऐप बंद / restart के बाद "चल रहा" वाले = रुका (कारण के साथ) */
    fun fixAfterRestart(c: Context) {
        if (CoderSession.busy) return
        all(c).filter { it.status == CoderTaskRules.St.RUN }.forEach { r -> change(c, r.id) { CoderTaskRules.afterRestart(it, false, clock()) } }
    }

    /** वही काम, नई बात जोड़कर (मालिक ने "उसी में" कहा) */
    fun touch(c: Context, id: String) = change(c, id) { it.copy(updated = clock()) }

    // ------------------------------------------------------------------ सफ़ाई
    /**
     * ऐप खुलते समय ([force]) और दिन में एक बार: रद्द / 30 दिन पुराने हटाओ, 27वें दिन से बताओ,
     * PR merge या बंद हो चुका = हटाओ (GitHub से सिर्फ़ PR की हालत पूछना, रिकॉर्ड नहीं भेजना).
     */
    fun sweep(c: Context, force: Boolean = false) {
        val now = clock()
        if (!force && now - Prefs.long(c, SWEEP_AT, 0L) < CoderTaskRules.DAY - 60 * 60_000L) return
        Prefs.edit(c) { putLong(SWEEP_AT, now) }
        fixAfterRestart(c)
        val s = CoderTaskRules.sweep(all(c), now)
        s.delete.forEach { id -> CoderTaskDb.delete(c, id); if (id == activeId(c)) clearActive(c) }
        s.warn.forEach { r ->
            CoderSound.notify(c, CoderSound.WAIT, "DK कोडिंग: अधूरा काम हटने वाला है", CoderTaskRules.warnText(r, now))
            change(c, r.id) { it.copy(warned = now) }
        }
        closedPrs(c)
    }

    private fun closedPrs(c: Context) {
        val withPr = all(c).filter { it.prNum > 0 && it.status.open }
        if (withPr.isEmpty()) return
        val gh = GitHub.fromPrefs(c) ?: return
        if (!NetProbe.online(c)) return
        for (r in withPr) {
            val repo = r.repo.ifBlank { Prefs.ghRepo(c) }.takeIf { it.contains('/') } ?: continue
            try {
                val st = gh.pullState(repo, r.prNum)
                if (st.open) continue
                CoderTaskDb.delete(c, r.id)
                if (r.id == activeId(c)) clearActive(c)
                val how = if (st.merged) "merge" else "बंद"
                DKLog.d("काम का रिकॉर्ड हटाया: PR #${r.prNum} $how हो चुका")
            } catch (e: Exception) { Quiet.note(e) }
        }
    }
}
