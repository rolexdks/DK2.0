package com.dk.assistant.voicereport

import org.json.JSONArray
import org.json.JSONObject

/**
 * 21 दिसंबर 2026 (मालिक): आवाज़ बातचीत (DK Live) का हिसाब - हर बारी की देरी, क्या सुना, जवाब आया या नहीं,
 * कनेक्शन कब / क्यों टूटा, नेटवर्क कैसा था. बातचीत ख़त्म होने पर [problems] दिक्कतें + कारण निकालता है;
 * user "रिपोर्ट भेजें" दबाए तो [toJson] सर्वर (/voice/report) को -> सीधे GitHub issue.
 * Android नहीं (सिर्फ़ Kotlin) = JVM test में सीधे जाँच.
 */
object VoiceReportCore {
    /** इससे ज़्यादा औसत देरी (बोलना ख़त्म -> DK की पहली आवाज़) = "जवाब देर से" */
    const val SLOW_AVG_MS = 2_500L
    /** किसी एक बारी में इतनी देरी = "जवाब देर से" */
    const val SLOW_ONE_MS = 4_000L
    const val MAX_TURNS = 30
    const val MAX_EVENTS = 40

    data class Turn(val heard: String, val reply: String, val latencyMs: Long, val breakdown: String, val at: Long)
    data class Net(val type: String = "", val level: String = "", val downKbps: Int = -1, val online: Boolean = true)
    data class Problem(val key: String, val title: String, val cause: String, val level: String) {
        val serious get() = level != "low"
    }
    data class Drop(val at: Long, val code: Int, val reason: String, val seamless: Boolean)

    data class Session(
        val startAt: Long, val endAt: Long, val endReason: String, val failed: Boolean,
        val engine: String, val model: String, val turns: List<Turn>, val events: List<String>,
        val drops: List<Drop>, val counters: Map<String, Long>, val net: Net, val stats: String,
    ) {
        val durationMs get() = (endAt - startAt).coerceAtLeast(0L)
        val latencies get() = turns.map { it.latencyMs }.filter { it in 0..60_000 }
        val avgLatencyMs get() = latencies.takeIf { it.isNotEmpty() }?.average()?.toLong() ?: -1L
        val maxLatencyMs get() = latencies.maxOrNull() ?: -1L
        fun count(k: String) = counters[k] ?: 0L
    }

    /** एक Live बातचीत का चलता हिसाब (कई thread से - सब synchronized) */
    class Recorder(private val clock: () -> Long = System::currentTimeMillis) {
        private var startAt = 0L
        private val turns = ArrayList<Turn>()
        private val events = ArrayList<String>()
        private val drops = ArrayList<Drop>()
        private var pendingMs = -1L
        private var pendingWhy = ""
        @Volatile var model: String = ""
        @Volatile var engine: String = ""
        val active get() = synchronized(this) { startAt > 0 }

        @Synchronized fun begin() {
            startAt = clock(); turns.clear(); events.clear(); drops.clear(); pendingMs = -1L; pendingWhy = ""; model = ""; engine = ""
            event("बातचीत शुरू")
        }

        /** इस बारी की देरी (पहली आवाज़ बजते समय) - अगली [turn] में जुड़ती है */
        @Synchronized fun latency(ms: Long, breakdown: String) {
            if (startAt == 0L || ms !in 0..120_000) return
            if (pendingMs < 0) { pendingMs = ms; pendingWhy = breakdown }
        }

        @Synchronized fun turn(heard: String, reply: String) {
            if (startAt == 0L || (heard.isBlank() && reply.isBlank() && pendingMs < 0)) return
            if (turns.size >= MAX_TURNS) turns.removeAt(0)
            turns.add(Turn(heard.trim().take(300), reply.trim().take(300), pendingMs, pendingWhy.take(240), clock()))
            pendingMs = -1L; pendingWhy = ""
        }

        @Synchronized fun drop(code: Int, reason: String, seamless: Boolean) {
            if (startAt == 0L) return
            drops.add(Drop(clock(), code, reason.take(120), seamless))
            event("कनेक्शन ${if (seamless) "बदला (बिना रुकावट)" else "टूटा"} code=$code ${reason.take(80)}".trim())
        }

        @Synchronized fun event(what: String) {
            if (startAt == 0L) return
            if (events.size >= MAX_EVENTS) events.removeAt(1)
            events.add("${(clock() - startAt) / 1000}s: ${what.take(180)}")
        }

