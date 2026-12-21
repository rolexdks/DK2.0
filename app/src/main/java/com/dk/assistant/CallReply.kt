package com.dk.assistant

/**
 * v3.40: DK लाइव (Gemini) में फ़ोन कॉल - Android import नहीं -> JVM test.
 * पहले घंटी बजते ही Live बंद हो जाता था और जवाब पुराने (Groq/Google) सुनने पर छूट जाता था - Gemini key वाले
 * यूज़र के लिए वह अक्सर नहीं चलता था = DK न पूछता, न उठाता. अब घंटी के समय Live खुला रहता है:
 * Live पूछता है "उठाऊँ या काट दूँ?", जवाब फ़ोन खुद (तुरंत) या Gemini के phone_call tool से होता है.
 * call उठ जाए तभी Live बंद (माइक call का).
 */
object CallReply {
    const val ANSWER = "answer"
    const val ANSWER_SPEAKER = "answer_speaker"
    const val REJECT = "reject"
    const val SPEAKER_ON = "speaker_on"
    const val SPEAKER_OFF = "speaker_off"
    const val WHO = "who"
    /** 8 दिसंबर 2026 (मालिक): "घंटी बस चुप करो, कॉल मत काटो" */
    const val SILENCE = "silence"
    val ACTIONS = listOf(ANSWER, ANSWER_SPEAKER, REJECT, SPEAKER_ON, SPEAKER_OFF, WHO, SILENCE)
    /** घंटी बजते समय आवाज़ से "काट दो" / गलत सुना = कॉल नहीं कटती, सिर्फ़ घंटी चुप - यह नतीजा */
    const val SILENCED = "SILENCED"
    /** घंटी चुप करने के बाद यूज़र को (छोटा, एक वाक्य) */
    const val SILENCED_SAY = "घंटी चुप कर दी, कॉल कटी नहीं। उठाना हो तो बोलिए - उठा लो।"

