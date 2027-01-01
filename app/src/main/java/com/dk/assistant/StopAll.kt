package com.dk.assistant

import org.json.JSONObject

/**
 * 30 नवंबर 2026 (मालिक: "गलती से कोई काम बोल दूँ, वो रनिंग में हो और जल्दी से बोलूँ 'डीके, सब काम रोक दो' - तो इमरजेंसी में
 * जो भी काम चल रहा है फटाक से रुक जाए, और ऊपर island में दिखे कि काम रुक गया"):
 *
 * [match] = pure पहचान ("सब काम रोक दो", "सारे काम बंद करो", "stop everything", "इमरजेंसी स्टॉप").
 * [now] = एक ही जगह से सब कुछ बंद: कामों की कतार, फ़ोन वाला AI एजेंट, सोशल पोस्ट, ऑटोनोमस + कोडिंग, DK कंप्यूटर,
 * सोशल रिव्यू, AI ऐप से बातचीत, वीडियो स्टूडियो, ऐप स्टूडियो, DK का बोलना. island में "सब काम रोक दिया गया" [SHOW_MS] तक.
 * तय समय वाले (शेड्यूल) काम नहीं मिटते - वे "चल" नहीं रहे.
 */
object StopAll {
    /** island में "रोक दिया गया" इतनी देर (IslandCore.DONE_SHOW_MS जितना) */
    const val SHOW_MS = IslandCore.DONE_SHOW_MS
    const val KEY = "stop_all"
    const val TITLE = "सब काम"
    const val SHOWN = "सब काम रोक दिया गया"
    const val SAY = "ठीक है, सारे काम तुरंत रोक दिए।"
    const val NOTE = "STOPPED_ALL: the user said stop all work - every running task (task list, phone agent, social post, computer, coding, studio) " +
        "was stopped at once on the phone. Say only \"ठीक है, सारे काम रोक दिए।\" - do NOT call any tool and do NOT start anything again."
    /** 30 नवंबर 2026: रद्द हुए Live tool का जवाब (Gemini उसका इंतज़ार न करे, और उसे फिर से शुरू न करे) */
    const val CANCELLED_NOTE = "CANCELLED: the user said stop all work, so this task was stopped midway on the phone. Do NOT retry it and do NOT call it again."

    private val ALL = setOf("सब", "सारे", "सारा", "सारी", "सभी", "पूरा", "पूरे", "all", "everything", "sab", "saare", "sara", "sare", "sabhi", "सबकुछ", "sabkuch")
    private val WORK = setOf("काम", "कामों", "टास्क", "task", "tasks", "work", "kaam", "प्रोसेस", "process", "कुछ", "kuch")
    private val STOPW = setOf("बंद", "स्टॉप", "stop", "cancel", "कैंसल", "कैंसिल", "रद्द", "ruko", "roko", "rok", "band", "halt", "abort")
    private val EMERGENCY = setOf("इमरजेंसी", "इमर्जेंसी", "एमरजेंसी", "emergency")
    /** "सब ऐप बंद करो" / "सब लाइट बंद करो" = फ़ोन का काम; "मत रोको" = रोकना नहीं */
    private val NOT = setOf("ऐप", "app", "apps", "लाइट", "light", "वाईफाई", "wifi", "ब्लूटूथ", "bluetooth", "नोटिफिकेशन", "notification", "notifications",
        "टैब", "tab", "tabs", "अलार्म", "alarm", "मत", "नहीं", "नही", "dont", "don", "mat", "nahi", "गाने", "गाना", "वीडियो", "video", "खिड़की", "window", "डाउनलोड", "download")
    private val SPLIT = Regex("[^\\p{L}\\p{M}\\p{N}]+")

    private fun stopWord(w: String) = w in STOPW || w.startsWith("रोक") || w.startsWith("रुक")

    /** pure: "सब काम रोक दो" जैसी बात? (छोटी बात ही - लंबे वाक्य में किसी और चीज़ का ज़िक्र हो सकता है) */
    fun match(raw: String): Boolean {
        val w = raw.lowercase().split(SPLIT).filter { it.isNotBlank() }
        if (w.isEmpty() || w.size > 9) return false
        if (!w.any { stopWord(it) }) return false
        if (w.any { it in NOT }) return false
        if (w.any { it in EMERGENCY }) return true
        val all = w.any { it in ALL }
        return all && (w.any { it in WORK } || w.size <= 4)
    }

