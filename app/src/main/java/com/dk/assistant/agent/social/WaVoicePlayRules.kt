package com.dk.assistant.agent.social

import org.json.JSONArray
import org.json.JSONObject

/**
 * 7 दिसंबर 2026 (मालिक: "DK ने WhatsApp पर वॉइस मैसेज भेजा, फिर 'जो वॉइस मैसेज भेजा उसे प्ले करो' / 'प्ले करके सुनाओ' बोला -
 * DK ने कुछ नहीं किया").
 * जड़: (1) भेजी गई वॉइस मैसेज फ़ाइल कहीं याद नहीं रखी जाती थी (cache में पड़ी रहती, अगली बार 24 घंटे वाली सफ़ाई में मिट जाती);
 * (2) Live के पास "सुनाओ" वाला कोई tool / action नहीं था, इसलिए मॉडल कुछ चला ही नहीं पाता था.
 * यहाँ: भेजे गए वॉइस मैसेज की सूची (फ़ाइल का path, किसको, कब, क्या बोला), आख़िरी [KEEP] याद, नाम से / सबसे नया चुनना,
 * "प्ले करके सुनाओ" जैसे वाक्य पहचानना, WhatsApp के play बटन की पहचान (fallback).
 * Android import नहीं (सिर्फ़ org.json) -> JVM unit test. सहेजना / चलाना [com.dk.assistant.WaVoiceNote] + [com.dk.assistant.WaVoicePlayer] में.
 */
object WaVoicePlayRules {
    /** Gemini Live का tool (और whatsapp_task का action) */
    const val ACTION = "play_last_voice_message"
    val ACTIONS = setOf(ACTION, "play_voice_note", "play_voice_message", "play_last_voice_note", "play_voice", "play_sent_voice_note")

    /** कम से कम इतने आख़िरी वॉइस मैसेज (फ़ाइल समेत) याद */
    const val KEEP = 10
    /** छोटे वाक्य ("play it", "सुनाओ वो वाला") तभी, जब इतनी देर के अंदर वॉइस मैसेज भेजा हो */
    const val RECENT_MS = 30 * 60_000L

    /** आख़िरी वॉइस मैसेज कब भेजा ([com.dk.assistant.WaVoiceNote] भरता है) - [com.dk.assistant.LocalRouter] का "play it" AI पर छोड़ने के लिए */
    @Volatile var lastSentAt: Long = 0L

    /** यह बात फ़ोन के तेज़ रास्ते (बिना AI) की नहीं - Live का play_last_voice_message करे */
    fun skipLocal(text: String, now: Long): Boolean = wants(text, now - lastSentAt < RECENT_MS)

    const val ACK = "ठीक है, सुनाता हूँ"
    const val NONE_SENT = "अभी तक मैंने कोई वॉइस मैसेज नहीं भेजा।"

    data class Note(val path: String, val contact: String, val at: Long, val text: String)

    // ------------------------------------------------------------------ सूची

    /** पुराने से नए क्रम में; [KEEP] से ज़्यादा = सबसे पुराना हटे (वही path दोबारा = पुराना हटे) */
    fun push(list: List<Note>, n: Note): List<Note> = (list.filter { it.path != n.path } + n).takeLast(KEEP)

    /** सूची से बाहर हुए नोट (इनकी फ़ाइल मिटानी है) */
    fun dropped(before: List<Note>, after: List<Note>): List<Note> = before.filter { b -> after.none { it.path == b.path } }

    /**
     * फ़ोल्डर की फ़ाइलें (नाम, समय) में से कौन-सी मिटानी हैं: सूची वाली कभी नहीं; बाकी (भेजी नहीं गईं / पुरानी) [orphanMs] से पुरानी.
     * WAV से बनी M4A सूची में हो तो उसी नाम की WAV भी रखो.
     */
    fun toDelete(files: List<Pair<String, Long>>, keep: List<Note>, now: Long, orphanMs: Long = 24 * 3600_000L): List<String> {
        val kept = keep.map { it.path.substringAfterLast('/') }.flatMap { listOf(it, it.substringBeforeLast('.') + ".wav") }.toSet()
        return files.filter { (name, at) -> name !in kept && now - at > orphanMs }.map { it.first }
    }

    fun encode(list: List<Note>): String = JSONArray().also { a ->
        list.forEach { a.put(JSONObject().put("path", it.path).put("contact", it.contact).put("at", it.at).put("text", it.text)) }
    }.toString()

    fun decode(s: String?): List<Note> = try {
        val a = JSONArray(s.orEmpty().ifBlank { "[]" })
        (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let { o -> Note(o.optString("path"), o.optString("contact"), o.optLong("at"), o.optString("text")).takeIf { it.path.isNotBlank() } }
        }.takeLast(KEEP)
    } catch (_: Exception) { emptyList() }

