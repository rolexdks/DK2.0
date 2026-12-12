package com.dk.assistant.dk2kb

/**
 * 11 दिसंबर 2026 (मालिक: "DK कीबोर्ड 2 - पुराना मेटल टाइपराइटर"): चाबियाँ, पन्ने और उनकी जगह (geometry).
 * DK कीबोर्ड 1 (typewriter पैकेज) से अलग - उसकी कोई फ़ाइल नहीं छूती. Android import नहीं -> JVM test.
 *
 * - हर लेआउट 10 "खाने" चौड़ा: अंग्रेज़ी, हिंदी, मराठी - तीनों में चाबी का आकार एक जैसा.
 * - पंक्ति 3: बाएँ चौड़ी ⇧, 7 अक्षर, दाएँ चौड़ी लाल ⌫. पंक्ति 4: 123, ☺, आधी चौड़ाई की स्पेसबार, ↵.
 * - अंक वाला पन्ना: बाएँ 3x4 अंक पैड, साथ में - + , . की कतार, दाएँ ABC / स्पेस / लाल ⌫ / ↵ (सब अंडाकार).
 */
enum class K2Kind { LETTER, SHIFT, DELETE, NUM, ABC, EMOJI, SPACE, ENTER }

data class K2Key(
    val label: String,
    val kind: K2Kind = K2Kind.LETTER,
    /** लिखा जाए (खाली = label) */
    val out: String = "",
    /** चौड़ाई (खानों में) */
    val w: Float = 1f,
    val alts: List<String> = emptyList(),
    /** अंक पन्ने की चाबियाँ हमेशा अंडाकार */
    val oval: Boolean = false,
) {
    val text: String get() = out.ifEmpty { label }
    val round: Boolean get() = !oval && w <= 1.05f
    /** चाबी दबाने पर अक्षर / चिह्न लिखा जाता है */
    val types: Boolean get() = kind == K2Kind.LETTER
}

enum class K2Lang(val id: String, val title: String, val speech: String) {
    EN("en", "English", "en-IN"),
    HI("hi", "हिंदी", "hi-IN"),
    MR("mr", "मराठी", "mr-IN");

    val latin: Boolean get() = this == EN

    companion object {
        fun of(id: String?): K2Lang = values().firstOrNull { it.id == id } ?: EN
        fun next(l: K2Lang): K2Lang = values()[(l.ordinal + 1) % values().size]
    }
}

enum class K2Page { LETTERS, NUMBERS }

object Dk2Layout {
    const val UNITS = 10f
    /** ऊपर के मैकेनिज़्म में टाइप-बार */
    const val TYPEBARS = 17

    private fun row(s: String, alts: Map<String, List<String>> = emptyMap()): List<K2Key> =
        s.split(' ').filter { it.isNotEmpty() }.map { K2Key(it, alts = alts[it].orEmpty()) }

    private val EN_ALTS: Map<String, List<String>> = mapOf(
        "q" to listOf("1"), "w" to listOf("2"), "e" to listOf("3", "é", "è", "€"), "r" to listOf("4", "₹"), "t" to listOf("5"),
        "y" to listOf("6"), "u" to listOf("7", "ü"), "i" to listOf("8"), "o" to listOf("9", "ö"), "p" to listOf("0"),
        "a" to listOf("@", "á"), "s" to listOf("#", "$"), "d" to listOf("&"), "f" to listOf("*"), "g" to listOf("-"), "h" to listOf("+"),
        "j" to listOf("("), "k" to listOf(")"), "l" to listOf("'"), "z" to listOf("_"), "x" to listOf("\""), "c" to listOf(":"),
        "v" to listOf(";"), "b" to listOf("!"), "n" to listOf("?"), "m" to listOf("/", ",", "."),
    )

    private val HI_ALTS: Map<String, List<String>> = mapOf(
        "ा" to listOf("ॉ"), "ि" to listOf("ृ"), "ु" to listOf("ृ"), "ू" to listOf("ृ"), "े" to listOf("ॅ"), "ो" to listOf("ौ", "ॉ"),
        "ै" to listOf("ौ"), "ं" to listOf("ँ", "ः"), "्" to listOf("़", "।"), "क" to listOf("क़", "क्ष"), "ग" to listOf("ग़", "ङ"),
        "ज" to listOf("ज़", "ज्ञ", "ञ"), "ड" to listOf("ड़"), "त" to listOf("त्र", "त्त"), "द" to listOf("द्ध", "द्व"), "न" to listOf("ण", "ञ"),
        "प" to listOf("प्र"), "र" to listOf("र्", "ऋ"), "ल" to listOf("ळ"), "स" to listOf("स्त", "श्र"), "उ" to listOf("ऊ"), "ए" to listOf("ऐ"),
        "ओ" to listOf("औ"), "इ" to listOf("ई"), "ढ" to listOf("ढ़"), "फ" to listOf("फ़"),
    )

