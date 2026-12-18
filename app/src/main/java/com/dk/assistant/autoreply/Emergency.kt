package com.dk.assistant.autoreply

/**
 * 18 दिसंबर 2026 (मालिक): ऑटो रिप्लाई में इमरजेंसी. "मैं हॉस्पिटल में हूँ, पैसे की बहुत ज़रूरत है, बहुत अर्जेंट है" जैसी बात पर
 * DK मालिक बनकर बात करता न रहे (सामने वाले को लगे मदद मिल रही है, पर मिले नहीं) - बल्कि उसी भाषा/लिपि में माफ़ी माँगकर
 * साफ़ बताए: "मैं DK हूँ, <मालिक> का असिस्टेंट; उनकी तरफ़ से आपसे बात कर रहा था; वे अभी नहीं हैं; उन्हें एक बार कॉल कर लीजिए".
 * आम / मज़ाक / प्यार वाली बातें = यह नहीं, आम तरह बात.
 *
 * पहचान दो तरह से: (1) [detect] - शब्द (कई भाषाएँ), AI के बिना तुरंत; (2) AI का जवाब [MARK] ([SmartReply.UNDERSTAND] में नियम).
 * Android import नहीं -> JVM test.
 */
object Emergency {
    /** AI इमरजेंसी समझे तो REPLY में यही लिखे */
    const val MARK = "EMERGENCY"

    /** एक बातचीत में इमरजेंसी वाला जवाब दोबारा इतनी देर बाद ही (बार-बार वही माफ़ी नहीं) */
    const val GAP_MS = 10 * 60_000L

    private fun rx(vararg w: String) = Regex(w.joinToString("|"), RegexOption.IGNORE_CASE)

    /** अकेले ही काफ़ी: अस्पताल, हादसा, खून, मौत, पुलिस, बचाओ... (हिंदी/Roman/English/मराठी/उर्दू/बांग्ला/पंजाबी/गुजराती/दक्षिण) */
    private val STRONG = rx(
        "hospital", "haspatal", "aspatal", "\\badmit(ted)?\\b", "\\bicu\\b", "ambulance", "accident", "acident", "emergency", "emergancy", "imergency",
        "injur(ed|y)", "bleeding", "blood (chahiye|chaiye|needed|need|ki zarurat|required)", "heart ?attack", "\\bstroke\\b", "unconscious", "behosh",
        "passed away", "\\bdied\\b", "\\bdeath\\b", "serious condition", "condition (bahut )?serious", "halat (bahut )?(kharab|serious)", "operation", "surgery", "\\bpolice\\b", "kidnap", 
        "suicide", "help me please", "please help me", "bachao", "bacha lo", "chot lagi", "zakhmi", "ghayal", "khoon",
        "gujar gaye", "guzar gaye", "maut",
        "अस्पताल", "हॉस्पिटल", "हास्पिटल", "होस्पिटल", "एडमिट", "आईसीयू", "एम्बुलेंस", "एंबुलेंस", "एक्सीडेंट", "दुर्घटना", "हादसा", "इमरजेंसी", "इमर्जेंसी",
        "खून", "ऑपरेशन", "आपरेशन", "बेहोश", "हार्ट अटैक", "गुज़र गए", "गुजर गए", "मौत", "पुलिस", "बचाओ", "बचा लो", "चोट लगी", "घायल", "ज़ख्मी", "जख्मी",
        "रुग्णालय", "दवाखान्यात", "अपघात",                                      // मराठी
        "ہسپتال", "اسپتال", "حادثہ", "ایمرجنسی",                                     // उर्दू
        "হাসপাতাল", "দুর্ঘটনা", "ਹਸਪਤਾਲ", "ਐਮਰਜੈਂਸੀ", "હોસ્પિટલ", "અકસ્માત",              // बांग्ला / पंजाबी / गुजराती
        "மருத்துவமனை", "விபத்து", "ఆసుపత్రి", "ప్రమాదం", "ಆಸ್ಪತ್ರೆ", "ಅಪಘಾತ", "ആശുപത്രി", "അപകടം",
    )

    /** जल्दी / अर्जेंट */
    private val URGENT = rx(
        "urgent", "urjent", "arjent", "argent", "\\basap\\b", "\\bjaldi\\b", "jldi", "turant", "\\bfauran\\b", "abhi ke abhi", "right now", "immediately",
        "अर्जेंट", "अरजेंट", "जल्दी", "तुरंत", "फ़ौरन", "फौरन", "अभी के अभी", "ताबडतोब", "لازمی", "فوراً", "জরুরি", "ਜਲਦੀ", "જલ્દી",
    )

    /** बहुत ज़रूरत / पैसे चाहिए / मदद */
    private val NEED = rx(
        "zarurat", "zaroorat", "jarurat", "jaroorat", "zarorat", "chahiye", "chaiye", "need (money|help|you)", "need it", "\\bhelp\\b", "madad", "paise", "paisa", "money",
        "ज़रूरत", "जरूरत", "चाहिए", "मदद", "पैसे", "पैसा", "रुपये", "गरज", "ضرورت", "مدد", "দরকার", "ਲੋੜ", "જરૂર",
    )

