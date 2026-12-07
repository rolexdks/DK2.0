package com.dk.assistant

/**
 * 6 दिसंबर 2026 (मालिक: "YouTube क्लोज कर दो" / "बैकग्राउंड हटा दो" - टाइम लग रहा, हुआ भी नहीं).
 * जड़: (1) "बैकग्राउंड" में "बैक" है - QuickCommands इसे Back बटन मान लेता था; (2) "X बंद करो" का कोई सीधा काम नहीं था,
 * तो "होम पे आओ और YouTube बंद करो" का दूसरा हिस्सा धीमे AI एजेंट को जाता था. ये दोनों अब यहीं पहचाने जाते हैं (बिना AI).
 */
object AppClose {
    private val BG = listOf("बैकग्राउंड", "बैक ग्राउंड", "background", "रीसेंट", "रिसेंट", "recent", "पीछे के ऐप", "पीछे चल रहे", "पीछे खुले")
    private val CLEAR = listOf("हटा", "साफ", "साफ़", "क्लियर", "क्लीयर", "clear", "बंद", "close", "क्लोज", "खाली", "kill", "मिटा", "remove",
        "hata", "saaf", "saf kar", "band", "khali", "clean", "क्लीन")   // 7 दिसंबर 2026: रोमन में आई बात ("background apps hata do")

    /** "बैकग्राउंड हटा दो" / "रीसेंट ऐप क्लियर करो" / "close all background apps" = सारे ऐप हटाओ */
    fun clearAll(t: String): Boolean = BG.any { t.contains(it) } && CLEAR.any { t.contains(it) }

    /** "बैकग्राउंड" जैसा शब्द - Back बटन नहीं */
    fun isBackground(t: String): Boolean = BG.take(3).any { t.contains(it) }

    private val TAIL = "(?:\\s+(?:करो|कर\\s+दो|करदो|कर\\s+दीजिए|कीजिए|करिए|करना|कर\\s+देना|कर))?(?:\\s+(?:दो|दे|देना))?"
    private val P_END = Regex("^(.+?)(?:\\s+(?:ऐप|app|एप))?(?:\\s+(?:को|का|वाला|वाले))?\\s+(?:बंद|क्लोज|close)$TAIL$")
    private val P_START = Regex("^(?:close|क्लोज)\\s+(.+?)(?:\\s+(?:ऐप|app|एप))?(?:\\s+(?:करो|कर\\s+दो))?$")
    private val NOT_APP = listOf("टॉर्च", "torch", "लाइट", "light", "फ्लैश", "flash", "बत्ती", "आवाज", "आवाज़", "वॉल्यूम", "volume", "साउंड", "sound",
        "गाना", "गाने", "song", "वीडियो", "video", "म्यूज़िक", "म्यूजिक", "music", "स्क्रीन", "screen", "फ़ोन", "फोन", "phone", "मोबाइल", "mobile",
        "नेट", "net", "डेटा", "data", "वाईफाई", "wifi", "ब्लूटूथ", "bluetooth", "हॉटस्पॉट", "hotspot", "लोकेशन", "location", "gps", "जीपीएस",
        "अलार्म", "alarm", "टाइमर", "timer", "रिंग", "माइक", "mic", "मोड", "mode", "लॉक", "lock", "नोटिफिकेशन", "notification", "बात", "बोलना",
        "सुनना", "तुम", "आप", "डीके", "dk", "रोटेट", "rotate", "dnd", "स्पीकर", "speaker", "कॉल", "call", "बैकग्राउंड", "background", "रीसेंट", "recent",
        "दरवाज", "पंखा", "fan", "एसी", "टीवी", "tv")
    private val PRONOUN = setOf("इसे", "इसको", "ये", "यह", "इस", "उसे", "उसको", "वो", "ऐप", "app", "एप", "सब", "सारे", "सभी", "all")

    /** "YouTube बंद करो" / "यूट्यूब क्लोज कर दो" / "close YouTube" = उसी ऐप का नाम (null = नाम वाला ऐप-बंद नहीं) */
    fun name(t0: String): String? {
        val t = t0.trim().lowercase()
        val m = P_START.find(t) ?: P_END.find(t) ?: return null
        val n = m.groupValues[1].trim().removePrefix("ये ").removePrefix("यह ").removePrefix("इस ").trim()
        if (n.isBlank() || n in PRONOUN || n.split(' ').size > 3) return null
        if (n.split(' ').any { w -> NOT_APP.any { w == it || (it.length >= 4 && w.startsWith(it) && !w.matches(Regex("[a-z]+"))) } }) return null   // पूरा शब्द ("netflix" / "phonepe" ऐप हैं)
        return n
    }
}