    /** emoji चाबी लंबा दबाओ = विराम चिह्न */
    val PUNCT = listOf(",", ".", "?", "!", "'", "\"", ":", ";", "-", "।")

    private fun third(keys: List<K2Key>): List<K2Key> =
        listOf(K2Key("⇧", K2Kind.SHIFT, w = 1.5f)) + keys + K2Key("⌫", K2Kind.DELETE, w = 1.5f)

    fun bottom(): List<K2Key> = listOf(
        K2Key("123", K2Kind.NUM, w = 1.5f),
        K2Key("☺", K2Kind.EMOJI, alts = PUNCT),
        K2Key(" ", K2Kind.SPACE, w = 5f),
        K2Key("↵", K2Kind.ENTER, w = 2.5f),
    )

    fun english(shifted: Boolean): List<List<K2Key>> {
        val r = listOf(row("q w e r t y u i o p", EN_ALTS), row("a s d f g h j k l", EN_ALTS), third(row("z x c v b n m", EN_ALTS)))
        return if (!shifted) r else r.map { l -> l.map { k -> if (k.kind != K2Kind.LETTER) k else k.copy(label = k.label.uppercase(), alts = k.alts.map { it.uppercase() }) } }
    }

    /**
     * हिंदी / मराठी: अंग्रेज़ी जितनी बड़ी चाबियाँ (10-10-7). बिना ⇧ = मात्राएँ + आम व्यंजन, ⇧ = स्वर + महाप्राण + बाकी.
     * जो अक्षर यहाँ नहीं (ऊ ऐ औ ण ...) वह लंबा दबाने पर ([K2Key.alts]).
     */
    fun devanagari(shifted: Boolean, marathi: Boolean): List<List<K2Key>> = if (!shifted) listOf(
        row("ा ि ी ु ू े ै ो ं ्", HI_ALTS),
        row("क ख ग च ज ट ड त द न", HI_ALTS),
        third(row("प ब म य र ल स", HI_ALTS)),
    ) else listOf(
        row("अ आ इ ई उ ए ओ ऋ ँ ः", HI_ALTS),
        row("घ छ झ ठ ढ थ ध फ भ ण", HI_ALTS),
        third(row(if (marathi) "व श ष ह ळ क्ष ज्ञ" else "व श ष ह क्ष त्र ज्ञ", HI_ALTS)),
    )

    fun numbers(): List<List<K2Key>> {
        fun n(s: String, alts: List<String> = emptyList()) = K2Key(s, w = 1.5f, oval = true, alts = alts)
        fun p(s: String, out: String = "", alts: List<String> = emptyList()) = K2Key(s, out = out, w = 1.1f, oval = true, alts = alts)
        return listOf(
            listOf(n("1"), n("2"), n("3"), p("−", "-", listOf("_", "–", "—")), K2Key("ABC", K2Kind.ABC, w = 4.4f, oval = true)),
            listOf(n("4"), n("5"), n("6"), p("+", alts = listOf("=", "×", "÷", "%")), K2Key("space", K2Kind.SPACE, out = " ", w = 4.4f, oval = true)),
            listOf(n("7"), n("8"), n("9"), p(",", alts = listOf(";", ":", "/")), K2Key("⌫", K2Kind.DELETE, w = 4.4f, oval = true)),
            listOf(n("*", listOf("(", ")", "@", "&")), n("0", listOf("₹", "$")), n("#", listOf("/", "\\", "~")), p(".", alts = listOf("?", "!", "'", "\"")),
                K2Key("↵", K2Kind.ENTER, w = 4.4f, oval = true)),
        )
    }

    fun rows(lang: K2Lang, page: K2Page, shifted: Boolean): List<List<K2Key>> = when (page) {
        K2Page.NUMBERS -> numbers()
        K2Page.LETTERS -> (if (lang.latin) english(shifted) else devanagari(shifted, lang == K2Lang.MR)) + listOf(bottom())
    }
}

