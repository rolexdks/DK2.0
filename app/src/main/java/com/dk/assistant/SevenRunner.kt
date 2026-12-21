package com.dk.assistant

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * कोडिंग एजेंट (एक-दिमाग वाला, [SevenTeam] के अंदर [Solo]) को ऐप से जोड़ना.
 * 21 दिसंबर 2026: पुराना 7-एजेंट (प्लानर → कोडर → रिव्यूअर → डिबगर) रास्ता हटाया - नाम SevenTeam/SevenRunner बस पुराने हैं.
 *
 * मोड: GitHub token + चुना रिपो = GitHub मोड (backup, नई branch, draft PR + टेस्ट, मंज़ूरी से merge);
 * token नहीं / रिपो नहीं चुना / user ने नॉर्मल चुना = नॉर्मल मोड (गिट बंद, कोड फ़ाइल-नाम के साथ स्क्रीन पर).
 * token गलत/expired या रिपो not found = रुककर बताओ + नॉर्मल मोड का विकल्प.
 */
object SevenRunner {

    /** प्रॉम्प्ट इंजीनियर की समझ जो user की "हाँ" का इंतज़ार कर रही है */
    data class Pending(val task: String, val u: SevenPlus.Understanding, val forceNormal: Boolean, val media: List<CoderMedia> = emptyList())

    /** null = कोई समझ इंतज़ार में नहीं */
    @Volatile var pending: Pending? = null
    /** 7 दिसंबर 2026: फ़ोन में कई अधूरे काम - सूची दिखाकर "कौन सा?" पूछा (अगला जवाब उनमें से चुनाव) */
    @Volatile private var choosing: List<CoderTaskRules.Rec>? = null
    /** 7 दिसंबर 2026: "पिछले काम से जुड़ी या नया काम?" पूछा - (रिकॉर्ड id, मालिक की बात) */
    @Volatile private var linkAsk: Pair<String, String>? = null
    /** कतार का अगला काम = साफ़ नया काम (जोड़ने का सवाल नहीं) */
    @Volatile var freshNext = false

    /**
     * user का नया संदेश + इंतज़ार वाली समझ -> (असली काम, मंज़ूर समझ या null, नॉर्मल?), या null = रद्द.
     * "हाँ" = वही काम, मंज़ूर समझ के साथ. सवालों का जवाब / सुधार = काम + जवाब, फिर से समझना.
     */
    private fun resolve(input: String, p: Pending?, forceNormal: Boolean): Triple<String, SevenPlus.Understanding?, Boolean>? =
        SevenPlus.resolve(input, p?.task, p?.u, p?.forceNormal == true, forceNormal)

    /** कोडिंग एजेंट की अपनी API (Settings → AI दिमाग → कोडिंग एजेंट); limit पर उसी key के दूसरे मॉडल - CoderAi खुद */
    private class Ai(private val ai: CoderAi, private val lightModel: String = GeminiModels.CODER, private val strong: CoderAi? = null) : TeamAi {
        /** नवंबर 2026 (तेज़): छोटे काम वाले एजेंट Flash-Lite पर ([TeamModels.LITE]); Settings से बंद हो सकता है */
        private var liteOn = false
        fun lite(on: Boolean) = apply { liteOn = on }
        /** Settings → मज़बूत मॉडल किन एजेंट को ([StrongAi.PREF_SCOPE]) */
        private var scope: String = StrongAi.SCOPE_GATES
        fun scoped(s: String) = apply { scope = StrongAi.scope(s) }
        // v3.6: हर एजेंट का अपना मॉडल - कोडर/डिबगर/प्लानर/रिव्यूअर = कोडिंग एजेंट का चुना (3.8 Flash), बाकी = Settings का "बाकी एजेंटों का मॉडल".
        // नवंबर 2026 (मालिक): बाकी का default भी 3.8 Flash - तब उसकी limit पर पहले 3.6 Flash / 3 Flash, फिर Lite (CODER_CHAIN)
        private val light = ai.withModel(lightModel, if (lightModel == GeminiModels.CODER) GeminiModels.CODER_CHAIN else GeminiModels.LIGHT_CHAIN)
        // नवंबर 2026: मज़बूत (paid) मॉडल की key डली हो तो कोडर/डिबगर/प्लानर उसी पर (न चले तो पीछे वही पुरानी chain)
        // Flash-Lite पहले, उसकी limit/गलती पर अपने-आप 3.8 Flash (LIGHT_CHAIN में आगे) - तभी बनती है जब पहली बार चाहिए
        private val lite by lazy { ai.withModel(GeminiModels.LIGHT, GeminiModels.LIGHT_CHAIN) }
        private fun pick(agent: Seven.Agent): CoderAi {
            val pref = TeamModels.pick(agent, ai, light, strong, scope)
            val base = if (TeamModels.useLite(agent, liteOn, lightModel, strong != null && pref === strong)) lite else pref
            val level = TeamModels.thinkFor(agent, base.think)
            if (level == base.think) return base
            // नवंबर 2026 (तेज़): बात वाले एजेंट कम सोच पर - हर chain की एक ही कॉपी (बार-बार नई नहीं)
            return synchronized(quick) { quick.getOrPut(base) { base.withThink(level) } }
        }
        private val quick = java.util.IdentityHashMap<CoderAi, CoderAi>()

        /**
         * 12 दिसंबर 2026 (मालिक, [CoderTier]): कंपनी चुनी हो = हल्के काम (समझना, प्रॉम्प्ट, गिट, ड्राई-रन…) उसी कंपनी के हल्के मॉडल पर,
         * एक न चले = उसी कंपनी का अगला हल्का, सब न चलें = वही भारी कड़ी (फिर [CoderHop]). कोड लिखना / बग ठीक करना = हमेशा भारी.
         */
        private val tierLight: CoderAi? by lazy {
            if (!ai.companyOnly || strong != null) null
            else ai.lightCopy(CoderTier.lightFor(ai.provider.id, ai.companyList(), ai.provider.isGemini))
        }
        private fun light(agent: Seven.Agent): CoderAi? = tierLight?.takeIf { CoderTier.useLight(agent, liteOn, ai.companyList()) }

        private fun run(agent: Seven.Agent, call: (CoderAi) -> String): String {
            val l = light(agent) ?: return call(pick(agent))
            return try {
                call(synchronized(quick) { quick.getOrPut(l) { l.withThink(TeamModels.thinkFor(agent, l.think)) } })
            } catch (e: java.io.IOException) {
                if (Thread.currentThread().isInterrupted) throw e
                DKLog.d("कोडिंग AI: हल्के मॉडल नहीं चले (${CoderHop.reason(e)}) - भारी मॉडल से")
                call(pick(agent))
            }
        }
        // runInterruptible: "रोकें" दबाते ही limit वाला इंतज़ार (Thread.sleep) भी रुके
        override suspend fun ask(agent: Seven.Agent, system: String, msgs: List<Pair<String, String>>): String =
            kotlinx.coroutines.runInterruptible(Dispatchers.IO) { run(agent) { it.chat(system, msgs) } }
        override suspend fun askMedia(agent: Seven.Agent, system: String, msgs: List<Pair<String, String>>, media: List<CoderMedia>): String =
            kotlinx.coroutines.runInterruptible(Dispatchers.IO) { run(agent) { it.chat(system, msgs, media) } }
        override val budget: Int get() = ai.budget
    }

    /** GitHub मोड की फ़ाइलें: चुना रिपो/branch (CodingAgent की snapshot) */
    private class RepoFiles(private val a: CodingAgent, private val c: Context? = null) : TeamFiles {
        private val mine = linkedMapOf<String, String?>()     // इस काम में बदली (push के बाद भी याद)
        private val before = HashMap<String, String?>()
        override suspend fun list() = withContext(Dispatchers.IO) {
            (a.teamList() + mine.filterValues { it != null }.keys).distinct().filter { !(it in mine && mine[it] == null) }
        }
        override suspend fun read(path: String): String? {
            if (path in mine) return mine[path]
            val r = withContext(Dispatchers.IO) { a.teamRead(path) }
            if (path !in before) before[path] = r
            return r
        }
        override suspend fun original(path: String) = if (path in before) before[path] else read(path).also { before[path] = it }
        override suspend fun stage(path: String, content: String?) {
            if (content != null && BinaryGuard.isBinary(path)) return      // नवंबर 2026: binary text से कभी नहीं
            if (path !in before) before[path] = withContext(Dispatchers.IO) { try { a.teamRead(path) } catch (_: Exception) { null } }
            mine[path] = content
            withContext(Dispatchers.IO) { a.teamStage(path, content) }
            // ऐप बीच में बंद हो तो ये बदलाव बचें (अगली बार वहीं से)
            c?.let { ctx -> val st = LinkedHashMap(a.staged); val br = a.branch; CoderHistory.updateCheckpoint(ctx) { it.copy(staged = st, branch = br) } }
        }
        override fun staged(): Map<String, String?> = LinkedHashMap(mine)
        // v4.4: main से पूरे काम का हिसाब (push हो चुके + पिछली बार चले काम समेत) और टूटी फ़ाइल हूबहू वापस
        override suspend fun footprint(): String = withContext(Dispatchers.IO) { a.footprintText() }
        override suspend fun restoreDamaged(log: String): List<CodeGuard.Damage> {
            val d = withContext(Dispatchers.IO) { try { CodeGuard.damage(log, a.taskChanges()) { a.baseRead(it) } } catch (_: Exception) { emptyList() } }
                .filterNot { BinaryGuard.isBinary(it.path) }
            d.forEach { stage(it.path, it.baseContent) }
            // नवंबर 2026: टूटी तस्वीर/font (binary) main से हूबहू - blob से, text नहीं
            val bin = withContext(Dispatchers.IO) { try { a.restoreBinaries(log) } catch (_: Exception) { emptyList() } }
            return d + bin.map { CodeGuard.Damage(it, "", emptyList(), false) }
        }
        override suspend fun all(): Map<String, String>? = a.teamSnapshot()
        override suspend fun skippedPaths(): Set<String> = a.snapSkipped
        override val whole: Boolean get() = a.hasSnapshot
    }