    // ------------------------------------------------------------------ चुनना

    private val HONOR = Regex("(\\s|^)(जी|ji|भाई|bhai|भैया|bhaiya|सर|sir|साहब|sahab|दीदी|didi)(?=\\s|$)")

    /** नाम मिलाने लायक: छोटे अक्षर, आदर के शब्द / खाली जगह / चिह्न नहीं */
    fun norm(name: String): String = HONOR.replace(" " + name.lowercase().trim() + " ", " ").replace(Regex("[\\s.\\-_'\"]+"), "")

    private fun sameName(a: String, b: String): Boolean {
        val x = norm(a); val y = norm(b)
        if (x.isBlank() || y.isBlank()) return false
        if (x == y || x.contains(y) || y.contains(x)) return true
        // "राहुल शर्मा" बनाम "राहुल" - पहला शब्द
        val fa = a.trim().split(Regex("\\s+")).firstOrNull().orEmpty(); val fb = b.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
        return norm(fa).length >= 2 && norm(fa) == norm(fb)
    }

    /** नाम खाली = सबसे आख़िरी; नाम = उसी का आख़िरी (न मिले = null) */
    fun pick(list: List<Note>, contact: String?): Note? {
        val c = contact.orEmpty().trim()
        if (c.isBlank()) return list.lastOrNull()
        return list.lastOrNull { sameName(it.contact, c) }
    }

    fun noneFor(contact: String): String = "${contact.trim()} को अभी तक मैंने कोई वॉइस मैसेज नहीं भेजा।"

    // ------------------------------------------------------------------ पहचानना

    private val VOICE = listOf("वॉइस", "वाइस", "वॉयस", "वायस", "voice", "ऑडियो", "audio", "रिकॉर्डिंग", "recording", "अपनी आवाज़", "अपनी आवाज")
    private val PLAY = listOf("प्ले", "play", "सुना", "सुनना", "सुनने", "चलाओ", "चला दो", "चलाना", "बजाओ", "बजा दो", "सुनवा", "chalao", "sunao", "suna")
    private val SENT = listOf("भेजा", "भेजी", "भेजे", "भेजने वाला", "sent", "bheja")
    /** ये किसी और चीज़ को चलाने की बात है (गाना, वीडियो, कहानी...) */
    private val OTHER = listOf("गाना", "गाने", "song", "music", "म्यूज़िक", "म्यूजिक", "यूट्यूब", "youtube", "वीडियो", "video", "कहानी", "story", "स्टोरी",
        "रेडियो", "radio", "पॉडकास्ट", "podcast", "नोटिफिकेशन", "notification", "रील", "reel", "फ़िल्म", "फिल्म", "movie", "भजन", "ख़बर", "खबर", "news", "पढ़", "पढ", "read")
    /** भेजने का हुक्म ("वॉइस मैसेज भेजो") - सुनाना नहीं */
    private val SEND_NOW = Regex("(भेजो|भेज दो|भेजिए|भेज दीजिए|भेजना है|send (it|a|the|voice)|bhejo|bhej do)")
    private val SHORT = listOf("प्ले करके सुनाओ", "प्ले कर के सुनाओ", "प्ले करके सुना", "प्ले करो", "प्ले कर दो", "play it", "play that", "play karo", "सुनाओ वो वाला",
        "वो वाला सुनाओ", "वह वाला सुनाओ", "वो सुनाओ", "उसे सुनाओ", "उसे प्ले करो", "वो प्ले करो", "उसको सुनाओ", "उसे चलाओ", "वो चलाओ", "सुनाओ ज़रा", "एक बार सुनाओ")

    private fun clean(t: String) = " " + t.lowercase().replace(Regex("[,.!?।]+"), " ").replace(Regex("\\s+"), " ").trim() + " "

