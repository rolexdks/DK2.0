package com.dk.assistant.agent.master

import org.json.JSONArray
import org.json.JSONObject

/**
 * 6 दिसंबर 2026 (मालिक: "YouTube खोलो, पवन सिंह का गाना सर्च करो" -> "होम पर आओ" -> "जो काम बोला था दिखाओ" पर
 * DK बोला "कोई पेज नहीं खुला" - जबकि YouTube खोला था).
 * जड़: तेज़ रास्ते (बिना AI) वाले काम कहीं याद नहीं होते थे ([com.dk.assistant.ShowPage] सिर्फ़ AI एजेंट के बाद,
 * वो भी सिर्फ़ मेमोरी में, ऐप बंद = सब गायब) और "दिखाओ" पर सिर्फ़ ऐप खुलता था, वही सर्च नहीं.
 * यहाँ: मालिक के दिए हर पूरे काम की सूची (क्रम, बोली बात, ऐप, प्रकार, सर्च / कॉन्टैक्ट / मैसेज, समय) +
 * "मैंने क्या-क्या बोला" / "तीसरा वाला दिखाओ" / "वो YouTube वाला" पहचानना + दोबारा चलाने का action.
 * Android import नहीं (सिर्फ़ org.json) -> JVM unit test. सहेजना / चलाना [com.dk.assistant.DoneTasks] में.
 */
object DoneRules {
    enum class Kind(val hi: String) { OPEN_APP("ऐप खोलना"), SEARCH("सर्च"), PLAY("चलाना"), CALL("कॉल"), MESSAGE("मैसेज"), VOICE_MSG("वॉइस मैसेज"), OTHER("काम") }

    data class Task(
        val seq: Int, val said: String, val pkg: String, val app: String, val kind: Kind,
        val query: String = "", val contact: String = "", val text: String = "",
        /** तेज़ रास्ते का असली action (JSON) - दोबारा चलाने के लिए वही */
        val action: String = "", val at: Long = 0L,
        /** 6 दिसंबर 2026: काम हुआ या नहीं - "पिछला काम" सिर्फ़ सफल में से */
        val ok: Boolean = true,
    )

    /** ऐप बंद होने के बाद भी इतने काम याद */
    const val KEEP = 20
    /** "मैंने क्या-क्या बोला" पर इतने (ताज़ा) बोले जाएँ */
    const val LIST_MAX = 10

    const val EMPTY_NOTE = "TASK_HISTORY_EMPTY: the user has not given DK any task yet (the saved list is really empty). Tell him so in one short line."

    fun nextSeq(list: List<Task>): Int = (list.maxOfOrNull { it.seq } ?: 0) + 1

    /** पुराने से नए क्रम में; [KEEP] से ज़्यादा = सबसे पुराना हटे */
    fun push(list: List<Task>, t: Task): List<Task> = (list + t).takeLast(KEEP)

    /** तेज़ रास्ते का action -> प्रकार; null = याद रखने लायक काम नहीं (होम / बैक / आवाज़ / टॉर्च...) */
    fun kindOf(type: String): Kind? = when (type) {
        "open_app" -> Kind.OPEN_APP
        "youtube_search", "app_search", "browser_search", "shop_search" -> Kind.SEARCH
        "youtube_play" -> Kind.PLAY
        "call_contact" -> Kind.CALL
        else -> null
    }

    private val APPS = linkedMapOf(
        "youtube" to listOf("youtube", "यूट्यूब", "यूटूब", "yt"),
        "whatsapp" to listOf("whatsapp", "व्हाट्सएप", "व्हाट्सऐप", "वाट्सएप", "वॉट्सऐप", "whats app"),
        "chrome" to listOf("chrome", "क्रोम", "browser", "ब्राउज़र", "google", "गूगल"),
        "instagram" to listOf("instagram", "इंस्टाग्राम", "insta", "इंस्टा"),
        "facebook" to listOf("facebook", "फेसबुक"),
        "flipkart" to listOf("flipkart", "फ्लिपकार्ट"),
        "amazon" to listOf("amazon", "अमेज़न", "अमेजन"),
        "maps" to listOf("maps", "मैप", "नक्शा"),
        "phone" to listOf("कॉल", "call", "फ़ोन", "फोन", "dialer"),
        "play store" to listOf("play store", "प्ले स्टोर"),
        "gallery" to listOf("gallery", "गैलरी", "photos", "फोटो"),
    )