    // 8 दिसंबर 2026 (मालिक: "मैं 'DK कॉल उठा लो' बोलूँ तो वह नहीं सुनता और कॉल काट देता है. कोई भी भाषा हो - हिंदी, भोजपुरी,
    // पूर्वी (UP-बिहार) - वह मतलब हिंदी में समझे और फटाक से कॉल उठाए. गलत सुना / 'काट दो' सुना = कॉल न कटे, घंटी चुप").
    // [hindi] पहले हर भाषा/बोली के "उठाओ / काटो / मत उठाओ" को हिंदी के एक ही शब्द में बदलता है, फिर वही पुराने नियम.
    /** "मत उठाओ" वाली बातें (सबसे पहले - "उचलू नको" में "उचल" है) */
    private val NEG_PHRASES = listOf(
        "उचलू नको", "नको उचलू", "मत उठावऽ", "मत उठाव", "ना उठाव", "न उठाव", "मत उठावा", "ना उठावा",
        "mat uthao", "mat utha", "mat uthana", "mat uthaiye", "na uthao", "nahi uthana", "nahin uthana", "nako uchlu", "uchlu nako",
        "ਨਾ ਚੁੱਕ", "ਨਾ ਚੁੱਕੋ", "مت اٹھاؤ", "مت اٹھا", "نہ اٹھاؤ", "don't pick", "dont pick", "do not pick", "don't answer", "dont answer",
    )
    /** "उठाओ" - भोजपुरी / अवधी / मराठी / पंजाबी / गुजराती / बंगाली / उर्दू / दक्षिण की भाषाएँ / अंग्रेज़ी (रोमन में भी) */
    private val PICK_PHRASES = listOf(
        // भोजपुरी / पूर्वी / अवधी / बोलचाल (फ़ोन की पहचान अक्सर शब्द जोड़कर या मात्रा बदलकर लिखती है)
        "उठा ल", "उठा लऽ", "उठा लीं", "उठा लिहीं", "उठा लीहीं", "उठाव", "उठावऽ", "उठावा", "उठावल जाव", "उठा लेव", "उठा लेओ", "उठा लेहु", "उठा लेहू",
        "उठाय लेओ", "उठाय लो", "उठाइ लो", "उठाई लीं", "उठाईं", "उठा लीजिए", "उठा लीजिये", "उठालो", "उठाले", "उठालीजिए", "उठा लेना", "उठा दीं", "उठा द",
        "फोन उठाव", "फ़ोन उठाव", "बतिया ल", "बतिया लीं", "बात करा द",
        // मराठी / पंजाबी / गुजराती (देवनागरी में लिखा)
        "फोन घे", "फ़ोन घे", "कॉल घे", "उचल", "उचला", "उचलून घे", "उचल ना", "चक्क लो", "चक लो", "चुक लो", "चुक्क लो", "उपाडो", "उपाड़ो", "उपाडी लो", "उपाड लो",
        // रोमन (Hinglish / Bhojpuri / Marathi / Punjabi / Gujarati / Bengali / Tamil / Telugu / English)
        "utha lo", "uthalo", "utha le", "utha la", "utha li", "uthaa lo", "uthaiye", "uthaye", "uthao", "uthav", "uthawa", "uthai lo", "uthay lo",
        "utha lijiye", "utha lijiye na", "uchal", "uchla", "phone ghe", "call ghe", "upado", "upadi lo", "upad lo", "chakk lo", "chak lo", "chuk lo",
        "chukk lo", "dhoro", "phone dhoro", "tolo", "ethu", "ettu", "ethandi", "edu", "edunga", "eduda",
        "pick up", "pick it", "pick it up", "take the call", "take call", "take it", "receive it", "answer it", "attend it",
    )
    /** "काट दो" - बोलियाँ / भाषाएँ (DK यहाँ कॉल नहीं काटता, सिर्फ़ घंटी चुप - [SILENCED]) */
    private val CUT_PHRASES = listOf(
        "काट द", "काट दीं", "काट दऽ", "कटवा द", "काट देव", "काट देओ", "फोन ठेव", "फ़ोन ठेव", "ठेव", "कापी नाख", "कापो",
        "kaat do", "kat do", "kaato", "kato", "cut karo", "cut kar do", "cut it", "hang up", "kete dao", "kete de", "kapi nakh", "kaapi nakh",
        "phone thev", "thev", "kat de", "katt de", "katt do", "reject karo",
    )
    /** दूसरी लिपियों के शब्द-मूल (शब्द इनसे शुरू हो) */
    private val PICK_STEMS = listOf("उचल", "उपाड", "ਚੁੱਕ", "ઉપાડ", "ধরো", "ধর", "তোল", "তুল", "எடு", "ఎత్తు", "ಎತ್ತು", "اٹھا", "എടുക്ക")
    private val CUT_STEMS = listOf("কেটে", "কাট", "ਕੱਟ", "કાપ", "کاٹ", "கட்", "కట్", "ಕಟ್", "കട്ട്")

    /**
     * किसी भी भाषा / बोली की बात -> हिंदी मतलब ("उठाओ" / "काटो" / "मत उठाओ"), बाकी शब्द वैसे ही.
     * जैसे "डीके फोन उठा लऽ" -> "डीके फोन उठाओ", "phone uchal" -> "phone उठाओ", "ফোন ধরো" -> "ফোন उठाओ".
     */
    fun hindi(heard: String): String {
        var l = " " + heard.lowercase().replace(Regex("[,.!?।]"), " ").replace(Regex("\\s+"), " ").trim() + " "
        if (l.isBlank()) return ""
        for (w in NEG_PHRASES) l = l.replace(" $w ", " मत उठाओ ")
        for (w in CUT_PHRASES) l = l.replace(" $w ", " काटो ")
        for (w in PICK_PHRASES.sortedByDescending { it.length }) repeat(2) { l = l.replace(" $w ", " उठाओ ") }
        return l.trim().split(" ").joinToString(" ") { t ->
            when {
                t.isEmpty() -> t
                CUT_STEMS.any { t.startsWith(it) } -> "काटो"
                PICK_STEMS.any { t.startsWith(it) } -> "उठाओ"
                else -> t
            }
        }.replace(Regex("\\s+"), " ").trim()
    }

