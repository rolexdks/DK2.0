package com.dk.assistant.dkkb

import android.graphics.Bitmap

/**
 * 17 दिसंबर 2026 (मालिक: "KB2 में रॉड का काम शुरू करो, जुड़ी पूरी कड़ी साथ नीचे आए"; पहले: "जहाँ-जहाँ से जुड़ा है,
 * वहाँ से भी लगे कि खिसक रहा है").
 *
 * chassis की [top] परत (टोपियाँ, लीवर, जोड़) में हर अलग धातु का टुकड़ा = एक "कड़ी" (connected component).
 * हर बटन के नीचे की गोल टोपी जिस कड़ी की है, बटन दबाने पर वह पूरी कड़ी नीचे आती है.
 * यहाँ सिर्फ़ एक बार (परत बदलने पर) हिसाब: हर कड़ी का खाना, उसकी अपनी तस्वीर ([Chain.art], बाकी पारदर्शी) और
 * उसका साँचा ([Chain.mask], पुरानी जगह भरने के लिए). चलते समय कोई नई allocation नहीं.
 */
internal class DkRodLinks(top: Bitmap) {
    class Chain(
        /** chassis px में खाना (2px फैलाया, ताकि नरम किनारे भी साथ चलें) */
        val l: Int, val t: Int, val r: Int, val b: Int,
        /** असली ऊपर-परत के पिक्सेल, सिर्फ़ इसी कड़ी के (बाकी पारदर्शी) */
        val art: Bitmap,
        /** यही आकार, पूरा अपारदर्शी - पुरानी जगह पर प्लेट / typebar वापस दिखाने का साँचा */
        val mask: Bitmap,
        /** नीचे Space की छड़ (shaft) से जुड़ी कड़ी */
        val anchored: Boolean,
        /** पुरानी जगह पर डालने वाली प्लेट की हल्की परछाईं (ARGB) */
        val tint: Int = 0,
    ) {
        /** खड़ी जाली: हर [MESH_STEP] px पर एक पंक्ति - हर पंक्ति अपनी दूरी नीचे (खिंचाव = जोड़ पर खिसकना) */
        val rows = maxOf(1, (b - t + MESH_STEP - 1) / MESH_STEP)
        val off = FloatArray(rows + 1)
        val verts = FloatArray((rows + 1) * 4)
        fun rowY(i: Int) = minOf(t + i * MESH_STEP, b)
    }

    val w = top.width
    val h = top.height
    /** हर पिक्सेल किस कड़ी का (0 = कोई नहीं, n = chains[n-1]) */
    private val owner = ByteArray(w * h)
    val chains: List<Chain>

    init {
        val px = IntArray(w * h)
        top.getPixels(px, 0, w, 0, 0, w, h)
        val lab = IntArray(w * h)
        val queue = IntArray(w * h)
        val out = ArrayList<Chain>()
        var next = 0
        for (start in px.indices) {
            if (lab[start] != 0 || (px[start] ushr 24) <= ALPHA_MIN) continue
            next++
            var head = 0; var tail = 0
            queue[tail++] = start; lab[start] = next
            var l = w; var t = h; var r = 0; var b = 0
            while (head < tail) {
                val p = queue[head++]
                val x = p % w; val y = p / w
                l = minOf(l, x); r = maxOf(r, x)
                t = minOf(t, y); b = maxOf(b, y)
                if (x > 0) tail = visit(px, lab, queue, tail, p - 1, next)
                if (x < w - 1) tail = visit(px, lab, queue, tail, p + 1, next)
                if (y > 0) tail = visit(px, lab, queue, tail, p - w, next)
                if (y < h - 1) tail = visit(px, lab, queue, tail, p + w, next)
            }
            if (tail < MIN_PIXELS || out.size >= MAX_CHAINS) continue
            out += build(px, lab, next, out.size + 1, l, t, r, b)
        }
        chains = out
    }

    private fun visit(px: IntArray, lab: IntArray, q: IntArray, tail: Int, p: Int, id: Int): Int {
        if (lab[p] != 0 || (px[p] ushr 24) <= ALPHA_MIN) return tail
        lab[p] = id
        q[tail] = p
        return tail + 1
    }

