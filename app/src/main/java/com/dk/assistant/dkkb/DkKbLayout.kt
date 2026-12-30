package com.dk.assistant.dkkb

import com.dk.assistant.typewriter.TwKind
import com.dk.assistant.typewriter.TwLang
import com.dk.assistant.typewriter.TwLayouts

/**
 * 12 दिसंबर 2026 (मालिक: "Photorealistic Vintage Mechanical Typewriter Keyboard - reference photo 1:1"):
 * DK Photo कीबोर्ड का बटन-नक्शा. सिर्फ़ डेटा (कोई ड्रॉइंग नहीं) - हर बटन असली PNG (key_*_normal / _pressed) से बनता है.
 * weight = spec वाली चौड़ाई (Row1 10x1.0, Row2 9 बटन 5% हाशिया, Row3 Shift 1.5 + 7 + ⌫ 1.5, Row4 123 1.4 + Emoji 1.0 + Space 4.8 + Enter 2.2).
 */
enum class DkArt { ROUND, PILL, RED, SPACE }

enum class DkAction { CHAR, SHIFT, DELETE, SPACE, ENTER, PAGE_NUM, PAGE_SYM2, PAGE_ABC, PAGE_EMOJI }

/** PHONE = 12 दिसंबर 2026 (मालिक: "OTP / नंबर वाली जगह पर सिर्फ़ नंबर, अक्षर नहीं"): सिर्फ़ अंकों वाला पैड */
enum class DkPage { LETTERS, NUM, SYM2, EMOJI, PHONE }

data class DkKey(
    val label: String,
    val action: DkAction = DkAction.CHAR,
    val weight: Float = 1f,
    val art: DkArt = DkArt.ROUND,
) {
    /** लंबा दबाने पर लगातार चलता है (⌫) */
    val repeats get() = action == DkAction.DELETE
}

/** एक पंक्ति: बटन + दोनों ओर का हाशिया (पंक्ति की अंदरूनी चौड़ाई का हिस्सा) */
data class DkRow(val keys: List<DkKey>, val sideMargin: Float = 0f)

object DkKbLayout {
    /** अक्षरों के पन्ने पर Space की चौड़ाई (Period जुड़ने के बाद) */
    const val SPACE_W_LETTERS = 3.8f
    /** Row2 के दोनों ओर 5% हाशिया (spec) */
    const val ROW2_MARGIN = 0.05f

    private fun chars(s: String) = s.map { DkKey(it.toString()) }
    private fun chars(vararg s: String) = s.map { DkKey(it) }
    /** नंबर-पैड के अंक: लंबे बटन (PILL) */
    private fun pad(vararg s: String) = s.map { DkKey(it, weight = PAD_W, art = DkArt.PILL) }
    const val PAD_W = 1f
    const val PAD_SIDE = 0.8f

    private val shift = DkKey("shift", DkAction.SHIFT, 1.5f, DkArt.PILL)
    private val del = DkKey("del", DkAction.DELETE, 1.5f, DkArt.RED)
    private val space = DkKey(" ", DkAction.SPACE, 4.8f, DkArt.SPACE)
    private val enter = DkKey("enter", DkAction.ENTER, 2.2f, DkArt.PILL)
    /** 13 दिसंबर 2026 (मालिक: typewriter spec "123, Emoji, Space, Period (.), Enter"): अक्षरों के पन्ने पर Space के बाद गोल "." */
    private val spaceLetters = DkKey(" ", DkAction.SPACE, SPACE_W_LETTERS, DkArt.SPACE)
    private val period = DkKey(".")

    private fun bottom(pageKey: DkKey, second: DkKey) = DkRow(listOf(pageKey, second, space, enter))
    /** अक्षरों के पन्ने की नीचे की पंक्ति: 123 1.4 + Emoji 1.0 + Space 3.8 + . 1.0 + Enter 2.2 (कुल चौड़ाई पहले जैसी 9.4) */
    private fun bottomLetters() = DkRow(listOf(DkKey("123", DkAction.PAGE_NUM, 1.4f, DkArt.PILL), DkKey("emoji", DkAction.PAGE_EMOJI), spaceLetters, period, enter))

