package com.dk.assistant.connect

import android.content.Context

/**
 * 22 दिसंबर 2026 (मालिक: "Gmail कनेक्ट होने के बाद भी DK न मेल लिख पाता है, न सेव, न पढ़ पाता है - कनेक्टर से जुड़ा ऐप
 * बिना खोले सीधे काम करे; Calendar जुड़ा है तो Calendar का काम भी बिना ऐप खोले").
 *
 * जड़ (root cause), तीन जगह:
 * 1. [com.dk.assistant.AgentRunner] पहले `looksLikePhoneTask` से तय करता था "बातचीत" या "फ़ोन का काम". "मेरे मेल चेक करो",
 *    "कल कैलेंडर में क्या है" जैसी बात में उस सूची का कोई शब्द नहीं = बातचीत वाला AI ([com.dk.assistant.BrainManager.streamChat]) -
 *    और उसके prompt (buildChatStreamPrompt) में कनेक्टर का ज़िक्र ही नहीं था = AI अंदाज़े से "मैं आपके मेल नहीं देख सकता" बोल देता था.
 * 2. "मेल भेजो" (शब्द "भेज") = फ़ोन-काम, पर फिर हाइब्रिड / टूल एजेंट या "ऐप के अंदर" वाला लूप पहले चलता - वो Gmail ऐप खोलकर
 *    स्क्रीन पर टैप करने लगता, कनेक्टर वाला सीधा रास्ता (`{"type":"connector"}`) पीछे छूट जाता.
 * 3. Accessibility बंद (Samsung अक्सर बंद कर देता है) = चैट सिर्फ़ बातचीत; AI `{"type":"connector",...}` लौटाए तब भी
 *    [com.dk.assistant.ChatActivity] / DkaiScreen उसमें से सिर्फ़ "say" दिखाते थे, कनेक्टर कभी चलता ही नहीं था.
 *
 * यहाँ: बात किसी **जुड़े** कनेक्टर की है या नहीं ([pick]) - हाँ = सीधे कनेक्टर वाला रास्ता (बातचीत / ऐप खोलना नहीं).
 * "हाँ भेज दो" जैसा छोटा जवाब (पूछने के बाद) भी उसी कनेक्टर पर ([followUp]).
 */
object ConnectorRoute {
    /** कनेक्टर id -> बोलचाल के शब्द (शब्द का शुरुआती हिस्सा मिले = काफ़ी, जैसे "मेलों", "कैलेंडर में") */
    val WORDS: Map<String, List<String>> = mapOf(
        "gmail" to listOf("gmail", "जीमेल", "ईमेल", "इमेल", "email", "e-mail", "mail", "mails", "मेल", "मेलों", "मेल्स",
            "inbox", "इनबॉक्स", "ड्राफ्ट", "ड्राफ़्ट", "draft"),
        "calendar" to listOf("calendar", "कैलेंडर", "कैलेण्डर", "कलेंडर", "meeting", "मीटिंग", "इवेंट", "event",
            "appointment", "अपॉइंटमेंट", "शेड्यूल", "schedule"),
        "drive" to listOf("drive", "ड्राइव", "गूगल ड्राइव"),
        "tasks" to listOf("tasks", "google tasks", "गूगल टास्क", "todo", "to-do", "टूडू"),
        "sheets_docs" to listOf("sheet", "sheets", "शीट", "स्प्रेडशीट", "spreadsheet", "doc", "docs", "डॉक", "डॉक्स",
            "document", "डॉक्यूमेंट", "डॉक्युमेंट"),
        "github" to listOf("github", "गिटहब", "गिथब", "repo", "repos", "रिपो", "repository", "रिपॉजिटरी"),
    )

