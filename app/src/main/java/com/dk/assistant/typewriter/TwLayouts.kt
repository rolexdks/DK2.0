package com.dk.assistant.typewriter

/**
 * 9 दिसंबर 2026 (मालिक: "टाइपराइटर कीबोर्ड - तस्वीर जैसा हूबहू"): बटन और पन्ने.
 * तस्वीर का क्रम: 3 अक्षर-पंक्तियाँ (QWERTY), तीसरी में बाएँ ⇧ और दाएँ लाल ⌫, नीचे 123 • 😊 • लंबा स्पेस • ↵.
 * लंबा दबाना = दूसरे अक्षर ([TwKey.alts]). Android import नहीं -> JVM test.
 */
enum class TwKind { LETTER, SHIFT, DELETE, SYMBOLS, LETTERS, MORE, EMOJI, SPACE, ENTER }

data class TwKey(
    val label: String,
    val kind: TwKind = TwKind.LETTER,
    /** लिखा जाए (खाली = label) */
    val out: String = "",
    /** चौड़ाई (1 = गोल बटन का एक खाना) */
    val width: Float = 1f,
    val alts: List<String> = emptyList(),
    /** ऊपर छोटा संकेत (अंक) */
    val hint: String = "",
) {
    val text: String get() = out.ifEmpty { label }
    val letter: Boolean get() = kind == TwKind.LETTER
    /** गोल (एक खाना) या लंबी गोली (pill) */
    val round: Boolean get() = width <= 1.05f
}

enum class TwPage { LETTERS, SYMBOLS, SYMBOLS2, PHONE }

object TwLayouts {
    private fun row(s: String, alts: Map<String, List<String>> = emptyMap(), hints: List<String> = emptyList()): List<TwKey> =
        s.split(' ').filter { it.isNotEmpty() }.mapIndexed { i, l -> TwKey(l, alts = alts[l].orEmpty(), hint = hints.getOrElse(i) { "" }) }

    private val DIGITS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

    private val EN_ALTS: Map<String, List<String>> = mapOf(
        "q" to listOf("1"), "w" to listOf("2"), "e" to listOf("3", "é", "è", "ê", "ë", "€"), "r" to listOf("4", "₹"),
        "t" to listOf("5"), "y" to listOf("6", "ý"), "u" to listOf("7", "ú", "ù", "û", "ü"), "i" to listOf("8", "í", "ì", "î", "ï"),
        "o" to listOf("9", "ó", "ò", "ô", "ö", "œ"), "p" to listOf("0"), "a" to listOf("@", "á", "à", "â", "ä", "æ"),
        "s" to listOf("#", "ß", "$"), "d" to listOf("&"), "f" to listOf("*"), "g" to listOf("-"), "h" to listOf("+"),
        "j" to listOf("("), "k" to listOf(")"), "l" to listOf("'"), "z" to listOf("_"), "x" to listOf("\""), "c" to listOf(":", "ç"),
        "v" to listOf(";"), "b" to listOf("!"), "n" to listOf("?", "ñ"), "m" to listOf("/", ",", "."),
    )

    /** 😊 बटन लंबा दबाओ = विराम चिह्न (तस्वीर में अलग , . बटन नहीं हैं) */
    val PUNCT = listOf(",", ".", "?", "!", "'", "\"", ":", ";", "-", "।")

    private fun upper(rows: List<List<TwKey>>): List<List<TwKey>> = rows.map { r ->
        r.map { k -> if (!k.letter || k.label.length != 1) k else k.copy(label = k.label.uppercase(), alts = k.alts.map { it.uppercase() }) }
    }

    private fun shiftRow(keys: List<TwKey>): List<TwKey> =
        listOf(TwKey("⇧", TwKind.SHIFT, width = 1.45f)) + keys + TwKey("⌫", TwKind.DELETE, width = 1.45f)

