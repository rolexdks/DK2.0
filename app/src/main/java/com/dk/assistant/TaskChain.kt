package com.dk.assistant

import org.json.JSONArray
import org.json.JSONObject

/**
 * 15 दिसंबर 2026 (मालिक: "एक साथ 4-5 काम बोलूँ - अलार्म, WhatsApp, Maps का रास्ता, गाना - तो DK 1-2 करके रुक जाता है या बिना जाँचे
 * 'हो गया' बोल देता है"). कतार ([TaskRunQueue]) के ऊपर चार हिस्से, सब pure (JVM test):
 *
 *  1) योजनाकार: पूरी बात -> [Plan] (क्रम-संख्या, काम का प्रकार, ज़रूरी जानकारी, "सफल कब माना जाए"). AI से बँटवारा ([aiPrompt] /
 *     [parseAi]) - AI न चले / कम काम दे = फ़ोन का अपना बँटवारा ([TaskQueue.split]), कभी उससे कम काम नहीं.
 *  2) तरीका: कोशिश 1 = सीधा (API / Intent / कॉल / URL), 2 = स्क्रीन पर टैप, 3 = खोज कर ([method], [retryNote]).
 *  3) जाँचकर्ता: काम के बाद फ़ोन की असली हालत ([Facts]) -> [judge] (अलार्म सूची में, गाना बज रहा, Maps में रास्ता, मैसेज भेजा गया).
 *     पता न चल सके = [Verdict.UNKNOWN] (तब फ़ोन / एजेंट का अपना सबूत ही).
 *  4) दोबारा कोशिश: [retryable] - सिर्फ़ जहाँ दूसरा तरीका काम आ सकता है (ऐप नहीं / आपने मना किया / कॉन्टैक्ट नहीं = नहीं;
 *     मैसेज शायद चला गया = दोबारा नहीं भेजना).
 */
object TaskChain {
    /** एक काम की ज़्यादा से ज़्यादा कोशिशें (हर बार अलग तरीका) */
    const val MAX_TRIES = 3
    /** AI बँटवारे का इंतज़ार - इससे ज़्यादा = फ़ोन वाला बँटवारा */
    const val AI_WAIT_MS = 4_000L

    enum class Method(val hi: String) { DIRECT("सीधा तरीका"), TAP("स्क्रीन पर टैप"), SEARCH("खोज कर") }

    fun method(attempt: Int): Method = when (attempt) { 1 -> Method.DIRECT; 2 -> Method.TAP; else -> Method.SEARCH }

    // ---------------------------------------------------------------- 1) योजनाकार

    data class Plan(val n: Int, val type: String, val info: Map<String, String>, val success: String, val item: TaskQueue.Item)

    private val TIME = Regex("(\\d{1,2})(?:[:.](\\d{2}))?\\s*(बजे|baje|am|pm|a\\.m\\.|p\\.m\\.)?", RegexOption.IGNORE_CASE)
    private val EVENING = Regex("(शाम|रात|pm|p\\.m\\.|shaam|raat|दोपहर)", RegexOption.IGNORE_CASE)
    private val MORNING = Regex("(सुबह|am|a\\.m\\.|subah|सवेरे)", RegexOption.IGNORE_CASE)

    /** "सुबह 6 बजे" -> 6:00, "शाम 7:30" -> 19:30; समय नहीं = null */
    fun alarmTime(text: String): Pair<Int, Int>? {
        val m = TIME.findAll(text).firstOrNull { it.groupValues[3].isNotBlank() || it.groupValues[2].isNotBlank() } ?: return null
        var h = m.groupValues[1].toIntOrNull() ?: return null
        val min = m.groupValues[2].toIntOrNull() ?: 0
        if (h > 23 || min > 59) return null
        if (EVENING.containsMatchIn(text) && h in 1..11) h += 12
        if (MORNING.containsMatchIn(text) && h == 12) h = 0
        return h to min
    }

    private val NAV_TO = Regex("(.+?)\\s*(?:का|की|के|तक|को)?\\s*(?:रास्ता|नेविगेशन|नेविगेट|direction|ले\\s*चलो|navigate)", RegexOption.IGNORE_CASE)
    private val SONG = Regex("(.+?)\\s*(?:वाला|का|की)?\\s*(?:गाना|song|music|म्यूज़िक|म्यूजिक)?\\s*(?:चलाओ|बजाओ|play|सुनाओ|लगाओ|चला\\s*दो|बजा\\s*दो|लगा\\s*दो)", RegexOption.IGNORE_CASE)
    private val LEAD_NOISE = Regex("^(?:(?:maps|मैप्स|मैप|गूगल\\s*मैप्स?|google\\s*maps)\\s*(?:में|पर|पे|me|par)?\\s*|यूट्यूब\\s*(?:पर|पे|में)?\\s*|youtube\\s*(?:pe|par|me|पर)?\\s*)", RegexOption.IGNORE_CASE)

