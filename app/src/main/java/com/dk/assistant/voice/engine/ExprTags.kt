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
    private val ANY = Regex("\\[(laugh|breath)]")

    /**
     * 3 दिसंबर 2026 (मालिक: "ठहराव, साँस, हल्की हँसी, आह - इंसान जैसी आवाज़, Gemini TTS और Gemini Live दोनों में"):
     * आवाज़ के सारे टैग - [short pause] [long pause] [breath] [chuckle] [sigh] [laugh], [ ] या < > दोनों तरह से लिखे हों.
     */
    private val VOCAL = Regex("\\s*[\\[<]\\s*(short pause|long pause|breath|chuckles?|sighs?|laugh(?:s|ing|ter)?)\\s*[\\]>]\\s*", RegexOption.IGNORE_CASE)

    /** टैग का एक नाम: short pause / long pause / breath / chuckle / sigh / laugh */
    private fun name(raw: String): String = raw.lowercase().trim().let {
        when {
            it.startsWith("chuckle") -> "chuckle"
            it.startsWith("sigh") -> "sigh"
            it.startsWith("laugh") -> "laugh"
            else -> it
        }
    }

    /** Gemini से आया जवाब -> Supertonic 3 (<laugh>, <breath> उसके अपने टैग; [ ] वह बोल देता). ठहराव/आह जैसे बाक़ी टैग हटते हैं (मालिक: Supertonic में सिर्फ़ ये दो) */
    fun toSt3(raw: String): String {
        val pre = if (raw.contains('<') || raw.contains('[')) raw.replace(VOCAL) { m ->
            when (name(m.groupValues[1])) { "laugh", "chuckle" -> " [laugh] "; "breath" -> " [breath] "; else -> " " }
        } else raw
        return sanitizeForSupertonic(pre).replace(ANY) { "<${it.groupValues[1]}>" }.replace(Regex("\\s+"), " ").trim()
    }

    /** दूसरी आवाज़ें (फ़ोन की, Live की) और चैट में दिखना: टैग पूरी तरह हटाओ */
    fun strip(raw0: String): String {
        val raw = dropSpoken(raw0)
        if (!raw.contains('[') && !raw.contains('<')) return raw
        return raw.replace(VOCAL, " ").replace(Regex(" {2,}"), " ").trim()
    }

    /**
     * 6 दिसंबर 2026 (मालिक: "बीच में शॉर्ट पॉज़, लॉन्ग पॉज़, ब्रीथ, फ्रेंडली - ये सब बोल रहा है").
     * जड़: Live हमेशा आवाज़ (AUDIO) वाला है, पर Gemini TTS चुनी हो तो उसे "[short pause] [breath]" लिखने के नियम जाते थे -
     * आवाज़ वाला मॉडल टैग लिख नहीं सकता, वह उनके नाम बोल देता था ("शॉर्ट पॉज़"), और वही लिखा-हुआ Gemini TTS फिर पढ़ता.
     * असली सुधार [forLiveAudio] (Live को टैग की जगह "असली ठहराव लो, नाम मत बोलो"); यह बचाव की जाली: बोले/लिखे टैग-नाम और
     * ब्रैकेट वाले मंच-निर्देश ([friendly], (softly), <warm>) हटाओ. [1], <3 और भाव-टैग [खुश] वैसे ही (उनके अपने काम हैं).
     */
    fun dropSpoken(raw: String): String {
        if (raw.isBlank()) return raw
        val t = raw.replace(SPOKEN, " ").replace(SPOKEN_EN, " ").replace(STAGE, " ")
        if (t == raw) return raw
        return t.replace(Regex("\\s+([,.।!?])"), "$1").replace(Regex("^[\\s,.।]+"), "").replace(Regex("\\s{2,}"), " ").trim()
    }

    private const val NUKTA_J = "(?:ज़|ज\u093C|ज)"
    /** हिंदी में बोले गए टैग-नाम (ब्रैकेट में हों या नहीं) - ये कभी असली टैग नहीं */
    private val SPOKEN = Regex(
        "[\\[<(]?\\s*(?:शॉर्ट\\s*पॉ$NUKTA_J|शार्ट\\s*पॉ$NUKTA_J|लॉन्ग\\s*पॉ$NUKTA_J|लोंग\\s*पॉ$NUKTA_J|लॉंग\\s*पॉ$NUKTA_J|ब्रीथ|ब्रेथ|चकल)\\s*[\\]>)]?\\s*[,.।]?")
    /** अंग्रेज़ी टैग-नाम बिना ब्रैकेट (\"ok short pause then\") - [short pause] / <short pause> असली टैग हैं, वे यहाँ नहीं हटते */
    private val SPOKEN_EN = Regex("(?<![\\[<\\p{L}])\\s*\\b(?:short|long)\\s+pause\\b(?!\\s*[\\]>])\\s*[,.]?", RegexOption.IGNORE_CASE)
    /** ब्रैकेट में मंच-निर्देश (आवाज़ के टैग [breath] / [short pause] नहीं - वे [VOCAL] के) */
    private val STAGE = Regex(
        "\\s*[\\[(<]\\s*(?:friendly|warm(?:ly)?|soft(?:ly)?|gently|gentle|cheerful(?:ly)?|happy|happily|sad(?:ly)?|calm(?:ly)?|excited(?:ly)?|" +
            "whisper(?:s|ing)?|smil(?:e|es|ing)|giggl(?:e|es|ing)|inhales?|exhales?|" +
            "फ्रेंडली|मुस्कुराते हुए|धीरे से|प्यार से)\\s*[\\])>]\\s*",
        RegexOption.IGNORE_CASE)

    /**
     * 6 दिसंबर 2026: Live का कनेक्शन हमेशा आवाज़ (AUDIO) वाला - वह टैग लिख नहीं सकता, नाम बोल देता है.
     * इसलिए Live के निर्देश में Gemini TTS / Supertonic वाले टैग-नियम की जगह [DK_LIVE] (असली ठहराव / साँस, नाम कभी नहीं).
     */
    fun forLiveAudio(prompt: String): String {
        var p = prompt
        if (p.contains(DK_GEMINI)) p = p.replace(DK_GEMINI, DK_LIVE)
        if (p.contains(DK_ST3)) p = p.replace(DK_ST3, DK_ST3_LIVE)
        return p
    }

    /** [DK_ST3] का Live वाला रूप: हँसी / साँस के टैग नहीं (Live बोल देता), बाक़ी वही */
    private val DK_ST3_LIVE: String by lazy {
        DK_ST3.replace(Regex("हँसी और साँस:[^\\n]*\\n"), "") + DK_LIVE
    }

    /**
     * 3 दिसंबर 2026 (मालिक): Gemini TTS के लिए असली आवाज़ वाले टैग - टैग बोले नहीं जाते, उनकी जगह ठहराव / साँस / हँसी / आह.
     * 3.8 मॉडल = `<short pause>` `<long pause>` `<breath>` `<chuckle>` `<sigh>` `<laugh>` (Google: नए मॉडल में < >).
     * पुराने मॉडल (3.1 / 2.5) = `[short pause]` `[long pause]` `[sigh]` `[laughing]`; साँस वहाँ नहीं - हटती है.
     * दो टैग साथ-साथ नहीं (पहला रहता है).
     */
    fun forTts(raw: String, v38: Boolean): String {
        if (!raw.contains('[') && !raw.contains('<')) return raw
        var t = raw.replace(VOCAL) { m ->
            val n = name(m.groupValues[1])
            val tag = if (v38) "<$n>" else when (n) {
                "short pause", "long pause", "sigh" -> "[$n]"
                "laugh", "chuckle" -> "[laughing]"
                else -> ""
            }
            if (tag.isEmpty()) " " else " $tag "
        }
        t = t.replace(Regex("([<\\[](?:short pause|long pause|breath|chuckle|sigh|laugh|laughing)[>\\]])(?:\\s*[<\\[](?:short pause|long pause|breath|chuckle|sigh|laugh|laughing)[>\\]])+"), "\$1")
        return t.replace(Regex("\\s+"), " ").trim()
    }

    /** टुकड़े में टैग के अलावा कुछ बोलने लायक है? (सिर्फ़ "[short pause]" वाला टुकड़ा TTS को न जाए) */
    fun hasWords(raw: String): Boolean = strip(raw).any { it.isLetterOrDigit() }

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

    /**
     * 3 दिसंबर 2026 (मालिक): Gemini TTS चालू हो तब - जवाब में आवाज़ के टैग (कोड इन्हें Gemini के असली ठहराव/साँस/हँसी/आह में बदलता है,
     * स्क्रीन और दूसरी आवाज़ों से हटाता है). भाषा / लहजा / स्वभाव के नियम पहले से ऊपर हैं - यहाँ सिर्फ़ टैग. छोटा (Live की 29,000 सीमा).
     */
    const val DK_GEMINI = "\nVOICE TAGS (Gemini TTS speaks your reply; these tags are never read aloud, they become real sounds): " +
        "[short pause] after a greeting or question, or before the key point (max 1-2 per paragraph); " +
        "[long pause] only when moving to a new topic (max 1); [breath] a light breath before a longer explanation or after a warm opening (max 1-2); " +
        "[chuckle] only at light, funny or warm moments, never in serious, sad or technical answers (max 1); [sigh] only for gentle empathy. " +
        "Use them sparingly and naturally, never two tags back-to-back, no other brackets. Commas, ... and -- also make soft pauses.\n"

    /** 3 दिसंबर 2026 (मालिक): Gemini Live की सीधी आवाज़ - टैग नहीं, वही चीज़ें अपनी असली आवाज़ से (छोटा, Live की 29,000 सीमा) */
    const val DK_LIVE = "\nVOCAL TOUCHES (direct voice, do them for real, never say or write their names): a light soft breath before a longer explanation; " +
        "a short pause after a greeting or question, or before the key point; a longer pause only when changing topic; a gentle chuckle only at light, warm moments; " +
        "a soft sigh for empathy. Sparingly, never two together, never over-acted.\n"

    /** pure: कौन-सा हिस्सा (jarvis = JARVIS के नियम JarvisMode.block में ही). gemini = Gemini TTS बोले, live = Gemini Live सीधी आवाज़ (3 दिसंबर 2026: छोटे Live निर्देश में भी यही पूरे नियम) */
    fun prompt(jarvis: Boolean, st3: Boolean, gemini: Boolean = false, live: Boolean = false): String = when {
        jarvis -> ""
        st3 -> DK_ST3
        gemini -> DK_GEMINI
        live -> DK_LIVE
        else -> DK_OTHER
    }
}
