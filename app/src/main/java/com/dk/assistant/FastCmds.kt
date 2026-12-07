package com.dk.assistant

import org.json.JSONObject

/**
 * 7 दिसंबर 2026 (मालिक: स्पीड, चरण 1c): ये कमांड बिना AI के सीधे -
 *  - "WhatsApp ऐप की सेटिंग खोलो" / "YouTube app info" = उसी ऐप का Android वाला App info पेज (app_settings)
 *  - "आखिरी नंबर पर कॉल करो" / "redial" = कॉल लिस्ट का सबसे नया नंबर (call_last)
 *  - "पहला वीडियो खोलो" / "पहला रिजल्ट खोलो" = सामने की स्क्रीन पर पहला नतीजा ([FirstPick], open_first)
 * (स्क्रॉल / वापस / "X पर टैप" पहले से [QuickCommands] / [OfflineCommands] में बिना AI हैं.)
 * Pure logic -> JVM test.
 */
object FastCmds {
    private fun a(type: String, vararg kv: Pair<String, Any>): JSONObject {
        val o = JSONObject().put("type", type); kv.forEach { o.put(it.first, it.second) }; return o
    }
    private fun has(t: String, w: List<String>) = w.any { t.contains(it) }

    fun parse(raw: String): QuickCommands.Quick? {
        val t = raw.lowercase().trim().trimEnd('।', '.', '!', '?').trim()
        if (t.length < 4) return null
        if (has(" $t ", listOf(" मत ", " mat ", "don't", " dont ", " do not ", "नहीं करना"))) return null
        appSettings(t)?.let { return it }
        callLast(t)?.let { return it }
        openFirst(t)?.let { return it }
        return null
    }

    // ---- "X ऐप की सेटिंग खोलो" (शब्द "ऐप / app" ज़रूरी - "कीबोर्ड की सेटिंग" पुराना फ़ोन-सेटिंग वाला रास्ता)
    private val APP_SET = Regex(
        "^(?:open\\s+)?(.{2,30}?)\\s+(?:ऐप|एप|app|application)\\s+(?:की|के|का|ki|ke|ka)?\\s*" +
            "(?:सेटिंग्स|सेटिंग्ज़|सेटिंग|settings|setting|इन्फो|इंफो|info|details|डिटेल्स)" +
            "(?:\\s+(?:खोलो|खोल दो|खोलिए|ओपन करो|ओपन कर दो|दिखाओ|open करो|open|kholo|khol do|पर जाओ|में जाओ))?$")
    private val APP_SET_EN = Regex("^open\\s+(?:the\\s+)?(?:app\\s+(?:settings|info)\\s+(?:of|for)\\s+)(.{2,30})$")

    private fun appSettings(t: String): QuickCommands.Quick? {
        val m = APP_SET.find(t)?.groupValues?.get(1) ?: APP_SET_EN.find(t)?.groupValues?.get(1) ?: return null
        val name = m.trim().removePrefix("मेरे ").removePrefix("मेरा ").removePrefix("my ").removePrefix("the ").trim()
        if (name.isBlank() || name.split(' ').size > 3) return null
        if (name in listOf("इस", "यह", "ये", "this", "डीके", "dk", "अपने", "अपना")) return null   // DK का अपना पेज = पुराना रास्ता
        return QuickCommands.Quick(a("app_settings", "name" to name), "")
    }

    // ---- आखिरी नंबर पर कॉल
    private val LAST = listOf("आखिरी नंबर", "आख़िरी नंबर", "अंतिम नंबर", "लास्ट नंबर", "last number", "last dialed", "last dialled",
        "पिछले नंबर", "पिछला नंबर", "जिसने अभी कॉल किया", "जिसका अभी कॉल आया", "जिसकी अभी कॉल आई", "last caller", "लास्ट कॉल वाले", "आखिरी कॉल वाले",
        "आख़िरी कॉल वाले", "redial", "री-डायल", "रीडायल", "दोबारा कॉल लगाओ", "फिर से कॉल लगाओ")
    private val CALL = listOf("कॉल", "call", "फोन", "फ़ोन", "phone", "लगाओ", "डायल", "dial")