    private fun lc(s: String) = s.lowercase().trim()

    /** "YouTube" / "यूट्यूब" -> "youtube" (जाना-पहचाना नाम), नहीं तो खाली */
    fun appKey(text: String): String {
        val t = " " + lc(text) + " "
        return APPS.entries.firstOrNull { (_, w) -> w.any { t.contains(it) } }?.key.orEmpty()
    }

    private fun taskAppKey(t: Task): String = appKey(t.app + " " + t.pkg).ifBlank {
        when (t.kind) { Kind.CALL -> "phone"; Kind.MESSAGE, Kind.VOICE_MSG -> "whatsapp"; else -> "" }
    }

    private fun appLabelOf(type: String, a: JSONObject): String = when (type) {
        "youtube_search", "youtube_play" -> "YouTube"
        "browser_search" -> a.optString("browser", "chrome").ifBlank { "chrome" }.let { if (it == "default") "browser" else it }.replaceFirstChar { it.uppercase() }
        "call_contact" -> "फ़ोन"
        else -> a.optString("app").ifBlank { a.optString("name") }
    }

    /** तेज़ रास्ते का पूरा हुआ काम -> सूची की एक पंक्ति (null = याद नहीं रखना) */
    fun fromAction(seq: Int, said: String, a: JSONObject, pkg: String, at: Long, ok: Boolean = true): Task? {
        val type = a.optString("type")
        val kind = kindOf(type) ?: return null
        val app = appLabelOf(type, a)
        return Task(seq, said.trim().take(200), pkg, app, kind,
            query = a.optString("query").take(120),
            contact = if (kind == Kind.CALL) a.optString("name").take(60) else "",
            action = a.toString().take(600), at = at, ok = ok)
    }

    private val NAV_ONLY = listOf("होम", "home", "बैक", "back", "वापस", "पीछे", "आवाज़", "volume", "टॉर्च", "torch", "लॉक", "lock")
    private val CALL_W = listOf("कॉल", "call", "फ़ोन लगा", "फोन लगा", "फोन करो", "फ़ोन करो")
    private val MSG_W = listOf("मैसेज", "message", "msg", "मेसेज", "भेजो", "भेज दो", "bhejo")
    private val SEARCH_W = listOf("सर्च", "search", "खोज", "ढूँढ", "ढूंढ", "dhoond", "find")
    private val OPEN_W = listOf("खोल", "open", "khol", "ओपन", "चालू कर")

    private fun has(t: String, w: List<String>) = w.any { t.contains(it) }

    /** AI एजेंट वाला काम (action JSON नहीं) - बोली बात + अभी खुला ऐप से प्रकार */
    fun fromWords(seq: Int, said: String, pkg: String, app: String, at: Long, appOpen: Boolean): Task? {
        val t = lc(said)
        // "पिछला काम करो" / "मैंने क्या-क्या बोला" खुद कोई नया काम नहीं
        if (t.isBlank() || isRedoAsk(t) || isListAsk(t)) return null
        val kind = when {
            has(t, CALL_W) -> Kind.CALL
            has(t, MSG_W) -> Kind.MESSAGE
            has(t, SEARCH_W) -> Kind.SEARCH
            has(t, OPEN_W) -> Kind.OPEN_APP
            else -> Kind.OTHER
        }
        // "होम पर आओ" / "पीछे जाओ" जैसी चलाने भर की बात सूची में नहीं
        if (kind == Kind.OTHER && (has(t, NAV_ONLY) || !appOpen)) return null
        return Task(seq, said.trim().take(200), if (appOpen) pkg else "", if (appOpen) app else "", kind, query = if (kind == Kind.SEARCH) searchWords(said) else "", at = at)
    }

