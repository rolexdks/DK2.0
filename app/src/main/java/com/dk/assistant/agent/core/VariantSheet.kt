package com.dk.assistant.agent.core

/**
 * 1 जनवरी 2027 (मालिक: "Blinkit में ADD पर टैप किया, पर उसमें 3 साइज़ आते हैं - सिंगल, ट्रिपल, 6 पैक. एक ही बार टैप करके
 * बोल दिया 'कार्ट में ऐड हो गया'. अगली स्क्रीन पर आगे भी ADD का ऑप्शन आ रहा है, वो नहीं देखा"):
 * ADD के बाद साइज़ / पैक चुनने वाली खिड़की (bottom sheet) = उसी प्रोडक्ट के कई कार्ड, हर एक का अपना ADD, मात्रा अलग.
 * यहाँ: खिड़की पहचानो ([rows]), मालिक ने जो माँगा वही पंक्ति चुनो ([choose]), और उसी पंक्ति पर "− 1 +" / कार्ट की
 * गिनती बढ़ी तभी "जुड़ गया" ([added]). कोई ऐप / प्रोडक्ट का नाम नहीं - सिर्फ़ UI के आम शब्द. pure (JVM test).
 */
object VariantSheet {
    private fun toks(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.length >= 3 && !it.all(Char::isDigit) }

    private fun sameProduct(a: String, b: String): Boolean {
        val x = toks(a); val y = toks(b)
        if (x.isEmpty() || y.isEmpty()) return a.isNotBlank() && a.equals(b, true)
        return x.count { w -> y.any { it == w || (w.length >= 4 && it.startsWith(w)) } } >= minOf(2, x.size)
    }

    private fun key(c: ShopCards.Card) = c.name.lowercase().trim() + "|" + c.qty.lowercase().trim()

    /**
     * ADD के बाद की स्क्रीन पर साइज़ वाली खिड़की खुली? = उसी प्रोडक्ट के 2+ नए कार्ड (ADD या "− n +" के साथ), मात्रा अलग-अलग.
     * खाली = खिड़की नहीं (सामान्य नतीजे वाली सूची).
     */
    fun rows(tapped: ShopCards.Card, before: List<ShopCards.Card>, after: List<ShopCards.Card>): List<ShopCards.Card> {
        val same = after.filter { (it.addId != null || it.stepper) && (sameProduct(tapped.name, it.name) || it.name.isBlank()) }
        // नया = पहले इसी नाम+मात्रा का कार्ड इसी जगह नहीं था (खिड़की ऊपर से आई / स्क्रीन बदली)
        val pool = same.filter { c -> before.none { b -> key(b) == key(c) && kotlin.math.abs(b.t - c.t) < 30 && kotlin.math.abs(b.l - c.l) < 30 } }
        if (pool.size < 2) return emptyList()
        if (pool.map { packOf(it) to it.qty.lowercase().replace(" ", "") }.toSet().size < 2) return emptyList()
        return pool.sortedBy { it.t }
    }

    private val PACK = listOf(
        Regex("(?i)\\b(\\d{1,2})\\s?[x×]\\s?\\d"),          // "4 x 250 ml"
        Regex("(?i)pack\\s+of\\s+(\\d{1,2})"),             // "Pack of 6"
        Regex("(?i)\\b(\\d{1,2})\\s?(?:pcs?|pieces?|units?|cans?|bottles?|packs?)\\b"),
        Regex("(\\d{1,2})\\s?(?:पीस|पैक|कैन|बोतल)"),
    )

    /** पंक्ति में कितने पीस (\"4 x 250 ml\" = 4, \"Pack of 6\" = 6, बाकी = 1) */
    fun packOf(c: ShopCards.Card): Int {
        val s = c.qty + " " + c.name
        for (r in PACK) r.find(s)?.groupValues?.get(1)?.toIntOrNull()?.let { if (it in 1..48) return it }
        return 1
    }