    /** MCP वाले मशहूर ऐप - server के नाम / URL में ये दिखे तो हिंदी नाम भी पहचानो */
    val MCP_WORDS: Map<String, List<String>> = mapOf(
        "zepto" to listOf("zepto", "ज़ेप्टो", "जेप्टो", "जैप्टो"),
        "swiggy" to listOf("swiggy", "स्विगी", "स्वीगी"),
        "instamart" to listOf("instamart", "इंस्टामार्ट", "इन्स्टामार्ट"),
        "dineout" to listOf("dineout", "डाइनआउट"),
        "zomato" to listOf("zomato", "ज़ोमैटो", "जोमैटो", "ज़ोमाटो", "जोमाटो"),
        "district" to listOf("district", "डिस्ट्रिक्ट"),
    )

    /** इन शब्दों के साथ आए (जैसे "मेल" -> "मेला") तो वह कनेक्टर वाला शब्द नहीं */
    private val NOT = setOf("मेला", "मेले", "मेलजोल", "मेलोडी", "eventually", "documentary", "doctor", "docter", "drivers", "driver", "driving", "ड्राइवर", "ड्राइविंग", "ड्राइवरों")

    /** ऐप खुद खोलना है ("जीमेल ऐप खोलो") = पहले जैसा ऐप खोलना, कनेक्टर नहीं */
    private val APP_WORD = Regex("(?i)(^|\\s)(ऐप|एप|app|एप्प|ऐप्प)(\\s|$|में|को|से)")
    private val OPEN = Regex("(?i)खोल|open|ओपन")
    private val DO_WORDS = Regex("(?i)पढ़|पढ|भेज|send|read|लिख|बता|दिखा|show|check|चेक|सेव|save|ड्राफ्ट|ड्राफ़्ट|draft|जोड़|जोड|add|बना|create|ढूंढ|ढूँढ|खोज|search|find|मँगा|मंगा|order|ऑर्डर|डाल|हटा|delete|मिटा|क्या है|कब है|कितन|list|लिस्ट|reply|रिप्लाई|जवाब")

    fun tokens(t: String): List<String> = t.lowercase().split(Regex("[\\s,.;:!?।'\"()\\[\\]{}]+")).filter { it.isNotBlank() }

    private fun hit(tok: String, key: String): Boolean {
        if (tok in NOT) return false
        if (tok == key) return true
        // शब्द के आगे विभक्ति / बहुवचन ("मेलों", "कैलेंडर्स", "टास्क्स") - छोटे शब्द (doc, मेल) सिर्फ़ पूरे
        return key.length >= 4 && tok.startsWith(key) && tok.length <= key.length + 4
    }

    /** Pure: बात में कौन सा कनेक्टर (सिर्फ़ [on] में से). [mcp] = MCP server id -> उसका नाम + URL */
    fun pickPure(text: String, on: Set<String>, mcp: Map<String, String> = emptyMap()): String? {
        val t = text.trim()
        if (t.isEmpty()) return null
        // "जीमेल ऐप खोलो" / "ज़ेप्टो खोलो" (कोई काम का शब्द नहीं) = ऐप खुद खोलना
        if (APP_WORD.containsMatchIn(t) || (OPEN.containsMatchIn(t) && !DO_WORDS.containsMatchIn(t.replace(OPEN, "")))) return null
        val tok = tokens(t)
        // MCP पहले (ज़ेप्टो / स्विगी में "ऑर्डर" जैसा शब्द भी हो सकता है)
        for ((id, nameUrl) in mcp) {
            val nu = nameUrl.lowercase()
            val words = MCP_WORDS.filterKeys { nu.contains(it) }.values.flatten() + tokens(nameUrl.substringBefore(" http")).filter { it.length >= 4 }
            if (words.any { w -> tok.any { hit(it, w.lowercase()) } || (w.contains(' ') && t.lowercase().contains(w)) }) return id
        }
        for ((id, words) in WORDS) {
            if (id !in on) continue
            if (words.any { w -> tok.any { hit(it, w) } || (w.contains(' ') && t.lowercase().contains(w)) }) return id
        }
        return null
    }

