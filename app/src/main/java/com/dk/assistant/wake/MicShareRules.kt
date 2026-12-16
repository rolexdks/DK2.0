package com.dk.assistant.wake

/**
 * 16 दिसंबर 2026 (मालिक: "वेक वर्ड चालू हो तो भी दूसरे ऐप में माइक आराम से चले, 'माइक कहीं और बिज़ी है' न आए"):
 * वेक वर्ड का माइक कब छोड़ना है - सारे pure नियम (Android import नहीं, JVM test: MicShareTest).
 *
 * वेक वर्ड का माइक छूटता है जब:
 *  - कोई और ऐप माइक से रिकॉर्ड कर रहा है (हमारे session के अलावा कोई recording)
 *  - Android ने हमारा माइक चुप कर दिया (isClientSilenced - सामने वाला ऐप माइक ले चुका)
 *  - फ़ोन कॉल / WhatsApp-जैसी इंटरनेट कॉल (audio mode IN_CALL / IN_COMMUNICATION / CALL_SCREENING)
 *  - आपने किसी दूसरे ऐप में माइक / वॉइस / रिकॉर्ड वाला बटन दबाया (वह ऐप माइक खोले, उससे पहले ही हम छोड़ दें)
 * सब ख़त्म होने के बाद [RESUME_QUIET_MS] रुककर ही वापस (बीच-बीच में माइक पकड़-छोड़ नहीं).
 */
object MicShareRules {
    /** माइक/वॉइस बटन दबाने के बाद इतनी देर माइक खाली (वह ऐप रिकॉर्ड शुरू करे तो उसके ख़त्म होने तक) */
    const val TAP_HOLD_MS = 10_000L
    /** दूसरा ऐप / कॉल ख़त्म होने के बाद इतना रुककर ही वेक वर्ड वापस */
    const val RESUME_QUIET_MS = 1_500L
    /** सुनते समय इतने अंतराल पर जाँच (3 x 80 ms कदम) */
    const val CHECK_EVERY_MS = 240L

    // AudioManager.MODE_* (Android import के बिना)
    const val MODE_RINGTONE = 1
    const val MODE_IN_CALL = 2
    const val MODE_IN_COMMUNICATION = 3
    const val MODE_CALL_SCREENING = 4

    /** कॉल वाला audio mode? (घंटी अलग से - वह DK का कॉल-जवाब संभालता है) */
    fun callMode(mode: Int): Boolean = mode == MODE_IN_CALL || mode == MODE_IN_COMMUNICATION || mode == MODE_CALL_SCREENING

    /** हमारे अलावा कितनी recording चल रही हैं ([ours] = हमारा audio session, -1 = हम अभी रिकॉर्ड नहीं कर रहे) */
    fun others(sessions: List<Int>, ours: Int): Int = if (ours < 0) sessions.size else sessions.count { it != ours }

    enum class Why(val hi: String) {
        OTHER_APP("दूसरा ऐप माइक इस्तेमाल कर रहा है"),
        SILENCED("Android ने माइक दूसरे ऐप को दिया"),
        CALL("कॉल चल रही है"),
        MIC_TAP("दूसरे ऐप में माइक बटन दबाया"),
        COOLDOWN("दूसरा ऐप अभी-अभी रुका"),
    }

    /**
     * अभी वेक वर्ड का माइक छोड़ें? null = नहीं, माइक ले सकते हैं.
     * [busyAt] = आख़िरी बार कब माइक किसी और का था (0 = कभी नहीं) - [RESUME_QUIET_MS] का ठहराव इसी से.
     */
    fun reason(now: Long, others: Int, silenced: Boolean, mode: Int, tapAt: Long, busyAt: Long): Why? = when {
        silenced -> Why.SILENCED
        others > 0 -> Why.OTHER_APP
        callMode(mode) -> Why.CALL
        tapAt > 0 && now - tapAt in 0 until TAP_HOLD_MS -> Why.MIC_TAP
        busyAt > 0 && now - busyAt in 0 until RESUME_QUIET_MS -> Why.COOLDOWN
        else -> null
    }

    /** [reason] हाँ = माइक किसी और का (COOLDOWN ख़ुद "busy" नहीं गिना जाता, वरना ठहराव कभी ख़त्म न हो) */
    fun countsAsBusy(w: Why?): Boolean = w != null && w != Why.COOLDOWN

    // ------------------------------------------------------------ "माइक वाला बटन" पहचान (दूसरे ऐप में दबाया)
    private val MIC_EN = Regex(
        "\\b(mic|mics|microphone|voice|voice\\s*(message|note|search|input|typing|chat|record\\w*)|dictat\\w*|speech|" +
            "record|recording|start\\s*recording|hold\\s*to\\s*(record|talk)|push\\s*to\\s*talk|tap\\s*to\\s*speak|speak\\s*now|" +
            "talk\\s*to\\s*\\w+|audio\\s*message)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val MIC_HI = Regex("(माइक|माइक्रोफ़ोन|माइक्रोफोन|वॉइस|वॉयस|आवाज़\\s*से|आवाज\\s*से|बोलकर|बोलें|रिकॉर्ड|रेकॉर्ड|ध्वनि)")
    /** "speaker" / "invoice" / "records list" जैसे शब्द माइक नहीं */
    private val NOT_MIC = Regex("\\b(speaker|speakerphone|invoice\\w*|mute|unmute|volume)\\b", RegexOption.IGNORE_CASE)

    /** दबाए गए बटन का लिखा / description / view-id - माइक वाला? */
    fun micButton(vararg parts: String?): Boolean {
        val t = parts.filterNotNull().joinToString(" ").replace('_', ' ').replace('/', ' ').trim()
        if (t.isEmpty() || t.length > 120) return false        // लंबा पाठ = बटन नहीं (मैसेज / लेख)
        if (NOT_MIC.containsMatchIn(t) && !Regex("\\b(mic|microphone|voice)\\b", RegexOption.IGNORE_CASE).containsMatchIn(t)) return false
        return MIC_EN.containsMatchIn(t) || MIC_HI.containsMatchIn(t)
    }
}
