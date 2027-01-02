package com.dk.assistant

import com.dk.assistant.worklog.WorkLog as WL
import com.dk.assistant.worklog.WorkLogCore as WLC
import com.dk.assistant.GeminiLive.Companion.AGENT_WAIT_MS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

// GeminiLive का हिस्सा: फ़ोन के काम और कामों की कतार (एक के बाद एक काम, WhatsApp, बीच में सवाल).
// यह code पहले GeminiLive.kt में था; सिर्फ़ जगह बदली है, व्यवहार वही (extension functions, वही state GeminiLive में)।

internal suspend fun GeminiLive.phoneTask(given: String): String {
    // 30 नवंबर 2026: Gemini ने "इंस्टॉल" छोड़कर सिर्फ़ "Play Store खोलो" भेजा = आपकी अपनी बात से काम ([SiteWork.liveGoal])
    val req = SiteWork.liveGoal(given, turnUser.ifBlank { DKState.lastUser })
    if (req != given) log("phone_task: Gemini ने \"${given.take(30)}\" भेजा - आपकी बात \"${req.take(40)}\" (Play Store से इंस्टॉल) से काम")
    // 30 नवंबर 2026 (मालिक): "सब काम रोक दो" = कतार हो या न हो, हर चलता काम तुरंत बंद (कुछ नया शुरू नहीं)
    // 15 दिसंबर 2026: काम चलते समय (या अभी-अभी रोका) Gemini ने सिर्फ़ "रुको" भेजा = रोको, "रुको" नाम का नया काम नहीं
    if (StopAll.quick(req, StopAll.busy(svc) || StopAll.showing(StopAll.stoppedAt, System.currentTimeMillis()))) {
        // 28 दिसंबर 2026 (issue #763: "सब रोक" पर Gemini ने phone_task दो बार भेजा, "DK की आवाज़ नहीं आई"): अभी-अभी सब रोका था और
        // कुछ नया चल भी नहीं रहा = दोबारा StopAll.now नहीं (वह DK का बोलना भी बंद करता है - पहले वाले "रोक दिए" जवाब की आवाज़ कटती थी)
        if (StopAll.again(StopAll.stoppedAt, System.currentTimeMillis(), StopAll.busy(svc))) { log("सब काम रोको: अभी-अभी रोका था - दोबारा नहीं"); return StopAll.NOTE }
        StopAll.now(svc, "phone_task: \"${req.take(24)}\"", kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]); return StopAll.NOTE
    }
    // 4 दिसंबर 2026: चलता फ़ोन-काम मालिक से जवाब माँग रहा है और Gemini ने जवाब phone_task में भेजा = वही जवाब (नया काम नहीं)
    ownerAnswer?.takeIf { !it.isCompleted }?.let { it.complete(req); log("phone_task = चलते काम के सवाल का जवाब"); return OwnerAsk.TOOK_NOTE }
    // 15 दिसंबर 2026 (मालिक: "असफल काम के लिए पूछो कि दोबारा करूँ"): सार के बाद "हाँ" = सिर्फ़ नहीं हुए काम फिर से, उसी कतार से
    if (taskQueue?.running != true && againItems.isNotEmpty() && System.currentTimeMillis() - againAt < AGAIN_MS &&
        (req.trim() == TaskChain.AGAIN_YES || TaskChain.isYes(req))) {
        val again = againItems; againItems = emptyList()
        log("कतार: नहीं हुए ${again.size} काम दोबारा")
        return startQueue(again)
    }
    val running = taskQueue?.takeIf { it.running }
    if (running != null) {
        if (TaskQueue.isStop(req)) { com.dk.assistant.agent.master.DkMaster.stopped(svc, req); stopQueue("phone_task: \"${req.take(20)}\""); return TaskQueue.stoppedNote() }
        // कतार ने सवाल पूछा था और Gemini ने जवाब phone_task में भेज दिया - वही जवाब
        if (running.asking) { queueAnswer?.complete(req); return "QUEUE_OK: the phone took this as the answer to its question. Say only \"ठीक है\" - no tool call." }
        // काम के बीच नया काम = कतार के आख़िर में
        val n = running.add(queueExpand(req).ifEmpty { listOf(TaskQueue.Item(req, "other")) })
        log("कतार: नया काम आख़िर में जोड़ा (\"${req.take(30)}\", अब $n बाक़ी)")
        return TaskQueue.addedNote(n)
    }
    // 2 जनवरी 2027 (मालिक): फ़ोन का काम चल रहा + बीच में दूसरा काम = पहले पूछो "पहले ये करूँ या अभी वाला पूरा करके?" ([cutIn])
    cutIn(req)?.let { return it }
    // 21 नवंबर 2026 (मालिक): "DK स्कैन खोलो" Gemini ने phone_task में भेजा = DK लेंस ही (ऐप नहीं खोलना). बिना बोले पीछे वाला
    LensCmd.parse(req)?.let { c ->
        log("DK स्कैन: phone_task से कैमरा (${LensCmd.facing(c)}, on=${c.on})")
        // 23 नवंबर 2026 (मालिक: निजता): कैमरा चालू = पहले "क्या मैं ये देखूँ?" ([PrivacyGate])
        // 28 नवंबर 2026 (मालिक: "DK लेंस ओपन करो बोलूँ तो तुरंत खोले, बार-बार मत पूछे"): लेंस खोलने की बात खुद यही हुक्म है
        if (!PrivacyGate.lensSaid(req) && !PrivacyGate.lensSaid(DKState.lastUser.trimEnd('…')))
            PrivacyGate.gate("camera", JSONObject().put("on", c.on))?.let { ask -> PrivacyGate.onTap = { _, _, yes -> pushNote(privacyTapNote("camera", yes)) }; return ask }
        return LiveVision.setCamera(svc, c.on, LensCmd.facing(c))
    }
    // 9 दिसंबर 2026: Gemini ने दाम-तुलना / Instagram रिप्लाई की बात छोटी कर दी (दुकान / गिनती छूटी) = आपकी अपनी बात से
    val src = userFor(req).takeIf { u -> PriceCompare.parse(req) == null && IgReply.count(req) == null && TaskQueueExtras.onlyExtra(u) } ?: req
    if (src != req) log("phone_task: दाम-तुलना / Instagram रिप्लाई - आपकी पूरी बात \"${src.take(40)}\" से")
    // 15 दिसंबर 2026 (मालिक: "पूरी बात को AI से काम-सूची में बँटवाओ"): कई हुक्म = AI योजनाकार ([TaskChain]); AI न चले / कम काम दे = फ़ोन वाला बँटवारा
    // 31 दिसंबर 2026 (मालिक: "ब्लिंकिट खोलकर डाइट कोक सर्च तो करता है, कार्ट में ऐड नहीं"): एक ही ऐप / वेबसाइट के अंदर का
    // सिलसिला (खोलो -> सर्च -> कार्ट / फॉर्म / टिकट) = AI योजनाकार से टुकड़े नहीं - पूरी बात एक ही एजेंट को ([WorkFlow.oneFlow])
    // 2 जनवरी 2027 (मालिक, वीडियो): जुड़े हुए कई कदम (WhatsApp से logo -> Lovable पर वेबसाइट -> publish -> link WhatsApp पर) = मिशन -
    // कतार के आज़ाद टुकड़े नहीं (एक का नतीजा अगले तक नहीं पहुँचता था); पूरा मिशन AgentRunner में, आख़िर में रिपोर्ट ([missionTask])
    if (com.dk.assistant.agentic.Mission.detect(src) && PriceCompare.parse(src) == null && IgReply.count(src) == null) {
        log("phone_task: मिशन (जुड़े हुए कई कदम) - \"${src.take(50)}\"")
        return missionTask(src)
    }
    if (com.dk.assistant.agentic.WorkFlow.oneFlow(src) && PriceCompare.parse(src) == null && IgReply.count(src) == null) {
        log("phone_task: एक ही ऐप / साइट का पूरा काम - टुकड़े नहीं, एक एजेंट: \"${src.take(50)}\"")
        return SpeedReport.track("Live: $src", trace.speechEndAt) { phoneTaskOne(src) }
    }
    val items = planItems(src, queueExpand(src))
    // 9 दिसंबर 2026 (मालिक): अकेली "दाम की तुलना" (वेबसाइट / बैकएंड से) = कोई ऐप नहीं, इंटरनेट खोज से तुरंत
    if (items.isNotEmpty() && items.all { PriceCompare.isWeb(it) }) return if (PriceGate.fresh(src)) priceWebNow(items) else "QUEUE_OK: already running. Say nothing more - no tool call."
    // अकेली दाम-तुलना (ऐप से) / Instagram रिप्लाई = एक दुकान / एक कमेंट एक काम, कतार से एक-एक करके
    if (items.isNotEmpty() && items.all { PriceCompare.isShopItem(it) || IgReply.isItem(it) })
        return if (PriceGate.fresh(src)) startQueue(items) else "QUEUE_OK: already running. Say nothing more - no tool call."
    // 22 नवंबर 2026 (मालिक): 3, 5, 10, 20 - कितने भी काम; समझदारी वाला क्रम (तुरंत वाले पहले, गाना आख़िर में)
    if (items.size >= 2) return startQueue(TaskQueue.plan(items, req).also { p ->
        if (p != items) log("कतार क्रम बदला: " + p.joinToString(" > ") { it.domain })
    })
    return SpeedReport.track("Live: $req", trace.speechEndAt) { phoneTaskOne(req) }
}

