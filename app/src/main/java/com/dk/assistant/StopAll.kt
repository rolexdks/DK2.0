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

    @Volatile var stoppedAt = 0L
        private set

    /** pure: island में अभी "सब काम रोक दिया गया" दिखे? */
    fun showing(at: Long, now: Long): Boolean = at > 0 && now - at in 0..SHOW_MS

    /** island का काम (अभी-अभी ख़त्म = [IslandCore.justEnded] से दिखता है) */
    fun task(at: Long): IslandCore.Task =
        IslandCore.Task("$KEY:$at", KEY, "DK", TITLE, TaskStatus.State.CANCELLED.hi, SHOWN, 0, at, at, active = false)

    /** सब कुछ तुरंत बंद. return = कितनी चीज़ें सच में चल रही थीं (0 = कुछ नहीं चल रहा था, फिर भी island में दिखता है) */
    fun now(svc: DKAccessibilityService?, why: String): Int {
        var n = 0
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
        // एजेंट न भी चल रहा हो: DK का बोलना भी बंद (AgentRunner.stop = job + आवाज़)
        try { svc?.agent?.stop() } catch (e: Exception) { Quiet.note(e) }
        // island / "क्या चल रहा है": हर चलता काम = रोक दिया गया
        try {
            TaskStatus.all().filter { it.active }.forEach { j -> TaskStatus.end(j.key, TaskStatus.State.CANCELLED, "आपने कहा: सब काम रोक दो"); n++ }
        } catch (e: Exception) { Quiet.note(e) }
        stoppedAt = System.currentTimeMillis()
        DKLog.d("सब काम रोको ($why): $n चीज़ें रोकीं")
        return n
    }
}