    /** गिट एजेंट के हाथ = CodingAgent की सुरक्षित PR वाली सुविधाएँ */
    private class Git(private val a: CodingAgent, private val task: String, private val c: Context? = null, private val resumeBackup: String = "") : TeamGit {
        // "वहीं से आगे": backup पहली बार बन चुका - दोबारा नहीं
        override suspend fun backup(task: String) = resumeBackup.ifBlank { a.backupOld(CoderHistory.Logic.withoutResumeNote(task)) }.also { b ->
            c?.let { ctx -> CoderHistory.updateCheckpoint(ctx) { it.copy(backup = b) } }
        }
        override suspend fun branch(task: String) = a.ensureBranch(CoderHistory.Logic.withoutResumeNote(task)).also { br ->
            c?.let { ctx -> CoderHistory.updateCheckpoint(ctx) { it.copy(branch = br) } }
            // नवंबर 2026 (फ़्री घंटे बचाओ): codespace अब यहाँ नहीं - योजना/कोड लिखते समय खाली चलता था. अब push से ठीक पहले
        }
        /** नवंबर 2026: GitHub Codespaces sandbox - push के बाद CI से पहले असली compile + unit tests ([CoderSandbox]). इजाज़त न हो = अपने-आप बंद */
        private val box: CoderSandbox? by lazy { c?.let { ctx -> GitHub.fromPrefs(ctx)?.let { gh -> CoderSandbox({ m, p, b -> gh.call(m, p, b) }, a.repo, meter = CodespaceUsage.init(ctx), wait = { CoderLive.waitLine("sandbox", it) }) } } }
        /** नवंबर 2026: फ़्री घंटे 10% से कम बचे = sandbox नहीं (सिर्फ़ GitHub Actions) - एक बार बताया */
        private var boxSkip: Boolean? = null
        private fun boxOk(onStep: (String) -> Unit): Boolean {
            boxSkip?.let { return !it }
            val ctx = c ?: return false
            val u = try { CodespaceUsage.current(ctx) } catch (_: Exception) { null }
            val ok = CodespaceMeter.allow(u)
            if (!ok) onStep("☁ Codespace के फ़्री घंटे ${CodespaceMeter.SAVE_BELOW_PCT}% से कम बचे (${u?.leftPct ?: 0}%) — बचाने के लिए sandbox छोड़कर सिर्फ़ GitHub Actions से जाँच")
            boxSkip = !ok
            return ok
        }
        /** काम ख़त्म / रुका / fail: codespace बंद (पहले सिर्फ़ PR ready होने पर बंद होता था) */
        fun close() { box?.stop() }
        /** build पूरा होने पर emulator के screenshot ऐप में (अलग से - टीम नहीं रुकती) */
        private fun shots() {
            val ctx = c ?: return
            val gh = GitHub.fromPrefs(ctx) ?: return
            CoderShots.fetchLater(ctx, gh, a.repo, a.lastSha)
        }
        private fun saveCk() {
            val ctx = c ?: return
            val st = LinkedHashMap(a.staged); val br = a.branch; val p = a.pr
            CoderHistory.updateCheckpoint(ctx) { it.copy(staged = st, branch = br, prNum = p?.number ?: it.prNum, prUrl = p?.url ?: it.prUrl) }
        }
        override suspend fun prewarm(onStep: (String) -> Unit) {
            if (boxOk(onStep)) box?.let { b -> withContext(Dispatchers.IO) { b.warm(onStep) } }
        }
        override suspend fun pushAndTest(commit: String, title: String, summary: String, rootCause: String, onStep: (String) -> Unit): TeamTest {
            a.teamInfo(task, summary, rootCause)
            if (a.staged.isNotEmpty()) {
                // नवंबर 2026: codespace push से ठीक पहले चालू (बनने/चालू होने में push जितना समय) - पहले काम शुरू होते ही चालू होकर खाली चलता था
                if (boxOk(onStep)) box?.let { b -> withContext(Dispatchers.IO) { b.warm(onStep) } }
                try {
                    a.push(commit)
                    if (a.prError.isNotBlank()) onStep("PR: ${a.prError.take(200)}")
                } catch (e: GitHub.NoChange) { a.staged.clear(); onStep("सुधार से कोई फ़ाइल नहीं बदली — खाली commit नहीं बनाया") }
                saveCk()
            }
            // नवंबर 2026 (feature/dk-1110-2225: 3 खाली commit, हर बार वही fail): वही commit पहले fail हो चुका =
            // वही build दोबारा नहीं; डिबगर को साफ़ कि पिछला सुधार कुछ नहीं बदला (FixLoop इसे "वही गलती" गिनता है)
            if (failedSha.isNotBlank() && a.lastSha == failedSha) {
                onStep("यह commit पहले ही fail हो चुका (कोई नया बदलाव नहीं) — build दोबारा नहीं चला रहा, डिबगर को असली वजह पर भेज रहा हूँ")
                return TeamTest(false, BinaryGuard.NO_CHANGE + "\n\n" + failedLog, failedUrl, "", if (a.pr == null) TeamTest.BRANCH else TeamTest.PR)
            }
            return remember(test(onStep))
        }
        private var failedSha = ""
        private var failedLog = ""
        private var failedUrl = ""
        private fun remember(t: TeamTest): TeamTest {
            if (t.ok == false) { failedSha = a.lastSha; failedLog = t.log.removePrefix(BinaryGuard.NO_CHANGE).trimStart(); failedUrl = t.url }
            else if (t.ok == true) { failedSha = ""; failedLog = ""; failedUrl = "" }
            return t
        }
        private suspend fun test(onStep: (String) -> Unit): TeamTest {
            // नवंबर 2026: पहले Codespace sandbox (1-2 मिनट) - गलती हो तो CI (5-10 मिनट) का इंतज़ार नहीं; पास / न चले = पहले जैसा CI
            // नवंबर 2026: पास / न चला = तुरंत बंद (आगे CI का इंतज़ार codespace के घंटों में नहीं). fail = गरम रहे (सुधार के बाद तुरंत दोबारा)
            var boxPass: TeamTest? = null
            box?.takeIf { a.lastSha.isNotBlank() && boxOk(onStep) }?.let { b ->
                val r = withContext(Dispatchers.IO) { b.check(a.lastSha, onStep) }
                if (r?.ok == false) return r
                if (r?.ok == true) boxPass = r
                withContext(Dispatchers.IO) { b.stop() }
            }
            val wfs = withContext(Dispatchers.IO) { a.teamWorkflows() }
            // 2 दिसंबर 2026: CI नहीं पर Codespace में असली build/test पास = वही नतीजा (AI ड्राई-रन नहीं).
            // CI नहीं = एक बार DK सेटअप PR (devcontainer + DK check workflow) ताकि अगली बार असली जाँच हो ([RepoSetup])
            if (wfs.isEmpty()) {
                c?.let { ctx -> withContext(Dispatchers.IO) { RepoSetupRunner.offer(ctx, a.gh, a.repo, onStep) } }
                return boxPass ?: TeamTest(null, SevenTeam.NO_CI, a.pr?.url.orEmpty())
            }
            if (a.pr == null) {
                // नियम: PR बनाने से पहले build. फ़ोन पर compile नहीं -> GitHub पर इसी branch का build (PR के बिना)
                // 8 दिसंबर 2026 (किफ़ायती मोड): branch build + फिर PR का चेक = Actions में वही build/tests दो बार. अब सीधे draft PR
                // (पास होने पर ही ready) = Actions एक बार. Codespace में tests पहले ही पास हो चुके हैं
                val wf = if (CoderEco.on && boxPass != null) null else Seven.dispatchable(wfs)
                if (CoderEco.on && boxPass != null) onStep("Codespace में compile + unit tests पास — Actions में दोबारा branch build नहीं, सीधे draft PR का एक चेक")
                else if (wf != null) {
                    val why = a.teamDispatch(wf)
                    if (why.isBlank()) {
                        val hasTests = wfs.firstOrNull { it.first == wf }?.let { Seven.testScore(it.second) >= 10 } == true
                        onStep("PR से पहले इसी branch (${a.branch}) पर " + (if (hasTests) "पूरे unit tests + build" else "build") + " चला दिए ($wf) — पास होने पर ही PR बनेगा" +
                            if (hasTests) "" else " (इस workflow में unit tests नहीं — PR के चेक में चलेंगे)")
                        shots()
                        val b = a.watchBuildFor(a.lastSha, "workflow_dispatch", onStep)
                            ?: return TeamTest(null, "", "", "branch वाले build का नतीजा नहीं दिखा — token में Actions: Read की इजाज़त दें. code branch ${a.branch} पर है", TeamTest.BRANCH)
                        return TeamTest(b.ok, b.log, b.url, if (b.ok) "PR से पहले branch build ($wf) पास" else "", TeamTest.BRANCH)
                    }
                    onStep("branch पर build नहीं चला पाया (${why.take(120)}) — token में Actions: Read and write दें. अभी: draft PR पर build, पास होने पर ही असली PR")
                } else onStep("इस रिपो का build सिर्फ़ PR पर चलता है — draft PR पर build चलेगा, पास होने पर ही वह असली (ready) PR बनेगा")
                val e = a.teamOpenPr(draft = true)
                if (e.isNotBlank()) return TeamTest(null, "", "", "build के लिए draft PR नहीं बना: ${e.take(200)}", TeamTest.PR)
                onStep("draft PR (सिर्फ़ build के लिए): ${a.pr?.url.orEmpty()}")
                saveCk()
            }
            shots()
            // PR का अपना चेक (pull_request); न मिले तो इस commit के सारे checks
            val b = a.watchBuildFor(a.lastSha, "pull_request", onStep) ?: a.watchBuild(a.lastSha, onStep)
                ?: return TeamTest(null, "", a.pr?.url.orEmpty(), "PR के चेक का नतीजा नहीं दिखा — token में Actions: Read की इजाज़त दें, या GitHub पर PR के checks देखें", TeamTest.PR)
            return TeamTest(b.ok, b.log, b.url, if (b.ok) "PR का चेक पास" else "", TeamTest.PR)
        }
        override suspend fun openPr(): String {
            val e = a.teamOpenPr(draft = false)
            saveCk(); shots()
            return if (e.isBlank()) a.pr?.url.orEmpty() else ""
        }
        override val prNote: String get() = a.prError.ifBlank { if (a.pr == null && a.branch.isNotBlank()) "code branch ${a.branch} पर है" else "" }
        // v3.89: काम-कॉपी पहले फ़ोन में (तुरंत, बिना API); PR वाली कॉपी सिर्फ़ हालत बदलने पर / कुछ मिनट में एक बार
        private var prNoteMd: String? = null
        private var prNoteAt = 0L
        override suspend fun saveNote(markdown: String) {
            c?.let { ctx -> withContext(Dispatchers.IO) { LocalNotes.save(ctx.filesDir, a.repo, a.branch, markdown) } }
            val now = System.currentTimeMillis()
            if (c == null || a.pr == null || LocalNotes.prDue(markdown, prNoteMd, prNoteAt, now)) {
                a.teamSaveNote(markdown)
                if (a.pr != null) { prNoteMd = markdown; prNoteAt = now }
            } else a.teamKeepNote(markdown)
        }
        override suspend fun loadNote(): String {
            val local = c?.let { ctx -> withContext(Dispatchers.IO) { LocalNotes.load(ctx.filesDir, a.repo, a.branch) } }
            // फ़ोन वाली कॉपी में वही छुपा data है जो WorkNote.fromBody पढ़ता है; न मिले/टूटी हो तो PR से (पुराना तरीका)
            return if (local != null && WorkNote.fromBody(local) != null) local else a.teamPrBody()
        }
        override suspend fun ready(): String {
            box?.let { b -> withContext(Dispatchers.IO) { b.stop() } }   // नवंबर 2026: काम पूरा = codespace बंद (फ़्री घंटे बचें)
            val why = a.teamReady()
            val url = a.pr?.url.orEmpty()
            return if (why.isBlank()) url else "$url (draft नहीं हटा: ${why.take(120)} — GitHub पर \"Ready for review\" दबाएँ)"
        }
        override val prUrl: String get() = a.pr?.url.orEmpty()
        // 2 दिसंबर 2026: काम-सूची GitHub Issue में (IssueTasks) - नंबर याद, हर बार खोज नहीं
        private var issueNo = 0
        // 6 दिसंबर 2026 (मालिक: "Issue नहीं चाहिए"): सूची हमेशा फ़ोन के SQLite में ([TaskListDb]); GitHub Issue सिर्फ़ स्विच चालू हो तो
        private fun issueOn() = c?.let { Prefs.coderIssueTasks(it) } == true
        override suspend fun issueLoad(key: String): String = withContext(Dispatchers.IO) {
            val local = c?.let { TaskListDb.load(it, a.repo, key) }.orEmpty()
            if (!issueOn()) return@withContext local
            val f = try { a.gh.issueFind(a.repo, IssueTasks.marker(key)) } catch (e: Exception) { Quiet.note(e); null }
            if (f != null) issueNo = f.first
            // फ़ोन वाली + GitHub वाली (मालिक ने वहाँ ✔ लगाया हो) - दोनों के ✔ गिने जाएँ
            listOf(local, f?.second.orEmpty()).filter { it.isNotBlank() }.joinToString("\n")
        }
        override suspend fun issueSave(key: String, title: String, body: String, close: Boolean): String = withContext(Dispatchers.IO) {
            c?.let { TaskListDb.save(it, a.repo, key, title, body, close) }
            if (!issueOn()) return@withContext ""
            try {
                if (issueNo > 0) a.gh.issueEdit(a.repo, issueNo, body, close)
                else a.gh.issueCreate(a.repo, title, body).let { issueNo = it.first; it.second }
            } catch (e: Exception) { Quiet.note(e); "" }
        }
    }

