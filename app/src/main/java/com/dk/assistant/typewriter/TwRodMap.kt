package com.dk.assistant.typewriter

/**
 * 12 दिसंबर 2026 (मालिक: "हर बटन के पीछे अपनी असली धातु की रॉड, बटन दबे तो सिर्फ़ उसी की रॉड नीचे खिंचे"):
 * कौन-सी रॉड किस बटन की और कहाँ - सिर्फ़ हिसाब (Android import नहीं -> JVM test). चित्र [TwPhotoLayers] में
 * असली PNG (rod_lever_vertical / rod_spacebar_bottom_bracket) से बनते हैं.
 *
 * - हर बटन = 1 सीधी कड़ी रॉड (housing के खाँचे से बटन के बीच तक, बटन के पीछे छिपी).
 * - Enter जैसे बहुत लंबे बटन (>= [WIDE_UNITS]) = 2 रॉड.
 * - Spacebar = ऊपर 2 रॉड ([SPACE_ROD_AT]) + नीचे 2 दो-काँटे वाले bracket ([SPACE_BRACKET_AT]), फ़ोटो जैसे.
 *
 * 17 दिसंबर 2026 (मालिक: "बटन दबे तो उससे जुड़ी हर रॉड साथ खिसककर नीचे आए, और जहाँ रॉड जुड़ी है वहाँ भी खिसकना दिखे"):
 * - Shift / ⌫ जैसे 1.5+ इकाई वाले बटन ([twin]) भी 2 रॉड, Enter की तरह - ऐसी जगह जहाँ दूसरी रॉड न हो ([spread]).
 * - हर रॉड पर एक धातु का collar ([collarRect], rod_collar.png) खाँचे के मुँह पर आधा अंदर: सीधी चिकनी रॉड का खिसकना
 *   आँख को नहीं दिखता, collar खाँचे से बाहर सरकता दिखता है = जोड़ पर खिसकना.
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
    /** इतने या ज़्यादा चौड़े (फ़ोटो की इकाई 1.5) Shift / ⌫ / =\\< = 2 रॉड. 123 / ABC (1.4) के नीचे दूसरी रॉड की खाली जगह
     *  नहीं बचती (Q, A, W और Shift की रॉड के बीच) - वह 1 रॉड पर */
    const val TWIN_UNITS = 1.5f
    private val TWIN_KINDS = setOf(TwKind.SHIFT, TwKind.DELETE, TwKind.SYMBOLS, TwKind.LETTERS, TwKind.MORE)

    /** यह बटन 2 रॉड वाला? (Enter जैसे >= [WIDE_UNITS], या 1.5+ इकाई वाले Shift / ⌫) */
    fun twin(g: TwGeometry, k: TwKeyGeo): Boolean = k.key.kind != TwKind.SPACE &&
        (k.key.width >= WIDE_UNITS || (k.key.kind in TWIN_KINDS && g.unitW(k.key) >= TWIN_UNITS - 0.001f))

    fun build(g: TwGeometry): List<TwRodSpec> {
        val out = ArrayList<TwRodSpec>()
        // 12 दिसंबर 2026 (मालिक: "रॉड लटकते तार जैसी नहीं - सीधी, कड़ी, housing के खाँचों में से निकलती"): रॉड का ऊपरी सिरा
        // housing के अंदर (उसके नीचे वाले किनारे से आधी housing ऊपर) - housing + खाँचा-गाइड रॉड के ऊपर बनते हैं, इसलिए सिरा
        // कभी नहीं दिखता, दबने पर भी नहीं.
        val top = g.housing.b - g.housing.h * 0.5f
        val place = spread(g)
        g.keys.forEachIndexed { i, k ->
            val cap = k.cap
            val bottom = maxOf(top + g.barW * 4f, cap.cy)
            when {
                k.key.kind == TwKind.SPACE -> {
                    for (x in place[i]!!) out.add(TwRodSpec(i, TwRodKind.LEVER, x, top, bottom, g.barW))
                    val bw = cap.h * 0.55f
                    val bt = cap.b - cap.h * 0.3f
                    val bb = minOf(bt + cap.h * 0.95f, g.h - g.dp * 2f).coerceAtLeast(bt + cap.h * 0.5f)
                    for (f in SPACE_BRACKET_AT) out.add(TwRodSpec(i, TwRodKind.BRACKET, cap.l + cap.w * f, bt, bb, bw))
                }
                twin(g, k) -> for (x in place[i]!!) out.add(TwRodSpec(i, TwRodKind.LEVER, x, top, bottom, g.barW))
                else -> out.add(TwRodSpec(i, TwRodKind.LEVER, cap.cx, top, bottom, g.barW))
            }
        }
        return out
    }

    /** पसंदीदा जगह से इतना (बटन की चौड़ाई का हिस्सा) तक बिना घाटे खिसक सकती है; बटन के किनारों से [EDGE] अंदर */
    const val SHIFT_MAX = 0.14f
    const val EDGE = 0.12f

    /**
     * 17 दिसंबर 2026: Space / 2 रॉड वाले बटनों की रॉड कहाँ - पसंदीदा जगह ([SPACE_ROD_AT] / [WIDE_ROD_AT]) के पास वहाँ जहाँ
     * दूसरे बटनों की रॉड से कम से कम एक खाँचा-गाइड ([slotW]) दूर हो, ताकि दो रॉड / खाँचे एक-दूसरे पर न चढ़ें
     * (जैसे Shift की रॉड Q की रॉड पर). बटन index -> रॉडों के x.
     */
    fun spread(g: TwGeometry): Map<Int, FloatArray> {
        val taken = ArrayList<Float>()
        g.keys.forEach { k -> if (k.key.kind != TwKind.SPACE && !twin(g, k)) taken.add(k.cap.cx) }
        val need = slotW(g)
        val out = HashMap<Int, FloatArray>()
        g.keys.forEachIndexed { i, k ->
            val pref = when {
                k.key.kind == TwKind.SPACE -> SPACE_ROD_AT
                twin(g, k) -> WIDE_ROD_AT
                else -> return@forEachIndexed
            }
            val cap = k.cap
            val xs = FloatArray(pref.size)
            pref.forEachIndexed { j, f ->
                var best = cap.l + cap.w * f
                var bestScore = Float.NEGATIVE_INFINITY
                // हर रॉड अपने हिस्से में (पहली बाएँ आधे में, दूसरी दाएँ आधे में) - दोनों कभी एक जगह नहीं
                val lo = if (f < 0.5f) EDGE else 0.5f + EDGE / 2f
                val hi = if (f < 0.5f) 0.5f - EDGE / 2f else 1f - EDGE
                var ff = lo
                while (ff <= hi + 1e-4f) {
                    val x = cap.l + cap.w * ff
                    val clear = (taken.minOfOrNull { kotlin.math.abs(it - x) } ?: Float.MAX_VALUE).coerceAtMost(need)
                    // पहले: दूसरी रॉड से दूरी (एक खाँचे तक), फिर: पसंदीदा जगह के पास (बहुत दूर हो तो थोड़ा घाटा)
                    val off = kotlin.math.abs(ff - f)
                    val score = clear * 1000f - off - (if (off > SHIFT_MAX) need * 400f * (off - SHIFT_MAX) else 0f)
                    if (score > bestScore) { bestScore = score; best = x }
                    ff += 0.01f
                }
                xs[j] = best
                taken.add(best)
            }
            out[i] = xs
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

    /** collar की चौड़ाई = दिखती रॉड-पट्टी का [COLLAR_W] गुना; ऊँचाई = चौड़ाई x [COLLAR_ASPECT] (PNG 76 x 38) */
    const val COLLAR_W = 2.1f
    const val COLLAR_ASPECT = 0.5f

    /** रॉड [cx] का collar: बीच खाँचा-गाइड के निचले किनारे पर (आराम में आधा खाँचे के अंदर), दबने पर रॉड के साथ बाहर */
    fun collarRect(g: TwGeometry, cx: Float): TwRect {
        val w = g.barW * COLLAR_W
        val h = w * COLLAR_ASPECT
        val cy = slotRect(g, cx).b
        return TwRect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
    }

    fun byKey(specs: List<TwRodSpec>): Map<Int, List<Int>> =
        specs.withIndex().groupBy({ it.value.key }, { it.index })
}
