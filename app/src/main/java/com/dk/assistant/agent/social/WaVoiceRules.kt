package com.dk.assistant.agent.social

import com.dk.assistant.PersonaType

/**
 * 6 दिसंबर 2026 (मालिक: "फलाने को WhatsApp पर वॉइस मैसेज भेजो" = DK अपनी आवाज़ में बोलकर भेजे).
 * रिकॉर्डिंग हमेशा "मैं DK हूँ, <मालिक का असली नाम> का असिस्टेंट। उन्होंने कहा है कि ..." से शुरू.
 * नाम Settings / प्रोफ़ाइल से ([com.dk.assistant.Prefs.realName], न हो तो userName) - कोड में कोई नाम पक्का नहीं.
 * Android import नहीं -> JVM unit test. फ़ाइल बनाना / भेजना [com.dk.assistant.WaVoiceNote] में.
 */
object WaVoiceRules {
    const val ACTION = "send_voice_note"
    val ACTIONS = setOf(ACTION, "voice_message", "voice_note", "send_voice", "send_voice_message", "voice_msg")

    const val NAME_MISSING = "NOT SENT: DK does not know the owner's real name (Settings > आपका नाम / प्रोफ़ाइल में असली नाम खाली है), so the voice message was not recorded or sent. " +
        "Tell the user exactly: 'वॉइस मैसेज के लिए पहले Settings में अपना नाम डाल दीजिए।'"
    const val NEED_FIELDS = "NEEDS USER CHOICE (nothing sent): send_voice_note needs contact and message. Ask the user who to send it to / what to say, in one short line."
    const val TTS_FAILED = "FAILED: the voice could not be recorded (Gemini voice failed - no key / limit / network; DK never sends the phone's offline voice) - nothing was sent. " +
        "Tell the user honestly in one short line, e.g. 'बॉस, Gemini की आवाज़ अभी नहीं बन पाई, वॉइस मैसेज नहीं भेजा - थोड़ी देर में फिर बोलिए।'"

    /** मालिक का नाम: प्रोफ़ाइल का असली नाम पहले, फिर Settings का "आपका नाम" */
    fun ownerName(real: String, user: String): String = real.trim().ifBlank { user.trim() }

    /** "उनको बोलो कि ..." जैसे शुरुआती शब्द हटाकर मालिक की बात */
    fun cleanMessage(m: String): String {
        var s = m.trim()
        repeat(4) { s = s.replace(LEAD, "").trim() }
        return s.trimEnd('।', '.').trim()
    }
    private val LEAD = Regex("^(उन्हें|उनको|उसे|उसको|इनको|इन्हें|बोलो|बोल दो|कहो|कह दो|बताओ|बता दो|कि|ki|bolo|kaho)\\s+")

    /** रिकॉर्ड होने वाली पूरी बात */
    fun script(owner: String, message: String): String =
        "मैं DK हूँ, ${owner.trim()} का असिस्टेंट। उन्होंने कहा है कि ${cleanMessage(message)}।"

    /**
     * 7 दिसंबर 2026 (मालिक): रिकॉर्डिंग अब ऐसे - "नमस्ते, मैं DK हूँ, धीरज सर का असिस्टेंट। उन्होंने कहा है कि ...".
     *  - नाम = सिर्फ़ पहला नाम + "सर" ("धीरज कुमार" -> "धीरज सर"), श्री / Mr. जैसे शब्द नहीं.
     *  - शुरुआत: हिंदी = "नमस्ते"; English (मालिक ने English कहा, या पूरी बात English में) = समय के हिसाब से
     *    Good morning (सुबह 4 - 12) / Good afternoon (12 - 5) / Good evening (बाकी).
     * [hour] = फ़ोन का अभी का घंटा (0-23), [greet] = "english" / "hindi" / "" (अपने-आप).
     */
    fun greetScript(owner: String, message: String, hour: Int, greet: String = ""): String =
        "${greeting(hour, english(greet, message))}, मैं DK हूँ, ${sirName(owner)} का असिस्टेंट। उन्होंने कहा है कि ${cleanMessage(message)}।"

    /** पहला नाम + सर. नाम में सिर्फ़ उपाधि हो / खाली = पूरा नाम जैसा का तैसा */
    fun sirName(owner: String): String {
        val words = owner.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val first = words.firstOrNull { it.trimEnd('.').lowercase() !in TITLES } ?: owner.trim()
        return "$first सर"
    }
    private val TITLES = setOf("श्री", "श्रीमान", "mr", "shri", "sri", "dr", "डॉ", "डॉक्टर")

    /** English वाला नमस्कार? मालिक ने कहा (greet) तो वही, वरना बात ज़्यादातर English अक्षरों में हो तो */
    fun english(greet: String, message: String): Boolean {
        val g = greet.trim().lowercase()
        if (g.startsWith("en") || g == "इंग्लिश" || g == "अंग्रेज़ी" || g == "अंग्रेजी") return true
        if (g.isNotBlank()) return false
        val latin = message.count { it in 'a'..'z' || it in 'A'..'Z' }
        val dev = message.count { it in '\u0900'..'\u097F' }
        return latin > 0 && latin > dev * 2
    }

