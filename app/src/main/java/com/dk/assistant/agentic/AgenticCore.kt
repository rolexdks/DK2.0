package com.dk.assistant.agentic

import org.json.JSONObject

/**
 * 31 दिसंबर 2026 (मालिक): "DK एजेंटिक मोड" - बड़े / बार-बार न होने वाले काम बिना रोक-टोक, बिना शब्दों की काट-छाँट.
 *
 *  - शुरू में बंद. बंद = DK ठीक पहले जैसा (सारी पुरानी सीमाएँ [NORMAL] वैसी ही).
 *  - चालू = बड़ी सीमाएँ [AGENTIC]: कदम, बातचीत की याद, जवाब की लंबाई, अटकने की गिनती.
 *  - DK को पता रहता है ([liveLine] / [PHONE_NOTE]): बड़ा काम दिखे या पुरानी सीमा पर रुके तो खुद कहे "एजेंटिक मोड ऑन कर दूँ?".
 *  - "एजेंटिक मोड ऑन / बंद करो" बोलते ही ([toggle]) - बिना दो बार पूछे.
 *  - OTP / ऑर्डर / भुगतान: मालिक की अनुमति ([Grants]) के बिना कभी नहीं. पहले से कह दिया ("OTP खुद भर लेना", "बिना पूछे सब कर देना")
 *    = बार-बार नहीं पूछता. PIN / पासवर्ड DK कभी नहीं लिखता (वह DK के पास होता ही नहीं).
 *  - हर कदम के बाद वही बोलता है जो सच में हुआ ([narrate]) - कदम fail हुआ = "हो गया" नहीं.
 *
 * Pure Kotlin (कोई Android import नहीं) -> JVM test [com.dk.assistant.agentic.AgenticCoreTest]. फ़ोन वाला हिस्सा: [AgenticMode].
 */
object AgenticCore {
    const val PREF_ON = "agentic_on"
    const val PREF_OTP = "agentic_allow_otp"
    const val PREF_ORDER = "agentic_allow_order"
    const val PREF_PAY = "agentic_allow_pay"
    /** 31 दिसंबर 2026 (मालिक): DK का टैप दिखाने वाला माउस-cursor - शुरू में बंद, साइज़ dp में ([TapCursor]) */
    /** 31 दिसंबर 2026: एजेंटिक मोड में फ़ोन के काम का AI - इन हिस्सों की keys बारी-बारी से (लाइव सबसे आख़िर) */
    val SPARE_SCOPES = listOf(com.dk.assistant.ApiScopes.CHAT, com.dk.assistant.ApiScopes.PC, com.dk.assistant.ApiScopes.CODER, com.dk.assistant.ApiScopes.LIVE)
    const val CURSOR_KEY = "agentic_cursor"
    const val CURSOR_SIZE_KEY = "agentic_cursor_size"
    const val CURSOR_SIZE_DEF = 28
    const val CURSOR_SIZE_MIN = 16
    const val CURSOR_SIZE_MAX = 64
    /** 1 जनवरी 2027: 4s -> 12s - AI के सोचने के बीच cursor गायब होकर बीच स्क्रीन से दोबारा न कूदे (काम खत्म = [TapCursor.done]) */
    const val CURSOR_HIDE_MS = 12_000L
    fun cursorSize(dp: Int): Int = dp.coerceIn(CURSOR_SIZE_MIN, CURSOR_SIZE_MAX)

    /** एक जगह सारी सीमाएँ - बंद मोड की संख्याएँ वही जो पहले कोड में थीं */
    data class Limits(
        /** फ़ोन वाले AI लूप के कदम ([com.dk.assistant.AgentRunner.MAX_STEPS]) */
        val maxSteps: Int,
        /** लगातार इतनी बार वही कदम fail = रुको */
        val stuckFails: Int,
        /** चैट में AI को जाने वाली हाल की बातें ([com.dk.assistant.BrainManager.CHAT_TURNS]) */
        val chatTurns: Int,
        /** फ़ोन के काम में AI को जाने वाली हाल की बातें ([com.dk.assistant.BrainManager.AGENT_TURNS]) */
        val agentTurns: Int,
        /** याद में रखी हर पुरानी बात की लंबाई (अक्षर) */
        val historyChars: Int,
        /** Gemini चैट जवाब की सीमा (token) */
        val chatOutTokens: Int,
        /** टूल एजेंट के कदम ([com.dk.assistant.tools.ToolPolicy.MAX_STEPS]) */
        val toolSteps: Int,
    )

    val NORMAL = Limits(maxSteps = 20, stuckFails = 5, chatTurns = 20, agentTurns = 6, historyChars = 1_500, chatOutTokens = 700, toolSteps = 15)

    /**
     * "कोई रोक-टोक नहीं": कदम इतने कि कोई असली काम इन पर न रुके. अंतहीन लूप (पैसा / key की सीमा खत्म) से बचने को एक बहुत बड़ी छत,
     * और "रोको" बोलते ही काम तुरंत बंद. बातचीत की याद = 40,000 अक्षर तक हर बात पूरी (मॉडल की अपनी context सीमा BrainManager सँभालता है).
     */
    val AGENTIC = Limits(maxSteps = 400, stuckFails = 6, chatTurns = 40, agentTurns = 30, historyChars = 40_000, chatOutTokens = 8_192, toolSteps = 200)

    fun limits(on: Boolean): Limits = if (on) AGENTIC else NORMAL

