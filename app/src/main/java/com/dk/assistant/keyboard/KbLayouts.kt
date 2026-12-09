package com.dk.assistant.keyboard

/**
 * 9 दिसंबर 2026 (मालिक: "DK Voice Keyboard - असली Android कीबोर्ड"): कीबोर्ड के बटन और लेआउट.
 * English QWERTY, हिंदी (देवनागरी, Shift = स्वर / बाकी व्यंजन), अंक + चिह्न (दो पन्ने), फ़ोन / नंबर पैड.
 * हर बटन पर लंबा दबाना = दूसरे अक्षर ([Key.alts]). Android import नहीं -> JVM test.
 */
data class Key(
    /** बटन पर दिखे */
    val label: String,
    /** अक्षर वाले बटन = 0, खास बटन = [Codes] */
    val code: Int = 0,
    /** लिखा जाए (खाली = label) */
    val out: String = "",
    /** चौड़ाई (1 = आम बटन) */
    val width: Float = 1f,
    /** लंबा दबाने पर */
    val alts: List<String> = emptyList(),
    /** छोटा ऊपर-कोने वाला संकेत (जैसे अंक) */
    val hint: String = "",
) {
    val text: String get() = out.ifEmpty { label }
    val special: Boolean get() = code != 0
}

object Codes {
    const val SHIFT = -1
    const val SYMBOLS = -2
    const val LETTERS = -3
    const val ENTER = -4
    const val DELETE = -5
    const val LANG = -6
    const val SPACE = -7
    const val MORE_SYMBOLS = -8
    const val EMOJI = -9
}

/** कीबोर्ड पर कौन-सा पन्ना */
enum class Page { LETTERS, SYMBOLS, SYMBOLS2, PHONE }

object KbLayouts {
    private fun row(s: String, alts: Map<String, List<String>> = emptyMap(), hints: List<String> = emptyList()): List<Key> =
        s.split(' ').filter { it.isNotEmpty() }.mapIndexed { i, l -> Key(l, alts = alts[l].orEmpty(), hint = hints.getOrElse(i) { "" }) }

    private val DIGITS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

    /** अंग्रेज़ी: लंबा दबाने पर पहली पंक्ति में अंक, बाकी पर ऐक्सेंट / चिह्न */
    private val EN_ALTS: Map<String, List<String>> = mapOf(
        "q" to listOf("1"), "w" to listOf("2"), "e" to listOf("3", "é", "è", "ê", "ë", "€"), "r" to listOf("4", "₹"),
        "t" to listOf("5"), "y" to listOf("6", "ý"), "u" to listOf("7", "ú", "ù", "û", "ü"), "i" to listOf("8", "í", "ì", "î", "ï"),
        "o" to listOf("9", "ó", "ò", "ô", "ö", "œ"), "p" to listOf("0"), "a" to listOf("@", "á", "à", "â", "ä", "æ"),
        "s" to listOf("#", "ß", "$"), "d" to listOf("&"), "f" to listOf("*"), "g" to listOf("-"), "h" to listOf("+"),
        "j" to listOf("("), "k" to listOf(")"), "l" to listOf("'"), "z" to listOf("_"), "x" to listOf("\""), "c" to listOf(":", "ç"),
        "v" to listOf(";"), "b" to listOf("!"), "n" to listOf("?", "ñ"), "m" to listOf("/"),
    )

    private fun upper(rows: List<List<Key>>): List<List<Key>> = rows.map { r ->
        r.map { k -> if (k.special || k.label.length != 1) k else k.copy(label = k.label.uppercase(), alts = k.alts.map { it.uppercase() }) }
    }

    fun bottom(lang: KbLang, page: Page): List<Key> {
        val left = if (page == Page.LETTERS) Key("?123", Codes.SYMBOLS, width = 1.5f) else Key(if (lang == KbLang.HI) "कखग" else "ABC", Codes.LETTERS, width = 1.5f)
        val comma = Key(",", alts = listOf("😊", "!", "?", ";", ":", "'", "\""))
        val dot = if (lang == KbLang.HI) Key("।", alts = listOf(".", "॥", "?", "!", ",")) else Key(".", alts = listOf("…", "?", "!", ",", "-", "।"))
        return listOf(left, comma, Key("🌐", Codes.LANG), Key(lang.spaceLabel, Codes.SPACE, width = 4f), dot, Key("⏎", Codes.ENTER, width = 1.5f))
    }

    private fun shiftRow(keys: List<Key>): List<Key> = listOf(Key("⇧", Codes.SHIFT, width = 1.5f)) + keys + Key("⌫", Codes.DELETE, width = 1.5f)

    fun english(shifted: Boolean): List<List<Key>> {
        val rows = listOf(
            row("q w e r t y u i o p", EN_ALTS, DIGITS),
            row("a s d f g h j k l", EN_ALTS),
            shiftRow(row("z x c v b n m", EN_ALTS)),
        )
        return if (shifted) upper(rows) else rows
    }

