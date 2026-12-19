package com.dk.assistant.callscreen

import org.json.JSONArray
import org.json.JSONObject

/**
 * 19 दिसंबर 2026 (मालिक: "डीके कॉलर आईडी / कॉल स्क्रीनिंग"): pure नियम (Android नहीं - JUnit में जाँचे जाते हैं).
 *
 *  - अनजान नंबर = 5 सेकंड के अंदर उठाओ ([UNKNOWN_PICK_MS])
 *  - सेव किया कॉन्टैक्ट = घंटी बजने दो; मालिक न उठाए तो घंटी कटने से 5-10 सेकंड पहले ([savedPickMs])
 *  - "डीके, कॉल उठाकर बात करो" = तुरंत ([isTalkCommand])
 *  - ग्रीटिंग में मालिक का नाम = Settings में लिखा यूज़र का नाम (तय नाम नहीं) - [ownerWho]
 *  - सुनी बात से फ़ैसला: डिलीवरी / अर्जेंट = मालिक से जोड़ो; सामान्य / स्पैम = व्यस्त, संदेश लो, कॉल ख़त्म
 *  - DK अपनी तरफ़ से कोई जानकारी नहीं देता (मालिक कहाँ है, कब फ़्री, पता, OTP - कुछ नहीं); सिर्फ़ तय वाक्य
 */
object CallScreenCore {
    /** अनजान नंबर: घंटी शुरू होने के इतनी देर बाद उठाओ (5 सेकंड के अंदर) */
    const val UNKNOWN_PICK_MS = 3_000L
    /** घंटी कितनी देर बजती है (कैरियर पर निर्भर - Settings में बदल सकते हैं) */
    const val DEFAULT_RING_SEC = 30
    val RING_SECS = listOf(20, 25, 30, 40, 45, 60)
    /** सेव कॉन्टैक्ट: घंटी कटने से इतने सेकंड पहले (5-10 के बीच) */
    const val BEFORE_END_SEC = 8
    /** उठने के बाद कॉल की आवाज़ जुड़ने का इंतज़ार */
    const val AFTER_PICK_MS = 900L
    /** कॉलर की एक बात सुनने की हद */
    const val LISTEN_MS = 12_000L
    /** संदेश सुनने की हद (लंबा भी हो सकता है) */
    const val MESSAGE_MS = 25_000L
    const val MAX_SAVED = 50

    enum class Kind(val hi: String) { DELIVERY("डिलीवरी"), URGENT("ज़रूरी"), NORMAL("सामान्य"), SPAM("स्पैम"), UNCLEAR("साफ़ नहीं") }

    /** कब उठाएँ (घंटी शुरू से ms) */
    fun pickDelayMs(saved: Boolean, ringSec: Int): Long = if (!saved) UNKNOWN_PICK_MS else savedPickMs(ringSec)

    fun savedPickMs(ringSec: Int): Long {
        val r = ringSec.coerceIn(15, 90)
        return (r - BEFORE_END_SEC).coerceAtLeast(5) * 1000L
    }

    // ------------------------------------------------------------ नाम (Settings वाला यूज़र का नाम)

    private val TAIL = Regex("(?i)\\s+(सर|साहब|साब|जी|sir|ji)\\s*$")
    private val HEAD = Regex("(?i)^\\s*(जी|श्री|mr\\.?|shri)\\s+")

    /** Settings का नाम -> साफ़ नाम ("जी धीरज" / "धीरज सर" -> "धीरज"); खाली = खाली */
    fun cleanName(userName: String): String {
        var n = userName.trim().trim(',', '.', '।')
        repeat(2) { n = HEAD.replace(n, "").trim(); n = TAIL.replace(n, "").trim() }
        return n.take(30)
    }

    /** "धीरज सर" - नाम न हो तो खाली */
    fun ownerWho(userName: String): String = cleanName(userName).let { if (it.isBlank()) "" else "$it सर" }

    fun greeting(userName: String): String = ownerWho(userName).let {
        if (it.isBlank()) "हैलो, मैं एक डिजिटल असिस्टेंट हूँ। कृपया बताएं मैं आपकी क्या मदद कर सकता हूँ?"
        else "हैलो, मैं $it का डिजिटल असिस्टेंट हूँ। कृपया बताएं मैं आपकी क्या मदद कर सकता हूँ?"
    }

    fun connectLine(userName: String): String = ownerWho(userName).let {
        if (it.isBlank()) "कृपया रुकिए, मैं आपको अभी कनेक्ट कर रहा हूँ।" else "कृपया रुकिए, मैं आपको $it से कनेक्ट कर रहा हूँ।"
    }