    /** "मत काटो, उठा लो" = उठाओ (काटना मना किया है, उठाना कहा है) */
    // ("नहीं, काट दो" = काटो - इसलिए अकेला "नहीं काट" यहाँ नहीं, सिर्फ़ "नहीं काटना")
    private val NO_CUT = listOf("मत काट", "मत कट", "नहीं काटना", "ना काटना", "mat kaat", "mat cut", "काटना मत", "काटो मत", "don't cut", "dont cut")
    /** पुराना [instant] वाला नियम (कच्ची बात पर, कॉमा समेत): "मत काट" / "नहीं काट" = अभी कुछ नहीं */
    private val NO_CUT_RAW = listOf("मत काट", "मत कट", "ना काट", "नहीं काट", "mat kaat", "mat cut")
    /** नवंबर 2026: कॉल पर DK लाइव इतनी देर में बोलना शुरू न करे = बैकअप आवाज़ तुरंत */
    const val LIVE_CALL_WAIT_MS = 1_300L
    /** नवंबर 2026 (मालिक: "कॉल पर DK लाइव ही बोले"): 1.3s में Live का जवाब (text/आवाज़) आना शुरू हो गया = उसकी आवाज़ का इतना और इंतज़ार, बैकअप नहीं */
    const val LIVE_CALL_MORE_MS = 3_500L
    /** घंटी के समय Live के सुने टुकड़े इतनी देर के अंदर = एक ही बात */
    const val HEARD_GAP_MS = 2_500L

    /** Live ने 1.3s में जवाब शुरू किया पर आवाज़ अभी बजी नहीं = और रुको (true) */
    fun liveStillComing(answeredAt: Long, sentAt: Long, playing: Boolean, ringing: Boolean): Boolean =
        !playing && ringing && answeredAt >= sentAt && sentAt > 0L

    /** घंटी के समय Live (inputTranscription) के टुकड़े जोड़ो - caption बंद हो तब भी "DK कॉल उठा लो" पूरा मिले */
    fun joinHeard(prev: String, prevAt: Long, part: String, now: Long): String =
        ((if (prevAt > 0L && now - prevAt <= HEARD_GAP_MS) prev else "") + part).takeLast(160)

    // 21 दिसंबर 2026 (मालिक: "जब तक यूज़र न बोले कॉल उठाने को, तब तक मत उठाओ"): अकेला "हा / हम्म / जी / han" घंटी के शोर से भी
    // बन जाता था और कॉल उठ जाती थी - अब ये हाँ नहीं माने जाते. साफ़ "हाँ / yes / ठीक है / उठा लो" ही.
    private val YES = Regex("(^| )(हाँ|हां|yes|yeah|ok|okay|ओके|ठीक है|जी हाँ|जी हां|बिलकुल|बिल्कुल|उठाओ|haan)( |$)")

    /**
     * 21 दिसंबर 2026 (मालिक): घंटी के समय कॉल उठाना सिर्फ़ तब जब यूज़र ने साफ़ उठाने को कहा ("उठा लो / रिसीव करो / pick up / हाँ").
     * खाली बात, शोर, DK की अपनी गूँज, "मत उठाओ" = नहीं.
     */
    fun clearPick(heard: String): Boolean {
        if (heard.isBlank() || selfEcho(heard)) return false
        return parse(heard).let { it == ANSWER || it == ANSWER_SPEAKER } &&
            (YES.containsMatchIn((" " + hindi(heard).trim('.', '।', '!', '?', ',') + " ").trim()) ||
                hindi(heard).lowercase().let { l -> PICK_WORDS.any { l.contains(it) } })
    }
    private val PICK_WORDS = listOf("उठा", "रिसीव", "receive", "answer", "पिक", "pick", "accept", "स्वीकार", "अटेंड", "attend", "बात करा", "बात करनी",
        "जोड़ो", "जोड़ दो", "utha", "स्पीकर", "speaker", "लाउड", "loud")
    private val NO = Regex("(^| )(नहीं|नही|ना|no|nahi|nahin)( |$)")

