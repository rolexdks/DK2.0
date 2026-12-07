package com.dk.assistant.dkai.core

/**
 * 7 दिसंबर 2026 (मालिक: "DKAI Particle-Based 3D Energy Core"): DK Core के ऊपर का नया रूप - वही कणों वाला गोला,
 * और साथ में बीच के चमकते "DK" अक्षर, नीचे का गोल holographic platform, platform से गोले तक ऊपर जाती ऊर्जा की धाराएँ,
 * गोले के अंदर बहती लहरें. सब GPU पर गणित से (कोई तस्वीर / वीडियो / GIF / 3D model / font file नहीं - APK में कुछ नहीं जुड़ता).
 *
 * यह फ़ाइल pure है (Android import नहीं - JVM test): रंगों के 5 तरीके, गोले / platform की जगह, धारा वाले कण,
 * और धीमे / गर्म फ़ोन पर 60 -> 30 FPS / कम resolution का फ़ैसला ([Adapt]).
 */
object EnergyCore {
    // ------------------------------------------------------------------ रंग के तरीके
    const val P_MODE = "energy_color_mode"
    const val SINGLE = "single"
    const val DUAL = "dual"
    const val SEVEN = "seven"
    const val RAINBOW = "rainbow"
    const val GRADIENT = "gradient"
    const val DEFAULT_MODE = GRADIENT

    /** key to नाम (Settings में यही) */
    val MODES: List<Pair<String, String>> = listOf(
        SINGLE to "एक रंग",
        DUAL to "दो रंग",
        SEVEN to "सात रंग",
        RAINBOW to "इंद्रधनुष (रंग घूमते रहें)",
        GRADIENT to "अपना gradient (मेरे रंग)",
    )

    fun validMode(k: String?): String = if (MODES.any { it.first == k }) k!! else DEFAULT_MODE

    /** shader में हमेशा 7 रंग (uPal[7]) */
    const val PAL = 7

    /** मालिक की तस्वीर जैसे: नीला, फ़िरोज़ी, बैंगनी */
    val DEF_GRADIENT = intArrayOf(0x2563EB, 0x22D3EE, 0xA855F7)
    const val DEF_SINGLE = 0x22D3EE
    val DEF_DUAL = intArrayOf(0x3B82F6, 0xA855F7)
    val SEVEN_SET = intArrayOf(0x2563EB, 0x22D3EE, 0x8B5CF6, 0xEC4899, 0xF59E0B, 0xFACC15, 0x10B981)

    /**
     * pure: तरीका + "मेरे रंग" (Settings › ORB का साइज़ और रंग, 0-5 रंग) -> असली रंग (1..7).
     * मेरे रंग न हों = डिफ़ॉल्ट. इंद्रधनुष = रंग हर frame shader-uniform में बनते हैं ([fill]), यहाँ बस खाली.
     */
    fun colors(mode: String?, mine: List<Int>): IntArray = when (validMode(mode)) {
        SINGLE -> intArrayOf(mine.firstOrNull() ?: DEF_SINGLE)
        DUAL -> when {
            mine.size >= 2 -> intArrayOf(mine[0], mine[1])
            mine.size == 1 -> intArrayOf(mine[0], 0xFFFFFF and lighten(mine[0]))
            else -> DEF_DUAL.copyOf()
        }
        SEVEN -> SEVEN_SET.copyOf()
        RAINBOW -> IntArray(0)
        else -> if (mine.isNotEmpty()) mine.take(PAL).toIntArray() else DEF_GRADIENT.copyOf()
    }.map { it and 0xFFFFFF }.toIntArray()

    private fun lighten(c: Int): Int {
        val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
        return (((r + 255) / 2) shl 16) or (((g + 255) / 2) shl 8) or ((b + 255) / 2)
    }

    /** रंग कितनी तेज़ी से घूमें (चक्कर / सेकंड) - इतना धीमा कि कोई झटका / चमक-कूद नहीं */
    fun drift(mode: String?): Float = when (validMode(mode)) {
        SINGLE -> 0f
        DUAL -> 0.015f
        RAINBOW -> 0.05f
        else -> 0.02f
    }

    /**
     * pure, बिना allocation (हर frame): [out] (21 float = 7 rgb) में shader वाले 7 रंग. [src] = [colors], [t] सेकंड.
     * घेरे में (आख़िरी रंग फिर पहले से जुड़ता) - घूमते रंग कभी "कूदते" नहीं.
     */
    fun fill(src: IntArray, mode: String?, t: Float, out: FloatArray) {
        val d = drift(mode) * t
        val rainbow = src.isEmpty()
        for (i in 0 until PAL) {
            val x = frac(i / PAL.toFloat() + d)
            if (rainbow) { hsv(x, 0.78f, 1f, out, i * 3); continue }
            sample(src, x, out, i * 3)
        }
    }