/**
 * 22 नवंबर 2026 (मालिक: "जो काम पहले हो सकता है वही पहले, बाक़ी बाद में; जितना बोला उतना ही"): [MultiGate] का फ़ैसला.
 * runTools में call शुरू होने से पहले (साथ-साथ आई calls भी एक ही बार कतार बनाएँ).
 */
internal fun GeminiLive.multiRoute(name: String, args: JSONObject): Pair<String, JSONObject> {
    if (!MultiGate.work(name, args.optString("action"))) return name to args
    val user = userFor(args.optString("request"))
    val now = System.currentTimeMillis()
    val p = synchronized(multiLock) {
        MultiGate.decide(name, args.optString("action"), args.optString("request"), user, multiUser, multiAt, now).also {
            if (it.act == MultiGate.Act.LEAD) { multiUser = user; multiAt = now }
        }
    }
    return when (p.act) {
        MultiGate.Act.PASS -> name to args
        MultiGate.Act.DUP -> {
            // 9 दिसंबर 2026: कतार में यह काम है ही नहीं (बाँटते समय छूटा) = चुपचाप गायब नहीं - phone_task से कतार के आख़िर में
            val req = args.optString("request").trim()
            val q = taskQueue?.takeIf { it.running }
            if (name == "phone_task" && req.isNotEmpty() && q != null && !MultiGate.covered(req, q.texts())) {
                log("कतार: \"${req.take(30)}\" कतार में नहीं था - आख़िर में जोड़ रहा हूँ"); name to args
            } else { log("कतार: $name उसी बात का काम - पहले से कतार में, दोबारा नहीं"); MultiGate.DUP_TOOL to JSONObject() }
        }
        MultiGate.Act.LEAD -> {
            if (name != "phone_task" || p.request != args.optString("request").trim()) log("कतार: Gemini ने \"${args.optString("request").ifBlank { args.optString("action") }.take(30)}\" भेजा - आपकी पूरी बात (${MultiGate.userItems(user).size} काम) समझदार क्रम से")
            "phone_task" to JSONObject().put("request", p.request)
        }
    }
}

/**
 * 1 जनवरी 2027 (मालिक: "डाइट कोक ऐड हुआ, उसी टाइम बोला Red Bull भी ऐड करो - नहीं किया"): जड़ - [turnUser] पिछली बारी का text
 * रहता है जब तक नई बात का caption न आए; Gemini का नया काम तुरंत आया तो पुरानी बात से फ़ैसला होता था (कतार = "पहले से है",
 * नया काम गिरा / पुराना दोबारा). अब आपकी लाइन तभी, जब Gemini के काम के ख़ास शब्द उसमें हों; वरना Gemini का काम ही.
 */
internal fun GeminiLive.userFor(req: String): String {
    val u = turnUser.trim().ifBlank { lastUserLine.trim() }
    return if (req.isBlank() || u.isBlank() || MultiGate.covered(req, listOf(u))) u else req.trim()
}

/** "हाँ, दोबारा करो" कब तक माना जाए (सार के बाद) */
internal const val AGAIN_MS = 120_000L

/**
 * 15 दिसंबर 2026: योजनाकार - कई हुक्म हों तो AI से काम-सूची ([TaskChain.AI_SYSTEM]), [TaskChain.AI_WAIT_MS] तक;
 * AI ने कम / गड़बड़ दिया = फ़ोन वाला [local] (पहले जैसा). दाम-तुलना / Instagram रिप्लाई = हमेशा [local].
 */