    /**
     * घंटी के समय यूज़र की बात -> काम (null = call का जवाब नहीं).
     * DK का अपना सवाल ("उठाऊँ या काट दूँ?") गूँज बनकर आए तो कुछ नहीं.
     */
    fun parse(heard: String): String? {
        // DK की अपनी आवाज़ की गूँज (हिंदी में बदलने से पहले - "उठाऊँ" वैसा ही रहे)
        if (askEcho(heard)) return null
        val l = " " + hindi(heard).trim('.', '।', '!', '?', ',') + " "
        fun has(vararg w: String) = w.any { l.contains(it) }
        if (l.isBlank()) return null
        // DK की अपनी आवाज़ की गूँज
        if (askEcho(heard)) return null
        val speaker = has("स्पीकर", "speaker", "लाउड", "loud")
        val pick = has("उठा", "रिसीव", "receive", "answer", "पिक", "pick", "accept", "स्वीकार", "बात करा", "बात करनी", "जोड़ो", "जोड़ दो", "utha", "स्पीकर", "speaker", "लाउड", "loud") ||
            YES.containsMatchIn(l.trim())
        val cut = has("काट", "कट ", "कट", "reject", "decline", "मना", "रख दो", "नको उचल", "उचलू नको", "बाद में", "अभी नहीं", "नहीं उठा", "मत उठा",
            "बिज़ी", "busy", "cut", "kaat") || NO.containsMatchIn(l.trim())
        val who = has("कौन", "किसका", "who")
        val noCut = has(*NO_CUT.toTypedArray())
        // "काटना मत उठा लो" में "मत उठा" दिखता है - वह "मत" काटने का है, उठाने का नहीं
        val rest = NO_CUT.fold(l) { acc, w -> acc.replace(w, " ") }
        return when {
            listOf("मत उठा", "नहीं उठा", "ना उठा", "mat utha", "nahi utha").any { rest.contains(it) } -> REJECT
            // 8 दिसंबर 2026: "मत काटो, उठा लो" = उठाओ (पहले "काट" शब्द देखकर कॉल कट जाती थी)
            pick && (noCut || !has("काट", "reject", "cut", "kaat")) -> if (speaker) ANSWER_SPEAKER else ANSWER
            noCut -> null
            cut -> REJECT
            speaker -> if (has("बंद", "ऑफ", " off", "हटा")) SPEAKER_OFF else ANSWER_SPEAKER
            who -> WHO
            else -> null
        }
    }

    /** DK का अपना सवाल ("उठाऊँ या काट दूँ?") माइक में गूँज बनकर लौटा */
    /**
     * 8 दिसंबर 2026 (मालिक: "मैं कुछ नहीं बोलता फिर भी थोड़ी देर बाद खुद बोलता है 'घंटी चुप कर दी'"): जड़ - DK के अपने एलान
     * ("...उठाऊँ या काट दूँ?") का आधा टुकड़ा माइक में लौटता (अकेला "काट दूँ"), [askEcho] दोनों शब्द माँगता था तो वह
     * "काट दो" बन जाता. "उठाऊँ / काट दूँ" (मैं वाला रूप) यूज़र कभी नहीं बोलता, और "घंटी चुप कर दी" DK का अपना जवाब -
     * इनमें से कुछ भी = DK की गूँज, यूज़र की बात नहीं.
     */
    fun selfEcho(heard: String): Boolean {
        val l = heard.lowercase()
        return askEcho(heard) || SELF_WORDS.any { l.contains(it) }
    }
    private val SELF_WORDS = listOf("उठाऊँ", "उठाऊं", "काट दूँ", "काट दूं", "काटूँ", "काटूं", "घंटी चुप कर दी", "कॉल कटी नहीं")

    /**
     * 8 दिसंबर 2026 (मालिक): घंटी चुप सिर्फ़ तब जब यूज़र ने साफ़ कहा - "काटो / कट करो / मत उठाओ / चुप / साइलेंट".
     * अकेला "ना / नहीं / no / हम्म" (घंटी के शोर से भी बन जाता) = कुछ नहीं, घंटी बजती रहे.
     */
    fun clearCut(heard: String): Boolean {
        if (heard.isBlank() || selfEcho(heard)) return false
        val l = " " + hindi(heard).lowercase().replace(Regex("[,.!?।]"), " ").replace(Regex("\\s+"), " ").trim() + " "
        val raw = " " + heard.lowercase() + " "
        return CUT_WORDS.any { l.contains(it) || raw.contains(it) }
    }
    private val CUT_WORDS = listOf("काट", "कट कर", "कट करो", "कट दो", "कॉल कट", "फोन कट", "फ़ोन कट", "cut", "reject", "decline", "kaat", "katt",
        "hang up", "मत उठा", "नहीं उठा", "ना उठा", "मत उठाना", "चुप", "साइलेंट", "silent", "घंटी बंद", "रिंगटोन बंद", "ringtone बंद",
        "नको उचल", "उचलू नको", "बाद में", "अभी नहीं", "बिज़ी", "बिजी", "busy", "रख दो", "मना कर")

