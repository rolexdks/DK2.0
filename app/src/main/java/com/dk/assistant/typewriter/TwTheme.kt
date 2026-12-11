package com.dk.assistant.typewriter

/**
 * 9 दिसंबर 2026: टाइपराइटर कीबोर्ड के रंग. डिफ़ॉल्ट [PEARL] = तस्वीर (मोती-सफ़ेद बटन, चाँदी की अँगूठी, क्रीम-चाँदी ढाँचा).
 * बाकी: काला, पुराना भूरा (vintage), अपने रंग. Dark mode = पट्टी / ट्रे गहरे. Android import नहीं -> JVM test.
 */
data class TwTheme(
    val id: String,
    /** ढाँचा (ऊपर -> नीचे) */
    val body: Int,
    val body2: Int,
    /** अंदर की ट्रे (ऊपर अँधेरी -> नीचे उजली) */
    val trayTop: Int,
    val trayBottom: Int,
    /** बटन का चेहरा (मोती) */
    val cap: Int,
    /** धातु की अँगूठी / लीवर / छड़ */
    val ring: Int,
    /** अक्षर */
    val ink: Int,
    /** पट्टी */
    val strip: Int,
    val stripInk: Int,
    /** ⌫ */
    val danger: Int = 0xFFE2342B.toInt(),
    /** कीबोर्ड-आइकन / भूत चालू */
    val accent: Int = 0xFF2E8C8A.toInt(),
) {
    fun dark(): TwTheme = copy(
        strip = mix(strip, 0xFF1C1C1E.toInt(), 0.82f), stripInk = 0xFFECEAE4.toInt(),
        trayTop = mix(trayTop, 0xFF000000.toInt(), 0.55f), trayBottom = mix(trayBottom, 0xFF000000.toInt(), 0.55f),
        body = mix(body, 0xFF000000.toInt(), 0.5f), body2 = mix(body2, 0xFF000000.toInt(), 0.5f),
    )

    companion object {
        const val PEARL = "pearl"
        const val BLACK = "black"
        const val VINTAGE = "vintage"
        const val CUSTOM = "custom"
        val IDS = listOf(PEARL, BLACK, VINTAGE, CUSTOM)

        // 11 दिसंबर 2026 (मालिक: "पहली फोटो जैसा"): साफ़ क्रीम/आइवरी ढाँचा, अंदर काली ट्रे, नीला ⌨ आइकन
        private val PEARL_T = TwTheme(PEARL, 0xFFF2EBDC.toInt(), 0xFFCFC5B0.toInt(), 0xFF080808.toInt(), 0xFF1D1D1C.toInt(),
            0xFFF7F4EA.toInt(), 0xFFC9C9C6.toInt(), 0xFF1B1B1B.toInt(), 0xFFF2EBDC.toInt(), 0xFF2A2A2A.toInt(),
            accent = 0xFF2C6FD1.toInt())
        private val BLACK_T = TwTheme(BLACK, 0xFF2B2B2D.toInt(), 0xFF141415.toInt(), 0xFF0B0B0C.toInt(), 0xFF3A3A3D.toInt(),
            0xFF1F1F21.toInt(), 0xFFB8B8B8.toInt(), 0xFFF3F1EA.toInt(), 0xFF26262A.toInt(), 0xFFEDEBE5.toInt())
        private val VINTAGE_T = TwTheme(VINTAGE, 0xFF7A5234.toInt(), 0xFF4E321F.toInt(), 0xFF2A1B10.toInt(), 0xFF8C6A4E.toInt(),
            0xFFF3E6CC.toInt(), 0xFFC9A46A.toInt(), 0xFF2B1A0E.toInt(), 0xFFE9D9BB.toInt(), 0xFF3A2514.toInt(),
            accent = 0xFF8C5A2B.toInt())

        fun preset(id: String): TwTheme = when (id) {
            BLACK -> BLACK_T
            VINTAGE -> VINTAGE_T
            else -> PEARL_T
        }

        /** अपने रंग: ढाँचा + बटन + अँगूठी (बाकी इन्हीं से) */
        fun custom(body: Int, cap: Int, ring: Int): TwTheme {
            val darkBody = luminance(body) < 0.35
            return TwTheme(CUSTOM, body, mix(body, 0xFF000000.toInt(), 0.18f), mix(body, 0xFF000000.toInt(), 0.65f), mix(body, 0xFF000000.toInt(), 0.15f),
                cap, ring, if (luminance(cap) < 0.45) 0xFFF3F1EA.toInt() else 0xFF1B1B1B.toInt(),
                mix(body, if (darkBody) 0xFF000000.toInt() else 0xFFFFFFFF.toInt(), 0.25f), if (darkBody) 0xFFEDEBE5.toInt() else 0xFF2A2A2A.toInt())
        }

        fun mix(a: Int, b: Int, t: Float): Int {
            fun ch(s: Int) = (((a shr s) and 0xFF) * (1 - t) + ((b shr s) and 0xFF) * t).toInt().coerceIn(0, 255)
            return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        fun luminance(c: Int): Double {
            fun f(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
            return 0.2126 * f((c shr 16) and 0xFF) + 0.7152 * f((c shr 8) and 0xFF) + 0.0722 * f(c and 0xFF)
        }

        fun contrast(a: Int, b: Int): Double {
            val x = luminance(a); val y = luminance(b)
            return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
        }

        /** "#RRGGBB" -> रंग (null = गलत) */
        fun color(s: String): Int? {
            val t = s.trim().removePrefix("#")
            if (t.length != 6 || t.any { it.lowercaseChar() !in "0123456789abcdef" }) return null
            return (0xFF000000 or t.toLong(16)).toInt()
        }

        fun hex(c: Int): String = "#%06X".format(c and 0xFFFFFF)
    }
}
