package com.dk.assistant

import com.dk.assistant.agentic.waitPage
import com.dk.assistant.worklog.WorkLog as WL
import com.dk.assistant.worklog.WorkLogCore as WLC
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.coroutines.coroutineContext

/**
 * Agent loop:  Screen dekho -> AI se pucho -> action karo -> phir screen dekho ... jab tak kaam pura na ho.
 */
class AgentRunner(
    private val svc: DKAccessibilityService,
    private val scope: CoroutineScope,
    private val speaker: Speaker
) {
    private val brain = BrainManager(svc)
    /** ऑटोनोमस मोड का अभी का काम (null = आम DK, पहले जैसा) */
    @Volatile private var autoS: com.dk.assistant.auto.AutoRun? = null

    private var job: Job? = null

    val isBusy: Boolean get() = job?.isActive == true

    fun stop() {
        job?.cancel()
        speaker.stop()
        DKState.set(Mode.IDLE)
    }

    /** Chat screen se likha sawaal: jawab sirf likh kar (bolkar nahi), agar user ne aisa chuna ho */
    @Volatile private var silent = false

    /** Abhi kis sawaal par kaam chal raha hai + ab tak kya jawab bana (beech me tokne par kaam aata hai) */
    @Volatile var currentGoal: String? = null
        private set
    private val currentAnswer = StringBuilder()

    /**
     * [typed] = टेक्स्ट चैट से लिखा सवाल. 20 नवंबर 2026 (मालिक): वहाँ "बोलकर भी" चालू हो तो जवाब DK की ऑफ़लाइन आवाज़ में
     * (Gemini TTS नहीं) - [Speaker.offlineFirst]. मॉडल डाउनलोड न हो = पहले जैसा.
     */
    /** 1 जनवरी 2027 (मालिक): कैप्चा दिखा = चित्र लोड होने तक रुको, फिर स्क्रीनशॉट (पासवर्ड / पैसे वाला पेज नहीं) - [com.dk.assistant.agentic.CaptchaRule] */
    private suspend fun captchaShot(text: String, pkg: String): String? {
        if (!Prefs.screenshot(svc) || !com.dk.assistant.agentic.CaptchaRule.shotOk(text, pkg, svc.hasPasswordField())) return null
        DKLog.d("कैप्चा दिखा - चित्र लोड होने तक रुककर स्क्रीनशॉट")
        delay(com.dk.assistant.agentic.CaptchaRule.LOAD_MS)
        return try { svc.screenshotBase64(width = 1080, quality = 80) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Quiet.note(e); null }
    }

    /** 1 जनवरी 2027: लगातार कितनी बार AI ने न कदम दिया, न "done" */
    @Volatile private var idleN = 0

    /** 0 = ठीक, 1 = AI से दोबारा अगला कदम माँगो, 2 = [com.dk.assistant.agentic.DoneRule.MAX_IDLE] बार हो गया - सच बताकर रुको */
    private fun idleAgain(resp: JSONObject, hasActions: Boolean, agOn: Boolean, chatMode: Boolean): Int {
        if (!com.dk.assistant.agentic.DoneRule.idle(resp.has("done"), hasActions, agOn, chatMode)) { idleN = 0; return 0 }
        idleN++
        DKLog.d("AI ने न कदम दिया, न done ($idleN बार) - " + if (idleN > com.dk.assistant.agentic.DoneRule.MAX_IDLE) "रुका" else "दोबारा माँगा")
        return if (idleN > com.dk.assistant.agentic.DoneRule.MAX_IDLE) 2 else 1
    }

    /**
     * 1 जनवरी 2027 (मालिक: "उसी ऐप में रह के बोला 'एक रेड बुल भी ऐड कर दो' - DK बोला 'सीधे ऐप में डालने का सिस्टम नहीं'"):
     * जड़ = "ऐड कर दो" में न ऐप का नाम, न "कार्ट" -> [looksLikePhoneTask] false -> बातचीत वाला AI. अब: सामने दुकान-ऐप
     * (या इसी ऐप में अभी कार्ट वाला काम हुआ) + सामान जोड़ने की बात = साफ़ कार्ट वाला काम, उसी खुले ऐप में. null = कुछ नहीं बदला
     */
    private fun sameAppGoal(goal: String): String? = try {
        val fg = svc.currentPackage()
        val memo = com.dk.assistant.agent.android.AppAgentStore.load(svc)
        val shopCtx = fg.isNotBlank() && fg != svc.packageName && (com.dk.assistant.agent.core.ShopQuery.shopApp(fg) ||
            (memo != null && memo.pkg == fg && LocalRouter.buyGoal(memo.goal) && System.currentTimeMillis() - memo.at < com.dk.assistant.agent.core.AppAgent.MEMO_MS))
        // 2 जनवरी 2027 (मालिक: "फिर से ऐड करो बोलूँ तो बोलती है आप ऐड कर लो"): नाम के बिना दोहराना = इसी ऐप का पिछला सामान
        val again = if (shopCtx && com.dk.assistant.agentic.SameApp.again(goal)) lastCartItem(fg) else null
        if (again != null) com.dk.assistant.agentic.SameApp.againGoal(again)
        else if (shopCtx && !LocalRouter.isCartGoal(goal) && com.dk.assistant.agentic.SameApp.addItem(goal) &&
            com.dk.assistant.agent.core.AppAgent.localIntent(goal).app.isBlank())
            com.dk.assistant.agentic.SameApp.cartGoal(goal, com.dk.assistant.agent.core.AppAgent.cleanQuery(goal)) else null
    } catch (e: Exception) { Quiet.note(e); null }

    /** 2 जनवरी 2027: इस ऐप ([pkg]) में पिछली बार कार्ट में डाला जाने वाला सामान (सिर्फ़ सामान का नाम, [com.dk.assistant.agentic.SameApp.LAST_MS] तक) */
    private fun lastCartItem(pkg: String): String? = try {
        val p = svc.getSharedPreferences(LAST_CART, android.content.Context.MODE_PRIVATE)
        p.getString("item", null)?.takeIf { it.isNotBlank() && p.getString("pkg", "") == pkg &&
            System.currentTimeMillis() - p.getLong("at", 0L) < com.dk.assistant.agentic.SameApp.LAST_MS }
    } catch (e: Exception) { Quiet.note(e); null }

    /**
     * 2 जनवरी 2027 (मालिक: "कार्ट में दो बार में न जुड़े तो ऐप क्लोज़ करो, फिर से सर्च करो, फिर से प्रोडक्ट लाओ"): दुकान वाला ऐप
     * होम पर भेजकर उसी ऐप को नए सिरे से (पुराना task साफ़ - CLEAR_TASK) खोलो, लोड होने दो. DK / लॉन्चर / खाली पैकेज = कुछ नहीं
     */
    private suspend fun freshShop(pkg: String) {
        if (pkg.isBlank() || pkg.startsWith("com.dk.assistant") || pkg.contains("launcher") || pkg.contains("systemui")) return
        val i = try { svc.packageManager.getLaunchIntentForPackage(pkg) } catch (e: Exception) { Quiet.note(e); null } ?: return
        trace("कार्ट-जाँच", "दो बार में नहीं जुड़ा - ऐप बंद करके नए सिरे से खोल रहा हूँ ($pkg)")
        stepLine(if (dkFemaleVoice()) "ऐप बंद करके फिर से खोल रही हूँ, शुरू से सर्च करूँगी।" else "ऐप बंद करके फिर से खोल रहा हूँ, शुरू से सर्च करूँगा।")
        try { svc.perform(JSONObject().put("type", "home")) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Quiet.note(e) }
        delay(700)
        try {
            svc.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
        } catch (e: Exception) { Quiet.note(e); return }
        svc.waitSettle("", true, 6000)
        delay(1200)
    }

    private fun saveCartItem(pkg: String, item: String) = try {
        if (pkg.isNotBlank() && com.dk.assistant.agent.core.AppAgent.queryOk(item, ""))
            svc.getSharedPreferences(LAST_CART, android.content.Context.MODE_PRIVATE).edit()
                .putString("pkg", pkg).putString("item", item.trim()).putLong("at", System.currentTimeMillis()).apply()
        else Unit
    } catch (e: Exception) { Quiet.note(e) }

    /**
     * 2 जनवरी 2027 (मालिक: "कोई भी काम बोलूँ तो एजेंटिक मोड अपने-आप ऑन, काम खत्म / नॉर्मल बातचीत = बंद"):
     * DK लाइव का phone_task (speak=false) हमेशा काम; बाकी [looksLikePhoneTask] / कोडिंग. बातचीत और कोई काम न चल रहा = बंद.
     */
    private fun autoAgentic(command: String, speak: Boolean, following: Boolean) {
        val task = !speak || looksLikePhoneTask(command.lowercase()) || codingTask(command) != null
        if (task) com.dk.assistant.agentic.AgenticMode.autoOn(svc, true)
        else com.dk.assistant.agentic.AgenticMode.autoOff(svc, taskRunning = following)
    }

    /** 1 जनवरी 2027 (issue #811): वही टैप बार-बार की गिनती (हर काम पर नई) */
    private val repeatTap = com.dk.assistant.agentic.RepeatTap()

    /** 1 जनवरी 2027: उसी खुले दुकान-ऐप में काम (खाली = कोई रोक नहीं) */
    @Volatile private var holdPkg = ""

    /** सामने दुकान-ऐप + खरीद / कार्ट वाली बात = वही ऐप पकड़े रहो ([com.dk.assistant.agentic.SameApp]) */
    private fun holdFor(goal: String): String = try {
        val fg = svc.currentPackage()
        val memo = com.dk.assistant.agent.android.AppAgentStore.load(svc)
        val shop = com.dk.assistant.agent.core.ShopQuery.shopApp(fg) || (memo != null && memo.pkg == fg && LocalRouter.buyGoal(memo.goal))
        if (fg.isNotBlank() && fg != svc.packageName && shop && LocalRouter.buyGoal(goal)) fg else ""
    } catch (e: Exception) { Quiet.note(e); "" }

    /**
     * 1 जनवरी 2027 (मालिक: "दूसरा आइटम बोलूँ तो ऐप बंद-चालू / होम पर चला जाता है, फिर नहीं कर पाता"): पकड़े ऐप में रहते
     * home / close / recents नहीं; back से ऐप छूट जाए तो वापस सामने (reset नहीं). दूसरा ऐप खोला = पकड़ छोड़ो.
     */
    private suspend fun performStay(a: JSONObject, results: StringBuilder): String {
        val hold = holdPkg
        val type = a.optString("type")
        if (hold.isNotBlank()) {
            if (type == "open_app" && !AppLauncher.isOpen(svc, a.optString("name"), hold)) holdPkg = ""
            else if (com.dk.assistant.agentic.SameApp.leaves(type) && svc.currentPackage() == hold) {
                DKLog.d("उसी ऐप में: $type रोका ($hold पहले से खुला)")
                results.append(com.dk.assistant.agentic.SameApp.note(hold)).append('\n')
                return com.dk.assistant.agentic.SameApp.blocked(type, hold)
            }
        }
        // 1 जनवरी 2027 (issue #811): वही चीज़ पर वही टैप, स्क्रीन जस की तस = बार-बार नहीं ([com.dk.assistant.agentic.RepeatTap])
        val tapLabel = try { if (a.has("id")) svc.elements.firstOrNull { it.id == a.optInt("id", -1) }?.node?.let { n -> (n.text ?: n.contentDescription ?: "").toString() }.orEmpty() else a.optString("text") } catch (e: Exception) { Quiet.note(e); "" }
        val shotHash = try { svc.elements.joinToString("|") { (it.node.text ?: it.node.contentDescription ?: "").toString() }.hashCode() } catch (e: Exception) { Quiet.note(e); 0 }
        if (repeatTap.block(com.dk.assistant.agentic.RepeatTap.key(type, tapLabel, a.optDouble("x", Double.NaN), a.optDouble("y", Double.NaN)), shotHash)) {
            DKLog.d("वही टैप बार-बार (स्क्रीन नहीं बदली) - रोका: ${tapLabel.take(40)}")
            return com.dk.assistant.agentic.RepeatTap.blocked(tapLabel.ifBlank { type })
        }
        val r = svc.perform(a)
        if (com.dk.assistant.agentic.MoneyLock.hit(r)) results.append(com.dk.assistant.agentic.MoneyLock.AI_NOTE).append('\n')
        if (holdPkg.isNotBlank() && type == "back") {
            delay(600)
            if (svc.currentPackage() != holdPkg && AppLauncher.bringBack(svc, holdPkg)) {
                DKLog.d("उसी ऐप में: back से ऐप छूटा - वापस सामने लाया")
                delay(900)
                return "$r (went out of the app, brought the same app back - now look for its search box)"
            }
        }
        return r
    }

    /** 1 जनवरी 2027 (मालिक): कार्ट वाला काम चल रहा + नई बात भी सामान जोड़ने की ("भी" न बोला हो तब भी) = काटो मत ([com.dk.assistant.agentic.SameApp.moreItem]) */
    private fun moreItem(command: String): Boolean = try {
        com.dk.assistant.agentic.SameApp.moreItem(LocalRouter.buyGoal(currentGoal.orEmpty()), LocalRouter.buyGoal(command), command)
    } catch (e: Exception) { Quiet.note(e); false }

    /** 2 जनवरी 2027: अभी चलता (स्क्रीन वाला) काम - नहीं चल रहा = null ([com.dk.assistant.agentic.CutIn]) */
    fun busyGoal(): String? = currentGoal?.takeIf { it.isNotBlank() && job?.isActive == true }

    /** [cur] चलते काम से [new] जुड़ा है? (बोले गए ऐप + "उसमें / भी / की जगह" जैसे शब्द) */
    fun relatedTo(cur: String, new: String): Boolean = try {
        com.dk.assistant.agentic.CutIn.related(cur, new,
            com.dk.assistant.agent.core.AppAgent.localIntent(cur).app, com.dk.assistant.agent.core.AppAgent.localIntent(new).app)
    } catch (e: Exception) { Quiet.note(e); false }

    /** चलता काम रोको (मालिक ने नया काम पहले चुना) */
    fun cancelCurrent() { job?.cancel() }

    fun run(command: String, speak: Boolean = true, note: String = "", typed: Boolean = false): Job {
        // 30 नवंबर 2026 (मालिक: "डीके, सब काम रोक दो" = जो भी चल रहा है फटाक से बंद, island में "रोक दिया गया")
        // 15 दिसंबर 2026 (मालिक): काम चलते समय "रुको" / "stop" भी = रोको (नया काम बनकर नहीं चलता)
        if (StopAll.match(command) || StopAll.quick(command, StopAll.busy(svc))) {
            StopAll.now(svc, "बिना Live: ${command.take(24)}")
            silent = !speak
            val sj = scope.launch { try { say(StopAll.SAY) } finally { DKState.set(Mode.IDLE) } }
            job = sj
            return sj
        }
        // 1 जनवरी 2027 (मालिक: "डाइट कोक ऐड हुआ, उसी टाइम बोला Red Bull भी ऐड कर दो - नहीं कर पाया"): पहले हर नया काम चलते
        // काम को काट देता था. अब "X भी ..." (और कुछ जोड़ना) = पिछला पूरा होने दो ([FOLLOW_WAIT_MS] तक), फिर यह - दोनों होते हैं
        val prev = job?.takeIf { it.isActive && (com.dk.assistant.agentic.AgenticCore.addsMore(command) || moreItem(command)) }
        // 2 जनवरी 2027 (मालिक: "उसी काम की बात हो तो उसी काम में करे"): चलते काम का सुधार / जोड़ = नया एजेंट उसी काम को आगे बढ़ाए
        val sameOf = busyGoal()?.takeIf { prev == null && relatedTo(it, command) }
        if (prev == null) job?.cancel()
        silent = !speak
        speaker.offlineFirst = typed && speak
        Lang.noteUser(command)   // DK AI: "Auto" भाषा - यूज़र की इस बात की भाषा याद
        // 30 नवंबर 2026 (मालिक): चैट में YouTube लिंक = पूरी समरी; "स्क्रिप्ट दो" = पूरा बोला हुआ हिंदी में
        YtBrief.linkDefault = YtBrief.linkMode(Prefs.str(svc, "yt_link_mode", "text"))   // सिर्फ़ लिंक = पूरा टेक्स्ट (समरी तभी जब कहें)
        val yt = YtBrief.request(command)
        autoAgentic(command, speak, prev != null)   // 2 जनवरी 2027 (मालिक): काम = एजेंटिक मोड अपने-आप ऑन, बातचीत = बंद
        val j = scope.launch {
            if (prev != null && kotlinx.coroutines.withTimeoutOrNull(FOLLOW_WAIT_MS) { prev.join() } == null) prev.cancel()
            // 21 दिसंबर 2026 (मालिक: "DK वर्क लॉग"): स्क्रीन वाला बड़ा काम = हर कदम + क्यों रुका (बातचीत / छोटा काम दर्ज नहीं होता)
            val wl = WL.begin(svc, WLC.AGENT, command, if (!speak) "DK Live से" else if (typed) "चैट से" else "आवाज़ से")
            // 7 दिसंबर 2026: स्पीड रिपोर्ट - Live के phone_task से आया (speak=false) = उसी काम में जुड़ो
            try { SpeedReport.track(command, join = !speak) {
                if (yt != null) ytBrief(yt)
                else execute(command, if (sameOf != null) (com.dk.assistant.agentic.CutIn.sameNote(sameOf) + "\n" + note).trim() else note)
            } } finally {
                WL.end(WLC.AGENT, wl, cancelled = coroutineContext[Job]?.isCancelled == true)
                if (job === coroutineContext[Job]) {
                    autoS?.let { com.dk.assistant.auto.AutoLog.add(svc, "काम खत्म: ${it.plan.task.take(80)}") }
                    autoS = null; brain.override = null
                    com.dk.assistant.agentic.AgenticMode.autoOff(svc)   // 2 जनवरी 2027: काम खत्म = अपने-आप वाला एजेंटिक मोड बंद
                    DKState.set(Mode.IDLE); silent = false; currentGoal = null; speaker.offlineFirst = false
                    com.dk.assistant.caption.CaptionBus.workOnly = false
                }
            }
        }
        job = j
        return j
    }

    /**
     * User ne DK ke bolte/sochte waqt beech me kuch kaha:
     * pehle uski baat suni (ho chuki), ab purana kaam roko aur dono baaton ko milakar naya jawab.
     */
    fun interrupt(newText: String): Job {
        val prev = currentGoal
        val wasActive = job?.isActive == true
        val said = speaker.spokenSoFar()
        val planned = synchronized(currentAnswer) { currentAnswer.toString().trim() }
        speaker.stop()
        val note = if (wasActive && !prev.isNullOrBlank()) {
            if (said.isBlank()) "NOTE: While you were still preparing the answer to the user's previous message \"$prev\", " +
                "the user added the message below. Treat both together as ONE request. If the new message is a separate question, " +
                "answer the earlier one briefly first, then the new one."
            else "NOTE: The user INTERRUPTED you while you were answering their previous question: \"$prev\". " +
                "You had already spoken: \"${said.takeLast(500)}\"." +
                (if (planned.length > said.length + 10) " Your full planned answer was: \"${planned.take(700)}\"." else "") +
                " Listen to the new message below. If it is about the SAME topic (a correction, addition or follow-up), give ONE fresh " +
                "combined answer. If it is a DIFFERENT question, first finish the earlier answer in 1-2 short sentences (only what was " +
                "not yet said), then answer the new question. Never repeat what you already said."
        } else ""
        DKLog.d("Beech me toka: \"$newText\" (pehle: $prev)")
        return run(newText, true, note)
    }

    /** 30 नवंबर 2026: YouTube वीडियो की समरी / पूरी स्क्रिप्ट (Gemini वीडियो खुद देखता-सुनता है) - पूरा लेख चैट में, बोलना छोटा */
    private suspend fun ytBrief(r: YtBrief.Req) {
        DKState.set(Mode.WORKING)
        // 30 नवंबर 2026 (मालिक: "बोलूँ इसका पूरा टेक्स्ट निकालकर दो, तो पूरे वीडियो का टेक्स्ट दे"): पहले YouTube के अपने captions
        // (हर शब्द, असली भाषा, बिना key) - न मिलें तो नीचे Gemini वीडियो सुनकर पूरा टेक्स्ट लिखता है
        if (r.mode == YtBrief.Mode.TEXT && NetProbe.online(svc)) {
            DKState.hint("वीडियो का पूरा टेक्स्ट निकाल रही हूँ…")
            DKState.replyLive("वीडियो का पूरा टेक्स्ट निकाल रही हूँ…")
            if (!silent) speaker.speakQuick("ठीक है, वीडियो का पूरा टेक्स्ट निकालती हूँ।")
            val cap = withContext(Dispatchers.IO) { YtBrief.captions(r) }
            // 30 नवंबर 2026 (मालिक): प्राइवेट / उम्र-सीमा / हटाया गया = साफ़ बताओ, कुछ गढ़ो मत
            YtBrief.blockedFor(r.id)?.let { sayFailed(it); return }
            if (cap != null) {
                val (title, channel) = withContext(Dispatchers.IO) { YtBrief.meta(r) }
                DKLog.d("YouTube TEXT ${r.id}: captions से ${cap.length} अक्षर - अब पात्र-वार नाम")
                DKState.replyLive("टेक्स्ट मिल गया, अब देख रही हूँ किसने क्या बोला…")
                val keys0 = Prefs.liveGeminiKeys(svc)
                val models0 = com.dk.assistant.dkai.SelectedModel.geminiOrder(svc, "YouTube वीडियो समरी", GeminiModels.CODER_CHAIN.take(4))
                val sp = withContext(Dispatchers.IO) {
                    YtBrief.speakers(keys0, models0, r, cap) { sofar, n -> DKState.replyLive(YtBrief.header(r, title, channel) + sofar + "\n\n(हिस्सा $n लिखा, आगे लिख रही हूँ…)") }
                }
                val full = sp?.first ?: (YtBrief.NO_SPEAKERS + cap)
                DKState.addQuiet(YtBrief.header(r, title, channel) + full)
                say(YtBrief.spoken(r, title, full, sp?.second ?: 1))
                return
            }
            DKLog.d("YouTube TEXT ${r.id}: captions नहीं मिले - Gemini से")
        }
        val keys = Prefs.liveGeminiKeys(svc)
        if (keys.isEmpty()) { sayFailed("YouTube वीडियो की समरी / टेक्स्ट के लिए Gemini की API key चाहिए। सेटिंग्स में Gemini key डाल दीजिए।"); return }
        if (!NetProbe.online(svc)) { sayFailed("इंटरनेट नहीं है, इसलिए वीडियो नहीं देख पाई। नेट चालू करके लिंक फिर भेजिए।"); return }
        DKState.hint(if (r.mode == YtBrief.Mode.TEXT) "पूरा वीडियो सुनकर टेक्स्ट लिख रही हूँ…" else if (r.mode == YtBrief.Mode.SCRIPT) "पूरा वीडियो सुनकर स्क्रिप्ट लिख रही हूँ…" else "पूरा वीडियो देखकर समरी बना रही हूँ…")
        DKState.replyLive(if (r.mode == YtBrief.Mode.TEXT) "वीडियो सुन रही हूँ, पूरा टेक्स्ट लिख रही हूँ…" else if (r.mode == YtBrief.Mode.SCRIPT) "वीडियो सुन रही हूँ, पूरी स्क्रिप्ट लिख रही हूँ…" else "वीडियो देख रही हूँ, समरी बना रही हूँ…")
        if (!silent && r.mode != YtBrief.Mode.TEXT) speaker.speakQuick(if (r.mode == YtBrief.Mode.SCRIPT) "ठीक है, पूरा वीडियो सुनकर स्क्रिप्ट लिखती हूँ।" else "ठीक है, वीडियो देखकर समरी बनाती हूँ।")
        val t0 = System.currentTimeMillis()
        val (title, channel) = withContext(Dispatchers.IO) { YtBrief.meta(r) }
        val models = com.dk.assistant.dkai.SelectedModel.geminiOrder(svc, "YouTube वीडियो समरी", GeminiModels.CODER_CHAIN.take(4))
        val out = withContext(Dispatchers.IO) {
            YtBrief.run(keys, models, r) { sofar, n -> DKState.replyLive(YtBrief.header(r, title, channel) + sofar + "\n\n(हिस्सा $n लिखा, आगे लिख रही हूँ…)") }
        }
        DKLog.d("YouTube ${r.mode} ${r.id}: ${if (out != null) "${out.first.length} अक्षर, ${out.second} हिस्से" else "नहीं देख पाई"} (${(System.currentTimeMillis() - t0) / 1000}s)")
        if (out == null) {
            sayFailed("यह वीडियो मैं नहीं देख पाई" + (if (title.isNotBlank()) " (\"${title.take(60)}\")" else "") +
                "। हो सकता है वीडियो प्राइवेट हो, उम्र-सीमा वाला हो या बहुत लंबा हो। कोई दूसरा लिंक भेजिए या थोड़ी देर में फिर कोशिश कीजिए।")
            return
        }
        DKState.addQuiet(YtBrief.header(r, title, channel) + out.first)
        say(YtBrief.spoken(r, title, out.first, out.second))
    }

    private suspend fun say(text: String) {
        WL.said(WLC.AGENT, text)
        DKState.reply(text)
        if (!silent) speaker.speak(text)
    }

    /** काम नहीं हुआ / पुष्टि नहीं - गलती के रूप में (Live को "FAILED" जाता है, "हो गया" नहीं) */
    /** 4 दिसंबर 2026 (मालिक: "हर कदम का लॉग"): DK लॉग + Settings वाला काम-लॉग (OTP / कार्ड के अंक छिपे) */
    private fun trace(kind: String, text: String) {
        DKLog.d("कदम-लॉग • $kind: $text")
        WL.note(WLC.AGENT, kind, text)
        com.dk.assistant.agent.master.ActionLog.add(svc, kind, com.dk.assistant.agent.core.AppAgent.mask(text))
    }


    // 31 दिसंबर 2026: execute() बहुत बड़ा न हो (Kotlin कोरूटीन बैकएंड क्रैश) - नए हिस्से अलग फ़ंक्शन में
    private suspend fun freshScreen(apps: Boolean, inApp: Boolean): DKAccessibilityService.Screen {
        val waited = svc.waitPage(apps = apps)
        if (waited >= com.dk.assistant.agentic.WebTap.SAY_AFTER_MS) com.dk.assistant.caption.CaptionBus.dk(if (dkFemaleVoice()) "पेज लोड होने का इंतज़ार कर रही हूँ" else "पेज लोड होने का इंतज़ार कर रहा हूँ")
        var screen = svc.readScreen()
        // 4 दिसंबर 2026: लोडिंग / स्पिनर = रुककर फिर देखो (अधिकतम सीमा)
        if (inApp) {
            var w = 0
            while (w < com.dk.assistant.agent.core.AppAgent.BUSY_MAX_WAITS && com.dk.assistant.agent.core.AppAgent.busy(screen.text)) { delay(1000); screen = svc.readScreen(); w++ }
            if (w > 0) DKLog.d("लोडिंग: $w सेकंड रुका")
        }
        return screen
    }

    private suspend fun narrateStep(a: JSONObject, r: String, sv: com.dk.assistant.agentic.StepVoice, seen: String, agOn: Boolean, silent: Boolean) {
        val secretBox = a.optString("type") == "type" && (svc.element(a.optInt("id", -1))?.node?.isPassword ?: svc.hasPasswordField())
        val line = com.dk.assistant.agentic.AgenticCore.narrate(a, com.dk.assistant.agent.core.OutsideText.label(a, seen), r, dkFemaleVoice(), secret = secretBox)
            ?.takeIf { sv.allow(it, System.currentTimeMillis()) } ?: return
        com.dk.assistant.caption.CaptionBus.dk(line)
        com.dk.assistant.agentic.TapCursor.say(line)
        // 1 जनवरी 2027 (मालिक: "पहले काम करे, फिर बोले"): "... कर रहा हूँ" सिर्फ़ लिखा दिखे; बोलना कदम के बाद ([afterStep])
    }

    /** कदम के बाद: सच में हुआ तो बीता हुआ काम बोलो ("ऐप खुल गया", "सर्च बार पर टैप कर दिया", "ADD दबा दिया, जाँच रहा हूँ") */
    private suspend fun afterStep(a: JSONObject, r: String, seen: String, results: StringBuilder) {
        val secret = a.optString("type") == "type" && svc.hasPasswordField()
        if (!HonestGuard.actionFailed(r) && !checkedTwice(a, seen, secret)) {
            trace("दोबारा-जाँच", "${a.optString("type")} का असर स्क्रीन पर नहीं दिखा - \"हो गया\" नहीं बोला")
            results.append(com.dk.assistant.agentic.AgenticCore.unverifiedNote(a)); return
        }
        val line = com.dk.assistant.agentic.AgenticCore.after(a, r)
            ?: com.dk.assistant.agentic.AgenticCore.past(a, com.dk.assistant.agent.core.OutsideText.label(a, seen), r, dkFemaleVoice(), secret) ?: return
        stepLine(line)
    }

    /** 31 दिसंबर 2026 (मालिक): OTP = सिर्फ़ अनुमति हो तो SMS notification से खुद भरो; नहीं = पूछो. OTP log / AI को नहीं जाता. false = OTP नहीं मिला */
    private suspend fun fillOtp(allowed0: Boolean, results: StringBuilder): Boolean {
        // 1 जनवरी 2027 (मालिक): बैंक / पैसे वाला OTP = कभी नहीं; आधार / पैन डाउनलोड = खुद भरो (बिना पूछे) ([com.dk.assistant.agentic.OtpRule])
        val screenNow = try { svc.elements.joinToString(" ") { (it.node.text ?: it.node.contentDescription ?: "").toString() } } catch (e: Exception) { Quiet.note(e); "" }
        val fillRule = com.dk.assistant.agentic.OtpRule.decide(screenNow, svc.currentPackage(), allowed0)
        if (fillRule == com.dk.assistant.agentic.OtpRule.Fill.NEVER) {
            DKLog.d("OTP: बैंक / पैसे वाली स्क्रीन - OTP नहीं भरा (पक्की रोक)")
            if (!silent) say(com.dk.assistant.agentic.OtpRule.SAY_NEVER)
            results.append(com.dk.assistant.agentic.OtpRule.AI_NEVER); return false
        }
        val allowed = fillRule == com.dk.assistant.agentic.OtpRule.Fill.AUTO
        var code = if (allowed) com.dk.assistant.agentic.AgenticMode.latestOtp() else null
        // 2 जनवरी 2027 (मालिक: "आधार / पैन का OTP उसी फ़ोन में आए तो खुद देखकर भरे, दूसरा नंबर हो तो पूछे OTP क्या है"):
        // आधार / पैन वाली स्क्रीन = SMS आने तक ~40 सेकंड रुको, फिर भी न आए = "OTP क्या है?"
        val idScreen = com.dk.assistant.agentic.OtpRule.idDoc(screenNow, svc.currentPackage())
        if (code == null && idScreen) {
            stepLine(if (dkFemaleVoice()) "OTP के मैसेज का इंतज़ार कर रही हूँ।" else "OTP के मैसेज का इंतज़ार कर रहा हूँ।")
            for (i in 0 until com.dk.assistant.agentic.IdDocs.OTP_WAIT_TRIES) { delay(2000); code = com.dk.assistant.agentic.AgenticMode.latestOtp(maxAgeMs = 3 * 60_000L, idOnly = true); if (code != null) break }
        }
        if (code == null) {
            say(if (idScreen) com.dk.assistant.agentic.IdDocs.ASK_OTP else if (allowed) "OTP का मैसेज नहीं मिला। OTP बोलिए या खुद भर दीजिए।" else "OTP भरना है। मैं खुद भर दूँ? या आप OTP बोलिए।")
            DKState.set(Mode.LISTENING)
            val ans = svc.hearForAgent().orEmpty()
            val spoken = com.dk.assistant.agentic.AgenticCore.otpFrom("otp " + ans.replace(Regex("\\s+"), ""))
            val fill = spoken ?: if (com.dk.assistant.agent.core.ConfirmGate.isYes(ans)) com.dk.assistant.agentic.AgenticMode.latestOtp() else null
            DKState.set(Mode.WORKING)
            if (fill == null) { results.append("fill_otp -> NO OTP (owner did not give / allow it). Ask him or stop.\n"); return false }
            svc.perform(JSONObject().put("type", "type").put("text", fill))
        } else svc.perform(JSONObject().put("type", "type").put("text", code))
        (if (dkFemaleVoice()) "OTP भर रही हूँ।" else "OTP भर रहा हूँ।").let { l -> if (!silent) sayQuick(l) }
        results.append("fill_otp -> OK, the OTP was typed into the focused box (digits hidden). Now tap Verify / Continue if needed.\n")
        return true
    }

    /** 1 जनवरी 2027: AI ने "नहीं दिख रहा / आप टैप करो" कहा? = हाँ तो बोलो "स्क्रीनशॉट लेकर देख रहा हूँ" ([com.dk.assistant.agentic.SelfLook]) */
    private suspend fun selfLook(resp: JSONObject): Boolean {
        if (!com.dk.assistant.agentic.SelfLook.gaveUp(resp)) return false
        trace("खुद-देखो", "AI ने कहा नहीं दिख रहा / जगह पूछी - screenshot लेकर दोबारा")
        stepLine(com.dk.assistant.agentic.SelfLook.line(dkFemaleVoice()))
        return true
    }

    /**
     * ADD का सबूत: 1-2 सेकंड बाद उसी कार्ड पर "− 1 +" या कार्ट की गिनती बढ़ी; साइज़ वाली खिड़की = सही साइज़ ([sheetAdd]);
     * न दिखे = ADD की जगह पर सीधा टैप (तीसरा तरीका) और फिर देखो. true = कार्ट में पक्का
     */
    /** 1 जनवरी 2027: हर दुकान-ऐप में आख़िरी बार दिखी कार्ट की गिनती (काम से काम तक याद) - कार्ट-बार छिपा हो तब भी पुराना सामान गिने */
    private val cartKnown = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private fun cartBase(screen: String, pkg: String): Int = maxOf(com.dk.assistant.agent.core.ShopQuery.cartCount(screen), cartKnown[pkg] ?: 0)

    /**
     * 1 जनवरी 2027: काम के आख़िर की कार्ट जाँच (execute() से बाहर - वह फ़ंक्शन बहुत बड़ा है). सबूत: (1) पहले से पक्का [proved]
     * (2) मालिक की चीज़ ([want]) वाले कार्ड पर "− 1 +" (3) पहले ADD टैप से ठीक पहले की स्क्रीन [base] / गिनती [baseCount] से कार्ट बढ़ा.
     * दूसरी बार 800 ms बाद फिर देखो. लौटाता है (हाँ / ना, कार्ड पर मिला सबूत)
     */
    /** 1 जनवरी 2027: "Not now / No thanks / बाद में" जैसा सुरक्षित बटन दिखा = दबाओ (true = पॉपअप हटाया) */
    private suspend fun closePopup(): Boolean {
        val els = svc.elements.filter { e -> e.node.isClickable }
        val pi = com.dk.assistant.agentic.AgenticCore.popupClose(els.map { e -> (e.node.text ?: e.node.contentDescription ?: "").toString() })
        if (pi < 0) return false
        stepLine(com.dk.assistant.agentic.AgenticCore.POPUP_LINE)
        svc.perform(JSONObject().put("type", "click").put("id", els[pi].id))
        delay(700)
        return true
    }

    /** ADD किस कार्ड का: पहले पक्का जोड़ा ADD, नहीं तो (ADD जैसा नाम हो तो) जिस कार्ड के अंदर टैप है */
    private fun addCardFor(scan: ShopScan, a: JSONObject, screen: String): com.dk.assistant.agent.core.ShopCards.Card? {
        val id = a.optInt("id", -1)
        return scan.cardForElement(id) ?: if (com.dk.assistant.agent.core.ShopCards.isAddTap(a.optString("type"),
                com.dk.assistant.agent.core.OutsideText.label(a, screen))) scan.cardAround(id) else null
    }

    /** ग़लत चीज़ का ADD = रोको, AI को सच्चा कारण (null = ठीक है) */
    private fun wrongAddNote(card: com.dk.assistant.agent.core.ShopCards.Card, want: String): String? {
        if (!com.dk.assistant.agent.core.ShopCards.wrongItem(card, want)) return null
        trace("ग़लत-चीज़", "\"${card.name.take(40)}\" का ADD नहीं दबाया - मालिक ने \"${want.take(30)}\" कहा")
        return "NOTE: BLOCKED - that ADD belongs to \"${card.name.take(60)}\", not \"$want\". Never add other items. " +
            "Search \"$want\" in this app's search box first, then tap ADD on the card whose name matches.\n"
    }

    /**
     * 1 जनवरी 2027 (मालिक: "कन्फर्मेशन खुद दो बार जाँचेगा; ऐड के बाद कन्फर्म वाला बटन आए तो उसे दबाकर फिर जाँचे"): पहली बार दिखा =
     * थोड़ा रुककर स्क्रीन दोबारा पढ़ो. दोबारा न दिखे = Confirm / Add item वाली खिड़की ([sheetAdd]) देखो, फिर एक और जाँच.
     */
    /** कदम का असर: स्क्रीन ~3 सेकंड तक देखो; दिखे तो 400ms बाद दूसरी बार पढ़कर पक्का करो (दोनों बार दिखे = true) */
    private suspend fun checkedTwice(a: JSONObject, seen: String, secret: Boolean): Boolean {
        for (i in 0 until 6) {
            delay(if (i == 0) 300 else 500)
            if (!com.dk.assistant.agentic.AgenticCore.verified(a, seen, svc.readScreen().text, secret)) continue
            delay(400)
            if (com.dk.assistant.agentic.AgenticCore.verified(a, seen, svc.readScreen().text, secret)) return true
        }
        return false
    }

    private suspend fun recheck(goal: String, addCard: com.dk.assistant.agent.core.ShopCards.Card, scan: ShopScan, cartBefore: Int,
                                results: StringBuilder, proof: suspend () -> Boolean): Boolean {
        if (proof()) { trace("दोबारा-जाँच", "दूसरी बार भी कार्ट में दिखा"); stepLine(if (dkFemaleVoice()) "स्क्रीन पर दो बार जाँचा - कार्ट में जुड़ गया।" else "स्क्रीन पर दो बार जाँचा - कार्ट में जुड़ गया।"); return true }
        trace("दोबारा-जाँच", "दूसरी बार नहीं दिखा - Confirm / Add item वाला बटन देख रहा हूँ")
        val ok = sheetAdd(goal, addCard, scan, cartBefore, results) == true && proof()
        if (ok) stepLine("कन्फर्म दबाया, दोबारा जाँचा - कार्ट में जुड़ गया।")
        return ok
    }

    /** कार्ट (View cart) खोलो, मालिक की चीज़ का नाम देखो, फिर वापस. true = कार्ट में दिखी */
    private suspend fun cartPageCheck(want: String): Boolean = cartPageSee(want) == true

    /** [cartPageCheck] जैसा, पर null = स्क्रीन पर कार्ट खोलने वाला बटन ही नहीं (जाँच नहीं हो सकी) */
    private suspend fun cartPageSee(want: String): Boolean? {
        val btn = svc.elements.firstOrNull { com.dk.assistant.agentic.CartPage.isCartButton((it.node.text ?: it.node.contentDescription ?: "").toString()) } ?: return null
        stepLine(if (dkFemaleVoice()) "कार्ट खोलकर दोबारा जाँच रही हूँ।" else "कार्ट खोलकर दोबारा जाँच रहा हूँ।")
        svc.tap(btn.bounds.exactCenterX(), btn.bounds.exactCenterY())
        delay(1800)
        val ok = com.dk.assistant.agentic.CartPage.hasItem(svc.readScreen().text, want)
        trace("कार्ट-पेज", if (ok) "कार्ट खोलकर देखा - \"${want.take(30)}\" कार्ट में है" else "कार्ट खोलकर देखा - \"${want.take(30)}\" नहीं दिखा")
        svc.perform(JSONObject().put("type", "back")); delay(900)
        return ok
    }

    private suspend fun cartProof(want: String, proved: Boolean, base: String?, baseCount: Int): Pair<Boolean, com.dk.assistant.agent.core.ShopCards.Card?> {
        for (i in 0 until 2) {
            if (i > 0) delay(800)
            val card = com.dk.assistant.agent.core.ShopCards.inCart(svc.shopScan().cards, want)
            if (proved || card != null) return Pair(true, card)
            // 2 जनवरी 2027 (मालिक: "सुझाव वाले दूसरे प्रोडक्ट का ऐड दबाकर बोलता है ऐड हो गया"): सिर्फ़ गिनती बढ़ना = पक्का नहीं,
            // कार्ट खोलकर नाम देखो. कार्ट खोलने का बटन ही न हो = तभी गिनती मानो
            if (base != null && com.dk.assistant.agent.core.ShopQuery.cartGrew(baseCount, base, svc.readScreen().text)) {
                val seen = cartPageSee(want)
                trace("कार्ट-जाँच", when (seen) { true -> "गिनती बढ़ी + कार्ट में नाम मिला"; false -> "गिनती बढ़ी पर कार्ट में \"${want.take(30)}\" नहीं - शायद दूसरी चीज़ जुड़ी"; else -> "गिनती बढ़ी, कार्ट बटन नहीं मिला" })
                return Pair(seen != false, null)
            }
        }
        // 2 जनवरी 2027 (मालिक: "कन्फर्मेशन नहीं मिला तो दोबारा जाँचे"): कार्ट खोलकर नाम देखो, फिर वापस
        if (base != null && cartPageCheck(want)) return Pair(true, null)
        return Pair(false, null)
    }

    private suspend fun addProof(goal: String, addCard: com.dk.assistant.agent.core.ShopCards.Card, scan: ShopScan, cartBefore: Int, r: String, results: StringBuilder): Boolean {
        trace("ADD", "\"${addCard.name.take(40)}\" ${addCard.price?.let { com.dk.assistant.agent.core.ShopCards.rupee(it) } ?: ""} • ${r.take(30)}")
        suspend fun proof(wait: Long = 1500): Boolean { delay(wait); val txt = svc.readScreen().text; val sc = svc.shopScan()
            return com.dk.assistant.agent.core.ShopCards.added(addCard, sc.cards, cartBefore, com.dk.assistant.agent.core.ShopQuery.cartCount(txt)) }
        var ok = proof()
        // 1 जनवरी 2027 (मालिक: "ADD के बाद 3 साइज़ आते हैं, एक ही टैप करके बोल दिया"): साइज़ वाली खिड़की = सही साइज़ का ADD, फिर सबूत
        val sheet = if (!ok) sheetAdd(goal, addCard, scan, cartBefore, results) else null
        if (sheet != null) ok = sheet
        else if (!ok) addCard.addId?.let { scan.rectOf(it) }?.let { rc ->
            trace("ADD", "असर नहीं दिखा - बटन की जगह पर सीधा टैप"); svc.tap(rc.exactCenterX(), rc.exactCenterY()); ok = proof()
        }
        // 1 जनवरी 2027 (मालिक: "एक बार में न हो तो दूसरी बार सीधे प्रोडक्ट पर टैप, अंदर Add to cart"): सूची का ADD नहीं चला = प्रोडक्ट का पेज
        if (!ok && sheet == null) ok = openAndAdd(addCard, cartBefore)
        ok = ok && recheck(goal, addCard, scan, cartBefore, results) { proof(700) }
        trace("सबूत", if (ok) "कार्ट में जुड़ना स्क्रीन पर दिखा (− 1 + / गिनती बढ़ी)" else "टैप का असर नहीं दिखा")
        results.append(if (ok) "CART PROOF: \"${addCard.name}\" is now in the cart (stepper / cart count seen).\n"
            else "NOTE: tapped ADD of \"${addCard.name}\" but no '- 1 +' or cart count change appeared - the item is NOT in the cart yet.\n")
        return ok
    }

    /**
     * 1 जनवरी 2027 (मालिक): सूची वाला ADD नहीं चला = प्रोडक्ट पर टैप (पेज खुले), पेज पर "Add to cart" ढूँढो (न दिखे = 2 बार नीचे),
     * उसे दबाओ, फिर कार्ट का सबूत. true = कार्ट में पक्का
     */
    private suspend fun openAndAdd(card: com.dk.assistant.agent.core.ShopCards.Card, cartBefore: Int): Boolean {
        val before = svc.readScreen().text
        val (x, y) = com.dk.assistant.agent.core.ShopCards.openPoint(card)
        val ing = if (dkFemaleVoice()) "रही" else "रहा"
        trace("प्रोडक्ट-पेज", "सूची का ADD नहीं चला - \"${card.name.take(40)}\" खोलकर Add to cart")
        stepLine("प्रोडक्ट पर टैप कर $ing हूँ।")
        com.dk.assistant.agentic.TapCursor.at(svc, x, y)
        svc.tap(x.toFloat(), y.toFloat())
        com.dk.assistant.agentic.TapCursor.clicked()
        delay(1800)
        for (i in 0 until 3) {
            val rc = svc.pageCartButton()
            if (rc != null) {
                stepLine("Add to cart दबा $ing हूँ।")
                com.dk.assistant.agentic.TapCursor.at(svc, rc.centerX(), rc.centerY())
                svc.tap(rc.exactCenterX(), rc.exactCenterY())
                com.dk.assistant.agentic.TapCursor.clicked()
                delay(1600)
                // 2 जनवरी 2027 (मालिक: "सुझाव वाले प्रोडक्ट का ऐड दबाकर बोलता है हो गया - देखकर ऐड करे, फिर जाँचे वही जुड़ा"):
                // सबूत 1 = उसी मुख्य बटन की जगह "− 1 +" / "Go to cart" (दो बार पढ़कर). नहीं तो गिनती बढ़ी + कार्ट खोलकर इसी प्रोडक्ट का नाम
                val here = svc.pageAddedAt(rc) && run { delay(500); svc.pageAddedAt(rc) }
                val after = if (here) "" else svc.readScreen().text
                val grew = !here && com.dk.assistant.agent.core.ShopQuery.cartGrew(cartBefore, before, after)
                val ok = here || (grew && (card.name.isBlank() || cartPageSee(card.name) != false))
                trace("प्रोडक्ट-पेज", if (here) "उसी बटन पर − 1 + / Go to cart दिखा (दो बार)" else if (ok) "गिनती बढ़ी + कार्ट में यही प्रोडक्ट"
                    else if (grew) "गिनती बढ़ी पर कार्ट में \"${card.name.take(30)}\" नहीं दिखा" else "Add to cart दबाया, पुष्टि नहीं दिखी")
                return ok
            }
            if (i < 2) { svc.perform(JSONObject().put("type", "scroll").put("direction", "down")); delay(700) }
        }
        trace("प्रोडक्ट-पेज", "पेज पर Add to cart बटन नहीं मिला")
        return false
    }

    /**
     * 1 जनवरी 2027: ADD के बाद साइज़ / पैक चुनने की खिड़की ([com.dk.assistant.agent.core.VariantSheet]) खुली? तो मालिक ने जो माँगा
     * (सिंगल / ट्रिपल / 6 पैक / 250 ml; न बोला = 1 पीस) उसी पंक्ति का ADD, फिर उसी पंक्ति पर "− 1 +" या कार्ट गिनती बढ़ी तभी true.
     * null = खिड़की नहीं खुली (पुराना रास्ता)
     */
    private suspend fun sheetAdd(goal: String, card: com.dk.assistant.agent.core.ShopCards.Card, before: ShopScan, cartBefore: Int, results: StringBuilder): Boolean? {
        val now = svc.shopScan()
        val rows = com.dk.assistant.agent.core.VariantSheet.rows(card, before.cards, now.cards)
        if (rows.isEmpty()) return null
        val row = com.dk.assistant.agent.core.VariantSheet.choose(rows, goal) ?: return null
        val what = com.dk.assistant.agent.core.VariantSheet.label(row)
        trace("साइज़-खिड़की", "${rows.size} साइज़: " + rows.joinToString(" / ") { com.dk.assistant.agent.core.VariantSheet.label(it) } + " • चुना: $what")
        stepLine("साइज़ चुनने की खिड़की खुली — $what वाले पर ADD कर ${if (dkFemaleVoice()) "रही" else "रहा"} हूँ।")
        val rc = row.addId?.let { now.rectOf(it) }
        if (rc == null) {
            results.append("NOTE: a size/pack sheet opened (${rows.joinToString(" / ") { com.dk.assistant.agent.core.VariantSheet.label(it) }}). Tap ADD on: $what. Not in cart yet.\n")
            return false
        }
        com.dk.assistant.agentic.TapCursor.at(svc, rc.centerX(), rc.centerY())
        svc.tap(rc.exactCenterX(), rc.exactCenterY())
        com.dk.assistant.agentic.TapCursor.clicked()
        delay(1500)
        val after = svc.shopScan()
        val ok = com.dk.assistant.agent.core.VariantSheet.added(row, after.cards, cartBefore, com.dk.assistant.agent.core.ShopQuery.cartCount(svc.readScreen().text))
        results.append(if (ok) "CART PROOF: size sheet - \"$what\" of \"${card.name}\" added (stepper / cart count seen). Close the sheet only if needed.\n"
            else "NOTE: size sheet open - tapped ADD on \"$what\" but no '- 1 +' / cart count change yet. NOT in cart.\n")
        return ok
    }

    /** कदम की छोटी लाइन: पट्टी में + आवाज़ (Live में DK लाइव खुद बोलता है) */
    private suspend fun stepLine(line: String) {
        com.dk.assistant.caption.CaptionBus.dk(line)
        com.dk.assistant.agentic.TapCursor.say(line)
        if (!silent) sayQuick(line) else stepSink?.invoke(line)
    }

    private suspend fun cartEnd(ok: Boolean, proved: com.dk.assistant.agent.core.ShopCards.Card?, sayText: String, claims: Boolean) {
        if (ok) {
            val line = if (proved != null) com.dk.assistant.agent.core.ShopCards.addedLine(proved) else sayText.ifBlank { "कार्ट में जोड़ दिया।" }
            say(line); com.dk.assistant.caption.CaptionBus.finish(true, line)
        } else sayFailed("मैंने कोशिश की, पर स्क्रीन पर कार्ट में जुड़ने की पुष्टि नहीं दिखी, इसलिए 'हो गया' नहीं कह रहा।" +
            (if (!claims && sayText.isNotBlank()) " (अब तक: ${sayText.take(80)})" else "") + " एक बार कार्ट खोलकर देख लीजिए।")
    }

    private suspend fun sayFailed(text: String) {
        WL.said(WLC.AGENT, text); WL.fail(WLC.AGENT, text)
        DKState.replyFailed(text)
        com.dk.assistant.caption.CaptionBus.finish(false, text)   // 31 दिसंबर 2026: बात-खिड़की में ⚠ + सच्चा कारण, ✓ कभी नहीं
        if (!silent) speaker.speak(text)
    }

    private suspend fun sayQuick(text: String) {
        DKState.reply(text)
        if (!silent) speaker.speakQuick(text)
    }

    /** Seedhi command turant (AI ke bina). */
    fun runQuick(q: QuickCommands.Quick): Job {
        job?.cancel()
        val j = scope.launch { try { doQuick(q) } finally { DKState.set(Mode.IDLE) } }
        job = j
        return j
    }

    private suspend fun doQuick(q: QuickCommands.Quick): Boolean {
        DKState.set(Mode.WORKING)
        val t0 = System.currentTimeMillis()
        val r = NativeActionEngine.exec(svc, q, "बिना Live")
        DKLog.d("TURANT ${q.action} -> $r (${System.currentTimeMillis() - t0}ms)")
        val type = q.action.optString("type")
        if (type == "end_call" && r == CallReply.SILENCED) { sayQuick(CallReply.SILENCED_SAY); return true }
        if (type == "answer_call" || type == "end_call") {
            if (r == "ERROR_CALL_PERM") { sayQuick("कॉल संभालने की परमिशन नहीं है। सेटिंग्स में \"कॉल/कॉन्टैक्ट परमिशन दें\" दबाइए।"); return true }
            if (r.startsWith("ERROR")) { sayQuick(if (type == "answer_call") "कॉल नहीं उठ पाया, स्क्रीन पर खुद उठा लीजिए।" else "कॉल नहीं कटा।"); return true }
        }
        if (type == "distance") {
            val to = q.action.optString("to"); val from = q.action.optString("from")
            val m = if (r.startsWith("DISTANCE:")) {
                val d = r.removePrefix("DISTANCE:").trim()
                if (from.isBlank()) "$to यहाँ से $d दूर है।" else "$from से $to $d दूर है।"
            } else if (r.startsWith("ERROR")) "मैप नहीं खुल पाया।"
            else if (brain.canSearch()) try {
                brain.searchAnswer(if (from.isBlank()) "$to कितनी दूर है (सड़क से दूरी और समय)" else "$from से $to सड़क से कितनी दूर है और कितना समय लगता है")
            } catch (_: Exception) { "रास्ता मैप पर खोल दिया है, दूरी वहीं दिख रही है।" }
            else "रास्ता मैप पर खोल दिया है, दूरी वहीं दिख रही है।"
            DKState.reply(m); if (!silent) speaker.speak(m)
            return true
        }
        // v3.33: कई कॉन्टैक्ट मिले -> पूछो (कॉल नहीं), जवाब सुनकर उसी नाम से फिर ढूँढो - AI के बिना
        if (type == "call_contact" && LocalRouter.needsUser(r) && !silent) {
            sayQuick(LocalRouter.userText(r) ?: "किसे कॉल करूँ?")
            DKState.set(Mode.LISTENING)
            val ans = svc.hearForAgent()?.trim().orEmpty()
            DKState.set(Mode.WORKING)
            if (ans.isBlank() || ComputerVoice.yesNo(ans) == false || LocalRouter.negated(" $ans ") ||
                ans.lowercase().trim('.', '।', ' ') in listOf("रहने दो", "कैंसल", "cancel", "stop", "रुको", "मत करो", "नहीं")) {
                sayQuick("ठीक है, कॉल नहीं किया।"); return true
            }
            DKState.user(ans)
            val name = (LocalRouter.single(LocalRouter.normalize(ans, Prefs.wakeWords(svc)), Prefs.wakeWords(svc))
                ?.action?.takeIf { it.optString("type") == "call_contact" }?.optString("name")) ?: ans
            val r2 = svc.perform(JSONObject().put("type", "call_contact").put("name", name))
            DKLog.d("TURANT call_contact (दूसरी बार) -> ${r2.substringBefore(':')}")
            sayQuick(LocalRouter.userText(r2) ?: if (r2.startsWith("ERROR")) "कॉल नहीं हो पाई।" else "ठीक है।")
            return true
        }
        // 19 दिसंबर 2026 (मालिक: MASTER PROMPT, मॉड्यूल 2): "AutoDraft AI kholo" - ऐसा ऐप फ़ोन में नहीं = default browser में वेब पर खोलो
        if (type == "open_app" && com.dk.assistant.agent.hybrid.UniversalWeb.fallbackForMissingApp(r, q.action.optString("name"))) {
            val name = q.action.optString("name").trim()
            val w = com.dk.assistant.agent.hybrid.UniversalWeb.launchUniversalWebSearch(svc, name)
            DKLog.d("ऐप नहीं मिला -> वेब: ${w.take(80)}")
            val m = if (w.startsWith("SEARCHED:")) "$name नाम का ऐप फ़ोन में नहीं है, इसलिए ब्राउज़र में खोल दिया।" else LocalRouter.userText(w) ?: w.substringAfter(':').trim()
            if (w.startsWith("SEARCHED:")) DKState.reply(m) else DKState.replyFailed(m)
            if (!silent) speaker.speakQuick(m)
            return true
        }
        // v3.33: फ़ोन ने खुद जाँचा हुआ सच्चा नतीजा (ऐप नहीं है / डायलर खुला / वीडियो खुला पर चलना पक्का नहीं ...) - AI को नहीं
        LocalRouter.userText(r)?.let { m ->
            if (LiveFast.ok(type, r) || LocalRouter.final(r)) {
                // v4.8 मालिक: "नहीं खुलेगा तो साफ़-साफ़ बता देगा, नहीं खुला है"
                val say = if (type == "unlock" && r.startsWith(PhoneLockVoice.UNLOCK_FAIL)) PhoneLockVoice.failSay(m) else m
                if (r.startsWith("ERROR") || r.startsWith("STEP_FAILED") || r.startsWith(PhoneLockVoice.UNLOCK_FAIL)) DKState.replyFailed(say) else DKState.reply(say)
                if (!silent) speaker.speakQuick(say)
                return true
            }
        }
        if (r.startsWith("ERROR")) return false
        // 15 नवंबर 2026 (मालिक: "काम नहीं हुआ तो हाँ ना कहे - दोबारा देखे, हुआ हो तभी हाँ"): फ़ोन ने दो बार देखा, पक्का नहीं
        if (TruthCheck.notConfirmed(r)) {
            val say = TruthCheck.honestSay(type, r)
            DKState.replyFailed(say)
            if (!silent) speaker.speakQuick(say)
            return true
        }
        // seedha video nahi chala (search page khula) -> AI pehla video click karega
        if (type == "youtube_play" && !r.startsWith("PLAYING")) return false
        val msg = when {
            type == "who_calls" -> if (r.startsWith("CALLER:")) r.removePrefix("CALLER:").trim() + " का कॉल है।" else "पता नहीं चला किसका कॉल है।"
            type == "unlock" -> when {
                r.contains("PIN") -> "स्क्रीन चालू है, PIN या फिंगरप्रिंट से खोलिए।"
                // v4.8 मालिक: "जैसे ही खुल गया तो बता देगा - लॉक स्क्रीन खुल गया है"
                r.startsWith("phone unlock ho gaya") || r.startsWith("lock screen khuli") -> PhoneLockVoice.UNLOCK_OK_SAY
                r.contains("pehle se unlocked") -> "फ़ोन पहले से खुला है।"
                else -> ""
            }
            type == "open_app" -> ""
            type == "youtube_play" -> (if (r.contains("verified: playing")) "वीडियो चल रहा है" else "वीडियो खोल दिया") +
                YtAssist.noteHi(r).let { if (it.isBlank()) "" else ", $it" }
            type == "call_log" -> "कॉल लिस्ट खोल दी"
            else -> Lang.say(q.ack)
        }
        // v4.8 मालिक: "जो भी काम बोला जाएगा, वह करने के बाद बोलेगा - हाँ, बस कर दिया" (जानकारी / अनलॉक वाला वाक्य वैसा ही)
        val done = if (type == "who_calls" || type == "unlock") msg else OfflineListen.doneSay(msg)
        DKState.reply(done.ifBlank { "✓ ${q.action.optString("name", type)}" })
        if (done.isNotBlank() && !silent) speaker.speakQuick(done)
        return true
    }

    /** Kya sawaal ko internet se taaza jawab chahiye? (sirf sach me badalne wali jaankari - baaki AI apne gyaan se) */
    private fun needsSearch(t: String): Boolean = SearchPolicy.needsSearch(t)

    /** "रिसर्च / गहराई से / पूरी जानकारी" = गहरी खोज; सिर्फ़ "सर्च करो / खोजो" = तेज़ */
    private fun strongResearch(t: String): Boolean = listOf("रिसर्च", "research", "खंगाल", "गहराई से", "गहराई में", "पूरी जानकारी", "डीटेल में", "डिटेल में", "अच्छे से पता", "अच्छी तरह पता", "विस्तार से पता", "पूरी डिटेल", "डीप में").any { t.contains(it) }

    /** User ne saaf kaha "सर्च/रिसर्च करो"? (YouTube/Amazon jaise app me search wali command nahi) */
    private fun explicitResearch(t: String): Boolean {
        val apps = listOf("यूट्यूब", "youtube", "अमेज़न", "अमेजन", "amazon", "फ्लिपकार्ट", "flipkart", "इंस्टाग्राम", "instagram",
            "व्हाट्सएप", "whatsapp", "मैप", "map", "स्पॉटिफाई", "spotify", "प्ले स्टोर", "play store", "playstore", "कॉन्टैक्ट", "contact",
            "गैलरी", "gallery", "फोटो", "photo", "गाना", "song", "वीडियो", "video", "मीशो", "meesho", "मिंत्रा", "myntra", "ज़ोमैटो", "zomato", "स्विगी", "swiggy")
        if (apps.any { t.contains(it) }) return false
        if (com.dk.assistant.agentic.WebOrApp.appWork(t, try { svc.currentPackage() } catch (e: Exception) { Quiet.note(e); "" })) return false   // 2 जनवरी 2027 (मालिक): ऐप / कार्ट वाला काम = इंटरनेट-खोज नहीं
        if (SearchPolicy.smallTalk(t)) return false   // 18 नवंबर 2026: हेलो / कैसे हो = सामान्य चैट
        val strong = listOf("रिसर्च", "research", "डीप रिसर्च", "deep research", "खंगाल", "गहराई से", "गहराई में", "अच्छे से पता", "अच्छी तरह पता",
            "पूरी जानकारी निकाल", "पूरी जानकारी खोज", "रिसर्च करके", "डीटेल में पता", "डिटेल में पता", "विस्तार से पता", "पूरी डिटेल", "डीप में")
        if (strong.any { t.contains(it) }) return true
        val ask = listOf("सर्च करो", "सर्च कर", "सर्च करके", "search करो", "search kar", "search karo", "खोजो", "खोज कर", "खोजकर", "खोज के",
            "ढूंढकर बताओ", "ढूँढकर बताओ", "ढूंढ कर बताओ", "ढूँढ कर बताओ", "पता करके बताओ", "पता करो", "पता लगाओ", "इंटरनेट पर देख", "गूगल पर देख", "गूगल करके")
        return ask.any { t.contains(it) }
    }

    @Volatile private var creatorOfferAt = 0L

    /** [CreatorContact]: सवाल = ID + पेशकश; "हाँ" / "प्रोफ़ाइल खोलो" = इंस्टाग्राम पर खोलो. true = संभाल लिया */
    private suspend fun creatorContact(lower: String): Boolean {
        val female = Prefs.voiceGender(svc) != "male"
        val en = Lang.pick("hi", "en") == "en"
        val now = System.currentTimeMillis()
        if (CreatorContact.wantsOpen(lower, creatorOfferAt, now)) {
            creatorOfferAt = 0L
            val ok = CreatorOpen.open(svc)
            say(if (ok) CreatorContact.opened(female, en) else CreatorContact.failed(en))
            return true
        }
        creatorOfferAt = 0L   // पेशकश सिर्फ़ अगली बात तक
        if (!CreatorContact.asks(lower)) return false
        creatorOfferAt = now
        val text = CreatorContact.answer(female, en)
        DKState.reply(text)                                   // चैट में ID ठीक वैसे लिखी
        if (!silent) speaker.speak(CreatorContact.spoken(text))   // बोलते समय साफ़ उच्चारण
        return true
    }

    /** Kisne banaya / boss kaun - sirf tab jab koi poochhe */
    private fun asksCreator(t: String): Boolean {
        val who = listOf("किसने", "किस ने", "कौन", "who", "kisne", "kaun")
        val made = listOf("बनाया", "बनाई", "बनाए", "बनाये", "डेवलप", "develop", "made", "create", "built", "build", "banaya", "invent")
        if (who.any { t.contains(it) } && made.any { t.contains(it) } &&
            (listOf("तुम्हें", "तुम्हे", "तुमको", "तुझे", "तुझको", "आपको", "इस ऐप", "इस असिस्टेंट").any { t.contains(it) } ||
                Regex("\\b(you|tumhe|tumko|aapko)\\b").containsMatchIn(t))) return true
        val boss = listOf("तुम्हारा बॉस", "तुम्हारे बॉस", "आपका बॉस", "आपके बॉस", "तेरा बॉस", "बॉस कौन", "मालिक कौन", "तुम्हारा मालिक",
            "आपका मालिक", "बनाने वाला", "बनाने वाले", "निर्माता", "तुम्हारा निर्माता", "your boss", "your owner", "your creator",
            "who is your boss", "who owns you", "creator कौन", "डेवलपर कौन", "developer कौन", "tumhara boss", "tumhe kisne",
            // v3.59: "किसके लिए काम करते हो / किसने सिखाया / तुम्हारा डेवलपर"
            "किसके लिए काम", "किसके लिए कर", "kiske liye kaam", "किसने सिखाया", "किसने ट्रेन", "who trained you", "who taught you",
            "who do you work for", "तुम्हारा डेवलपर", "तुम्हारे डेवलपर", "आपका डेवलपर", "your developer", "किसकी ai", "किसका ai", "किसका एआई", "किसकी एआई")
        return boss.any { t.contains(it) }
    }

    /** "याद रखो ..." / "... भूल जाओ" / "क्या याद है" */
    private suspend fun memoryCommand(goal: String): Boolean {
        // v3.88: "मैंने क्या बोला था / कल क्या बात हुई थी" = फ़ोन की लोकल याददाश्त से (कोई API नहीं)
        if (LocalRecall.isRecall(goal)) { say(LocalMemory.answer(svc, goal)); return true }
        val m = Memory.parse(goal) ?: return false
        when (m.kind) {
            // 20 नवंबर 2026: न सेव हुआ (पासवर्ड/OTP जैसी निजी बात, या इनकॉग्निटो) तो "याद रख लिया" झूठ न बोले
            "remember" -> say(if (Memory.addFact(svc, m.text)) "ठीक है, याद रख लिया। जब भी पूछेंगे, बता दूँगा।"
                else "यह मैंने याद नहीं रखा - पासवर्ड, PIN, OTP या बैंक जैसी निजी बातें मैं सेव नहीं करता, और इनकॉग्निटो में कुछ भी नहीं।")
            "forget" -> {
                val n = Memory.forget(svc, m.text)
                say(if (n > 0) "ठीक है, वो बात भूल गया।" else "इस बारे में मुझे कुछ याद नहीं था।")
            }
            "forget_all" -> { Memory.clearFacts(svc); brain.reset(); say("ठीक है, सारी यादें मिटा दीं।") }
            "recall" -> {
                val f = Memory.facts(svc)
                if (f.isEmpty()) say("अभी आपने मुझे कुछ याद रखने को नहीं कहा है। बोलिए, याद रखो, और बात बताइए।")
                else {
                    DKState.reply("मुझे याद है:\n" + f.joinToString("\n") { "• $it" })
                    if (!silent) speaker.speak("मुझे ${f.size} बातें याद हैं। " + f.takeLast(5).joinToString("। "))
                }
            }
        }
        return true
    }

    /**
     * 14 नवंबर 2026 (मालिक: "जो काम डिफिकल्ट हो… गलती से सुन ले, तो उसे दोबारा कन्फर्मेशन जरूर करे… पुराने OS में भी"):
     * बोलकर दिया बड़ा काम (ऐप / वेबसाइट / गेम / कोड / DK कंप्यूटर) = पहले एक बार पूछो, मालिक की अपनी "हाँ" पर ही शुरू.
     * लिखकर दिया (Chat screen, [silent]) = वहीं लिखा है, गलती से सुनने का डर नहीं - बिना पूछे. "ऐप खोलो" जैसे छोटे काम यहाँ आते ही नहीं.
     */
    private suspend fun confirmVoice(what: String): Boolean {
        if (silent) return true
        say("$what — क्या मैं शुरू करूँ? हाँ या ना बोलिए।")
        DKState.set(Mode.LISTENING)
        val ans = svc.hearForAgent()?.trim().orEmpty()
        DKState.set(Mode.WORKING)
        if (ans.isNotBlank()) DKState.user(ans)
        val yes = ans.isNotBlank() && com.dk.assistant.agent.core.ConfirmGate.isYes(ans)
        if (!yes) say("ठीक है, शुरू नहीं किया।")
        DKLog.d("बड़ा काम (आवाज़): ${what.take(60)} - ${if (yes) "हाँ मिली" else "हाँ नहीं"}")
        return yes
    }

    /** आवाज़ से DK कंप्यूटर. false = DK कंप्यूटर बंद, आम रास्ते से चलने दो */
    private suspend fun computerFromVoice(cmd: ComputerVoice.Cmd): Boolean {
        if (!Prefs.computerOn(svc)) return false
        if (cmd.open) {
            try { svc.startActivity(android.content.Intent(svc, ComputerActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { Quiet.note(e) }
            say("DK कंप्यूटर खोल दिया। बोलिए या लिखिए, क्या काम करना है।")
            return true
        }
        if (!confirmVoice("DK कंप्यूटर का काम: ${cmd.task.take(80)}")) return true
        val wasBusy = ComputerSession.busy
        val err = ComputerSession.start(svc, cmd.task, voice = true)
        say(err ?: if (wasBusy) "ठीक है, यह काम DK कंप्यूटर की कतार में रख दिया। पहले वाला पूरा होते ही शुरू होगा।"
            else "ठीक है, DK कंप्यूटर काम शुरू कर रहा है। हर कदम DK कंप्यूटर स्क्रीन में दिखेगा, और पूरा होने पर मैं बताऊँगी।")
        return true
    }

    /** "कोडिंग एजेंट, X बनाओ" / "कोडर ..." / "coding agent ..." -> X ; warna null */
    private fun codingTask(goal: String): String? {
        val low = goal.lowercase()
        val keys = listOf("कोडिंग एजेंट", "कोडिंग टीम", "कोडिंग वाले", "कोडर", "coding agent", "coding team", "coder", "कोड एजेंट")
        val k = keys.firstOrNull { low.contains(it) } ?: return null
        val rest = goal.substring((low.indexOf(k) + k.length).coerceAtMost(goal.length))
            .trim(' ', ',', '.', '!', '।', ':', '-').removePrefix("से ").removePrefix("को ").trim()
        return rest.takeIf { it.length >= 4 }
    }

    /** v3.33: आवाज़ पहचान (STT) पूरी होने का समय - "सुनना पूरा -> काम" की देरी लॉग में */
    @Volatile var heardAt = 0L

    /** true = वेबसाइट एजेंट ने काम संभाला ([com.dk.assistant.agent.web.WebAgent]) */
    private suspend fun runWebAgent(goal: String, note: String): Boolean {
        if (connFirst(goal, note)) return false
        if (note.isNotBlank() || !com.dk.assistant.agent.web.WebAgent.enabled(svc) || !com.dk.assistant.agent.web.WebAgent.wants(svc, goal)) return false
        DKState.set(Mode.WORKING)
        trace("वेबसाइट एजेंट", goal)
        val g = clarified(goal) ?: return true
        return com.dk.assistant.agent.web.WebAgent(svc, say = { t -> say(t) }, ask = { q -> askYesNo(q) }).run(g)
    }

    /** 22 दिसंबर 2026: बात किसी जुड़े कनेक्टर की = वेब / शॉपिंग / कतार / ऐप वाले रास्ते नहीं, सीधे कनेक्टर */
    private fun connFirst(goal: String, note: String): Boolean = note.isBlank() && com.dk.assistant.connect.ConnectorRoute.pick(svc, goal) != null

    /** true = शॉपिंग एजेंट ने काम संभाला ([com.dk.assistant.agent.shop.ShopAgent]) */
    private suspend fun runShopAgent(goal: String, note: String): Boolean {
        if (connFirst(goal, note)) return false
        if (note.isNotBlank() || !com.dk.assistant.agent.shop.ShopAgent.enabled(svc) || !com.dk.assistant.agent.shop.ShopAgent.wants(goal)) return false
        DKState.set(Mode.WORKING)
        trace("शॉपिंग एजेंट", goal)
        val g = clarified(goal) ?: return true
        return com.dk.assistant.agent.shop.ShopAgent(svc, say = { t -> say(t) }, hear = { q -> askAnswer(q) }).run(g)
    }

    /**
     * 19 दिसंबर 2026 (मालिक: चरण 1 + 2): फ़ोन पर रखी प्रोफ़ाइल (Memory) पढ़कर - बात में विरोधाभास / अस्पष्टता हो तो
     * काम से पहले आवाज़ में पूछो ([com.dk.assistant.agent.learn.LessonCore.clarify]). सब साफ़ = वही बात;
     * null = रुको (सवाल / वजह बोल दी)
     */
    private suspend fun clarified(goal: String): String? {
        val doubt = com.dk.assistant.agent.learn.LessonCore.clarify(goal, com.dk.assistant.agent.learn.AgentLessons.profile(svc)) ?: return goal
        trace("स्पष्टीकरण", doubt.doubt.name)
        val ans = askAnswer(doubt.question) ?: run { say("साफ़ लिखकर फिर से भेजिए, या माइक से बोलकर जवाब दीजिए।"); return null }
        return com.dk.assistant.agent.learn.LessonCore.resolve(goal, doubt, ans) ?: run { say(com.dk.assistant.agent.learn.LessonCore.SAY_UNCLEAR); null }
    }

    /** सवाल बोलकर जवाब सुनो; लिखकर दिया काम (सुनने का रास्ता नहीं) = null */
    private suspend fun askAnswer(q: String): String? {
        say(q)
        if (silent) return null
        DKState.set(Mode.LISTENING)
        val ans = svc.hearForAgent()?.trim().orEmpty()
        DKState.set(Mode.WORKING)
        if (ans.isNotBlank()) DKState.user(ans)
        return ans
    }

    /** हाँ / ना: आवाज़ से (लिखकर दिया काम में सुनने का रास्ता नहीं = मना, साफ़ बताकर) */
    private suspend fun askYesNo(q: String): Boolean {
        say(q)
        if (silent) { say("यह इजाज़त आवाज़ से चाहिए। सेटिंग्स में उस साइट के लिए \"हर बार पूछे बिना\" चालू कर सकते हैं।"); return false }
        DKState.set(Mode.LISTENING)
        val ans = svc.hearForAgent()?.trim().orEmpty()
        DKState.set(Mode.WORKING)
        if (ans.isNotBlank()) DKState.user(ans)
        return ans.isNotBlank() && com.dk.assistant.agent.core.ConfirmGate.isYes(ans)
    }

    /** 2 जनवरी 2027: मिशन चल रहा है (उसके कदम दोबारा मिशन नहीं बनते, चैट में "आप" लाइन नहीं) */
    @Volatile private var inMission = false

    /** true = मिशन (जुड़े हुए कई कदम) पूरा चलाया और रिपोर्ट दी ([com.dk.assistant.agentic.Mission]) */
    private suspend fun runMission(goal: String, note: String): Boolean {
        val M = com.dk.assistant.agentic.Mission
        if (inMission || inLayered || note.contains("THIS IS ONE TASK FROM A LIST") || note.contains("MISSION MODE") || !M.detect(goal)) return false
        inMission = true
        DKState.set(Mode.WORKING)
        com.dk.assistant.agentic.AgenticMode.autoOn(svc, true)
        val female = dkFemaleVoice()
        val myJob = coroutineContext[Job]
        try {
            DKState.hint("काम की योजना बना रहा हूँ…")
            val runner = com.dk.assistant.agentic.MissionRun(
                ai = { sys, p -> kotlinx.coroutines.withTimeoutOrNull(if (sys == M.PLAN_SYSTEM) M.PLAN_WAIT_MS else M.VERIFY_WAIT_MS) { brain.quickText(sys, p) } },
                runStep = { s, n -> missionStep(s, n) },
                forge = { s, c -> missionForge(s, c) },
                screen = { val sc = svc.readScreen(); sc.packageName to sc.text },
                progress = { chips, line ->
                    DKState.hint(chips); TaskStatus.step(M.STATUS_KEY, line)
                    com.dk.assistant.caption.CaptionBus.dk(line)
                    WL.note(WLC.AGENT, "मिशन", "$chips • $line")
                },
                log = { DKLog.d(it); trace("मिशन", it) },
                stopped = { myJob?.isActive == false }
            )
            val steps = runner.plan(goal)
            if (steps.size < 2) { DKLog.d("मिशन: एक ही कदम निकला - आम रास्ता"); return false }
            TaskStatus.start(M.STATUS_KEY, "DK मिशन (${steps.size} कदम)", "DK mission (${steps.size} connected steps)", goal.take(160))
            DKState.addQuiet(M.planText(runner.title, steps) + "\n\n" + M.chips(steps, emptyList(), 0))
            if (!silent) speaker.speakQuick(M.startLine(steps.size, female)) else stepSink?.invoke(M.startLine(steps.size, female))
            val out = runner.run(goal, steps)
            val name = try { NameRule.bare(Prefs.userName(svc)) } catch (e: Exception) { Quiet.note(e); "" }
            val full = M.report(name, out.results, steps.size, out.carry, out.stopped) + "\n\n" + M.chips(steps, out.results, -1)
            val spoken = M.spoken(name, out.results, steps.size, out.stopped)
            M.lastSpoken = spoken
            val allOk = out.results.size == steps.size && out.results.all { it.ok } && !out.stopped
            TaskStatus.end(M.STATUS_KEY, when { out.stopped -> TaskStatus.State.CANCELLED; allOk -> TaskStatus.State.DONE; else -> TaskStatus.State.NOT_DONE }, spoken)
            WL.said(WLC.AGENT, full)
            if (out.results.none { it.ok }) { DKState.replyFailed(full); WL.fail(WLC.AGENT, spoken) } else DKState.reply(full)
            com.dk.assistant.caption.CaptionBus.finish(allOk, spoken)
            if (!silent) speaker.speak(spoken)
            return true
        } finally {
            inMission = false
        }
    }

    /** मिशन का एक स्क्रीन-कदम: आम एजेंट (सारी रोकें वैसी ही - पैसा, बैंक OTP, कैप्चा) + नोट. (सफल?, आख़िरी बात) */
    private suspend fun missionStep(s: com.dk.assistant.agentic.Mission.Step, note: String): Pair<Boolean, String> {
        val before = DKState.lastReply
        val failBefore = DKState.failedAt
        stepLine("कदम ${s.n}: ${s.chip}")
        val done = kotlinx.coroutines.withTimeoutOrNull(com.dk.assistant.agentic.Mission.STEP_WAIT_MS) { execute(s.goal, note); true } ?: false
        val said = DKState.lastReply.takeIf { it != before }.orEmpty()
        return (done && DKState.failedAt == failBefore) to (if (done) said else "समय सीमा में पूरा नहीं हुआ. $said".trim())
    }

    /** मिशन: DK खुद वेबसाइट लिखे (Forge), फिर HTML फ़ोन के Download/DK में (ताकि GitHub / Vercel / Netlify पर अपलोड हो सके) */
    private suspend fun missionForge(s: com.dk.assistant.agentic.Mission.Step, c: com.dk.assistant.agentic.Mission.Carry): Pair<Boolean, String> {
        val fc = com.dk.assistant.forge.ForgeController
        stepLine("कदम ${s.n}: वेबसाइट खुद बना रहा हूँ")
        val prompt = (s.goal + if (c.empty()) "" else "\n" + c.text()).take(3000)
        val r = fc.start(svc, prompt)
        if (r !is com.dk.assistant.forge.ForgeController.StartResult.Started) return false to r.message
        val st = kotlinx.coroutines.withTimeoutOrNull(10 * 60_000L) {
            while (true) {
                val v = fc.state.value
                if (v.phase == com.dk.assistant.forge.ForgePhase.DONE || v.phase == com.dk.assistant.forge.ForgePhase.FAILED ||
                    v.phase == com.dk.assistant.forge.ForgePhase.CANCELLED) return@withTimeoutOrNull v
                delay(1000)
            }
            @Suppress("UNREACHABLE_CODE") null
        } ?: return false to "वेबसाइट 10 मिनट में नहीं बनी"
        val f = st.file
        if (st.phase != com.dk.assistant.forge.ForgePhase.DONE || f == null || !f.exists()) return false to (st.error ?: "वेबसाइट नहीं बनी")
        val path = try { withContext(Dispatchers.IO) { LiveSave.toDownloads(svc, "index_" + f.name, "text/html", f.readBytes()) } }
            catch (e: Exception) { return false to "HTML फ़ाइल सेव नहीं हुई: ${e.message}" }
        c.files.add(path)
        return true to "वेबसाइट बन गई, HTML फ़ाइल $path में सेव की (${f.length() / 1024} KB)"
    }

    /** परतों वाली कतार अभी चल रही है (उसके काम दोबारा नहीं बाँटे जाते) */
    @Volatile private var inLayered = false

    /** true = कई काम परतों के क्रम में एक-एक करके कर दिए ([com.dk.assistant.agent.hybrid.LayeredTasks]) */
    private suspend fun runLayered(goal: String, note: String): Boolean {
        if (connFirst(goal, note)) return false
        if (inLayered || note.isNotBlank() || !com.dk.assistant.agent.hybrid.HybridAgent.enabled(svc)) return false
        val plan = com.dk.assistant.agent.hybrid.LayeredTasks.plan(goal) ?: return false
        DKLog.d("परतें: " + plan.joinToString(" > ") { "L${TaskQueue.layer(it)}:${it.domain}" })
        trace("परतों वाली कतार", plan.joinToString(" | ") { it.text.take(40) })
        say(com.dk.assistant.agent.hybrid.LayeredTasks.startLine(plan.size))
        inLayered = true
        try {
            for ((i, item) in plan.withIndex()) {
                DKState.hint(TaskQueue.stepLine(i + 1, plan.size, item))
                execute(item.text)
            }
        } finally { inLayered = false }
        return true
    }

    // 31 दिसंबर 2026: execute() छोटा रखने को (Kotlin बैकएंड StackOverflow) - सीधे जवाब वाले हुक्म यहाँ; true = संभाल लिया
    private suspend fun quickHandled(goal: String, lower: String, bare: String): Boolean {
        if (ComputerSession.ask != null) ComputerVoice.yesNo(goal)?.let { yes ->
            ComputerSession.answer(yes); say(if (yes) "ठीक है, कर रही हूँ।" else "ठीक है, नहीं करूँगी।"); return true
        }
        // 9 दिसंबर 2026 (मालिक): "चुप रहो" जैसा = आवाज़ बंद, कोई जवाब नहीं ("ठीक है" भी नहीं) ([HushCmd])
        if (HushCmd.match(goal, Prefs.wakeWords(svc))) {
            speaker.stop(); DKState.hint(""); DKLog.d("चुप कराया: \"${goal.take(30)}\" - जवाब नहीं"); return true
        }
        if (bare in listOf("stop", "रुको", "बस", "ruko", "cancel", "चुप", "चुप हो जाओ", "बस करो", "रुक जाओ", "ठीक है बस", "बस बस", "रहने दो", "chup")) {
            speaker.stop(); DKState.reply("ठीक है।"); return true
        }
        // ऑटोनोमस मोड: "इमरजेंसी स्टॉप" = सारा ऑटोनोमस काम (कोडिंग भी) तुरंत बंद
        if (com.dk.assistant.auto.AutoPrefs.on(svc) && bare in com.dk.assistant.auto.AutoSafety.STOP_WORDS) {
            com.dk.assistant.auto.AutoMode.emergencyStop(svc); say("ठीक है, सारा ऑटोनोमस काम रोक दिया।"); return true
        }
        if (memoryCommand(goal)) return true
        // नवंबर 2026 (मालिक): "WhatsApp पर गलती से गया मैसेज डिलीट करो" = सीधे सबके लिए डिलीट (AI एजेंट नहीं)
        if (com.dk.assistant.agent.social.WaDelete.isDelete(goal, com.dk.assistant.agent.social.WaDelete.recent() != null)) {
            DKState.set(Mode.WORKING)
            say(MediaPick.spoken(com.dk.assistant.agent.android.WaDeleteRunner.run(svc, goal))); return true
        }
        // 30 नवंबर 2026 (मालिक: "Play Store से इंस्टॉल कहूँ तो सिर्फ़ सर्च करता है"): अलग इंस्टॉल एजेंट - Install दबाए, पूरा होने तक देखे,
        // फ़ोन बताए कि ऐप आ गया तभी "इंस्टॉल हो गया" (AI स्क्रीन-एजेंट नहीं)
        com.dk.assistant.agent.core.PlayInstall.want(goal)?.let { app ->
            DKState.set(Mode.WORKING)
            if (!silent) speaker.speakQuick("ठीक है, Play Store में ढूँढ रही हूँ।")   // 4 दिसंबर 2026: "इंस्टॉल हो रहा है" सिर्फ़ स्क्रीन पर सबूत के बाद
            val r = com.dk.assistant.agent.android.PlayInstallAgent.run(svc, goal, app) { DKState.hint(it) }
            if (r.ok || r.ask) say(r.text) else sayFailed(r.text)
            return true
        }
        // नवंबर 2026: "आज के सारे स्क्रीनशॉट / ऊपर से 50 फोटो / नीचे से 10 फोटो डिलीट करो" = सीधे (ट्रैश में); गोल-मोल = पूछो
        when (val m = MediaPick.quick(goal)) {
            is MediaPick.Out.Go -> { DKState.set(Mode.WORKING); say(MediaPick.spoken(svc.perform(m.spec.toJson()))); return true }
            is MediaPick.Out.Ask -> { say(m.msg); return true }
            null -> {}
        }
        // DK AI Website Forge: "ek cafe ki website banao" -> लाइव 3D build स्क्रीन (कोडिंग एजेंट वाली बात यहाँ नहीं पकड़ी जाती)
        // नवंबर 2026: "गेम बनाओ" = DK कंप्यूटर गेम बनाता है, फिर DK उसे Chrome में चलाकर दिखाती है
        com.dk.assistant.forge.GameMaker.extract(goal)?.let { g ->
            if (!confirmVoice("गेम बनाना: ${g.take(80)}")) return true
            say(com.dk.assistant.forge.GameMaker.startForUser(svc, g)); return true
        }
        // नवंबर 2026 (ऐप स्टूडियो): "DK, एक todo ऐप बनाओ" = DK कंप्यूटर फ़ोन पर ही ऐप बनाता है, स्टूडियो में चलता preview (वेबसाइट = Forge, गेम = ऊपर)
        // नवंबर 2026 (मालिक): "स्टूडियो में क्या बन रहा है / उसमें X बदलो / रोको" - स्टूडियो की असली हालत से
        com.dk.assistant.studio.StudioLink.parse(goal)?.let { cmd ->
            // दिसंबर 2026: नया ऐप = पहले छोटी योजना सुनाओ, हाँ के बाद ही बनाओ
            if (cmd.act == com.dk.assistant.studio.StudioLink.Act.BUILD) {
                if (!confirmVoice("योजना - ${com.dk.assistant.studio.StudioPlan.short(cmd.text)}. बना दूँ")) return true
                val err = com.dk.assistant.studio.StudioSession.startFrom(svc, cmd.text, com.dk.assistant.studio.StudioSession.WHO_COMPUTER, voice = true)
                say(err ?: com.dk.assistant.studio.StudioRoute.STARTED_VOICE); return true
            }
            if ((cmd.act == com.dk.assistant.studio.StudioLink.Act.BUILD || cmd.act == com.dk.assistant.studio.StudioLink.Act.CHANGE) && !confirmVoice("ऐप स्टूडियो: ${goal.take(80)}")) return true
            val r = com.dk.assistant.studio.StudioLink.handle(svc, goal, com.dk.assistant.studio.StudioSession.WHO_COMPUTER)
            if (r != null) { say(if (cmd.act == com.dk.assistant.studio.StudioLink.Act.BUILD && r.second) com.dk.assistant.studio.StudioRoute.STARTED_VOICE else r.first.take(600)); return true }
        }
        com.dk.assistant.studio.StudioRoute.voiceApp(goal)?.let { want ->
            if (!confirmVoice("योजना - ${com.dk.assistant.studio.StudioPlan.short(want)}. बना दूँ")) return true
            val err = com.dk.assistant.studio.StudioSession.startFrom(svc, want, com.dk.assistant.studio.StudioSession.WHO_COMPUTER, voice = true)
            say(err ?: com.dk.assistant.studio.StudioRoute.STARTED_VOICE); return true
        }
        com.dk.assistant.forge.ForgeIntent.extract(goal)?.let { p0 ->
            // नवंबर 2026: बात बहुत छोटी ("वेबसाइट बनाओ") = पहले पूरा डिटेल पूछो, फिर उसी हिसाब से बनाओ
            var p = p0
            if (com.dk.assistant.forge.ForgeBrief.vagueText(p0)) {
                say(com.dk.assistant.forge.ForgeBrief.TEXT_QUESTION)
                DKState.set(Mode.LISTENING)
                val ans = svc.hearForAgent()?.trim().orEmpty()
                DKState.set(Mode.WORKING)
                if (ans.isNotBlank()) { DKState.user(ans); p = com.dk.assistant.forge.ForgeBrief.fullPrompt(com.dk.assistant.forge.ForgeBrief.Brief(p0, "", "", "", "", ""), ans) }
            }
            if (!confirmVoice("वेबसाइट बनाना: ${p.take(80)}")) return true
            say(com.dk.assistant.forge.ForgeLauncher.launch(svc, p).second); return true
        }
        // कोडिंग टीम: "सुझाव जोड़ दो / नहीं" और "कोडिंग एजेंट, ... बनाओ"
        if (Prefs.coderOn(svc)) {
            CoderTeam.voiceDecision(svc, goal)?.let { say(it); return true }
            codingTask(goal)?.let { task ->
                if (!confirmVoice("कोडिंग का काम: ${task.take(80)}")) return true
                val err = CoderTeam.start(svc, task, fromVoice = true)
                say(err ?: Lang.pick("ठीक है, कोडिंग एजेंट (सिंगल एजेंट) काम समझकर शुरू कर रहा है। कुछ साफ़ नहीं होगा तो पहले आपसे पूछेगा, पूरा होने पर मैं बताऊँगी।",
                    "Okay, the coding agent (single agent) is understanding the task and starting. If something is unclear it will ask you first; I will tell you when it is done."))
                return true
            }
        }
        // "डीके कंप्यूटर, ... करो" / "रिसर्च करके PDF बनाओ" -> DK कंप्यूटर (कदम-दर-कदम, फ़ाइलें, रिपोर्ट)
        ComputerVoice.parse(goal)?.let { cmd -> if (computerFromVoice(cmd)) return true }
        // "tumhe kisne banaya?" - sirf poochhne par
        if (asksCreator(lower)) { say(CREATOR_ANSWER); return true }
        // 20 नवंबर 2026 (मालिक): "मेरा डेटा कहाँ रखते हो / लीक होता है क्या" = हमेशा वही पक्का, सच्चा जवाब (बिना AI के भी)
        if (PrivacyText.asks(lower)) { say(PrivacyText.ANSWER); return true }
        return false
    }

    private suspend fun execute(goal0: String, note0: String = "") {
        var goal = goal0
        var note = note0
        autoS = null; brain.override = null
        idleN = 0; repeatTap.reset(); note = (note + com.dk.assistant.agentic.TapLook.note(goal0)).trim(); holdPkg = holdFor(goal0); if (holdPkg.isNotBlank()) note = (note + com.dk.assistant.agentic.SameApp.note(holdPkg)).trim()   // 1 जनवरी 2027 (मालिक): दुकान-ऐप पहले से खुला = उसी में अगला सामान ([performStay])
        DKLog.d("Command: " + com.dk.assistant.agentic.IdDocs.mask(goal))   // 2 जनवरी 2027: आधार / पैन नंबर लॉग में नहीं
        heardAt.takeIf { it > 0 && System.currentTimeMillis() - it < 30_000 }?.let { DKLog.d("Deri: सुनना पूरा → रूटर ${System.currentTimeMillis() - it} ms"); heardAt = 0L }
        // 31 दिसंबर 2026 (मालिक: "जो सच में बोल रहा हूँ, वही लिखा आए"): DK लाइव से आया काम = Gemini का छोटा किया वाक्य -
        // पट्टी में मालिक की बात की जगह नहीं दिखता, और मालिक के अपने शब्द (पहले से) हर कदम पर एजेंट के साथ ([com.dk.assistant.agentic.OwnerNote])
        val ownNote = if (silent) com.dk.assistant.agentic.OwnerNote.text(DKState.userTurns(), System.currentTimeMillis()) else ""
        if (!inMission) DKState.user(goal, caption = !silent)   // 2 जनवरी 2027: मिशन का कदम = मालिक की बात नहीं (चैट में अलग "आप" लाइन नहीं)
        sameAppGoal(goal)?.let { g -> DKLog.d("उसी ऐप में अगला सामान: \"${goal.take(40)}\" = कार्ट वाला काम"); note = (note + "\nOWNER SAID: " + goal).trim(); goal = g }   // 1 जनवरी 2027 (मालिक): "एक रेड बुल भी ऐड कर दो"
        // 2 जनवरी 2027 (मालिक): आधार / पैन कार्ड डाउनलोड = ऑफ़िशियल साइट से करो (मना नहीं); बैंक / पैसा = पहले जैसी पक्की रोक
        com.dk.assistant.agentic.IdDocs.asks(goal)?.let { d ->
            DKLog.d("आधार / पैन डाउनलोड: ${d.name} - ऑफ़िशियल साइट (नंबर लॉग में नहीं)")
            note = (note + com.dk.assistant.agentic.IdDocs.note(d, goal) +
                (com.dk.assistant.agentic.IdDocs.missing(d, goal)?.let { q -> "\nNUMBER MISSING: first ask the owner with {\"type\":\"ask\",\"question\":\"$q\"}." } ?: "")).trim()
        }
        if (com.dk.assistant.agentic.MoneyLock.asksMoney(goal)) { DKLog.d("पैसे की रोक: पैसे भेजने / भुगतान की बात - मना"); say(com.dk.assistant.agentic.MoneyLock.REFUSE); return }   // 1 जनवरी 2027 (मालिक): पैसे की पक्की रोक
        // 31 दिसंबर 2026 (मालिक): "DK एजेंटिक मोड ऑन / बंद करो" = तुरंत, बिना दो बार पूछे (लाइसेंस न हो = साफ़ बताओ)
        com.dk.assistant.agentic.AgenticCore.toggle(goal)?.let { t ->
            val was = com.dk.assistant.agentic.AgenticMode.switchOn(svc)
            if (t == com.dk.assistant.agentic.AgenticCore.Toggle.STATUS) { say(com.dk.assistant.agentic.AgenticCore.toggleReply(t, was)); return }
            val err = com.dk.assistant.agentic.AgenticMode.setOn(svc, t == com.dk.assistant.agentic.AgenticCore.Toggle.ON)
            say(err ?: com.dk.assistant.agentic.AgenticCore.toggleReply(t, was)); return
        }
        // 9 दिसंबर 2026 (मालिक): "बॉस / क्रिएटर / डेवलपर से कैसे बात करें" = इंस्टाग्राम ID (बोलकर + चैट में) + प्रोफ़ाइल खोलने की पेशकश;
        // "हाँ / ले चलो" = इंस्टाग्राम पर वही प्रोफ़ाइल. बिना पूछे ID नहीं ([CreatorContact])
        // (सबसे पहले, ताकि "इंस्टाग्राम पर प्रोफ़ाइल खोलो" सोशल रिव्यू / सवाल वाले रास्ते में न जाए)
        if (creatorContact(goal.lowercase().trim())) return
        // नवंबर 2026 (मालिक): "इंस्टाग्राम / फेसबुक / यूट्यूब खोलो और पूरा रिव्यू करके बताओ - किस रील पर कितने व्यूज़, रीच क्यों गिरी"
        // = सोशल रिव्यू एजेंट: एक बार बोलो, वह API + ऐप की स्क्रीन से आँकड़े लेकर, ट्रेंड खोजकर पूरी रिपोर्ट बताए (यूज़र के सामने स्क्रीन पर, कनेक्टर ज़रूरी नहीं)
        // नवंबर 2026 (मालिक: "रिव्यू रोक दो बोला तो रोक दे"): चल रहा रिव्यू उसी पल बंद, और सच्चा जवाब
        if (com.dk.assistant.insights.InsightsVoice.isStop(goal) &&
            (com.dk.assistant.insights.InsightsAgent.stop() || com.dk.assistant.insights.InsightsAgent.justStopped())) {
            say("ठीक है, सोशल रिव्यू रोक दिया।"); return
        }
        com.dk.assistant.insights.InsightsVoice.parse(goal)?.let { req ->
            val sp = speaker
            say(com.dk.assistant.insights.InsightsAgent.start(svc, req, if (silent) null else { t -> sp.speak(t) }))
            return
        }
        // 19 दिसंबर 2026 (मालिक: Task Decomposition + Strict Layered Sorting): हाइब्रिड एजेंट चालू और एक साँस में कई काम =
        // अलग-अलग काम बनाओ, परतों में लगाओ (1 सिस्टम -> 2 पीछे वाला ऐप-काम -> 3 सामने वाला ऐप -> 4 गाना / वीडियो आख़िर में),
        // फिर एक-एक करके - पिछला पूरा होते ही अगला. बंद = पहले जैसा ही (कुछ नहीं बदलता)
        // 19 दिसंबर 2026 (मालिक: वेबसाइट एजेंट): वेबसाइट पर लॉग-इन / वेबसाइट के अंदर का काम = छिपा ब्राउज़र (DOM + JS, फिर Vision).
        // Settings में चालू हो तभी; key नहीं / AI न चले = false -> पुराना रास्ता वैसा ही. (कतार से पहले - एक वेबसाइट का काम टूटे नहीं)
        // 22 दिसंबर 2026: जुड़े कनेक्टर (Gmail, Calendar, Zepto MCP...) की बात = वेब / शॉपिंग / कतार वाले एजेंट नहीं, सीधे कनेक्टर ([connFirst])
        val connEarly = connFirst(goal, note)
        // 2 जनवरी 2027 (मालिक, वीडियो): जुड़े हुए कई कदम (कई ऐप / साइट, या वेबसाइट बनाकर कहीं डालना) = मिशन मोड -
        // योजना, हर कदम अगले को सामान (link / फ़ाइल) देता, हर कदम दो बार जाँच, आख़िर में पूरी रिपोर्ट ([com.dk.assistant.agentic.Mission])
        if (runMission(goal, note)) return
        if (runWebAgent(goal, note)) return
        if (runLayered(goal, note)) return
        // 19 दिसंबर 2026 (मालिक: शॉपिंग / ग्रोसरी / फूड): Settings में चालू हो तभी - सही ऐप, खोज + फ़िल्टर, Vision से नतीजा,
        // "क्या यह सही है, कार्ट में जोड़ूँ?" - हाँ पर ही कार्ट. key नहीं / AI न चले = false -> पुराना रास्ता वैसा ही
        if (runShopAgent(goal, note)) return
        // नवंबर 2026 (मालिक: "DK समझे कि बात काम है, सवाल है या जवाब; 'WhatsApp पर मैसेज भेजो' पर पूछे किसे और क्या भेजूँ"):
        // पहले समझो. काम है और ज़रूरी चीज़ छूटी (किसे / क्या / कब / कौन-सा ऐप / क्या सर्च / कहाँ) = सिर्फ़ वही पूछो, जवाब भरो,
        // सब मिल गया = पूरा साफ़ हुक्म आगे (पुराना रास्ता). पूरा बोला ("धीरज कुमार को हेलो मैसेज भेजो") = कोई सवाल नहीं, सीधे काम.
        if (!connEarly && !note.contains(LocalRouter.DONE_NOTE)) TaskSense.need(goal)?.let { n0 ->
            var n = n0
            DKLog.d("समझ: काम ${n.task}, छूटा ${n.missing}")
            repeat(4) {
                if (n.done) return@repeat
                say(n.question)
                DKState.set(Mode.LISTENING)
                val ans = svc.hearForAgent()?.trim().orEmpty()
                DKState.set(Mode.WORKING)
                if (ans.isBlank()) { say("ठीक है, अभी रहने दिया।"); return }
                DKState.user(ans)
                when (val r = TaskSense.answer(n, ans)) {
                    TaskSense.Reply.Cancel -> { say("ठीक है, रहने दिया।"); return }
                    is TaskSense.Reply.NewCommand -> { DKLog.d("समझ: जवाब की जगह नया हुक्म"); execute(r.text, note); return }
                    is TaskSense.Reply.Filled -> n = r.need
                }
            }
            if (!n.done) return
            goal = n.command
            DKLog.d("समझ: पूरा काम = $goal")
        }
        // DK ने अभी सवाल पूछा था और यह छोटा जवाब है = AI उसी काम को पूरा करे (नई बात न समझे)
        if (note.isBlank()) {
            val lastDk = DKState.messages.lastOrNull { it.role == "d" }
            if (lastDk != null && TaskSense.kind(goal, lastDk.text, System.currentTimeMillis() - lastDk.time) == TaskSense.Kind.REPLY) note = TaskSense.replyNote(lastDk.text)
        }
        currentGoal = goal
        synchronized(currentAnswer) { currentAnswer.clear() }
        val lower = goal.lowercase().trim()
        val bare = lower.trim(' ', '.', '!', '।', ',')
        // DK कंप्यूटर इजाज़त माँग रहा हो: "हाँ" / "नहीं"
        if (quickHandled(goal, lower, bare)) return
        // टेम्पलेट कमांड (साँचे): बिना API key / AI के - पहला मिला साँचा चलता है; न मिले तो नीचे पहले जैसा रास्ता
        if (!note.contains(LocalRouter.DONE_NOTE)) {
            var tg = goal.trim()
            for (w in Prefs.wakeWords(svc).sortedByDescending { it.length }) if (w.length >= 2 && tg.startsWith(w, ignoreCase = true)) tg = tg.substring(w.length).trimStart(' ', ',')
            com.dk.assistant.template.TemplateCommands.match(tg, com.dk.assistant.template.TemplateStore.all(svc))?.let { m ->
                DKState.set(Mode.WORKING)
                val r = com.dk.assistant.template.TemplateRunner.run(svc, m) { q ->
                    say(q); DKState.set(Mode.LISTENING)
                    svc.hearForAgent()?.also { DKState.user(it); DKState.set(Mode.WORKING) }
                }
                say(r); return
            }
        }
        // v3.33: Local-first - फ़ोन पर ही समझ आए ऐसा काम (ऐप खोलो, कॉल, YouTube/शॉपिंग सर्च, फ़ोटो, कई कदम) AI से पहले.
        // (पहले QuickCommands रिसर्च के बाद था - "zepto पर दूध सर्च करो" गहरी AI रिसर्च बन जाता था)
        if (!connEarly && !note.contains(LocalRouter.DONE_NOTE)) {
            val tc = System.nanoTime()
            val sp = LocalRouter.split(goal, Prefs.wakeWords(svc), svc.currentPackage())
            val ms = (System.nanoTime() - tc) / 1_000_000
            val local = sp.local
            DKLog.d("रूटर ($ms ms): " + when {
                local == null -> "फ़ोन पर सीधा नहीं - आगे (AI/बाकी)"
                sp.rest == null -> "पूरा फ़ोन पर: ${local.action.optString("type")} (AI नहीं)"
                else -> "पहला हिस्सा फ़ोन पर: ${local.action.optString("type")}, बाकी AI"
            })
            if (local != null && sp.rest == null) {
                if (doQuick(local)) return
                // open_app fail (app nahi mila) -> AI sambhalega
            } else if (local != null) {
                DKState.set(Mode.WORKING)
                val t0 = System.currentTimeMillis()
                val r = NativeActionEngine.exec(svc, local, "बिना Live पहला हिस्सा")
                DKLog.d("TURANT (पहला हिस्सा) ${local.action.optString("type")} -> ${r.take(80)} (${System.currentTimeMillis() - t0}ms)")
                if (LocalRouter.final(r) && !LiveFast.ok(local.action.optString("type"), r)) {
                    val m = LocalRouter.userText(r) ?: "यह नहीं हो पाया।"
                    DKState.replyFailed(m); if (!silent) speaker.speakQuick(m); return
                }
                note = (if (note.isNotBlank()) "$note\n" else "") + LocalRouter.DONE_NOTE + " " + LiveFast.describe(local.action) +
                    " -> " + r.take(160) + "\nContinue the rest of the user's goal from the CURRENT screen."
                svc.waitSettle("", false, 2500)
            }
        }
        // ऑटोनोमस मोड (Settings में चालू हो तभी; बंद = यह हिस्सा कुछ नहीं करता): कोडिंग -> कोडिंग एजेंट, फ़ोन के काम -> नीचे स्क्रीन वाला रास्ता
        com.dk.assistant.auto.AutoMode.plan(svc, goal)?.let { plan ->
            if (plan.kind == com.dk.assistant.auto.AutoPlan.Kind.CODING) { say(com.dk.assistant.auto.AutoMode.startCoding(svc, plan.task)); return }
            val ovr = com.dk.assistant.auto.AutoMode.brainClient(svc)
            brain.override = ovr
            autoS = com.dk.assistant.auto.AutoRun(plan, com.dk.assistant.auto.AutoPrefs.confirm(svc))
            com.dk.assistant.auto.AutoLog.add(svc, "नया काम (${plan.kind.title}): $goal — AI: " + if (ovr != null) "ऑटोनोमस की अपनी key" else "DK की मुख्य key")
            note = (if (note.isNotBlank()) "$note\n" else "") + com.dk.assistant.auto.AutoPlan.phoneNote(plan)
        }
        // "सर्च करो / रिसर्च करो / डीप रिसर्च करो" -> poori gehri khoj, phir vistaar se pakka jawab
        searchFailed = false
        if (autoS == null && !note.contains(LocalRouter.DONE_NOTE) && explicitResearch(lower) && brain.canSearch()) {
            // 14 नवंबर 2026 (मालिक: "जवाब जल्दी आए"): सिर्फ़ "सर्च करो / खोजो / पता करो" = तेज़ असली खोज; "रिसर्च / गहराई से" = गहरी
            val strong = strongResearch(lower)
            if (searchAndSay(goal, deep = strong, thorough = strong, asked = true)) return
        }
        if (lower.contains("नई बात") || lower.contains("new chat") || lower.contains("भूल जाओ")) {
            brain.reset(); say("ठीक है, नई बातचीत शुरू करते हैं।"); return
        }
        // 1) Seedhi command -> upar LocalRouter (QuickCommands usi ke andar pehle chalta hai)
        // DK ka apna dimaag: samay, tareekh, battery, namaste, hisaab = ek pal me (bina internet)
        if (note.isBlank()) LocalBrain.instant(svc, goal)?.let { say(it); return }
        if (!brain.hasUsableProvider()) {
            ownMind(goal)?.let { say(it); return }
            say("पहले सेटिंग्स में किसी AI की API key डालकर सेव कीजिए।")
            return
        }

        // 31 दिसंबर 2026 (मालिक): DK एजेंटिक मोड - चालू = बड़ी सीमाएँ + कदम-दर-कदम नियम + मालिक की दी अनुमति (OTP / ऑर्डर / भुगतान)
        val agOn = com.dk.assistant.agentic.AgenticMode.on(svc)
        val agLim = com.dk.assistant.agentic.AgenticCore.limits(agOn)
        val agGrants = if (agOn) com.dk.assistant.agentic.AgenticMode.grants(svc, goal + " " + ownerWords(goal)) else com.dk.assistant.agentic.AgenticCore.Grants()
        val agNote = if (agOn) com.dk.assistant.agentic.AgenticCore.phoneNote(agGrants) else ""
        if (agOn) DKLog.d("एजेंटिक मोड: चालू (कदम ${agLim.maxSteps}, अनुमति OTP=${agGrants.otp} ऑर्डर=${agGrants.order} भुगतान=${agGrants.pay})")
        val stepVoice = com.dk.assistant.agentic.StepVoice()   // 31 दिसंबर 2026: एक ही कदम-लाइन दोबारा नहीं
        // 31 दिसंबर 2026 (मालिक: "जो स्क्रीन खुली है, वहीं काम करो - पीछे जाकर फिर सर्च नहीं")
        val hereNote = com.dk.assistant.agentic.OwnerNote.hereNote(svc.currentPackage())
        var feedback = (if (note.isNotBlank()) "$note\n" else "") + "USER GOAL: $goal" + ownNote + hereNote + agNote
        // v3.33: कार्ट - सही प्रोडक्ट पक्का करके ही "Add", और स्क्रीन पर पुष्टि दिखे तभी "जोड़ दिया"
        // 1 जनवरी 2027 (मालिक: "कार्ट में ऐड नहीं करता, बोलता है कर दिया"): दुकान-ऐप में "ऐड कर दो" भी कार्ट का काम = कार्ट की जाँच ज़रूर
        val viewCart = com.dk.assistant.agent.master.ShopRules.viewCart(goal)   // issue #797: "कार्ट दिखाओ" = खोज / ऐड नहीं
        if (viewCart) feedback += com.dk.assistant.agent.master.ShopRules.VIEW_CART_RULE
        val cartGoal = !viewCart && LocalRouter.isCartGoal(goal) || (!viewCart && com.dk.assistant.agent.master.ShopRules.cartAsked(goal) &&
            (com.dk.assistant.agent.shop.ShopCore.namedApp(goal) != null || com.dk.assistant.agent.core.ShopQuery.shopApp(svc.currentPackage())))
        // 4 दिसंबर 2026 (मालिक): "ज़ेप्टो से एक किलो चीनी मँगाओ" जैसा खरीदारी का काम (कार्ट शब्द न हो तब भी)
        val shopGoal = cartGoal || com.dk.assistant.agent.core.ShopQuery.shopGoal(goal)
        val deleteGoal = ActionCheck.isDeleteMessage(goal)
        if (deleteGoal) feedback += "\nDELETE RULE: Long-press the exact message, tap Delete, then choose 'Delete for everyone' if the user wants it gone for both. " +
            "Set done=true only after the screen shows 'This message was deleted' / 'You deleted this message'."
        if (cartGoal) feedback += com.dk.assistant.agentic.SameApp.SELF_ADD   // 2 जनवरी 2027 (मालिक: "मैंने बोला तुम ऐड करो")
        if (cartGoal) feedback += "\nCART RULE: Before tapping Add to cart, check the open product matches the user's request " +
            "(name, size/variant, price limit). If unsure, use ask. Say it was added ONLY if the screen shows a confirmation " +
            "(e.g. 'Added to cart', 'Go to cart'). " + (if (agOn && agGrants.order) "The owner allowed going on to checkout / Place order (Cash on Delivery if he said so)." else "Never tap Buy now / Place order / Pay.") +
            "\n" + com.dk.assistant.agent.core.ShopCards.OPEN_FLOW +
            com.dk.assistant.agent.core.ShopQuery.agentRule(goal)
        else if (shopGoal) feedback += com.dk.assistant.agent.core.ShopQuery.agentRule(goal)
        // 30 नवंबर 2026 (मालिक): वेबसाइट / प्ले स्टोर खोलने के बाद का असली काम (डाउनलोड, इंस्टॉल + ओपन, लॉग इन) कदम दर कदम
        SiteWork.hint(goal)?.let { feedback += "\n" + it }
        var wantShot = com.dk.assistant.agentic.TapLook.wants(goal)   // 2 जनवरी 2027 (मालिक): "X पर टैप करो" = पहले ही कदम पर स्क्रीनशॉट देखकर
        var shotWarned = false
        // Normal baatcheet ho to screen padhe bina seedha jawab = bahut tez
        var chatMode = autoS == null && !looksLikePhoneTask(lower)
        // 22 दिसंबर 2026 (मालिक: "कनेक्टर जुड़ा है पर DK मेल पढ़/लिख/भेज नहीं पाता"): जुड़े कनेक्टर की बात = सीधे कनेक्टर
        // (बातचीत वाला AI नहीं, ऐप खोलकर टैप भी नहीं) - जड़ [com.dk.assistant.connect.ConnectorRoute] में
        val connHit = if (autoS == null) com.dk.assistant.connect.ConnectorRoute.pick(svc, goal) else null
        if (connHit != null) { chatMode = false; feedback += com.dk.assistant.connect.ConnectorRoute.note(connHit); trace("कनेक्टर", "सीधे $connHit से (ऐप नहीं खोलेंगे)") }
        // 4 दिसंबर 2026 (मालिक: सार्वभौमिक ऐप-नियंत्रण एजेंट): पिछला काम ("COD कर दो" / "हाँ आगे बढ़ाओ") = वहीं से आगे
        val memoPrev = if (autoS == null) com.dk.assistant.agent.android.AppAgentStore.load(svc) else null
        val memoNow = System.currentTimeMillis()
        com.dk.assistant.agent.core.AppAgent.memoNote(memoPrev, goal, memoNow)?.let { chatMode = false; feedback += it }
        val memoGoal = com.dk.assistant.agent.core.AppAgent.memoGoal(memoPrev, goal, memoNow)
        val memoSteps = StringBuilder(if (memoGoal != goal) memoPrev?.steps.orEmpty() else "")
        // ऐप के अंदर का काम = एक ही लूप (एक कदम, सबूत, लोडिंग / पॉप-अप) + मतलब (ऐप, खोज-शब्द, जोखिम) पहले
        val inApp = !chatMode && connHit == null && com.dk.assistant.agent.core.AppAgent.inApp(goal)
        var searchTerm = ""
        var scan = ShopScan.EMPTY          // 4 दिसंबर 2026: आख़िरी पढ़े कार्ड (UI tree से नाम / दाम / ADD)
        var cartProved: com.dk.assistant.agent.core.ShopCards.Card? = null
        if (inApp) {
            feedback += com.dk.assistant.agent.core.AppAgent.LOOP_RULE
            if (autoS == null) {
                val AA = com.dk.assistant.agent.core.AppAgent
                val needQuery = !viewCart && memoPrev?.let { AA.memoNote(it, goal, memoNow) } == null && (shopGoal || Regex("(?i)सर्च|खोज|ढूँढ|ढूंढ|search|find").containsMatchIn(goal))
                // 7 दिसंबर 2026 (मालिक: स्पीड, चरण 2c): पहले फ़ोन पर ही मतलब (ऐप + खोज-शब्द). साफ़ मिला (एक ही काम, ऐप पहचाना,
                // खोज-शब्द ठीक) = 6 सेकंड वाला AI कॉल छोड़ो. साफ़ नहीं = पहले जैसा AI से मतलब.
                val local0 = AA.localIntent(goal)
                val clear = local0.app.isNotBlank() && (!needQuery || AA.queryOk(local0.query, goal)) &&
                    goal.trim().split(Regex("\\s+")).size <= 12 && !Regex("(?i)\\b(and|then|aur|phir|fir)\\b| और | फिर | तब |,|pay|पेमेंट|भुगतान|order|ऑर्डर|buy|खरीद|book|बुक").containsMatchIn(" $goal ") &&   // जोखिम वाले काम = AI का जोखिम-नोट ज़रूरी
                    !AA.needsCatalogName(local0)   // 16 दिसंबर 2026: दुकान / खाने के ऐप में हिंदी पकवान / ब्रांड ("पनीर बटर मसाला") = AI ऐप के कैटलॉग वाला नाम दे
                val tAi = System.currentTimeMillis()
                val raw = if (clear) null else kotlinx.coroutines.withTimeoutOrNull(6000) {
                    try { brain.quickText(com.dk.assistant.agent.core.AppAgent.INTENT_SYSTEM, com.dk.assistant.agent.core.AppAgent.intentPrompt(goal)) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
                }
                if (!clear) SpeedReport.ai(System.currentTimeMillis() - tAi) else SpeedReport.path("मतलब फ़ोन पर (AI नहीं)")
                // 4 दिसंबर 2026 (मालिक: "खोज में सिर्फ़ चीज़ का नाम"): मॉडल का खोज-शब्द जाँचो; ख़राब = फ़ोन वाला; वह भी ख़राब = एक छोटा सवाल
                val fromAi = AA.parseIntent(raw)
                var intent = fromAi?.takeIf { !needQuery || AA.queryOk(it.query, goal) }
                    ?: com.dk.assistant.agent.core.AppAgent.localIntent(goal).let { l -> if (fromAi != null) l.copy(app = fromAi.app.ifBlank { l.app }, ask = fromAi.ask) else l }
                // 16 दिसंबर 2026: बोली गई सामान-सूची (आलू, प्याज, टमाटर) AI के जवाब में छूटे नहीं - हर चीज़ योजना में
                if (intent.steps.isEmpty() && local0.steps.isNotEmpty()) intent = intent.copy(steps = local0.steps)
                if (needQuery && !AA.queryOk(intent.query, goal) && intent.ask.isBlank()) intent = intent.copy(query = "", ask = "क्या खोजूँ? सिर्फ़ चीज़ का नाम बताइए।")
                trace("मतलब", "ऐप=${intent.app} • खोज=\"${intent.query.take(40)}\"" + (if (intent.alts.isNotEmpty()) " • और=${intent.alts.joinToString("/")}" else "") +
                    " • जोखिम=${intent.risky.size} • ${if (fromAi != null && intent.query == fromAi.query) "AI" else if (raw == null) "फ़ोन पर (AI नहीं चला)" else "फ़ोन पर (AI का शब्द ठीक नहीं)"}")
                if (intent.ask.isNotBlank()) {
                    say(intent.ask)
                    DKState.set(Mode.LISTENING)
                    val ans = svc.hearForAgent()
                    ans?.let { DKState.user(it) }
                    if (ans.isNullOrBlank()) { say("ठीक है, जब साफ़ बताएँगे तब आगे करूँगी।"); return }
                    DKState.set(Mode.WORKING)
                    feedback += "\nUSER CLARIFIED: \"$ans\""
                    if (needQuery && intent.query.isBlank()) {
                        val q2 = AA.cleanQuery(ans)
                        if (!AA.queryOk(q2, "")) { trace("रुका", "खोज-शब्द साफ़ नहीं मिला"); sayFailed("खोज का शब्द साफ़ नहीं मिला, इसलिए खोज-बॉक्स में कुछ नहीं लिखा। चीज़ का नाम एक बार फिर बताइए।"); return }
                        intent = intent.copy(query = q2); trace("मतलब", "मालिक ने बताया: खोज=\"$q2\"")
                    }
                }
                feedback += com.dk.assistant.agent.core.AppAgent.intentNote(intent)
                searchTerm = intent.query
                // 7 दिसंबर 2026 (मालिक: स्पीड, चरण 3e): "<ऐप> में X खोजो (और पहला खोलो)" = तय नुस्खा, AI नहीं. अटके = नीचे पहले जैसा AI एजेंट
                com.dk.assistant.agent.core.AppRecipe.plan(goal, intent.app, intent.query)?.let { rcp ->
                    DKState.set(Mode.WORKING)
                    val r1 = svc.perform(JSONObject().put("type", "app_search").put("app", rcp.app).put("query", rcp.query))
                    trace("नुस्खा", "खोज -> ${r1.take(60)}")
                    if (r1.startsWith("SEARCHED:")) {
                        if (!rcp.openFirst) { SpeedReport.path("नुस्खा: ऐप में खोज"); say(LocalRouter.userText(r1) ?: "खोज दिया।"); return }
                        val r2 = svc.perform(JSONObject().put("type", "open_first").put("kind", if (rcp.video) "video" else "any"))
                        trace("नुस्खा", "पहला नतीजा -> ${r2.take(60)}")
                        if (r2.startsWith("OPENED_FIRST:")) { SpeedReport.path("नुस्खा: खोज + पहला नतीजा"); say(LocalRouter.userText(r2) ?: "पहला नतीजा खोल दिया।"); return }
                        feedback += "\nRECIPE DONE: searched \"${rcp.query}\" in ${rcp.app}; opening the first result did not work ($r2). Continue from the current screen."
                    } else feedback += "\nRECIPE TRIED: app_search -> ${r1.take(120)}. Continue from the current screen."
                }
            }
        }
        var step = 0

        // 2) Taaza jaankari (mausam/bhav/score/news) -> Google Search (tez). Baaki sab -> seedha AI = turant jawab.
        //    Gehri research sirf tab jab user khud bole "सर्च/रिसर्च करो" (upar).
        // v3.93: एक सवाल पर एक ही खोज - ऊपर (सर्च करो) खोज हो चुकी हो तो दोबारा नहीं
        // 15 नवंबर 2026 (मालिक: "ऑफलाइन में भी अच्छे से"): बातचीत + नेट नहीं = तुरंत DK का अपना दिमाग (AI / खोज की कोशिश में देर नहीं)
        if (chatMode && !NetProbe.online(svc)) { say(OwnMind.offline(svc, goal)); return }
        if (chatMode && !searchFailed && brain.canSearch() && needsSearch(lower)) {
            if (searchAndSay(goal)) return
        }
        // v3.93: Tavily, Exa, Gemini तीनों न चलीं = DK अपनी जानकारी से जवाब दे, पर साफ़ बताए
        if (chatMode && searchFailed) {
            when (chatStream(goal, (if (note.isNotBlank()) "$note\n" else "") + SEARCH_FAILED_NOTE)) {
                ChatOut.SCREEN -> chatMode = false
                else -> return
            }
        }
        // 3) Normal baatcheet: pehle sikha hua (wahi sawaal pehle poocha tha) = turant; warna AI se TUKDON me jawab
        if (chatMode) {
            // file padhna main thread par nahi (v3.8) - Send ke baad request me deri na ho
            if (note.isBlank()) withContext(Dispatchers.IO) { LocalBrain.recall(svc, goal, exact = true) }?.let { DKLog.d("Seekha hua jawab"); say(it); return }
            when (chatStream(goal, note)) {
                ChatOut.DONE -> return
                ChatOut.SEARCH -> {
                    if (!searchFailed && brain.canSearch() && searchAndSay(goal)) return
                    if (searchFailed) { if (chatStream(goal, SEARCH_FAILED_NOTE) != ChatOut.SCREEN) return; chatMode = false }
                }
                ChatOut.THINK -> { if (brain.canThink() && thinkAndSay(goal)) return; if (chatStream(goal, "Deep thinking is unavailable right now: do NOT reply [THINK]. Answer it yourself, carefully and correctly.") != ChatOut.SCREEN) return; chatMode = false }
                ChatOut.SCREEN -> chatMode = false
                // हाल-चाल पर भी मॉडल ने [SEARCH] कहा = बिना खोज, साफ़ नियम के साथ एक बार फिर
                ChatOut.SMALL -> when (chatStream(goal, SMALL_TALK_NOTE)) {
                    ChatOut.SCREEN -> chatMode = false
                    ChatOut.SMALL -> { ownMind(goal)?.let { say(it) }; return }
                    else -> return
                }
            }
        }
        // 15 नवंबर 2026 (मालिक, हिस्सा 1): "टूल एजेंट" चालू हो तो लंबा फ़ोन-काम Gemini function calling + Retry Loop से.
        // सीधे commands ऊपर LocalRouter में ही हो चुके. यह न चल पाए (key / नेटवर्क) = false -> नीचे पुराना loop वैसा ही.
        // 19 दिसंबर 2026 (मालिक: MASTER PROMPT): हाइब्रिड एजेंट (UI tree पहले, फिर screenshot; तैरता cursor; 10 कदम) - Settings में चालू हो
        // और बात ऐप के अंदर का काम हो (IntentRouter). key नहीं / AI न चले = false -> नीचे टूल एजेंट / पुराना loop वैसा ही.
        if (!agOn && !chatMode && autoS == null && connHit == null && com.dk.assistant.agent.hybrid.HybridAgent.enabled(svc) &&
            com.dk.assistant.agent.hybrid.IntentRouter.classify(goal) == com.dk.assistant.agent.hybrid.IntentRouter.Kind.APP_AUTOMATION) {
            DKState.set(Mode.WORKING)
            // 19 दिसंबर 2026 (मालिक: चरण 2): प्रोफ़ाइल / बात में विरोधाभास = पहले पूछो
            val hg = clarified(goal) ?: return
            val hybridDone = com.dk.assistant.agent.hybrid.HybridAgent(svc) { t -> DKState.reply(t); if (!silent) speaker.speak(t) }.run(hg)
            if (hybridDone) return
        }
        if (!agOn && !chatMode && autoS == null && connHit == null && com.dk.assistant.tools.ToolAgent.enabled(svc)) {
            DKState.set(Mode.WORKING)
            val handled = com.dk.assistant.tools.ToolAgent(svc, { say(it) }) { q ->
                say(q); DKState.set(Mode.LISTENING)
                svc.hearForAgent()?.also { DKState.user(it); DKState.set(Mode.WORKING) }
            }.run(SiteWork.hint(goal)?.let { "$goal\n\n$it" } ?: goal)
            if (handled) return
        }
        val stuck = if (agOn) com.dk.assistant.auto.AutoSafety.Stuck(agLim.stuckFails, Int.MAX_VALUE) else com.dk.assistant.auto.AutoSafety.Stuck(agLim.stuckFails, Int.MAX_VALUE)   // 4 दिसंबर 2026: लगातार 3 बार असफल = रुककर सच बताओ
        var proofAsked = false
        var selfLooks = 0   // 1 जनवरी 2027: "नहीं दिख रहा" से पहले खुद screenshot ([com.dk.assistant.agentic.SelfLook])
        var popupsClosed = 0
        val popupSigs = HashSet<String>()
        var addTapCount = 0
        var addTapBase: String? = null   // 1 जनवरी 2027: पहले ADD / Add to cart टैप से ठीक पहले की स्क्रीन = कार्ट जाँच की असली शुरुआत
        var cartTries = 0   // 1 जनवरी 2027 (मालिक: "3 नहीं, 5 बार - और हर बार बदलकर"): कार्ट की पुष्टि नहीं = अगला अलग तरीका   // 31 दिसंबर 2026: कार्ट की पुष्टि नहीं = एक बार और कोशिश, फिर सच
        var seenScreen = ""; var seenPkg = ""   // 16 नवंबर 2026 (G3): आख़िरी पढ़ी स्क्रीन - वापस न होने वाले कदम की पहचान के लिए
        // 16 दिसंबर 2026 (DK कंप्यूटर ऑडिट): हर कदम के बाद असर की जाँच - वही स्क्रीन + वही कदम बार-बार / बेअसर कदम = AI को बताओ, फिर रुको
        val progress = com.dk.assistant.agent.core.ProgressGuard()
        var lastBefore = ""; var lastKey = ""; var lastEffectful = false; var lastFailed = false
        var guardNote = ""
        // 31 दिसंबर 2026: एजेंटिक मोड = बहुत बड़ी छत (बंद = वही 20); "रोको" बोलते ही काम पहले की तरह तुरंत बंद
        @Suppress("LocalVariableName") val MAX_STEPS = agLim.maxSteps
        if (!agOn && !chatMode && autoS == null && com.dk.assistant.agentic.AgenticCore.heavy(goal) && System.currentTimeMillis() - agSuggestedAt > 10 * 60_000L) {
            agSuggestedAt = System.currentTimeMillis()
            DKState.hint(com.dk.assistant.agentic.AgenticCore.SUGGEST_LINE.substringBefore("हाँ या ना"))   // सिर्फ़ सुझाव (लिखा) - काम पहले जैसा चलता रहे
        }
        // 1 जनवरी 2027 (मालिक: "बॉक्स में बाकी चीज़ें नहीं - जो काम कर रहा है वही, और यूज़र बीच में बोले तो वह"): एजेंटिक काम चलते
        // समय DK लाइव की अपनी बातें बॉक्स में नहीं, सिर्फ़ असली कदम ([stepLine]) + मालिक की बात
        if (agOn && !chatMode) com.dk.assistant.caption.CaptionBus.workOnly = true
        while (step < MAX_STEPS) {
            step++
            coroutineContext.ensureActive()
            // 16 दिसंबर 2026: DK कंप्यूटर का Pause = उसका फ़ोन वाला काम (बिना आवाज़) भी अगले कदम से पहले ठहरे
            if (silent && ComputerSession.busy && ComputerSession.paused) { DKState.set(Mode.IDLE); ComputerSession.gate.await() }
            DKState.set(Mode.THINKING)

            val prompt: String
            var shot: String? = null
            if (chatMode) {
                prompt = "CHAT MODE (no screen info).\nUSER SAYS: $goal"
            } else {
                // 31 दिसंबर 2026 (मालिक: "वेबसाइट लोड हो रही है तो लोड होने दे, फिर टैप करे"): ब्राउज़र = पेज थमने तक रुको
                val screen = freshScreen(inApp || shopGoal, inApp)
                seenScreen = screen.text; seenPkg = screen.packageName
                com.dk.assistant.agent.core.ShopQuery.cartCount(screen.text).takeIf { it > 0 }?.let { cartKnown[screen.packageName] = it }
                WL.screen(WLC.AGENT)
                val sigNow = com.dk.assistant.agent.core.ProgressGuard.screenSig(screen.packageName, screen.text)
                // 1 जनवरी 2027 (मालिक: "कोई पॉपअप / ऐड आ रहा है तो उसे पहले हटाए"): एजेंटिक मोड में "Not now / No thanks / बाद में"
                // जैसा सुरक्षित बटन दिखा = पहले वही दबाओ, फिर नई स्क्रीन पढ़कर आगे (हर स्क्रीन पर एक बार, पूरे काम में 5 तक)
                if (agOn && !chatMode && popupsClosed < com.dk.assistant.agentic.AgenticCore.POPUP_MAX && popupSigs.add(sigNow)) {
                    if (closePopup()) { popupsClosed++; continue }
                }
                guardNote = ""
                if (lastKey.isNotEmpty()) {
                    val o = progress.record(lastBefore, lastKey, lastEffectful, lastFailed, sigNow)
                    lastKey = ""
                    if (o.verdict == com.dk.assistant.agent.core.ProgressGuard.Verdict.STOP) {
                        DKLog.d("PC-जाँच: रुका (कदम $step, ${screen.packageName}) - ${o.note}")
                        autoS?.let { com.dk.assistant.auto.AutoLog.add(svc, "रुका: ${o.note}") }
                        sayFailed("मैं अटक गई — ${o.note}। इसलिए काम यहीं रोक दिया, एक बार स्क्रीन देख लीजिए।")
                        return
                    }
                    if (o.verdict == com.dk.assistant.agent.core.ProgressGuard.Verdict.NO_EFFECT) { guardNote = o.note; trace("जाँच", "पिछले कदम का स्क्रीन पर असर नहीं / दोहराव - AI को दूसरा तरीका लेने को कहा") }
                }
                lastBefore = sigNow
                // 4 दिसंबर 2026 (मालिक: "₹50 था, DK ने ₹5 बताया"): खरीदारी = UI tree के कार्ड (एक ही parent से नाम / मात्रा / दाम / ADD)
                if (shopGoal && autoS == null) {
                    scan = svc.shopScan()
                    if (scan.cards.isNotEmpty()) {
                        trace("कार्ड", "${scan.cards.size} पढ़े • " + com.dk.assistant.agent.core.ShopCards.top(scan.cards, 5))
                        DKState.hint(com.dk.assistant.agent.core.ShopCards.top(scan.cards, 5))
                        if (scan.cards.any { it.suspicious && it.price != null }) { wantShot = true; trace("दाम-जाँच", "कुछ दाम अजीब / जोड़कर पढ़े - स्क्रीनशॉट से दोबारा देखने को कहा") }
                    }
                }
                com.dk.assistant.plus.ConfirmGate.markUntrusted()   // 16 नवंबर 2026 (G2): दूसरों की लिखावट अभी-अभी AI ने पढ़ी
                // ऑटोनोमस: पासवर्ड / OTP / बैंक / भुगतान वाली स्क्रीन पर कुछ नहीं - रुककर बताओ
                autoS?.let { s ->
                    s.screen = screen.text; s.pkg = screen.packageName
                    com.dk.assistant.auto.AutoSafety.blockReason(screen.text, screen.packageName, svc.hasPasswordField())?.let { r ->
                        com.dk.assistant.auto.AutoLog.add(svc, "रुका: $r"); sayFailed(r); return
                    }
                    com.dk.assistant.auto.AutoLog.add(svc, "कदम $step: स्क्रीन पढ़ी (${screen.packageName})")
                }
                if (wantShot && !Prefs.screenshot(svc) && !shotWarned) {
                    shotWarned = true
                    DKState.reply("स्क्रीन देखना बंद है। चालू करने के लिए बोलिए \"स्क्रीन देखना चालू करो\" या सेटिंग्स → परमिशन में ऑन करें।")
                }
                // 30 नवंबर 2026 (मालिक: "ऐप के अंदर काम करते समय स्क्रीन देखता रहे"): किसी ऐप के अंदर = हर कदम पर screenshot भी
                if (Prefs.screenshot(svc) && com.dk.assistant.agent.core.SeeTap.shotNow(wantShot, screen.count, screen.packageName, svc.packageName, lean = !agOn) &&   // 7 दिसंबर 2026: सिर्फ़ need_screen / 4 से कम चीज़ें
                    !com.dk.assistant.agent.core.AppAgent.privateScreen(screen.text, svc.hasPasswordField())) shot = svc.screenshotBase64()   // OTP / पासवर्ड / कार्ड = चित्र नहीं
                if (shot == null) shot = captchaShot(screen.text, screen.packageName)   // 1 जनवरी 2027 (मालिक): कैप्चा = रुककर चित्र, DK खुद भरे
                if (shot != null && wantShot && selfLooks == 0) stepLine(com.dk.assistant.agentic.SelfLook.line(dkFemaleVoice()))   // 1 जनवरी 2027: "स्क्रीनशॉट ले रहा हूँ" भी बोले
                wantShot = false
                prompt = buildString {
                    append(feedback)
                    if (guardNote.isNotEmpty()) append("\n").append(guardNote)
                    append("\n\nSTEP: $step\nFOREGROUND APP: ${screen.packageName}")
                    append("\nSCREEN SIZE: ${screen.width}x${screen.height}")
                    // 16 दिसंबर 2026: screenshot छोटा (540px) भेजा जाता है - x,y असली pixels में चाहिए, AI को साफ़ बताओ
                    if (shot != null) append("\n").append(com.dk.assistant.agent.core.TapGuard.shotNote(screen.width, screen.height))
                    if (com.dk.assistant.agentic.CaptchaRule.seen(screen.text)) append(com.dk.assistant.agentic.CaptchaRule.note(shot != null))
                    com.dk.assistant.agent.android.AppAgentStore.hint(svc, screen.packageName)?.let { append("\nAPP HINTS: ").append(it) }   // ऐप-संकेत सूची (न हो = सामान्य)
                    append("\n").append(com.dk.assistant.agent.core.OutsideText.SCREEN_NOTE)   // 16 नवंबर 2026 (G2)
                    append("\nSCREEN ELEMENTS:\n")
                    append(com.dk.assistant.agent.core.AppAgent.mask(screen.text).ifBlank { "(kuch nahi mila)" })   // OTP / कार्ड / CVV के अंक छिपे
                    if (scan.cards.isNotEmpty()) append(com.dk.assistant.agent.core.ShopCards.note(scan.cards) { scan.idOf(it) })
                }
            }

            val t0 = System.currentTimeMillis()
            // Baatcheet me "सोचकर बताता हूँ" jaisa kuch nahi bolna - seedha jawab. Phone ke kaam me 1.5 sec baad sirf "ठीक है।"
            val filler = if (step == 1 && !chatMode) scope.launch { delay(1500); sayQuick("ठीक है।") } else null
            val resp: JSONObject = try {
                brain.next(prompt + if (chatMode && brain.canSearch() && !SearchPolicy.smallTalk(goal)) "\nSEARCH AVAILABLE" else "", shot,
                    memoryNote = if (chatMode) "USER SAYS: $goal" else feedback, chat = chatMode)
            } catch (e: Exception) {
                filler?.cancel()
                DKLog.d("AI error: ${e.javaClass.simpleName} ${e.message}")
                // v3.88: फ़ोन पर इंटरनेट ही नहीं = काम कतार में (खोए नहीं), नेटवर्क आते ही अपने-आप आगे
                if (e !is kotlinx.coroutines.CancellationException && !NetProbe.online(svc) && OfflineQueue.add(svc, goal)) {
                    val q = "इंटरनेट नहीं है। आपका काम सँभाल कर रख लिया है — नेटवर्क आते ही अपने-आप आगे करूँगी।"
                    DKState.replyFailed(q)
                    if (!silent) speaker.speak(q)
                    return
                }
                // 15 नवंबर 2026 (मालिक: "चैट में प्रॉब्लम नहीं आना चाहिए"): बातचीत थी तो पहले DK का अपना दिमाग;
                // गलती का संदेश साफ़ हिंदी में (पहले नीचे अंग्रेज़ी तकनीकी लाइन "(HTTP 404 …)" जुड़ती थी)
                if (e is kotlinx.coroutines.CancellationException) throw e
                // 17 नवंबर 2026: आज की मुफ़्त बातचीत पूरी = DK तय शब्द बोले-लिखे और रुके (अपना दिमाग़ भी नहीं)
                if (AiRouter.stopsTalk(e)) { AiRouter.stopped(e, speak = !silent); return }
                if (chatMode) ownMind(goal)?.let { say(it); return }
                val msg = ChatFlow.plain(brain.explainAll(e))
                DKState.replyFailed(msg)
                if (!silent) speaker.speak(msg)
                return
            }
            SpeedReport.ai(System.currentTimeMillis() - t0); SpeedReport.path(if (chatMode) "AI बातचीत" else "AI एजेंट")
            DKLog.d("AI ${System.currentTimeMillis() - t0}ms (${brain.lastUsed}): " + com.dk.assistant.agent.core.AppAgent.mask(resp.toString()))   // 16 दिसंबर 2026: OTP / कार्ड अंक log में नहीं
            // filler shuru nahi hua to rok do; bol raha ho to poora hone do (beech me na kate)
            if (filler != null) { if (filler.isActive && System.currentTimeMillis() - t0 < 1300) filler.cancel() else filler.join() }

            resp.optString("remember").takeIf { it.isNotBlank() }?.let { Memory.addFact(svc, it) }

            if (chatMode && !SearchPolicy.smallTalk(goal) && (resp.optBoolean("need_research", false) || resp.optBoolean("need_search", false))) {
                // AI ko taaza jaankari chahiye -> tez search (gehri research nahi)
                if (searchAndSay(goal, fillerSaid = filler != null && !filler.isCancelled, deep = false)) return
            }

            if (chatMode && resp.optBoolean("need_screen", false)) {
                chatMode = false; step--
                continue
            }

            // 4 दिसंबर 2026: खरीदारी में AI का बताया दाम कार्ड / स्क्रीन पर न हो = वह नहीं, स्क्रीन से पढ़े नतीजे
            val sayText = com.dk.assistant.agentic.MoneyLock.honest(resp.optString("say", "")).let { t ->   // 1 जनवरी 2027: "भुगतान कर दिया" कभी नहीं
                if (!shopGoal || chatMode || t.isBlank()) t
                else com.dk.assistant.agent.core.ShopCards.honestTalk(t, scan.cards, seenScreen).also { if (it != t) trace("दाम-सुधार", "AI ने जो दाम कहा वह स्क्रीन पर नहीं था - स्क्रीन वाले नतीजे बोले") }
            }
            autoS?.let { if (sayText.isNotBlank()) com.dk.assistant.auto.AutoLog.add(svc, "DK: " + sayText.take(160)) }
            val actions = resp.optJSONArray("actions")
            val hasActions = actions != null && actions.length() > 0
            // 1 जनवरी 2027 (मालिक: "कभी बोलता है हो गया, लेकिन करता नहीं"): एजेंटिक में "done" साफ़ न लिखा = पूरा नहीं ([com.dk.assistant.agentic.DoneRule])
            var done = com.dk.assistant.agentic.DoneRule.done(resp.has("done"), resp.optBoolean("done", !hasActions), hasActions, agOn, chatMode)
            if (!chatMode && selfLooks < com.dk.assistant.agentic.SelfLook.MAX && selfLook(resp)) {
                selfLooks++; wantShot = true
                feedback = "USER GOAL (same task, continue): $goal" + ownNote + "\n" + com.dk.assistant.agentic.SelfLook.NOTE + agNote
                continue
            }
            when (idleAgain(resp, hasActions, agOn, chatMode)) { 1 -> { feedback = "USER GOAL (same task, continue): $goal" + ownNote + com.dk.assistant.agentic.DoneRule.NOTE + agNote; continue }; 2 -> { sayFailed(com.dk.assistant.agentic.DoneRule.STOP); return } }

            // v3.33: कार्ट वाला काम "पूरा" बताने से पहले स्क्रीन पर पुष्टि देखो (बोलना जाँच के बाद)
            val cartCheck = cartGoal && done && !chatMode
            // v3.46: मैसेज डिलीट भी - स्क्रीन पर "This message was deleted" दिखे बिना "डिलीट हो गया" नहीं
            val delCheck = deleteGoal && done && !chatMode && !cartCheck
            // Bolna aur kaam saath-saath
            // v3.51: "कर दिया/भेज दिया" वाली बात कदम चलने से पहले ही बोल दी जाती थी - कदम फेल हो तब भी (= झूठ).
            // अब ऐसा दावा कदमों के नतीजे देखकर ही बोलो; "खोल रहा हूँ" जैसी बात पहले जैसी साथ-साथ.
            // 4 दिसंबर 2026 (मालिक: "हो गया तभी जब स्क्रीन पर सबूत"): ऐप के अंदर का काम = पहले स्क्रीन पर सबूत, फिर बोलना
            val proofHold = done && inApp && !chatMode && !cartCheck && !delCheck && HonestGuard.claimsDone(sayText)
            val holdSay = done && hasActions && !cartCheck && !delCheck && HonestGuard.claimsDone(sayText) && !proofHold
            // 1 जनवरी 2027 (मालिक: "कुछ भी बोला तो पहले ही बोल देता - हाँ कर दिया, फिर बोलता है ऐप ओपन कर रहा हूँ"): बीच के कदम के साथ AI का
            // "कर दिया / ऐड कर दिया" (या एजेंटिक में कोई भी बात) नहीं बोलना - हर कदम के बाद उसका सच्चा नतीजा खुद बोला जाता है
            val earlySay = !chatMode && hasActions && !done && (agOn || HonestGuard.claimsDone(sayText))
            val speakJob = if (sayText.isNotBlank() && !cartCheck && !delCheck && !holdSay && !proofHold && !earlySay) scope.launch { say(sayText) } else null

            val results = StringBuilder()
            val prevPkg = svc.currentPackage()
            var opensApp = false
            val ran = mutableListOf<JSONObject>()   // 16 दिसंबर 2026: इस जवाब के असल में चले कदम (असर की जाँच के लिए)
            if (hasActions) {
                DKState.set(Mode.WORKING)
                var moved = false   // 4 दिसंबर 2026: खरीदारी में स्क्रीन बदलने वाले कदम के बाद बाकी अंधे क्लिक नहीं - पहले स्क्रीन देखो
                for (i in 0 until actions!!.length()) {
                    coroutineContext.ensureActive()
                    val a = actions.optJSONObject(i) ?: continue
                    // 7 दिसंबर 2026 (मालिक: स्पीड, चरण 3d): खरीदारी के बाहर, नई स्क्रीन के id पर न टिकने वाला कदम (लिखो / Enter / स्क्रॉल / वापस / रुको)
                    // उसी जवाब में चलता है (ज़्यादा से ज़्यादा 4) - हर बार AI से नया जवाब नहीं. id वाला क्लिक पहले जैसा रुकता है.
                    if (moved && inApp && !shopGoal && i < com.dk.assistant.agent.core.AppAgent.CHAIN_MAX && com.dk.assistant.agent.core.AppAgent.chainSafe(a)) {
                        svc.waitSettle(svc.currentPackage(), false, 1500); moved = false
                    }
                    if (inApp && !shopGoal && moved) {   // 4 दिसंबर 2026: हर ऐप में एक बार में एक कदम
                        results.append(com.dk.assistant.agent.core.ShopQuery.SKIP_NOTE + "\n")
                        done = false
                        break
                    }
                    if (shopGoal && moved) {
                        results.append(com.dk.assistant.agent.core.ShopQuery.SKIP_NOTE + "\n")
                        done = false
                        break
                    }
                    if (a.optString("type") == "look") { wantShot = true; done = false; continue }
                    if (a.optString("type") == "ask") {
                        speakJob?.join()
                        say(a.optString("question", "क्या मैं आगे बढ़ूँ?"))
                        DKState.set(Mode.LISTENING)
                        val ans = svc.hearForAgent() ?: "(user ne kuch nahi bola)"
                        DKState.user(ans)
                        DKLog.d("User answer: $ans")
                        results.append("ask -> USER ANSWERED: \"$ans\"\n")
                        done = false
                        break
                    }
                    if (a.optString("type") in APP_OPENERS) opensApp = true
                    // ऑटोनोमस: भेजना / पोस्ट / डिलीट जैसा कदम = पुष्टि वाला switch चालू हो तो पहले एक बार पूछो
                    autoS?.let { s ->
                        if (s.confirm && com.dk.assistant.auto.AutoSafety.irreversible(a, s.screen, s.pkg)) {
                            speakJob?.join()
                            val what = com.dk.assistant.auto.AutoSafety.describe(a, s.screen)
                            say("यह कदम वापस नहीं होगा: $what। क्या मैं करूँ? हाँ या नहीं बोलिए।")
                            DKState.set(Mode.LISTENING)
                            val ans = svc.hearForAgent()
                            ans?.let { DKState.user(it) }
                            val yes = com.dk.assistant.auto.AutoSafety.yes(ans)
                            com.dk.assistant.auto.AutoLog.add(svc, "पुष्टि माँगी ($what): " + if (yes) "हाँ" else "नहीं / जवाब नहीं")
                            if (!yes) { say("ठीक है, यह कदम नहीं किया। काम यहीं रोक दिया।"); return }
                            DKState.set(Mode.WORKING)
                        }
                    }
                    // 16 नवंबर 2026 (ऑडिट G3): भुगतान / ऑर्डर / डिलीट, और बिना कहे भेजना / पोस्ट = मालिक की अपनी "हाँ".
                    // AI का "पूछ लिया / हाँ मिल गया" नहीं चलता - स्क्रीन की कोई लिखावट AI को बहका भी दे तो मालिक की "हाँ" चाहिए.
                    // 18 नवंबर 2026 (मालिक: कार्ड पॉप-अप नहीं): स्क्रीन का कार्ड नहीं - DK आवाज़ में एक बार पूछता है, ऐप मालिक का जवाब खुद सुनता है.
                    // 25 नवंबर 2026 (शॉपिंग एजेंट, DK मास्टर चालू): भुगतान वाला बटन कभी नहीं (मालिक को सौंपो);
                    // कार्ट में डालना = मालिक ने खुद न कहा हो तो पहले पूछो. खरीदें / ऑर्डर = नीचे वाला पुराना "हाँ" कार्ड. मास्टर बंद = कुछ नहीं बदलता.
                    if (com.dk.assistant.agent.master.DkMaster.on(svc)) {
                        val subs = if (a.optString("type") == "steps") a.optJSONArray("steps")?.let { st -> (0 until st.length()).mapNotNull { st.optJSONObject(it) } }.orEmpty() else listOf(a)
                        val cod = com.dk.assistant.agent.master.ShopRules.codAsked(ownerWords(goal))     // 25 नवंबर 2026: खुद "कैश ऑन डिलीवरी" कहा
                        val hit = subs.map { com.dk.assistant.agent.core.OutsideText.label(it, seenScreen) }
                            .mapNotNull { l -> (if (cod) com.dk.assistant.agent.master.ShopRules.tap(l, true) else com.dk.assistant.agent.master.ShopRules.tap(l))?.let { it to l } }
                            .maxByOrNull { it.first.ordinal }
                        if (hit != null) {
                            val (k, lab) = hit
                            com.dk.assistant.agent.master.ActionLog.add(svc, "शॉपिंग बटन", "${k.hi}: ${lab.take(60)}")
                            if (k == com.dk.assistant.agent.master.ShopRules.Tap.PAY && !(agGrants.pay && !svc.hasPasswordField())) {
                                speakJob?.join()
                                com.dk.assistant.agent.master.ActionLog.add(svc, "रुका", "भुगतान - मालिक को सौंपा")
                                ShowPage.appNow(svc, pay = true)     // "पेज दिखाओ" = यही ऐप, यही स्क्रीन
                                say(com.dk.assistant.agent.master.ShopRules.PAY_HANDOVER)
                                return
                            }
                            if (k == com.dk.assistant.agent.master.ShopRules.Tap.CART && !agGrants.order && !com.dk.assistant.agent.master.ShopRules.cartAsked(goal) &&
                                !com.dk.assistant.agent.master.ShopRules.cartAsked(ownerWords(goal))) {
                                speakJob?.join()
                                say(com.dk.assistant.agent.master.ShopRules.askLine(k, lab))
                                DKState.set(Mode.LISTENING)
                                val ans = svc.hearForAgent()
                                ans?.let { DKState.user(it) }
                                val yes = com.dk.assistant.agent.core.ConfirmGate.isYes(ans.orEmpty())
                                com.dk.assistant.agent.master.ActionLog.add(svc, "पुष्टि", "कार्ट: " + if (yes) "हाँ" else "नहीं / जवाब नहीं")
                                if (!yes) { say("ठीक है, कार्ट में नहीं डाला — काम यहीं रोक दिया।"); return }
                                DKState.set(Mode.WORKING)
                            }
                        }
                        // 25 नवंबर 2026 (बुकिंग एजेंट): Book / Confirm ride / Reserve = हर बार ब्योरे के साथ मालिक की अपनी "हाँ" (भुगतान ऊपर ही रुक जाता है)
                        val trip = com.dk.assistant.agent.master.DkMaster.trip
                        val bk = subs.map { com.dk.assistant.agent.core.OutsideText.label(it, seenScreen) }
                            .firstOrNull { l -> com.dk.assistant.agent.master.BookRules.tap(l, trip != null) == com.dk.assistant.agent.master.BookRules.Tap.BOOK }
                        if (bk != null && !agGrants.order) {
                            speakJob?.join()
                            say(com.dk.assistant.agent.master.BookRules.askLine(trip, bk))
                            DKState.set(Mode.LISTENING)
                            val ans = svc.hearForAgent()
                            ans?.let { DKState.user(it) }
                            val yes = com.dk.assistant.agent.core.ConfirmGate.isYes(ans.orEmpty())
                            com.dk.assistant.agent.master.ActionLog.add(svc, "पुष्टि", "बुकिंग (${bk.take(40)}): " + if (yes) "हाँ" else "नहीं / जवाब नहीं")
                            if (!yes) { say("ठीक है, बुकिंग पक्की नहीं की — काम यहीं रोक दिया।"); return }
                            DKState.set(Mode.WORKING)
                        }
                    }
                    if (autoS == null) {
                        val k = com.dk.assistant.agent.core.OutsideText.kind(a, seenScreen, seenPkg)
                        // 25 नवंबर 2026 (मालिक): "कार्ट में ऐड करो" / "आगे प्रोसेस" / "कैश ऑन डिलीवरी कर दो" खुद कहा = वही कदम तुरंत, दोबारा नहीं पूछना
                        val ownerSaid = k == com.dk.assistant.agent.core.OutsideText.Kind.PAY && com.dk.assistant.agent.master.ShopRules.ownerSaid(
                            (if (a.optString("type") == "steps") a.optJSONArray("steps")?.let { st -> (0 until st.length()).mapNotNull { st.optJSONObject(it) } }.orEmpty() else listOf(a))
                                .map { com.dk.assistant.agent.core.OutsideText.label(it, seenScreen) }, ownerWords(goal), com.dk.assistant.agent.core.OutsideText::isPayLabel)
                        if (ownerSaid) DKLog.d("शॉपिंग: मालिक ने खुद कहा - बिना दोबारा पूछे")
                        // 31 दिसंबर 2026: एजेंटिक मोड में मालिक ने अनुमति दी = ऑर्डर / बुकिंग बिना दोबारा पूछे; "Pay" वाला बटन सिर्फ़ भुगतान की अनुमति से (PIN / पासवर्ड स्क्रीन कभी नहीं)
                        val agAllowed = agOn && k == com.dk.assistant.agent.core.OutsideText.Kind.PAY && agGrants.order &&
                            (agGrants.pay || !Regex("(?i)(\\bpay\\b|pay now|payment|भुगतान|पेमेंट|\\bupi\\b|proceed to pay|send money|पैसे भेज)").containsMatchIn(com.dk.assistant.agent.core.OutsideText.label(a, seenScreen))) &&
                            !svc.hasPasswordField()
                        if (agAllowed) DKLog.d("एजेंटिक: मालिक की अनुमति - ${k.name} बिना दोबारा पूछे")
                        if (!ownerSaid && com.dk.assistant.agent.core.OutsideText.needsCard(k, goal) && !agAllowed) {
                            speakJob?.join()
                            val what = com.dk.assistant.auto.AutoSafety.describe(a, seenScreen)
                            say("${k.hi} वाला कदम: $what। क्या मैं करूँ? हाँ या ना बोलिए।")
                            DKState.set(Mode.LISTENING)
                            val ans = svc.hearForAgent()
                            ans?.let { DKState.user(it) }
                            val yes = com.dk.assistant.agent.core.ConfirmGate.isYes(ans.orEmpty())
                            DKLog.d("पुष्टि (आवाज़, ${k.name}): " + if (yes) "हाँ कहा" else "नहीं / जवाब नहीं")
                            if (!yes) { say("ठीक है, यह कदम नहीं किया — काम यहीं रोक दिया।"); return }
                            DKState.set(Mode.WORKING)
                        }
                    }
                    // 4 दिसंबर 2026 (मालिक: "पूरा वाक्य खोज-बॉक्स में"): AI ने लिखने / खोज में आदेश वाला वाक्य डाला = सही खोज-शब्द
                    if (inApp && searchTerm.isNotBlank()) {
                        val field = when (a.optString("type")) { "type" -> "text"; "app_search", "shop_search" -> "query"; else -> "" }
                        if (field.isNotEmpty()) com.dk.assistant.agent.core.AppAgent.fixTyped(a.optString(field), goal, searchTerm)?.let { q ->
                            trace("खोज-सुधार", "\"${a.optString(field).take(40)}\" की जगह \"$q\""); a.put(field, q)
                        }
                        if (field.isNotEmpty()) trace("खोज", "${a.optString("type")}: \"${a.optString(field).take(40)}\"")
                    }
                    val addCard = if (shopGoal && a.optString("type") == "click") addCardFor(scan, a, seenScreen) else null
                    val wrongAdd = if (cartGoal && addCard != null) wrongAddNote(addCard, searchTerm.ifBlank { com.dk.assistant.agent.core.AppAgent.cleanQuery(goal) }) else null
                    if (wrongAdd != null) { results.append(wrongAdd); continue }
                    // 1 जनवरी 2027: कार्ट-बार छिपा हो तो भी पहले से पड़ी चीज़ें गिनो (इस ऐप में आख़िरी देखी गिनती)
                    val cartBefore = if (addCard != null) cartBase(seenScreen, seenPkg) else 0
                    // 31 दिसंबर 2026 (मालिक): OTP = सिर्फ़ अनुमति हो तो SMS notification से खुद भरो; नहीं = पूछो. OTP log / AI को नहीं जाता
                    if (a.optString("type") == "fill_otp") {
                        speakJob?.join()
                        if (!fillOtp(agGrants.otp, results)) { done = false; break }
                        ran.add(a); moved = true
                        continue
                    }
                    // 1 जनवरी 2027 (मालिक, वीडियो: "जो सच में हो रहा था, वही बोल रहा था - ऐप ओपन कर रहा हूँ, फिर ऐप ओपन हो गया"):
                    // कदम की लाइन कदम से पहले ("... कर रहा हूँ"), और नतीजा देखकर बाद में ("... खुल गया") - पहले से या बाद में झूठा नहीं
                    if (cartGoal && addTapBase == null && (addCard != null || com.dk.assistant.agent.core.ShopCards.isAddTap(a.optString("type"),
                            com.dk.assistant.agent.core.OutsideText.label(a, seenScreen)))) { addTapBase = seenScreen; addTapCount = cartBase(seenScreen, seenPkg) }
                    if (!chatMode && a.optString("type") != "fill_otp") narrateStep(a, "OK", stepVoice, seenScreen, agOn, silent)
                    val ta = System.currentTimeMillis()
                    val r = performStay(a, results)
                    ran.add(a)
                    if (!chatMode) afterStep(a, r, seenScreen, results)
                    // 31 दिसंबर 2026 (मालिक: "जो सच में करेगा, वही बोलेगा"): एजेंटिक मोड में हर कदम चलने के बाद उसका नतीजा देखकर छोटी लाइन
                    // 31 दिसंबर 2026 (मालिक: "एक चीज़ पे टैप कर रहा है तो एक ही बार बोले"): वही लाइन दोबारा नहीं ([com.dk.assistant.agentic.StepVoice]);
                    // पट्टी में हर असली कदम (मोड चाहे जो हो), पासवर्ड वाले खाने का लिखा कभी नहीं
                    // ऐप फ़ोन में नहीं = उसी की असली वेबसाइट ब्राउज़र में (मालिक: "ऐप नहीं तो ब्राउज़र में Domino's")
                    if (agOn && a.optString("type") == "open_app" && HonestGuard.actionFailed(r))
                        com.dk.assistant.agentic.AgenticCore.siteFor(goal + " " + a.optString("name"))?.let { results.append("NOTE: the app is not installed - open this website in the browser instead: {\"type\":\"open_url\",\"url\":\"$it\"} and do the same work there.\n") }
                    // 16 दिसंबर 2026 (Inspector): कदम नंबर + ऐप + समय; लिखा गया text log में नहीं (सिर्फ़ लंबाई)
                    WL.action(WLC.AGENT, "$step [${seenPkg.ifBlank { "?" }}] " + (if (a.has("text") && svc.hasPasswordField()) "${a.optString("type")} (छिपा - पासवर्ड वाली स्क्रीन)" else com.dk.assistant.agent.core.AppAgent.mask(com.dk.assistant.auto.AutoSafety.describe(a, seenScreen)).take(120)), r)
                    DKLog.d("PC-कदम $step [${seenPkg.ifBlank { "?" }}] ${a.optString("type")}${if (a.has("text")) " (${a.optString("text").length} अक्षर)" else ""} -> ${com.dk.assistant.agent.core.AppAgent.mask(r.take(120))} (${System.currentTimeMillis() - ta}ms)")
                    if (addCard != null && addProof(goal, addCard, scan, cartBefore, r, results)) cartProved = addCard
                    if (a.optString("type") == "youtube_play" && r.startsWith("PLAYING")) done = true
                    results.append("${a.optString("type")} -> $r\n")
                    if (com.dk.assistant.agent.core.ShopQuery.movesScreen(a.optString("type"))) moved = true
                    if (!chatMode) {   // 4 दिसंबर 2026: काम की हालत सहेजो (बाद में "आगे बढ़ाओ" = वहीं से)
                        memoSteps.append(a.optString("type")).append(" -> ").append(com.dk.assistant.agent.core.AppAgent.mask(r.take(60))).append("; ")
                        com.dk.assistant.agent.android.AppAgentStore.save(svc, com.dk.assistant.agent.core.AppAgent.Memo(memoGoal, svc.currentPackage(), memoSteps.toString(), System.currentTimeMillis()))
                    }
                    if (autoS == null && inApp && stuck.note(com.dk.assistant.auto.AutoSafety.sig(a, step), HonestGuard.actionFailed(r))) {
                        speakJob?.join()
                        sayFailed("मैं अटक गई — यह कदम लगातार ${stuck.fails} बार (हर बार अलग तरीके से) नहीं हो पाया: " + com.dk.assistant.auto.AutoSafety.describe(a, seenScreen) +
                            "। इसलिए काम यहीं रोक दिया।")
                        return
                    }
                    if (HonestGuard.actionFailed(r)) com.dk.assistant.agentic.AgenticCore.otherWay(stuck.fails)?.let { results.append(it) }
                    // ऑटोनोमस: हर कदम लॉग में; बार-बार fail / वही कदम बार-बार = रुककर बताओ (अंतहीन कोशिश नहीं)
                    autoS?.let { s ->
                        com.dk.assistant.auto.AutoLog.add(svc, "कदम: " + com.dk.assistant.auto.AutoSafety.describe(a, s.screen) + " → " + r.take(120))
                        if (s.stuck.note(com.dk.assistant.auto.AutoSafety.sig(a, step), HonestGuard.actionFailed(r))) {
                            val m = "मैं इस काम में अटक गई — एक ही कदम बार-बार नहीं हो पा रहा, इसलिए रुक गई। आखिरी नतीजा: ${r.take(80)}"
                            com.dk.assistant.auto.AutoLog.add(svc, "रुका: अटक गया")
                            sayFailed(m); return
                        }
                    }
                    // 7 दिसंबर 2026 (स्पीड, चरण 2a): स्क्रीन बदली (event) तो तुरंत अगला कदम; नहीं तो पहले जितना ही (250ms)
                    UiPulse.during(svc) { UiPulse.await(UiPulse.now(), 250) }
                }
            }

            if (!chatMode && ran.isNotEmpty()) {
                lastKey = com.dk.assistant.agent.core.ProgressGuard.keyOf(ran)
                lastEffectful = com.dk.assistant.agent.core.ProgressGuard.effectful(ran)
                lastFailed = results.lines().any { HonestGuard.actionFailed(it.substringAfter("-> ", "")) }
            }

            if (done && cartCheck) {
                val tv = System.currentTimeMillis()
                if (hasActions) svc.waitSettle(prevPkg, false, 3000)
                // 1 जनवरी 2027 (मालिक: "कार्ट में ऐड कर दे रहा है, पर बोलता है पुष्टि नहीं मिली" / "ऐड नहीं किया, पर बोला कर दिया"):
                // पहले पूरे काम की पहली स्क्रीन से तुलना होती थी - पहले से कार्ट में सामान हो तो "View cart" से झूठा हाँ, और ADD के बाद
                // कार्ड पर "− 1 +" दिखे तो भी ना. अब: (1) मालिक की चीज़ वाले कार्ड पर "− 1 +" (2) पहले ADD टैप से ठीक पहले की स्क्रीन से तुलना
                saveCartItem(svc.currentPackage(), searchTerm.ifBlank { com.dk.assistant.agent.core.AppAgent.cleanQuery(goal) })   // 2 जनवरी 2027: "फिर से ऐड करो" के लिए
                val (ok, seenCard) = cartProof(searchTerm.ifBlank { com.dk.assistant.agent.core.AppAgent.cleanQuery(goal) }, cartProved != null, addTapBase, addTapCount)
                if (cartProved == null && seenCard != null) cartProved = seenCard
                trace("कार्ट-जाँच", if (cartProved != null) "कार्ड पर सबूत: ${cartProved!!.name.take(40)}" else if (ok) "ADD के बाद कार्ट में जुड़ने का संदेश / गिनती" else if (addTapBase == null) "ADD / Add to cart टैप ही नहीं हुआ" else "पुष्टि नहीं दिखी")
                DKLog.d("जाँच: कार्ट ${if (ok) "में जुड़ना स्क्रीन पर दिखा" else "की पुष्टि स्क्रीन पर नहीं दिखी"} (${System.currentTimeMillis() - tv} ms)")
                val claims = Regex("(?i)cart|कार्ट|जोड़|डाल दिया|added").containsMatchIn(sayText)
                // 31 दिसंबर 2026 (मालिक: "Flipkart खोला, सर्च नहीं किया, कार्ट में नहीं डाला और बोल दिया कर दिया"): पुष्टि नहीं = काम पूरा नहीं.
                // पहले AI की कोई और बात (जैसे "Flipkart खोल दिया") सफलता बनकर DK लाइव तक जाती थी - अब पहले एक बार और कोशिश, फिर साफ़ FAILED
                if (!ok && cartTries < com.dk.assistant.agentic.AgenticCore.CART_TRIES && step < MAX_STEPS) {
                    cartTries++
                    trace("कार्ट-जाँच", "पुष्टि नहीं - कोशिश $cartTries/${com.dk.assistant.agentic.AgenticCore.CART_TRIES}, नया तरीका")
                    // 2 जनवरी 2027 (मालिक): दो बार उसी स्क्रीन पर नहीं हुआ = तीसरी बार ऐप बंद करके नए सिरे से (फिर सर्च, फिर प्रोडक्ट, फिर ADD)
                    if (com.dk.assistant.agentic.AgenticCore.restartTry(cartTries)) freshShop(svc.currentPackage())
                    results.append(com.dk.assistant.agentic.AgenticCore.cartWay(cartTries, searchTerm.ifBlank { com.dk.assistant.agent.core.AppAgent.cleanQuery(goal) }))
                    svc.waitSettle(prevPkg, opensApp)
                    feedback = "USER GOAL (same task, continue): $goal" + ownNote + "\nRESULTS OF YOUR LAST ACTIONS:\n$results" + agNote
                    continue
                }
                cartEnd(ok, cartProved, sayText, claims)
                return
            }
            if (done && delCheck) {
                val tv = System.currentTimeMillis()
                if (hasActions) svc.waitSettle(prevPkg, false, 3000)
                var ok = ActionCheck.deleteConfirmed(svc.readScreen().text)
                if (!ok) { delay(700); ok = ActionCheck.deleteConfirmed(svc.readScreen().text) }   // WhatsApp कभी थोड़ी देर में बदलता है
                DKLog.d("जाँच: मैसेज ${if (ok) "डिलीट होना स्क्रीन पर दिखा" else "डिलीट होने की पुष्टि स्क्रीन पर नहीं दिखी"} (${System.currentTimeMillis() - tv} ms)")
                if (ok) say(sayText.ifBlank { "मैसेज डिलीट हो गया, स्क्रीन पर पक्का दिखा।" })
                else sayFailed("मैंने कोशिश की, पर स्क्रीन पर मैसेज डिलीट होने की पुष्टि नहीं दिखी। एक बार चैट खोलकर देख लीजिए।")
                return
            }
            if (proofHold && done) {
                if (hasActions) svc.waitSettle(prevPkg, opensApp, 3000)
                val failed = results.lines().any { HonestGuard.actionFailed(it.substringAfter("-> ", "")) }
                val ok = !failed && com.dk.assistant.agent.core.AppAgent.proofOk(resp.optString("proof"), svc.readScreen().text)
                DKLog.d("सबूत-जाँच: ${if (ok) "स्क्रीन पर दिखा" else "नहीं दिखा"} (\"${resp.optString("proof").take(40)}\")")
                if (ok) { say(sayText); com.dk.assistant.caption.CaptionBus.finish(true, sayText); return }
                if (!proofAsked && step < MAX_STEPS) {
                    proofAsked = true; done = false
                    if (failed) results.append("NOTE: an action above FAILED, so the task is NOT done yet.\n")
                    results.append(com.dk.assistant.agent.core.AppAgent.PROOF_NOTE + "\n")
                } else {
                    sayFailed("मैंने कोशिश की, पर स्क्रीन पर काम पूरा होने का पक्का सबूत नहीं दिखा, इसलिए 'हो गया' नहीं कह रही। एक बार स्क्रीन देख लीजिए।")
                    return
                }
            }
            if (holdSay && done) {
                val failed = results.lines().any { HonestGuard.actionFailed(it.substringAfter("-> ", "")) }
                if (!failed) { say(sayText); com.dk.assistant.caption.CaptionBus.finish(true, sayText); return }
                DKLog.d("सच-जाँच: कदम फेल हुआ - \"${sayText.take(40)}\" नहीं बोला, AI से फिर देखने को कहा")
                WL.note(WLC.AGENT, "सच-जाँच", "कदम फेल था, इसलिए \"${sayText.take(60)}\" (हो गया) नहीं बोला - AI से फिर कोशिश करवाई", false)
                done = false
                results.append("NOTE: an action above FAILED, so the task is NOT done yet. Fix it, or tell the user honestly that it could not be done - never say it is done.\n")
            }
            if (done) {
                speakJob?.join()
                // 31 दिसंबर 2026 (मालिक: "झूठ-मूठ का 'हो गया' नहीं"): ✓ सिर्फ़ तब जब कोई कदम फेल नहीं हुआ; वरना ⚠
                if (!chatMode && (hasActions || step > 1)) {
                    val failedEnd = results.lines().any { HonestGuard.actionFailed(it.substringAfter("-> ", "")) }
                    com.dk.assistant.caption.CaptionBus.finish(!failedEnd, if (failedEnd) "कोई कदम पूरा नहीं हुआ, इसलिए काम पक्का नहीं हुआ।" else sayText.ifBlank { DKState.lastReply })
                }
                return
            }
            if (chatMode) chatMode = false   // AI ne actions diye - ab screen dekh kar kaam karo
            svc.waitSettle(prevPkg, opensApp) // naya app khule + screen tham jaye, tab agla kadam
            feedback = "USER GOAL (same task, continue): $goal" + ownNote + "\nRESULTS OF YOUR LAST ACTIONS:\n$results" + agNote
        }
        // v3.51: यह "पूरा" नहीं - Live को FAILED जाए ताकि वह "कर दिया" न बोले
        // 31 दिसंबर 2026 (मालिक): मोड बंद था और पुरानी 20 कदम की सीमा पर रुका = पूछो "एजेंटिक मोड ऑन कर दूँ?"; हाँ = ऑन करके वही काम फिर
        if (!agOn && !silent && autoS == null) {
            say(com.dk.assistant.agentic.AgenticCore.LIMIT_LINE)
            DKState.set(Mode.LISTENING)
            val ans = svc.hearForAgent()
            ans?.let { DKState.user(it) }
            if (com.dk.assistant.agent.core.ConfirmGate.isYes(ans.orEmpty())) {
                val err = com.dk.assistant.agentic.AgenticMode.setOn(svc, true)
                if (err != null) { sayFailed(err); return }
                say(com.dk.assistant.agentic.AgenticCore.toggleReply(com.dk.assistant.agentic.AgenticCore.Toggle.ON, false))
                execute(goal, note)
                return
            }
            sayFailed("ठीक है, काम यहीं रोक दिया - पूरा नहीं हुआ।")
            return
        }
        sayFailed("बहुत सारे स्टेप हो गए, मैंने काम यहीं रोक दिया - काम पूरा नहीं हुआ।")
    }

    private enum class ChatOut { DONE, SCREEN, SEARCH, THINK, SMALL }

    /**
     * Baatcheet ka jawab streaming se: AI jaise-jaise likhta hai, pehla vakya poora hote hi DK bolna shuru.
     * Kai keys ho to sabse tez/chalti hui (BrainManager race karata hai). Sab fail = DK khud bolkar kaaran batata hai.
     */
    private suspend fun chatStream(goal: String, note: String): ChatOut {
        DKState.set(Mode.THINKING)
        // 22 नवंबर 2026 (मालिक: "और क्या कर रहे हो / और सब बताओ" पर Tavily से ख़बरें): हाल-चाल = खोज का विकल्प ही नहीं
        val small = SearchPolicy.smallTalk(goal)
        val prompt = (if (note.isNotBlank()) "$note\n\n" else "") + "USER SAYS: $goal" +
            (if (small) "\n$SMALL_TALK_NOTE" else if (brain.canSearch()) "\nSEARCH AVAILABLE" else "") + (if (brain.canThink()) "\nTHINK AVAILABLE" else "")
        val ch = Channel<String>(Channel.UNLIMITED)
        var speakJob: Job? = null
        val buf = StringBuilder()
        val pend = StringBuilder()
        val shown = StringBuilder()
        val facts = mutableListOf<String>()
        var mode = 0            // 0 = abhi pata nahi, 1 = saada jawab, 2 = [SCREEN]/[SEARCH], 3 = JSON
        var tag = ""
        var sentCount = 0
        val t0 = System.currentTimeMillis()

        fun emit(raw: String) {
            var x = raw.trim()
            if (x.isEmpty()) return
            val yi = x.indexOf("[YAAD")
            if (yi >= 0) { x.substring(yi).substringAfter("]").trim().takeIf { it.isNotBlank() }?.let { facts.add(it) }; x = x.substring(0, yi).trim() }
            for (t in listOf("[SCREEN]", "[SEARCH]", "[THINK]")) if (x.contains(t)) { if (shown.isEmpty()) tag = t; x = x.replace(t, "").trim() }
            x = x.replace(Regex("[*#`]"), "").trim()
            if (x.isEmpty()) return
            shown.append(x).append(' ')
            synchronized(currentAnswer) { currentAnswer.append(x).append(' ') }
            // saada jawab (mode 1) screen par har shabd ke saath showLive() dikhata hai; yahan sirf baaki (JSON) ke liye
            if (mode != 1) DKState.replyLive(shown.toString().trim())
            if (sentCount == 0) DKLog.d("Deri: AI ka pehla vakya ${System.currentTimeMillis() - t0} ms")
            sentCount++
            if (!silent) {
                ch.trySend(x)
                if (speakJob == null) speakJob = scope.launch { speaker.speakStream(ch) }
            }
        }

        // v3.8: chat me jawab SHABD-SHABD (token) dikhe - poora vakya banne ka intezaar nahi.
        // (Awaaz ke liye vakya-tukde feed() hi banata hai.) YAAD / SCREEN jaise tag screen par na aayen.
        var lastShown = ""
        fun showLive() {
            var x = shown.toString() + pend.toString()
            x.indexOf("[YAAD").takeIf { it >= 0 }?.let { x = x.substring(0, it) }
            for (t in listOf("[SCREEN]", "[SEARCH]", "[THINK]")) x = x.replace(t, "")
            val ob = x.lastIndexOf('['); if (ob >= 0 && x.indexOf(']', ob) < 0) x = x.substring(0, ob)   // aadha tag
            x = x.replace(Regex("[*#`]"), "").replace(Regex("\\s+"), " ").trim()
            if (x.isNotEmpty() && x != lastShown) {
                if (lastShown.isEmpty()) DKLog.d("Deri: Send → स्क्रीन पर पहला शब्द ${System.currentTimeMillis() - (DKState.sentAt.takeIf { it > 0 && System.currentTimeMillis() - it < 120_000 } ?: t0)} ms")
                lastShown = x; DKState.replyLive(x)
            }
        }

        /** Tukdon ko vakya me todo: pehla vakya chhota (jaldi awaaz), baaki ~160 akshar tak */
        fun feed(d: String) {
            pend.append(d)
            while (true) {
                var cut = -1
                for (i in pend.indices) {
                    val c = pend[i]
                    if (c == '।' || c == '?' || c == '!' || c == '\n') { cut = i; break }
                    if (c == '.' && i + 1 < pend.length && pend[i + 1].isWhitespace()) { cut = i; break }
                }
                if (cut < 0) {
                    // v3.7: pehla tukda aur chhota (45) = awaaz jaldi shuru; नवंबर 2026: बैकअप मोड में 28
                    val limit = LiveHealth.cutLimit(sentCount, speaker.localOnly)
                    val minCut = LiveHealth.cutMin(sentCount, speaker.localOnly)
                    if (pend.length > limit) {
                        val c2 = pend.lastIndexOf(",").takeIf { it > minCut } ?: pend.lastIndexOf(" ").takeIf { it > minCut } ?: return
                        cut = c2
                    } else return
                }
                emit(pend.substring(0, cut + 1)); pend.delete(0, cut + 1)
            }
        }

        DKState.sentAt.takeIf { it > 0 && System.currentTimeMillis() - it < 120_000 }?.let {
            DKLog.d("Deri: Send → AI request ${System.currentTimeMillis() - it} ms (बीच की जाँचें)")
        }
        ModeTrack.call(ModeTrack.Ch.TEXT, if (speaker.localOnly) "बैकअप मोड (Live की जगह) • Gemini TTS / फ़ोन की आवाज़" else "")
        val full = try {
            brain.streamChat(prompt, "USER SAYS: $goal") { d ->
                buf.append(d)
                when (mode) {
                    0 -> {
                        val t = buf.toString().trimStart()
                        if (t.isEmpty()) return@streamChat
                        if (t[0] == '[') {
                            val close = t.indexOf(']')
                            if (close < 0 && t.length < 12) return@streamChat
                            val tg = if (close > 0) t.substring(0, close + 1).uppercase() else ""
                            if (tg == "[SCREEN]" || tg == "[SEARCH]" || tg == "[THINK]") { mode = 2; tag = tg } else { mode = 1; feed(t); showLive() }
                        } else if (t[0] == '{') mode = 3
                        else { mode = 1; feed(t); showLive() }
                    }
                    1 -> { feed(d); showLive() }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            ch.close(); throw e
        } catch (e: Exception) {
            DKLog.d("Chat stream fail: ${e.message}")
            ModeTrack.error(ModeTrack.Ch.TEXT, e.message ?: e.javaClass.simpleName)
            if (mode == 1) feed("\n")
            ch.close()
            speakJob?.join()
            if (shown.isNotEmpty()) { DKState.reply(shown.toString().trim()); return ChatOut.DONE }
            // AI nahi chala: pehle DK का अपना दिमाग (सीखा हुआ / आम बातें), warna DK khud bataye kya dikkat hai
            if (AiRouter.stopsTalk(e)) { AiRouter.stopped(e, speak = !silent); return ChatOut.DONE }
            ownMind(goal)?.let { say(it); return ChatOut.DONE }
            val why = brain.explainAll(e)
            DKState.replyFailed(why); if (!silent) speaker.speak(why)
            return ChatOut.DONE
        }

        ModeTrack.ok(ModeTrack.Ch.TEXT)
        if (mode == 3) {
            val o = try { JSONObject(full.substring(full.indexOf('{'), full.lastIndexOf('}') + 1)) } catch (_: Exception) { JSONObject().put("say", full) }
            when {
                o.optBoolean("need_screen") -> { ch.close(); return ChatOut.SCREEN }
                !small && (o.optBoolean("need_search") || o.optBoolean("need_research")) -> { ch.close(); return ChatOut.SEARCH }
            }
            o.optString("remember").takeIf { it.isNotBlank() }?.let { facts.add(it) }
            // 22 नवंबर 2026: कुछ मॉडल सादा जवाब {"response": "..."} में लपेटते हैं - "say" खाली हो तो वही अंदर का वाक्य
            val said = o.optString("say").ifBlank { ReplyShape.unwrap(full).takeIf { !it.trimStart().startsWith("{") }.orEmpty() }
            speaker.sentences(said).forEach { emit(it) }
        } else if (mode == 1) feed("\n")
        if (mode == 0 && full.isNotBlank()) speaker.sentences(full).forEach { emit(it) }
        ch.close()
        facts.forEach { Memory.addFact(svc, it) }
        if (mode == 2 || (tag.isNotEmpty() && shown.isEmpty())) {
            speakJob?.join()
            return when (tag) { "[SCREEN]" -> ChatOut.SCREEN; "[THINK]" -> ChatOut.THINK; else -> if (small) ChatOut.SMALL else ChatOut.SEARCH }
        }
        val answer = shown.toString().trim()
        if (answer.isEmpty()) {
            val m = "माफ़ कीजिए, जवाब खाली आया। एक बार फिर बोलिए।"
            DKState.reply(m); if (!silent) speaker.speak(m); return ChatOut.DONE
        }
        // 13 नवंबर 2026: Gemini ने googleSearch से खोजा = वाक्य के अंत में चिप + नीचे स्रोत (नहीं खोजा = null, कुछ नहीं)
        val ground = brain.lastGround
        DKState.reply(answer, emptyList(), ground)
        // roz seekho: agli baar yahi sawaal = turant jawab (ताज़ा खोज वाला जवाब नहीं - कल पुराना हो जाएगा)
        // 15 नवंबर 2026: खोज वाला जवाब भी - अगर सवाल न बदलने वाला हो ([OwnMind.learn])
        if (note.isBlank()) scope.launch(Dispatchers.IO) { OwnMind.learn(svc, goal, answer, ground != null) }
        speakJob?.join()
        // 17 नवंबर 2026 (DK बैकएंड): मुफ़्त बातचीत का 1 मिनट बचा = जवाब के बाद एक बार बताओ
        AiRouter.takeWarn()?.let { w -> DKState.hint(w); if (!silent) speaker.speak(w) }
        return ChatOut.DONE
    }

    /**
     * 14 नवंबर 2026 (मालिक): कोई key / AI न चले = DK का अपना दिमाग - पहले रोज़ का सीखा जवाब ([DkMind], इसी फ़ोन में),
     * फिर आम बोलचाल ([OfflineTalk.casual]). खोज / ताज़ा जानकारी वाली बात पर कुछ नहीं (अंदाज़ा = गलत जवाब) - null.
     */
    private fun ownMind(goal: String): String? {
        if (OfflineTalk.needsNet(goal)) return null
        try { LocalBrain.recall(svc, goal, exact = false) } catch (_: Exception) { null }?.let { DKLog.d("DK का अपना दिमाग: सीखा जवाब"); return it }
        val x = OfflineTalk.Ctx(Prefs.userName(svc), Prefs.assistantName(svc), java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY), (System.nanoTime() / 1000).toInt())
        return try { OfflineTalk.casual(goal, x) } catch (_: Exception) { null }?.also { DKLog.d("DK का अपना दिमाग: आम बात") }
    }

    /** Mushkil sawaal: sabse taakatwar model se soch-samajhkar jawab (orb "soch raha" rang dikhata hai) */
    private suspend fun thinkAndSay(goal: String): Boolean {
        DKState.set(Mode.THINKING); DKState.hint("गहराई से सोच रहा है…")
        return try {
            val r = brain.think(goal)
            if (r.text.isBlank()) false else {
                // sources sirf screen par (click ho sakne wale), awaaz me sirf jawab. Search nahi hua = sources khali
                DKState.reply(r.text, r.sources, r.g)
                // 13 नवंबर 2026: [n] निशान सिर्फ़ स्क्रीन के चिप के लिए - बोलकर कभी नहीं
                if (!silent) speaker.speak(WebCite.strip(r.text))
                // taaza (search wala) jawab yaad mat karo - kal purana ho jayega
                if (r.sources.isEmpty()) LocalBrain.learn(svc, goal, WebCite.strip(r.text))
                true
            }
        } catch (e: Exception) {
            DKLog.d("Gehri soch fail: ${e.message}")
            false
        }
    }

    /** 22 नवंबर 2026: हाल-चाल / small talk - खोज नहीं, ख़बरें नहीं, दोस्त की तरह छोटा जवाब */
    private val SMALL_TALK_NOTE = "This is casual small talk (greeting / how are you / what are you doing / tell me more). " +
        "Do NOT search, do NOT reply [SEARCH] or need_search, and do NOT list today's news, events or special days. " +
        "Reply warmly like a friend in 1-2 short natural Hindi sentences and ask what they would like to do."
    private val SEARCH_FAILED_NOTE = "INTERNET SEARCH FAILED (Tavily, Exa and Google search were all tried). Do NOT reply [SEARCH]. " +
        "Start your reply with exactly \"${WebSearch.ALL_FAILED_LINE}।\" then answer from your own knowledge, and say it may not be the latest. " +
        "Never invent exact live figures (today's price, score, weather, results) - for those just say you could not check right now."

    private suspend fun searchAndSay(goal: String, fillerSaid: Boolean = false, deep: Boolean = false, thorough: Boolean = false, asked: Boolean = false): Boolean {
        // 14 नवंबर 2026 (मालिक: "चैट में सच में खोजे और लाइव दिखे कौन-कौन सी वेबसाइट"): DK होम चैट में लाइव सर्च कार्ड - असली साइटें
        com.dk.assistant.dkai.DkaiSearchLive.start(goal)
        // v3.29 (user ki maang): search karna pade to sach bolo - "एक सेकंड, सर्च करके बताता हूँ" (search saath-saath chalta hai, deri nahi)
        DKState.set(Mode.THINKING); DKState.hint(if (deep) "इंटरनेट पर गहराई से खोज रहा है…" else "इंटरनेट पर खोज रहा है…")
        return try {
            val r = kotlinx.coroutines.coroutineScope {
                val d = async(Dispatchers.IO) { brain.search(goal, deep, thorough, asked = asked) }
                // 30 नवंबर 2026 (मालिक: "जो चीज़ तुरंत मिल जाए उसमें नहीं"): पहले खोज शुरू होते ही बोलता था. अब [SlowAck.SEARCH_DELAY_MS]
                // में जवाब आ गया = कुछ नहीं, सीधे जवाब; तभी भी चल रहा हो तभी "एक सेकंड, सर्च करके बताती हूँ"
                var ackStarted = false
                val ackJob = if (!silent && !fillerSaid) launch {
                    delay(SlowAck.SEARCH_DELAY_MS)
                    if (d.isCompleted) return@launch
                    ackStarted = true
                    val ack = Lang.pick("एक सेकंड, सर्च करके " + (if (Prefs.voiceGender(svc) != "male") "बताती हूँ।" else "बताता हूँ।"), "One second, let me search and tell you.")
                    try { speaker.speakQuick(ack) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Quiet.note(e) }
                } else null
                val out = d.await()
                if (ackJob != null && !ackStarted) ackJob.cancel()
                out
            }
            if (r.text.isBlank()) { com.dk.assistant.dkai.DkaiSearchLive.cancel(); false } else {
                com.dk.assistant.dkai.DkaiSearchLive.add(Grounding.sites(r.sources))
                // screen par jawab + kahan se mila (click ho sakne wale links); bolkar sirf jawab
                DKState.reply(r.text, r.sources, r.g)
                if (!silent) speaker.speak(WebCite.strip(r.text))   // [n] निशान बोले नहीं जाते
                true
            }
        } catch (e: kotlinx.coroutines.CancellationException) { com.dk.assistant.dkai.DkaiSearchLive.cancel(); throw e
        } catch (e: Exception) {
            com.dk.assistant.dkai.DkaiSearchLive.cancel()
            DKLog.d("Search fail: ${e.message?.take(120)}")
            // "no_search_needed" = खोज की ज़रूरत ही नहीं थी (सामान्य ज्ञान) - वह "खोज नहीं हो पाई" नहीं
            if (e.message != "no_search_needed") searchFailed = true
            false
        }
    }

    /** v3.93: इस सवाल पर इंटरनेट खोज (Tavily -> Exa -> Gemini) हुई पर तीनों न चलीं */
    @Volatile private var searchFailed = false

    /** Kya yeh phone par kuch karne ki command hai? (nahi to normal baatcheet) */
    private fun looksLikePhoneTask(t: String): Boolean {
        val words = listOf(
            "खोल", "open", "चला", "play", "बजा", "सर्च", "search", "ढूंढ", "ढूँढ", "भेज", "send", "मैसेज", "message",
            "कॉल", "call", "फोन लगा", "डिलीट", "delete", "हटा", "मिटा", "पोस्ट", "post", "शेयर", "share", "टाइप", "type",
            "लिखो", "लिख दो", "क्लिक", "click", "दबा", "टैप", "tap", "स्क्रॉल", "scroll", "नीचे", "ऊपर", "वापस", "back",
            "होम", "home", "बंद कर", "चालू कर", "on कर", "off कर", "ऑन", "ऑफ", "वाईफाई", "वाई-फाई", "wifi", "wi-fi",
            "ब्लूटूथ", "bluetooth", "टॉर्च", "torch", "फ्लैश", "वॉल्यूम", "volume", "ब्राइटनेस", "brightness", "सेटिंग", "setting",
            "फोटो", "photo", "गैलरी", "gallery", "कैमरा", "camera", "वीडियो", "video", "गाना", "song", "यूट्यूब", "youtube",
            "फेसबुक", "facebook", "व्हाट्सएप", "whatsapp", "इंस्टा", "insta", "ऐप", "app", "स्क्रीन", "screen", "नोटिफिकेशन",
            "notification", "डाउनलोड", "download", "इंस्टॉल", "install", "अलार्म", "alarm", "रिमाइंडर", "मैप", "map",
            "रास्ता", "chrome", "क्रोम", "गूगल पर", "लाइक", "like", "सब्सक्राइब", "subscribe", "कमेंट", "comment",
            "रिप्लाई", "reply", "पढ़ो", "read", "दिखा", "show", "select", "सेलेक्ट", "कॉपी", "copy", "पेस्ट", "paste",
            "लाइट", "light", "फ्लैशलाइट", "लॉक", "lock", "अनलॉक", "unlock", "क्लोज", "close", "कार्ट", "cart", "खरीद",
            "buy", "ऑर्डर", "order", "फ्लिपकार्ट", "flipkart", "अमेज़न", "अमेजन", "amazon", "मीशो", "meesho", "ज़ेप्टो",
            "जेप्टो", "zepto", "ब्लिंक", "blinkit", "इंस्टामार्ट", "instamart", "स्विगी", "swiggy", "ज़ोमैटो", "zomato",
            "देख", "क्या लिखा", "क्या है स्क्रीन", "जाओ", "जा ", "रोक", "pause", "अगला", "next", "आवाज़ बढ़ा", "आवाज़ कम",
            "साइलेंट", "silent", "स्क्रीनशॉट", "screenshot", "हटाओ", "जोड़", "add",
            // 1 जनवरी 2027 (मालिक: "एक रेड बुल भी ऐड कर दो" = बातचीत मान लिया जाता था)
            "ऐड कर", "एड कर", "डाल दो", "डालो", "मंगा", "मँगा", "में ड कर"
        )
        return words.any { t.contains(it) }
    }

    companion object {
        const val MAX_STEPS = 20
        /** 2 जनवरी 2027: पिछला कार्ट वाला सामान (सिर्फ़ नाम + ऐप) - "फिर से ऐड करो" के लिए */
        private const val LAST_CART = "dk_last_cart"
        /** 31 दिसंबर 2026: बड़ा काम देखकर "एजेंटिक मोड ऑन कर दूँ?" वाला सुझाव 10 मिनट में एक बार से ज़्यादा नहीं */
        @Volatile var agSuggestedAt = 0L
        /** 31 दिसंबर 2026: एजेंटिक मोड में हर असली कदम की छोटी बात (DK लाइव लगाता है, वह अपनी आवाज़ में बोलता है) */
        @Volatile var stepSink: ((String) -> Unit)? = null
        /** "X भी ..." वाला नया काम पिछले काम के पूरा होने का इतना इंतज़ार करता है */
        const val FOLLOW_WAIT_MS = 180_000L
        /** Ye actions naya app/screen kholte hain - agle kadam se pehle uske khulne ka intezaar */
        val APP_OPENERS = setOf("open_app", "youtube_search", "youtube_play", "music_play", "web_search", "open_url", "shop_search",
            "directions", "navigate", "map_search", "nearby_go", "open_settings", "dial")
        const val CREATOR_ANSWER = AssistantBrand.CREATOR_ANSWER
    }

    /** DK की आवाज़ लड़की वाली? ("रही हूँ" / "रहा हूँ") - [BrainManager] वाला ही नियम */
    private fun dkFemaleVoice(): Boolean = try {
        !JarvisMode.on(svc) && GirlfriendPersona.female(Prefs.voiceGender(svc)) && !AssistantPersona.male(svc)
    } catch (_: Exception) { false }

    /** मालिक के अपने हाल के शब्द (AI का लिखा goal नहीं) - 3 मिनट की बातें; कुछ नहीं तो लिखा हुआ काम ([goal], जैसे टाइप किया हुक्म) */
    private fun ownerWords(goal: String): String {
        val now = System.currentTimeMillis()
        val said = DKState.userTurns().filter { now - it.second in 0..180_000L }.joinToString(" । ") { it.first }
        return said.ifBlank { goal }
    }
}