    /** तस्वीर वाली आख़िरी पंक्ति. split = स्पेस दो हिस्सों में (बीच में खाली जगह) */
    fun bottom(lang: TwLang, page: TwPage, split: Boolean = false): List<TwKey> {
        val left = if (page == TwPage.LETTERS) TwKey("123", TwKind.SYMBOLS, width = 1.45f)
        else TwKey(if (lang.indic) letterSample(lang) else "ABC", TwKind.LETTERS, width = 1.45f)
        val emoji = TwKey("☺", TwKind.EMOJI, alts = PUNCT)
        val enter = TwKey("↵", TwKind.ENTER, width = 2.6f)
        val space = if (split) listOf(TwKey(" ", TwKind.SPACE, width = 2.4f), TwKey(" ", TwKind.SPACE, width = 2.4f))
        else listOf(TwKey(" ", TwKind.SPACE, width = 4.9f))
        return listOf(left, emoji) + space + enter
    }

    fun letterSample(lang: TwLang): String = indicChar(lang, "कखग")

    fun english(shifted: Boolean): List<List<TwKey>> {
        val rows = listOf(
            row("q w e r t y u i o p", EN_ALTS, DIGITS),
            row("a s d f g h j k l", EN_ALTS),
            shiftRow(row("z x c v b n m", EN_ALTS)),
        )
        return if (shifted) upper(rows) else rows
    }

    private val HI_ALTS: Map<String, List<String>> = mapOf(
        "क" to listOf("क़", "क्ष", "क्"), "ख" to listOf("ख़"), "ग" to listOf("ग़", "ङ"), "ज" to listOf("ज़", "ज्ञ", "ञ"),
        "ड" to listOf("ड़"), "ढ" to listOf("ढ़"), "फ" to listOf("फ़"), "त" to listOf("त्र", "त्त"), "श" to listOf("श्र"),
        "र" to listOf("र्", "ऋ", "ृ", "ऱ"), "न" to listOf("ञ", "ङ", "ण"), "ा" to listOf("ॉ"), "ु" to listOf("ृ"), "े" to listOf("ॅ"),
        "ो" to listOf("ॉ"), "ं" to listOf("ँ", "ः"), "्" to listOf("़", "ॐ"), "अ" to listOf("ॲ"), "ओ" to listOf("ऑ"),
        "द" to listOf("द्ध", "द्व"), "स" to listOf("स्त", "स्व"), "प" to listOf("प्र"), "ल" to listOf("ळ"),
    )
    private val HI_DIGITS = listOf("१", "२", "३", "४", "५", "६", "७", "८", "९", "०")

    /** देवनागरी: बिना ⇧ = मात्राएँ + व्यंजन; ⇧ = स्वर + बाकी व्यंजन. मराठी = साथ में ळ / ऱ */
    fun devanagari(shifted: Boolean, marathi: Boolean): List<List<TwKey>> = if (!shifted) listOf(
        row("ा ि ी ु ू े ै ो ौ ं", HI_ALTS, HI_DIGITS),
        row("क ख ग घ च छ ज झ ट ठ", HI_ALTS),
        shiftRow(row(if (marathi) "ड ढ ण त थ द ध न ळ ्" else "ड ढ ण त थ द ध न ्", HI_ALTS)),
    ) else listOf(
        row("अ आ इ ई उ ऊ ए ऐ ओ औ", HI_ALTS, HI_DIGITS),
        row("प फ ब भ म य र ल व स", HI_ALTS),
        shiftRow(row(if (marathi) "श ष ह ऱ ँ ः ऋ क्ष ज्ञ" else "श ष ह ँ ः ऋ क्ष त्र ज्ञ", HI_ALTS)),
    )

    /** देवनागरी अक्षर -> उस भाषा की लिपि (गुजराती / बांग्ला / गुरमुखी). लिपि में न हो = null */
    fun indicChar(lang: TwLang, s: String): String {
        if (lang.script <= 0) return s
        val sb = StringBuilder()
        for (ch in s) {
            if (ch.code in 0x0900..0x097F) {
                val m = ch.code + lang.script
                if (!defined(lang, m)) return ""
                sb.append(m.toChar())
            } else sb.append(ch)
        }
        return sb.toString()
    }