internal suspend fun GeminiLive.planItems(src: String, local: List<TaskQueue.Item>): List<TaskQueue.Item> {
    if (!TaskChain.looksMulti(src) || local.any { PriceCompare.isShopItem(it) || IgReply.isItem(it) }) return local
    val t0 = System.currentTimeMillis()
    val raw = try { withTimeoutOrNull(TaskChain.AI_WAIT_MS) { BrainManager(svc).quickText(TaskChain.AI_SYSTEM, TaskChain.aiPrompt(src)) } }
        catch (e: CancellationException) { throw e } catch (e: Exception) { Quiet.note(e); null }
    val ai = TaskChain.parseAi(raw)
    val out = TaskChain.choose(local, ai)
    log("योजनाकार: AI ${ai?.size ?: "नहीं चला"} काम, फ़ोन ${local.size} काम -> ${if (out === local) "फ़ोन वाला" else "AI वाला"} (${System.currentTimeMillis() - t0} ms)")
    return out
}

/** कोशिश [attempt] (1 = सीधा, 2 = स्क्रीन टैप, 3 = खोज कर) + जाँच: फ़ोन की असली हालत न दिखे = "हुआ" नहीं */
internal suspend fun GeminiLive.chainOne(item: TaskQueue.Item, attempt: Int, why: String): String {
    // 21 दिसंबर 2026 (मालिक: "DK वर्क लॉग"): कतार के हर काम की हर कोशिश + जाँच का नतीजा
    fun wl(r: String, check: String = ""): String {
        val o = TaskQueue.outcome(r)
        WL.note(WLC.QUEUE, "काम ${attempt}/${TaskChain.MAX_TRIES}", "\"${item.text.take(60)}\" (${TaskChain.method(attempt).hi})" +
            (if (why.isNotBlank()) " • पिछली बार क्यों नहीं: ${why.take(80)}" else "") + (if (check.isNotBlank()) " • जाँच: $check" else "") +
            " -> ${o.needsUser?.let { "आपसे पूछा: $it" } ?: r.take(140)}", if (o.needsUser != null) null else o.ok)
        return r
    }
    val snap = TaskVerify.before(svc)
    val raw = if (attempt <= 1) runQueued(item) else {
        try { svc.perform(JSONObject().put("type", "home")) } catch (e: CancellationException) { throw e } catch (e: Exception) { Quiet.note(e) }
        delay(700)
        agentQueued(item.text, (TaskChain.retryNote(item, attempt, why) + DoneTasks.contextFor(svc)).trim(), TaskQueue.queueWaitMs(item.text))
    }
    if (taskQueue?.stopped == true || !TaskVerify.checks(item)) return wl(raw)
    val o = TaskQueue.outcome(raw)
    if (o.needsUser != null) return wl(raw)
    // 2 जनवरी 2027 (मालिक: "Maps में रास्ता आए तो रुके, Start दबाए, जाँचे - तभी अगला काम"): नेविगेशन वाला Maps काम = लोड होने तक रुको,
    // Directions / Start ख़ुद दबाओ, नेविगेशन का पर्दा दिखे तब जाँच ([MapsGo]). न दिखे = जाँच FAIL -> दूसरा तरीका (कतार की कोशिश 2 / 3)
    if (item.domain == "maps" && MapsStart.wantsStart(item.text)) {
        val started = try { MapsGo.ensure(svc) { log(it) } } catch (e: CancellationException) { throw e } catch (e: Exception) { Quiet.note(e); false }
        log("Maps Start: \"${item.text.take(30)}\" (कोशिश $attempt) -> ${if (started) "नेविगेशन चालू" else "शुरू नहीं दिखा"}")
        if (taskQueue?.stopped == true) return wl(raw)
    }
    val c = TaskVerify.check(svc, item, snap)
    val out = TaskChain.apply(raw, o.ok, c)
    log("जाँच: \"${item.text.take(30)}\" (कोशिश $attempt) -> ${c.verdict}${if (c.proof.isBlank()) "" else " - " + c.proof}")
    return wl(out, "${c.verdict}${if (c.proof.isBlank()) "" else " - " + c.proof}")
}