    private val WORD_N = listOf(
        1 to Regex("(?i)सिंगल|single|\\bone\\b|एक\\s*(?:ही\\s*)?(?:पीस|कैन|बोतल|पैकेट|पैक|वाला|वाली)|1\\s*(?:पीस|piece|pc|can)"),
        2 to Regex("(?i)डबल|double|\\btwo\\b|दो\\s*(?:पीस|कैन|बोतल|पैक|वाला)|pack\\s+of\\s+2|2\\s*(?:पीस|पैक|pack|pcs?|cans?)"),
        3 to Regex("(?i)ट्रिपल|triple|\\bthree\\b|तीन\\s*(?:पीस|कैन|बोतल|पैक|वाला)?|pack\\s+of\\s+3|3\\s*(?:पीस|पैक|pack|pcs?|cans?)"),
        4 to Regex("(?i)\\bfour\\b|चार\\s*(?:पीस|कैन|बोतल|पैक|वाला)|pack\\s+of\\s+4|4\\s*(?:पीस|पैक|pack|pcs?|cans?)"),
        6 to Regex("(?i)\\bsix\\b|सिक्स|छह|छः|छे\\s*(?:पीस|पैक)|pack\\s+of\\s+6|6\\s*(?:पीस|पैक|pack|pcs?|cans?)"),
        12 to Regex("(?i)\\btwelve\\b|बारह|pack\\s+of\\s+12|12\\s*(?:पीस|पैक|pack|pcs?|cans?)"),
    )

    /** मालिक ने कितने पीस वाला पैक माँगा (\"सिंगल\" = 1, \"6 पैक\" = 6); न बोला = null. pure */
    fun wantPack(goal: String): Int? = WORD_N.firstOrNull { it.second.containsMatchIn(goal) }?.first

    private val SIZE = Regex("(?i)(\\d+(?:\\.\\d+)?)\\s?(ml|l|ltr|litre|liter|g|gm|kg|मिली|लीटर|ग्राम|किलो)\\b")

    private fun sizeOf(s: String): String? = SIZE.find(s)?.let { m ->
        val u = when (m.groupValues[2].lowercase()) { "मिली" -> "ml"; "लीटर", "ltr", "litre", "liter" -> "l"; "ग्राम", "gm" -> "g"; "किलो" -> "kg"; else -> m.groupValues[2].lowercase() }
        m.groupValues[1].trimEnd('0').trimEnd('.') + u
    }

    /**
     * मालिक के शब्दों से सही पंक्ति: बोला गया पैक (सिंगल / ट्रिपल / 6 पैक) + बोला गया साइज़ (250 ml);
     * कुछ न बोला = सबसे छोटा पैक (1 पीस), फिर सबसे सस्ता. pure
     */
    fun choose(rows: List<ShopCards.Card>, goal: String): ShopCards.Card? {
        if (rows.isEmpty()) return null
        val ok = rows.filter { it.addId != null }.ifEmpty { rows }
        val n = wantPack(goal)
        val size = sizeOf(goal)
        fun score(c: ShopCards.Card): Int {
            var s = 0
            val p = packOf(c)
            if (n != null) s += if (p == n) 10 else -kotlin.math.abs(p - n)
            else s += if (p == 1) 3 else 0
            if (size != null && sizeOf(c.qty + " " + c.name) == size) s += 6
            return s
        }
        return ok.sortedWith(compareByDescending<ShopCards.Card> { score(it) }.thenBy { it.price ?: Int.MAX_VALUE }.thenBy { it.t }).first()
    }

    /** उसी पंक्ति पर अब "− 1 +" है, या कार्ट की गिनती बढ़ी = सच में जुड़ा */
    fun added(row: ShopCards.Card, after: List<ShopCards.Card>, cartBefore: Int, cartAfter: Int): Boolean {
        val now = after.firstOrNull { key(it) == key(row) } ?: after.firstOrNull { kotlin.math.abs(it.t - row.t) < 40 && kotlin.math.abs(it.l - row.l) < 40 }
        return (now != null && now.stepper && !row.stepper) || cartAfter > cartBefore
    }

    /** पंक्ति का छोटा नाम बोलने के लिए: "250 ml (1 पीस) ₹125" */
    fun label(c: ShopCards.Card): String {
        val p = packOf(c)
        return listOfNotNull(c.qty.ifBlank { null }, if (p > 1 && !c.qty.contains(Regex("[x×]"))) "$p पीस" else null,
            c.price?.let { ShopCards.rupee(it) }).joinToString(" ").ifBlank { c.name.take(40) }
    }
}