    fun busyLine(userName: String): String = ownerWho(userName).let {
        "${if (it.isBlank()) "वे" else it} अभी व्यस्त हैं। कृपया अपना संदेश बताइए, मैं उन तक पहुँचा दूँगा।"
    }

    fun thanksLine(userName: String): String = ownerWho(userName).let {
        "धन्यवाद। आपका संदेश ${if (it.isBlank()) "उन" else it} तक पहुँचा दूँगा। नमस्ते।"
    }

    fun noMessageLine(userName: String): String = ownerWho(userName).let {
        "ठीक है। मैं ${if (it.isBlank()) "उन्हें" else "$it को"} आपकी कॉल के बारे में बता दूँगा। नमस्ते।"
    }

    fun noVoiceLine(userName: String): String = ownerWho(userName).let {
        "माफ़ कीजिए, आपकी आवाज़ साफ़ नहीं आ रही। ${if (it.isBlank()) "वे" else it} अभी व्यस्त हैं, कृपया थोड़ी देर बाद कॉल करें या मैसेज भेजें। नमस्ते।"
    }

    const val REPEAT_LINE = "माफ़ कीजिए, आवाज़ साफ़ नहीं आई। कृपया एक बार फिर बताइए।"
    const val ASK_WHO_LINE = "कृपया अपना नाम और कॉल करने का काम बताइए।"
    /** OTP / PIN माँगा = कभी नहीं बताना */
    const val NO_SECRET_LINE = "माफ़ कीजिए, मैं कोई OTP, PIN या निजी जानकारी नहीं बता सकता।"

    // ------------------------------------------------------------ "डीके, कॉल उठाकर बात करो"

    private val TALK = listOf(
        "उठाकर बात", "उठा कर बात", "उठाके बात", "उठा के बात", "पिक करके बात", "पिक कर के बात", "रिसीव करके बात", "रिसीव कर के बात",
        "तुम बात करो", "तुम बात कर लो", "आप बात करो", "आप बात कर लो", "तुम ही बात", "तुम्ही बात", "खुद बात करो", "खुद बात कर लो",
        "तुम बात करके", "बात करके संदेश", "बात करके मैसेज", "स्क्रीन करो", "स्क्रीनिंग करो",
        "utha kar baat", "uthakar baat", "utha ke baat", "tum baat karo", "tum baat kar lo", "aap baat karo",
        "talk to them", "talk to the caller", "screen the call", "screen this call", "screen call", "take a message", "take message",
    )

    private val TALK_PREFIX = Regex("(उठाकर|उठा कर|उठाके|उठा के|पिक करके|पिक कर के|रिसीव करके|रिसीव कर के|utha kar|uthakar|utha ke)$")

    /** अधूरी बात "...कॉल उठाकर" - आगे "बात करो" आ सकता है, अभी "उठा लो" मत मानो */
    fun talkPrefix(partial: String): Boolean = TALK_PREFIX.containsMatchIn(partial.lowercase().replace(Regex("[,.!?।]"), " ").trim())

    fun isTalkCommand(heard: String): Boolean {
        val t = " " + heard.lowercase().replace(Regex("[,.!?।]"), " ").replace(Regex("\\s+"), " ").trim() + " "
        if (t.contains("मत बात") || t.contains("बात मत") || t.contains("don't talk") || t.contains("dont talk")) return false
        return TALK.any { t.contains(it) }
    }

    // ------------------------------------------------------------ कॉलर की बात से फ़ैसला

