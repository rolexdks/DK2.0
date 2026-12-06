package com.dk.assistant

import org.json.JSONObject

/**
 * 6 दिसंबर 2026 (मालिक: "यूट्यूब खोलो और वहाँ जाकर पवन सिंह सर्च करो" -> IndicConformer ने लिखा "यूट्यूबॉलो",
 * "मैंने बोला ॉलो और जाकर पवन सिंह क" और सीधे रास्ते (LocalRouter) ने यही टूटा टेक्स्ट YouTube में खोज दिया).
 *
 * 1. [clean]: खोज-शब्द में से बोली की भरती ("मैंने बोला", "वहाँ जाकर", "खोलो", "सर्च करो", "और") और आख़िर का कटा टुकड़ा ("क") हटाओ.
 * 2. [bad]: बचा शब्द अधूरा / अजीब (खाली, 1-2 अक्षर, मात्रा से शुरू होता टुकड़ा, सिर्फ़ भरती) = सीधा काम नहीं, बात Gemini को.
 * 3. [guard]: LocalRouter के नतीजे में हर खोज वाले action पर 1 + 2.
 * 4. [settled]: "बोलना खत्म" पर caption का आख़िरी (पक्का) text आया या नहीं - नहीं आया तो खोज/ऐप वाला सीधा काम नहीं.
 * Pure (सिर्फ़ org.json) -> JVM test.
 */
object SearchWords {
    /** इन action में "query" खोज-शब्द है */
    val SEARCH_TYPES = setOf("youtube_search", "youtube_play", "shop_search", "app_search", "browser_search")

    /** बोली की भरती - पूरे शब्द/वाक्यांश हों तभी हटें (लंबे पहले) */
    private val JUNK = listOf(
        "मैंने बोला", "मैने बोला", "मैंने कहा", "मैने कहा", "मैं बोला", "मैं बोल रहा हूँ", "मैं बोल रहा हूं", "maine bola", "maine kaha",
        "वहाँ जाकर", "वहां जाकर", "वहा जाकर", "वहाँ जा के", "वहां जा के", "वहाँ पर", "वहां पर", "उसमें जाकर", "उसमे जाकर", "उस पर जाकर",
        "जाकर", "जा कर", "जा के", "जाके", "जाओ", "jakar", "ja kar", "jake", "वहाँ", "वहां", "वहा", "wahan", "waha", "vahan",
        "सर्च करो", "सर्च कर दो", "सर्च करिए", "सर्च करना", "सर्च करके", "सर्च", "search karo", "search kar do", "search",
        "खोलो", "खोल दो", "खोलिए", "खोल के", "खोलकर", "ओपन करो", "ओपन कर दो", "ओपन", "kholo", "khol do", "open",
        "ढूंढो", "ढूँढो", "ढूंढ दो", "ढूँढ दो", "खोजो", "खोज दो", "dhundo", "khojo",
        "करो", "कर दो", "करिए", "कीजिए", "करना", "करके", "karo", "kar do",
    ).sortedByDescending { it.length }

    /** ये सिर्फ़ शुरू / आख़िर में हटें - बीच में गाने / नाम का हिस्सा हो सकते हैं ("पवन सिंह और खेसारी") */
    private val EDGE = listOf("उसके बाद", "और", "फिर", "aur", "phir", "and", "then", "बोला", "बोलो", "कहा", "bola", "पर", "पे", "में", "मे")

    private val JUNK_RE = JUNK.map { Regex("(?i)(?<![\\p{L}\\p{M}])" + Regex.escape(it) + "(?![\\p{L}\\p{M}])") }

    /** आख़िर में अकेला 1 देवनागरी अक्षर, बिना मात्रा ("क") = कटा हुआ "करो" ("हो" / "है" जैसे पूरे शब्द नहीं) */
    private val CUT_TAIL = Regex("\\s+[\\u0915-\\u0939\\u0958-\\u095F]$")

    fun clean(q: String): String {
        // लिंक / डोमेन ("https://example.com/abc", "youtube.com") जैसा है वैसा
        if (q.contains("://") || Regex("""^\S+\.[a-z]{2,}(/\S*)?$""", RegexOption.IGNORE_CASE).matches(q.trim())) return q.trim()
        var s = " " + q.replace(Regex("""[,।!?]+|\.(?=\s|$)"""), " ") + " "
        repeat(2) { JUNK_RE.forEach { re -> s = re.replace(s, " ") } }
        s = s.replace(Regex("\\s+"), " ").trim()
        repeat(3) {
            s = CUT_TAIL.replace(s, "").trim()
            for (e in EDGE) {
                if (s.equals(e, true)) s = ""
                if (s.startsWith("$e ", true)) s = s.substring(e.length).trim()
                if (s.endsWith(" $e", true)) s = s.dropLast(e.length).trim()
            }
        }
        return s
    }