    // ------------------------------------------------------------------ बोलकर ऑन / ऑफ

    enum class Toggle { ON, OFF, STATUS }

    private val NAME = Regex("(एजेंटिक|एजेन्टिक|एजेंटीक|एजंटिक|agentic|agentik|एजेंटिक्स)", RegexOption.IGNORE_CASE)
    private val OFF_W = Regex("(बंद|ऑफ|off|band|हटा|रोक दो|disable)", RegexOption.IGNORE_CASE)
    private val ON_W = Regex("(ऑन|चालू|शुरू|on\\b|chalu|enable|लगा दो|कर दो)", RegexOption.IGNORE_CASE)
    private val ASK_W = Regex("(है क्या|है या नहीं|चालू है|ऑन है|बंद है|status|स्टेटस|क्या हाल)", RegexOption.IGNORE_CASE)

    /** "DK एजेंटिक मोड ऑन करो" -> ON, "...बंद करो" -> OFF, "...चालू है?" -> STATUS, बाकी null */
    fun toggle(text: String): Toggle? {
        val t = text.trim()
        if (!NAME.containsMatchIn(t)) return null
        return when {
            ASK_W.containsMatchIn(t) && !Regex("(करो|कर दो|कीजिए|करिए)").containsMatchIn(t) -> Toggle.STATUS
            OFF_W.containsMatchIn(t) -> Toggle.OFF
            ON_W.containsMatchIn(t) -> Toggle.ON
            else -> Toggle.STATUS
        }
    }

    fun toggleReply(t: Toggle, wasOn: Boolean): String = when (t) {
        Toggle.ON -> if (wasOn) "DK एजेंटिक मोड पहले से ऑन है।" else "ठीक है, DK एजेंटिक मोड ऑन कर दिया। अब बड़े काम बिना रोक-टोक पूरे करूँगा, हर कदम बोलकर बताऊँगा।"
        Toggle.OFF -> if (!wasOn) "DK एजेंटिक मोड पहले से बंद है।" else "ठीक है, DK एजेंटिक मोड बंद कर दिया। अब पहले जैसा काम करूँगा।"
        Toggle.STATUS -> if (wasOn) "DK एजेंटिक मोड अभी ऑन है।" else "DK एजेंटिक मोड अभी बंद है। बोलिए तो ऑन कर दूँ।"
    }

    // ------------------------------------------------------------------ बड़ा काम पहचानना (बंद मोड में DK खुद सुझाए)

    private val HEAVY = Regex(
        "(ऑर्डर|order|प्लेस|place|कार्ट|cart|कार्ड में|checkout|चेकआउट|कैश ऑन|cash on|cod\\b|बुक|book|टिकट|ticket|फॉर्म|form|" +
            "रजिस्टर|register|sign ?up|अकाउंट बना|लॉग ?इन|login|ब्राउज़र|browser|वेबसाइट|website|लिंक पर|link)",
        RegexOption.IGNORE_CASE
    )
    private val CHAIN = Regex("( और फिर | फिर | उसके बाद | then | and then |, )", RegexOption.IGNORE_CASE)

    /** यह काम बड़ा / कई कदम वाला है? (सिर्फ़ सुझाव के लिए - कुछ रोकता नहीं) */
    fun heavy(goal: String): Boolean {
        val g = " ${goal.trim()} "
        val words = g.trim().split(Regex("\\s+")).size
        val chain = CHAIN.findAll(g).count()
        return words > 60 || (HEAVY.containsMatchIn(g) && chain >= 1) || chain >= 3
    }

    const val SUGGEST_LINE = "यह बड़ा काम है। DK एजेंटिक मोड ऑन कर दूँ? उसमें यह बिना रोक-टोक पूरा करूँगा। हाँ या ना बोलिए।"
    const val LIMIT_LINE = "बहुत सारे कदम हो गए और काम अभी पूरा नहीं हुआ। DK एजेंटिक मोड ऑन कर दूँ? उसमें बिना रोक-टोक आगे पूरा करूँगा। हाँ या ना बोलिए।"
    const val LICENSE_LINE = "DK एजेंटिक मोड लाइसेंस (बेसिक या प्रीमियम) के साथ मिलता है। Settings → लाइसेंस की में की डालें।"

    // ------------------------------------------------------------------ मालिक की अनुमति (OTP / ऑर्डर / भुगतान)

    data class Grants(val otp: Boolean = false, val order: Boolean = false, val pay: Boolean = false) {
        fun or(o: Grants) = Grants(otp || o.otp, order || o.order, pay || o.pay)
        val any get() = otp || order || pay
    }

    private val ALL_SELF = Regex(
        "(बिना पूछे|बिना पूछ|मत पूछ(ना|ो)|पूछना मत|खुद से सब|खुद ही सब|सब कुछ खुद|सब खुद|अपने से सब|without asking|don'?t ask|no need to ask)",
        RegexOption.IGNORE_CASE
    )
    private val OTP_SELF = Regex("((ओटीपी|otp|कोड|code).{0,30}(खुद|अपने से|भर|डाल|fill|enter))|((खुद|अपने से).{0,20}(ओटीपी|otp))", RegexOption.IGNORE_CASE)
    private val ORDER_SELF = Regex(
        "((ऑर्डर|order|प्लेस|place|बुक|book|कैश ऑन डिलीवरी|cash on delivery|cod\\b).{0,25}(कर दो|कर देना|करो|कर दें|कर दीजिए|place|कर ही देना))|" +
            "(ऑर्डर (भी )?(कर|प्लेस))",
        RegexOption.IGNORE_CASE
    )
    private val PAY_SELF = Regex("((पेमेंट|payment|भुगतान|pay\\b).{0,25}(कर दो|कर देना|करो|खुद|अपने से))", RegexOption.IGNORE_CASE)
    private val DENY = Regex("(मत करना|मत करो|नहीं करना|पूछ कर|पूछकर|पहले पूछ|ask me first|don'?t (place|pay|order))", RegexOption.IGNORE_CASE)

