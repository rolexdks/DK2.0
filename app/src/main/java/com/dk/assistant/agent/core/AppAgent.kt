package com.dk.assistant.agent.core

import org.json.JSONObject

/**
 * 4 दिसंबर 2026 (मालिक: "सार्वभौमिक ऐप-नियंत्रण एजेंट" - हर ऐप में एक ही तरीका, किसी ऐप के लिए अलग कोड नहीं).
 * पुराना फ़ोन वाला एजेंट ([com.dk.assistant.AgentRunner]) ही काम करता है; यहाँ सिर्फ़ उसकी कमियों के pure नियम (JVM test):
 *  - [inApp]: "ऐप के अंदर कुछ करना" वाला आदेश (खोजो / जोड़ो / इंस्टॉल / ऑर्डर / भेजो...)
 *  - [intentPrompt] / [parseIntent] / [localIntent]: बात का मतलब = {ऐप, लक्ष्य, खोज-शब्द, कदम, जोखिम}; खोज में पूरा आदेश कभी नहीं
 *  - [LOOP_RULE]: एक बार में एक कदम, लोडिंग / पॉप-अप, हर कदम बोलकर, "हो गया" = स्क्रीन पर सबूत ([proofOk])
 *  - [busy]: लोडिंग / स्पिनर; [mask] / [privateScreen]: OTP / कार्ड / CVV न मॉडल को, न log में
 *  - [followUp] / [memoNote]: "हाँ आगे बढ़ाओ" / "COD कर दो" = पिछला काम वहीं से
 *  - [hintFor]: ऐप-संकेत सूची (assets/app_hints.json) - नया ऐप = सिर्फ़ सूची में एक पंक्ति, कोड नहीं
 */
object AppAgent {
    // ------------------------------------------------------------------ कौन-सा आदेश एजेंट-लूप में

    private val IN_APP = Regex(
        "सर्च|खोज|ढूँढ|ढूंढ|search|find|कार्ट|cart|जोड़|ऐड कर|add to|डाल दो|डालो|इंस्टॉल|इनस्टॉल|install|अपडेट कर|" +
            "ऑर्डर|आर्डर|order|मँगा|मंगा|मँगवा|मंगवा|खरीद|buy|book|बुक कर|भेजो|भेज दो|send|मैसेज|message|लिखो|type|" +
            "प्रोसेस|process|checkout|चेकआउट|cod\\b|कैश ऑन|cash on|प्ले कर|चलाओ|play\\b|" +
            // 16 दिसंबर 2026: "मुझे स्विगी से दो प्लेट मोमोज़ चाहिए" / "dhundo" / "mangao" भी ऐप के अंदर का काम
            "चाहिए|chahiye|chaiye|dhund|dhoond|khojo|mangao|mangwao|kharid|dalo|daalo|daal do|देख ले|देख लो|दिखाओ|dikhao",
        RegexOption.IGNORE_CASE,
    )

    /** "ऐप के अंदर कुछ करना" वाला आदेश? (आसान आदेश - ऐप खोलो / कॉल / लॉक - पहले की तरह फ़ोन पर ही चलते हैं) pure */
    fun inApp(goal: String): Boolean = IN_APP.containsMatchIn(goal)

    // ------------------------------------------------------------------ मतलब समझने वाली परत

    data class Intent(
        val app: String,
        val goal: String,
        val query: String,
        val steps: List<String>,
        val risky: List<String>,
        val ask: String,
        val alts: List<String> = emptyList(),
    )

    const val INTENT_SYSTEM = "You convert a Hindi/Hinglish/English phone command into JSON. Reply with ONLY one JSON object, no markdown."