    private fun say(role: String, t: String) = CoderSession.add(role, t)

    /** टीम की हर बात स्क्रीन पर; v3.89: टेस्टर का "✗ फ़ेल" = बग वाली अलग आवाज़ (काम बीच में, सुधार अपने-आप चलता रहता है) */
    /** v5.2: स्क्रीन पर नाम टीम के सदस्य का (7 + समझाने वाला) - जुड़ी ज़िम्मेदारियाँ उसी सदस्य के नाम से */
    private class Shown { var team: SevenTeam? = null; fun of(ag: Seven.Agent): Seven.Member = team?.shownAs(ag) ?: ag.member }

    private fun teamEvents(c: Context, shown: Shown? = null, sound: Boolean = true): (Seven.Agent, String) -> Unit = { ag, t ->
        val m = shown?.of(ag) ?: ag.member
        CoderSession.activeAgent = m; CoderSession.activeNote = t       // v5.1: स्क्रीन पर "कौन काम कर रहा है"
        // 14 नवंबर 2026 (मालिक): एक दिमाग (Solo) = हर संदेश "🧠 DK एजेंट: …", पदों के नाम नहीं
        say("s", SoloVoice.line(t))
        if (sound && ag == Seven.Agent.TESTER && t.startsWith("✗")) CoderSound.notify(c, CoderSound.BUG, SoloVoice.NAME + ": बग मिला — ठीक कर रहा हूँ", SoloVoice.clean(t.lines().first().take(120)))
    }

    /**
     * रिपो डॉक्टर: fail हुए check को एक-दिमाग वाले कोडिंग एजेंट से ठीक करवाना (user की हाँ रिपो डॉक्टर में मिल चुकी).
     * pr != null = उसी PR की branch पर सुधार (नया PR नहीं); null = main से नई branch + PR.
     * यह पहले से चल रहे काम (CoderSession.launch) के अंदर बुलाया जाता है.
     * @return टीम का नतीजा (testOk = true तभी जब सारे checks पास)
     */
    suspend fun fixWithTeam(c: Context, a: CodingAgent, pr: GitHub.Pull?, task: String, title: String): SevenTeam.Outcome? {
        val ai = CoderAi.fromPrefs(c) ?: run { say("e", "कोडिंग एजेंट की AI key नहीं — Settings में डालें"); return null }
        a.reset()
        a.safePr = true; a.draftPr = true; a.prLater = true
        if (pr != null) {
            a.restorePr(pr)
            if (a.pr?.number != pr.number) { say("e", "PR #${pr.number} को अपना नहीं पाया (branch ${pr.head} सुरक्षित नहीं/base अलग)"); return null }
            say("s", "🌿 PR #${pr.number} की branch (${pr.head}) पर ही सुधार होगा — नया PR नहीं")
        }
        try {
            a.teamLoad { say("s", it) }
            val shown = Shown()
            val team = SevenTeam(Ai(ai, Prefs.coderLightModel(c), CoderAi.forStrong(c, ai)).scoped(Prefs.coderStrongScope(c)).lite(Prefs.coderLiteSide(c)), RepoFiles(a), Git(a, task, c), full = true, aiResult = true, fast = true, web = com.dk.assistant.backend.OwnerWeb.forTeam(c), ev = teamEvents(c, shown)).also { shown.team = it }
            val u = SevenPlus.Understanding(Seven.Kind.BUG, title, "रिपो डॉक्टर: $title — जड़ ढूँढकर ठीक करना, ताकि सारे checks पास हों", task,
                listOf("जो check fail था वह पास हो", "बाकी सारे checks और पुराने tests पास हों", "कोई पुराना फ़ीचर न बदले"),
                listOf("सारे मौजूदा फ़ीचर और tests"), emptyList(), emptyList())
            // 2 दिसंबर 2026: भारी जाँचें main thread पर नहीं (crash की जड़ - ऊपर launchTeam देखें)
            val out = withContext(Dispatchers.Default) { team.run(task, u) }
            DKLog.d("रिपो डॉक्टर - कोडिंग टीम की पूरी रिपोर्ट:\n" + out.report)
            say(if (out.testOk == true) "d" else "e", out.brief.ifBlank { out.short.ifBlank { out.report } })
            return out
        } finally {
            a.draftPr = false; a.prLater = false
            withContext(NonCancellable) { try { a.dropEmptyBranch() } catch (e: Exception) { Quiet.note(e); DKLog.d("Coder: खाली branch नहीं हटी: ${e.message}") } }
        }
    }