        /** बातचीत ख़त्म: हिसाब बंद करके लौटाओ (दोबारा [begin] तक खाली) */
        @Synchronized fun end(reason: String, failed: Boolean, counters: Map<String, Long>, net: Net, stats: String): Session? {
            if (startAt == 0L) return null
            if (pendingMs >= 0) turn("", "")
            event("बातचीत ख़त्म: ${reason.take(120)}")
            val s = Session(startAt, clock(), reason.take(240), failed, engine, model, turns.toList(), events.toList(), drops.toList(), counters, net, stats)
            startAt = 0L
            return s
        }
    }

    /** रिपोर्ट की घटना: Live server से जुड़ा (setupComplete) */
    const val CONNECTED = "Live जुड़ा"
    /** इतनी देर में भी न जुड़ा = दिक्कत (इससे छोटी = user ने तुरंत बंद किया, जुड़ने का समय ही नहीं था) */
    const val NO_CONNECT_MS = 4_000L

    /** बंद होने के code का आसान कारण */
    fun closeWhy(code: Int, reason: String, ageMs: Long = -1L): String {
        val r = reason.lowercase()
        return when {
            // 24 दिसंबर 2026 (issue #747): DK ने खुद नया connection लिया - Google का goAway नहीं
            reason.startsWith(com.dk.assistant.LiveToolCarry.SELF) ->
                "DK ने खुद नया connection लिया (${reason.substringAfter(":").trim().ifBlank { "-" }}) - Google ने नहीं काटा"
            // 21 दिसंबर 2026 (issue #724): goAway 45s पर आया पर रिपोर्ट "सामान्य, ~10 मिनट पर" लिखती थी - असली समय लिखो
            r.contains("goaway") && ageMs in 0 until 5 * 60_000L ->
                "Google ने ${ageMs / 1000}s पर ही connection बदलने को कहा (goAway - आम तौर पर कई मिनट बाद आता है)"
            r.contains("quota") || r.contains("exhausted") || r.contains("rate limit") || code == 429 -> "Gemini की फ्री लिमिट / quota (code=$code)"
            r.contains("goaway") -> "Google ने session बदलने को कहा (सामान्य, ~10 मिनट पर)"
            code == 1011 -> "Google server की अंदरूनी गलती (1011)"
            code == 1007 -> "server को भेजा डेटा गलत लगा (1007)"
            code == 1008 -> "key / इजाज़त की दिक्कत (1008)"
            code == 1006 || code == 0 -> "बिना वजह बताए कनेक्शन गया - अक्सर नेटवर्क (code=$code)"
            code == 1000 -> "सामान्य बंद (1000)"
            else -> "code=$code ${reason.take(60)}".trim()
        }
    }

    private fun netSlow(n: Net) = n.level == "SLOW" || n.downKbps in 0 until 600

    private fun netWhy(n: Net): String = when {
        !n.online -> "इंटरनेट नहीं था"
        netSlow(n) -> "नेटवर्क धीमा" + (if (n.downKbps >= 0) " (${n.downKbps} kbps)" else "") + (if (n.type.isNotBlank()) ", ${n.type}" else "")
        else -> ""
    }