    /**
     * घंटी कब धीमी (चुप नहीं): यूज़र सच में DK से बोला - DK का नाम, या कॉल का साफ़ हुक्म. घंटी के शोर से बने बेमतलब शब्द
     * या DK की अपनी गूँज = घंटी पूरी बजती रहे.
     */
    fun userSpoke(heard: String, names: List<String> = emptyList()): Boolean {
        if (heard.isBlank() || selfEcho(heard)) return false
        if (bargeOk(heard, names) || clearCut(heard)) return true
        val l = hindi(heard).lowercase()
        return DONE_WORDS.containsMatchIn(l) || listOf("उठा", "रिसीव", "स्पीकर", "कौन", "किसका", "pick", "answer", "receive", "speaker")
            .any { l.contains(it) }
    }

    fun askEcho(heard: String): Boolean {
        val l = heard.lowercase()
        return listOf("उठाऊँ", "उठाऊं").any { l.contains(it) } && listOf("काट दूँ", "काट दूं", "काटूँ", "काटूं").any { l.contains(it) }
    }

    // 22 नवंबर 2026 (मालिक: "देखिए, कॉल उठाओ" - घंटी में बोला, कॉल नहीं उठा): जड़ - फ़ोन की पहचान "डीके" को अक्सर
    // "देखिए / डेके / डीजे / टीके" लिखती है; DK बोल रहा हो (एलान) तब नाम ज़रूरी था, तो पूरी बात अनसुनी. वही गलत-लिखे नाम यहाँ भी
    // (फ़ोन लॉक वाले [PhoneLockVoice.MISHEARD_NAMES] जैसे). DK के अपने एलान में इनमें से कोई शब्द नहीं - गूँज नहीं बनती.
    private val DK_NAMES = listOf("डीके", "दीके", "डी के", "dk", "d k", "डी.के") +
        PhoneLockVoice.MISHEARD_NAMES.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * v4.6 मालिक: "कॉल का जवाब देते में (DK बोल ही रहा हो) यूज़र बोलेगा 'डीके फोन उठा लो' तो फटाक से पहले फोन उठाएगा"।
     * DK के बोलते समय माइक में उसकी अपनी आवाज़ भी आती है ("...उठाऊँ या काट दूँ?") - उसे जवाब न मानें, इसलिए
     * बीच में टोकने पर DK का नाम ज़रूरी: "डीके फोन उठा लो" = हाँ, अकेला "उठाऊँ" / "काट दूँ" (गूँज) = नहीं.
     */
    fun bargeOk(heard: String, names: List<String> = emptyList()): Boolean {
        if (heard.isBlank() || selfEcho(heard)) return false
        val l = " " + heard.lowercase().replace(Regex("[,.!?।]"), " ").replace(Regex("\\s+"), " ").trim() + " "
        return (names + DK_NAMES).map { it.trim().lowercase() }.filter { it.length >= 2 }.distinct()
            .any { n -> l.contains(" $n ") }
    }

    /** एलान चलते समय की बात -> काम (null = DK का नाम नहीं / गूँज / कॉल की बात नहीं) */
    fun barge(heard: String, names: List<String> = emptyList()): String? = when {
        bargeOk(heard, names) -> ringAct(heard)?.takeIf { it != WHO }
        // 21 दिसंबर 2026 (मालिक: "DK बोल रहा हो तब भी 'कॉल उठा लो' बोलूँ तो अच्छे से सुने"): नाम के बिना भी
        // "कॉल / फ़ोन उठा लो" = उठाओ. DK के एलान में "कॉल उठा..." कभी नहीं आता (वह "कॉल आ रहा है ... उठाऊँ") - गूँज नहीं बनती
        callPick(heard) -> parse(heard)
        else -> null
    }