    /**
     * मालिक के अपने शब्दों से इस काम की अनुमति. "सब कुछ खुद कर लेना, बिना पूछे" = तीनों. "COD कर देना" = ऑर्डर.
     * "पहले पूछ लेना / मत करना" वाली बात साथ हो तो कुछ नहीं (शक हो तो पूछना ही सुरक्षित).
     */
    fun grantsFromWords(text: String): Grants {
        val t = text.trim()
        if (t.isBlank() || DENY.containsMatchIn(t)) return Grants()
        if (ALL_SELF.containsMatchIn(t)) return Grants(otp = true, order = true, pay = true)
        return Grants(otp = OTP_SELF.containsMatchIn(t), order = ORDER_SELF.containsMatchIn(t), pay = PAY_SELF.containsMatchIn(t))
    }

    // ------------------------------------------------------------------ OTP (notification से, सिर्फ़ अनुमति हो तो)

    private val OTP_HINT = Regex("(otp|ओटीपी|one[ -]?time|verification|verify|code|कोड|पासकोड|passcode)", RegexOption.IGNORE_CASE)
    private val OTP_NUM = Regex("(?<![\\d₹.,])(\\d{4,8})(?![\\d.,])")

    /** notification के पाठ से OTP (4-8 अंक, "OTP / code" शब्द के साथ). दाम / फ़ोन नंबर जैसे अंक नहीं. नहीं मिला = null */
    fun otpFrom(text: String): String? {
        if (!OTP_HINT.containsMatchIn(text)) return null
        return OTP_NUM.find(text)?.groupValues?.get(1)
    }

    /** स्क्रीन OTP माँग रही है? (पासवर्ड वाली स्क्रीन नहीं - वह कभी नहीं भरते) */
    fun asksOtp(screen: String): Boolean =
        Regex("(enter (the )?otp|otp (भेजा|sent|डालें|दर्ज)|verification code|enter code|ओटीपी डालें|ओटीपी दर्ज|6[ -]digit|4[ -]digit)", RegexOption.IGNORE_CASE).containsMatchIn(screen)

    // ------------------------------------------------------------------ हर कदम पर सच्ची बात

    private val FAIL = Regex("^(ERROR|FAIL|STEP_FAILED|NOT FOUND|NO |नहीं हो|नहीं मिल)", RegexOption.IGNORE_CASE)

    fun failed(result: String): Boolean {
        val r = result.trim()
        return r.isEmpty() || FAIL.containsMatchIn(r) || r.contains("नहीं हो पाया") || r.contains("नहीं मिला")
    }

    private val CART_L = Regex("(add to cart|add to bag|कार्ट में|cart|\\badd\\b|ऐड)", RegexOption.IGNORE_CASE)
    private val GOCART_L = Regex("(go to cart|view cart|my cart|cart|बैग|bag|कार्ट)", RegexOption.IGNORE_CASE)
    private val COD_L = Regex("(cash on delivery|\\bcod\\b|कैश ऑन|pay on delivery)", RegexOption.IGNORE_CASE)
    private val ORDER_L = Regex("(place order|confirm order|ऑर्डर करें|ऑर्डर प्लेस|order now|checkout|proceed|आगे बढ़ें|continue)", RegexOption.IGNORE_CASE)
    private val SEARCH_L = Regex("(search|सर्च|खोज|find)", RegexOption.IGNORE_CASE)

    /** "ViewGroup (4)", "FrameLayout", "android.widget.ImageView" जैसे अंदरूनी नाम - बोलने लायक नहीं */
    internal val RAW_VIEW = Regex("\\b(?:[a-z]+\\.)*(?:ViewGroup|FrameLayout|LinearLayout|RelativeLayout|ConstraintLayout|ImageView|ImageButton|TextView|RecyclerView|ScrollView|LayoutView|CardView|ComposeView)\\b(?:\\s*\\(\\d+\\))?")

    private val WRAP = Regex("^(?:[A-Za-z]+\\.)*(?:View|Button|ImageButton|ImageView|TextView|ViewGroup|Layout|CheckBox|Switch)\\s*\\((.+)\\)$")

    /** 1 जनवरी 2027 (issue #780: "\"View (Send)\" दबाना बाकी है"): "View (Send)" -> "Send"; "ViewGroup (4)" -> "". pure */
    fun cleanLabel(label: String): String {
        val t = label.replace(Regex("\\{[^}]*\\}|@\\d+,\\d+|\\[\\d+\\]"), "").replace(Regex("\\s+"), " ").trim()
        val inner = WRAP.find(t)?.groupValues?.get(1)?.trim()
        val u = if (inner != null) (if (inner.all { it.isDigit() }) "" else inner) else t
        return u.replace(RAW_VIEW, "").replace(Regex("\\s+"), " ").trim()
    }