    /** घेरे वाला gradient: x 0..1 -> रंग (rgb 0..1) [out] में */
    fun sample(src: IntArray, x: Float, out: FloatArray, at: Int) {
        val n = src.size
        if (n == 0) { out[at] = 0.13f; out[at + 1] = 0.83f; out[at + 2] = 0.93f; return }
        val p = frac(x) * n
        val i = p.toInt().coerceIn(0, n - 1)
        val j = (i + 1) % n
        val k = p - i
        for (ch in 0..2) {
            val sh = 16 - ch * 8
            val a = ((src[i] shr sh) and 0xFF) / 255f
            val b = ((src[j] shr sh) and 0xFF) / 255f
            out[at + ch] = a + (b - a) * k
        }
    }

    fun hsv(h: Float, s: Float, v: Float, out: FloatArray, at: Int) {
        val hh = frac(h) * 6f
        val i = hh.toInt() % 6
        val f = hh - hh.toInt()
        val p = v * (1f - s); val q = v * (1f - s * f); val u = v * (1f - s * (1f - f))
        val r: Float; val g: Float; val b: Float
        when (i) {
            0 -> { r = v; g = u; b = p }
            1 -> { r = q; g = v; b = p }
            2 -> { r = p; g = v; b = u }
            3 -> { r = p; g = q; b = v }
            4 -> { r = u; g = p; b = v }
            else -> { r = v; g = p; b = q }
        }
        out[at] = r; out[at + 1] = g; out[at + 2] = b
    }

    private fun frac(x: Float): Float = x - kotlin.math.floor(x)

    /**
     * pure, बिना allocation: गोले / छल्लों / nucleus के रंग ([CoreLook] की पट्टी) चुने रंगों से - हालत की चाल
     * (धड़कन, आवाज़, घुमाव) वही रहती है, सिर्फ़ रंग मालिक के.
     */
    fun tintLook(look: FloatArray, pal: FloatArray) {
        for (ch in 0..2) {
            look[CoreLook.C0 + ch] = pal[ch]
            look[CoreLook.C1 + ch] = pal[6 + ch]
            look[CoreLook.C2 + ch] = pal[12 + ch]
            look[CoreLook.C3 + ch] = pal[18 + ch] * 0.6f + 0.4f
            look[CoreLook.NUC + ch] = pal[3 + ch] * 0.35f + 0.65f
        }
        // तीनों छल्ले साफ़ चमकें (DK Core में हल्के थे)
        if (look[CoreLook.RING_A] < RING_GLOW) look[CoreLook.RING_A] = RING_GLOW
    }

    const val RING_GLOW = 1.5f
    /** Energy Core में छल्लों के कण इतने गुना (पतली चमकती रेखा जैसे, बिखरे डॉट नहीं) */
    const val RING_X = 3

    // ------------------------------------------------------------------ जगह (view के छोटे हिस्से की इकाई: minPx/2)
    /** गोला view के इस हिस्से में (बाकी नीचे platform के लिए) */
    const val ORB_BOX = 0.74f
    /** गोले का बीच (ऊपर की ओर) */
    const val ORB_Y = 0.17f
    /** platform का बीच */
    const val PLAT_Y = -0.80f
    /** गोले की स्क्रीन वाली त्रिज्या = कणों की त्रिज्या 1 का प्रक्षेपण ([CoreShaders.FOCAL] / [CoreShaders.CAM_Z]) */
    val ORB_R: Float = CoreShaders.FOCAL / CoreShaders.CAM_Z * ORB_BOX

    /**
     * pure: गोले वाला viewport (px) [out] = x, y, w, h - view के बीच में, थोड़ा ऊपर. GL का y नीचे से.
     */
    // ---------------------------------------------------------------- पूरी जगह (7 दिसंबर 2026, मालिक: "Energy Core छोटा")
    /** पूरा दृश्य (गोला + छल्ले + platform) इकाइयों में: आधी चौड़ाई, ऊपर, नीचे (बीच = 0) */
    const val SCENE_HALF_W = 0.76f
    const val SCENE_TOP = ORB_Y + ORB_BOX + 0.02f
    const val SCENE_BOT = PLAT_Y - 0.18f
    /** platform के नीचे (माइक वाली पट्टी से ऊपर) छोड़ी जगह - view की ऊँचाई का हिस्सा */
    const val SCENE_FLOOR = 0.03f
    /** असल में दिखने वाली आधी चौड़ाई (छल्ले / platform) - ORB साइज़ बढ़ाने पर भी यह कभी न कटे */
    const val SCENE_VIS_W = 0.64f

    /**
     * pure: पूरे view में दृश्य कहाँ, कितना बड़ा - [out] = इकाई (px), बीच x, बीच y (GL, नीचे से).
     * फ़ोन / टैबलेट / आड़ा - जो छोटा पड़े (चौड़ाई या ऊँचाई) उसी से इकाई, यानी हर स्क्रीन पर पूरा भरा पर कभी कटे नहीं.
     * [k] = ORB साइज़ (Settings, 1 = अपने आप पूरा). platform नीचे टिका (माइक वाली पट्टी से थोड़ा ऊपर), बाकी जगह ऊपर.
     */
    fun scene(w: Int, h: Int, k: Float, out: FloatArray) {
        val ww = w.coerceAtLeast(1).toFloat(); val hh = h.coerceAtLeast(1).toFloat()
        val floor = hh * SCENE_FLOOR
        val byW = ww * 0.98f / (2f * SCENE_HALF_W)
        val byH = (hh - floor) * 0.98f / (SCENE_TOP - SCENE_BOT)
        val u = (minOf(byW, byH) * k.coerceIn(0.5f, 1.5f)).coerceAtMost(minOf(byH, ww * 0.98f / (2f * SCENE_VIS_W))).coerceAtLeast(1f)
        out[0] = u; out[1] = ww / 2f; out[2] = floor - SCENE_BOT * u
    }