    private val CALL_PICK = Regex("(कॉल|फोन|फ़ोन|call|phone) (उठाओ|रिसीव|पिक|pick|receive|answer|अटेंड|attend)")
    /** "कॉल उठा लो" / "फ़ोन उठाओ" / "call pick karo" - साफ़ उठाने का हुक्म (DK का नाम नहीं चाहिए) */
    fun callPick(heard: String): Boolean {
        if (heard.isBlank() || selfEcho(heard)) return false
        val l = " " + hindi(heard).lowercase() + " "
        return CALL_PICK.containsMatchIn(l) && parse(heard).let { it == ANSWER || it == ANSWER_SPEAKER }
    }

    /**
     * घंटी के समय पूरी बात -> काम. 8 दिसंबर 2026 (मालिक): DK की गूँज = कुछ नहीं; "काटो" वाला काम (घंटी चुप) सिर्फ़ साफ़
     * "काटो / चुप / मत उठाओ" पर ([clearCut]) - अकेला "ना / नहीं" पर घंटी बजती रहे.
     */
    fun ringAct(heard: String): String? {
        if (selfEcho(heard)) return null
        val act = parse(heard) ?: return null
        return act.takeIf { it != REJECT || clearCut(heard) }
    }

    // नवंबर 2026 (मालिक): "उठा लो" / "काट दो" बोलते ही काम - पक्का text आने (बात खत्म) का इंतज़ार नहीं.
    // अधूरा text ("डीके उठा...") तभी माना जब पूरा हुक्म आख़िर में हो - "उठाना मत" जैसी बात आधी सुनकर कॉल न उठे.
    private val DONE_WORDS = Regex("(उठा लो|उठा लीजिए|उठा लीजिये|उठाओ|उठा दो|उठा ले|उठा लें|रिसीव करो|रिसीव कर लो|receive|pick up|pick karo|answer|accept|utha lo|uthao|" +
        "काट दो|काट दीजिए|काट दीजिये|काटो|कट करो|कट कर दो|कट कर|reject|decline|cut karo|cut kar do|kaat do|स्पीकर पर डालो|स्पीकर पर डाल दो|स्पीकर पर|speaker par daal do|speaker pe daalo|" +
        // नवंबर 2026 (मालिक: "DK कॉल उठा लो" बोलते ही उठे): "पिक करो", "answer the call", "उठा लो ना/यार/जल्दी" भी
        "पिक करो|पिक कर लो|पिक कर दो|पिक अप करो|पिक अप|अटेंड करो|attend karo|answer karo|answer kar lo|receive karo|receive kar lo|pick kar lo|रिसीव कर दो|रिसीव कर लीजिए)" +
        "( (the call|call|कॉल|फोन|फ़ोन|ना|न|यार|जल्दी|जल्दी से|प्लीज़|प्लीज|please|plz|भाई|सर|sir|bhai|yaar|na|jaldi|जी|ji))*$")

    /**
     * घंटी बजते समय Live का caption -> तुरंत काम (null = अभी नहीं).
     * dkTalking = DK (Live या बैकअप आवाज़) अभी बोल रहा: तब गूँज से बचने को DK का नाम ज़रूरी ([barge]).
     */
    fun instant(heard: String, final: Boolean, dkTalking: Boolean, names: List<String> = emptyList()): String? {
        if (selfEcho(heard)) return null
        val l = hindi(heard).trim('.', '।', '!', '?', ',')
        if (l.isEmpty()) return null
        // "मत काटो" अकेला = कुछ नहीं; "मत काटो, उठा लो" = उठाओ (नीचे parse)
        val raw = heard.lowercase()
        if ((NO_CUT.any { l.contains(it) } || NO_CUT_RAW.any { raw.contains(it) }) && parse(heard).let { it != ANSWER && it != ANSWER_SPEAKER }) return null
        if (!final && !DONE_WORDS.containsMatchIn(l)) return null
        val act = (if (dkTalking) barge(heard, names) else parse(heard)) ?: return null
        // अधूरे text पर काटना नहीं: "काट दो और मैसेज भेजो कि..." अभी पूरा बोला जा रहा हो सकता है (पक्का text आधे सेकंड में आता है)
        if (!final && act == REJECT) return null
        // 8 दिसंबर 2026 (मालिक): अकेला "ना / नहीं" (शोर से भी बनता) पर घंटी चुप नहीं - साफ़ "काटो / चुप" चाहिए
        if (act == REJECT && !clearCut(heard)) return null
        return act.takeIf { it != WHO }
    }