    /**
     * उस लिपि में यह अक्षर असल में है? (Unicode में खाली जगहें - JVM के Character.isDefined पर भरोसा नहीं,
     * Android / JVM के Unicode version अलग हो सकते हैं - इसलिए अपनी पक्की सूची)
     */
    internal fun defined(lang: TwLang, cp: Int): Boolean = if ((cp - lang.script) in 0x0970..0x097F) false else when (lang) {
        TwLang.GU -> cp !in GU_MISSING
        TwLang.BN -> cp !in BN_MISSING
        TwLang.PA -> cp !in PA_MISSING
        else -> true
    }

    // Unicode चार्ट (Gujarati 0A80, Bengali 0980, Gurmukhi 0A00) के खाली / इन लिपियों में न होने वाले
    private val GU_MISSING = setOf(0x0A80, 0x0A84, 0x0A8E, 0x0A92, 0x0AA9, 0x0AB1, 0x0AB4, 0x0ABA, 0x0ABB, 0x0AC6, 0x0ACA, 0x0ACE, 0x0ACF) + (0x0AD1..0x0ADF)
    private val BN_MISSING = setOf(0x0980, 0x0984, 0x098D, 0x098E, 0x0991, 0x0992, 0x09A9, 0x09B1, 0x09B3, 0x09B4, 0x09B5, 0x09BA, 0x09BB,
        0x09C5, 0x09C6, 0x09C9, 0x09CA, 0x09CF, 0x09DE) + (0x09D0..0x09D6) + (0x09D8..0x09DB)
    private val PA_MISSING = setOf(0x0A00, 0x0A04, 0x0A0B, 0x0A0C, 0x0A0D, 0x0A0E, 0x0A11, 0x0A12, 0x0A14, 0x0A29, 0x0A31, 0x0A34, 0x0A37, 0x0A3A, 0x0A3B,
        0x0A3D, 0x0A43, 0x0A44, 0x0A45, 0x0A46, 0x0A49, 0x0A4A, 0x0A4E, 0x0A4F, 0x0A50) + (0x0A52..0x0A58) + setOf(0x0A5D) + (0x0A5F..0x0A65)

    /** गुजराती / बांग्ला / गुरमुखी: देवनागरी लेआउट उसी क्रम में, जो अक्षर लिपि में नहीं वह हटा */
    fun indic(lang: TwLang, shifted: Boolean): List<List<TwKey>> {
        val base = devanagari(shifted, lang == TwLang.MR)
        if (lang.script <= 0) return base
        return base.map { r ->
            r.mapNotNull { k ->
                if (!k.letter) k else {
                    val l = indicChar(lang, k.label)
                    if (l.isEmpty()) null else k.copy(label = l, alts = k.alts.map { indicChar(lang, it) }.filter { it.isNotEmpty() },
                        hint = indicChar(lang, k.hint))
                }
            }
        }
    }

    fun symbols(lang: TwLang): List<List<TwKey>> = listOf(
        row("1 2 3 4 5 6 7 8 9 0", mapOf("1" to listOf("¹", "½", "⅓"), "2" to listOf("²"), "3" to listOf("³", "¾"), "0" to listOf("°", if (lang.indic) "०" else "ⁿ"))),
        row("@ # ₹ _ & - + ( ) /", mapOf("₹" to listOf("$", "€", "£", "¥", "¢"), "-" to listOf("–", "—", "·"), "(" to listOf("[", "{", "<"), ")" to listOf("]", "}", ">"))),
        listOf(TwKey("=\\<", TwKind.MORE, width = 1.45f)) +
            row("* \" ' : ; ! ?", mapOf("*" to listOf("★", "†"), "\"" to listOf("“", "”", "«", "»"), "'" to listOf("‘", "’"), "!" to listOf("¡"), "?" to listOf("¿"))) +
            TwKey("⌫", TwKind.DELETE, width = 1.45f),
    )