    /** pure: [scene] वाले दृश्य में गोले का viewport (px) [out] = x, y, w, h */
    fun orbViewport(u: Float, cx: Float, cy: Float, out: IntArray) {
        val s = (2f * u * ORB_BOX).toInt().coerceAtLeast(1)
        val oy = cy + ORB_Y * u
        out[0] = (cx - s / 2f).toInt(); out[1] = (oy - s / 2f).toInt(); out[2] = s; out[3] = s
    }

    fun orbViewport(w: Int, h: Int, out: IntArray) {
        val minPx = minOf(w, h)
        val s = (minPx * ORB_BOX).toInt().coerceAtLeast(1)
        val cx = w / 2f
        val cy = h / 2f + ORB_Y * minPx / 2f
        out[0] = (cx - s / 2f).toInt(); out[1] = (cy - s / 2f).toInt(); out[2] = s; out[3] = s
    }

    // ------------------------------------------------------------------ धारा वाले कण (platform -> गोला)
    const val STREAM_STRIDE = 4
    /** क्वालिटी के हिसाब से धारा के कण (कुल कणों का छोटा हिस्सा) */
    fun streamCount(q: CoreQuality): Int = when (q) {
        CoreQuality.LOW -> 90
        CoreQuality.MEDIUM -> 140
        CoreQuality.HIGH -> 200
        CoreQuality.ULTRA -> 260
    }
    /** कितनी धाराएँ गोले में मिलती हैं */
    const val LANES = 5

    /** pure: हर कण = बीज (0..1), धारा (0..1 कोण), रफ़्तार (चक्कर / सेकंड), आकार. तय बीज - हर बार वही */
    fun buildStream(n: Int, out: FloatArray, seed: Long = 20261207L): Int {
        var s = seed xor 0x5DEECE66DL
        fun next(): Float { s = (s * 0x5DEECE66DL + 0xBL) and ((1L shl 48) - 1); return ((s ushr 24).toInt() and 0xFFFFFF) / 16_777_216f }
        for (i in 0 until n) {
            val o = i * STREAM_STRIDE
            val lane = (i % LANES) / LANES.toFloat() + (next() - 0.5f) * 0.06f
            out[o] = next()
            out[o + 1] = frac(lane)
            out[o + 2] = 0.22f + next() * 0.2f
            out[o + 3] = 0.010f + next() * 0.012f
        }
        return n
    }

    // ------------------------------------------------------------------ धीमा / गर्म फ़ोन: 60 -> 30 FPS, फिर कम resolution
    /**
     * pure: हर 2 सेकंड का हिसाब. लक्ष्य 60 FPS. सबसे कम क्वालिटी पर भी धीमा, या फ़ोन गर्म ([hot]) = पहले 30 FPS (और चमक कम),
     * फिर भी धीमा / गर्म = resolution [LOW_RES] गुना. लंबे समय ([BACK_AFTER_MS]) तक ठीक = एक-एक कदम वापस (धीरे-धीरे).
     */
    class Adapt {
        var half = false; private set
        var res = 1f; private set
        private var goodMs = 0f
        var changes = 0; private set

        /** [atLowest] = कणों की क्वालिटी पहले ही सबसे कम. [avgMs] = दिखे frame के बीच औसत समय. true = resolution बदला */
        fun window(avgMs: Float, workMs: Float, atLowest: Boolean, hot: Boolean): Boolean {
            val slow = avgMs > (if (half) SLOW_HALF_MS else CoreQuality.Governor.SLOW_MS) && atLowest
            if (hot || slow) {
                goodMs = 0f
                if (!half) { half = true; changes++; return false }
                if (res > LOW_RES) { res = LOW_RES; changes++; return true }
                return false
            }
            if (workMs < FAST_WORK_MS) goodMs += CoreQuality.Governor.WINDOW_MS else goodMs = 0f
            if (goodMs >= BACK_AFTER_MS) {
                goodMs = 0f
                if (res < 1f) { res = 1f; changes++; return true }
                if (half) { half = false; changes++ }
            }
            return false
        }

        companion object {
            const val SLOW_HALF_MS = 40f      // 30 FPS पर भी ~25 FPS से कम
            const val FAST_WORK_MS = 6f
            const val BACK_AFTER_MS = 15_000f
            const val LOW_RES = 0.75f
        }
    }

    /** pure: Android का thermal status (0 = ठंडा ... 2 = MODERATE) -> गर्म? */
    fun hot(thermalStatus: Int): Boolean = thermalStatus >= 2
}
