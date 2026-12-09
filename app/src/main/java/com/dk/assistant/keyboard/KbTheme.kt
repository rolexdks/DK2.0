package com.dk.assistant.keyboard

/**
 * कीबोर्ड की थीम. डिफ़ॉल्ट = DK जैसा: काला / midnight-navy, cyan + violet चमक, गोल बटन, हल्का - कोई भारी glass नहीं.
 * रंग = ARGB Int. सेव = "key=value" पंक्तियाँ ([save] / [load]). Android import नहीं -> JVM test.
 */
data class KbTheme(
    val preset: String = DK,
    val bg: Int = 0xFF0B1020.toInt(),
    val bg2: Int = 0xFF060912.toInt(),
    val key: Int = 0xFF161D33.toInt(),
    val keySpecial: Int = 0xFF10162A.toInt(),
    val text: Int = 0xFFE8ECF8.toInt(),
    val sub: Int = 0xFF8A93B0.toInt(),
    val accent: Int = 0xFF22D3EE.toInt(),
    val accent2: Int = 0xFFA855F7.toInt(),
    val border: Int = 0x3322D3EE,
    val borderDp: Float = 0.8f,
    val radiusDp: Float = 9f,
    /** बटनों का पारदर्शीपन 0.3..1 (फ़ोटो पीछे हो तो) */
    val keyAlpha: Float = 1f,
    /** कीबोर्ड की ऊँचाई: 0.8..1.35 गुना */
    val height: Float = 1f,
    /** बटन के अक्षर का आकार: 0.8..1.3 गुना */
    val textScale: Float = 1f,
    /** normal / bold / mono / serif */
    val font: String = "normal",
    /** फ़ोटो पीछे? (फ़ाइल: filesDir/kb/bg.jpg) */
    val photo: Boolean = false,
    /** फ़ोटो धुंधली 0..25 */
    val blur: Int = 8,
    /** फ़ोटो पर अँधेरा 0..0.85 (पढ़ने लायक) */
    val dim: Float = 0.45f,
    /** फ़ोटो का कौन-सा हिस्सा दिखे (0..1) और zoom (1..3) */
    val focusX: Float = 0.5f,
    val focusY: Float = 0.5f,
    val zoom: Float = 1f,
) {
    fun clamp(): KbTheme = copy(
        borderDp = borderDp.coerceIn(0f, 3f), radiusDp = radiusDp.coerceIn(0f, 24f), keyAlpha = keyAlpha.coerceIn(0.3f, 1f),
        height = height.coerceIn(0.8f, 1.35f), textScale = textScale.coerceIn(0.8f, 1.3f), blur = blur.coerceIn(0, 25),
        dim = dim.coerceIn(0f, 0.85f), focusX = focusX.coerceIn(0f, 1f), focusY = focusY.coerceIn(0f, 1f), zoom = zoom.coerceIn(1f, 3f),
        font = if (font in FONTS) font else "normal",
    )

    fun save(): String = listOf(
        "preset" to preset, "bg" to hex(bg), "bg2" to hex(bg2), "key" to hex(key), "keySpecial" to hex(keySpecial), "text" to hex(text),
        "sub" to hex(sub), "accent" to hex(accent), "accent2" to hex(accent2), "border" to hex(border), "borderDp" to borderDp,
        "radiusDp" to radiusDp, "keyAlpha" to keyAlpha, "height" to height, "textScale" to textScale, "font" to font, "photo" to photo,
        "blur" to blur, "dim" to dim, "focusX" to focusX, "focusY" to focusY, "zoom" to zoom,
    ).joinToString("\n") { "${it.first}=${it.second}" }

    /** फ़ोटो वाली सेटिंग पुरानी थीम से रखकर नया preset */
    fun withPreset(p: KbTheme): KbTheme = p.copy(photo = photo, blur = blur, dim = dim, focusX = focusX, focusY = focusY, zoom = zoom,
        height = height, textScale = textScale, font = font)

    companion object {
        const val DK = "dk"
        const val DARK = "dark"
        const val LIGHT = "light"
        const val AMOLED = "amoled"
        const val FUTURE = "future"
        const val CUSTOM = "custom"
        val FONTS = listOf("normal", "bold", "mono", "serif")

        val PRESETS: List<KbTheme> = listOf(
            KbTheme(),
            KbTheme(DARK, bg = 0xFF1B1D22.toInt(), bg2 = 0xFF15171B.toInt(), key = 0xFF2B2E35.toInt(), keySpecial = 0xFF23262C.toInt(),
                text = 0xFFF1F3F6.toInt(), sub = 0xFF9AA0AA.toInt(), accent = 0xFF22D3EE.toInt(), accent2 = 0xFF7C8CFF.toInt(), border = 0x00000000, borderDp = 0f),
            KbTheme(LIGHT, bg = 0xFFE9EDF5.toInt(), bg2 = 0xFFDDE3EE.toInt(), key = 0xFFFFFFFF.toInt(), keySpecial = 0xFFCDD5E3.toInt(),
                text = 0xFF0E1424.toInt(), sub = 0xFF5B6478.toInt(), accent = 0xFF0891B2.toInt(), accent2 = 0xFF7C3AED.toInt(), border = 0x1A0E1424, borderDp = 0.6f),
            KbTheme(AMOLED, bg = 0xFF000000.toInt(), bg2 = 0xFF000000.toInt(), key = 0xFF0D0D0F.toInt(), keySpecial = 0xFF070708.toInt(),
                text = 0xFFEDEDED.toInt(), sub = 0xFF7D7D85.toInt(), accent = 0xFF22D3EE.toInt(), accent2 = 0xFFA855F7.toInt(), border = 0x2622D3EE, borderDp = 0.6f),
            KbTheme(FUTURE, bg = 0xFF070B1A.toInt(), bg2 = 0xFF120A26.toInt(), key = 0xFF141A35.toInt(), keySpecial = 0xFF1C1238.toInt(),
                text = 0xFFE6F9FF.toInt(), sub = 0xFF8FA3C7.toInt(), accent = 0xFF00E5FF.toInt(), accent2 = 0xFFC026D3.toInt(), border = 0x6600E5FF, borderDp = 1.2f, radiusDp = 12f),
        )

        fun preset(id: String): KbTheme = PRESETS.firstOrNull { it.preset == id } ?: PRESETS[0]

        fun hex(c: Int): String = "#" + String.format(java.util.Locale.ROOT, "%08X", c)

        fun color(s: String?): Int? {
            val t = s?.trim()?.removePrefix("#") ?: return null
            if (!Regex("^[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$").matches(t)) return null
            val v = t.toLong(16)
            return (if (t.length == 6) v or 0xFF000000L else v).toInt()
        }

        fun load(s: String?): KbTheme {
            val m = s.orEmpty().lineSequence().mapNotNull { l -> l.indexOf('=').takeIf { it > 0 }?.let { l.substring(0, it) to l.substring(it + 1) } }.toMap()
            if (m.isEmpty()) return KbTheme()
            val d = preset(m["preset"] ?: DK)
            fun c(k: String, def: Int) = color(m[k]) ?: def
            fun f(k: String, def: Float) = m[k]?.toFloatOrNull() ?: def
            return KbTheme(
                preset = m["preset"] ?: DK, bg = c("bg", d.bg), bg2 = c("bg2", d.bg2), key = c("key", d.key), keySpecial = c("keySpecial", d.keySpecial),
                text = c("text", d.text), sub = c("sub", d.sub), accent = c("accent", d.accent), accent2 = c("accent2", d.accent2), border = c("border", d.border),
                borderDp = f("borderDp", d.borderDp), radiusDp = f("radiusDp", d.radiusDp), keyAlpha = f("keyAlpha", 1f), height = f("height", 1f),
                textScale = f("textScale", 1f), font = m["font"] ?: "normal", photo = m["photo"] == "true", blur = m["blur"]?.toIntOrNull() ?: 8,
                dim = f("dim", 0.45f), focusX = f("focusX", 0.5f), focusY = f("focusY", 0.5f), zoom = f("zoom", 1f),
            ).clamp()
        }

        /** पढ़ने लायक? (अक्षर और बटन के रंग में फ़र्क - WCAG contrast) */
        fun contrast(a: Int, b: Int): Double {
            fun lum(c: Int): Double {
                fun ch(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }
                return 0.2126 * ch(c shr 16 and 0xFF) + 0.7152 * ch(c shr 8 and 0xFF) + 0.0722 * ch(c and 0xFF)
            }
            val l1 = lum(a); val l2 = lum(b)
            return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
        }
    }
}
