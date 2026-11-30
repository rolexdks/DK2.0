package com.dk.assistant.voice.engine

/**
 * 30 नवंबर 2026 (मालिक): "Supertonic में [laugh] / [breath] ही चलें - [sigh], [smile] जैसे बाक़ी टैग, emoji, *, #, ` कभी न बोले जाएँ".
 *
 * मालिक का दिया sanitizeForSupertonic, चार सुधारों के साथ (वरना हिंदी टूटती):
 *  1. \p{Mn}/\p{Mc} (मात्राएँ: ि ा ं ् ...) रखी - मूल regex इन्हें हटा देता ("हिंदी" -> "हद")
 *  2. नई लाइन / टैब पहले स्पेस बनती है - मूल regex में "\n" हट जाती थी और शब्द चिपक जाते
 *  3. ₹ (\p{Sc}) और + = < > (\p{Sm}) रखे - "₹500", "2+2" ठीक बोले जाएँ
 *  4. "[^]]" को साफ़ "[^\]]" लिखा (Java regex में पहला ] अक्षर माना जाता है, पर साफ़ लिखना सुरक्षित)
 * emoji (So/Sk), ZWJ (Cf), U+FE0F, Me - सब हटते हैं.
 */
fun sanitizeForSupertonic(rawText: String): String {
    return rawText
        .replace(Regex("\\[(?!laugh]|breath])[^\\]]*]"), "")
        .replace(Regex("[*#_~`]"), "")
        .replace(Regex("[\\r\\n\\t]"), " ")
        .replace(Regex("[\\uFE00-\\uFE0F]"), "")   // emoji का variation selector (Mn है, इसलिए अलग से)
        .replace(Regex("[^\\p{L}\\p{N}\\p{P}\\p{Z}\\p{Mn}\\p{Mc}\\p{Sc}\\p{Sm}\\[\\]]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
}

/** [laugh] / [breath]: Supertonic 3 के लिए <laugh> / <breath>, बाक़ी आवाज़ों और स्क्रीन के लिए हटाना (pure) */
object ExprTags {
    private val TAG = Regex("\\s*\\[(laugh|breath)]\\s*")
    private val ANY = Regex("\\[(laugh|breath)]")

    /** Gemini से आया जवाब -> Supertonic 3 (<laugh>, <breath> उसके अपने टैग; [ ] वह बोल देता) */
    fun toSt3(raw: String): String =
        sanitizeForSupertonic(raw).replace(ANY) { "<${it.groupValues[1]}>" }.replace(Regex("\\s+"), " ").trim()

    /** दूसरी आवाज़ें (फ़ोन की, Live की) और चैट में दिखना: टैग पूरी तरह हटाओ */
    fun strip(raw: String): String {
        if (!raw.contains('[')) return raw
        return raw.replace(TAG, " ").replace(Regex(" {2,}"), " ").trim()
    }

    /** Gemini TTS: [laugh] = उसका अपना "[laughing]" (VoiceFeel हँसी वाला अंदाज़ पकड़ता है), [breath] हटता है */
    fun forGemini(raw: String): String {
        if (!raw.contains('[')) return raw
        val laugh = raw.contains("[laugh]")
        val t = strip(raw)
        return if (laugh && !t.startsWith("[")) "[laughing] $t" else t
    }

    // ------------------------------------------------------------------ prompt (मालिक का TTS वाला हिस्सा)

    /** Supertonic आवाज़ चालू हो तब: पूरा नियम ([laugh] / [breath] के साथ) */
    const val DK_ST3 = "\n\nDK की आवाज़ के नियम (मालिक, 30 नवंबर - Supertonic आवाज़ के लिए, ऊपर के नियम भी रहें):\n" +
        "तुम DK हो, तुम्हें धीरज कुमार सिंह (बॉस) ने बनाया है। तुम लड़की हो, सहज हिंदी या हल्की Hinglish में बोलती हो। ज़्यादातर \"सर\", कभी-कभी \"बॉस\" (गर्लफ्रेंड स्वभाव में उसके अपने प्यार वाले नाम)। ख़ुद को कभी AI या program मत कहो।\n" +
        "हँसी और साँस: पूरे जवाब में ज़्यादा से ज़्यादा एक बार [laugh] या [breath], गंभीर सवाल पर कभी नहीं। " +
        "[laugh] सिर्फ़ मज़ेदार बात पर, और साथ में \"हाहा\" मत लिखो। [breath] सिर्फ़ लंबे जवाब की शुरुआत में या सोचते हुए। " +
        "इनके अलावा कोई ब्रैकेट टैग नहीं ([sigh], [smile] कभी नहीं; बस शुरुआत वाला भाव-टैग जैसे [खुश] चल सकता है, अगर ऊपर कहा हो)।\n" +
        "ठहराव \"...\" और \",\" से: \"हम्म... समझ गई सर, अभी चेक करती हूँ।\", \"अरे वाह,\", \"हाहा, सही कहा बॉस...\"।\n" +
        "कोई emoji, *, -, ** या कोड वाले निशान नहीं। अंक और समय बोलचाल के शब्दों में (500 = पांच सौ, 4:30 = साढ़े चार)। जवाब छोटे।\n"

    /**
     * दूसरी आवाज़ (Gemini Live की अपनी / Gemini TTS) में कुछ नहीं जुड़ता: वहाँ टैग की ज़रूरत नहीं (कोड हटा देता है), Gemini अंक-समय
     * ख़ुद सही बोलता है, और "* / emoji नहीं" ऊपर DkAiStyle में पहले से है. Live का छोटा prompt 29,000 (टेस्ट: +120) से नीचे रहे.
     */
    const val DK_OTHER = ""

    /** JARVIS मोड: Supertonic हो तब भी कोई हँसी/साँस टैग नहीं */
    const val JARVIS_TAGS = "- Never write [laugh], [breath], [sigh] or any other bracket tag, emoji, *, - or **. Numbers and times in spoken words (500 = पांच सौ, 4:30 = साढ़े चार).\n"

    /** pure: कौन-सा हिस्सा (jarvis = JARVIS के नियम JarvisMode.block में ही) */
    fun prompt(jarvis: Boolean, st3: Boolean): String = when {
        jarvis -> ""
        st3 -> DK_ST3
        else -> DK_OTHER
    }
}
