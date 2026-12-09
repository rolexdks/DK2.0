package com.dk.assistant

/**
 * 9 दिसंबर 2026 (मालिक: "'चुप रहो' जैसे शब्द सुनते ही आवाज़ बनना और बजना तुरंत बंद, कोई जवाब नहीं, फिर वेक वर्ड सुनो"):
 *
 * चुप कराने वाली बात की pure पहचान (Android import नहीं -> JVM test). [match] सिर्फ़ छोटी, पूरी बात पर:
 * "चुप", "चुप रहो", "DK चुप हो जाओ", "shut up", "be quiet", "बोलना बंद करो", "मत बोलो", "खामोश".
 * नहीं: "चुप मत रहो" (उल्टा), "थोड़ी देर चुप रहो" (वह [SideTalk] का सुनने वाला मोड है), "बच्चे को चुप कराओ"
 * (किसी और की बात), "चुपचाप सुनो", लंबे वाक्य में कहीं "चुप".
 *
 * "रुको" / "stop" पहले जैसे ही रहते हैं ([LiveStop]: DK रुककर आपकी अगली बात सुनता है).
 */
object HushCmd {
    /** stopLive का why: [MicOffSay.line] इस पर कुछ नहीं बोलता */
    const val WHY = "चुप कराया: "
    /** एक ही "चुप" caption + Live के लिखे, दोनों से आए = एक बार */
    const val ONCE_MS = 2_500L

    private val SPLIT = Regex("[^\\p{L}\\p{M}\\p{N}]+")

    /** इनमें से कोई एक होना ज़रूरी */
    private val CORE = setOf("चुप", "chup", "chhup", "खामोश", "ख़ामोश", "khamosh", "khamoosh", "چپ", "خاموش", "quiet", "shush", "hush")
    /** बिना [CORE] के पूरे वाक्यांश */
    private val PHRASES = listOf("shut up", "stop talking", "बोलना बंद", "bolna band", "मत बोलो", "mat bolo", "बोलो मत", "bolo mat",
        "मत बोलिए", "मत बोलिये", "बोलना बंद करो", "مت بولو", "بولنا بند")
    /** चुप के साथ आने वाले शब्द (रहो / हो जाओ / करो) */
    private val HUSH_REST = setOf(
        "रहो", "रहिए", "रहिये", "रह", "हो", "जाओ", "जा", "जाइए", "जाइये", "कर", "करो", "करिए", "बैठो", "एकदम", "बिल्कुल", "बिलकुल",
        "raho", "rah", "rahiye", "ho", "jao", "ja", "jaiye", "kar", "karo", "baitho", "ekdam", "bilkul",
        "be", "shut", "up", "stop", "talking", "keep", "please", "बोलना", "बंद", "मत", "बोलो", "बोलिए", "बोलिये",
        "bolna", "band", "mat", "bolo", "رہو", "ہو", "جاؤ", "کرو", "مت", "بولو", "بولنا", "بند",
    )
    /** साथ में आ सकते भराव के शब्द (नाम, अरे, यार, अब...) */
    private val FILLER = setOf(
        "डीके", "dk", "deeke", "dike", "dee", "kay", "अरे", "यार", "अब", "अभी", "प्लीज़", "प्लीज", "ज़रा", "जरा", "बस", "ठीक", "है", "ओके",
        "तुम", "आप", "तू", "हे", "hey", "arey", "are", "yaar", "ab", "abhi", "plz", "pls", "zara", "jara", "bas", "ok", "okay", "theek",
        "tum", "aap", "now", "just", "you", "right", "अरे यार", "ارے", "یار", "اب", "ابھی",
    )
    /** उल्टा मतलब: "चुप मत रहो", "मत चुप हो", "चुप नहीं", "don't be quiet" */
    private val NEG = setOf("नहीं", "नही", "nahi", "nahin", "don", "dont", "not", "never", "نہیں")
    private val MAT = setOf("मत", "mat", "مت")
    /** किसी और को चुप कराना = आपकी बात, DK की नहीं */
    private val OTHER = setOf("कराओ", "करवाओ", "कराना", "karao", "karwao", "को", "ko", "उसे", "use", "उसको", "बच्चे", "him", "her", "them", "کو")

    fun words(t: String): List<String> = t.lowercase().split(SPLIT).filter { it.isNotBlank() }

    /**
     * यूज़र ने DK को चुप कराया? [wake] = आपके वेक वर्ड (नाम भी भराव गिना जाए: "जार्विस चुप").
     */
    fun match(raw: String, wake: List<String> = emptyList()): Boolean {
        val w = words(raw)
        if (w.isEmpty() || w.size > 7) return false
        if (SideTalk.parse(raw) == true) return false                 // "थोड़ी देर चुप रहो" = सुनने वाला मोड (पुराना फ़ीचर)
        if (w.any { it in NEG || it in OTHER }) return false
        val joined = " " + w.joinToString(" ") + " "
        val hasCore = w.any { it in CORE }
        val hasPhrase = PHRASES.any { joined.contains(" ${words(it).joinToString(" ")} ") }
        if (!hasCore && !hasPhrase) return false
        // "चुप मत रहो" / "मत चुप होना" = उल्टा (पर "मत बोलो" खुद चुप कराना है)
        if (hasCore) {
            val i = w.indexOfFirst { it in CORE }
            if (w.getOrNull(i + 1) in MAT || w.getOrNull(i - 1) in MAT) return false
        }
        val wakeW = wake.flatMap { words(it) }.toSet()
        return w.all { it in CORE || it in HUSH_REST || it in FILLER || it in wakeW }
    }

    /** एक ही "चुप" दोबारा (caption + Live का लिखा) - [ONCE_MS] में एक बार */
    fun fresh(lastAt: Long, now: Long): Boolean = lastAt <= 0L || now - lastAt !in 0 until ONCE_MS

    /**
     * DK अभी बोल रहा था ([dkNear]) और सुनी बात उसी की गूँज है ([echo]) = अपनी आवाज़ को हुक्म मत समझो.
     */
    fun act(raw: String, wake: List<String>, dkNear: Boolean, echo: Boolean): Boolean = match(raw, wake) && !(dkNear && echo)

    fun why(raw: String): String = WHY + raw.take(40)
}