    /**
     * 12 दिसंबर 2026 (मालिक: "KB2 में भी भाषा बदल पाए"): हिंदी / मराठी / ગુજરાતી / বাংলা / ਪੰਜਾਬੀ = KB1 वाले ही बटन
     * ([TwLayouts.indic]; ⇧ = स्वर + बाकी व्यंजन). English / Hinglish = QWERTY.
     */
    fun rows(page: DkPage, lang: TwLang, shifted: Boolean = false): List<DkRow> =
        if (page != DkPage.LETTERS || lang.latin) rows(page) else TwLayouts.indic(lang, shifted).map { r ->
            DkRow(r.map { k ->
                when (k.kind) {
                    TwKind.SHIFT -> shift
                    TwKind.DELETE -> del
                    else -> DkKey(k.label)
                }
            }, if (r.size <= 9) ROW2_MARGIN else 0f)
        } + bottomLetters()

    fun rows(page: DkPage): List<DkRow> = when (page) {
        DkPage.LETTERS -> listOf(
            DkRow(chars("qwertyuiop")),
            DkRow(chars("asdfghjkl"), ROW2_MARGIN),
            DkRow(listOf(shift) + chars("zxcvbnm") + del),
            bottomLetters(),
        )
        DkPage.NUM -> listOf(
            DkRow(chars("1234567890")),
            DkRow(chars("@#\$_&-+()"), ROW2_MARGIN),
            DkRow(listOf(DkKey("#+=", DkAction.PAGE_SYM2, 1.5f, DkArt.PILL)) + chars("*\"':;!?") + del),
            bottom(DkKey("ABC", DkAction.PAGE_ABC, 1.4f, DkArt.PILL), DkKey(",")),
        )
        DkPage.SYM2 -> listOf(
            DkRow(chars("~`|•√π÷×¶∆")),
            DkRow(chars("£", "¢", "€", "¥", "^", "°", "=", "{", "}"), ROW2_MARGIN),
            DkRow(listOf(DkKey("123", DkAction.PAGE_NUM, 1.5f, DkArt.PILL)) + chars("\\©®™%[]") + del),
            bottom(DkKey("ABC", DkAction.PAGE_ABC, 1.4f, DkArt.PILL), DkKey(".")),
        )
        // 1 2 3 - | 4 5 6 . | 7 8 9 ⌫ | + 0 ␣ ↵  (बड़े लंबे बटन, कोई अक्षर नहीं)
        DkPage.PHONE -> listOf(
            DkRow(pad("1", "2", "3") + DkKey("-", weight = PAD_SIDE, art = DkArt.PILL)),
            DkRow(pad("4", "5", "6") + DkKey(".", weight = PAD_SIDE, art = DkArt.PILL)),
            DkRow(pad("7", "8", "9") + DkKey("del", DkAction.DELETE, PAD_SIDE, DkArt.RED)),
            DkRow(pad("+", "0") + DkKey(" ", DkAction.SPACE, PAD_W, DkArt.SPACE) + DkKey("enter", DkAction.ENTER, PAD_SIDE, DkArt.PILL)),
        )
        DkPage.EMOJI -> listOf(
            DkRow(chars("😀", "😂", "😍", "🥰", "😎", "🤔", "😢", "😡", "👍", "🙏")),
            DkRow(chars("❤️", "🔥", "🎉", "👏", "😊", "😉", "🙌", "💯", "✨"), ROW2_MARGIN),
            DkRow(listOf(DkKey("ABC", DkAction.PAGE_ABC, 1.5f, DkArt.PILL)) + chars("🤣", "😭", "😅", "🤗", "😴", "🥳", "👌") + del),
            bottom(DkKey("123", DkAction.PAGE_NUM, 1.4f, DkArt.PILL), DkKey(".")),
        )
    }

    // ---- 17 दिसंबर 2026 (मालिक: "QWERTYUIOP प्रेस एंड होल्ड करके रखता है तो उसमें नंबर आता है 1, 2, 3... वैसा नहीं आ रहा";
    // "इंटरनेट पर से सर्च करो कि कीबोर्ड में क्या-क्या चीज़ें होनी चाहिए"): Gboard जैसा "Long press for symbols".
    // पहला विकल्प = बटन के कोने में छोटा संकेत और लंबा दबाकर छोड़ो तो वही; उँगली खिसकाकर बाकी (é, ₹ ...) भी.

