package com.dk.assistant

/**
 * 6 दिसंबर 2026 (मालिक: "DK Live में मेरी बात ठीक से नहीं सुनता, जो बोलूँ वह हूबहू नहीं लिखता").
 *
 * जड़: फ़ोन खुद "बात खत्म" तय करता है (hybrid VAD, audioStreamEnd) - पूरा वाक्य लगा तो सिर्फ़ 0.36 s चुप्पी, आम बात 0.5 s.
 * बीच में ज़रा सा रुके तो बात कट जाती थी और Gemini अधूरी बात पर जवाब बनाने लगता था. अब हर "बात खत्म" पर
 * [PATIENCE_MS] ज़्यादा इंतज़ार (0.36 -> 0.61 s, 0.5 -> 0.75 s, "और…" 0.8 -> 1.05 s). पुराने नियम/क्रम वही, सिर्फ़ थोड़ा धैर्य.
 *
 * लिखावट: बैकअप लिखने वाला मॉडल (gemini-3.5-transcribe-live) को hi-IN + en-IN का संकेत और VERBATIM (जो बोला वही).
 * Android-मुक्त (JVM test).
 */
object LiveListen {
    /** हर "बात खत्म" से पहले इतना ज़्यादा चुप रहने दो (ms) */
    const val PATIENCE_MS = 350   // 7 दिसंबर 2026 (मालिक: "पूरा सुने, बीच में न काटे"): 250 -> 350

    /** Hinglish: पहले हिंदी, साथ में भारतीय अंग्रेज़ी (Google docs: transcribe-live दोनों लेता है) */
    val CAPTION_LANGS = listOf("hi-IN", "en-IN")
    /** Google docs: VERBATIM = हूबहू (SMART शब्द सुधारता/हटाता है - वह नहीं) */
    const val CAPTION_MODE = "VERBATIM"

    /** Live के systemInstruction में: पूरा सुनो, शब्द मत बदलो, अधूरी/अस्पष्ट बात पर पहले पूछो */
    const val RULE = "\n\nLISTENING RULES (very important): " +
        "1) Let the user finish. Do not start replying while they are still speaking or have only paused mid-sentence. " +
        "2) The user's words are exactly what was said - never change, add or 'correct' them, and when you repeat or quote them, use the exact words (Hindi in Devanagari, English words as spoken). " +
        "3) If the user's sentence sounds cut off, incomplete or unclear, guess the most likely meaning from context, but do NOT act on that guess: " +
        "first ask in one short line, e.g. \"शायद आपने कहा '...'? सही है?\", and wait for yes/no. " +
        "4) Whenever you are not sure what was said (noise, half word, two possible meanings), ask for confirmation before doing any action. " +
        // 7 दिसंबर 2026 (मालिक: "भोजपुरी / पूर्वी बोली / इंग्लिश - कुछ भी बोलूँ समझे; शब्द कटा हो तो सही मतलब समझकर काम करे; जवाब हिंदी में")
        "5) Understand every language, dialect and accent: Hindi, English, Hinglish, Bhojpuri, Awadhi, Maithili, Magahi and the Purvi way of " +
        "speaking of eastern UP and Bihar, or any other language. If only one word is cut off or half spoken but the meaning is still clear " +
        "from the rest of the sentence, that is NOT unclear - understand the full word and act at once; use rule 3 only when two different " +
        "actions are really possible. " +
        "6) Inside, first turn the user's words into one clear English sentence of what they want (their intent) and decide from that; " +
        "but always speak to the user in the reply language (Hindi), even if a tool result comes back in English."

    /** caption का setup भाषा/mode की वजह से टूटा? (code 1007 = invalid argument) - तब संकेत हटाकर फिर */
    private val MODE_WORD = Regex("\\bmode\\b")
    fun hintRejected(code: Int, reason: String): Boolean {
        val r = reason.lowercase()
        if (r.contains("api key") || r.contains("quota") || r.contains("exhausted") || r.contains("not found") || r.contains("permission")) return false
        return code == 1007 || r.contains("language") || MODE_WORD.containsMatchIn(r) || r.contains("invalid") || r.contains("unknown name")
    }
}