internal fun GeminiLive.startQueue(items: List<TaskQueue.Item>): String {
    val startedAt = System.currentTimeMillis()
    val wasResumed = QueueSave.resumed
    QueueSave.resumed = false
    if (!wasResumed) QueueSave.tries = 0
    var self: TaskRunQueue? = null
    val q = TaskRunQueue(
        runOne = { chainOne(it, 1, "") },
        prepare = { prev, next, prevOk -> queuePrepare(prev, next, prevOk) },
        ask = { queueAsk(it) },
        log = { log(it) },
        onStep = { n, total, item ->
            val a = self?.attempt ?: 1
            TaskStatus.step(TaskQueue.STATUS_KEY, TaskQueue.stepLine(n, total, item) + if (a > 1) " • कोशिश $a/${TaskChain.MAX_TRIES} (${TaskChain.method(a).hi})" else "")
        },
        // 7 दिसंबर 2026 (चरण 6a): ऐप बंद हुआ तो दोबारा खुलने पर "आगे करूँ?"; 15 दिसंबर 2026: + हर काम की हालत (हुआ / नहीं हुआ)
        onLeft = { QueueSave.save(svc, it, self?.results?.toList().orEmpty()) },
        retry = { item, n, why -> chainOne(item, n, why) }
    )
    self = q
    WorkKeep.begin(svc)   // 15 दिसंबर 2026: स्क्रीन बंद / ऐप बदलने पर भी सेवा + CPU चालू (बैटरी की रोक से न रुके)
    log("योजना: " + TaskChain.plan(items).joinToString(" | ") { TaskChain.planLine(it) })
    QueueSave.live = true
    q.add(items)
    taskQueue = q
    val wq = WL.begin(svc, WLC.QUEUE, items.joinToString(" | ") { it.text.take(50) }, "DK Live • ${items.size} काम एक साथ")
    WL.note(WLC.QUEUE, "योजना", TaskChain.plan(items).joinToString(" | ") { TaskChain.planLine(it) })
    TeacherBoard.exitBlocked = { taskQueue?.running == true }
    log("कतार शुरू: ${items.size} काम - " + items.joinToString(" | ") { "${it.domain}:${it.text.take(25)}" })
    TaskStatus.start(TaskQueue.STATUS_KEY, "DK के ${items.size} काम", "DK task list (${items.size} tasks, one by one)",
        items.mapIndexed { i, it -> "${i + 1}) ${it.text.take(40)}" }.joinToString("  "))
    svc.scope.launch {
        // "रुको / बंद करो" - Gemini के भरोसे नहीं, फ़ोन ख़ुद सुनता है
        val watcher = launch {
            var seen = DKState.lastUserAt
            while (isActive) {
                delay(200)
                val at = DKState.lastUserAt
                if (at != seen && at > startedAt) {
                    seen = at
                    if (TaskQueue.isStop(DKState.lastUser.trimEnd('…'))) { stopQueue("यूज़र ने कहा \"${DKState.lastUser.take(20)}\""); break }
                }
            }
        }
        var cut = false
        try { q.runAll() } catch (e: CancellationException) { cut = true; Quiet.note(e) }
            catch (e: Exception) { log("कतार गड़बड़: ${e.message}") }
            finally { watcher.cancel(); QueueSave.live = false; WorkKeep.end() }
        // 7 दिसंबर 2026 (चरण 6a): पूरा हुआ / "रुको" = सहेजा काम मिटाओ; बीच में कटा (सेवा बंद) = रहने दो, अगली बार पूछेंगे
        if (!cut || q.stopped) { QueueSave.clear(svc); QueueSave.tries = 0 }
        // आख़िरी काम देखने / बताने वाला था (Instagram followers…) = होम पर लौटो; गाना / नेविगेशन / कॉल को नहीं छेड़ना
        q.results.lastOrNull()?.let { r ->
            if (!q.stopped && !cut && TaskQueue.homeAfter(r.item)) {
                try { svc.perform(JSONObject().put("type", "home")) } catch (e: Exception) { Quiet.note(e) }
                log("कतार: आख़िरी काम के बाद होम")
            }
        }
        val name = try { NameRule.bare(Prefs.userName(svc)).ifBlank { NameRule.bare(com.dk.assistant.dkai.ChatFresh.address(svc)) } } catch (e: Exception) { Quiet.note(e); "" }
        val halted = q.stopped || cut
        val summary = TaskQueueExtras.report(q.results, name, halted, q.left())   // 9 दिसंबर 2026: + दाम की तुलना / Instagram रिप्लाई (बाक़ी कतार = पुराना सार)
        val allOk = q.results.isNotEmpty() && q.results.all { it.ok } && !halted
        // 15 दिसंबर 2026 (मालिक: "असफल काम के लिए पूछो कि दोबारा करूँ या नहीं"): रोका नहीं + कुछ नहीं हुआ = आख़िर में एक सवाल
        val ask = if (halted) null else TaskChain.askAgain(q.results)
        if (ask != null) { againItems = q.results.filter { !it.ok }.map { it.item }; againAt = System.currentTimeMillis() }
        TaskStatus.end(TaskQueue.STATUS_KEY, when { halted -> TaskStatus.State.CANCELLED; allOk -> TaskStatus.State.DONE; else -> TaskStatus.State.NOT_DONE },
            summary + (ask?.let { " $it" } ?: ""))
        TaskChainUi.finish(q)   // 15 दिसंबर 2026: DK ऐप की चैट में आख़िरी ✅ / ❌ सूची कुछ देर
        if (taskQueue === q) taskQueue = null
        log("कतार ख़त्म: $summary")
        WL.said(WLC.QUEUE, summary)
        val bad = q.results.filter { !it.ok }.joinToString("; ") { "\"${it.item.text.take(40)}\"" }
        WL.end(WLC.QUEUE, wq, failReason = if (!halted && !allOk) "ये काम नहीं हुए: ${bad.ifBlank { "कोई काम नहीं चला" }}" else null,
            cancelled = halted)
        // 9 दिसंबर 2026: लंबी कतार के बाद मालिक बात कर रहा हो तो सार गायब न हो (पहले 45s बाद छोड़ देता = Gemini अंदाज़े से "कर दिया")
        // 15 दिसंबर 2026: DK लाइव बंद है (क्रैश के बाद अपने-आप आगे चली कतार) = फ़ोन की अपनी आवाज़ में सार
        if (stopped || !ready) {
            if (wasResumed) try { svc.speaker.speak(summary + (ask?.let { " $it" } ?: "")) } catch (e: Exception) { Quiet.note(e) }
            return@launch
        }
        if (!(waitQuiet(45_000) || waitQuiet(45_000) || waitQuiet(45_000))) { log("Gemini चुप नहीं हुआ (135s) - बीच बातचीत text नहीं भेजा; सार task_status में"); return@launch }
        if (stopped || !ready) return@launch
        visionNote(if (ask != null) TaskChain.againNote(summary, ask) else TaskQueueExtras.summaryNote(summary, TaskQueueExtras.details(q.results)), evidence = true)
    }
    return TaskQueue.startedNote(items)
}

internal fun GeminiLive.stopQueue(why: String) {
    val q = taskQueue ?: return
    if (q.stopped) return
    q.stop()
    log("कतार तुरंत रोकी: $why")
    queueAnswer?.complete("")
    try { if (agent.isBusy) agent.stop() } catch (e: Exception) { Quiet.note(e) }
    try { if (com.dk.assistant.agent.android.SocialAgent.busy()) com.dk.assistant.agent.android.SocialAgent.control(JSONObject().put("command", "cancel")) } catch (e: Exception) { Quiet.note(e) }
}

/** अगले काम से पहले फ़ोन ठीक हालत में: अगला काम स्क्रीन पर चलेगा (AI एजेंट) या पिछला अटका = होम */
internal suspend fun GeminiLive.queuePrepare(prev: TaskQueue.Item, next: TaskQueue.Item, prevOk: Boolean) {
    // 9 दिसंबर 2026: एक रिप्लाई के बाद अगला रिप्लाई = कमेंट वाली स्क्रीन वहीं (होम नहीं)
    if (IgReply.keepScreen(prev, next, prevOk)) { delay(600); return }
    val direct = next.kind == TaskQueue.Kind.WHATSAPP_SEND || MediaPick.quick(next.text) is MediaPick.Out.Go ||
        LiveFast.pick(next.text, Prefs.wakeWords(svc), svc.currentPackage()) != null
    if (!prevOk || !direct) {
        try { svc.perform(JSONObject().put("type", "home")) } catch (e: CancellationException) { throw e } catch (e: Exception) { Quiet.note(e) }
        log("कतार: \"${prev.text.take(20)}\" के बाद होम (${if (!prevOk) "पिछला अटका" else "अगला स्क्रीन पर"})")
        delay(800)
    } else delay(350)
}