    private fun build(px: IntArray, lab: IntArray, id: Int, index: Int, l0: Int, t0: Int, r0: Int, b0: Int): Chain {
        val l = maxOf(0, l0 - GROW); val t = maxOf(0, t0 - GROW)
        val r = minOf(w - 1, r0 + GROW) + 1; val b = minOf(h - 1, b0 + GROW) + 1
        val cw = r - l; val chh = b - t
        // साँचा = कड़ी, [GROW] px फैलाई (पहले आड़ा, फिर खड़ा - तेज़)
        val mine = BooleanArray(cw * chh)
        for (y in t until b) for (x in l until r) if (lab[y * w + x] == id) mine[(y - t) * cw + (x - l)] = true
        val wideRow = BooleanArray(cw * chh)
        for (y in 0 until chh) for (x in 0 until cw) {
            var on = false
            for (dx in -GROW..GROW) { val xx = x + dx; if (xx in 0 until cw && mine[y * cw + xx]) { on = true; break } }
            wideRow[y * cw + x] = on
        }
        val art = IntArray(cw * chh)
        val mask = IntArray(cw * chh)
        var sa = 0L; var sr = 0L; var sg = 0L; var sb = 0L; var n = 0L
        for (y in 0 until chh) for (x in 0 until cw) {
            val i = y * cw + x
            val p = px[(y + t) * w + (x + l)]
            var on = false
            for (dy in -GROW..GROW) { val yy = y + dy; if (yy in 0 until chh && wideRow[yy * cw + x]) { on = true; break } }
            if (!on) {
                // कड़ी के बाहर की हल्की परछाईं (पूरी प्लेट पर) - पुरानी जगह यही भरेंगे, ताकि सफ़ेद धब्बा न दिखे
                val a = p ushr 24
                if (lab[(y + t) * w + (x + l)] == 0 && a in 1..ALPHA_MIN) {
                    sa += a; sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF; n++
                }
                continue
            }
            art[i] = p
            mask[i] = MASK_ON
            if (mine[i]) owner[(y + t) * w + (x + l)] = index.toByte()
        }
        val tint = if (n == 0L) 0 else
            ((sa / n).toInt() shl 24) or ((sr / n).toInt() shl 16) or ((sg / n).toInt() shl 8) or (sb / n).toInt()
        val sx = DKTypewriterKeyboardView.SPRING_X[0]
        val anchored = b0 >= JOIN_Y - 8 && r0 > sx[0] && l0 < sx[1]
        return Chain(l, t, r, b, Bitmap.createBitmap(art, cw, chh, Bitmap.Config.ARGB_8888),
            Bitmap.createBitmap(mask, cw, chh, Bitmap.Config.ARGB_8888), anchored, tint)
    }

    /**
     * chassis px के खाने ([cx]±[hw], [cy]±[hh]) में बटन की टोपी किन कड़ियों की है (index, 0..).
     * चौड़े बटन (Shift / ⌫ / Enter / 123) के नीचे एक से ज़्यादा टोपियाँ = सब कड़ियाँ.
     */
    fun chainsUnder(cx: Float, cy: Float, hw: Float, hh: Float): IntArray {
        val counts = IntArray(chains.size)
        val x0 = maxOf(0, (cx - hw).toInt()); val x1 = minOf(w - 1, (cx + hw).toInt())
        val y0 = maxOf(0, (cy - hh).toInt()); val y1 = minOf(h - 1, (cy + hh).toInt())
        for (y in y0..y1) for (x in x0..x1) {
            val o = owner[y * w + x].toInt()
            if (o > 0) counts[o - 1]++
        }
        val best = counts.maxOrNull() ?: 0
        if (best < MIN_UNDER) return IntArray(0)
        return counts.indices.filter { counts[it] >= MIN_UNDER && counts[it] * 2 >= best }.toIntArray()
    }