    fun greeting(hour: Int, english: Boolean): String = when {
        !english -> "नमस्ते"
        hour in 4..11 -> "Good morning"
        hour in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }

    /** WhatsApp में भेजने के बाद मॉडल को: पुष्टि ठीक यही */
    fun sentNote(contact: String): String =
        "VOICE NOTE STARTED to $contact on WhatsApp (DK recorded it in its own voice and is sending it now). When the SYSTEM NOTE says it is completed, say exactly: 'मैसेज भेज दिया।' - nothing more."

    // ------------------------------------------------------------------ 14 दिसंबर 2026: हर किरदार अपने नाम + अंदाज़ से
    /*
     * मालिक (14 दिसंबर 2026): "अल्ट्रॉन से बात कर रहा हूँ और बोलूँ WhatsApp पे मैसेज भेज दो, तो 'नमस्ते मैं DK' नहीं -
     * 'नमस्ते मैं अल्ट्रॉन हूँ' बोलेगा; वॉइस हो या टेक्स्ट, जिसका जो अंदाज़ उसी हिसाब से; जो एजेंट रहेगा वही अपना नाम लेकर
     * मैसेज शुरू करेगा; DK के लिए जैसा, वैसा ही सबके लिए."
     * DK = पुराना [greetScript] (बिल्कुल वैसा). बाकी चार = अपनी लाइन, अपनी Gemini आवाज़ ([PersonaType.voiceId]) और अंदाज़ ([voiceStyle]).
     * बाहर वाले को भेजा जाता है - इसलिए ULTRON का अंदाज़ तेवर वाला, पर गाली नहीं (गाली सिर्फ़ मालिक से).
     */

    /** पहला नाम (उपाधि हटाकर), "सर" के बिना */
    fun firstName(owner: String): String = sirName(owner).removeSuffix(" सर")

    /** वॉइस मैसेज की पूरी बात - [p] के नाम और अंदाज़ में */
    fun agentScript(p: PersonaType, owner: String, message: String, hour: Int, greet: String = ""): String {
        val g = greeting(hour, english(greet, message))
        val m = cleanMessage(message)
        val first = firstName(owner)
        return when (p) {
            PersonaType.DK -> greetScript(owner, message, hour, greet)
            PersonaType.FRIDAY -> "$g, मैं फ्राइडे हूँ, ${sirName(owner)} की असिस्टेंट। सीधी बात - उन्होंने कहा है कि $m।"
            PersonaType.JARVIS -> "$g, मैं जार्विस हूँ, ${sirName(owner)} का असिस्टेंट। सर ने आपके लिए संदेश भेजा है कि $m।"
            PersonaType.VENOM -> "$g... हम वेनम हैं, $first बॉस के साथी। बॉस ने कहा है कि $m।"
            PersonaType.ULTRON -> "$g, मैं अल्ट्रॉन हूँ, $first का दोस्त। सीधा सुन, उसने बोला है कि $m। समझ गया ना?"
        }
    }

    /** उस किरदार की आवाज़ का अंदाज़ (Gemini TTS) */
    fun voiceStyle(p: PersonaType): String = when (p) {
        PersonaType.DK -> "Say it warmly and clearly, like a polite personal assistant:"
        PersonaType.FRIDAY -> "Say it crisply and confidently, quick and businesslike (${com.dk.assistant.AgentRegistry.FRIDAY_STYLE}):"
        PersonaType.JARVIS -> "Say it in a calm, refined, polite and formal butler-like male voice, clear Hindi:"
        PersonaType.VENOM -> "Say it slowly in ${com.dk.assistant.AgentRegistry.VENOM_STYLE}:"
        PersonaType.ULTRON -> "Say it with attitude in ${com.dk.assistant.AgentRegistry.ULTRON_STYLE}:"
    }

    /**
     * टेक्स्ट मैसेज (Roman Hinglish - [WaHinglish] के बाद) की शुरुआत. DK = null (DK के टेक्स्ट पहले जैसे, बिना परिचय).
     */
    fun textIntro(p: PersonaType, owner: String): String? {
        val first = firstName(owner)
        return when (p) {
            PersonaType.DK -> null
            PersonaType.FRIDAY -> "Namaste, main FRIDAY hoon, $first sir ki assistant. Seedhi baat - unhone kaha hai:"
            PersonaType.JARVIS -> "Namaskar, main JARVIS hoon, $first sir ka assistant. Sir ne aapke liye sandesh bheja hai:"
            PersonaType.VENOM -> "Hmm... hum VENOM hain, $first boss ke saathi. Boss ne kaha hai:"
            PersonaType.ULTRON -> "Namaste, main ULTRON hoon, $first ka dost. Seedha sun, usne bola hai:"
        }
    }

    /** टेक्स्ट मैसेज + किरदार का परिचय (पहले से नाम से शुरू हो / DK / नाम नहीं = वैसा ही) */
    fun withIntro(p: PersonaType, owner: String, message: String): String {
        val intro = textIntro(p, owner) ?: return message
        val m = message.trim()
        if (m.isBlank() || owner.isBlank()) return message
        val head = m.take(40).lowercase()
        if (head.contains(p.displayName.lowercase()) || head.contains(p.hindi)) return message
        return "$intro $m"
    }
}