/** कतार का एक काम - पूरा होने तक रुको (Gemini को 7 सेकंड वाला जवाब नहीं, यह पीछे चलता है) */
internal suspend fun GeminiLive.runQueued(item: TaskQueue.Item): String {
    if (PriceCompare.isShopItem(item)) return priceShop(item)
    if (IgReply.isItem(item)) return igReplyOne(item)
    if (item.kind == TaskQueue.Kind.WHATSAPP_SEND) return queueWhatsApp(item)
    // कतार में WhatsApp मैसेज phone_task वाले redirect में न फँसे - सीधे भेजो
    if (com.dk.assistant.agent.social.WaRoute.isWhatsAppSend(item.text)) {
        val (c, m) = TaskQueue.parseWa(item.text)
        if (c.isNotBlank() && m.isNotBlank()) return queueWhatsApp(item.copy(kind = TaskQueue.Kind.WHATSAPP_SEND, contact = c, message = m))
        return "NEEDS USER CHOICE (nothing was done yet): किसे और क्या मैसेज भेजूँ, सर?. Ask the user"
    }
    return SpeedReport.track("कतार: ${item.text}") { phoneTaskOne(item.text, queued = true) }
}

internal suspend fun GeminiLive.queueWhatsApp(item: TaskQueue.Item): String {
    val sa = com.dk.assistant.agent.android.SocialAgent
    val args = JSONObject().put("action", "send_message").put("contact", item.contact).put("message", item.message)
    val r = try { sa.start(svc, args, com.dk.assistant.agent.social.Platform.WHATSAPP) } catch (e: CancellationException) { throw e } catch (e: Exception) { return "FAILED: ${e.message}" }
    val o = try { JSONObject(r) } catch (_: Exception) { null }
    if (o == null || o.optString("status") == "error") {
        val code = o?.optString("error").orEmpty(); val msg = o?.optString("message").orEmpty().ifBlank { r.take(120) }
        log("कतार WhatsApp: $code $msg")
        return if (code.contains("contact") || code.contains("ambiguous") || code.contains("not_found") || code.contains("many"))
            "NEEDS USER CHOICE (nothing was done yet): $msg. Ask the user" else "FAILED: $msg"
    }
    val id = o.optString("task_id")
    // भेजने से पहले "हाँ" वाला सवाल SocialAgent के SYSTEM NOTE से Gemini पूछता है - तब तक रुको
    val rep = withTimeoutOrNull(150_000) {
        while (true) {
            val l = sa.lastReport
            if (l != null && (id.isBlank() || l.taskId == id) && l.status.finished) return@withTimeoutOrNull l
            if (taskQueue?.stopped == true) return@withTimeoutOrNull null
            delay(400)
        }
        @Suppress("UNREACHABLE_CODE") null
    }
    return when {
        rep == null -> "FAILED: timeout"
        rep.status == com.dk.assistant.agent.social.TaskStatus.COMPLETED || rep.status == com.dk.assistant.agent.social.TaskStatus.SUBMITTED_UNVERIFIED -> "DONE: ${rep.message}"
        rep.status == com.dk.assistant.agent.social.TaskStatus.CANCELLED -> "FAILED: cancel - ${rep.message}"
        else -> "FAILED: ${rep.message}"
    }
}

/** कतार का एक छोटा सवाल - Gemini पूछे, जवाब फ़ोन ख़ुद ले (अगली बात या phone_task) */
internal suspend fun GeminiLive.queueAsk(question: String): String? {
    val since = System.currentTimeMillis()
    val d = CompletableDeferred<String>()
    queueAnswer = d
    visionNote(TaskQueue.askNote(question), evidence = false)
    log("कतार सवाल: $question")
    val ans = withTimeoutOrNull(40_000) {
        while (true) {
            if (d.isCompleted) return@withTimeoutOrNull d.await()
            val at = DKState.lastUserAt
            val u = DKState.lastUser
            // पूरी बात ("…" वाली अधूरी नहीं), सवाल पूछे जाने के बाद
            if (at > since + 1500 && u.isNotBlank() && !u.endsWith("…") && System.currentTimeMillis() - at > 600) return@withTimeoutOrNull u
            delay(200)
        }
        @Suppress("UNREACHABLE_CODE") ""
    }
    queueAnswer = null
    return ans?.trim()?.takeIf { it.isNotBlank() && !TaskQueue.isStop(it) }
}

/**
 * 7 दिसंबर 2026 (मालिक: "WaRoute.redirect का अतिरिक्त Gemini चक्कर हटाओ"): phone_task में WhatsApp संदेश, नाम और संदेश
 * दोनों साफ़ = whatsapp_task (send_message) वाला ही रास्ता यहीं - वही पूछना (waCardDenied), वही बातचीत से भरना (MsgDraft),
 * वही SocialAgent. फ़ाइल भेजना / नाम या संदेश अधूरा = null (पहले जैसा redirect, Gemini पूछे).
 */
internal suspend fun GeminiLive.waDirect(req: String): String? {
    if (com.dk.assistant.agent.social.WaRoute.isFileSend(req)) return null
    val (c, m) = TaskQueue.parseWa(req)
    if (c.isBlank() || m.isBlank()) return null
    val args = JSONObject().put("action", "send_message").put("contact", c).put("message", m)
    return com.dk.assistant.agent.android.LockedWork.wa(svc, "send_message") {
        waCardDenied("send_message", args) ?: run {
            val f = MsgDraft.applyTo(args, MsgDraft.turnsFromState(), System.currentTimeMillis())
            MsgDraft.missingNote(f) ?: run {
                waHinglish(args)
                com.dk.assistant.agent.android.SocialAgent.start(svc, args, com.dk.assistant.agent.social.Platform.WHATSAPP)
            }
        }
    }
}