    /** अंग्रेज़ी अक्षरों पर लंबा दबाना: ऊपर की पंक्ति = अंक, बीच / नीचे = 123 पन्ने वाले चिह्न (उसी जगह) + उच्चारण-चिह्न */
    private val LATIN_LONG = mapOf(
        "q" to listOf("1"), "w" to listOf("2"), "e" to listOf("3", "é", "è", "ê", "ë"), "r" to listOf("4"), "t" to listOf("5"),
        "y" to listOf("6", "ý", "ÿ"), "u" to listOf("7", "ú", "ù", "û", "ü"), "i" to listOf("8", "í", "ì", "î", "ï"),
        "o" to listOf("9", "ó", "ò", "ô", "ö", "œ"), "p" to listOf("0"),
        "a" to listOf("@", "á", "à", "â", "ä", "æ"), "s" to listOf("#", "ß"), "d" to listOf("$", "₹"), "f" to listOf("_"),
        "g" to listOf("&"), "h" to listOf("-"), "j" to listOf("+"), "k" to listOf("("), "l" to listOf(")"),
        "z" to listOf("*"), "x" to listOf("\""), "c" to listOf("'", "ç"), "v" to listOf(":"), "b" to listOf(";"),
        "n" to listOf("!", "ñ"), "m" to listOf("?"),
    )
    /** "." / "," लंबा दबाओ = बाकी विराम-चिह्न */
    val PUNCT_LONG = listOf(",", "?", "!", "'", "\"", ":", ";", "-", "@", "/")
    /** 123 पन्ने के अंक: घात / भिन्न (Gboard जैसा) */
    private val DIGIT_LONG = mapOf(
        "1" to listOf("¹", "½", "⅓", "¼"), "2" to listOf("²", "⅔"), "3" to listOf("³", "¾"), "4" to listOf("⁴"), "5" to listOf("⁵"),
        "6" to listOf("⁶"), "7" to listOf("⁷"), "8" to listOf("⁸"), "9" to listOf("⁹"), "0" to listOf("⁰", "ⁿ", "∅"),
        "-" to listOf("–", "—", "·"), "$" to listOf("₹", "€", "£", "¥", "¢"), "?" to listOf("¿"), "!" to listOf("¡"),
        "%" to listOf("‰"), "*" to listOf("★", "†"), "&" to listOf("§"),
    )

    /**
     * बटन लंबा दबाने के विकल्प (खाली = कुछ नहीं). [row] / [col] = पंक्ति में जगह (हिंदी वगैरह की ऊपर की पंक्ति = अंक 1-0
     * और उसी लिपि के अंक, जैसे १).
     */
    fun longPress(key: DkKey, page: DkPage, lang: TwLang, row: Int, col: Int, shifted: Boolean = false): List<String> {
        if (key.action != DkAction.CHAR) return emptyList()
        val l = key.label
        if (l == "." || (l == "," && page != DkPage.PHONE)) return PUNCT_LONG.filter { it != l }.let { if (l == ",") listOf(".") + it else it }
        return when (page) {
            DkPage.LETTERS -> if (lang.latin) {
                LATIN_LONG[l.lowercase()].orEmpty().map { if (shifted && it.length == 1 && it[0].isLetter()) it.uppercase() else it }
            } else if (row == 0 && col in 0..9) {
                val d = (col + 1) % 10
                listOf(d.toString(), String(Character.toChars(DEVANAGARI_ZERO + lang.script.coerceAtLeast(0) + d)))
            } else emptyList()
            DkPage.NUM -> DIGIT_LONG[l].orEmpty()
            else -> emptyList()
        }
    }
    private const val DEVANAGARI_ZERO = 0x0966

    /** एक बटन का खाना (px) - छूने की जगह पूरी, बीच में खाली दरार नहीं */
    data class Cell(
        val key: DkKey, val row: Int, val left: Float, val top: Float, val right: Float, val bottom: Float,
        /** दिखने वाला खाना (बटन की तस्वीर इसी के बीच) - left/right छूने की जगह है */
        val artLeft: Float = left, val artRight: Float = right,
    ) {
        val artW get() = artRight - artLeft
        val artCx get() = (artLeft + artRight) / 2f
        val w get() = right - left
        val h get() = bottom - top
        val cx get() = (left + right) / 2f
        val cy get() = (top + bottom) / 2f
    }

