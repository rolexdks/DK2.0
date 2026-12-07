package com.dk.assistant.agent.social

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
}