    /**
     * 15 दिसंबर 2026 (मालिक: "काम रोकना हो तो कभी-कभी नहीं रुकता"): पहले फ़ोन खुद सिर्फ़ "सब काम रोक दो" पहचानता था; अकेला
     * "रुको" / "stop" / "बस करो" (कतार के बाहर) Gemini के भरोसे था - वह कभी tool नहीं बुलाता = काम चलता रहता.
     * अब कोई काम सच में चल रहा हो [busy] तो छोटा "रुको" भी = सब तुरंत बंद. pure.
     */
    fun quick(raw: String, busy: Boolean): Boolean = match(raw) || (busy && (TaskQueue.isStop(raw.trimEnd('…')) || dropWork(raw.trimEnd('…'))))

    /**
     * 31 दिसंबर 2026 (मालिक: "स्टॉप बोले या 'सब काम रोक दो' तो तुरंत सब रुके; 'यह काम छोड़ दो' / 'वह काम छोड़ दो' भी सुन ले"):
     * काम चलते समय छोटा "यह काम छोड़ दो / रहने दो / स्टॉप स्टॉप / DK रुको / कैंसल करो" = रोकना. pure.
     */
    fun dropWork(raw: String): Boolean {
        val t = raw.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), " ").trim()
        if (t.isEmpty() || t.split(' ').size > 7) return false
        if (t.split(' ').any { it in NOT }) return false
        return DROP.containsMatchIn(t)
    }

    private val DROP = Regex("^(?:(?:अरे|ओ|dk|डीके|डी के|भाई|यार)\\s+)*(?:(?:ये|यह|वो|वह|इस|उस|इसे|उसे|अभी\\s+का|ye|yeh|wo|woh|is|us)\\s+)?(?:(?:काम|टास्क|task|kaam)\\s+(?:को\\s+)?)?" +
        "(?:छोड़\\s*दो|छोड़ो|छोड़\\s*दीजिए|छोड़िए|रहने\\s*दो|रहने\\s*दीजिए|रोक\\s*दो|रोको|रुको|रुक\\s*जाओ|स्टॉप(?:\\s+करो)?|स्टॉप\\s+स्टॉप|stop(?:\\s+it)?|stop\\s+stop|" +
        "कैंसल\\s*करो|कैंसिल\\s*करो|cancel(?:\\s+it)?|chhod\\s*do|chodo|rehne\\s*do|band\\s*karo|बंद\\s*करो|मत\\s*करो)(?:\\s+(?:दो|ना|अभी|प्लीज|please|यार|भाई|बस))*$")

    /** अभी फ़ोन पर सच में कोई काम चल रहा है? (DK का फ़ोन वाला काम / कतार / DK कंप्यूटर / कोडिंग…) */
    fun busy(svc: DKAccessibilityService?): Boolean = try {
        WorkAwake.agentNow() != null || TaskStatus.all().any { it.active } || svc?.agent?.isBusy == true ||
            com.dk.assistant.agent.android.SocialAgent.busy()
    } catch (_: Exception) { false }

    @Volatile var stoppedAt = 0L
        private set

    /** pure: island में अभी "सब काम रोक दिया गया" दिखे? */
    fun showing(at: Long, now: Long): Boolean = at > 0 && now - at in 0..SHOW_MS

    /** pure (28 दिसंबर 2026, #763): वही "सब रोको" [AGAIN_MS] के अंदर फिर आया और कुछ चल नहीं रहा = दोबारा रोकना नहीं (DK की आवाज़ न कटे) */
    fun again(at: Long, now: Long, busy: Boolean): Boolean = !busy && at > 0 && now - at in 0..AGAIN_MS
    const val AGAIN_MS = 15_000L

    /**
     * pure (30 नवंबर 2026): "सब रोको" दिखाते समय island से वे काम हटाओ जो रुकने से पहले शुरू हुए थे (रद्द होने में
     * पल भर लगे तब भी "चल रहा" न दिखे). रुकने के बाद नया शुरू किया काम = दिखे.
     */
    fun visible(tasks: List<IslandCore.Task>, at: Long, now: Long): List<IslandCore.Task> {
        if (!showing(at, now)) return tasks
        val left = tasks.filter { !(it.active && it.started <= at) }
        return if (left.none { it.active }) listOf(task(at)) + left else left
    }

    /** pure: रुकने के बाद [SHOW_MS] तक सिर्फ़ mode = WORKING (बिना असली काम) से "DK काम कर रहा है" नहीं */
    fun hideModeOnly(at: Long, now: Long): Boolean = showing(at, now)

    /** island का काम (अभी-अभी ख़त्म = [IslandCore.justEnded] से दिखता है) */
    fun task(at: Long): IslandCore.Task =
        IslandCore.Task("$KEY:$at", KEY, "DK", TITLE, TaskStatus.State.CANCELLED.hi, SHOWN, 0, at, at, active = false)

    /** सब कुछ तुरंत बंद. return = कितनी चीज़ें सच में चल रही थीं (0 = कुछ नहीं चल रहा था, फिर भी island में दिखता है) */
    fun now(svc: DKAccessibilityService?, why: String, keep: kotlinx.coroutines.Job? = null): Int {
        var n = 0
        try { com.dk.assistant.agentic.AgenticVoice.stop(); com.dk.assistant.agentic.AgenticVoice.release("सब रोका") } catch (e: Exception) { Quiet.note(e) }
        fun tryStop(name: String, f: () -> Boolean) {
            try { if (f()) { n++; DKLog.d("सब काम रोको: $name रोका") } } catch (e: Exception) { Quiet.note(e) }
        }
        val live = try { if (DKState.live) svc?.gemLive else null } catch (_: Exception) { null }
        tryStop("कामों की कतार") { val q = live?.taskQueue; if (q != null && q.running && !q.stopped) { live.stopQueue("सब काम रोको: $why"); true } else false }
        tryStop("फ़ोन वाला एजेंट") { val a = svc?.agent; if (a != null && a.isBusy) { a.stop(); true } else false }
        tryStop("सोशल पोस्ट") {
            if (com.dk.assistant.agent.android.SocialAgent.busy()) { com.dk.assistant.agent.android.SocialAgent.control(JSONObject().put("command", "cancel")); true } else false
        }
        tryStop("कोडिंग") { val j = CoderSession.job; if (j?.isActive == true) { j.cancel(); true } else false }
        tryStop("ऑटोनोमस") { if (svc != null && com.dk.assistant.auto.AutoPrefs.on(svc)) { com.dk.assistant.auto.AutoMode.emergencyStop(svc); false } else false }
        tryStop("DK कंप्यूटर") { if (ComputerSession.busy) { ComputerSession.stop(); true } else false }
        tryStop("सोशल रिव्यू") { com.dk.assistant.insights.InsightsAgent.stop() }
        tryStop("AI ऐप से बातचीत") { com.dk.assistant.agent.android.AiTalkAgent.stop() }
        tryStop("वीडियो स्टूडियो") { com.dk.assistant.agent.android.VideoStudioAgent.stop() }
        tryStop("ऐप स्टूडियो") { if (com.dk.assistant.studio.StudioSession.busy) { com.dk.assistant.studio.StudioSession.stop(); true } else false }
        // 30 नवंबर 2026 (मालिक: "रुकता है पर island में काम चलता दिखता रहता है"): Live के अपने चलते tool / वादे वाला काम /
        // hint / WORKING mode भी तुरंत ([GeminiLive.stopAllWork]); [keep] = जिस tool के अंदर से यह बात आई
        try { val g = svc?.gemLive; if (g != null) { val k = g.stopAllWork(keep); if (k > 0) { n += k; DKLog.d("सब काम रोको: Live के $k चलते काम रोके") } } } catch (e: Exception) { Quiet.note(e) }
        // एजेंट न भी चल रहा हो: DK का बोलना भी बंद (AgentRunner.stop = job + आवाज़)
        try { svc?.agent?.stop() } catch (e: Exception) { Quiet.note(e) }
        // 28 दिसंबर 2026 (#763): agent.stop() mode = IDLE करता है - Live चालू है तो फिर "सुन रहा" (वरना Live चलते IDLE दिखता/माना जाता)
        try { if (DKState.live) DKState.set(Mode.LISTENING) } catch (e: Exception) { Quiet.note(e) }
        try { com.dk.assistant.voice.st3.OfflineVoice.stop() } catch (e: Exception) { Quiet.note(e) }
        // island / "क्या चल रहा है": हर चलता काम = रोक दिया गया
        try {
            TaskStatus.all().filter { it.active }.forEach { j -> TaskStatus.end(j.key, TaskStatus.State.CANCELLED, "आपने कहा: सब काम रोक दो"); n++ }
        } catch (e: Exception) { Quiet.note(e) }
        stoppedAt = System.currentTimeMillis()
        // island तुरंत: पुराना "DK काम कर रहा है" वाला काम हटे, "सब काम रोक दिया गया" अभी दिखे (अगले टिक का इंतज़ार नहीं)
        try { if (!DKState.live && DKState.mode == Mode.WORKING) DKState.set(Mode.IDLE) } catch (e: Exception) { Quiet.note(e) }
        try { WorkAwake.clear() } catch (e: Exception) { Quiet.note(e) }
        try { DKIsland.poke() } catch (e: Exception) { Quiet.note(e) }
        DKLog.d("सब काम रोको ($why): $n चीज़ें रोकीं")
        return n
    }
}