    /**
     * chassis फ़ोटो (bg_typewriter_chassis) में हर पंक्ति की डंडियों की गोल टोपियों की ऊँचाई (chassis ऊँचाई का हिस्सा) -
     * बटन ठीक उन्हीं पर बैठते हैं. फ़ोटो से नापा: 384 / 530 / 686 / 842 px (crop 170..1010).
     */
    val ROW_Y = floatArrayOf(0.2548f, 0.4286f, 0.6143f, 0.8000f)

    /** फ़ोटो में पहली / आख़िरी डंडी का किनारे से फ़ासला (54 / 1448 px) */
    const val SIDE_PAD = 0.0373f

    /** chassis फ़ोटो का अनुपात (ऊँचाई / चौड़ाई) */
    const val CHASSIS_ASPECT = 719f / 1240f

    /**
     * @param width पूरी चौड़ाई, @param top chassis की ऊपरी रेखा, @param chassisH chassis की ऊँचाई
     */
    fun cells(rows: List<DkRow>, width: Float, top: Float, chassisH: Float): List<Cell> {
        val pad = width * SIDE_PAD
        val inner = width - 2 * pad
        val pitch = chassisH * (ROW_Y[1] - ROW_Y[0])
        val out = ArrayList<Cell>()
        rows.forEachIndexed { r, row ->
            val cy = top + chassisH * ROW_Y[r.coerceAtMost(ROW_Y.size - 1)]
            val margin = inner * row.sideMargin
            val unit = (inner - 2 * margin) / row.keys.sumOf { it.weight.toDouble() }.toFloat()
            var x = pad + margin
            row.keys.forEachIndexed { i, k ->
                val w = unit * k.weight
                // किनारे के बटन हाशिये तक छूने लायक - उँगली थोड़ा बाहर पड़े तो भी बटन दबे
                val l = if (i == 0) 0f else x
                val rr = if (i == row.keys.size - 1) width else x + w
                out += Cell(k, r, l, cy - pitch / 2f, rr, cy + pitch / 2f, x, x + w)
                x += w
            }
        }
        return out
    }

    /** गोल बटन का व्यास: Row1 के एक खाने का 94% (फ़ोटो जैसे पास-पास), पर पंक्ति-अंतर का 86% से ज़्यादा नहीं */
    fun keyDiameter(width: Float, chassisH: Float): Float {
        val unit = width * (1 - 2 * SIDE_PAD) / 10f
        val pitch = chassisH * (ROW_Y[1] - ROW_Y[0])
        return minOf(unit * 0.94f, pitch * 0.86f)
    }

    /**
     * 13 दिसंबर 2026 (मालिक: "Keyboard Size Slider 85%-115%, सिर्फ़ बटन बड़े-छोटे, पीछे का chassis वैसा ही"):
     * [pct] = बटन का साइज़. 100 = पहले जैसा. बड़ा करने पर भी बटन आपस में / किनारे से न टकराएँ:
     * व्यास कभी खाने के 99% और पंक्ति-अंतर के 96% से ज़्यादा नहीं.
     */
    fun keyDiameter(width: Float, chassisH: Float, pct: Int): Float {
        val unit = width * (1 - 2 * SIDE_PAD) / 10f
        val pitch = chassisH * (ROW_Y[1] - ROW_Y[0])
        val p = pct.coerceIn(KEYS_MIN, KEYS_MAX) / 100f
        return minOf(keyDiameter(width, chassisH) * p, unit * MAX_OF_UNIT, pitch * MAX_OF_PITCH)
    }
    // ---- 15 दिसंबर 2026 (मालिक: "Landscape / Tablet में रॉड खिंची-बिगड़ी न दिखें, बटन पूरी चौड़ाई में साफ़ - बाएँ QWERTY,
    // दाएँ नंबर-पैड; Phone Portrait बिल्कुल वैसा ही"). सिर्फ़ हिसाब (JVM test). Portrait में इनमें से कुछ नहीं चलता.

    /** टैबलेट = सबसे छोटी चौड़ाई इतने dp या ज़्यादा */
    const val TABLET_DP = 600

