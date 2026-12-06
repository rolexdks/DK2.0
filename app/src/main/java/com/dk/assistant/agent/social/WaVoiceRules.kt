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

    /** WhatsApp में भेजने के बाद मॉडल को: पुष्टि ठीक यही */
    fun sentNote(contact: String): String =
        "VOICE NOTE STARTED to $contact on WhatsApp (DK recorded it in its own voice and is sending it now). When the SYSTEM NOTE says it is completed, say exactly: 'मैसेज भेज दिया।' - nothing more."
}