    // ------------------------------------------------------------ पूछने के बाद "हाँ" भी उसी कनेक्टर पर
    const val FOLLOW_MS = 3 * 60_000L
    @Volatile private var lastId: String = ""
    @Volatile private var lastAt: Long = 0L

    fun remember(id: String, now: Long = System.currentTimeMillis()) { if (id.isNotBlank()) { lastId = id; lastAt = now } }
    fun forget() { lastId = ""; lastAt = 0L }

    private val YES_NO = Regex("(?i)^(हाँ|हां|हा|han|haan|ha|yes|yeah|ok|okay|ओके|ठीक|सही|भेज|send|कर दो|कर दीजिए|बिल्कुल|जी|नहीं|नही|no|mat|मत|रहने|cancel|रद्द|रुको|बदल|change)")

    /** Pure: पिछले कनेक्टर काम के 3 मिनट के अंदर छोटा हाँ/नहीं/बदलो वाला जवाब */
    fun followUpPure(text: String, last: String, at: Long, now: Long): String? {
        if (last.isBlank() || now - at !in 0..FOLLOW_MS) return null
        val t = text.trim()
        if (t.isEmpty() || tokens(t).size > 4) return null
        return if (YES_NO.containsMatchIn(t)) last else null
    }

    fun followUp(text: String, now: Long = System.currentTimeMillis()): String? = followUpPure(text, lastId, lastAt, now)

    // ------------------------------------------------------------ फ़ोन पर
    fun onIds(c: Context): Set<String> = try { ConnectorStore.connected(c).map { it.id }.toSet() } catch (_: Exception) { emptySet() }

    fun mcpMap(c: Context): Map<String, String> = try {
        ConnectorStore.mcpServers(c).associate { it.id to (it.name + " " + it.url) }
    } catch (_: Exception) { emptyMap() }

    fun anyConnected(c: Context): Boolean = onIds(c).isNotEmpty() || mcpMap(c).isNotEmpty()

    /** यह बात किसी जुड़े कनेक्टर से सीधे होनी चाहिए? (id, नहीं तो null) */
    fun pick(c: Context, text: String): String? = try {
        pickPure(text, onIds(c), mcpMap(c)) ?: followUp(text)
    } catch (e: Exception) { com.dk.assistant.Quiet.note(e); null }

    /** Pure: एजेंट को साफ़ निर्देश - ऐप मत खोलो, कनेक्टर action चलाओ */
    fun note(id: String): String =
        "\nCONNECTOR FIRST: the user's request is about his CONNECTED '$id' account. Do it DIRECTLY with " +
            "{\"type\":\"connector\",\"connector\":\"$id\",\"action\":\"...\",\"args\":{...}} (set done=false and read the result next turn). " +
            "Do NOT open the app and do NOT tap on the screen for this. Writing / saving a mail = gmail draft; sending = gmail send " +
            "(ask once with {\"type\":\"ask\"}, then confirmed=true after a clear yes). Reading = search then read. " +
            "If the result starts with FAILED, tell him that exact problem."

    /** Pure: बातचीत वाले AI के लिए एक लाइन (जुड़े कनेक्टर पर [SCREEN] = DK का काम करने वाला रास्ता) */
    fun chatLinePure(on: Collection<String>, mcpNames: Collection<String>): String {
        val all = on + mcpNames
        if (all.isEmpty()) return ""
        return "\nCONNECTED ACCOUNTS: " + all.joinToString() + ". If the user asks to read, check, search, write, save, send, add, " +
            "order or change anything in these (his mail, calendar, Drive, tasks, sheets/docs, GitHub, or these apps), you CAN do it " +
            "directly through the connected account: reply exactly [SCREEN]. Never say you cannot access them."
    }

    fun chatLine(c: Context): String = try {
        chatLinePure(onIds(c).filter { it in WORDS.keys }, ConnectorStore.mcpServers(c).map { it.name })
    } catch (e: Exception) { com.dk.assistant.Quiet.note(e); "" }
}
