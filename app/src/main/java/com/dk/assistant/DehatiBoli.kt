package com.dk.assistant

import android.content.Context

/**
 * 21 दिसंबर 2026 (मालिक: "DK को और नेचुरल बनाओ, लोगों से जुड़ने वाला, हमदर्द. इंसान जैसे बीच-बीच में रुककर, साँस लेकर,
 * कभी हल्की मुस्कान के साथ, दुख में थोड़ा दुखी होकर बोले. भाषा एकदम गाँव-देहात की आम बोलचाल वाली हिंदी -
 * किताबी भाषा का एक भी शब्द नहीं. और एक ही जवाब दोबारा नहीं - जब तक यूज़र खुद 'दोबारा बोलो' न कहे").
 *
 * दो हिस्से:
 * 1. [RULE] - Live के मुख्य निर्देश में (आख़िर के पास, ताकि पहले के स्टाइल नियमों पर भारी पड़े).
 * 2. [plain] - अलग आवाज़ इंजन (Gemini TTS / ऑफ़लाइन) बोलने से पहले बचे-खुचे किताबी शब्द आम बोलचाल वाले शब्दों से बदलता है.
 *    सिर्फ़ पूरे शब्द, सिर्फ़ ऐसे बदलाव जिनसे वाक्य का व्याकरण नहीं बिगड़ता.
 * Pure (Android सिर्फ़ [note] में) -> JVM test.
 */
object DehatiBoli {
    const val RULE = "\n\nDESI BOLI (overrides earlier style in Hindi): plain everyday village/home Hindi, caring like family." +
        " ZERO bookish words (मदद not सहायता). " +
        "Human: short lines, small pauses, soft breath; light moment = gentle smile; " +
        "sad user = slower, softer, sad tone, comfort first. " +
        "Say each thing ONCE, never repeat (even after reconnect) unless user asks दोबारा. " +
        "Normal talk = answer at once, no tool."

    /** JARVIS (अंग्रेज़ी / अलग अंदाज़) में नहीं - वहाँ उसके अपने नियम */
    fun note(c: Context): String = if (try { JarvisMode.on(c) } catch (_: Exception) { false }) "" else RULE

    /** किताबी -> आम बोलचाल. लंबे वाक्यांश पहले (ताकि "वास्तव में" पहले बदले, अकेला शब्द बाद में) */
    val SWAPS: List<Pair<String, String>> = listOf(
        "वर्तमान में" to "अभी", "वास्तव में" to "सच में", "निश्चित रूप से" to "पक्का", "क्षमा कीजिए" to "माफ़ करना", "क्षमा करें" to "माफ़ करना",
        "कृपया" to "ज़रा", "धन्यवाद" to "शुक्रिया", "सहायता" to "मदद", "प्रश्न" to "सवाल", "समस्या" to "दिक्कत",
        "समस्याएँ" to "दिक्कतें", "आवश्यकता" to "ज़रूरत", "आवश्यक" to "ज़रूरी", "परंतु" to "पर", "परन्तु" to "पर", "किंतु" to "लेकिन",
        "किन्तु" to "लेकिन", "एवं" to "और", "तथा" to "और", "यदि" to "अगर", "अत्यंत" to "बहुत", "अत्यधिक" to "बहुत ज़्यादा",
        "शीघ्र" to "जल्दी", "प्रतीक्षा" to "इंतज़ार", "संभवतः" to "शायद", "संभवत:" to "शायद", "केवल" to "बस", "प्रयास" to "कोशिश",
        "पश्चात" to "बाद", "उपरांत" to "बाद", "प्रत्येक" to "हर", "संपूर्ण" to "पूरा", "सम्पूर्ण" to "पूरा", "उचित" to "ठीक",
        "प्रसन्न" to "खुश", "प्रसन्नता" to "खुशी", "मित्र" to "दोस्त", "भोजन" to "खाना", "स्वास्थ्य" to "सेहत", "चिंता" to "फिकर",
        "अवश्य" to "ज़रूर", "तत्काल" to "तुरंत", "अनुमति" to "इजाज़त", "सूचना" to "खबर", "कठिन" to "मुश्किल", "सरल" to "आसान",
    )

    private val compiled: List<Pair<Regex, String>> by lazy {
        SWAPS.map { (from, to) -> Regex("(?<![\\p{L}\\p{M}])" + Regex.escape(from) + "(?![\\p{L}\\p{M}])") to to }
    }

    /** बोलने से पहले: किताबी शब्द आम बोलचाल वाले (पूरे शब्द ही; "चिंताजनक" जैसे लंबे शब्द नहीं छूते. "उत्तर" नहीं बदलते - वह दिशा / उत्तर प्रदेश भी है) */
    fun plain(text: String): String {
        if (text.isBlank()) return text
        var t = text
        for ((re, to) in compiled) if (t.contains(re)) t = t.replace(re, to)
        return t
    }
}
