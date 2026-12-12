package com.dk.assistant.typewriter

/**
 * 12 दिसंबर 2026 (मालिक: "हर बटन के पीछे अपनी असली धातु की रॉड, बटन दबे तो सिर्फ़ उसी की रॉड नीचे खिंचे"):
 * कौन-सी रॉड किस बटन की और कहाँ - सिर्फ़ हिसाब (Android import नहीं -> JVM test). चित्र [TwPhotoLayers] में
 * असली PNG (rod_lever_vertical / rod_spacebar_bottom_bracket) से बनते हैं.
 *
 * - हर बटन = 1 सीधी कड़ी रॉड (housing के खाँचे से बटन के बीच तक, बटन के पीछे छिपी).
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
        // 12 दिसंबर 2026 (मालिक: "रॉड लटकते तार जैसी नहीं - सीधी, कड़ी, housing के खाँचों में से निकलती"): रॉड का ऊपरी सिरा
        // housing के अंदर (उसके नीचे वाले किनारे से आधी housing ऊपर) - housing + खाँचा-गाइड रॉड के ऊपर बनते हैं, इसलिए सिरा
        // कभी नहीं दिखता, दबने पर भी नहीं.
        val top = g.housing.b - g.housing.h * 0.5f
        g.keys.forEachIndexed { i, k ->
            val cap = k.cap
            val bottom = maxOf(top + g.barW * 4f, cap.cy)
            when {
                k.key.kind == TwKind.SPACE -> {
                    for (f in SPACE_ROD_AT) out.add(TwRodSpec(i, TwRodKind.LEVER, cap.l + cap.w * f, top, bottom, g.barW))
                    val bw = cap.h * 0.55f
                    val bt = cap.b - cap.h * 0.3f
                    val bb = minOf(bt + cap.h * 0.95f, g.h - g.dp * 2f).coerceAtLeast(bt + cap.h * 0.5f)
                    for (f in SPACE_BRACKET_AT) out.add(TwRodSpec(i, TwRodKind.BRACKET, cap.l + cap.w * f, bt, bb, bw))
                }
                k.key.width >= WIDE_UNITS -> for (f in WIDE_ROD_AT) out.add(TwRodSpec(i, TwRodKind.LEVER, cap.l + cap.w * f, top, bottom, g.barW))
                else -> out.add(TwRodSpec(i, TwRodKind.LEVER, cap.cx, top, bottom, g.barW))
            }
        }
        return out
    }

    /** बटन -> उसकी रॉडों के index ([build] की सूची में) */
    /** रॉड के ऊपर बैठने वाला खाँचा-गाइड (rod_slot_guide.png): चौड़ाई (px). PNG में खाँचा = चौड़ाई का [SLOT_HOLE] */
    const val SLOT_HOLE = 0.33f
    fun slotW(g: TwGeometry): Float = minOf(g.pitch * 0.5f, g.barW / SLOT_HOLE * 1.15f)
    /** खाँचा-गाइड का ऊपर-नीचे: housing के नीचे वाले किनारे पर आधा अंदर आधा बाहर (PNG 72 x 145, ऊँचाई = 1.5 x चौड़ाई) */
    fun slotRect(g: TwGeometry, cx: Float): TwRect {
        val w = slotW(g)
        val h = w * 1.5f
        return TwRect(cx - w / 2f, g.housing.b - h * 0.55f, cx + w / 2f, g.housing.b + h * 0.45f)
    }

    fun byKey(specs: List<TwRodSpec>): Map<Int, List<Int>> =
        specs.withIndex().groupBy({ it.value.key }, { it.index })
}