    private fun clean(s: String) = s.replace(LEAD_NOISE, "").trim().trim(',', '।', '.').trim()

    /** "सफल कब माना जाए" - हर प्रकार की शर्त (आख़िरी सार / स्क्रीन पर भी यही) */
    fun success(item: TaskQueue.Item): String = when (item.domain) {
        "alarm" -> if (AlarmOff.parse(item.text) != null) "अलार्म बंद दिखे" else "अलार्म घड़ी की सूची में दिखे"
        "timer" -> "टाइमर चलता दिखे"
        "whatsapp" -> if (item.kind == TaskQueue.Kind.WHATSAPP_SEND) "चैट में मैसेज भेजा गया दिखे" else "WhatsApp सामने खुला हो"
        "sms" -> "SMS भेजा गया दिखे"
        "call" -> "कॉल लगी हो"
        // 2 जनवरी 2027 (मालिक): रास्ता लगाओ / नेविगेशन / ले चलो = Start दबकर नेविगेशन चालू दिखे ([MapsStart]); सिर्फ़ "दिखाओ" = पहले जैसा
        "maps" -> if (MapsStart.wantsStart(item.text)) MapsStart.SUCCESS else "Maps में रास्ता खुला हो"
        "youtube" -> if (Regex("(चला|बजा|play|सुना|लगा)", RegexOption.IGNORE_CASE).containsMatchIn(item.text)) "गाना बज रहा हो" else "YouTube में नतीजे दिखें"
        "torch" -> "टॉर्च की हालत बदली हो"
        "battery" -> "बैटरी का % पढ़ा गया हो"
        "wifi", "bluetooth", "hotspot" -> "सेटिंग बदली दिखे"
        else -> if (item.domain.startsWith("app:")) "ऐप सामने खुला हो" else "स्क्रीन पर काम पूरा दिखे"
    }

    /** ज़रूरी जानकारी (नाम, समय, मैसेज, जगह, गाना) - जो मिला वही, अंदाज़ा नहीं */
    fun info(item: TaskQueue.Item): Map<String, String> {
        val m = LinkedHashMap<String, String>()
        when (item.domain) {
            "alarm", "timer", "reminder" -> alarmTime(item.text)?.let { (h, mi) -> m["time"] = "%d:%02d".format(h, mi) }
            "maps" -> NAV_TO.find(item.text)?.groupValues?.get(1)?.let(::clean)?.takeIf { it.isNotBlank() }?.let { m["place"] = it }
            "youtube" -> SONG.find(item.text)?.groupValues?.get(1)?.let(::clean)?.takeIf { it.isNotBlank() }?.let { m["song"] = it }
        }
        if (item.contact.isNotBlank()) m["name"] = item.contact
        if (item.message.isNotBlank()) m["message"] = item.message
        return m
    }

    fun plan(items: List<TaskQueue.Item>): List<Plan> = items.mapIndexed { i, it -> Plan(i + 1, it.domain, info(it), success(it), it) }

    /** स्क्रीन / लॉग में एक लाइन: "2. व्हाट्सऐप (name=राहुल) - सफल = चैट में मैसेज भेजा गया दिखे" */
    fun planLine(p: Plan): String = "${p.n}. ${p.item.text.take(50)}" +
        (if (p.info.isEmpty()) "" else " (" + p.info.entries.joinToString(", ") { "${it.key}=${it.value}" } + ")") + " • सफल = ${p.success}"

    private val VERB = Regex("(लगाओ|लगा\\s*दो|भेजो|भेज\\s*दो|चलाओ|बजाओ|खोलो|ओपन\\s*करो|करो|कर\\s*दो|दिखाओ|बताओ|बंद\\s*करो|चालू\\s*करो|सेट\\s*करो|" +
        "laga\\s*do|lagao|bhejo|chalao|bajao|kholo|karo|kar\\s*do|batao|dikhao|open|play|send|call|set)(?=\\s|$|[,।.!?])", RegexOption.IGNORE_CASE)

    /** बात में कई हुक्म हैं (2+ "करो / भेजो / लगाओ")? - तभी AI बँटवारा (एक काम पर AI का समय नहीं) */
    fun looksMulti(raw: String): Boolean = VERB.findAll(raw).count() >= 2