    fun intentPrompt(goal: String): String =
        "COMMAND: \"$goal\"\n" +
            "Return {\"app\": the app's name in English as shown on the phone, or \"\", " +
            "\"goal\": short English goal, " +
            "\"query\": ONLY the item / app / person name to type in that app's search box, written the way that app's catalog usually lists it " +
            "(you decide: brand name, English or Hindi; add size/weight only if the user said it) - " +
            "never command words like open/search/add to cart/खोलो/सर्च करके/कार्ट में डालो, never the whole sentence, or \"\", " +
            "\"alts\": up to 2 other short search terms for the same thing if the first gives bad results (else []), " +
            "\"steps\": short list of app steps, " +
            "\"risky\": steps that pay, place/confirm an order, send money or a message, install/uninstall or delete (else []), " +
            "\"ask\": one short Hindi question ONLY if the command is truly ambiguous (two similar apps or products), else \"\"}."

    /** मॉडल का जवाब -> [Intent]; बिगड़ा / खाली = null (तब [localIntent]). pure */
    fun parseIntent(raw: String?): Intent? {
        val s = raw?.trim()?.removePrefix("```json")?.removePrefix("```")?.removeSuffix("```")?.trim().orEmpty()
        val a = s.indexOf('{'); val b = s.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        return try {
            val j = JSONObject(s.substring(a, b + 1))
            fun list(k: String) = j.optJSONArray(k)?.let { arr -> (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
            val query = cleanQuery(j.optString("query"))
            Intent(j.optString("app").trim(), j.optString("goal").trim(), query, list("steps").take(8), list("risky").take(6), j.optString("ask").trim(),
                list("alts").map { cleanQuery(it) }.filter { it.isNotBlank() && it != query }.distinct().take(2))
                .takeIf { it.goal.isNotBlank() || it.query.isNotBlank() || it.app.isNotBlank() }
        } catch (_: Exception) { null }
    }

    private val CMD_WORDS = listOf(
        "को सर्च करके", "सर्च करके", "सर्च करो", "सर्च कर", "खोजकर", "खोज कर", "खोजो", "ढूँढो", "ढूंढो", "कार्ट में डालो", "कार्ट में डाल दो",
        "कार्ट में जोड़ो", "कार्ट में ऐड करो", "कार्ट में", "ऐड करो", "जोड़ो", "डाल दो", "डालो", "इंस्टॉल करो", "इंस्टॉल कर दो", "इंस्टॉल",
        "ऑर्डर करो", "ऑर्डर कर दो", "मँगाओ", "मंगाओ", "मँगवाओ", "मंगवाओ", "खरीदो", "खोलो", "खोल के", "खोलकर", "और", "फिर", "पर", "में", "से",
        "मुझे", "चाहिए", "प्लीज़", "please", "search for", "search", "add to cart", "add it to cart", "open", "install", "order", "buy",
        "dk", "डीके",
        // 16 दिसंबर 2026 (मालिक: बोलकर दिया हुक्म): रोमन हिंग्लिश के आदेश-शब्द - "zomato kholo aur pizza search karo" में खोज-बॉक्स
        // में "kholo aur pizza karo" जाता था (सिर्फ़ "pizza" जाना चाहिए)
        "kholo", "khol do", "khol ke", "kholke", "kholkar", "open karo", "open kar do", "open kar ke", "search karo", "search kar do",
        "search karke", "search kar ke", "search kar", "karo", "kar do", "karke", "kar ke", "dhundo", "dhundho", "dhoondo", "dhundh do",
        "khojo", "cart me", "cart mein", "cart mai", "add karo", "add kar do", "add kar", "daal do", "dal do", "dalo", "daalo",
        "mangao", "mangwao", "mangvao", "order karo", "order kar do", "kharido", "aur", "phir", "fir", "then", "and then",
        "par", "pe", "pr", "me", "mein", "se", "mujhe", "muje", "chahiye", "chaiye", "plz", "pls", "zara", "jara", "bhai", "yaar",
        "पहला वाला खोलो", "पहला वाला", "पहले वाला", "पहली वाली", "जो सबसे सस्ता हो", "जो सबसे सस्ती हो", "सबसे सस्ता", "सबसे सस्ती",
        "उसे", "उसको", "वहाँ", "वहां", "दिखाओ", "दिखा दो", "देखो", "देख लो", "देख ले", "पे", "ऐप", "एप", "app", "भाई", "जरा", "ज़रा", "यार",
        // 1 जनवरी 2027 (मालिक: "Red Bull सर्च करके उसे भी कार्ड में ऐड कर दो"): "भी / कर दो / कार्ड में" बचे रहते थे = खोज-शब्द ख़राब,
        // DK "क्या खोजूँ?" पूछता / अटकता. फ़ोन "कार्ट" को अक्सर "कार्ड" लिखता है ([LocalRouter.isCartGoal] वाला नियम)
        "कार्ड में ऐड कर दो", "कार्ड में ऐड करो", "कार्ड में डाल दो", "कार्ड में डालो", "कार्ड में जोड़ दो", "कार्ड में", "कार में ऐड कर दो", "कार में ऐड करो", "कार में डाल दो", "कार में", "कार्ट में ऐड कर दो", "कार्ट में जोड़ दो",
        "में ऐड कर दो", "ऐड कर दो", "ऐड कर दीजिए", "ऐड कर", "जोड़ दो", "कर दो", "कर दीजिए", "करके", "कर के", "इसे", "इसको", "उसे भी", "भी", "bhi", "also",
        "card me", "card mein", "add it", "add",
        "चलाओ", "चला दो", "बजाओ", "बजा दो", "chalao", "chala do", "play karo", "कौन सी है", "कौन सा है", "अच्छी वाली", "अच्छा वाला", "ना",
    )

    /** 16 दिसंबर 2026: अधूरा खोज-शब्द ("स्विगी पर कुछ सर्च करो") = खोज-बॉक्स में "कुछ" नहीं, पहले पूछो "क्या खोजूँ?" */
    private val VAGUE = setOf("कुछ", "कुछ भी", "कोई", "कोई भी", "कोई चीज़", "कोई चीज", "चीज़", "चीज", "सामान", "kuch", "kuchh", "kuch bhi",
        "koi", "koi bhi", "something", "anything", "item", "product", "stuff", "things", "chiz", "cheez")

    /** खोज-शब्द में से आदेश-शब्द हटाओ (मॉडल ने गलती से डाल दिए हों). pure */
    fun cleanQuery(q: String): String {
        var t = " " + q.replace(Regex("[\"'“”,.!?।]"), " ").replace(Regex("\\s+"), " ").trim() + " "
        for (w in CMD_WORDS.sortedByDescending { it.length }) t = t.replace(Regex("(?i)\\s" + Regex.escape(w) + "(?=\\s)"), " ")
        return t.replace(Regex("\\s+"), " ").trim()
    }

    private val CMD_LEFT = Regex("(?i)सर्च|खोजो|खोलो|कार्ट|cart|जोड़ो|डालो|ऐड कर|add to|search|install|इंस्टॉल|ऑर्डर कर|order now|मँगाओ|मंगाओ|प्रोसेस|process|\\bkholo\\b|\\bkaro\\b|\\bdhund")

    /**
     * खोज-शब्द ठीक है? (खाली नहीं, आदेश-शब्द नहीं, पूरा वाक्य नहीं, बहुत लंबा नहीं) - ठीक न हो तो खोज-बॉक्स में कुछ नहीं लिखा जाता. pure
     */
    fun queryOk(q: String, goal: String): Boolean {
        val t = q.trim()
        if (t.length < 2 || t.length > 60 || t.split(Regex("\\s+")).size > 7 || CMD_LEFT.containsMatchIn(t)) return false
        if (t.lowercase() in VAGUE) return false
        val g = goal.trim()
        return !(g.length >= 12 && t.length >= g.length * 0.85)
    }

    /** स्क्रीन वाले AI ने खोज / लिखने में पूरा वाक्य या आदेश-शब्द डाले = सही खोज-शब्द से बदलो (null = कुछ नहीं बदलना). pure */
    fun fixTyped(text: String, goal: String, query: String): String? {
        if (query.isBlank() || text.isBlank() || text.trim().equals(query, true)) return null
        val bad = CMD_LEFT.containsMatchIn(text) || (goal.length >= 12 && text.trim().length >= goal.trim().length * 0.85)
        return if (bad) query else null
    }

    private val KNOWN_APPS = listOf(
        listOf("blinkit", "ब्लिंकिट", "ब्लिंकइट") to "Blinkit", listOf("zepto", "ज़ेप्टो", "जेप्टो") to "Zepto",
        listOf("instamart", "इंस्टामार्ट") to "Instamart", listOf("swiggy", "स्विगी") to "Swiggy", listOf("zomato", "ज़ोमैटो", "जोमैटो") to "Zomato",
        listOf("amazon", "अमेज़न", "अमेजन", "अमेज़ॉन") to "Amazon", listOf("flipkart", "फ्लिपकार्ट", "फ्लिपकाट") to "Flipkart",
        listOf("play store", "playstore", "प्ले स्टोर", "प्लेस्टोर") to "Play Store", listOf("whatsapp", "व्हाट्सएप", "व्हाट्सऐप", "वॉट्सऐप") to "WhatsApp",
        listOf("youtube", "यूट्यूब") to "YouTube", listOf("bigbasket", "बिगबास्केट") to "BigBasket", listOf("meesho", "मीशो") to "Meesho",
        listOf("myntra", "मिंत्रा") to "Myntra", listOf("dmart", "d mart", "डीमार्ट", "डी मार्ट") to "DMart", listOf("jiomart", "jio mart", "जियोमार्ट", "जियो मार्ट") to "JioMart", listOf("settings", "सेटिंग्स", "सेटिंग") to "Settings",
    )

    /** 16 दिसंबर 2026: जाने-पहचाने ऐप के सारे बोले जाने वाले नाम ([ShopQuery.leftover] इन्हें "छूटा शब्द" न गिने). pure */
    internal fun appWords(): List<String> = KNOWN_APPS.flatMap { it.first }

    /** बिना इंटरनेट / मॉडल न चले: ऐप का नाम + आदेश-शब्द हटाकर खोज-शब्द. pure */
    fun localIntent(goal: String): Intent {
        val low = goal.lowercase()
        val hit = KNOWN_APPS.firstOrNull { (ws, _) -> ws.any { low.contains(it) } }
        var rest = " $goal "
        hit?.first?.forEach { w -> rest = rest.replace(Regex("(?i)" + Regex.escape(w)), " ") }
        // 16 दिसंबर 2026: कई सामान ("आलू प्याज टमाटर कार्ट में डालो") = पहला खोजो, बाकी योजना में (एक-एक करके) - पहले सिर्फ़ एक बचता था
        val list = ShopQuery.shoppingList(cleanQuery(rest))
        if (list.size >= 2) return Intent(hit?.second.orEmpty(), goal.trim(), list.first(), list.map { "search \"$it\" and add it" }, emptyList(), "")
        val q = ShopQuery.english(rest)?.takeIf { Regex("[\\u0900-\\u097F]").containsMatchIn(rest) } ?: cleanQuery(rest)
        return Intent(hit?.second.orEmpty(), goal.trim(), q, emptyList(), emptyList(), "")
    }

    /**
     * 16 दिसंबर 2026: फ़ोन पर निकला खोज-शब्द हिंदी में है, दुकान / खाने वाले ऐप का है, और जानी-पहचानी एक चीज़ नहीं (पकवान / ब्रांड /
     * कई शब्द) = AI से ऐप के कैटलॉग वाला नाम लो ("पनीर बटर मसाला" -> "paneer butter masala"). AI न चले = यही हिंदी शब्द (कुछ नहीं खोता). pure
     */
    fun needsCatalogName(i: Intent): Boolean =
        i.query.isNotBlank() && i.steps.isEmpty() && Regex("[\\u0900-\\u097F]").containsMatchIn(i.query) && ShopQuery.shopApp(i.app) && ShopQuery.english(i.query) == null

    /** एजेंट के लिए छोटा नोट. pure */
    fun intentNote(i: Intent): String = buildString {
        append("\nINTENT:")
        if (i.app.isNotBlank()) append(" app=\"${i.app}\";")
        if (i.goal.isNotBlank()) append(" goal=\"${i.goal}\";")
        if (i.query.isNotBlank()) append(" SEARCH TERM=\"${i.query}\" (type ONLY this in the search box, never the user's whole sentence);")
        if (i.alts.isNotEmpty()) append(" if the results do not match, search again with: " + i.alts.joinToString(" / ") { "\"$it\"" } + ";")
        if (i.steps.isNotEmpty()) append(" plan=" + i.steps.joinToString(" > "))
        if (i.risky.isNotEmpty()) append("\nRISKY STEPS (do them ONLY if the user said so in his own words, else ask): " + i.risky.joinToString("; "))
    }

    // ------------------------------------------------------------------ एजेंट-लूप के नियम

    val LOOP_RULE = "\nAPP AGENT LOOP (any app, same way): return only ONE screen-changing action per reply " +
        "(typing + Enter together is fine); after it you will see the new screen - never act on a screen you have not seen. " +
        "Find targets by element id first, then by visible text, then by x,y. " +
        "Loading / spinner = use wait. A permission, ad, location, update or rating popup = handle it " +
        "(Skip / Not now / Close / X; for a permission the task needs choose 'While using the app' / 'Only this time') and continue the task. " +
        "Every reply: say in Hindi what you see and are doing (e.g. '<ऐप> खुल गया, अब <चीज़> खोज रही हूँ'); when results show, " +
        "say which product, its price, and what you added. " +
        "Set done=true ONLY when the screen shows proof (item in cart, Play Store shows Open/खोलें, the sent message in the chat) and put " +
        "that exact visible text in \"proof\". If stuck, say plainly what is missing ('यह बटन नहीं मिल रहा', 'ऐप ने लॉगिन माँगा'). " +
        "Never do more than the user asked. " +
        // 7 दिसंबर 2026 (मालिक: स्पीड, चरण 3d): एक जवाब में 2-4 कदम - जो नई स्क्रीन के id पर नहीं टिके
        "To save time you MAY put 1-3 more actions after it in the same reply when they need no element id from the new screen " +
        "(type with no id into the focused box, enter, scroll, back, wait) - e.g. click the search box, type the words, enter = one reply."

    /** 7 दिसंबर 2026 (स्पीड, चरण 3d): स्क्रीन बदलने के बाद भी उसी जवाब में चल सकने वाला कदम (नई स्क्रीन का id नहीं चाहिए). pure */
    fun chainSafe(a: JSONObject): Boolean = when (a.optString("type")) {
        "enter", "scroll", "back", "wait" -> true
        "type" -> !a.has("id") && a.optString("text").isNotEmpty()
        else -> false
    }
    const val CHAIN_MAX = 4

    const val PROOF_NOTE = "NOTE: you set done=true but the current screen does not show your proof text. Look at the screen again: " +
        "finish the task, or put the exact visible proof text in \"proof\", or tell the user honestly it is not done."

    private fun flat(s: String) = s.lowercase().replace(Regex("\\[\\d+]"), " ").replace(Regex("[^\\p{L}\\p{M}\\p{N}₹]+"), " ").trim()

    /** "हो गया" का सबूत सच में स्क्रीन पर है? (बहुत छोटा / खाली सबूत = नहीं) pure */
    fun proofOk(proof: String, screen: String): Boolean {
        val p = flat(proof)
        if (p.length < 3) return false
        return flat(screen).contains(p)
    }

    private val BUSY = Regex("loading|please wait|just a moment|लोड हो रहा|कृपया प्रतीक्षा|प्रतीक्षा करें|processing\\.\\.\\.", RegexOption.IGNORE_CASE)

    /** स्क्रीन अभी लोड हो रही है? (लोडिंग के शब्द, या लगभग खाली स्क्रीन पर सिर्फ़ घूमता चक्र; डाउनलोड वाली पट्टी नहीं) pure */
    fun busy(screen: String): Boolean = BUSY.containsMatchIn(screen) ||
        (screen.contains("ProgressBar") && screen.lines().count { it.isNotBlank() } <= 6)

    const val BUSY_MAX_WAITS = 8

    // ------------------------------------------------------------------ निजी जानकारी

    private val SECRET_WORD = Regex("\\botp\\b|one time password|verification code|cvv|card number|कार्ड नंबर|पासवर्ड|password|upi pin|ओटीपी|पिन नंबर|पिन डाल|एटीएम पिन", RegexOption.IGNORE_CASE)

    /** स्क्रीन पर पासवर्ड / OTP / कार्ड - screenshot मॉडल को नहीं. pure */
    fun privateScreen(screen: String, hasPasswordField: Boolean): Boolean = hasPasswordField || SECRET_WORD.containsMatchIn(screen) ||
        com.dk.assistant.agentic.Redact.privateShot(screen)   // 1 जनवरी 2027: आधार / PAN / खाता / DK का भरा OTP वाली स्क्रीन का चित्र भी नहीं

    /** मॉडल / log जाने वाले स्क्रीन-पाठ में OTP / कार्ड / CVV के अंक छिपाओ (बाकी पाठ वैसा ही). pure */
    fun mask(screen: String): String {
        var t = screen.replace(Regex("\\b(?:\\d[ -]?){12,19}\\b")) { "••••" }   // कार्ड नंबर
        t = t.lines().joinToString("\n") { l -> if (SECRET_WORD.containsMatchIn(l)) l.replace(Regex("\\b\\d{3,8}\\b"), "••••") else l }
        return com.dk.assistant.agentic.Redact.text(t)   // 1 जनवरी 2027 (मालिक): आधार / PAN / खाता / DK का भरा OTP भी
    }

    // ------------------------------------------------------------------ बातचीत का सिलसिला

    private val FOLLOW = Regex(
        "आगे बढ़ा|आगे करो|आगे प्रोसेस|प्रोसेस कर|वहीं से|continue|proceed|cod\\b|कैश ऑन|cash on|चेकआउट|checkout|अब ऑर्डर|ऑर्डर कर दो|हाँ कर दो|हां कर दो|पूरा करो",
        RegexOption.IGNORE_CASE,
    )

    /** "हाँ इसे आगे बढ़ाओ" / "COD कर दो" जैसा पिछले काम का अगला हिस्सा? pure */
    fun followUp(goal: String): Boolean = FOLLOW.containsMatchIn(goal)

    data class Memo(val goal: String, val pkg: String, val steps: String, val at: Long)

    const val MEMO_MS = 30 * 60 * 1000L

    /** पिछला काम (30 मिनट के अंदर) + यह बात उसी का हिस्सा = एजेंट को नोट. pure */
    fun memoNote(m: Memo?, goal: String, now: Long): String? {
        if (m == null || m.goal.isBlank() || now - m.at > MEMO_MS || !followUp(goal)) return null
        return "\nPREVIOUS TASK (continue it from the CURRENT screen, do not restart): goal=\"${m.goal}\"" +
            (if (m.pkg.isNotBlank()) "; app=${m.pkg}" else "") + (if (m.steps.isNotBlank()) "; done so far: ${m.steps.takeLast(500)}" else "")
    }

    /** सहेजने वाला लक्ष्य: अगला हिस्सा हो तो पुराना लक्ष्य + नई बात. pure */
    fun memoGoal(prev: Memo?, goal: String, now: Long): String =
        if (prev != null && memoNote(prev, goal, now) != null) "${prev.goal} → $goal".takeLast(300) else goal

    // ------------------------------------------------------------------ ऐप-संकेत सूची

    /** assets/app_hints.json = {"<package या नाम का हिस्सा>": "<छोटे संकेत>"}; जो ऐप सूची में नहीं = null (सामान्य लूप). pure */
    fun hintFor(json: String?, pkg: String): String? {
        if (json.isNullOrBlank() || pkg.isBlank()) return null
        return try {
            val j = JSONObject(json)
            val p = pkg.lowercase()
            j.keys().asSequence().filter { it.isNotBlank() && p.contains(it.lowercase()) }.maxByOrNull { it.length }?.let { j.optString(it) }
                ?.takeIf { it.isNotBlank() }
        } catch (_: Exception) { null }
    }
}