    /**
     * यह भेजे गए वॉइस मैसेज को सुनाने की बात है? recent = थोड़ी देर पहले वॉइस मैसेज भेजा था (तब "play it" / "वो सुनाओ" भी).
     */
    fun wants(text: String, recent: Boolean): Boolean {
        val t = clean(text)
        if (t.isBlank() || OTHER.any { t.contains(it) } || SEND_NOW.containsMatchIn(t)) return false
        val play = PLAY.any { t.contains(it) }
        if (!play) return false
        val voice = VOICE.any { t.contains(it) }
        val sent = SENT.any { t.contains(it) }
        val msg = t.contains("मैसेज") || t.contains("message") || t.contains("मेसेज") || t.contains("msg")
        // "जो वॉइस मैसेज भेजा वो प्ले करो", "वॉइस मैसेज चलाओ", "अपनी आवाज़ में भेजा हुआ सुनाओ", "राहुल को जो भेजा वो सुनाओ"
        if (voice || (sent && (msg || t.contains(" जो ") || t.contains("हुआ")))) return true
        // "वो मैसेज सुनाओ", "प्ले करके सुनाओ", "play it", "सुनाओ वो वाला" - सिर्फ़ ताज़ा भेजे के बाद
        return recent && (msg && (t.contains(" वो ") || t.contains(" वह ") || t.contains(" उस ")) || SHORT.any { t.contains(" $it ") || t.contains(it) })
    }

    private val TO_NAME = Regex("(?:^|\\s)([\\p{L}\\p{M}]+(?:\\s[\\p{L}\\p{M}]+)?)\\s+(?:को|ko)\\s+(?:जो|भेजा|भेजी|भेजे|वाला|वाली|गया|bheja|jo)")
    private val EN_NAME = Regex("(?:sent to|for)\\s+([a-z]+(?:\\s[a-z]+)?)")
    private val KA_NAME = Regex("(?:^|\\s)([\\p{L}\\p{M}]+)\\s+(?:का|की|के|वाला|वाली|ka|ki|wala)\\s+(?:वॉइस|वाइस|voice|मैसेज|message)")
    private val NOT_NAME = setOf("उस", "उन", "इस", "उन्हें", "उसे", "मुझे", "मैंने", "आपने", "तुमने", "dk", "डीके", "जो", "वो", "वह", "है", "ठीक", "ok", "अपनी", "अपना",
        "आवाज़", "आवाज", "मैसेज", "message", "वॉइस", "voice", "the", "it", "him", "her", "पहले", "अभी", "आख़िरी", "आखिरी", "last")

    /** "राहुल को जो भेजा वो सुनाओ" -> "राहुल"; नाम नहीं = "" */
    fun contactIn(text: String): String {
        val t = clean(text).trim()
        val m = TO_NAME.find(t) ?: KA_NAME.find(t) ?: EN_NAME.find(t) ?: return ""
        val words = m.groupValues[1].split(' ').filter { it.isNotBlank() && it !in NOT_NAME && it.length >= 2 }
        return words.joinToString(" ").trim()
    }

    // ------------------------------------------------------------------ WhatsApp fallback

    /** WhatsApp चैट में वॉइस / ऑडियो का play बटन? (viewId या बोलने वाला नाम) */
    fun isPlayButton(viewId: String, desc: String): Boolean {
        val v = viewId.lowercase(); val d = desc.lowercase().trim()
        if (v.endsWith(":id/control_btn") || v.endsWith(":id/play_button") || v.endsWith(":id/audio_play")) return true
        if (d.isBlank() || d.contains("pause") || d.contains("रोक")) return false
        return d == "play" || d == "चलाएँ" || d == "चलाएं" || d == "प्ले करें" || d == "चलाएँ बटन" || d.startsWith("play voice") || d.startsWith("play audio") ||
            d.startsWith("voice message") && d.contains("play") || d.contains("वॉइस मैसेज चलाएँ") || d.contains("ऑडियो चलाएँ")
    }

    /** WhatsApp में चलते समय माइक कितनी देर रुके: बोली बात ~13 अक्षर / सेकंड + 3 सेकंड, 6-90 सेकंड */
    fun holdMs(text: String): Long = (text.length * 1000L / 13 + 3_000L).coerceIn(6_000L, 90_000L)

    // ------------------------------------------------------------------ मॉडल को नतीजा

    fun playingNote(n: Note): String = "PLAYING NOW on the phone speaker: the voice message DK sent to ${n.contact.ifBlank { "WhatsApp" }}. " +
        "Say ONLY \"$ACK\" right now (nothing more, never ask whether to play) and then stay silent - the mic is paused while it plays and DK listens again when it ends."

    fun fallbackNote(contact: String): String = "PLAYING NOW in WhatsApp: the saved file was gone, so DK opened $contact's chat and tapped the last voice message's play button. " +
        "Say ONLY \"$ACK\" and then stay silent."

    fun failNote(why: String): String = "FAILED: could not play the sent voice message ($why). Tell the user honestly in one short line; never say it played."

    fun noneNote(contact: String): String = "NO_VOICE_MESSAGE: DK has not sent any voice message" + (if (contact.isBlank()) "" else " to $contact") +
        " yet (the saved list is really empty). Say exactly: \"${if (contact.isBlank()) NONE_SENT else noneFor(contact)}\""
}