    /** बातचीत की दिक्कतें + सबसे संभावित कारण (नियम से - कोई AI नहीं) */
    fun problems(s: Session): List<Problem> {
        val out = ArrayList<Problem>()
        val net = netWhy(s.net)
        val avg = s.avgLatencyMs; val max = s.maxLatencyMs
        if (avg > SLOW_AVG_MS || max > SLOW_ONE_MS) {
            val worst = s.turns.filter { it.latencyMs >= 0 }.maxByOrNull { it.latencyMs }
            val part = worst?.breakdown?.substringAfter("सबसे बड़ा हिस्सा:", "")?.trim().orEmpty()
            val cause = when {
                net.isNotBlank() -> net
                part.isNotBlank() -> "सबसे ज़्यादा समय: $part"
                worst?.breakdown?.isNotBlank() == true -> worst.breakdown
                else -> "server / मॉडल धीमा (नेटवर्क ठीक दिखा)"
            }
            out += Problem("slow", "जवाब देर से (औसत ${sec(avg)}, सबसे ज़्यादा ${sec(max)})", cause, if (avg > SLOW_ONE_MS) "high" else "medium")
        }
        val real = s.drops.filter { !it.seamless }
        val hard = s.count("slowReconnects").coerceAtLeast(real.size.toLong())
        if (hard > 0) {
            val why = (real.lastOrNull() ?: s.drops.lastOrNull())?.let { closeWhy(it.code, it.reason, it.at - s.startAt) } ?: "-"
            out += Problem("drop", "बातचीत बीच में कटी ($hard बार)", listOf(why, net).filter { it.isNotBlank() }.joinToString(" • "), "high")
        } else if (s.drops.isNotEmpty()) {
            out += Problem("switch", "कनेक्शन चुपचाप बदला (${s.drops.size} बार, आवाज़ नहीं रुकी)", closeWhy(s.drops.last().code, s.drops.last().reason, s.drops.last().at - s.startAt), "low")
        }
        // 21 दिसंबर 2026 (issue #729: 8.2s, "जुड़ा: नहीं", भेजे 0, गिरे 25 - फिर भी "कोई दिक्कत नहीं पकड़ी गई"): जड़ - नियम सिर्फ़
        // जुड़ी हुई बातचीत की दिक्कतें देखते थे. Live जुड़ा ही नहीं (आवाज़ न गई, न आई) = सबसे बड़ी दिक्कत
        val connected = s.events.any { it.contains(CONNECTED) } || s.count("sent") > 0 || s.count("recvAudioKB") > 0 || s.turns.any { it.reply.isNotBlank() }
        // गिरे टुकड़े > 0 = माइक चला और आवाज़ जुड़ने के इंतज़ार में फेंकी गई (सिर्फ़ गिनती न होना = जुड़ा न होना नहीं)
        if (!connected && s.count("dropped") > 0 && s.durationMs >= NO_CONNECT_MS) out += Problem("noconnect", "DK Live जुड़ ही नहीं पाया (${sec(s.durationMs)} इंतज़ार)",
            listOf(net.ifBlank { "इंटरनेट ठीक दिखा - Google server से setup का जवाब नहीं आया (key / मॉडल / server)" },
                "आपकी आवाज़ के ${s.count("dropped")} टुकड़े जुड़ने के इंतज़ार में गिरे", s.endReason).filter { it.isNotBlank() }.joinToString(" • "), "high")
        if (s.failed) out += Problem("fail", "बातचीत गलती से बंद हुई", listOf(s.endReason, net).filter { it.isNotBlank() }.joinToString(" • "), "high")
        val unheard = s.count("unheard")
        if (unheard > 0) out += Problem("unheard", "DK ने आपकी बात नहीं सुनी ($unheard बार)",
            "आवाज़ Gemini तक गई पर उसने बात नहीं पहचानी - धीमी आवाज़ / शोर / माइक" + (if (s.count("rescued") > 0) " (${s.count("rescued")} बार फ़ोन की लिखी बात से बचाया)" else ""), "medium")
        // 1 जनवरी 2027 (issue #780: "जवाब नहीं आया 3 बार" पर noReplyTurns = 0): जड़ - tool वाली बारी (phone_task) का जवाब / लगातार
        // बोली गई बात का जवाब अगली पंक्ति में लिखा जाता है, और "नहीं" / वही बात दोबारा पर Gemini का चुप रहना सही है. Live की अपनी
        // गिनती (noReplyTurns) मौजूद हो = वही सच; नहीं तो तालिका से, पर अगली बारी में जवाब आया हो तो वह बारी नहीं गिनी
        val table = s.turns.withIndex().count { (i, t) ->
            t.heard.isNotBlank() && t.reply.isBlank() && t.latencyMs < 0 && s.turns.getOrNull(i + 1)?.reply.isNullOrBlank()
        }.toLong()
        val noReply = if (s.counters.containsKey("noReplyTurns")) s.count("noReplyTurns") else table
        if (noReply > 0) out += Problem("noreply", "बात सुनी पर जवाब नहीं आया ($noReply बार)", net.ifBlank { "server से कोई जवाब नहीं आया" }, "medium")
        val stall = s.count("genStalls") + s.count("stalledN")
        if (stall > 0) out += Problem("stall", "जवाब बीच में अटका ($stall बार)", net.ifBlank { "server ने जवाब पूरा नहीं किया" }, "medium")
        if (s.count("readErr") > 0 || s.count("gaps") > 5) out += Problem("mic", "माइक की आवाज़ में रुकावट",
            "पढ़ने की गलती ${s.count("readErr")}, गैप ${s.count("gaps")} - कोई दूसरा ऐप माइक ले रहा था या फ़ोन धीमा", "medium")
        if (s.count("handlerErrors") > 0) out += Problem("handler", "server का संदेश समझने में गलती (${s.count("handlerErrors")})", "ऐप के अंदर की गलती - कोड देखें", "medium")
        if (!s.net.online && out.none { it.key == "fail" || it.key == "drop" }) out += Problem("offline", "बातचीत के अंत में इंटरनेट नहीं था", s.net.type.ifBlank { "-" }, "medium")
        return out
    }