    /**
     * 17 दिसंबर 2026 (मालिक: "KB2 के बाकी कीबोर्ड बटन पर भी कड़ी का यही असर जोड़ो"): जिस बटन के ठीक नीचे टोपी नहीं
     * ('.', फ़ोन पैड का 0, हिंदी की 11 बटन वाली पंक्ति) - खाना धीरे-धीरे बड़ा करो, सबसे पास / सबसे ज़्यादा दिखती कड़ी उसकी.
     */
    fun nearestChain(cx: Float, cy: Float): Int {
        for (r in NEAR_STEPS) {
            val c = chainsUnder(cx, cy, r, r)
            if (c.isEmpty()) continue
            if (c.size == 1) return c[0]
            // कई मिलीं = सबसे ज़्यादा पिक्सेल वाली
            val counts = IntArray(chains.size)
            val x0 = maxOf(0, (cx - r).toInt()); val x1 = minOf(w - 1, (cx + r).toInt())
            val y0 = maxOf(0, (cy - r).toInt()); val y1 = minOf(h - 1, (cy + r).toInt())
            for (y in y0..y1) for (x in x0..x1) {
                val o = owner[y * w + x].toInt()
                if (o > 0) counts[o - 1]++
            }
            return c.maxByOrNull { counts[it] } ?: c[0]
        }
        return -1
    }

    fun recycle() = chains.forEach { it.art.recycle(); it.mask.recycle() }

    companion object {
        const val ALPHA_MIN = 60
        /** इससे छोटे टुकड़े (खांचे के किनारे, धूल) कड़ी नहीं */
        const val MIN_PIXELS = 1000
        const val MAX_CHAINS = 100
        const val GROW = 4
        const val MASK_ON = 0xFF000000.toInt()
        /** बटन के नीचे इतने पिक्सेल टोपी के हों तभी वह कड़ी उसकी */
        const val MIN_UNDER = 300
        const val MESH_STEP = 8
        /** [nearestChain] के खाने (chassis px) - छोटे से बड़े */
        val NEAR_STEPS = floatArrayOf(45f, 70f, 100f, 140f)
        /** ऊपर की कड़ियाँ यहाँ नीचे की छड़ वाली परत (rods) से मिलती हैं */
        const val JOIN_Y = 503
        /** जोड़ से इतने ऊपर तक (chassis px) खिसकना धीरे-धीरे शून्य - जोड़ पर टूट नहीं, खिंचाव */
        const val JOIN_FADE = 70f
        /** दबे बटन से इतनी दूरी तक पूरी कड़ी उतनी ही नीचे */
        const val FULL_D = 45f
        /** फिर धीरे-धीरे कम, इतनी दूरी पर [FAR_FRAC] - दूर के जोड़ पर खिसकना दिखे, पर कड़ी फिर भी नीचे */
        const val FAR_D = 345f
        const val FAR_FRAC = 0.45f
        /** Space: छड़ से जुड़ी कड़ियाँ जोड़ पर इतनी नीचे, ऊपर के सिरे पर [SPACE_TOP_FRAC] */
        const val SPACE_JOIN = 0.6f
        const val SPACE_TOP_FRAC = 0.3f

        /** दबे बटन से [d] chassis px दूर कड़ी का हिस्सा कितना नीचे (0..1) */
        fun fall(d: Float): Float = when {
            d <= FULL_D -> 1f
            d >= FAR_D -> FAR_FRAC
            else -> 1f - (1f - FAR_FRAC) * (d - FULL_D) / (FAR_D - FULL_D)
        }

        /** छड़ से जुड़ी कड़ी पर बटन का खिंचाव जोड़ के पास शून्य (छड़ अपनी जगह) */
        fun joinFade(y: Float): Float = ((JOIN_Y - y) / JOIN_FADE).coerceIn(0f, 1f)

        /** Space: छड़ से जुड़ी कड़ी का हिस्सा कितना नीचे (0..1) - नीचे जोड़ पर [SPACE_JOIN], ऊपर [SPACE_TOP_FRAC] */
        fun spacePull(y: Float, top: Int): Float {
            val f = ((y - top) / (JOIN_Y - top).coerceAtLeast(1)).coerceIn(0f, 1f)
            return SPACE_TOP_FRAC + (SPACE_JOIN - SPACE_TOP_FRAC) * f
        }
    }
}