    /**
     * कदम चलने के बाद बोलने लायक एक छोटी, सच्ची लाइन. [result] fail = null (झूठा "कर दिया" नहीं - वह गलती AI को जाती है).
     * [label] = बटन / जगह का नाम (स्क्रीन से), [female] = "रही हूँ" / "रहा हूँ".
     */
    fun narrate(a: JSONObject, label: String, result: String, female: Boolean = false, secret: Boolean = false): String? {
        if (failed(result)) return null
        val ra = if (female) "रही" else "रहा"
        // 31 दिसंबर 2026: पासवर्ड वाले खाने में लिखा = लाइन में अक्षर नहीं (पट्टी / आवाज़ में पासवर्ड कभी नहीं)
        if (secret && a.optString("type") == "type") return "पासवर्ड भर $ra हूँ।"
        // 1 जनवरी 2027 (issue #778: "ViewGroup (4) पर टैप कर रही हूँ"): Android के खाने का अंदरूनी नाम मालिक को नहीं
        val l = cleanLabel(label).take(40)
        return when (a.optString("type")) {
            "open_app" -> "${a.optString("name", a.optString("app")).ifBlank { "ऐप" }} खोल $ra हूँ।"
            "open_url" -> "ब्राउज़र में वेबसाइट खोल $ra हूँ।"
            "web_search" -> "ब्राउज़र में \"${a.optString("query").take(40)}\" सर्च कर $ra हूँ।"
            "app_search", "shop_search" -> "\"${a.optString("query").take(40)}\" सर्च कर $ra हूँ।"
            "type" -> if (SEARCH_L.containsMatchIn(l) || a.optString("text").length <= 40) "\"${a.optString("text").take(40)}\" लिख $ra हूँ।" else "लिख $ra हूँ।"
            "enter" -> "सर्च / Enter दबा $ra हूँ।"
            "scroll", "swipe" -> "स्क्रीन नीचे देख $ra हूँ।"
            "back" -> "पीछे जा $ra हूँ।"
            "click", "tap", "click_text", "long_click" -> when {
                l.isBlank() -> "टैप कर $ra हूँ।"
                COD_L.containsMatchIn(l) -> "कैश ऑन डिलीवरी चुन $ra हूँ।"
                ORDER_L.containsMatchIn(l) -> "\"$l\" दबा $ra हूँ।"
                Regex("(add to cart|add to bag|कार्ट में (डालें|जोड़ें)|\\badd\\b|ऐड)", RegexOption.IGNORE_CASE).containsMatchIn(l) -> "कार्ट में ऐड कर $ra हूँ।"
                GOCART_L.containsMatchIn(l) -> "कार्ट खोल $ra हूँ।"
                SEARCH_L.containsMatchIn(l) -> "सर्च बार पर टैप कर $ra हूँ।"
                CART_L.containsMatchIn(l) -> "कार्ट वाला बटन दबा $ra हूँ।"
                else -> "\"$l\" पर टैप कर $ra हूँ।"
            }
            else -> null
        }
    }

    /**
     * 1 जनवरी 2027 (मालिक, वीडियो: "ऐप ओपन कर रहा हूँ ... हाँ, ऐप ओपन हो गया"): कदम के बाद उसका सच्चा नतीजा - सिर्फ़ तब जब
     * कदम सच में हुआ (नतीजा fail नहीं). बाकी कदमों का "हो गया" नहीं (स्क्रीन पर पक्का न हो तो नहीं बोलना). pure
     */
    /**
     * 1 जनवरी 2027 (मालिक: "पहले काम करे, फिर बोले - ऐप खुला तब बोले, सर्च बार में टैप हुआ तब बोले, ऐड टू कार्ट दबा दिया उसके बाद बोले"):
     * कदम चलने के बाद (नतीजा fail नहीं) बोलने वाली लाइन - बीता हुआ काम. "... कर रहा हूँ" अब सिर्फ़ पट्टी / कर्सर में लिखा जाता है.
     * ADD = "दबा दिया, जाँच रहा हूँ" - कार्ट में जुड़ा तभी कहा जाता है जब स्क्रीन पर दो बार दिखे. pure
     */
    fun past(a: JSONObject, label: String, result: String, female: Boolean = false, secret: Boolean = false): String? {
        if (failed(result)) return null
        after(a, result)?.let { return it }
        val ra = if (female) "रही" else "रहा"
        if (secret && a.optString("type") == "type") return "पासवर्ड भर दिया।"
        val l = cleanLabel(label).take(40)
        return when (a.optString("type")) {
            "web_search" -> "ब्राउज़र में \"${a.optString("query").take(40)}\" सर्च कर दिया।"
            "type" -> if (SEARCH_L.containsMatchIn(l) || a.optString("text").length <= 40) "\"${a.optString("text").take(40)}\" लिख दिया।" else "लिख दिया।"
            "enter" -> "सर्च / Enter दबा दिया।"
            "back" -> "पीछे आ गया।"
            "click", "tap", "click_text", "long_click" -> when {
                l.isBlank() -> "टैप कर दिया।"
                COD_L.containsMatchIn(l) -> "कैश ऑन डिलीवरी चुन लिया।"
                ORDER_L.containsMatchIn(l) -> "\"$l\" दबा दिया।"
                Regex("(add to cart|add to bag|कार्ट में (डालें|जोड़ें)|\\badd\\b|ऐड)", RegexOption.IGNORE_CASE).containsMatchIn(l) -> "ADD दबा दिया, अब स्क्रीन पर जाँच $ra हूँ।"
                GOCART_L.containsMatchIn(l) -> "कार्ट खुल गया।"
                SEARCH_L.containsMatchIn(l) -> "सर्च बार पर टैप कर दिया।"
                else -> "\"$l\" पर टैप कर दिया।"
            }
            else -> null
        }
    }