internal suspend fun GeminiLive.phoneTaskOne(req: String, queued: Boolean = false): String {
    // नवंबर 2026: "WhatsApp पर गलती से गया मैसेज डिलीट करो" = सीधे सबके लिए डिलीट (पहले यह "भेजो" बन जाता था)
    if (com.dk.assistant.agent.social.WaDelete.isDelete(req, com.dk.assistant.agent.social.WaDelete.recent() != null)) {
        log("रूटर: WhatsApp भेजा मैसेज डिलीट (बिना AI एजेंट)")
        DKState.set(Mode.WORKING)
        return com.dk.assistant.agent.android.WaDeleteRunner.run(svc, req)
    }
    // v3.59: WhatsApp मैसेज = whatsapp_task (पक्का भेजना + जाँच), phone_task नहीं
    if (com.dk.assistant.agent.social.WaRoute.isWhatsAppSend(req)) {
        // 7 दिसंबर 2026 (मालिक: स्पीड): नाम + संदेश साफ़ = सीधे वही whatsapp_task वाला रास्ता (Gemini का अतिरिक्त चक्कर नहीं)
        waDirect(req)?.let { log("रूटर: WhatsApp मैसेज -> सीधे SocialAgent (Gemini का दूसरा चक्कर नहीं)"); return it }
        log("रूटर: WhatsApp मैसेज -> whatsapp_task")
        return com.dk.assistant.agent.social.WaRoute.redirect(req)
    }
    // v3.151: "कल घूमने चलना है, मैसेज कर दो" - नाम अभी-अभी बताया था -> वही नाम लेकर whatsapp_task
    MsgDraft.redirectPhoneTask(req, MsgDraft.turnsFromState(), System.currentTimeMillis())?.let {
        log("रूटर: बातचीत वाला मैसेज (नाम याद से) -> whatsapp_task")
        return it
    }
    // 30 नवंबर 2026 (मालिक): Play Store से इंस्टॉल = सीधे इंस्टॉल एजेंट (AgentRunner में); "Play Store खुल गया" = हो गया नहीं माना जाता
    val install = com.dk.assistant.agent.core.PlayInstall.want(req) != null
    if (install) log("रूटर: Play Store इंस्टॉल -> इंस्टॉल एजेंट")
    // नवंबर 2026 (मालिक): काम अधूरा ("कॉल करो" - किसे? "याद दिलाना" - क्या / कब?) = पहले पूछो, अंदाज़े से कुछ मत करो
    if (!queued && !install) TaskSense.need(req)?.let { n ->
        log("समझ: phone_task अधूरा (${n.task}, छूटा ${n.missing}) -> पहले पूछो")
        return TaskSense.liveNote(n)
    }
    // v3.67: "आखिरी फोटो/स्क्रीनशॉट डिलीट करो" = सीधे फ़ोन पर; Android खुद Allow पूछता है, फिर जाँच कि सच में ट्रैश में गई
    // नवंबर 2026: + "आज / कल के सारे स्क्रीनशॉट", "ऊपर से 50", "नीचे से 10" (MediaPick); गोल-मोल = पहले पूछो
    when (val m = if (install) null else MediaPick.quick(req)) {
        is MediaPick.Out.Go -> {
            val q = QuickCommands.Quick(m.spec.toJson(), "")
            DKState.set(Mode.WORKING)
            val t0 = System.currentTimeMillis()
            val r = try { svc.perform(q.action) } catch (e: CancellationException) { throw e } catch (e: Exception) { "ERROR ${e.message}" }
            log("phone_task मिटाना (बिना AI एजेंट) ${System.currentTimeMillis() - t0} ms: ${r.substringBefore(':')}")
            return LiveFast.quickResult(q, r, already = false)
        }
        is MediaPick.Out.Ask -> {
            log("phone_task मिटाना: गोल-मोल -> पहले पूछो")
            return "NEEDS USER CHOICE (nothing was deleted yet): ${m.msg} Ask the user exactly this, then call phone_task again with his full answer (e.g. 'ऊपर से 20 फोटो डिलीट करो')."
        }
        null -> {}
    }
    // 1 जनवरी 2027 (मालिक): एजेंटिक मोड = काम के समय DK लाइव चुप, कदम + नतीजा फ़ोन की आवाज़ में
    if (agent.isBusy && com.dk.assistant.agentic.AgenticCore.addsMore(req)) log("phone_task: पिछला काम चल रहा - \"${req.take(30)}\" उसके बाद (काटा नहीं, AgentRunner.run)")
    val wake = Prefs.wakeWords(svc)
    val fg = svc.currentPackage()
    val tc = System.nanoTime()
    val q = if (install) null else LiveFast.pick(req, wake, fg)
    log("रूटर: phone_task \"${req.take(30)}\" -> ${q?.action?.optString("type") ?: "फ़ोन पर पूरा नहीं"} (${(System.nanoTime() - tc) / 1_000_000} ms)")
    // नवंबर 2026 (मालिक: "स्क्रीन लॉक रहे फिर भी काम करे"): कॉल/SMS/अलार्म/टॉर्च… लॉक पर ही; ऐप की स्क्रीन वाले काम से पहले
    // स्क्रीन जगाओ + (PIN सेव हो तो) खोलो, वरना साफ़ बताओ
    val lw = com.dk.assistant.agent.android.LockedWork
    if ((q == null || lw.needsScreen(q.action.optString("type"))) && lw.locked(svc) && !lw.open(svc)) {
        log("phone_task: फ़ोन लॉक, खुला नहीं -> मालिक को बताया")
        return lw.LOCKED_NOTE
    }
    var same = fastMemo.same(q, System.currentTimeMillis())
    if (same != LiveFast.Memo.NOT_SAME) {
        val until = System.currentTimeMillis() + 4000
        while (same == null && System.currentTimeMillis() < until) { delay(80); same = fastMemo.same(q, System.currentTimeMillis()) }
        log("phone_task = अभी-अभी किया काम, दोबारा नहीं: $req")
        val r = same
        if (r != null && r != LiveFast.Memo.NOT_SAME) {
            if (LiveFast.ok(q!!.action.optString("type"), r) || LocalRouter.final(r)) return withSeen(q, r, LiveFast.quickResult(q, r, already = true))
            // तुरंत वाला नहीं चला (ऐप नहीं मिला / वीडियो सीधे नहीं चला) -> AgentRunner संभाले
        } else if (r == null) return "STARTED just now and still opening. Tell the user in 2-5 words."
    } else if (q != null && fastMemo.begin(q, System.currentTimeMillis())) {
        DKState.set(Mode.WORKING)
        val r = try { NativeActionEngine.exec(svc, q, "Live phone_task") } catch (e: CancellationException) { throw e } catch (e: Exception) { "ERROR ${e.message}" }
        fastMemo.finish(q, r)
        DoneTasks.fast(svc, req, q.action, r)   // 6 दिसंबर 2026: तेज़ रास्ते का काम भी सूची में (पहले कहीं याद नहीं होता था)
        log("phone_task सीधे (बिना AI): ${q.action} = ${r.take(60)}")
        // 6 दिसंबर 2026 (मालिक): "... सर्च करो और बताओ कौन सा है" = स्क्रीन-रिपोर्ट एजेंट (AI नहीं) तुरंत पढ़कर बताए
        if (LiveFast.ok(q.action.optString("type"), r) && ScreenReportRules.wantsReport(req)) fastReport(q, req)?.let { return it }
        // v3.33: ऐप है ही नहीं / कॉन्टैक्ट नहीं / user से पूछना है = AI से कुछ नहीं सुधरेगा -> सीधे सच
        // 31 दिसंबर 2026 (मालिक: "वेबसाइट खुले तो उस पर क्या-क्या दिख रहा है, वह सब बताए"): खुली साइट की स्क्रीन पढ़कर DK लाइव को
        if (LiveFast.ok(q.action.optString("type"), r) && com.dk.assistant.agentic.WorkFlow.opensSite(req)) pageReport(r)?.let { return it }
        if (LiveFast.ok(q.action.optString("type"), r) || LocalRouter.final(r)) return withSeen(q, r, LiveFast.quickResult(q, r, already = false))
    }
    DKState.set(Mode.WORKING)
    // v3.33: आधा काम फ़ोन पर ("Flipkart खोलो, X सर्च करो") + बाकी ("पहला प्रोडक्ट कार्ट में डालो") AgentRunner को
    var note = ""
    if (q == null && !install) {
        val sp = LocalRouter.split(req, wake, fg)
        val pre = sp.local
        if (pre != null && sp.rest != null && fastMemo.begin(pre, System.currentTimeMillis())) {
            val r = try { NativeActionEngine.exec(svc, pre, "Live पहला हिस्सा") } catch (e: CancellationException) { throw e } catch (e: Exception) { "ERROR ${e.message}" }
            fastMemo.finish(pre, r)
            DoneTasks.fast(svc, req, pre.action, r)
            log("phone_task: पहला हिस्सा फ़ोन पर (${pre.action.optString("type")}) = ${r.take(60)}, बाकी AgentRunner")
            if (!LiveFast.ok(pre.action.optString("type"), r) && LocalRouter.final(r)) return LiveFast.quickResult(pre, r, already = false)
            // 6 दिसंबर 2026 (मालिक: "सर्च करो और बताओ कौन सा है" में टाइम लग रहा): बचा हिस्सा सिर्फ़ "बताओ" = पूरा AI एजेंट नहीं,
            // स्क्रीन-रिपोर्ट एजेंट ([ScreenReport]) - स्क्रीन थमते ही नतीजे पढ़कर तुरंत DK लाइव को
            if (LiveFast.ok(pre.action.optString("type"), r) && ScreenReportRules.wantsReport(req)) fastReport(pre, req)?.let { return it }
            note = LocalRouter.DONE_NOTE + " " + LiveFast.describe(pre.action) + " -> " + r.take(160) +
                "\nContinue the rest of the user's goal from the CURRENT screen."
            // 31 दिसंबर 2026: "X की वेबसाइट खोलो" (पता नहीं मालूम) = खोज हुई है, खुली नहीं - एजेंट असली साइट पर टैप करे
            if (com.dk.assistant.agentic.WorkFlow.opensSite(req) && pre.action.optString("query").endsWith("official website"))
                note += "\n" + com.dk.assistant.agentic.WorkFlow.openSiteNote(pre.action.optString("query").removeSuffix(" official website"))
        }
    }
    val before = DKState.lastReply
    val failBefore = DKState.failedAt
    // 22 नवंबर 2026 (मालिक): कतार का काम = सिर्फ़ वही ("followers देखो" = सिर्फ़ followers), इधर-उधर नहीं
    if (queued) note = (TaskQueue.FOCUS_NOTE + "\n" + note).trim()
    // 24 नवंबर 2026 (मालिक: Universal AI Action Agent): मास्टर चालू = प्लान स्क्रीन पर, निजी जानकारी भेजने से पहले "हाँ", एजेंट को सख़्त नियम, लॉग
    val (mPre, mBlock) = com.dk.assistant.agent.master.DkMaster.before(svc, req)
    if (mBlock != null) return mBlock
    if (mPre != null) note = (note + "\n" + mPre.note).trim()
    // 6 दिसंबर 2026 (मालिक): "पिछला काम" / "वो वाला" / "फिर से करो" समझने को अब तक के काम एजेंट के संदर्भ में
    note = (note + DoneTasks.contextFor(svc)).trim()
    // 1 जनवरी 2027: ऐप का नाम नहीं बोला और दुकान वाला ऐप खुला है = उसी ऐप में अगला सामान (पहले वाले कार्ट में रहें)
    if (com.dk.assistant.agent.core.AppAgent.localIntent(req).app.isBlank() && com.dk.assistant.agent.core.ShopQuery.shopApp(fg) &&
        (LocalRouter.isCartGoal(req) || com.dk.assistant.agentic.SameApp.addItem(req))) note = (note + com.dk.assistant.agentic.AgenticCore.sameAppNote(fg)).trim()
    // 31 दिसंबर 2026 (मालिक: "काम दर काम बताए - ऐप ओपन कर रहा हूँ, सर्च कर रहा हूँ; जो हो रहा है वही बोले"): एजेंटिक मोड में
    // हर असली कदम DK लाइव को जाता है, वह अपनी आवाज़ में बोलता है (पहले से बनी क्लिप नहीं); काम जितना समय ले, लेने दो
    com.dk.assistant.agentic.AgenticMode.autoOn(svc, true)   // 2 जनवरी 2027 (मालिक): काम आया = एजेंटिक मोड अपने-आप ऑन (खत्म पर AgentRunner बंद करता है)
    val agentic = com.dk.assistant.agentic.AgenticMode.on(svc)
    if (com.dk.assistant.agentic.WorkFlow.opensSite(req)) note = (note + "\nWhen the website is open, end with a short report of what the page shows " +
        "(site name, main headings, menus, buttons, search box, forms) so the owner can say what to do next.").trim()
    val job = agent.run(req, speak = false, note = note)
    if (!queued) liveSteps(job)   // 1 जनवरी 2027 (मालिक: "जो कर रहा है, वो बोल के बताए"): हर मोड में
    // v3.41: 20s -> 7s. Gemini tool ke jawab tak CHUP rehta hai - 20s chuppi = "sun hi nahi raha". Ab 7s me
    // "kar raha hoon" bolta hai; kaam peeche chalta rehta hai aur poora hote hi lateNote se batata hai.
    // v3.87: कतार में = पूरा होने तक (90s) रुको, फिर अगला काम; बाद वाला संदेश नहीं
    // 15 दिसंबर 2026 (मालिक: "वेबसाइट खोलो, लॉगिन करो - 4-5 काम में नहीं हो पाता"): कतार का काम 90s पर कट जाता था; अब काम जितना
    // समय माँगे (वेबसाइट / लॉगिन / इंस्टॉल 5 मिनट, बाकी 2 मिनट) - [TaskQueue.queueWaitMs]
    val finished = withTimeoutOrNull(if (queued) TaskQueue.queueWaitMs(req) else if (agentic) com.dk.assistant.agentic.WorkFlow.AGENTIC_WAIT_MS else AGENT_WAIT_MS) { job.join() } != null
    if (queued && !finished) job.cancel()
    // 25 नवंबर 2026 (मालिक): बाद में "पेज दिखाओ" = जिस ऐप में यह काम हुआ, वही स्क्रीन
    if (finished) ShowPage.appNow(svc)
    if (finished && DKState.failedAt == failBefore) DoneTasks.agent(svc, req)
    val reply = DKState.lastReply.takeIf { it != before && it.isNotBlank() }
    if (!finished && !queued) {
        log("phone_task ${AGENT_WAIT_MS / 1000}s में पूरा नहीं - Gemini को सच बताया (चल रहा है), पूरा होने पर बताऊँगा")
        val launchedAt = System.currentTimeMillis()
        svc.scope.launch {
            val done = withTimeoutOrNull(SiteWork.waitMs(req)) { job.join() } != null   // 30 नवंबर 2026: इंस्टॉल / डाउनलोड = 5 मिनट तक
            if (!done) job.cancel()
            val rep = DKState.lastReply.takeIf { it != before && it.isNotBlank() }
                ?: if (!done) "It could not be finished in time and was stopped." else null
            if (done && DKState.failedAt == failBefore) DoneTasks.agent(svc, req)   // 6 दिसंबर 2026: देर से पूरा हुआ काम भी सूची में
            // DK बोल रहा हो तो बीच में नहीं - चुप होने तक (10s तक) रुको
            if (!waitQuiet(45_000)) { log("Gemini चुप नहीं हुआ (45s) - बीच बातचीत text नहीं भेजा"); return@launch }
            if (stopped || !ready) return@launch
            // 30 नवंबर 2026: बीच में "सब काम रोक दो" कहा = बाद वाला संदेश नहीं (Gemini उसे फिर से शुरू न करे)
            if (StopAll.stoppedAt >= launchedAt) { log("phone_task: सब काम रोके गए - बाद वाला संदेश नहीं भेजा"); return@launch }
            val bad = !done || DKState.failedAt != failBefore
            lastEvidenceAt = System.currentTimeMillis()
            try { ws?.tx(JSONObject().put("realtimeInput", JSONObject().put("text", LiveFast.lateNote(req, rep, bad))).toString()) } catch (e: Exception) { Quiet.note(e) }
            log("phone_task बाद में पूरा (${if (done) "हुआ" else "रोका"}) - Gemini को बताया")
        }
    }
    // 1 जनवरी 2027 (मालिक, वीडियो): एजेंटिक मोड में काम अभी चल रहा = सिर्फ़ "ठीक है", आगे असली कदम ही बोले
    return (if (agentic && !finished && !queued) com.dk.assistant.agentic.WorkFlow.AGENTIC_STARTED
        else LiveFast.agentResult(finished, reply, failed = finished && DKState.failedAt != failBefore))
        .also { if (mPre != null) com.dk.assistant.agent.master.DkMaster.after(svc, if (finished) it else "चल रहा है: ${req.take(60)}") }
}