    fun symbols2(): List<List<TwKey>> = listOf(
        row("~ ` | • √ π ÷ × ¶ ∆"),
        row("£ € $ ¢ ^ ° = { } \\"),
        listOf(TwKey("123", TwKind.SYMBOLS, width = 1.45f)) + row("% © ® ™ ✓ [ ] ,") + TwKey("⌫", TwKind.DELETE, width = 1.45f),
    )

    /**
     * 12 दिसंबर 2026 (मालिक: "नंबर कीबोर्ड तस्वीर जैसा - पूरी चौड़ाई, बाएँ 3×4 पैड, दाएँ लंबी चाबियाँ"):
     * बाएँ 1-9, * 0 # का पैड; दाएँ − + , . की कतार, लंबी स्पेसबार, लंबी लाल ⌫, नीचे ABC + ↵.
     * हर पंक्ति की चौड़ाई 10 खाने (बाकी पन्नों जैसी) = चाबियाँ बीच में नहीं सिमटतीं.
     */
    fun phone(): List<List<TwKey>> = listOf(
        listOf(
            TwKey("1", width = 1.5f), TwKey("2", width = 1.5f), TwKey("3", width = 1.5f),
            TwKey("−", out = "-", width = 1.375f), TwKey("+", width = 1.375f),
            TwKey(",", width = 1.375f), TwKey(".", width = 1.375f),
        ),
        listOf(TwKey("4", width = 1.5f), TwKey("5", width = 1.5f), TwKey("6", width = 1.5f), TwKey(" ", TwKind.SPACE, width = 5.5f)),
        listOf(TwKey("7", width = 1.5f), TwKey("8", width = 1.5f), TwKey("9", width = 1.5f), TwKey("⌫", TwKind.DELETE, width = 5.5f)),
        listOf(
            TwKey("*", width = 1.5f), TwKey("0", width = 1.5f), TwKey("#", width = 1.5f),
            TwKey("ABC", TwKind.LETTERS, width = 2.75f), TwKey("↵", TwKind.ENTER, width = 2.75f),
        ),
    )

    private val NUM_ROW = row("1 2 3 4 5 6 7 8 9 0")

    fun letters(lang: TwLang, shifted: Boolean): List<List<TwKey>> = when {
        lang.latin -> english(shifted)
        else -> indic(lang, shifted)
    }

    /** पूरा पन्ना (नीचे की पंक्ति के साथ). numberRow = ऊपर 1-0 की अलग पंक्ति */
    fun rows(lang: TwLang, page: TwPage, shifted: Boolean, numberRow: Boolean = false, split: Boolean = false): List<List<TwKey>> = when (page) {
        TwPage.PHONE -> phone()
        TwPage.SYMBOLS -> symbols(lang) + listOf(bottom(lang, page, split))
        TwPage.SYMBOLS2 -> symbols2() + listOf(bottom(lang, page, split))
        TwPage.LETTERS -> (if (numberRow) listOf(if (lang.indic && lang.script == 0) row("१ २ ३ ४ ५ ६ ७ ८ ९ ०", hints = DIGITS).map { it.copy(alts = listOf(it.hint)) } else NUM_ROW) else emptyList()) +
            letters(lang, shifted) + listOf(bottom(lang, page, split))
    }

    /** किसी अक्षर का बटन (भूत-टाइपिंग में वही बटन दबे): बड़े-छोटे का फ़र्क नहीं */
    fun find(rows: List<List<TwKey>>, ch: String): TwKey? {
        if (ch == " ") return rows.flatten().firstOrNull { it.kind == TwKind.SPACE }
        if (ch == "\n") return rows.flatten().firstOrNull { it.kind == TwKind.ENTER }
        return rows.flatten().firstOrNull { it.letter && it.text.equals(ch, ignoreCase = true) }
    }
}