    /**
     * 1 जनवरी 2027 (मालिक: "जो भी काम करे - सर्च, वेबसाइट, क्लिक - उसके बाद दोबारा जाँचे कि हुआ या नहीं, तभी हाँ बोले"): कदम के बाद
     * स्क्रीन उसका असर दिखा रही है? लिखा = वह शब्द स्क्रीन पर; टैप / खोलना / सर्च / Enter / पीछे = स्क्रीन बदली. बाकी कदम = true. pure
     */
    fun verified(a: JSONObject, before: String, after: String, secret: Boolean = false): Boolean {
        val b = before.replace(Regex("\\s+"), " ").trim(); val n = after.replace(Regex("\\s+"), " ").trim()
        return when (a.optString("type")) {
            "type" -> if (secret) n != b else a.optString("text").trim().lowercase().take(20).let { it.isEmpty() || n.lowercase().contains(it) }
            "open_app", "open_url", "web_search", "app_search", "shop_search", "click", "tap", "click_text", "long_click", "enter", "back" -> n.isNotEmpty() && n != b
            else -> true
        }
    }

    /** जाँच में असर नहीं दिखा = AI को सच (pure) */
    fun unverifiedNote(a: JSONObject): String =
        "NOTE: checked the screen twice after ${a.optString("type")} - its effect did NOT show (screen did not change / text not there). " +
            "It may not have worked: look at the screen and do it again in a different way before going on " +
            "(up to 5 tries, each time changed: other button / id, direct tap, scroll, back and search again). Never give up after one miss, never say done before the screen shows it.\n"

    fun after(a: JSONObject, result: String): String? {
        if (failed(result)) return null
        return when (a.optString("type")) {
            "open_app" -> "${a.optString("name", a.optString("app")).ifBlank { "ऐप" }} खुल गया।"
            "open_url" -> "वेबसाइट खुल गई।"
            "app_search", "shop_search" -> "सर्च के नतीजे आ गए।"
            else -> null
        }
    }

    // ------------------------------------------------------------------ ऐप नहीं = ब्राउज़र में उसी की वेबसाइट

    /** ऐप फ़ोन में न हो तो ब्राउज़र में उसकी असली वेबसाइट (मालिक: "पिज़्ज़ा - ऐप नहीं तो ब्राउज़र में Domino's") */
    val SITES: Map<String, String> = linkedMapOf(
        "domino" to "https://pizzaonline.dominos.co.in/",
        "डोमिनोज" to "https://pizzaonline.dominos.co.in/",
        "pizza hut" to "https://www.pizzahut.co.in/",
        "पिज़्ज़ा हट" to "https://www.pizzahut.co.in/",
        "pizza" to "https://pizzaonline.dominos.co.in/",
        "पिज़्ज़ा" to "https://pizzaonline.dominos.co.in/",
        "पिज्जा" to "https://pizzaonline.dominos.co.in/",
        "blinkit" to "https://blinkit.com/",
        "ब्लिंकिट" to "https://blinkit.com/",
        "zepto" to "https://www.zeptonow.com/",
        "ज़ेप्टो" to "https://www.zeptonow.com/",
        "जेप्टो" to "https://www.zeptonow.com/",
        "swiggy" to "https://www.swiggy.com/",
        "स्विगी" to "https://www.swiggy.com/",
        "zomato" to "https://www.zomato.com/",
        "ज़ोमैटो" to "https://www.zomato.com/",
        "amazon" to "https://www.amazon.in/",
        "अमेज़न" to "https://www.amazon.in/",
        "flipkart" to "https://www.flipkart.com/",
        "फ्लिपकार्ट" to "https://www.flipkart.com/",
        "bigbasket" to "https://www.bigbasket.com/",
        "meesho" to "https://www.meesho.com/",
        "मीशो" to "https://www.meesho.com/",
    )

    /** काम में जिस ऐप / चीज़ का नाम है, उसकी वेबसाइट (पहला मेल). नहीं = null */
    fun siteFor(goal: String): String? {
        val g = goal.lowercase()
        return SITES.entries.firstOrNull { g.contains(it.key.lowercase()) }?.value
    }

    // ------------------------------------------------------------------ AI को नियम

    /**
     * 1 जनवरी 2027 (मालिक: "Chrome में Google पे जाओ, ST Pro ऐप सर्च करो, डाउनलोड करो, Google से लॉगिन करो - तो बोला मेरे पास कोई
     * कमांड नहीं है, मुझे नहीं आता"): जड़ - Live के SAFETY नियम में "never ... install or open links" लिखा था (वह सिर्फ़ स्क्रीन / मैसेज
     * वाले बाहरी लिखे के लिए था), Live उसे मालिक की अपनी बात पर भी लगा लेता था और phone_task बुलाए बिना मना कर देता था.
     * यह लाइन हर Live prompt में: मालिक खुद कहे = ये सब phone_task से होते हैं, "नहीं आता / कमांड नहीं" कभी नहीं.
     */
    const val CAN_DO = "\n- OWNER ASKS = YOU CAN: Chrome, any link, Google search, download, install, login (Google / phone OTP / email), forms, type in any box - " +
        "call phone_task with his words at once; never say 'कमांड नहीं' / 'मुझे नहीं आता'." + IdDocs.LIVE