    /** हिंदी: बिना Shift = मात्राएँ + आधे व्यंजन; Shift = स्वर + बाकी व्यंजन */
    private val HI_ALTS: Map<String, List<String>> = mapOf(
        "क" to listOf("क़", "क्ष", "क्"), "ख" to listOf("ख़"), "ग" to listOf("ग़", "ङ"), "ज" to listOf("ज़", "ज्ञ", "ञ"),
        "ड" to listOf("ड़"), "ढ" to listOf("ढ़"), "फ" to listOf("फ़"), "त" to listOf("त्र", "त्त"), "श" to listOf("श्र"),
        "र" to listOf("र्", "ऋ", "ृ"), "न" to listOf("ञ", "ङ", "ण"), "ा" to listOf("ॉ"), "ु" to listOf("ृ"), "े" to listOf("ॅ"),
        "ो" to listOf("ॉ"), "ं" to listOf("ँ", "ः"), "्" to listOf("़", "ॐ"), "अ" to listOf("ॲ"), "ओ" to listOf("ऑ"),
        "द" to listOf("द्ध", "द्व"), "स" to listOf("स्त", "स्व"), "प" to listOf("प्र"),
    )
    private val HI_DIGITS = listOf("१", "२", "३", "४", "५", "६", "७", "८", "९", "०")

    fun hindi(shifted: Boolean): List<List<Key>> = if (!shifted) listOf(
        row("ा ि ी ु ू े ै ो ौ ं", HI_ALTS, HI_DIGITS),
        row("क ख ग घ च छ ज झ ट ठ", HI_ALTS),
        shiftRow(row("ड ढ ण त थ द ध न ्", HI_ALTS)),
    ) else listOf(
        row("अ आ इ ई उ ऊ ए ऐ ओ औ", HI_ALTS, HI_DIGITS),
        row("प फ ब भ म य र ल व स", HI_ALTS),
        shiftRow(row("श ष ह ँ ः ऋ क्ष त्र ज्ञ", HI_ALTS)),
    )

    fun symbols(lang: KbLang): List<List<Key>> = listOf(
        row(if (lang == KbLang.HI) "१ २ ३ ४ ५ ६ ७ ८ ९ ०" else "1 2 3 4 5 6 7 8 9 0",
            mapOf("1" to listOf("¹", "½", "⅓"), "2" to listOf("²"), "3" to listOf("³", "¾"), "0" to listOf("°"),
                "१" to listOf("1"), "२" to listOf("2"), "३" to listOf("3"), "४" to listOf("4"), "५" to listOf("5"),
                "६" to listOf("6"), "७" to listOf("7"), "८" to listOf("8"), "९" to listOf("9"), "०" to listOf("0"))),
        row("@ # ₹ _ & - + ( ) /", mapOf("₹" to listOf("$", "€", "£", "¥", "¢"), "-" to listOf("–", "—", "·"), "(" to listOf("[", "{", "<"), ")" to listOf("]", "}", ">"))),
        listOf(Key("=\\<", Codes.MORE_SYMBOLS, width = 1.5f)) + row("* \" ' : ; ! ?", mapOf("*" to listOf("★", "†"), "\"" to listOf("“", "”", "«", "»"), "'" to listOf("‘", "’"), "!" to listOf("¡"), "?" to listOf("¿"))) +
            Key("⌫", Codes.DELETE, width = 1.5f),
    )

    fun symbols2(): List<List<Key>> = listOf(
        row("~ ` | • √ π ÷ × ¶ ∆"),
        row("£ € $ ¢ ^ ° = { } \\"),
        listOf(Key("?123", Codes.SYMBOLS, width = 1.5f)) + row("% © ® ™ ✓ [ ]") + Key("⌫", Codes.DELETE, width = 1.5f),
    )

    /** फ़ोन नंबर / अंक वाले खाने */
    fun phone(): List<List<Key>> = listOf(
        row("1 2 3 -"), row("4 5 6 +"), row("7 8 9 ,"),
        listOf(Key("*"), Key("0", alts = listOf("+")), Key("#"), Key("⌫", Codes.DELETE)),
        listOf(Key("ABC", Codes.LETTERS, width = 1.3f), Key(".", width = 1f), Key("␣", Codes.SPACE, width = 1.4f), Key("⏎", Codes.ENTER, width = 1.3f)),
    )

    /** पूरा पन्ना (नीचे वाली पंक्ति के साथ) */
    fun rows(lang: KbLang, page: Page, shifted: Boolean): List<List<Key>> = when (page) {
        Page.PHONE -> phone()
        Page.SYMBOLS -> symbols(lang) + listOf(bottom(lang, page))
        Page.SYMBOLS2 -> symbols2() + listOf(bottom(lang, page))
        Page.LETTERS -> (if (lang == KbLang.HI) hindi(shifted) else english(shifted)) + listOf(bottom(lang, page))
    }
}
