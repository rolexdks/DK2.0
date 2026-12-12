package com.dk.assistant.typewriter

/**
 * 12 दिसंबर 2026 (मालिक: "हर बटन के पीछे अपनी असली धातु की रॉड, बटन दबे तो सिर्फ़ उसी की रॉड नीचे खिंचे"):
 * कौन-सी रॉड किस बटन की और कहाँ - सिर्फ़ हिसाब (Android import नहीं -> JVM test). चित्र [TwPhotoLayers] में
 * असली PNG (rod_vertical_lever / rod_spacebar_bottom_bracket) से बनते हैं.
 *
 * - हर बटन = 1 खड़ी रॉड (धुरी से बटन के बीच तक, बटन के पीछे छिपी).
 * - Enter जैसे बहुत लंबे बटन (>= [WIDE_UNITS]) = 2 रॉड.
 * - Spacebar = ऊपर 2 रॉड ([SPACE_ROD_AT]) + नीचे 2 दो-काँटे वाले bracket ([SPACE_BRACKET_AT]), फ़ोटो जैसे.
 */
enum class TwRodKind { LEVER, BRACKET }

/** [cx] = रॉड की पट्टी का बीच, [top]..[bottom] = ऊपर-नीचे, [w] = दिखती पट्टी (lever) / पूरे bracket की चौड़ाई. सब px, कीबोर्ड के अंदर */
data class TwRodSpec(val key: Int, val kind: TwRodKind, val cx: Float, val top: Float, val bottom: Float, val w: Float)

object TwRodMap {
    /** दिखती रॉड-पट्टी = गोल बटन के व्यास का 11% */
    const val BAR_FRAC = 0.11f
    const val WIDE_UNITS = 2.0f
    val SPACE_ROD_AT = floatArrayOf(0.27f, 0.73f)
    val SPACE_BRACKET_AT = floatArrayOf(0.18f, 0.82f)
    val WIDE_ROD_AT = floatArrayOf(0.3f, 0.7f)

    fun build(g: TwGeometry): List<TwRodSpec> {
        val out = ArrayList<TwRodSpec>()
        // हुक धुरी के ऊपर से लिपटे: रॉड का सिरा धुरी के ऊपरी किनारे से एक पट्टी-मोटाई ऊपर
        val top = g.rodY - g.rodH / 2f - g.barW * 1.2f
        g.keys.forEachIndexed { i, k ->
            val cap = k.cap
            val bottom = maxOf(top + g.barW * 4f, cap.cy)
            when {
                k.key.kind == TwKind.SPACE -> {
                    for (f in SPACE_ROD_AT) out.add(TwRodSpec(i, TwRodKind.LEVER, cap.l + cap.w * f, top, bottom, g.barW))
                    val bw = cap.h * 0.55f
                    val bt = cap.b - cap.h * 0.3f
                    val bb = minOf(bt + cap.h * 0.95f, g.h * TwGeometry.PHOTO_WELL_BOTTOM).coerceAtLeast(bt + cap.h * 0.5f)
                    for (f in SPACE_BRACKET_AT) out.add(TwRodSpec(i, TwRodKind.BRACKET, cap.l + cap.w * f, bt, bb, bw))
                }
                k.key.width >= WIDE_UNITS -> for (f in WIDE_ROD_AT) out.add(TwRodSpec(i, TwRodKind.LEVER, cap.l + cap.w * f, top, bottom, g.barW))
                else -> out.add(TwRodSpec(i, TwRodKind.LEVER, cap.cx, top, bottom, g.barW))
            }
        }
        return out
    }

    /** बटन -> उसकी रॉडों के index ([build] की सूची में) */
    fun byKey(specs: List<TwRodSpec>): Map<Int, List<Int>> =
        specs.withIndex().groupBy({ it.value.key }, { it.index })
}