    /** pure: सामने वाले के नए मैसेज में इमरजेंसी? */
    fun detect(texts: List<String>): Boolean {
        val t = texts.joinToString(" \n ") { it.trim() }
        if (t.isBlank()) return false
        if (STRONG.containsMatchIn(t)) return true
        return URGENT.containsMatchIn(t) && NEED.containsMatchIn(t)
    }

    fun detect(text: String): Boolean = detect(listOf(text))

    /** pure: AI ने REPLY में इमरजेंसी का निशान दिया? */
    fun marked(reply: String?): Boolean = reply?.trim()?.trim('*', '"', '.', ' ')?.equals(MARK, ignoreCase = true) == true

    private fun who(owner: String) = owner.trim().take(30)

    /** AI का नियम: इमरजेंसी वाला एक मैसेज, उन्हीं की भाषा-लिपि में */
    fun system(owner: String, langRule: String): String {
        val o = who(owner).ifEmpty { "the phone owner" }
        return "EMERGENCY. The other person is in an emergency or urgently needs help (hospital, accident, money for an emergency, danger...). " +
            "You were chatting with them on behalf of $o, but now you must be honest so they do not wait for help that is not coming. " +
            "Write ONE short, warm, human message that: (1) starts with a sincere sorry / apology, (2) says you are DK, $o's assistant, " +
            "(3) says you were talking to them on $o's behalf because $o is not available right now, (4) asks them to please call $o directly once, right away, " +
            "so they can get help for their emergency. Do not promise money or help, do not ask questions, no emojis, no links. " +
            "$langRule\nOutput ONLY the message text."
    }

    /** pure: AI का इमरजेंसी जवाब ठीक है? (DK बताया + कॉल करने को कहा) - नहीं तो [fallback] */
    fun ok(text: String?): Boolean {
        val t = text?.trim().orEmpty()
        if (t.length < 20 || t.length > 600) return false
        val dk = Regex("\\bdk\\b|डीके|ডিকে|ڈی کے", RegexOption.IGNORE_CASE).containsMatchIn(t)
        val call = Regex("call|कॉल|काल|फ़ोन|फोन|phone|কল|کال|ਕਾਲ|કૉલ|કોલ|அழை|కాల్|ಕರೆ|വിളി", RegexOption.IGNORE_CASE).containsMatchIn(t)
        return dk && call
    }

    /** pure: AI न चले / गलत लिखे तो तैयार जवाब - भाषा-लिपि के हिसाब से */
    fun fallback(lang: SmartReply.Lang, owner: String): String {
        val o = who(owner)
        return when (lang) {
            SmartReply.Lang.HINDI_DEVANAGARI ->
                "माफ़ कीजिए, मैं DK हूँ, ${if (o.isNotEmpty()) "$o का" else "इनका"} असिस्टेंट। मैं उनकी तरफ़ से आपसे बात कर रहा था, वे अभी उपलब्ध नहीं हैं। " +
                    "आपकी इमरजेंसी है, कृपया ${if (o.isNotEmpty()) o else "उन्हें"} को अभी एक बार सीधे कॉल कर लीजिए।"
            SmartReply.Lang.ENGLISH, SmartReply.Lang.OTHER_LATIN ->
                "I'm really sorry - I'm DK, ${if (o.isNotEmpty()) "$o's" else "the owner's"} assistant. I was chatting with you on ${if (o.isNotEmpty()) "his" else "their"} behalf " +
                    "because ${if (o.isNotEmpty()) o else "they"} isn't available right now. Since this is an emergency, please call ${if (o.isNotEmpty()) o else "them"} directly right away."
            SmartReply.Lang.URDU ->
                "معاف کیجیے، میں DK ہوں، ${if (o.isNotEmpty()) "$o کا" else "ان کا"} اسسٹنٹ۔ میں ان کی طرف سے آپ سے بات کر رہا تھا، وہ ابھی موجود نہیں ہیں۔ " +
                    "یہ ایمرجنسی ہے، براہ کرم انہیں ابھی ایک بار سیدھا کال کر لیجیے۔"
            else ->
                "Sorry, main DK hoon, ${if (o.isNotEmpty()) "$o ka" else "inka"} assistant. Main unki taraf se aapse baat kar raha tha, woh abhi available nahi hain. " +
                    "Aapki emergency hai, please ${if (o.isNotEmpty()) o else "unhe"} ko abhi ek baar seedha call kar lijiye."
        }
    }

    /** pure: पिछला इमरजेंसी जवाब इसी बातचीत में कब गया - फिर भेजें? */
    fun again(lastAt: Long, now: Long): Boolean = lastAt <= 0L || now - lastAt >= GAP_MS

    /** मालिक को (Live / log) */
    fun note(app: String, who: String, incoming: String, reply: String) =
        "AUTO REPLY EMERGENCY ($app): $who ने इमरजेंसी जैसी बात लिखी: \"${incoming.take(140)}\" - DK ने माफ़ी माँगकर बताया कि वह असिस्टेंट है " +
            "और आपको सीधे कॉल करने को कहा: \"${reply.take(160)}\". Tell the user right away in one short Hindi line - it may be urgent."
}