    enum class Ask { NONE, QUIET, PROBLEM }

    /** दिक्कत = रिपोर्ट का सुझाव (आवाज़ वाली notification). बिना दिक्कत = चुप notification (चाहें तो भेजें). कुछ हुआ ही नहीं = कुछ नहीं */
    fun ask(s: Session, found: List<Problem> = problems(s)): Ask = when {
        found.any { it.serious } -> Ask.PROBLEM
        s.turns.isNotEmpty() -> Ask.QUIET
        else -> Ask.NONE
    }

    /** बार-बार न जुड़ पाना (हर कोशिश एक "बातचीत") = notification की बाढ़ नहीं. बात हुई + दिक्कत = हमेशा */
    const val GAP_NO_TALK_MS = 10 * 60_000L
    const val GAP_QUIET_MS = 5 * 60_000L
    fun shouldNotify(ask: Ask, turns: Int, lastNotifyAt: Long, now: Long): Boolean = when (ask) {
        Ask.NONE -> false
        Ask.PROBLEM -> turns > 0 || now - lastNotifyAt >= GAP_NO_TALK_MS
        Ask.QUIET -> now - lastNotifyAt >= GAP_QUIET_MS
    }

    /** notification की एक लाइन */
    fun headline(s: Session, found: List<Problem> = problems(s)): String {
        val p = found.filter { it.serious }
        return if (p.isEmpty()) "बातचीत ठीक रही (${s.turns.size} बारी, औसत देरी ${sec(s.avgLatencyMs)}) • कुछ गलत लगा? रिपोर्ट भेजें"
        else p.joinToString(" • ") { it.title }.take(160)
    }

    fun sec(ms: Long) = if (ms < 0) "-" else "%.1fs".format(ms / 1000.0)

    /** user ने जो चुना / लिखा उसके साथ सर्वर का JSON. बोली हुई बातें सिर्फ़ includeText = true पर */
    fun toJson(s: Session, userIssues: List<String>, note: String, includeText: Boolean, app: String, device: String, android: String,
               found: List<Problem> = problems(s)): JSONObject = JSONObject().apply {
        put("appVersion", app); put("device", device); put("android", android)
        put("durationMs", s.durationMs); put("turnCount", s.turns.size)
        put("avgLatencyMs", s.avgLatencyMs); put("maxLatencyMs", s.maxLatencyMs)
        put("endReason", s.endReason); put("failed", s.failed); put("engine", s.engine); put("model", s.model)
        put("drops", s.drops.count { !it.seamless }); put("includeText", includeText)
        put("net", JSONObject().put("type", s.net.type).put("level", s.net.level).put("downKbps", s.net.downKbps).put("online", s.net.online))
        put("problems", JSONArray().apply { found.forEach { put(JSONObject().put("title", it.title).put("cause", it.cause).put("level", it.level)) } })
        put("userIssues", JSONArray(userIssues.filter { it.isNotBlank() }.take(10)))
        put("note", note.trim().take(1500))
        put("turns", JSONArray().apply {
            s.turns.forEach { t ->
                put(JSONObject().put("latencyMs", t.latencyMs).put("breakdown", t.breakdown)
                    .put("heard", if (includeText) t.heard else if (t.heard.isNotBlank()) "1" else "")
                    .put("reply", if (includeText) t.reply else if (t.reply.isNotBlank()) "1" else ""))
            }
        })
        put("events", JSONArray(s.events))
        put("counters", JSONObject().apply { s.counters.forEach { (k, v) -> put(k, v) } })
        put("stats", s.stats.take(3000))
    }

    /** स्क्रीन पर दिखने वाला छोटा सार */
    fun summary(s: Session, found: List<Problem> = problems(s)): String = buildString {
        append("कितनी देर: ${sec(s.durationMs)} • बारियाँ: ${s.turns.size}\n")
        append("औसत देरी: ${sec(s.avgLatencyMs)} • सबसे ज़्यादा: ${sec(s.maxLatencyMs)}\n")
        append("कैसे ख़त्म हुई: ${s.endReason.ifBlank { "-" }}\n")
        append("नेटवर्क: ${listOf(s.net.type, s.net.level, if (s.net.downKbps >= 0) "${s.net.downKbps} kbps" else "", if (!s.net.online) "इंटरनेट नहीं" else "").filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "-" }}\n")
        if (found.isEmpty()) append("\nऐप को कोई दिक्कत नहीं दिखी.")
        else { append("\nऐप ने पकड़ा:\n"); found.forEach { append("• ${it.title}\n   कारण: ${it.cause}\n") } }
    }