    const val AI_SYSTEM = "You split a spoken phone command (Hindi / Hinglish / English) into separate phone tasks. " +
        "Return ONLY a JSON array, no prose. Each element: {\"n\":1,\"type\":\"alarm|timer|whatsapp|sms|call|maps|youtube|music|torch|battery|wifi|bluetooth|app|website|other\"," +
        "\"text\":\"the task as a short command in the user's own words\",\"info\":{\"name\":\"\",\"time\":\"\",\"message\":\"\",\"place\":\"\",\"song\":\"\",\"app\":\"\",\"url\":\"\"}," +
        "\"success\":\"how to check it really happened\"}. Keep every task the user said, in the order said; never invent a task; never merge two tasks; " +
        "a follow-up like 'and send it to him' stays attached to its task."

    fun aiPrompt(raw: String): String = "Command: \"${raw.trim().take(600)}\""

    /** AI का JSON -> हर काम की बात (गड़बड़ = null). ```json ``` लिपटा भी चलता है */
    fun parseAi(s: String?): List<String>? {
        if (s.isNullOrBlank()) return null
        val a = s.indexOf('['); val b = s.lastIndexOf(']')
        if (a < 0 || b <= a) return null
        return try {
            val arr = JSONArray(s.substring(a, b + 1))
            val out = (0 until arr.length()).mapNotNull { i ->
                when (val e = arr.opt(i)) {
                    is JSONObject -> e.optString("text").trim()
                    is String -> e.trim()
                    else -> null
                }?.takeIf { it.length >= 2 }
            }
            out.takeIf { it.isNotEmpty() && it.size <= 20 }
        } catch (_: Exception) { null }
    }

    /**
     * AI और फ़ोन के बँटवारे में से कौन-सा: AI ने ज़्यादा (या बराबर, पर 2+) अलग काम पहचाने = AI वाला (हर हिस्सा फ़ोन के नियमों
     * से - WhatsApp नाम / संदेश, क्रम वही [TaskQueue.plan]); वरना फ़ोन वाला (पहले जैसा).
     */
    fun choose(local: List<TaskQueue.Item>, ai: List<String>?): List<TaskQueue.Item> {
        if (ai == null || ai.size < 2 || ai.size < local.size) return local
        val items = ai.map { t -> TaskQueue.split(t).let { s -> if (s.size == 1) s[0] else TaskQueue.Item(t, s.firstOrNull()?.domain ?: TaskQueue.domainOf(t) ?: "other") } }
        return if (items.size > local.size || local.size >= 2) items else local
    }

    // ---------------------------------------------------------------- 3) जाँचकर्ता

    enum class Verdict { OK, FAIL, UNKNOWN }

    data class Check(val verdict: Verdict, val proof: String = "")

    /**
     * फ़ोन की असली हालत. [alarmBefore] / [alarmAfter] = अगला अलार्म (ms, 0 = कोई नहीं), [alarmHM] = अगले अलार्म का घंटा:मिनट,
     * [music] = कोई आवाज़ / गाना बज रहा, [pkg] = सामने का ऐप, [screen] = स्क्रीन का text, [inCall] = कॉल लगी / चल रही.
     */
    data class Facts(
        val alarmBefore: Long = 0L, val alarmAfter: Long = 0L, val alarmHM: Pair<Int, Int>? = null,
        val music: Boolean = false, val pkg: String = "", val screen: String = "", val inCall: Boolean = false
    )

    private val MAPS_PKG = setOf("com.google.android.apps.maps", "com.google.android.apps.mapslite", "com.mapmyindia.app")
    private val ROUTE = Regex("(\\d+\\s*(मिनट|min|घंटे|hr|km|किमी|कि\\.मी\\.)|start|शुरू\\s*करें|शुरू|directions|दिशा|रास्ता|route|via\\s)", RegexOption.IGNORE_CASE)
    private val SENT = Regex("(भेजा\\s*गया|sent|delivered|पहुँच|seen|✓|✔)", RegexOption.IGNORE_CASE)