    /** 1 जनवरी 2027 (मालिक: "जब तक काम न हो, तब तक करे - 5 बार, और हर बार बदल के"): कार्ट में न जुड़े तो कितनी बार */
    const val CART_TRIES = 5

    /** कार्ट की इस कोशिश से पहले ऐप बंद करके नए सिरे से खोलो (पहले दो बार उसी स्क्रीन पर, तीसरी बार शुरू से). pure */
    const val RESTART_TRY = 3
    fun restartTry(n: Int): Boolean = n == RESTART_TRY

    /** कार्ट की पुष्टि नहीं - कोशिश [n] (1..5) का नया तरीका; हर बार अलग, वही कदम दोबारा नहीं. pure */
    fun cartWay(n: Int, want: String): String {
        val head = "NOTE: try $n of $CART_TRIES - \"$want\" is NOT in the cart yet (no 'added' message, no − 1 + on its card, cart count did not grow). The task is NOT done. " +
            "Do NOT repeat the way you already tried; this time: "
        val way = when (n) {
            1 -> "close any popup, then on the search RESULTS find the card whose name matches \"$want\" and tap the 'ADD' / '+' button INSIDE that card (not a suggestion or another product)."
            2 -> "tap the matching product's picture or name to open its page, find 'Add to cart' / 'ADD' there (scroll down if needed) and tap it."
            // 2 जनवरी 2027 (मालिक: "दो बार में न हो तो तीसरी बार ऐप बंद करो, फिर से सर्च, फिर से प्रोडक्ट लाओ, फिर ऐड"): ऐप DK ने ख़ुद
            // बंद करके नए सिरे से खोला ([restartTry]) - अब शुरू से
            3 -> "the app was CLOSED and OPENED FRESH by the phone (home screen of the app now). Start again from the beginning: tap the app's search box, " +
                "type only \"$want\" (no price / size words), press enter, wait for the results to load, find the card whose name matches, then tap its ADD."
            4 -> "scroll the results down and up to find another card of \"$want\" (another size / pack) and tap its ADD; if a size / option sheet opens, pick one and tap 'Add item' / 'Confirm'."
            else -> "use look to see the screen image, find the ADD / Add to cart button of \"$want\" by its position and tap it; if the app keeps failing, open the cart page and check if the item is already there."
        }
        return head + way + " Then check the screen.\n"
    }

    /** एक ही कदम लगातार नाकाम ([fails] बार) = AI को साफ़ कहो: दूसरा तरीका (2 से पहले null). pure */
    fun otherWay(fails: Int): String? = if (fails < 2) null else
        "NOTE: the same kind of step failed $fails times in a row. Do NOT repeat it - change the way: a different button or the text label (click_text), " +
            "scroll to find it, close a popup first, go back and search again, use look to see the screen image, or use the app's website in the browser.\n"

    /** फ़ोन वाले AI लूप में हर बार (मोड चालू हो तभी) */
    fun phoneNote(g: Grants): String = buildString {
        append("\nDK AGENTIC MODE IS ON (owner's rule): finish the WHOLE task, however many steps it takes - there is no step limit. ")
        append("Work like a careful human: 1) open the app (if the app is not installed, open its official website in the browser with open_url and do the same work there); ")
        append("2) tap the search bar; 3) type only the item name; 4) press enter / search; 5) READ the results and pick the one that matches the request (name, size like Regular/Medium, quantity, price); ")
        append("6) find the exact 'Add' / 'Add to cart' button of THAT result and tap it; 7) when asked, find and tap the cart button, then Proceed / Checkout; ")
        append("8) choose the payment option the owner said (e.g. Cash on Delivery) by finding it on screen. In a browser: tap the link of the right result and keep working inside that website the same way. ")
        append("One step at a time, look at the new screen after every step, never assume a tap worked. If a popup / login / location prompt appears, handle it and continue. ")
        append("If one way fails, try another (scroll, a different button, the browser), never repeat the same failing step. ")
        append("Say in 'say' only what you are doing in THIS step, in short Hindi (e.g. 'ऐप खोल रहा हूँ', 'डाइट कोक सर्च कर रहा हूँ', 'कार्ट में ऐड कर रहा हूँ'); never claim a result before the screen shows it. ")
        // 1 जनवरी 2027 (मालिक, "भविष्य" वाला वीडियो): कई काम एक साथ, ऐप install + login, पॉपअप - सब बिना रुके
        append("SEVERAL TASKS IN ONE REQUEST (e.g. 'biryani और gulab jamun डालो, फिर घर का पता चुनो, फिर Proceed to pay'): do EVERY part in the owner's order; after each part check the screen, then start the next one. Never stop after the first part. ")
        append("APP NOT INSTALLED but the owner said to install it / use the app: open the Play Store (open_app 'Play Store'), search the app, tap Install, wait until 'Open' shows, tap Open and continue the same task inside the app. Otherwise use its website. ")
        append("LOGIN: 'Continue with Google' / Google account chooser = pick the phone's Google account (the one the owner said, else the first). Login with mobile number = if Google's 'Choose a phone number' sheet appears tap the phone's own number shown there, else type the number the owner said; then tap Continue / Get OTP. ")
        append("Google's sheet 'Allow <app> to read the message below and enter the code' = tap Allow when OTP filling is allowed, otherwise ask the owner. Never type a password the owner did not say. ")
        append("POPUPS: coupon / offer / 'YAY' / rating / 'not now' popups = close or accept and continue. 'Replace cart item?' = Yes only when the owner asked for items from this new shop. Location / address sheet = pick the address the owner said (else 'Home'). ")
        append("NO CHIT-CHAT: 'say' is one short Hindi line about THIS step only (it is shown in the cursor bubble and spoken), e.g. 'Swiggy खोल रहा हूँ', 'Allow कर रहा हूँ', 'घर का पता चुन रहा हूँ'. No greetings, no 'और कुछ?', no questions unless you are truly blocked. ")
        append("Set done=true only when the screen proves the whole task is finished; then 'say' one short summary of what is done (items, total, what is left for the owner, like payment).")
        append(if (g.otp) " The owner ALLOWED filling OTPs himself: when an OTP box appears use {\"type\":\"fill_otp\"} (the phone reads it from the SMS notification)." else " OTP boxes: ask the owner (type ask) - do not guess codes.")
        append(if (g.order) " The owner ALLOWED placing the order / booking without asking again." else " Before Place order / Book / Confirm, the phone asks the owner once.")
        // 1 जनवरी 2027 (मालिक): पैसे की पक्की रोक - "भुगतान की अनुमति" हो तब भी Pay कभी नहीं ([MoneyLock] कोड में भी रोकता है)
        append(" Payment: never tap Pay - hand over to the owner (hard money lock, even if allowed in settings). NEVER type a UPI PIN or card details; never send money. Cash on Delivery may be chosen if the owner said it.")
    }