    /** 🔎 जाँचकर्ता को सौंपो: रिपो डॉक्टर की पढ़ाई + गहरी जाँच + step-by-step जवाब */
    private fun inspect(c: Context, task: String) {
        // 2 दिसंबर 2026: टीम background पर चलती है - जाँचकर्ता (रिपो डॉक्टर) पहले की तरह main से शुरू हो
        val main = android.os.Looper.getMainLooper()
        if (android.os.Looper.myLooper() != main) { android.os.Handler(main).post { inspect(c, task) }; return }
        RepoDoctorRunner.scan(c, focus = RepoDoctor.prNumber(task), question = task)?.let { say("e", "${Seven.INSPECTOR_HI}: $it") }
    }

    /** काम वाली branch (या रुका काम / main) के ऐप के emulator screenshot */
    private fun shotsFor(c: Context) {
        val main = android.os.Looper.getMainLooper()
        if (android.os.Looper.myLooper() != main) { android.os.Handler(main).post { shotsFor(c) }; return }
        val gh = GitHub.fromPrefs(c)
        val repo = Prefs.ghRepo(c)
        if (gh == null || !repo.contains('/')) {
            say("s", "📸 screenshot के लिए GitHub token और रिपो चाहिए — ऊपर \"रिपो\" से चुनें, फिर \"स्क्रीनशॉट दो\" लिखें")
            return
        }
        val base = Prefs.ghBranch(c)
        val branches = listOf(CoderSession.agent?.branch.orEmpty(), CoderHistory.checkpoint(c)?.branch.orEmpty(), base).filter { it.isNotBlank() }.distinct()
        say("s", "📸 ठीक है — " + branches.firstOrNull().let { b -> if (b != null && b != base) "नए काम (branch $b)" else "ऐप ($base)" } +
            " के screenshot emulator पर ले रहा हूँ…")
        CoderShots.request(c, gh, repo, branches)
    }

    /** @return null = शुरू हो गया, वरना वजह */
    fun start(ctx: Context, input: String, fromVoice: Boolean = false, forceNormal: Boolean = false, media: List<CoderMedia> = emptyList()): String? {
        val c = ctx.applicationContext
        CoderHistory.init(c)
        OneKeyGate.planCheck(c, OneKeyGate.Work.CODING)?.let { return it }     // 18 नवंबर 2026: प्रीमियम लाइसेंस / मालिक
        OneKeyGate.check(c, OneKeyGate.Work.CODING)?.let { return it }
        if (!Prefs.coderOn(c)) return "कोडिंग एजेंट बंद है — Settings में चालू करें"
        val ai = CoderAi.fromPrefs(c) ?: return "कोडिंग एजेंट की AI key नहीं — Settings → AI दिमाग → कोडिंग एजेंट में डालें"
        // 25 नवंबर 2026 (मालिक: "स्क्रीनशॉट माँगा जाए तो स्क्रीनशॉट भी देगा"): emulator पर ऐप खोलकर screenshot (कोड नहीं छूता; काम चलते समय भी)
        if (pending == null && Shots.wantsShots(input)) {
            say("u", (if (fromVoice) "🎤 " else "") + input)
            shotsFor(c)
            return null
        }
        // नवंबर 2026 (मालिक): काम चलते समय नई बात (आवाज़ से भी) - उसी काम की = साथ में, अलग = यह पूरा होते ही
        if (CoderSession.busy) { CoderSession.followUp(c, input, (if (fromVoice) "🎤 " else "") + input); return null }
        CoderSession.offerNormal = null
        val fresh = freshNext; freshNext = false
        val shownIn = (if (fromVoice) "🎤 " else "") + input
        // 7 दिसंबर 2026 (मालिक: "आगे करो पर पहले फ़ोन का रिकॉर्ड देखो, याद पर भरोसा मत करो"):
        // ऐप बंद/restart के बाद "चल रहा" दिख रहे काम = रुका (कारण के साथ)
        CoderTasks.fixAfterRestart(c)
        // कई अधूरे कामों की सूची दिखाई थी - यह जवाब उनमें से चुनाव
        choosing?.let { list ->
            choosing = null
            CoderTaskRules.pick(list, input)?.let { r -> say("u", shownIn); return resumeRec(c, r, null, fromVoice) }
        }
        // "पिछले काम से जुड़ी या नया काम?" का जवाब
        linkAsk?.let { (id, saved) ->
            linkAsk = null
            when (CoderTaskRules.linkAnswer(input)) {
                true -> { say("u", shownIn); CoderTasks.get(c, id)?.let { r -> return resumeRec(c, r, saved, fromVoice) } }
                false -> { say("u", shownIn); CoderTasks.clearActive(c); freshNext = true; return start(c, saved, fromVoice, forceNormal, media) }
                null -> Unit
            }
        }
        if (pending == null && CoderTaskRules.isContinue(input)) {
            when (val n = CoderTaskRules.decide(CoderTasks.all(c))) {
                is CoderTaskRules.Next.Many -> {
                    say("u", shownIn)
                    choosing = n.list
                    say("d", CoderTaskRules.listText(n.list))
                    CoderSession.listener?.invoke(); return null
                }
                is CoderTaskRules.Next.One -> { say("u", shownIn); return resumeRec(c, n.r, null, fromVoice) }
                CoderTaskRules.Next.None -> Unit   // फ़ोन में कुछ नहीं - पुराने रास्ते (चौकी / इसी सत्र का PR)
            }
        }
        // रुका काम है और user ने "आगे बढ़ो / continue" लिखा = वहीं से आगे (नया काम नहीं)
        val ck = CoderHistory.checkpoint(c)
        if (pending == null && ck != null && ck.stage == "pending" && CoderHistory.Logic.isContinue(input)) {
            // समझ "हाँ" के इंतज़ार में थी (ऐप बंद होकर खुली) = वही समझ फिर से, "आगे करो" को नया काम नहीं मानना
            say("u", shownIn)
            pending = Pending(ck.task, ck.u, ck.normal)
            say("d", ck.u.hindi())
            CoderSession.listener?.invoke(); return null
        }
        if (pending == null && ck != null && ck.stage != "pending" && CoderHistory.Logic.isContinue(input)) {
            say("u", (if (fromVoice) "🎤 " else "") + input)
            return resume(c, auto = false)
        }
        // 4 दिसंबर 2026 (मालिक का screenshot): रिपोर्ट "आगे करो बोलें" कहती थी, पर PR बनते ही चौकी साफ़ = "कोई रुका काम नहीं".
        // अब: इसी सत्र में खुला PR है = उसी PR का काम आगे - रिपो डॉक्टर उसी PR की जाँच करे: रुका check दोबारा,
        // code की गलती = उसी branch पर सुधार, सब पास = merge (merge पहले माँगा था तो सीधे, वरना हाँ पूछकर)
        val openPr = CoderSession.agent?.pr?.number
        if (pending == null && MergeGate.continuesPr(CoderHistory.Logic.isContinue(input), ck != null, openPr)) {
            say("u", (if (fromVoice) "🎤 " else "") + input)
            val n = openPr ?: return null
            val wantMerge = CoderTeam.mergeWanted == n
            say("s", "↩ PR #$n का काम वहीं से आगे — checks दोबारा देखकर " + if (wantMerge) "रुका check फिर चलाऊँगा / गलती ठीक करूँगा, सब पास होते ही merge" else "रुका check फिर चलाऊँगा / गलती ठीक करूँगा, फिर merge के लिए पूछूँगा")
            return RepoDoctorRunner.scan(c, focus = n, mergeNow = wantMerge)
        }
        // "आगे करो" पर रुका काम ही नहीं - इसे नया काम मानकर शुरू से न समझने बैठो
        if (pending == null && ck == null && CoderHistory.Logic.isContinue(input)) {
            say("u", (if (fromVoice) "🎤 " else "") + input)
            // "कोई रुका हुआ काम नहीं मिला" ([CoderTaskRules.NONE_TEXT]) - सिर्फ़ तब, जब फ़ोन के रिकॉर्ड में सच में कोई अधूरा काम नहीं
            say("s", CoderTaskRules.NONE_TEXT)
            CoderSession.listener?.invoke(); return null
        }
        // PR तैयार है और user ने "हाँ" / "merge करो" कहा = डिप्लॉयमेंट (दोबारा जाँच → merge → APK release)
        if (pending == null && CoderSession.agent?.pr != null) {
            val m = SafePr.mergeIntent(input)
            if (m == false) { say("u", (if (fromVoice) "🎤 " else "") + input); say("s", "ठीक है, PR अभी merge नहीं करूँगा।"); return null }
            if (m == true || SevenPlus.reply(input) == SevenPlus.Reply.YES) {
                if (!fromVoice) say("u", input)
                return CoderTeam.merge(c, fromVoice)
            }
        }
        // 7 दिसंबर 2026 (मालिक: "एक काम, एक बातचीत"): पिछला काम अधूरा है और यह साफ़ "नया काम" नहीं = एक छोटा सवाल
        if (pending == null && !fresh) {
            val act = CoderTasks.activeOpen(c)
            if (act != null && act.status == CoderTaskRules.St.PR_READY && act.prNum > 0 && (SafePr.mergeIntent(input) == true || SevenPlus.reply(input) == SevenPlus.Reply.YES)) {
                say("u", shownIn)   // ऐप बंद होकर खुली, PR की याद सिर्फ़ फ़ोन के रिकॉर्ड में - वही PR जाँचकर merge
                return RepoDoctorRunner.scan(c, focus = act.prNum, mergeNow = true)
            }
            if (act != null && !CoderTaskRules.isNewTask(input) && media.isEmpty()) {
                say("u", shownIn)
                linkAsk = act.id to input
                say("d", "पिछला अधूरा काम: \"${act.title}\" (${act.status.hi}, ${act.done}/${act.total} चरण)।\n" + CoderTaskRules.ASK_LINK)
                CoderSession.listener?.invoke(); return null
            }
        }
        say("u", (if (fromVoice) "🎤 " else "") + input + CoderMedia.chip(media).let { if (it.isEmpty()) "" else "\n$it" })
        // काम दिया = कुछ भी शुरू करने से पहले फ़ोन में रिकॉर्ड (मूल निर्देश शब्दशः). समझ का जवाब/सुधार = उसी रिकॉर्ड में (बातचीत onLine से)
        if (pending == null) CoderTasks.create(c, input)
        // फ़ोटो/वीडियो: पिछली समझ के साथ आई थीं तो वे भी (सुधार/हाँ के बाद भी टीम उन्हें देखे)
        val allMedia = (pending?.media.orEmpty() + media).take(CoderMedia.MAX_ITEMS)
        // पहले समझ → user की "हाँ" → तभी काम. जवाब/सुधार आया तो दोबारा समझो
        val r = resolve(input, pending, forceNormal)
        pending = null
        if (r == null) {
            say("s", "ठीक है — यह काम रद्द। कुछ भी नहीं बदला।")
            CoderHistory.clearCheckpoint(c); CoderHistory.setStatus(c, "chat")
            CoderTasks.cancel(c)   // रद्द = रिकॉर्ड हटाओ
            CoderSession.listener?.invoke(); CoderSession.runNext(c); return null
        }
        val (task, approved, normal) = r
        if (approved != null) say("s", "✅ आपकी मंज़ूरी मिली — ${SoloVoice.NAME} काम शुरू कर रहा है (पूरा होने तक)")
        launchTeam(c, ai, task, approved, normal, allMedia, null)
        CoderSession.listener?.invoke()
        return null
    }