    private fun callLast(t: String): QuickCommands.Quick? {
        if (!has(t, LAST)) return null
        if (!has(t, CALL) && !has(t, listOf("redial", "रीडायल", "री-डायल"))) return null
        if (has(t, listOf("मैसेज", "message", "sms", "एसएमएस", "व्हाट्सएप", "whatsapp", "दिखाओ", "show", "कौन", "who", "बताओ", "डिलीट", "delete"))) return null
        return QuickCommands.Quick(a("call_last"), "")
    }

    // ---- पहला वीडियो / नतीजा खोलो
    private val FIRST = listOf("पहला", "पहले", "पहली", "first", "top", "सबसे ऊपर वाला", "सबसे ऊपर वाली")
    private val RESULT = listOf("वीडियो", "video", "नतीजा", "नतीजे", "रिजल्ट", "रिज़ल्ट", "result", "आइटम", "item", "प्रोडक्ट", "product",
        "लिंक", "link", "गाना", "song", "पोस्ट", "post", "चैट", "chat", "ऑप्शन", "option")
    private val OPEN = listOf("खोलो", "खोल दो", "खोलिए", "ओपन", "open", "चलाओ", "चला दो", "play", "प्ले", "दबाओ", "टैप", "tap", "click", "क्लिक",
        "दिखाओ", "kholo", "chalao", "पर जाओ", "में जाओ")

    private fun openFirst(t: String): QuickCommands.Quick? {
        if (!has(t, FIRST) || !has(t, RESULT) || !has(t, OPEN)) return null
        // कार्ट / खरीद / भेजना / मिटाना = पक्की पहचान वाला पुराना रास्ता
        if (has(t, listOf("कार्ट", "cart", "खरीद", "buy", "order", "ऑर्डर", "भेज", "send", "डिलीट", "delete", "मिटा", "हटा", "सर्च", "search", "खोजो", "ढूँढ", "ढूंढ")))
            return null
        if (t.split(Regex("\\s+")).size > 7) return null
        return QuickCommands.Quick(a("open_first", "kind" to if (has(t, listOf("वीडियो", "video", "गाना", "song"))) "video" else "any"), "")
    }
}

/**
 * 7 दिसंबर 2026: सामने की स्क्रीन पर "पहला नतीजा" (ऊपर की search bar / tabs / chips नहीं, नीचे की nav bar नहीं).
 * चौड़ाई-ऊँचाई ठीक वाली, सबसे ऊपर की चीज़. न मिले = null (तब पहले जैसा AI एजेंट). Pure -> JVM test.
 */
object FirstPick {
    class Item(val id: Int, val cls: String, val text: String, val clickable: Boolean, val editable: Boolean,
               val left: Int, val top: Int, val right: Int, val bottom: Int)

    private val SKIP = listOf("search", "सर्च", "खोज", "home", "होम", "shorts", "subscriptions", "library", "you", "explore", "filter", "फ़िल्टर",
        "sort", "all", "सभी", "back", "navigate up", "more options", "menu", "cast", "notifications", "account", "voice search", "ad", "sponsored", "प्रायोजित")

    fun pick(items: List<Item>, w: Int, h: Int, video: Boolean): Item? {
        if (w <= 0 || h <= 0) return null
        val minW = (w * if (video) 0.5 else 0.45).toInt()
        val minH = (h * if (video) 0.08 else 0.045).toInt()
        return items.asSequence()
            .filter { it.clickable && !it.editable }
            .filter { it.top >= h * 0.14 && it.bottom <= h * 0.93 }
            .filter { it.right - it.left >= minW && it.bottom - it.top >= minH }
            .filter { it.cls.lowercase().let { c -> !c.contains("edittext") && !c.contains("tab") } }
            .filter { i -> val x = i.text.lowercase().trim(); SKIP.none { x == it || x.startsWith("$it ") && x.length < 20 } }
            .minWithOrNull(compareBy<Item>({ it.top }, { it.left }))
    }
}