    /**
     * 1 जनवरी 2027 (मालिक: "एजेंटिक मोड में DK ज़्यादा बातचीत न करे, सिर्फ़ दिया हुआ काम"): जड़ - Live prompt में सबसे आख़िर
     * [com.dk.assistant.TaskFirst] / LivePromptLite / NameRule का "हो गया सर + और कुछ करना है सर?" नियम था (आख़िरी नियम जीतता है),
     * और डिफ़ॉल्ट छोटे (LiveDiet) prompt में एजेंटिक मोड की कोई लाइन ही नहीं थी. यह लाइन हर Live prompt के अंत के पास - ऊपर वालों को काटती है.
     */
    const val TAIL_ON = "\n\nDK AGENTIC MODE IS ON (this overrides every rule above that says to ask 'और कुछ करना है सर?'): talk ONLY about the work the owner gave - " +
        "no small talk, jokes or stories. Never ask 'और कुछ?' / 'कुछ और करवाना है?' / 'मैं कर दूँ?' during or after a task, and never tell the owner to tap or do a step himself. " +
        CAN_DO + " " +
        "Pass his whole request (every task in it, word for word) to phone_task at once - also when he adds one more thing ('X भी ऐड करो') while a task runs. " +
        "Any 'search / खोजो / सर्च करो' while a shop or food app is named or already open (Blinkit, Zepto, Swiggy, Amazon, Flipkart ...) means search INSIDE that app: " +
        "use phone_task, never web_search or shop_search for it. " +
        "When phone_task starts say only 'ठीक है।'. After that say ONLY the exact words of each PHONE WORK UPDATE and the final result note - " +
        "never make up, guess or announce a step yourself, and never say anything is opened, searched, added to cart or done unless that note says so. Keep listening for his next words."

    /** बोलने लायक छोटी लाइन: emoji / निशान हटे, ज़्यादा से ज़्यादा 120 अक्षर. pure */
    fun spokenLine(line: String): String {
        val t = line.replace(Regex("[\\p{So}\\p{Cn}✓✔✅⚠•→]"), " ").replace(Regex("\\s+"), " ").trim()
        return if (t.length <= 120) t else t.take(120).substringBeforeLast(' ').trimEnd(',', ' ') + "।"
    }

    private val MORE = Regex("(?i)(?:^|\\s)(?:भी|bhi|also|too|साथ में|और भी|एक और|another)(?=\\s|$)")

    /**
     * 1 जनवरी 2027 (मालिक: "डाइट कोक ऐड कर दिया, उसी टाइम बोला Red Bull सर्च करके उसे भी कार्ट में ऐड कर दो - नहीं कर पा रहा"):
     * पहले वाला काम चलते हुए "X भी ..." = पिछला काम बीच में काटना नहीं, उसके पूरा होने के बाद यह. pure
     */
    fun addsMore(req: String): Boolean = MORE.containsMatchIn(" $req ")

    /** उसी दुकान-ऐप में दूसरा सामान (ऐप का नाम नहीं बोला): एजेंट के लिए नोट. pure */
    fun sameAppNote(pkg: String): String =
        "\nSAME APP, ANOTHER ITEM (owner is adding one more thing in the app already open: $pkg): the earlier items already in the cart STAY - never remove them. " +
            "Do not open another app and do not go home. Tap this app's search box at the top (clear any old text first), type ONLY the new item's name, " +
            "then tap ADD on the right product and check the cart count went up."

    const val LITE_ON = "\n- DK AGENTIC MODE ON: big tasks via phone_task (owner's full words), no step limit. Talk only about the work; say only real steps."