    /**
     * चौड़ा रूप (रॉड छिपी + बाएँ अक्षर / दाएँ नंबर-पैड): सिर्फ़ स्क्रीन लेटी (घुमाई) हो - फ़ोन हो या टैबलेट.
     * 15 दिसंबर 2026 (मालिक: "टैबलेट सीधा पकड़ा हो तो पहले वाला धातु वाला कीबोर्ड, घुमाने पर ही चौड़ा काला वाला"):
     * खड़ा = false (पुराना धातु वाला रूप), टैबलेट का भी. [smallestWidthDp] अब फ़ैसले में नहीं.
     */
    @Suppress("UNUSED_PARAMETER")
    fun wide(landscape: Boolean, smallestWidthDp: Int): Boolean = landscape

    /** अक्षरों का हिस्सा = 10 खाने, बीच की दरार, नंबर-पैड = 4 खाने */
    const val WIDE_LEFT_U = 10f
    const val WIDE_GAP_U = 0.8f
    const val WIDE_PAD_U = 4f
    /** ऊपर-नीचे का हाशिया (chassis ऊँचाई का हिस्सा) */
    const val WIDE_PAD_Y = 0.04f
    /** एक खाना पंक्ति-अंतर से ज़्यादा से ज़्यादा इतना चौड़ा - गोल बटनों के बीच बड़ी खाली जगह नहीं */
    const val WIDE_MAX_RATIO = 1.25f
    /** chassis की पसंदीदा ऊँचाई: खाना = पंक्ति-अंतर x इतना (पास-पास गोल बटन) */
    const val WIDE_FIT_RATIO = 1.1f
    /** गोल बटन = पंक्ति-अंतर का इतना (फ़ोटो की टोपियाँ नहीं, इसलिए थोड़ा ज़्यादा भरा) */
    const val WIDE_PITCH_FILL = 0.9f

    /** पन्ने जिन पर दाएँ नंबर-पैड आता है (PHONE पहले से नंबर-पैड है, EMOJI पर अलग पैनल) */
    // 15 दिसंबर 2026 (मालिक: "दो-दो जगह नहीं"): 123 / #+= पन्नों पर अंक और - + * पहले से हैं, वहाँ नंबर-पैड नहीं (पूरी चौड़ाई)
    fun widePad(page: DkPage): Boolean = page == DkPage.LETTERS

    /**
     * दाएँ नंबर-पैड: 0-9 + - * / = (सब वही गोल बटन).
     * 15 दिसंबर 2026 (मालिक: "मिटाने वाला और Enter दो-दो जगह नहीं, एक ही जगह"): ⌫ / ⏎ / "." सिर्फ़ बाएँ अक्षरों वाले हिस्से में
     * (वहाँ पहले से हैं) - नंबर-पैड में दोबारा नहीं.
     */
    fun numPad(): List<DkRow> = listOf(
        DkRow(chars("123-")),
        DkRow(chars("456+")),
        DkRow(chars("789*")),
        DkRow(chars("/0=%")),
    )

    /** चौड़े रूप में chassis की ऊँचाई: पास-पास गोल बटन वाली ऊँचाई, पर [maxH] से ज़्यादा नहीं (किसी भी पन्ने पर वही) */
    fun wideChassisH(width: Float, maxH: Float, rows: Int = 4): Float {
        val inner = width * (1 - 2 * SIDE_PAD)
        val u = inner / (WIDE_LEFT_U + WIDE_GAP_U + WIDE_PAD_U)
        val pitch = u / WIDE_FIT_RATIO
        return minOf(pitch * rows / (1 - 2 * WIDE_PAD_Y), maxH)
    }

    /** चौड़े रूप का नक्शा: खाने + एक खाने की चौड़ाई [unit] + पंक्ति-अंतर [pitch] */
    data class Wide(val cells: List<Cell>, val unit: Float, val pitch: Float, val padLeft: Float?)