    /** Gemini Live को: कॉल आया - यूज़र से पूछो, खुद मत उठाओ/काटो */
    fun liveNote(who: String): String {
        val name = who.ifBlank { "an unknown number" }
        return "SYSTEM NOTE: An incoming phone call is ringing RIGHT NOW from \"$name\". Stop what you were saying. " +
            "Immediately tell the user in ONE short sentence who is calling and ask whether to answer or reject it " +
            "(e.g. \"$name का कॉल आ रहा है, उठाऊँ या काट दूँ?\"). Then wait for the user. When the user decides, call the " +
            "phone_call tool: action=answer (pick up), answer_speaker (pick up and put it on loudspeaker), reject (user says cut/decline - " +
            "while it rings DK only SILENCES the ringer, the call is NOT cut), silence (just silence the ringer). The user may speak ANY language or " +
            "dialect (Hindi, Bhojpuri, Awadhi, Marathi, Bengali, Punjabi, English...) - understand the meaning as Hindi; if unsure, do NOTHING and keep listening (never silence or cut on your own). " +
            "NEVER answer or reject the call on your own without the user's words."
    }

    /**
     * v3.51: फ़ोन ने खुद (घंटी में सुनाई देने वाली आवाज़ से) पूछ लिया - Gemini दोबारा न पूछे, बस जवाब सुने.
     * (Gemini की अपनी आवाज़ घंटी के समय Android mute कर देता है - इसलिए पूछना फ़ोन का काम.)
     */
    fun liveNoteAsked(who: String): String {
        val name = who.ifBlank { "an unknown number" }
        return "SYSTEM NOTE: An incoming phone call is ringing RIGHT NOW from \"$name\". Stop what you were saying. " +
            "The phone itself has ALREADY asked the user aloud \"उठाऊँ या काट दूँ?\" - do NOT ask again and stay silent now. " +
            "Just listen. When the user decides, call the phone_call tool: action=answer (pick up), answer_speaker (pick up and put it " +
            "on loudspeaker), reject (user says cut/decline - while it rings DK only SILENCES the ringer, the call is NOT cut), silence (just " +
            "silence the ringer), who (who is calling). Understand any language or dialect (Bhojpuri, Awadhi, Marathi, Bengali, English...) as Hindi " +
            "meaning; if unsure, do NOTHING and keep listening (never silence or cut on your own). NEVER answer or reject the call on your own without the user's words."
    }

    /** tool के नतीजे को Gemini के लिए साफ़ अंग्रेज़ी में */
    fun resultNote(action: String, r: String): String = when {
        r == "ERROR_CALL_PERM" -> "Could not do it: the phone-call permission is missing. Tell the user to allow DK the Phone permission (Settings → Permissions), and to tap the button on the call screen for now."
        r.startsWith("NO_CALL") -> "There is no call ringing or in progress now (it may already be handled). Do not do anything."
        r.startsWith("ERROR") -> "Could not do it ($r). Tell the user to use the call screen."
        // 15 नवंबर 2026: फ़ोन ने दोबारा देखा - काम नहीं हुआ (कॉल अब भी है / स्पीकर नहीं बदला)
        TruthCheck.notConfirmed(r) -> "NOT DONE - DK checked twice: ${r.substringAfter(':').trim()} Tell the user honestly in one short line; never say it was done."
        action == ANSWER || action == ANSWER_SPEAKER -> "Done: $r. The call is now connected; the microphone now belongs to the call, so DK Live pauses until the call ends. Say nothing more."
        // 8 दिसंबर 2026: घंटी के समय "काट दो" = सिर्फ़ घंटी चुप (कॉल चालू)
        r.startsWith(SILENCED) -> "Done: the ringer is silenced. The call was NOT cut - it keeps ringing silently. Tell the user in one short Hindi " +
            "line: \"$SILENCED_SAY\" Then keep listening: if he says answer / उठा लो, call phone_call action=answer."
        action == REJECT -> "Done: $r. Tell the user briefly that the call was rejected."
        else -> "Done: $r"
    }
}