/** एक चाबी की स्क्रीन पर जगह (px). [slot] = छूने का पूरा खाना (बीच में कोई मरी जगह नहीं) */
data class K2Cell(
    val key: K2Key,
    val row: Int,
    val col: Int,
    val cx: Float,
    val cy: Float,
    val w: Float,
    val h: Float,
    val slotL: Float,
    val slotR: Float,
    val slotT: Float,
    val slotB: Float,
    /** ऊपर वाली कौन-सी टाइप-बार (0..15) इस चाबी से जुड़ी */
    val bar: Int,
) {
    val left get() = cx - w / 2
    val right get() = cx + w / 2
    val top get() = cy - h / 2
    val bottom get() = cy + h / 2
}

/**
 * पूरे कीबोर्ड का नक्शा. ऊपर से नीचे: पट्टी [barH] -> मैकेनिज़्म [mechH] -> चाबियाँ (हर पंक्ति [rowH]) -> नीचे का आधार [baseH]
 * (बीच में स्पेसबार के नीचे स्प्रिंग, बाएँ ग्लोब, दाएँ माइक).
 */
class K2Geo(
    val width: Float,
    val dp: Float,
    val scale: Float,
    val rows: List<List<K2Key>>,
    val widthFrac: Float = 1f,
) {
    // 12 दिसंबर 2026 (मालिक की फ़ोटो से नाप): चाबी का खाना u = अंदर की चौड़ाई / 10, दोनों तरफ़ 3.6% किनारा,
    // पंक्ति की दूरी 1.153u, गोल चाबी 0.93u, पट्टी 50dp, पट्टी से पहली पंक्ति तक 0.85u (टाइप-बार), नीचे 1.23u (स्प्रिंग + ग्लोब/माइक)
    val kbW = width * widthFrac.coerceIn(0.5f, 1f)
    val kbL = (width - kbW) / 2f
    val side = kbW * 0.036f
    val u = (kbW - side * 2) / Dk2Layout.UNITS
    /** [scale] = यूज़र का आकार (0.92 = सामान्य) */
    private val vs = scale / 0.92f
    val barH = 50f * dp
    val rowH = minOf(u * 1.153f, 58f * dp) * vs
    val mechH = rowH * 0.74f
    val baseH = rowH * 1.07f
    val mechTop = barH
    val rowsTop = barH + mechH
    val baseTop = rowsTop + rows.size * rowH
    val height = baseTop + baseH
    /** गोल चाबी का व्यास */
    val cap = minOf(u * 0.93f, rowH * 0.81f)

    val cells: List<K2Cell> = buildList {
        rows.forEachIndexed { r, keys ->
            val total = keys.sumOf { it.w.toDouble() }.toFloat()
            var x = kbL + side + (Dk2Layout.UNITS - total) / 2f * u
            val cy = rowsTop + r * rowH + rowH / 2f
            keys.forEachIndexed { c, k ->
                val sw = k.w * u
                val gap = u - cap
                val w = if (k.round) cap else sw - gap
                val h = cap
                val cx = x + sw / 2f
                val sl = if (c == 0) kbL else x
                val sr = if (c == keys.lastIndex) kbL + kbW else x + sw
                add(K2Cell(k, r, c, cx, cy, w, h, sl, sr, rowsTop + r * rowH, rowsTop + (r + 1) * rowH, barOf(cx)))
                x += sw
            }
        }
    }

    /** टाइप-बार सिर्फ़ बीच में (फ़ोटो: w-e के बीच से o तक), 17 छड़ें */
    val barL = kbL + kbW * 0.214f
    val barR = kbL + kbW * 0.775f
    fun barX(i: Int): Float = barL + i * (barR - barL) / (Dk2Layout.TYPEBARS - 1)

    fun barOf(x: Float): Int = Math.round((x - barL) / (barR - barL) * (Dk2Layout.TYPEBARS - 1)).coerceIn(0, Dk2Layout.TYPEBARS - 1)

    /** उँगली (x, y) किस चाबी पर - पंक्ति के बीच की जगह भी पास वाली चाबी की */
    fun hit(x: Float, y: Float): K2Cell? {
        if (y < rowsTop - rowH * 0.25f || y > baseTop + baseH * 0.2f) return null
        val r = ((y - rowsTop) / rowH).toInt().coerceIn(0, rows.lastIndex)
        return cells.firstOrNull { it.row == r && x >= it.slotL && x < it.slotR }
            ?: cells.filter { it.row == r }.minByOrNull { kotlin.math.abs(it.cx - x) }
    }

    fun find(kind: K2Kind): K2Cell? = cells.firstOrNull { it.key.kind == kind }

}