    private val DELIVERY = listOf(
        "delivery", "deliver", "डिलीवरी", "डिलिवरी", "डेलिवरी", "डिलेवरी", "पार्सल", "parcel", "courier", "कूरियर", "कुरियर", "कोरियर",
        "package", "पैकेज", "पैकेट", "order", "ऑर्डर", "आर्डर", "ऑडर",
        "amazon", "अमेज़न", "अमेजन", "flipkart", "फ्लिपकार्ट", "फ़्लिपकार्ट", "swiggy", "स्विगी", "zomato", "ज़ोमैटो", "जोमैटो", "ज़ोमाटो",
        "blinkit", "ब्लिंकिट", "zepto", "ज़ेप्टो", "जेप्टो", "instamart", "इंस्टामार्ट", "bigbasket", "बिगबास्केट", "meesho", "मीशो",
        "myntra", "मिंत्रा", "dunzo", "porter", "पोर्टर", "bluedart", "ब्लू डार्ट", "delhivery", "ekart", "ईकार्ट", "dtdc",
        "गेट पर", "गेट के बाहर", "घर के बाहर", "नीचे खड़ा", "नीचे हूँ", "बिल्डिंग के नीचे", "लोकेशन", "location", "address", "एड्रेस", "पता बताइए", "पता बताओ",
        "सामान लेकर", "सामान आया", "आपका सामान", "खाना लेकर", "food", "फ़ूड",
    )
    /** पक्का ज़रूरी - स्पैम वाले शब्द साथ हों तब भी */
    private val URGENT_STRONG = listOf(
        "emergency", "इमरजेंसी", "इमर्जेंसी", "hospital", "हॉस्पिटल", "अस्पताल", "accident", "एक्सीडेंट", "दुर्घटना",
        "ambulance", "एम्बुलेंस", "एंबुलेंस", "police", "पुलिस", "तबीयत", "बेहोश", "चोट", "ख़ून", "खून", "मौत", "गुज़र गए", "गुजर गए",
        "आग लग", "fire", "चोरी", "हादसा", "icu", "आईसीयू", "heart attack", "हार्ट अटैक",
    )
    /** कमज़ोर ज़रूरी - स्पैम वाले शब्द साथ हों तो स्पैम ("बहुत ज़रूरी ऑफ़र") */
    private val URGENT_SOFT = listOf("urgent", "अर्जेंट", "ज़रूरी", "जरूरी", "तुरंत", "फ़ौरन", "फौरन", "अभी बात", "जल्दी बात", "बहुत जरूरी", "बहुत ज़रूरी", "important", "इम्पोर्टेंट")
    private val SPAM = listOf(
        "loan", "लोन", "credit card", "क्रेडिट कार्ड", "insurance", "इंश्योरेंस", "इन्शुरन्स", "बीमा", "policy", "पॉलिसी",
        "offer", "ऑफ़र", "ऑफर", "kyc", "केवाईसी", "lottery", "लॉटरी", "इनाम", "prize", "जीत गए", "jeet gaye",
        "investment", "निवेश", "scheme", "स्कीम", "pre approved", "pre-approved", "प्री अप्रूव्ड", "trading", "ट्रेडिंग", "शेयर टिप", "stock tip",
        "cashback", "कैशबैक", "promotion", "प्रमोशन", "discount", "डिस्काउंट", "प्लॉट", "plot", "flat booking", "फ्लैट बुकिंग",
        "survey", "सर्वे", "subscription", "सब्सक्रिप्शन", "रिचार्ज ऑफर", "recharge offer", "टावर लगवा", "tower", "job offer", "work from home", "वर्क फ्रॉम होम",
        "बैंक से बोल", "bank se bol", "customer care", "कस्टमर केयर", "account block", "अकाउंट बंद", "अकाउंट ब्लॉक", "sim block", "सिम बंद",
    )
    private val SECRET = listOf("otp", "ओटीपी", "pin", "पिन", "password", "पासवर्ड", "cvv", "सीवीवी", "card number", "कार्ड नंबर", "पिन नंबर")

    private fun norm(t: String) = " " + t.lowercase().replace(Regex("[,.!?।]"), " ").replace(Regex("\\s+"), " ").trim() + " "
    private fun hasAny(t: String, w: List<String>) = w.any { t.contains(it) }

    /** कॉलर ने OTP / PIN / पासवर्ड जैसी चीज़ माँगी */
    fun asksSecret(text: String): Boolean = norm(text).let { t -> SECRET.any { s -> t.contains(" $s") || t.contains("$s ") } }

    fun classify(text: String): Kind {
        val t = norm(text)
        if (t.isBlank() || t.trim().length < 3) return Kind.UNCLEAR
        val spam = hasAny(t, SPAM)
        if (hasAny(t, URGENT_STRONG)) return Kind.URGENT
        // डिलीवरी वाले भी OTP माँगते हैं - वह मालिक खुद देंगे (DK नहीं बताता), इसलिए डिलीवरी = जोड़ो
        if (hasAny(t, DELIVERY) && !spam) return Kind.DELIVERY
        // OTP / PIN माँगना + डिलीवरी नहीं = धोखा जैसा -> स्पैम
        if (spam || asksSecret(t)) return Kind.SPAM
        if (hasAny(t, URGENT_SOFT)) return Kind.URGENT
        if (hasAny(t, DELIVERY)) return Kind.DELIVERY
        // कुछ शब्द बोले (नाम / काम) पर कोई निशान नहीं = सामान्य (संदेश लो)
        return if (t.trim().split(' ').size >= 2) Kind.NORMAL else Kind.UNCLEAR
    }