    /** काम के बाद की हालत से: सच में हुआ? */
    fun judge(item: TaskQueue.Item, f: Facts): Check {
        val t = item.text
        return when (item.domain) {
            "alarm" -> {
                if (AlarmOff.parse(t) != null) return Check(Verdict.UNKNOWN)
                val want = alarmTime(t)
                when {
                    want != null && f.alarmHM == want -> Check(Verdict.OK, "घड़ी में अगला अलार्म %d:%02d".format(want.first, want.second))
                    f.alarmAfter > 0 && f.alarmAfter != f.alarmBefore -> Check(Verdict.OK, "घड़ी की सूची में नया अलार्म दिखा")
                    // पहले से कोई जल्दी वाला अलार्म हो तो हमारा \"अगला\" नहीं दिखता - तब पक्का नहीं, झूठा \"नहीं\" भी नहीं
                    f.alarmAfter > 0 -> Check(Verdict.UNKNOWN)
                    else -> Check(Verdict.FAIL, "घड़ी में कोई अलार्म नहीं दिखा")
                }
            }
            "youtube", "music" -> {
                val play = Regex("(चला|बजा|play|सुना|लगा)", RegexOption.IGNORE_CASE).containsMatchIn(t)
                if (!play) Check(Verdict.UNKNOWN)
                else if (f.music) Check(Verdict.OK, "फ़ोन में गाना बज रहा है") else Check(Verdict.FAIL, "गाना बजता नहीं मिला")
            }
            "maps" -> when {
                // 2 जनवरी 2027 (मालिक: "Start नहीं दबाता और अगला काम करने लग जाता है"): पहले ROUTE में "start" / "शुरू करें" भी था =
                // Start *बटन दिखना* ही "हो गया". अब नेविगेशन माँगा हो तो नेविगेशन वाला पर्दा ही सबूत; Start अब भी दिखे = नहीं हुआ (दोबारा)
                MapsStart.wantsStart(t) && f.pkg in MAPS_PKG ->
                    if (MapsStart.navigating(f.screen)) Check(Verdict.OK, MapsStart.STARTED) else Check(Verdict.FAIL, MapsStart.NOT_STARTED)
                f.pkg in MAPS_PKG && ROUTE.containsMatchIn(f.screen) -> Check(Verdict.OK, "Maps में रास्ता खुला है")
                f.pkg in MAPS_PKG -> Check(Verdict.UNKNOWN, "Maps खुला है")
                // लॉक स्क्रीन / DK का अपना पर्दा ऊपर = Maps दिख ही नहीं सकता, "नहीं खुला" कहना झूठ होगा
                f.pkg.isBlank() || f.pkg.contains("systemui") || f.pkg.startsWith("com.dk.assistant") -> Check(Verdict.UNKNOWN)
                else -> Check(Verdict.FAIL, "Maps सामने नहीं खुला")
            }
            "call" -> if (f.inCall) Check(Verdict.OK, "कॉल लगी है") else Check(Verdict.UNKNOWN)
            "whatsapp" -> {
                if (item.kind != TaskQueue.Kind.WHATSAPP_SEND || item.message.isBlank()) return Check(Verdict.UNKNOWN)
                val head = item.message.trim().take(24)
                if (f.screen.contains(head, ignoreCase = true) && (f.pkg.contains("whatsapp") || SENT.containsMatchIn(f.screen)))
                    Check(Verdict.OK, "चैट में मैसेज भेजा गया दिखा") else Check(Verdict.UNKNOWN)
            }
            else -> if (item.domain.startsWith("app:") && TaskQueue.openOnly(item) && f.pkg.isNotBlank()) {
                val name = item.domain.removePrefix("app:")
                if (f.pkg.contains(name, ignoreCase = true)) Check(Verdict.OK, "ऐप सामने खुला है") else Check(Verdict.UNKNOWN)
            } else Check(Verdict.UNKNOWN)
        }
    }

    /** जाँच के बाद फ़ोन का नतीजा: जाँच में नहीं दिखा = "FAILED" (झूठा "हो गया" नहीं), दिखा = DONE + सबूत */
    fun apply(raw: String, ok: Boolean, c: Check): String = when {
        c.verdict == Verdict.FAIL -> "FAILED: जाँच में नहीं दिखा - ${c.proof}. Tell the user honestly."
        ok && c.verdict == Verdict.OK && raw.startsWith("DONE") && !raw.contains("Phone says") -> "DONE: ${c.proof} Tell the user in 2-5 words."
        // काम का नतीजा \"पक्का नहीं\" था पर फ़ोन की हालत ने दिखा दिया = हो गया (सबूत के साथ)
        !ok && c.verdict == Verdict.OK -> "DONE: ${c.proof} Tell the user in 2-5 words."
        else -> raw
    }

    // ---------------------------------------------------------------- 4) दोबारा कोशिश

    private val NO_RETRY = listOf(
        "आपने मना किया", "आपका जवाब नहीं मिला", "ऐप फ़ोन में नहीं मिला", "कॉन्टैक्ट नहीं मिला", "फ़ोन की इजाज़त नहीं है", "रोक दिया गया"
    )