/** स्क्रीन-रिपोर्ट एजेंट: काम हो चुका, अब स्क्रीन के ऊपर के नतीजे (AI नहीं) -> DK लाइव के लिए नोट. null = कुछ नहीं पढ़ा (तब AI एजेंट) */
internal suspend fun GeminiLive.fastReport(q: QuickCommands.Quick, req: String): String? {
    val t0 = System.currentTimeMillis()
    val titles = ScreenReport.read(svc, q.action.optString("query"))
    log("स्क्रीन-रिपोर्ट एजेंट: \"${req.take(40)}\" -> ${titles.size} नतीजे पढ़े (${System.currentTimeMillis() - t0} ms, बिना AI)")
    if (titles.isEmpty()) return null
    ShowPage.appNow(svc)
    return ScreenReportRules.note(LiveFast.describe(q.action), titles)
}

/**
 * 31 दिसंबर 2026 (मालिक: "जो सच में हो रहा है, वही बोले"): एजेंट का हर असली कदम ([AgentRunner.stepSink]) DK लाइव को text में -
 * वह अपनी ही आवाज़ में 3-8 शब्द बोले. tool का जवाब बाकी हो / DK बोल रहा हो = वह कदम छोड़ो (कतार नहीं - पुरानी बात बाद में नहीं).
 */