    /** खुले PR और उनकी फ़ाइलें पढ़कर छोटा नोट; GitHub न मिले तो साफ़ बताओ (अंदाज़ा नहीं) */
    private suspend fun preCheck(gh: GitHub, repo: String, u: SevenPlus.Understanding, ownPr: Int?, base: String): String = try {
        withContext(Dispatchers.IO) {
            val prs = gh.openPulls(repo)
            val paths = RepoPreCheck.areaPaths(u.area)
            val touching = if (paths.isEmpty()) emptyMap() else prs.take(6).associate { p ->
                p.number to (try { RepoPreCheck.overlap(paths, gh.pullFiles(repo, p.number).map { it.path }) } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyList() })
            }
            RepoPreCheck.text(prs, touching, ownPr, base)
        }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        "🔎 रिपो जाँच नहीं हो पाई (${e.message?.take(80)}) — खुले PR की जानकारी अभी पक्की नहीं।"
    }

    /** मंज़ूर काम (या समझना) एक-दिमाग वाले कोडिंग एजेंट से. [resume] = ऐप बंद होने/रुकने के बाद "वहीं से आगे" */
    private fun launchTeam(c: Context, ai: CoderAi, task: String, approved: SevenPlus.Understanding?, normal: Boolean,
                           allMedia: List<CoderMedia>, resume: CoderHistory.Checkpoint?) {
        // चौकी: मंज़ूर काम शुरू = "run" (ऐप बीच में बंद हो तो अगली बार वहीं से)
        if (approved != null && resume == null) CoderHistory.saveCheckpoint(c, CoderHistory.Checkpoint(CoderHistory.current, task, approved, "run", normal,
            Prefs.ghRepo(c), Prefs.ghBranch(c)))
        // 7 दिसंबर 2026: आगे बढ़ाते समय फ़ोन के रिकॉर्ड की उसी काम की पुरानी बातचीत भी AI को
        val workTask = if (resume != null) task + CoderHistory.Logic.resumeNote(resume) +
            (CoderTasks.get(c, resume.rec.ifBlank { CoderTasks.activeId(c) })?.let { CoderTaskRules.chatNote(it) }.orEmpty()) else task
        if (AnswerCache.dir == null) AnswerCache.dir = c.applicationContext.filesDir   // 2 दिसंबर 2026: एक जैसे सवाल का सेव जवाब (फ़ोन में)
        CoderSession.launch(c, task) {
            /** मंज़ूर समझ: user की "हाँ" से, या एक-दिमाग मोड में साफ़ काम पर अपने-आप ([SoloStart]) */
            var approvedNow = approved
            var agent: CodingAgent? = null
            var hands: Git? = null
            var finished = false
            /** 7 दिसंबर 2026: रुकने की असली वजह और गलती का संदेश (फ़ोन के रिकॉर्ड में) */
            var stopWhy = ""; var stopErr = ""
            try {
                // 2 दिसंबर 2026 (मालिक: "कोडिंग एजेंट चलते समय ऐप बार-बार क्रैश होकर फिर खुलता है" - जड़): पूरी टीम
                // CoderSession.scope (Dispatchers.Main) पर चलती थी - पूरे रिपो की नाम-जाँच (SevenSymbols), PR जाँच, नक्शे सब
                // main thread पर = स्क्रीन जाम (ANR) और OutOfMemoryError → ऐप बंद. अब भारी काम Dispatchers.Default पर;
                // स्क्रीन की लाइनें CoderSession.add से (वह खुद main पर भेजता है).
                // v5.1 (मालिक): जो काम लिया उसे पूरा करो - कोई समय-सीमा नहीं (अटकने की पहचान FixLoop/राउंड से)
                withContext(Dispatchers.Default) { run work@{
                    // 0. मोड चुनो
                    val token = Prefs.ghToken(c).isNotBlank()
                    val repo = Prefs.ghRepo(c)
                    val wantNormal = normal || Prefs.coderNormal(c)
                    val gh = GitHub.fromPrefs(c)
                    // 2 दिसंबर 2026: "नया रिपो X बनाओ" = रिपो + ढाँचा + DK सेटअप + (वेबसाइट) Pages, सब code से (AI कॉल नहीं)
                    val newAsk = if (approved == null && resume == null && token && gh != null && !wantNormal) NewProject.parse(task) else null
                    if (newAsk != null && gh != null) {
                        say("d", withContext(Dispatchers.IO) { NewProjectRunner.create(c, gh, newAsk) })
                        return@work
                    }
                    var tokOk: Boolean? = null; var repoOk: Boolean? = null
                    if (token && !wantNormal && gh != null) withContext(Dispatchers.IO) {
                        tokOk = try { gh.me(); true } catch (e: GitHub.Err) { if (e.code == 401) false else null } catch (_: Exception) { null }
                        if (tokOk != false && repo.contains('/'))
                            repoOk = try { gh.defaultBranch(repo); true } catch (e: GitHub.Err) { if (e.code == 404 || e.code == 403) false else null } catch (_: Exception) { null }
                    }
                    val d = Seven.decideMode(token, tokOk, if (repo.contains('/')) repo else "", repoOk, wantNormal)
                    if (d.blocked) {
                        say("e", "⚠ ${d.problem}")
                        CoderSession.offerNormal = task
                        return@work
                    }
                    // 2 दिसंबर 2026: "रिपो सेटअप करो" = code से एक बार का DK सेटअप PR (AI कॉल नहीं)
                    if (approved == null && resume == null && d.mode == Seven.Mode.GITHUB && gh != null && RepoSetup.asks(task)) {
                        say("d", withContext(Dispatchers.IO) { RepoSetupRunner.open(c, gh, repo) })
                        return@work
                    }
                    var issueExtra = ""
                    val team: SevenTeam
                    if (d.mode == Seven.Mode.GITHUB) {
                        val a = CoderSession.agentFor(c) ?: run { say("e", "GitHub सेटअप नहीं मिला"); return@work }
                        agent = a
                        // नया काम = साफ़ शुरुआत (नया backup + नई branch). पिछला PR अभी खुला (merge नहीं) हो तो यह काम उसी में जुड़ता है
                        val open = a.pr
                        if (resume != null) {
                            // "वहीं से आगे": पिछली branch / PR / बदलाव वापस - नए सिरे से नहीं
                            // पूरा रिपो दोबारा न उतरे: उसी branch की फ़ोन में रखी फ़ाइलें बची रहें
                            a.resetKeepFiles(resume.branch)
                            a.safePr = true
                            if (resume.prNum > 0 && resume.branch.isNotBlank()) a.restorePr(GitHub.Pull(resume.prNum, resume.prUrl, resume.branch, a.baseBranch))
                            else if (resume.branch.isNotBlank()) withContext(Dispatchers.IO) { a.restoreBranch(resume.branch) }
                            say("s", "↩ वहीं से आगे: " + (if (a.branch != a.baseBranch) "branch ${a.branch}" else "branch अभी नहीं बनी थी") +
                                (if (a.pr != null) " • PR #${a.pr?.number}" else "") + if (resume.staged.isNotEmpty()) " • ${resume.staged.size} फ़ाइल के बदलाव बचे थे" else "")
                        } else if (open == null) a.reset() else say("s", "🌿 पिछला PR #${open.number} अभी खुला है (merge नहीं हुआ) — यह काम उसी branch (${a.branch}) में जुड़ेगा")
                        a.safePr = true; a.draftPr = true; a.prLater = true
                        say("s", "🌿 GitHub मोड: $repo (${Prefs.ghBranch(c)}) — backup, नई branch, PR, और आपकी मंज़ूरी से merge")
                        a.teamLoad { say("s", it) }
                        // 21 दिसंबर 2026 (मालिक: "GitHub पर issue 724 है, एजेंट ठीक नहीं कर पाता"): जड़ - एजेंट issue पढ़ ही नहीं सकता था.
                        // अब काम में issue का ज़िक्र = पहले उसका पूरा विवरण GitHub से पढ़कर काम के साथ, और PR में "Fixes #N"
                        if (IssueRef.numbers(task).isNotEmpty()) {
                            val got = withContext(Dispatchers.IO) {
                                IssueRef.expand(workTask) { n ->
                                    CoderLive.doing(CoderLive.Phase.RUNNING_COMMAND, "issue #$n", "Reading issue #$n") {
                                        try { a.gh.issueText(repo, n).also { t -> if (t == null) say("s", "ℹ #$n GitHub पर issue नहीं मिला (शायद PR है) — इसे issue नहीं माना") } }
                                        catch (e: GitHub.Err) {
                                            say("e", "⚠ GitHub issue #$n नहीं पढ़ पाया (${e.code}): " + if (e.code == 401 || e.code == 403) "token में Issues: Read की इजाज़त दीजिए" else (e.message ?: "").take(160)); null
                                        } catch (e: Exception) { say("e", "⚠ GitHub issue #$n नहीं पढ़ पाया: ${(e.message ?: e.javaClass.simpleName).take(160)}"); null }
                                    }
                                }
                            }
                            issueExtra = got.first
                            a.fixesIssues = got.second
                            got.second.forEach { n -> say("s", "📋 GitHub issue #$n पढ़ा: " + Regex("=== GITHUB ISSUE #$n \\([^)]*\\): (.*) ===").find(got.first)?.groupValues?.get(1)?.take(120).orEmpty()) }
                        }
                        val files = RepoFiles(a, c)
                        // 15 नवंबर 2026: पिछली बार बिना जाँच stage हुआ "फ़ाइल हटाओ" (जो अभी भी इस्तेमाल है) checkpoint से वापस न आए -
                        // वरना हर "आगे करो" पर वही "push रोका" ([resumeDeleteBlocked])
                        val keep = resumeDeleteBlocked(resume?.staged.orEmpty()) { p -> withContext(Dispatchers.IO) { try { a.deleteBlock(p, a.baseRead(p)) } catch (_: Exception) { null } } }
                        keep.second.forEach { p -> say("s", "↩ पिछली बार की गलती हटाई: $p नहीं हटेगी (अभी भी इस्तेमाल हो रही है) — सिर्फ़ ज़रूरी कोड बदलेगा") }
                        keep.first.forEach { (p, content) -> files.stage(p, content) }
                        val shown = Shown()
                        team = SevenTeam(Ai(ai, Prefs.coderLightModel(c), CoderAi.forStrong(c, ai)).scoped(Prefs.coderStrongScope(c)).lite(Prefs.coderLiteSide(c)), files, Git(a, task, c, resume?.backup.orEmpty()).also { hands = it }, full = true, aiResult = true, fast = true, web = com.dk.assistant.backend.OwnerWeb.forTeam(c), ev = teamEvents(c, shown)).also { shown.team = it }
                        // "आगे करो": टीम कहाँ तक पहुँची थी - वहीं से (पूरे हुए हिस्से दोबारा नहीं)
                        team.resumeFrom = TeamProgress.parse(resume?.team)
                        if (approved != null) team.onProgress = { p -> val j = p.json(); CoderHistory.updateCheckpoint(c) { it.copy(team = j) } }
                    } else {
                        say("s", "📝 नॉर्मल मोड" + when {
                            wantNormal -> " (आपने चुना)"
                            !token -> " (GitHub नहीं जुड़ा)"
                            else -> " (कोई रिपो नहीं चुना — ऊपर \"रिपो\" से चुनें तो GitHub मोड)"
                        } + " — गिट एजेंट बंद; रिव्यू, टेस्ट, डिबग वही। कोड फ़ाइल-नाम के साथ मिलेगा।")
                        val start = LinkedHashMap(CoderSession.normalFiles).apply { putAll(Seven.filesFromMessage(task)) }
                        if (start.isNotEmpty()) say("s", "फ़ाइलें: " + start.keys.joinToString())
                        val shown = Shown()
                        team = SevenTeam(Ai(ai, Prefs.coderLightModel(c), CoderAi.forStrong(c, ai)).scoped(Prefs.coderStrongScope(c)).lite(Prefs.coderLiteSide(c)), MemoryFiles(start), null, full = true, aiResult = true, fast = true, web = com.dk.assistant.backend.OwnerWeb.forTeam(c), ev = teamEvents(c, shown, sound = false)).also { shown.team = it }
                    }
                    team.media = allMedia
                    team.inbox = CoderSession.inbox
                    // 21 दिसंबर 2026: अब सिर्फ़ एक-दिमाग वाला कोडर - पुराना 7-एजेंट रास्ता कोड से हटाया
                    // 8 दिसंबर 2026 (मालिक: "हर बदलाव एक किफ़ायती मोड switch के पीछे"): Settings → कोडिंग एजेंट → किफ़ायती मोड
                    val eco = Prefs.coderEco(c)
                    CoderEco.on = eco; CoderEco.small = false
                    team.eco = eco
                    if (eco) {
                        team.memFrom = resume?.mem.orEmpty()
                        team.onMem = { m -> CoderHistory.updateCheckpoint(c) { it.copy(mem = m) } }
                    }
                    var runTask = workTask + issueExtra
                    if (approved == null) {
                        // चरण 1: सिर्फ़ समझ (कोई branch / बदलाव नहीं) - user को दिखाकर "हाँ" का इंतज़ार
                        var ask = task + issueExtra
                        var u = team.understand(ask)
                        // नवंबर 2026: समझते समय user ने इसी काम में कुछ जोड़ा = उसे मिलाकर एक बार फिर समझो (मंज़ूरी पूरी बात पर)
                        val added = if (u.answer.isBlank() && u.kind != Seven.Kind.STATUS) CoderSession.inbox.drain() else emptyList()
                        if (added.isNotEmpty()) {
                            ask = ask + "\n\n" + FollowUp.forAi(added)
                            say("s", "📩 आपकी नई बात भी समझ में जोड़ रहा हूँ…")
                            u = team.understand(ask)
                        }
                        if (u.answer.isNotBlank()) { say("d", u.answer); return@work }
                        // मैनेजर: रिपो / PR / काम की हालत का सवाल → जाँचकर्ता (कोड नहीं छूता, मंज़ूरी की ज़रूरत नहीं)
                        if (u.kind == Seven.Kind.STATUS) { inspect(c, task); return@work }
                        // 14 नवंबर 2026 (मालिक: "पहले PR जाँच दिखाता है, फिर छोड़ देता है - पहले मेरी बात समझे, मुझे बताए, मेरी हाँ के बाद काम"):
                        // जड़: (1) एक-दिमाग मोड (default) में SoloStart साफ़ काम पर "हाँ" पूछे बिना शुरू कर देता था,
                        // (2) समझ दिखाने से पहले ही रिपो/PR जाँच का संदेश आता था. अब: पहले सिर्फ़ समझ + बटन/popup, PR जाँच हाँ के बाद.
                        if (CoderConfirm.autoStart(true, u.needsAnswer, task)) {
                            // नवंबर 2026 (मालिक: "जो काम दूँ, तुरंत करे"): काम साफ़ है (कोई सवाल नहीं) = "हाँ" का इंतज़ार नहीं.
                            // main फिर भी अछूता: नई branch + PR, और merge सिर्फ़ आपकी हाँ से
                            // 21 दिसंबर 2026 (मालिक: "क्या समझा, कैसे समझा - step by step, आसान भाषा में"): पूरी समझ (क्या चाहिए, क्या बदलेगा, कैसे करेंगे) दिखाकर तुरंत शुरू
                            say("s", "✅ काम साफ़ समझ आया — बिना रुके शुरू कर रहा हूँ:\n" + CoderConfirm.startNote(u.hindi(), u.understood.ifBlank { u.brief }))
                            CoderHistory.saveCheckpoint(c, CoderHistory.Checkpoint(CoderHistory.current, ask, u, "run", normal, repo, Prefs.ghBranch(c)))
                            if (d.mode == Seven.Mode.GITHUB) team.onProgress = { p -> val j = p.json(); CoderHistory.updateCheckpoint(c) { it.copy(team = j) } }
                            approvedNow = u
                            runTask = ask
                        } else {
                        pending = Pending(ask, u, normal, allMedia)
                        // ऐप बंद होकर खुले तो भी यही समझ "हाँ" का इंतज़ार करे
                        CoderHistory.saveCheckpoint(c, CoderHistory.Checkpoint(CoderHistory.current, ask, u, "pending", normal, repo, Prefs.ghBranch(c)))
                        say("d", u.hindi())
                        CoderTeam.announce(c, if (u.needsAnswer) "कोडिंग टीम: एक सवाल है" else "कोडिंग टीम: आपकी मंज़ूरी चाहिए",
                            u.understood.ifBlank { u.brief }.take(120),
                            if (u.needsAnswer) "बॉस, काम शुरू करने से पहले एक बात साफ़ कीजिए: " + u.questions.first().take(200)
                            else "बॉस, मैंने काम ऐसे समझा: " + u.understood.ifBlank { u.brief }.take(220) + "। सही है तो हाँ बोलिए, वरना बताइए क्या बदलना है।", kind = CoderSound.WAIT)
                        return@work
                        }
                    }
                    // मंज़ूरी के बाद ही रिपो जाँच (खुले PR + इसी जगह का टकराव) - सिर्फ़ पढ़ना
                    val okU = approvedNow
                    if (okU != null && resume == null && d.mode == Seven.Mode.GITHUB && gh != null)
                        say("s", preCheck(gh, repo, okU, agent?.pr?.number, Prefs.ghBranch(c)))
                    val out = team.run(runTask, approvedNow)
                    // काम पूरा (या सिर्फ़ जवाब) = चौकी साफ़. नहीं हुआ = चौकी बची रहे, ताकि "आगे करो" वहीं से चले
                    finished = out.testOk == true || out.answerOnly
                    if (!finished) {
                        stopWhy = out.short.lines().firstOrNull { it.startsWith("वजह:") }?.removePrefix("वजह:")?.trim().orEmpty()
                            .ifBlank { "जाँच (build/tests) पास नहीं हुई" }
                        stopErr = TeamProgress.parse(CoderHistory.checkpoint(c)?.team)?.failLog?.lines()?.firstOrNull { it.contains("e: ") || it.contains("FAILED") || it.contains("Error") }?.take(400).orEmpty()
                    } else if (out.testOk == true && out.mode == Seven.Mode.GITHUB && agent?.pr != null) agent?.pr?.let { CoderTasks.prReady(c, it.number, it.url) }
                    if (out.answerOnly && out.report == SevenTeam.STATUS_ASK) { inspect(c, task); return@work }
                    if (out.answerOnly) { say("d", out.report); return@work }
                    // यूज़र को सिर्फ़ छोटी रिपोर्ट (हुआ/नहीं, API, वजह, हल). पूरी तकनीकी रिपोर्ट डिबग लॉग में
                    DKLog.d("कोडिंग टीम की पूरी रिपोर्ट:\n" + out.report)
                    say(if (out.testOk == true) "d" else "e", out.brief.ifBlank { out.short.ifBlank { out.report } })
                    if (out.mode == Seven.Mode.NORMAL) out.files.forEach { (p, content) ->
                        say("f", p + "\n" + (content ?: "(यह फ़ाइल हटानी है)"))
                        if (content != null) CoderSession.normalFiles[p] = content else CoderSession.normalFiles.remove(p)
                    }
                    val ok = out.testOk == true
                    // काम के साथ ही screenshot माँगा था = PR तैयार होते ही अपने-आप
                    if (ok && out.mode == Seven.Mode.GITHUB && Shots.mentions(task)) shotsFor(c)
                    CoderTeam.announce(c, if (ok) "कोडिंग टीम: काम पूरा" else "कोडिंग टीम: रुकी",
                        out.short.lines().firstOrNull { it.startsWith("वजह:") }?.removePrefix("वजह:")?.trim() ?: out.report.lines().getOrNull(1).orEmpty(),
                        if (ok && out.mode == Seven.Mode.GITHUB) "कोडिंग का काम पूरा हो गया, बॉस। टेस्ट पास हैं, PR आपकी मंज़ूरी का इंतज़ार कर रहा है। हाँ बोलें तो merge करके APK release कर दूँगा।"
                        else if (ok) "कोडिंग का काम पूरा हो गया, बॉस। कोड स्क्रीन पर फ़ाइल-नाम के साथ है।"
                        else "कोडिंग का काम पूरा नहीं हो पाया। कोडिंग स्क्रीन पर वजह और हल लिखा है। ठीक करके आगे करो बोलिए, वहीं से शुरू होगा।",
                        kind = if (ok) CoderSound.DONE else CoderSound.WAIT)
                } }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                stopWhy = "एक अंदर का कदम तय समय में पूरा नहीं हुआ"; stopErr = e.message.orEmpty().ifBlank { "Timeout" }
                say("e", ShortReport.text(null, "एक अंदर का कदम तय समय में पूरा नहीं हुआ"))
            } catch (e: kotlinx.coroutines.CancellationException) {
                stopWhy = "काम रोक दिया गया (आपने रोका या ऐप/फ़ोन ने बंद किया)"
                say("e", ShortReport.text(null, "काम रोक दिया"))
            } catch (e: Exception) {
                val raw = e.message ?: e.javaClass.simpleName
                stopErr = "${e.javaClass.simpleName}: $raw".take(600)
                stopWhy = if (raw.contains("limit", true) || raw.contains("quota", true) || raw.contains("429")) "AI की API सीमा खत्म हुई" else "गलती आई"
                DKLog.d("कोडिंग टीम रुकी: ${e.javaClass.simpleName}: $raw\n" + android.util.Log.getStackTraceString(e).take(3000))
                say("e", ShortReport.text(false, raw))
            } catch (e: OutOfMemoryError) {
                // 2 दिसंबर 2026: पहले यह Error किसी catch में नहीं आती थी → main thread पर uncaught → ऐप बंद होकर फिर खुलता था
                SevenSymbols.clearCache()
                DKLog.d("कोडिंग टीम: memory खत्म (OutOfMemoryError) - काम रोका, ऐप चालू")
                stopWhy = "फ़ोन की memory कम पड़ गई"; stopErr = "OutOfMemoryError"
                say("e", ShortReport.text(false, "फ़ोन की memory कम पड़ गई (रिपो बहुत बड़ा) — काम रोका, ऐप बंद नहीं हुआ। \"वहीं से आगे\" दबाएँ।"))
            } catch (e: Throwable) {
                stopWhy = "अनचाही गलती"; stopErr = "${e.javaClass.simpleName}: ${e.message.orEmpty().take(400)}"
                DKLog.d("कोडिंग टीम में अनचाही गलती: ${e.javaClass.simpleName}: ${e.message}\n" + android.util.Log.getStackTraceString(e).take(3000))
                say("e", ShortReport.text(false, "${e.javaClass.simpleName}: ${e.message.orEmpty().take(200)}"))
            } finally {
                SevenSymbols.clearCache()
                // पूरा हुआ (पास/फ़ेल की रिपोर्ट) = चौकी साफ़. बीच में रुका = "pause" (बटन से आगे). मंज़ूरी का इंतज़ार = वही रहे
                withContext(NonCancellable) {
                    val k = if (approvedNow != null) CoderHistory.checkpoint(c) else null
                    // 7 दिसंबर 2026: फ़ोन का रिकॉर्ड - रुकने का कारण (कहाँ, क्यों, असली गलती) और अगला कदम उसी पल
                    val lastOut = CoderSession.lines.lastOrNull { it.role == "d" || it.role == "e" }
                    val recStop = {
                        val step = CoderTasks.active(c)?.step.orEmpty()
                        val left = TeamProgress.parse(CoderHistory.checkpoint(c)?.team)?.hindi().orEmpty()
                        CoderTasks.stopped(c, step, stopWhy.ifBlank { lastOut?.text.orEmpty().lines().firstOrNull { it.isNotBlank() }.orEmpty().take(200).ifBlank { "काम बीच में रुका" } },
                            stopErr.ifBlank { if (lastOut?.role == "e") lastOut.text.take(400) else "" },
                            if (left.isNotBlank() && left != "शुरुआत से") "\"आगे करो\" बोलें — $left" else "")
                    }
                    when {
                        finished && CoderTasks.active(c)?.status == CoderTaskRules.St.PR_READY -> Unit   // PR मंज़ूरी का इंतज़ार: merge पर हटेगा
                        finished -> CoderTasks.finished(c)
                        approvedNow == null && pending != null -> Unit                                    // समझ "हाँ" के इंतज़ार में (चौकी से लिखा)
                        approvedNow == null && stopWhy.isBlank() && stopErr.isBlank() && lastOut?.role != "e" -> CoderTasks.finished(c)   // सिर्फ़ जवाब/जाँच
                        approvedNow == null || k == null || k.stage == "pending" -> recStop()
                        else -> Unit
                    }
                    if (k != null && k.stage != "pending") {
                        if (finished) CoderHistory.clearCheckpoint(c)
                        else {
                            // टीम की याद (team) वाले बाकी बदलाव पहले लिखे जा चुके हों, उसके बाद ही "pause" (क्रम से, पुरानी चौकी से न ढके)
                            val last = CoderSession.lines.lastOrNull { it.role == "s" }?.text.orEmpty().take(300)
                            // चौकी "pause" लिखने के बाद ही रिकॉर्ड में असली वजह (वरना चौकी वाली छोटी लाइन उसे ढक दे)
                            CoderHistory.updateCheckpoint(c, after = recStop) { if (it.stage == "pending") it else it.copy(stage = "pause", last = last) }
                        }
                    }
                }
                // नवंबर 2026: कैसे भी ख़त्म हो (पास / fail / रोका) - codespace बंद, फ़्री घंटे न जलें
                hands?.let { h -> withContext(NonCancellable + Dispatchers.IO) { try { h.close() } catch (e: Exception) { Quiet.note(e); DKLog.d("Coder: codespace बंद नहीं हुआ: ${e.message}") } } }
                agent?.let { a ->
                    a.draftPr = false; a.prLater = false
                    withContext(NonCancellable) { try { a.dropEmptyBranch() } catch (e: Exception) { Quiet.note(e); DKLog.d("Coder: खाली branch नहीं हटी: ${e.message}") } }
                }
            }
        }
    }

    /**
     * ऐप दोबारा खुली / "वहीं से आगे" दबाया: चौकी वाला काम उसी branch, PR और बचे बदलावों से आगे.
     * @return null = शुरू हो गया, वरना वजह
     */
    fun resume(ctx: Context, auto: Boolean): String? {
        val c = ctx.applicationContext
        CoderHistory.init(c)
        val k = CoderHistory.checkpoint(c) ?: return "कोई रुका हुआ काम नहीं"
        if (CoderSession.busy) return "अभी एक काम चल रहा है"
        if (k.rec.isNotBlank()) CoderTasks.setActive(c, k.rec)   // 7 दिसंबर 2026: बातें उसी काम के रिकॉर्ड में
        if (!Prefs.coderOn(c)) return "कोडिंग एजेंट बंद है — Settings में चालू करें"
        val ai = CoderAi.fromPrefs(c) ?: return "कोडिंग एजेंट की AI key नहीं — Settings → AI दिमाग → कोडिंग एजेंट में डालें"
        if (k.stage == "pending") {
            // मंज़ूरी का इंतज़ार वापस (फ़ोटो/वीडियो नहीं बचते, उनका लिखा विवरण समझ में है)
            pending = Pending(k.task, k.u, k.normal)
            return null
        }
        // उसी बातचीत (धागे) में आगे
        if (k.thread.isNotBlank() && k.thread != CoderHistory.current) {
            val l = CoderHistory.open(c, k.thread)
            CoderSession.lines.clear(); CoderSession.lines.addAll(l)
        }
        CoderHistory.saveCheckpoint(c, k.copy(stage = "run", tries = k.tries + if (auto) 1 else 0))
        say("s", if (auto) "↩ ऐप बंद होने से काम बीच में रुका था — वहीं से अपने-आप आगे बढ़ा रहा हूँ" else "↩ रुका हुआ काम वहीं से आगे बढ़ा रहा हूँ")
        launchTeam(c, ai, k.task, k.u, k.normal, emptyList(), k)
        CoderSession.listener?.invoke()
        return null
    }

    /**
     * ऐप/स्क्रीन खुली: चौकी देखो. मंज़ूरी वाली समझ = इंतज़ार वापस; चलते-चलते ऐप बंद हुई थी = अपने-आप आगे (3 बार तक);
     * गलती/limit/रोकने से रुका = कुछ नहीं (स्क्रीन पर "वहीं से आगे" बटन)
     */
    fun reopen(ctx: Context) {
        val c = ctx.applicationContext
        CoderHistory.init(c)
        val k = CoderHistory.checkpoint(c)
        when (CoderHistory.Logic.onReopen(k, CoderSession.busy)) {
            "wait" -> if (pending == null && k != null) pending = Pending(k.task, k.u, k.normal)
            "auto" -> resume(c, auto = true)
        }
    }

    /** रुका काम छोड़ दें (branch/PR GitHub पर जैसे हैं वैसे रहते हैं) */
    /**
     * 15 नवंबर 2026: "आगे करो" पर checkpoint के बदलाव वापस लाते समय - जो "फ़ाइल हटाओ" [blocked] रोके (फ़ाइल अभी इस्तेमाल है), वे छोड़ो.
     * @return (वापस लाने वाले बदलाव, छोड़ी गई फ़ाइलें)
     */
    internal suspend fun resumeDeleteBlocked(staged: Map<String, String?>, blocked: suspend (String) -> String?): Pair<Map<String, String?>, List<String>> {
        val keep = LinkedHashMap<String, String?>(); val dropped = ArrayList<String>()
        for ((p, c) in staged) if (c == null && blocked(p) != null) dropped.add(p) else keep[p] = c
        return keep to dropped
    }

    fun dropResume(ctx: Context) {
        CoderHistory.clearCheckpoint(ctx.applicationContext)
        CoderTasks.cancel(ctx.applicationContext)   // 7 दिसंबर 2026: छोड़ा = रद्द = रिकॉर्ड हटाओ
        pending = null
    }

    /**
     * 7 दिसंबर 2026 (मालिक: "आगे करो पर बताओ काम क्या था, कितना हुआ, कहाँ और क्यों रुका, अब क्या करोगे - फिर उसी चरण से").
     * फ़ोन के रिकॉर्ड वाला काम: उसकी अपनी चौकी वापस (कोई दूसरा काम उसे मिटा चुका हो तब भी) → [resume]. [extra] = मालिक की नई बात (इसी काम में).
     */
    private fun resumeRec(c: Context, r0: CoderTaskRules.Rec, extra: String?, fromVoice: Boolean): String? {
        val r = CoderTasks.get(c, r0.id) ?: r0
        CoderTasks.setActive(c, r.id); CoderTasks.touch(c, r.id)
        say("s", CoderTaskRules.summary(r))
        val k = CoderHistory.Logic.ck(r.ck)?.copy(rec = r.id)
        val phase = TeamProgress.parse(k?.team)?.phase ?: TeamProgress.NONE
        // PR तैयार (मंज़ूरी का इंतज़ार) और कोई नई बात नहीं = उसी PR की जाँच, सब पास तो merge के लिए पूछना
        if (extra == null && r.status == CoderTaskRules.St.PR_READY && r.prNum > 0 && (k == null || phase >= TeamProgress.PASSED))
            return RepoDoctorRunner.scan(c, focus = r.prNum, mergeNow = false)
        if (k != null) {
            val k2 = if (extra != null) k.copy(task = CoderHistory.Logic.withoutResumeNote(k.task) + "\n\n" + FollowUp.forAi(listOf(extra))) else k
            if (k2.stage == "pending") {
                // समझ "हाँ" के इंतज़ार में रुकी थी: वही समझ वापस (नई बात हो तो उसे सुधार मानकर दोबारा समझो)
                pending = Pending(k.task, k.u, k.normal)
                CoderHistory.saveCheckpoint(c, k)
                if (extra != null) { freshNext = true; return start(c, extra, fromVoice) }
                say("d", k.u.hindi()); CoderSession.listener?.invoke(); return null
            }
            CoderHistory.saveCheckpoint(c, k2.copy(stage = "pause"))
            return resume(c, auto = false)
        }
        // चौकी नहीं (समझ बनने से पहले ही रुका): उसी रिकॉर्ड में, उसी मूल निर्देश से (पुरानी बातचीत साथ)
        if (!Prefs.coderOn(c)) return "कोडिंग एजेंट बंद है — Settings में चालू करें"
        val ai = CoderAi.fromPrefs(c) ?: return "कोडिंग एजेंट की AI key नहीं — Settings → AI दिमाग → कोडिंग एजेंट में डालें"
        pending = null
        val task = r.instruction + (extra?.let { "\n\n" + FollowUp.forAi(listOf(it)) }.orEmpty()) + CoderTaskRules.chatNote(r)
        launchTeam(c, ai, task, null, false, emptyList(), null)
        CoderSession.listener?.invoke()
        return null
    }

}