    /** सिर्फ़ डिलीवरी / अर्जेंट पर मालिक से जोड़ना */
    fun connects(k: Kind): Boolean = k == Kind.DELIVERY || k == Kind.URGENT

    // ------------------------------------------------------------ 20 दिसंबर 2026: "हाँ, बात कराओ" = मालिक से जोड़ो (ट्रांसफर)

    private val WANTS_OWNER = listOf(
        "बात कराओ", "बात करा दो", "बात करा दीजिए", "बात कराइए", "बात करवाओ", "बात करवा दो", "बात करवा दीजिए", "बात करवाइए",
        "बात करनी है", "बात करना है", "बात करना चाहता", "बात करना चाहती", "बात करना चाहूँगा", "बात करना चाहूंगा", "बात करना चाहूँगी",
        "बात करवा सकते", "बात करा सकते", "उनसे बात", "सर से बात", "साहब से बात", "जोड़ दो", "जोड़ दीजिए", "जोड़िए", "कनेक्ट कर",
        "connect", "transfer", "ट्रांसफर", "फोन दो", "फ़ोन दो", "फोन दीजिए", "फ़ोन दीजिए", "लाइन पर", "baat karao", "baat karwa", "baat karni hai",
    )

    /** कॉलर मालिक से ही बात करना चाहता है (स्पैम वाले शब्द हों तो नहीं - "सर से बात करनी है, लोन के बारे में") */
    fun wantsOwner(text: String): Boolean {
        val t = norm(text)
        if (!hasAny(t, WANTS_OWNER)) return false
        return classify(text) != Kind.SPAM
    }

    /** जोड़ते समय कॉलर को (हर कुछ सेकंड) */
    const val HOLD_LINE = "कृपया लाइन पर बने रहिए।"

    /** मालिक ने रिंग पर नहीं उठाया */
    fun ownerNoPickLine(userName: String): String = ownerWho(userName).let {
        "माफ़ कीजिए, ${if (it.isBlank()) "वे" else it} अभी फ़ोन नहीं उठा पा रहे। कृपया अपना संदेश बताइए, मैं उन तक पहुँचा दूँगा।"
    }

    // ------------------------------------------------------------ सहेजा संदेश (फ़ोन पर ही)

    data class Msg(
        val at: Long, val number: String, val name: String, val saved: Boolean, val kind: Kind,
        val said: String, val message: String, val connected: Boolean, val why: String,
    )

    fun clean(text: String): String = text.replace(Regex("\\s+"), " ").trim().take(400)

    fun encode(list: List<Msg>): String = JSONArray().apply {
        list.takeLast(MAX_SAVED).forEach { m ->
            put(JSONObject().put("at", m.at).put("num", m.number).put("name", m.name).put("saved", m.saved).put("kind", m.kind.name)
                .put("said", m.said).put("msg", m.message).put("conn", m.connected).put("why", m.why))
        }
    }.toString()

    fun decode(s: String?): List<Msg> {
        if (s.isNullOrBlank()) return emptyList()
        return try {
            val a = JSONArray(s)
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                Msg(o.optLong("at"), o.optString("num"), o.optString("name"), o.optBoolean("saved"),
                    Kind.values().firstOrNull { it.name == o.optString("kind") } ?: Kind.UNCLEAR,
                    o.optString("said"), o.optString("msg"), o.optBoolean("conn"), o.optString("why"))
            }
        } catch (_: Exception) { emptyList() }
    }

    fun add(list: List<Msg>, m: Msg): List<Msg> = (list + m).takeLast(MAX_SAVED)

    /** कॉल करने वाला: नाम, नहीं तो नंबर, नहीं तो "अनजान नंबर" */
    fun caller(name: String, number: String): String = name.ifBlank { number }.ifBlank { "अनजान नंबर" }

    /** मालिक के लिए एक लाइन (notification / Settings) - सिर्फ़ जो सुना, अपना अंदाज़ा नहीं */
    fun ownerNote(m: Msg): String {
        val who = caller(m.name, m.number)
        val what = when {
            m.connected -> "${m.kind.hi} कॉल - आपसे जोड़ा"
            m.message.isNotBlank() -> "संदेश: \"${m.message.take(160)}\""
            m.said.isNotBlank() -> "कहा: \"${m.said.take(160)}\" (संदेश नहीं छोड़ा)"
            else -> "कुछ सुनाई नहीं दिया"
        }
        val tag = if (m.kind == Kind.SPAM) " (शायद स्पैम)" else ""
        return "$who$tag - $what"
    }
}