internal fun GeminiLive.liveSteps(job: kotlinx.coroutines.Job) {
    // 1 जनवरी 2027 (मालिक: "जो सच में हो रहा था, वही बोल रहा था"): पहले DK बोल रहा हो / tool बाकी हो तो कदम गिर जाता था
    // ("ऐप खुल गया" कभी नहीं बोला, फिर DK लाइव अपने मन से बोलता था). अब कदम कतार में - DK चुप होते ही क्रम से
    val steps = com.dk.assistant.agentic.WorkFlow.StepQueue()
    val sink: (String) -> Unit = { line -> steps.add(line) }
    AgentRunner.stepSink = sink
    svc.scope.launch {
        var lastAt = 0L
        while (job.isActive && !stopped) {
            val now = System.currentTimeMillis()
            if (ready && steps.size() > 0 && com.dk.assistant.agentic.WorkFlow.stepDue(toolJobs.isNotEmpty(), isPlaying(), lastAt, now,
                    com.dk.assistant.agentic.WorkFlow.userTurnOpen(turnDet.inSpeech, generating, timeline.active, timeline.endpointAt, timeline.eventAt))) {
                val line = steps.next() ?: continue
                lastAt = now
                try { ws?.tx(JSONObject().put("realtimeInput", JSONObject().put("text", com.dk.assistant.agentic.WorkFlow.liveStepNote(line))).toString()) } catch (e: Exception) { Quiet.note(e) }
                log("एजेंटिक कदम DK लाइव को: $line")
            }
            delay(120)
        }
    }
    job.invokeOnCompletion { if (AgentRunner.stepSink === sink) AgentRunner.stepSink = null }
}

/** खुली वेबसाइट की स्क्रीन (AI नहीं) पढ़कर DK लाइव के लिए नोट: क्या-क्या दिख रहा है. null = कुछ नहीं पढ़ा */
internal suspend fun GeminiLive.pageReport(r: String): String? {
    delay(1500)
    val lines = try {
        svc.waitSettle(svc.currentPackage(), newApp = false, maxMs = 6000)
        svc.readScreen()
        svc.elements.sortedBy { it.bounds.top }.flatMap { e -> listOfNotNull(e.node.text?.toString(), e.node.contentDescription?.toString()) }
    } catch (e: CancellationException) { throw e } catch (e: Exception) { Quiet.note(e); emptyList() }
    val seen = com.dk.assistant.agentic.WorkFlow.pageLines(lines)
    log("वेबसाइट खुली - स्क्रीन पर ${seen.size} चीज़ें पढ़ीं")
    if (seen.isEmpty()) return null
    ShowPage.appNow(svc)
    return com.dk.assistant.agentic.WorkFlow.pageNote(r, seen)
}