    /** "YouTube खोलो और पवन सिंह का गाना सर्च करो" -> "पवन सिंह का गाना" (मोटा अंदाज़ा, सिर्फ़ दिखाने को) */
    fun searchWords(said: String): String {
        val part = said.split(Regex("(?i)\\s(और|फिर|then|and|,)\\s|,")).lastOrNull { has(lc(it), SEARCH_W) } ?: said
        val cut = part.replace(Regex("(?i)\\s*(सर्च|search|खोज|ढूँढ|ढूंढ)\\S*.*$"), "").trim()
        val noApp = cut.replace(Regex("(?i)^(\\S+\\s+)?(पर|में|on|in)\\s+"), "").trim()
        return noApp.ifBlank { part.trim() }.take(80)
    }

    /** सूची में बोलने लायक छोटा वर्णन */
    fun describe(t: Task): String = when (t.kind) {
        Kind.SEARCH -> if (t.query.isNotBlank()) "${t.query} ${t.app.ifBlank { "ऐप" }} पर सर्च" else t.said
        Kind.PLAY -> "${t.app.ifBlank { "YouTube" }} पर ${t.query} चलाया"
        Kind.OPEN_APP -> if (t.app.isNotBlank()) "${t.app} खोला" else t.said
        Kind.CALL -> if (t.contact.isNotBlank()) "${t.contact} को कॉल" else t.said
        Kind.MESSAGE -> if (t.contact.isNotBlank()) "${t.app.ifBlank { "WhatsApp" }} पर ${t.contact} को मैसेज" + (if (t.text.isNotBlank()) " (\"${t.text.take(40)}\")" else "") else t.said
        Kind.VOICE_MSG -> "WhatsApp पर ${t.contact} को वॉइस मैसेज" + (if (t.text.isNotBlank()) " (\"${t.text.take(40)}\")" else "")
        Kind.OTHER -> t.said
    }.trim()

    /** बोलने वाली सूची: ताज़ा [LIST_MAX], पुराने से नए - नंबर 1 = इनमें सबसे पुराना */
    fun listing(list: List<Task>): List<Task> = list.takeLast(LIST_MAX)

    /** "आपने ये बोला था: 1) ..., 2) ..." - 6 दिसंबर 2026 (मालिक: "पूरी सूची क्रम से"): सारे सहेजे ([KEEP]), नंबर = [pick] वाले */
    fun spoken(list: List<Task>): String {
        if (list.isEmpty()) return ""
        return "आपने ये बोला था: " + list.mapIndexed { i, t -> "${i + 1}) ${describe(t)}" + (if (t.ok) "" else " (नहीं हो पाया)") }.joinToString(", ") + "।"
    }