    /** असली अक्षर (मात्रा/चिह्न नहीं) कितने */
    private fun letters(s: String) = s.count { Character.isLetterOrDigit(it) && Character.getType(it) != Character.NON_SPACING_MARK.toInt() && Character.getType(it) != Character.COMBINING_SPACING_MARK.toInt() }

    /** टुकड़ा मात्रा / चिह्न से शुरू (\"ॉलो\") = आधा सुना शब्द */
    private fun startsWithMark(w: String): Boolean = w.isNotEmpty() && Character.getType(w[0]).let { it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt() }

    /** खोज-शब्द अधूरा / अजीब = true (तब सीधा काम नहीं) */
    fun bad(q: String): Boolean {
        val t = q.trim()
        if (letters(t) < 2 || t.length < 3) return true      // "क" / "जू" = कटा; "जूते" (2 व्यंजन + मात्रा) ठीक
        val words = t.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.any { startsWithMark(it) }) return true
        // ज़्यादातर टुकड़े अकेला 1 अक्षर (बिना मात्रा - "है" / "की" जैसे पूरे शब्द नहीं) = कटा-फटा
        if (words.size >= 2 && words.count { it.length == 1 } * 2 >= words.size) return true
        return false
    }

    /** null = यह खोज सीधे मत करो (Gemini को दो); वरना साफ़ खोज-शब्द वाला action (उसी object में) */
    fun fixAction(a: JSONObject): Boolean {
        if (a.optString("type") !in SEARCH_TYPES) return true
        val raw = a.optString("query")
        val c = clean(raw)
        if (bad(c)) return false
        a.put("query", c)
        return true
    }

    /** पूरा सीधा काम (एक या कई कदम) जाँचो. false = कोई खोज अधूरी है - पूरी बात Gemini को */
    fun guard(q: QuickCommands.Quick?): Boolean {
        val act = q?.action ?: return true
        if (act.optString("type") == "steps") {
            val arr = act.optJSONArray("steps") ?: return true
            for (i in 0 until arr.length()) if (!fixAction(arr.optJSONObject(i) ?: continue)) return false
            return true
        }
        return fixAction(act)
    }

    // ------------------------------------------------------------------ caption का पक्का text

    /** "बोलना खत्म" के बाद caption के पक्के (final) text का इतना और इंतज़ार */
    const val FINAL_WAIT_MS = 1_200L
    const val FINAL_POLL_MS = 100L

    /**
     * 6 दिसंबर 2026: पक्का text न आए तब Gemini को सिर्फ़ खोज वाला काम (कटा खोज-शब्द ही असली ख़तरा था).
     * ऐप खोलना / बंद करना / होम / आवाज़ = फ़ोन ही तुरंत करे (उसका अपना 700 ms ठहराव [LiveFast.settleMs] काफ़ी).
     */
    fun holdForFinal(a: JSONObject): Boolean {
        if (a.optString("type") in SEARCH_TYPES) return true
        val arr = a.optJSONArray("steps") ?: return false
        for (i in 0 until arr.length()) if (arr.optJSONObject(i)?.optString("type") in SEARCH_TYPES) return true
        return false
    }

    /** caption का अभी का text = आख़िरी पक्का text? */
    fun settled(cur: String, capFinal: String): Boolean = cur.isNotBlank() && cur.trim() == capFinal.trim()
}

/**
 * 6 दिसंबर 2026 (मालिक: लॉग "Gemini ने सुना पर जवाब शुरू नहीं किया" = DK चुप): 3-4 सेकंड में अपने-आप फिर से कोशिश
 * (वही बात text में) और DK खुद बोले "एक सेकंड, फिर देखता हूँ". बचाव-text बंद हो तब भी [GAP_MS] में एक बार.
 */
object StallRetry {
    const val GAP_MS = 20_000L
    /** फ़ोन का तेज़ काम इतनी देर पहले हुआ हो तब भी "अटका" नहीं ([busy]) */
    const val BUSY_MS = 15_000L

    /** 6 दिसंबर 2026: फ़ोन खुद काम कर रहा (तेज़ रास्ता / tool / WORKING) या [BUSY_MS] में किया = Gemini अटका नहीं, दोबारा मत भेजो */
    fun busy(fastRunning: Boolean, toolsRunning: Boolean, working: Boolean, lastFastOkAt: Long, now: Long): Boolean =
        fastRunning || toolsRunning || working || (lastFastOkAt > 0L && now - lastFastOkAt in 0 until BUSY_MS)
    const val LINE_M = "एक सेकंड, फिर देखता हूँ।"
    const val LINE_F = "एक सेकंड, फिर देखती हूँ।"
    fun line(female: Boolean) = if (female) LINE_F else LINE_M
    fun ok(now: Long, lastAt: Long): Boolean = lastAt <= 0L || now - lastAt >= GAP_MS
}