    /** दूसरे तरीके से फिर कोशिश करें? [raw] = फ़ोन / एजेंट का असली जवाब */
    fun retryable(item: TaskQueue.Item, why: String, raw: String, attempt: Int): Boolean {
        if (attempt >= MAX_TRIES) return false
        if (NO_RETRY.any { why.contains(it) }) return false
        val l = raw.lowercase()
        if (l.contains("cancel") || l.contains("locked") || raw.contains("लॉक")) return false
        // मैसेज / SMS / कॉल / डिलीट: शायद हो चुका (समय पूरा / पक्का नहीं) = दोबारा नहीं (दो बार न जाए)
        val risky = item.kind == TaskQueue.Kind.WHATSAPP_SEND || item.kind == TaskQueue.Kind.DELETE || item.domain in setOf("sms", "call")
        if (risky && (l.contains("timeout") || l.contains("unverified") || l.contains("not confirmed") || l.contains("still running") || why.contains("समय"))) return false
        // दाम की तुलना / Instagram रिप्लाई के अपने रास्ते हैं
        if (PriceCompare.isShopItem(item) || IgReply.isItem(item)) return false
        return true
    }

    /** कोशिश 2 / 3 में फ़ोन एजेंट को: अलग तरीका, पहले देखो कि हो तो नहीं चुका (दो अलार्म / दो मैसेज नहीं) */
    fun retryNote(item: TaskQueue.Item, attempt: Int, why: String): String {
        val how = when (method(attempt)) {
            Method.TAP -> "The direct way did not work. Now do it BY TAPPING ON THE SCREEN: open the right app yourself and use its buttons."
            Method.SEARCH -> "Two ways failed. Now FIND IT BY SEARCHING: use the phone's app search / the search bar inside the app / a web search, then finish it."
            Method.DIRECT -> ""
        }
        return TaskQueue.FOCUS_NOTE + "\nRETRY ${attempt}/$MAX_TRIES of this one task (last try failed: ${why.take(80)}). $how " +
            "FIRST look at the screen: if it is ALREADY done (alarm already in the list, message already sent, song already playing), do NOT do it again - just report it. " +
            "Success means: ${success(item)}. Before done:true, look and put what you SEE in proof. If you get stuck, try another path (back, search, menu) instead of stopping."
    }

    // ---------------------------------------------------------------- 7) आख़िरी रिपोर्ट + 8) दिखावट

    /** ⏳ चल रहा है / ✅ हुआ / ❌ नहीं हुआ / ○ बाकी */
    fun mark(done: Boolean?, running: Boolean): String = when {
        done == true -> "✅"
        done == false -> "❌"
        running -> "⏳"
        else -> "○"
    }

    /** काम-सूची की लाइनें (Thinking box / Action card): "✅ 1. अलार्म 6 बजे" */
    fun listLines(texts: List<String>, oks: List<Boolean>, stopped: Boolean, attempt: Int = 1): List<String> = texts.mapIndexed { i, t ->
        val done = oks.getOrNull(i)
        val run = done == null && i == oks.size && !stopped
        val extra = if (run && attempt > 1) "  (कोशिश $attempt/$MAX_TRIES)" else ""
        "${mark(done, run)} ${i + 1}. ${t.replace(Regex("\\s+"), " ").trim().take(60)}$extra"
    }

    /** नहीं हुए काम हों = आख़िर में एक सवाल */
    fun askAgain(results: List<TaskQueue.Result>): String? {
        val bad = results.count { !it.ok }
        return if (bad == 0) null else if (bad == 1) "जो काम नहीं हुआ, उसे दोबारा करूँ?" else "जो $bad काम नहीं हुए, उन्हें दोबारा करूँ?"
    }

    fun againNote(summary: String, ask: String): String =
        "SYSTEM NOTE (this is not the user speaking): ALL tasks of the list are finished. Say exactly this summary in your usual voice, then ask exactly the question at the end " +
            "and STOP (keep every number / reason exactly as written; do not add or drop any task; never say a failed task was done). " +
            "If the user says yes, call phone_task with exactly \"$AGAIN_YES\". If no, say only \"ठीक है\". \"$summary $ask\""

    const val AGAIN_YES = "नहीं हुए काम दोबारा करो"
    private val YES = Regex("^(हाँ|हां|हा|haan|han|ha|yes|yeah|ok|ओके|ठीक\\s*है|जी|कर\\s*दो|दोबारा\\s*करो|फिर\\s*से\\s*करो)", RegexOption.IGNORE_CASE)
    fun isYes(s: String): Boolean = s.trim() == AGAIN_YES || YES.containsMatchIn(s.trim())
}