    /** DK Live / चैट को पता रहे कि मोड है, क्या हालत है, कब सुझाना है */
    fun liveLine(on: Boolean, g: Grants): String =
        if (on) "\nDK AGENTIC MODE: ON. Big phone / browser / shopping / form tasks run without step or length limits through phone_task (pass the owner's full request word for word, " +
            "including any permission he gave like 'OTP खुद भर लेना' or 'ऑर्डर भी कर देना'). Long answers are allowed when the owner asks for detail. " +
            "Saved permissions - OTP: ${if (g.otp) "allowed" else "ask"}, place order: ${if (g.order) "allowed" else "ask"}, pay button: ${if (g.pay) "allowed" else "ask"}. " +
            "UPI / ATM PIN is never typed by DK. A website / app login password is typed only when the owner himself said it for that login (pass his words to phone_task) - never repeat it aloud. To turn it off the owner says 'एजेंटिक मोड बंद करो' (pass that to phone_task). " +
            "While this mode is ON: talk ONLY about the work (no jokes, no small talk, no extra questions, no stories) unless the owner himself starts " +
            "a normal chat. While a task runs never add 'और कुछ?' / 'कुछ और करवाना है?' / 'मैं कर दूँ?' and never tell the owner to tap or do a step himself - " +
            "pass it to phone_task and let the phone do it. Several tasks in one sentence = pass ALL of them in ONE phone_task, word for word (they run one after another). " +
            "After the work: one short result line, then stay quiet and listen. Say only what really happened - [PHONE WORK UPDATE] notes are the real steps; say each in a few words in your own voice. " +
            "Never say a website / app / cart / form / booking is done until phone_task or a later note says DONE / FINISHED. " +
            "When a website opens, tell the owner what the page shows and ask what to do next."
        else "\nDK AGENTIC MODE: OFF (normal limits). If the owner asks for a big multi-step task (order food, shopping with cart + checkout, booking, filling a form, long work in a browser) " +
            "you may suggest once: 'यह बड़ा काम है, DK एजेंटिक मोड ऑन कर दूँ?'. When he says to turn it on ('एजेंटिक मोड ऑन करो'), pass exactly that to phone_task - the phone turns it on at once."

    // ------------------------------------------------------------------ 1 जनवरी 2027: ऐप के अंदर सर्च, पॉपअप हटाना

    private val COMPARE = Regex("(?i)compare|कंपेयर|तुलना|review|रिव्यू|सबसे सस्ता|कहाँ सस्ता|किस पर सस्ता|price|दाम")
    private val APP_WORDS = Regex("(?i)ऐप|app")

    /**
     * मालिक: "ब्लिंकिट में दूसरा प्रोडक्ट सर्च करो तो वह वेबसाइट पर सर्च करके यहाँ बता देता है, ऐप के अंदर सर्च नहीं करता".
     * एजेंटिक मोड में Gemini ने web_search / shop_search चुना, पर बात किसी दुकान-ऐप की है (नाम लिया या वही ऐप सामने खुला) =
     * फ़ोन पर उसी ऐप में असली काम (phone_task) की request. null = रोको मत. [fgApp] = सामने खुले दुकान-ऐप का नाम (या null). pure
     */
    fun inAppSearch(tool: String, user: String, query: String, fgApp: String?): String? {
        if (tool != "web_search" && tool != "shop_search") return null
        val u = user.trim()
        val q = query.trim()
        if (COMPARE.containsMatchIn(u) || COMPARE.containsMatchIn(q)) return null
        val named = com.dk.assistant.agent.shop.ShopCore.namedApp(u)?.name ?: com.dk.assistant.agent.shop.ShopCore.namedApp(q)?.name
        val app = named ?: fgApp?.takeIf { it.isNotBlank() } ?: return null
        val what = u.ifBlank { q }
        if (what.isBlank()) return null
        return if (com.dk.assistant.agent.shop.ShopCore.namedApp(what) != null || APP_WORDS.containsMatchIn(what)) what
        else "$app ऐप में $what"
    }

    /** दुकान-ऐप का नाम उसके package से (null = दुकान-ऐप नहीं). pure */
    fun shopAppName(pkg: String): String? =
        if (pkg.isBlank()) null else com.dk.assistant.agent.shop.ShopCore.APPS.firstOrNull { a -> a.pkgs.any { it == pkg } }?.name

    /** बीच में आया पॉपअप / विज्ञापन हटाने वाले सुरक्षित बटन (कभी "Allow" / "Buy" / "Order" नहीं) */
    const val POPUP_LINE = "पॉपअप हटा रहा हूँ।"
    // "close" / "✕" / "cancel" जानबूझकर नहीं - वे प्रोडक्ट वाली खिड़की या "हटाएँ?" वाला सवाल भी बंद कर देते
    val POPUP_CLOSE = listOf("not now", "no thanks", "no, thanks", "maybe later", "later", "dismiss", "got it", "ok, got it",
        "skip ad", "अभी नहीं", "बाद में", "बाद में करें", "नहीं, धन्यवाद")
    /** एक काम में ज़्यादा से ज़्यादा इतने पॉपअप हटाए */
    const val POPUP_MAX = 5

    /**
     * मालिक: "कोई पॉपअप / ऐड आ रहा है तो वह उसे पहले हटाए". [labels] = स्क्रीन पर दबाए जा सकने वाले बटनों के नाम (उसी क्रम में).
     * लौटाता है हटाने वाले बटन का index, या -1. सिर्फ़ पूरा-मेल (छोटे शब्द किसी बड़े बटन के अंदर नहीं पकड़ते). pure
     */
    fun popupClose(labels: List<String>): Int {
        val clean = labels.map { it.trim().lowercase().trimEnd('.', '!') }
        for (want in POPUP_CLOSE) {
            val i = clean.indexOf(want)
            if (i >= 0) return i
        }
        return -1
    }
}