    /**
     * चौड़ा रूप: बाएँ [rows] (10 खाने), दाएँ [pad] (4 खाने, null = नहीं). खाने की चौड़ाई पंक्ति-अंतर से ज़्यादा से ज़्यादा
     * [WIDE_MAX_RATIO] गुना; बची चौड़ाई बाएँ किनारे / बीच की दरार / दाएँ किनारे में बराबर बँटती है - दोनों हिस्से संतुलित.
     */
    fun wideCells(rows: List<DkRow>, pad: List<DkRow>?, width: Float, top: Float, chassisH: Float): Wide {
        val side = width * SIDE_PAD
        val inner = width - 2 * side
        val n = maxOf(rows.size, pad?.size ?: 0, 1)
        val padY = chassisH * WIDE_PAD_Y
        val pitch = (chassisH - 2 * padY) / n
        val total = WIDE_LEFT_U + if (pad != null) WIDE_GAP_U + WIDE_PAD_U else 0f
        val u = minOf(inner / total, pitch * WIDE_MAX_RATIO)
        val extra = (inner - total * u).coerceAtLeast(0f) / (if (pad != null) 3 else 2)
        val lx = side + extra
        val lw = WIDE_LEFT_U * u
        val px = lx + lw + WIDE_GAP_U * u + extra
        val split = if (pad != null) (lx + lw + px) / 2f else width
        val y0 = top + padY
        val out = ArrayList<Cell>()
        out += rowCells(rows, lx, lw, 0f, split, y0, pitch)
        if (pad != null) out += rowCells(pad, px, WIDE_PAD_U * u, split, width, y0, pitch)
        return Wide(out, u, pitch, if (pad != null) px else null)
    }

    private fun rowCells(rows: List<DkRow>, x0: Float, regionW: Float, touchL: Float, touchR: Float, y0: Float, pitch: Float): List<Cell> {
        val out = ArrayList<Cell>()
        rows.forEachIndexed { r, row ->
            val cy = y0 + pitch * (r + 0.5f)
            val margin = regionW * row.sideMargin
            val unit = (regionW - 2 * margin) / row.keys.sumOf { it.weight.toDouble() }.toFloat()
            var x = x0 + margin
            row.keys.forEachIndexed { i, k ->
                val w = unit * k.weight
                val l = if (i == 0) touchL else x
                val rr = if (i == row.keys.size - 1) touchR else x + w
                out += Cell(k, r, l, cy - pitch / 2f, rr, cy + pitch / 2f, x, x + w)
                x += w
            }
        }
        return out
    }

    /** चौड़े रूप में गोल बटन का व्यास (बटन का साइज़ 85-115% भी) */
    fun wideDiameter(unit: Float, pitch: Float, pct: Int): Float {
        val p = pct.coerceIn(KEYS_MIN, KEYS_MAX) / 100f
        return minOf(minOf(unit * 0.94f, pitch * WIDE_PITCH_FILL) * p, unit * MAX_OF_UNIT, pitch * MAX_OF_PITCH)
    }

    // ---- 30 दिसंबर 2026 (मालिक: "Keyboard Size slider 100%–197%: 100% = स्क्रीन की ≈आधी चौड़ाई, ≈150% = तीन-चौथाई,
    // 197% = किनारे से किनारे... phone पर शुरू से पूरी चौड़ाई"). 197 पर chassis वीडियो जितनी ([VIDEO_FIT]) - वीडियो में
    // रॉड के खांचे चौड़ाई के 24%–75% पर, फ़ोटो में 21.5%–77.7%: 0.92 पर दोनों एक जगह, बटन की दूरी भी वीडियो जैसी (8.6%).
    const val SIZE_MIN = 100
    const val SIZE_MAX = 197
    const val SIZE_STEP = 1
    const val VIDEO_FIT = 1.085f

    /** Keyboard Size [pct] पर chassis block की चौड़ाई / स्क्रीन की चौड़ाई */
    fun fit(pct: Int): Float = pct.coerceIn(SIZE_MIN, SIZE_MAX) / SIZE_MAX.toFloat() * VIDEO_FIT

    /** खानों को block की जगह [x0] पर खिसकाना; पंक्ति के पहले / आख़िरी बटन का छूने वाला हिस्सा स्क्रीन के किनारे तक */
    fun shift(cells: List<Cell>, x0: Float, blockW: Float, width: Float): List<Cell> = cells.map { c ->
        c.copy(left = if (c.left <= 0f) 0f else c.left + x0, right = if (c.right >= blockW - 0.5f) width else c.right + x0,
            artLeft = c.artLeft + x0, artRight = c.artRight + x0)
    }

    const val KEYS_MIN = 85
    const val KEYS_MAX = 115
    const val MAX_OF_UNIT = 0.99f
    const val MAX_OF_PITCH = 0.96f
}
