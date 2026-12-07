package com.dk.assistant

/**
 * 7 दिसंबर 2026 (मालिक: "Live में जो भी बोलूँ - इंग्लिश, भोजपुरी, कोई भी भाषा - 'आप' वाले बॉक्स में हिंदी में दिखे").
 *
 * जड़: caption (on-device / transcribe-live) जो सुना वही लिखता है - इंग्लिश बात रोमन अक्षरों में, दूसरी भाषा अपनी लिपि में.
 * सुनने का तरीका (hi-IN + en-IN, VERBATIM) वही रहा; सिर्फ़ दिखाने वाली लाइन: बात पूरी होते ही छोटा AI उसे साफ़ हिंदी
 * (देवनागरी) में लिख देता है, कटा / अधूरा शब्द सही मतलब से पूरा करके. हिंदी (देवनागरी) वाली लाइन = कोई AI नहीं.
 * Android-मुक्त (JVM test).
 */
object HindiLine {
    /** AI कितनी देर तक (उसके बाद पुरानी लाइन ही रहती है) */
    const val WAIT_MS = 4_000L

    const val SYS = "Rewrite the user's spoken line in natural, simple Hindi written in Devanagari script. " +
        "If it is English, Hinglish in Roman letters, Bhojpuri or any other language, write the same meaning in Hindi. " +
        "If a word is cut off or half spoken, write the full word that was clearly meant. Keep names, app names and numbers. " +
        "Do not answer it, do not add anything. Output only the Hindi line."

    /** इस लाइन को हिंदी में बदलना है? (ज़्यादातर रोमन / दूसरी लिपि) */
    fun need(t: String?): Boolean {
        var other = 0; var letters = 0
        for (ch in t.orEmpty()) {
            if (!ch.isLetter()) continue
            letters++
            if (ch !in '\u0900'..'\u097F') other++
        }
        return other >= 4 && other * 10 >= letters * 6
    }

    /** AI का जवाब -> दिखाने लायक लाइन (देवनागरी नहीं / बहुत लंबी = null, पुरानी लाइन ही) */
    fun clean(out: String?, orig: String): String? {
        val o = out?.trim()?.trim('"', '“', '”', '\'')?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (o.isEmpty() || o.length > orig.length * 3 + 20) return null
        val dev = o.count { it in '\u0900'..'\u097F' }
        val letters = o.count { it.isLetter() }
        return if (letters > 0 && dev * 2 >= letters) o else null
    }
}
