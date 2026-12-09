package com.dk.assistant.typewriter

/**
 * बोलकर लिखना: पहचाना हुआ टेक्स्ट खाने में कैसे जुड़े (बिना दोहराव, ठीक खाली जगह के साथ).
 * Android import नहीं -> JVM test.
 *
 * - अधूरा (partial) टेक्स्ट "composing" बनकर दिखता है; पक्का (final) आने पर वही commit - दोबारा नहीं जुड़ता.
 * - पहले से लिखा टेक्स्ट कभी नहीं मिटता: सिर्फ़ इसी बार का composing बदलता है.
 * - Hinglish: बोली रोमन में आती है ([TwLang.HINGLISH] = en-IN) -> यहीं देवनागरी.
 */
object TwVoiceText {
    /** कर्सर से पहले के अक्षर देखकर आगे खाली जगह चाहिए? */
    fun needSpaceBefore(before: CharSequence?): Boolean {
        val c = before?.lastOrNull() ?: return false
        return !c.isWhitespace() && c != '(' && c != '"' && c != '\n'
    }

    /** पहला अक्षर बड़ा? (वाक्य की शुरुआत - अंग्रेज़ी में) */
    fun capFirst(before: CharSequence?): Boolean {
        val t = before?.toString()?.trimEnd().orEmpty()
        return t.isEmpty() || t.last() in ".!?।\n"
    }

    fun shape(raw: String, lang: TwLang, before: CharSequence?): String {
        var t = raw.trim().replace(Regex("\\s+"), " ")
        if (t.isEmpty()) return ""
        if (lang == TwLang.HINGLISH) t = TwTranslit.sentence(t)
        if (lang == TwLang.EN && capFirst(before)) t = t.replaceFirstChar { it.uppercase() }
        return (if (needSpaceBefore(before)) " " else "") + t
    }

    /** एक ही नतीजा दो बार (कुछ फ़ोन final दो बार भेजते हैं) = दूसरी बार नहीं */
    fun isDuplicate(last: String?, now: String, ageMs: Long): Boolean =
        last != null && ageMs < 1500 && last.trim().equals(now.trim(), ignoreCase = true)
}