    /** user के चुनने वाले बटन */
    /**
     * 21 दिसंबर 2026 (मालिक: "Live कटते ही पॉप-अप / चैट में 'फ़ीडबैक भेजें', दबाते ही सीधे भेजो"): एक-टैप भेजने में
     * ऐप ने जो दिक्कत पकड़ी वही चुनी हुई ([CHOICES] में से)
     */
    fun autoPicked(found: List<Problem>): List<String> {
        val pre = mapOf("slow" to 1, "drop" to 2, "fail" to 2, "unheard" to 0, "noreply" to 3, "noconnect" to 3)
        return found.filter { it.serious }.mapNotNull { p -> pre[p.key]?.let { CHOICES[it] } }.distinct()
    }

    /** ऐप के अंदर पॉप-अप / चैट कार्ड: बात हुई = हर बार; बात नहीं हुई (सिर्फ़ जुड़ नहीं पाया) = notification वाली रोक */
    fun offerOk(ask: Ask, turns: Int, lastAt: Long, now: Long): Boolean =
        ask != Ask.NONE && (turns > 0 || shouldNotify(ask, turns, lastAt, now))

    /** चैट वाला कार्ड कितनी देर (भेजा / हटाया नहीं) */
    const val CARD_MS = 30 * 60_000L
    /** भेजने के बाद "भेज दिया ✓" कितनी देर दिखे */
    const val SENT_SHOW_MS = 60_000L

    enum class Offer { NONE, OPEN, SENDING, SENT, FAILED, DISMISSED }

    /** चैट कार्ड दिखे? */
    fun cardShown(state: Offer, offerAt: Long, doneAt: Long, now: Long): Boolean = when (state) {
        Offer.OPEN, Offer.FAILED -> now - offerAt < CARD_MS
        Offer.SENDING -> true
        Offer.SENT -> now - doneAt < SENT_SHOW_MS
        else -> false
    }

    /** भेजने का नतीजा एक लाइन में (पॉप-अप / चैट / notification) */
    fun sentLine(number: Int) = "फ़ीडबैक भेज दिया ✓" + (if (number > 0) " (GitHub issue #$number)" else "") + " - शुक्रिया"
    fun failLine(msg: String?) = "फ़ीडबैक नहीं जा पाया: ${(msg ?: "गलती").take(120)} - फिर से दबाएँ"

    /** ये गिनतियाँ "अभी की हालत" हैं (कुल नहीं) - घटाना नहीं */
    private val NOW_KEYS = setOf("lastLatency", "ctxTokens")

    /** 21 दिसंबर 2026 (issue #721): [now] में से बातचीत शुरू होते समय की [base] गिनती घटाओ = सिर्फ़ इसी बातचीत की */
    fun sinceStart(now: Map<String, Long>, base: Map<String, Long>): Map<String, Long> =
        now.mapValuesTo(LinkedHashMap()) { (k, v) -> if (k in NOW_KEYS) v else (v - (base[k] ?: 0L)).coerceAtLeast(0L) }

    /** यह दिक्कत सिर्फ़ नेटवर्क / इंटरनेट की वजह से? (मालिक: "नेटवर्क की वजह से रुका तो फ़ीडबैक नहीं") */
    fun netOnly(p: Problem, s: Session): Boolean {
        val net = netWhy(s.net)
        return p.key == "offline" || (net.isNotBlank() && p.cause.contains(net)) || p.cause.contains("अक्सर नेटवर्क")
    }

    /**
     * 21 दिसंबर 2026 (मालिक: "जो सच में रियल इश्यू रहेगा उसी के लिए फ़ीडबैक; नेटवर्क की वजह से रुका तो कोई बात नहीं;
     * GitHub पर इश्यू ज़्यादा न भरें"): पॉप-अप / चैट कार्ड / notification सिर्फ़ तब जब कोई असली (गंभीर, नेटवर्क के बिना) दिक्कत.
     */
    fun realIssue(s: Session, found: List<Problem> = problems(s)): Boolean = found.any { it.serious && !netOnly(it, s) }

    val CHOICES = listOf("मेरी बात सही नहीं सुनी", "जवाब देर से आया", "बातचीत बीच में कटी", "DK की आवाज़ नहीं आई", "जवाब गलत / बेमतलब था", "दूसरी दिक्कत")
}