    private fun hhmm(at: Long): String = if (at <= 0L) "" else
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getDefault() }.format(java.util.Date(at))

    fun listReply(list: List<Task>): String {
        if (list.isEmpty()) return EMPTY_NOTE
        return "TASK_HISTORY (the real saved list, oldest first). Say to the user exactly this, in this order, nothing added or dropped: \"${spoken(list)}\" " +
            "If he then says 'N वाला दिखाओ' / 'फिर से खोलो' call show_page with which=N (or the app name, or empty = latest)."
    }

    /** मॉडल के संदर्भ में हर बार - "पिछला काम" / "वो वाला" / "फिर से करो" समझने को */
    fun contextBlock(list: List<Task>): String {
        val l = listing(list)
        if (l.isEmpty()) return ""
        // 6 दिसंबर 2026 (मालिक: नए सत्र में पिछले काम याद नहीं / "पिछला काम" पर अभी वाला कमांड दोबारा): नंबर = पूरी सूची वाले,
        // समय + सफल/असफल; "पिछला" = सबसे ताज़ा सफल, कभी अभी बोला / आइलैंड में दिखता कमांड नहीं
        val off = list.size - l.size
        val prev = list.indexOfLast { it.ok }.let { if (it < 0) list.size else it + 1 }
        return "\nTASKS THE USER GAVE DK (saved on the phone, oldest first - numbers are the ones the user will say): " +
            l.mapIndexed { i, t -> "${off + i + 1}) ${describe(t)}" + (if (t.pkg.isNotBlank()) " [${t.pkg}]" else "") +
                hhmm(t.at).let { if (it.isBlank()) "" else " $it" } + (if (t.ok) "" else " FAILED") }.joinToString("; ") +
            ". 'वो वाला' / 'पिछला काम' / 'वही फिर से' / 'दोबारा करो' / 'जो काम बोला था दिखाओ' = #$prev (the latest successful one BEFORE his current words) - " +
            "never the command he is saying right now and never the text shown in the island / status box. " +
            "To show / reopen / replay one call show_page with which = its number or app name; to list them call show_page with list=true. " +
            "Never say 'no page / nothing is open' while this list is not empty. Showing / reopening never calls or sends again."
    }

    // ---------- मालिक की बात पहचानना ----------

    private val NEG = listOf("मत ", "नहीं दिखा", "ना दिखा", "रहने दो", "don't", "dont", "mat ")

    private val LIST_ASK = listOf(
        "क्या-क्या बोला", "क्या क्या बोला", "क्या-क्या बोले", "क्या क्या बोले", "क्या-क्या कहा", "क्या क्या कहा",
        "क्या-क्या काम", "क्या क्या काम", "कौन-कौन से काम", "कौन कौन से काम", "कौन-से काम", "कौन से काम", "कितने काम",
        "काम की लिस्ट", "कामों की लिस्ट", "काम की सूची", "कामों की सूची", "पिछले काम बता", "पिछले सारे काम",
        "टास्क हिस्ट्री", "task history", "kya kya bola", "kya kya kaam", "what did i ask", "what all did i",
    )

    /**
     * 6 दिसंबर 2026 (मालिक: "पिछला काम करो" पर DK ने आइलैंड में दिखता अभी वाला कमांड दोबारा चला दिया).
     * जड़: [ref] सिर्फ़ "दिखाओ / फिर से" वाले वाक्य पकड़ता था - "पिछला काम करो" / "पिछले काम दे दो" null = एजेंट को नया काम,
     * एजेंट ने स्क्रीन (आइलैंड) पढ़कर वही चला दिया. ये वाक्य = पुराने काम की बात.
     */
    private val REDO_ASK = listOf(
        "पिछला काम", "पिछले काम", "पिछली काम", "पिछले वाला", "पिछला वाला", "पिछले वाले", "पिछली वाली", "पिछला टास्क",
        "वही फिर से", "वही दोबारा", "वही दुबारा", "वो फिर से", "दोबारा करो", "दुबारा करो", "फिर से करो", "दोबारा कर दो", "फिर से कर दो",
        "pichla kaam", "pichhla kaam", "pichle kaam", "pichla wala", "wahi phir se", "dobara karo", "phir se karo",
        "previous task", "last task", "do it again", "same again",
    )

    fun isRedoAsk(text: String): Boolean {
        val t = lc(text)
        return REDO_ASK.any { t.contains(it) } && !NEG.any { t.contains(it) }
    }

    /** साफ़ "करो / खोलो / चलाओ / दिखाओ" = सीधा दोबारा; "पिछले काम दे दो" / "पिछला वाला" जैसा = पहले छोटा सवाल */
    private val CLEAR_DO = listOf("करो", "कर दो", "खोलो", "खोल दो", "चलाओ", "चला दो", "दिखाओ", "दिखा दो", "फिर से", "दोबारा", "दुबारा",
        "karo", "kholo", "chalao", "dikhao", "again", "open", "play", "show")

    /** कई सफल काम + बात अस्पष्ट = पूछो (एक ही काम हो तो पूछना नहीं) */
    fun ambiguous(text: String, list: List<Task>): Boolean = list.count { it.ok } >= 2 && !has(lc(text), CLEAR_DO)

    /**
     * "पिछला काम": अभी बोली बात ([current]) / "पिछला काम करो" जैसी बात / असफल काम नहीं - उससे ठीक पहले का सफल काम.
     * null = सूची में ऐसा कोई नहीं.
     */
    fun previous(list: List<Task>, current: String = ""): Task? {
        val cur = lc(current)
        return list.lastOrNull { t ->
            t.ok && !isRedoAsk(t.said) && !isListAsk(t.said) && (cur.isBlank() || lc(t.said) != cur)
        }
    }

    /** "पिछला काम YouTube पर पवन सिंह सर्च करना था" वाला हिस्सा */
    fun todo(t: Task): String = when (t.kind) {
        Kind.SEARCH -> if (t.query.isNotBlank()) "${t.app.ifBlank { "ऐप" }} पर ${t.query} सर्च करना" else t.said
        Kind.PLAY -> "${t.app.ifBlank { "YouTube" }} पर ${t.query} चलाना"
        Kind.OPEN_APP -> if (t.app.isNotBlank()) "${t.app} खोलना" else t.said
        Kind.CALL -> if (t.contact.isNotBlank()) "${t.contact} को कॉल करना" else t.said
        Kind.MESSAGE, Kind.VOICE_MSG -> if (t.contact.isNotBlank()) "${t.contact} को मैसेज भेजना" else t.said
        Kind.OTHER -> t.said
    }.trim()

    fun askLine(t: Task): String = "पिछला काम ${todo(t)} था, वही खोलूँ?"

    fun askNote(list: List<Task>, t: Task): String {
        val n = list.indexOf(t) + 1
        return "ASK_FIRST: do NOT run anything yet. Ask the user exactly this one short question: \"${askLine(t)}\" " +
            "If he says yes / हाँ, call show_page with which=$n. If he names another task, use that number. Never re-run the command he is saying now or the island text."
    }

    /** "मैंने क्या-क्या काम बोले?" */
    fun isListAsk(text: String): Boolean {
        val t = lc(text)
        return LIST_ASK.any { t.contains(it) }
    }

    private val SHOW_W = listOf("दिखा", "dikha", "show", "फिर से", "दोबारा", "दुबारा", "again", "phir se", "dobara", "replay", "reopen")
    private val REDO_W = listOf("खोल", "open", "khol", "कर", "चला", "chala", "kar")
    private val REF_W = listOf(
        "जो काम", "काम बोला", "जो बोला", "जो कहा", "जो किया था", "वो काम", "वह काम", "पिछला", "पिछले वाला", "पिछली बार",
        "last wala", "last वाला", "आख़िरी वाला", "आखिरी वाला", "वो वाला", "वह वाला", "वोवाला", "wo wala", "वाला काम",
    )

    private val ORD = listOf(
        1 to listOf("पहला", "पहले वाला", "पहली", "first", "pehla", "pahla", "एक नंबर"),
        2 to listOf("दूसरा", "दूसरे", "दूसरी", "second", "dusra", "दो नंबर"),
        3 to listOf("तीसरा", "तीसरे", "तीसरी", "third", "teesra", "tisra", "तीन नंबर"),
        4 to listOf("चौथा", "चौथे", "चौथी", "fourth", "chautha"),
        5 to listOf("पाँचवाँ", "पांचवां", "पाँचवा", "पांचवा", "पाँचवें", "पांचवें", "fifth"),
        6 to listOf("छठा", "छठे", "sixth"), 7 to listOf("सातवाँ", "सातवां", "seventh"),
        8 to listOf("आठवाँ", "आठवां", "eighth"), 9 to listOf("नौवाँ", "नौवां", "ninth"), 10 to listOf("दसवाँ", "दसवां", "tenth"),
    )

    /** "तीसरा वाला" / "3 वाला" / "नंबर 3" / "which=3" -> 3 */
    fun ordinal(text: String): Int? {
        val t = lc(text)
        Regex("^\\s*(\\d{1,2})\\s*$").find(t)?.let { return it.groupValues[1].toInt() }
        Regex("(?:नंबर|number|no\\.?|#)\\s*(\\d{1,2})|(\\d{1,2})\\s*(?:वाला|वाले|वाली|wala|नंबर|st|nd|rd|th)").find(t)?.let { m ->
            return (m.groupValues[1].ifBlank { m.groupValues[2] }).toIntOrNull()
        }
        return ORD.firstOrNull { (_, w) -> w.any { t.contains(it) } }?.first
    }

    sealed class Ref {
        object Latest : Ref()
        data class Num(val n: Int) : Ref()
        data class App(val key: String) : Ref()
        /** "क्या भेजा था दिखाओ" = आख़िरी मैसेज वाली चैट */
        object LastMessage : Ref()
    }

    /**
     * "जो काम बोला था दिखाओ" / "फिर से खोलो" / "वो YouTube वाला दिखाओ" / "तीसरा वाला दिखाओ" -> कौन-सा काम.
     * null = यह पुराने काम की बात नहीं (जैसे "चैट दिखाओ", "पहला वीडियो चलाओ").
     * [afterList] = DK ने अभी-अभी सूची बोली थी (तब "तीसरा वाला दिखाओ" पक्का सूची का नंबर है).
     */
    fun ref(text: String, list: List<Task>, afterList: Boolean = false): Ref? {
        val t = " " + lc(text) + " "
        if (t.isBlank() || NEG.any { t.contains(it) } || isListAsk(t)) return null
        val n0 = ordinal(t)
        if (isRedoAsk(t) && n0 == null && !(has(t, listOf("वाला", "वाले", "wala")) && appKey(t).isNotBlank() && !has(t, listOf("पिछला", "पिछले")))) return Ref.Latest
        val show = has(t, SHOW_W)
        val redo = has(t, listOf("फिर से", "दोबारा", "दुबारा", "again", "phir se", "dobara")) && has(t, REDO_W)
        if (!show && !redo) return null
        // "दोबारा कॉल करो" / "फिर से मैसेज भेजो" = नया काम (कॉल / भेजना), पुराना दिखाना नहीं
        if (!has(t, listOf("दिखा", "dikha", "show")) && (has(t, CALL_W) || has(t, MSG_W))) return null
        val n = ordinal(t)
        val taskWord = has(t, listOf("काम", "टास्क", "task", "kaam", "जो बोला", "जो कहा"))
        if (n != null && (afterList || taskWord)) return Ref.Num(n)
        if (has(t, listOf("क्या भेजा", "जो भेजा", "kya bheja", "भेजा था", "भेजा हुआ")) && list.any { it.kind == Kind.MESSAGE || it.kind == Kind.VOICE_MSG }) return Ref.LastMessage
        val wala = has(t, listOf("वाला", "वाले", "वाली", "wala"))
        val key = appKey(t)
        if (wala && key.isNotBlank() && list.any { taskAppKey(it) == key }) return Ref.App(key)
        if (has(t, REF_W) || taskWord) return Ref.Latest
        // सिर्फ़ "फिर से खोलो" / "दोबारा खोलो" = आख़िरी काम
        if (redo && key.isBlank()) return Ref.Latest
        return null
    }

    /** show_page के which: "" = ताज़ा, "3" = सूची का नंबर, "youtube" = उस ऐप का ताज़ा */
    fun refOf(which: String): Ref {
        val w = which.trim()
        if (w.isBlank() || lc(w) in listOf("latest", "last", "आख़िरी", "आखिरी", "वो वाला")) return Ref.Latest
        ordinal(w)?.let { return Ref.Num(it) }
        val key = appKey(w)
        return if (key.isNotBlank()) Ref.App(key) else Ref.App(lc(w))
    }

    /** कौन-सा काम; अस्पष्ट = सबसे ताज़ा (बार-बार मत पूछो) */
    fun pick(list: List<Task>, ref: Ref): Task? {
        if (list.isEmpty()) return null
        return when (ref) {
            Ref.Latest -> previous(list) ?: list.last()
            is Ref.Num -> list.getOrNull(ref.n - 1) ?: list.last()
            is Ref.App -> list.lastOrNull { taskAppKey(it) == ref.key || lc(it.app).contains(ref.key) || it.pkg.contains(ref.key) } ?: list.last()
            Ref.LastMessage -> list.lastOrNull { it.kind == Kind.MESSAGE || it.kind == Kind.VOICE_MSG } ?: list.last()
        }
    }

    /**
     * दोबारा चलाने का action. कॉल / मैसेज कभी दोबारा नहीं (null -> चैट / कॉल लिस्ट खोलो).
     * सर्च वाला = वही सर्च फिर से (सिर्फ़ ऐप खोलना नहीं).
     */
    fun replayAction(t: Task): JSONObject? {
        when (t.kind) {
            Kind.CALL -> return JSONObject().put("type", "call_log")
            Kind.MESSAGE, Kind.VOICE_MSG -> return null
            else -> {}
        }
        if (t.action.isNotBlank()) try {
            val a = JSONObject(t.action)
            if (kindOf(a.optString("type")) in listOf(Kind.OPEN_APP, Kind.SEARCH, Kind.PLAY)) return a
        } catch (ignored: Exception) { }
        val app = t.app.ifBlank { t.pkg }
        return when {
            t.kind == Kind.SEARCH && t.query.isNotBlank() && appKey(app) == "youtube" -> JSONObject().put("type", "youtube_search").put("query", t.query)
            t.kind == Kind.SEARCH && t.query.isNotBlank() && app.isNotBlank() -> JSONObject().put("type", "app_search").put("app", app).put("query", t.query)
            app.isNotBlank() -> JSONObject().put("type", "open_app").put("name", app)
            else -> null
        }
    }

    fun shownNote(t: Task, ok: Boolean): String =
        if (ok) "SHOWN_AGAIN: reopened on the screen the user's earlier task \"${describe(t)}\" (nothing was called or sent again). Tell him in one short line that it is open again."
        else "SHOW_FAILED: could not reopen \"${describe(t)}\". Say so honestly in one short line."

    // ---------- सहेजना ----------

    fun encode(list: List<Task>): String = JSONArray().apply {
        list.forEach { t ->
            put(JSONObject().put("n", t.seq).put("said", t.said).put("pkg", t.pkg).put("app", t.app).put("kind", t.kind.name)
                .put("query", t.query).put("contact", t.contact).put("text", t.text).put("action", t.action).put("at", t.at).put("ok", t.ok))
        }
    }.toString()

    fun decode(s: String?): List<Task> = try {
        if (s.isNullOrBlank()) emptyList() else {
            val a = JSONArray(s)
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                Task(o.optInt("n"), o.optString("said"), o.optString("pkg"), o.optString("app"),
                    runCatching { Kind.valueOf(o.optString("kind")) }.getOrDefault(Kind.OTHER),
                    o.optString("query"), o.optString("contact"), o.optString("text"), o.optString("action"), o.optLong("at"), o.optBoolean("ok", true))
            }.takeLast(KEEP)
        }
    } catch (_: Exception) { emptyList() }
}
