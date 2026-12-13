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
    const val KEYS_MIN = 85
    const val KEYS_MAX = 115
    const val MAX_OF_UNIT = 0.99f
    const val MAX_OF_PITCH = 0.96f
}
