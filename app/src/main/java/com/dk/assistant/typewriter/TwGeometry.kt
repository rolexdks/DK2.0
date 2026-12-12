package com.dk.assistant.typewriter

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Android के RectF जैसा, पर JVM test में भी चले */
data class TwRect(val l: Float, val t: Float, val r: Float, val b: Float) {
    val w: Float get() = r - l
    val h: Float get() = b - t
    val cx: Float get() = (l + r) / 2f
    val cy: Float get() = (t + b) / 2f
    fun contains(x: Float, y: Float) = x >= l && x < r && y >= t && y < b
    fun dx(x: Float): Float = when { x < l -> l - x; x > r -> x - r; else -> 0f }
}

/** एक बटन की जगह: [cap] = दिखने वाला गोल / गोली बटन, [touch] = छूने का पूरा खाना (बीच की खाली जगह भी) */
data class TwKeyGeo(val key: TwKey, val row: Int, val col: Int, val cap: TwRect, val touch: TwRect) {
    val round: Boolean get() = cap.w <= cap.h * 1.08f
}

/**
 * 9 दिसंबर 2026 (मालिक: "तस्वीर जैसा हूबहू + Resize पर हर चीज़ सही अनुपात में छोटी-बड़ी, खिंचे / धुँधले नहीं"):
 * कीबोर्ड के हर हिस्से की जगह - सब कुछ [w] x [h] से गिना जाता है (तस्वीर से नापे अनुपात), इसलिए किसी भी आकार में
 * बटन गोल ही रहते हैं (कभी अंडाकार नहीं) और कला vector से दोबारा बनती है.
 *
 * ऊपर से नीचे: ढाँचे का किनारा -> एक पट्टी (आइकन + भाषा + लहर + भूत + सुझाव) -> स्टील की छड़ + कंघी (टाइप-बार के हुक)
 * -> बटनों की पंक्तियाँ (हर बटन लीवर पर) -> स्पेसबार के नीचे की पिनें / स्प्रिंग -> सामने का किनारा.
 * Android import नहीं -> JVM test.
 */
class TwGeometry(
    val w: Float,
    val h: Float,
    /** px प्रति dp */
    val dp: Float,
    val rows: List<List<TwKey>>,
    /** बटन का आकार: खाने का कितना हिस्सा (Settings "बटन का आकार") */
    val keyScale: Float = DEFAULT_KEY_SCALE,
    val split: Boolean = false,
    /**
     * 12 दिसंबर 2026 (मालिक: "DK कीबोर्ड 1 = reference फ़ोटो 1:1, असली raster + हर बटन की अपनी हिलती रॉड"):
     * true = फ़ोटो वाला रूप ([TwPhotoLayers]) - ऊपर दो पट्टियाँ (Tier 1 = आइकन / भाषा / लहर, Tier 2 = सुझाव), उनके नीचे
     * चमकदार आड़ी धुरी (cavity फ़ोटो में ठीक [PHOTO_AXLE] पर), फिर बटन. false = पुराना vector रूप (जैसा था).
     */
    val photo: Boolean = false,
) {
    val body = TwRect(0f, 0f, w, h)
    val corner: Float = min(w, h) * 0.06f
    /** अंदर की ट्रे = काली ज़मीन + बेज प्लेट (पुराना नाम, [well] जैसा) */
    val tray: TwRect
    val strip: TwRect
    /** काली (चमड़े जैसी) ज़मीन - रॉड, टाइपबार और ऊपर की पंक्तियाँ इसी में */
    val well: TwRect
    val wellCorner: Float
    /** काली ज़मीन / बेज प्लेट के दोनों ओर के गहरे-धूसर पट्टे की चौड़ाई */
    val sideStrip: Float
    /** नीचे की ढलान वाली बेज प्लेट (आख़िरी दो पंक्तियाँ इस पर) */
    val base: TwRect
    val baseTop: Float
    val baseCorner: Float
    /** ऊपर की आड़ी एल्युमिनियम रॉड */
    val rodY: Float
    val rodH: Float
    val rodL: Float
    val rodR: Float
    /** रॉड के सिरों के पेंच का व्यास */
    val screwD: Float
    /** टाइपबार की दिखती चौड़ाई */
    val barW: Float
    /** स्पेसबार के नीचे के रोलर कहाँ तक (कोई लंबी रॉड नहीं) */
    val railY: Float
    val pitch: Float
    val rowPitch: Float
    val capD: Float
    val keys: List<TwKeyGeo>
    val rowCenters: List<Float>
    /** split में बीच की खाली जगह (x), नहीं तो null */
    val splitGap: TwRect?
    /** बटनों की पंक्तियाँ कहाँ से कहाँ तक */
    val keysTop: Float
    val keysBottom: Float
    /** फ़ोटो रूप: Tier 2 सुझाव-पट्टी ([strip] = Tier 1 के ठीक नीचे). पुराना रूप = null */
    val suggest: TwRect?
    /** पट्टियों के नीचे से बटन शुरू (छूना यहाँ से) */
    val stripBottom: Float get() = suggest?.b ?: strip.b

    init {
        val n = max(1, rows.size)
        val innerL: Float
        val innerR: Float
        val pillD: Float
        if (photo) {
            // reference फ़ोटो (800 x 566, फ्रेम 750 x 517) से नापे अनुपात
            strip = TwRect(w * PHOTO_BAR_SIDE, h * PHOTO_T1_TOP, w - w * PHOTO_BAR_SIDE, h * PHOTO_T1_BOTTOM)
            suggest = TwRect(strip.l, strip.b, strip.r, h * PHOTO_T2_BOTTOM)
            well = TwRect(w * 0.05f, h * PHOTO_T2_BOTTOM, w * 0.95f, h * PHOTO_WELL_BOTTOM)
            tray = well
            wellCorner = corner * 0.45f
            sideStrip = max(3f * dp, w * 0.02f)
            keysTop = h * PHOTO_KEYS_TOP
            keysBottom = h * PHOTO_KEYS_BOTTOM
            rowPitch = (keysBottom - keysTop) / n
            innerL = w * PHOTO_INNER
            innerR = w - w * PHOTO_INNER
        } else {
            // 11 दिसंबर 2026: सारे अनुपात reference फोटो (766 x 513) से नापे
            val margin = h * 0.022f
            val stripH = (h * 0.118f).coerceIn(30f * dp, 46f * dp).coerceAtMost(h * 0.2f)
            val sideIn = w * 0.035f
            strip = TwRect(sideIn, margin, w - sideIn, margin + stripH)
            suggest = null
            val topMech = (h * 0.097f).coerceIn(14f * dp, 34f * dp)
            val bottomMech = (h * 0.134f).coerceIn(18f * dp, 40f * dp)
            val frameSide = w * 0.024f
            val lipH = (h * 0.048f).coerceIn(6f * dp, 16f * dp)
            well = TwRect(frameSide, strip.b + h * 0.012f, w - frameSide, h - lipH)
            tray = well
            wellCorner = corner * 0.45f
            sideStrip = max(3f * dp, w * 0.02f)
            keysTop = strip.b + topMech
            keysBottom = h - bottomMech
            rowPitch = (keysBottom - keysTop) / n
            innerL = w * 0.035f
            innerR = w - w * 0.035f
        }
        val gapW = if (split) (innerR - innerL) * 0.2f else 0f
        val maxUnits = max(10f, rows.maxOfOrNull { r -> r.sumOf { it.width.toDouble() }.toFloat() } ?: 10f)
        pitch = (innerR - innerL - gapW) / maxUnits
        if (photo) {
            // फ़ोटो: गोल बटन = खाने का ~86% (keyScale 0.8 पर), पंक्ति की ऊँचाई का ~84% तक
            capD = min(pitch * keyScale * 1.075f, rowPitch * 0.84f)
            // धुरी cavity फ़ोटो में जहाँ है वहीं (bg_typewriter_cavity.webp)
            rodY = h * PHOTO_AXLE
            rodH = max(2f * dp, h * PHOTO_AXLE_H)
            barW = max(1.6f * dp, capD * TwRodMap.BAR_FRAC)
            pillD = capD * 0.9f
        } else {
            // फोटो: गोल बटन = खाने का ~87%, पंक्ति की ऊँचाई का ~77%
            capD = min(pitch * keyScale * 1.09f, rowPitch * 0.8f)
            rodH = max(3f * dp, capD * 0.24f)
            // फोटो: रॉड का केंद्र पहली पंक्ति के बटन के ऊपरी किनारे से ~0.59 बटन ऊपर
            rodY = max(strip.b + capD * 0.32f, keysTop + rowPitch / 2f - capD / 2f - capD * 0.59f)
            barW = max(1.6f * dp, capD * 0.105f)
            pillD = capD * 0.93f
        }
        rodL = well.l + sideStrip * 0.4f
        rodR = well.r - sideStrip * 0.4f
        screwD = rodH * 1.55f
        val inset = (pitch - capD) / 2f
        val out = ArrayList<TwKeyGeo>()
        val centers = ArrayList<Float>()
        rows.forEachIndexed { ri, row ->
            val cy = keysTop + rowPitch * (ri + 0.5f)
            centers.add(cy)
            val units = row.sumOf { it.width.toDouble() }.toFloat()
            val splitAt = if (split) splitIndex(row) else -1
            var x = (innerL + innerR) / 2f - (units * pitch + gapW) / 2f
            val top = cy - rowPitch / 2f
            val bot = cy + rowPitch / 2f
            row.forEachIndexed { ci, k ->
                if (ci == splitAt) x += gapW
                val cw = k.width * pitch
                val round = k.width <= 1.05f
                val capW = if (round) capD else cw - inset * 2f
                val ch = if (round) capD else pillD
                val cap = TwRect(x + cw / 2f - capW / 2f, cy - ch / 2f, x + cw / 2f + capW / 2f, cy + ch / 2f)
                // छूने का खाना: पूरी पंक्ति की ऊँचाई; पंक्ति के सिरों पर किनारे तक
                val tl = if (ci == 0) 0f else x
                val tr = if (ci == row.lastIndex) w else x + cw
                val tt = if (ri == 0) stripBottom else top
                val tb = if (ri == rows.lastIndex) h else bot
                out.add(TwKeyGeo(k, ri, ci, cap, TwRect(tl, tt, tr, tb)))
                x += cw
            }
        }
        keys = out
        rowCenters = centers
        splitGap = if (split) TwRect((w - gapW) / 2f, keysTop, (w + gapW) / 2f, keysBottom) else null
        // बेज प्लेट: आख़िरी दो पंक्तियाँ (फोटो: दूसरी और तीसरी पंक्ति के बीच से शुरू)
        baseTop = if (n >= 3) centers[n - 2] - rowPitch * 0.56f else keysTop + rowPitch * 0.1f
        // फोटो: प्लेट के नीचे काली धँसी पट्टी (~5% ऊँचाई), फिर क्रीम फ्रेम
        base = TwRect(well.l, baseTop, well.r, well.b - max(4f * dp, h * 0.048f))
        baseCorner = corner * 0.35f
        railY = keysBottom + (h - keysBottom) * 0.34f
    }

    /** यह बटन नीचे (x, y) पर? पंक्ति = y से, फिर उसमें सबसे पास वाला (बीच की खाली जगह भी किसी बटन की) */
    fun hit(x: Float, y: Float): TwKeyGeo? {
        if (keys.isEmpty() || y < stripBottom) return null
        val ri = rowCenters.indices.minByOrNull { abs(rowCenters[it] - y) } ?: return null
        val inRow = keys.filter { it.row == ri }
        splitGap?.let { g -> if (x >= g.l && x < g.r) return null }
        return inRow.minByOrNull { it.touch.dx(x) + abs(it.cap.cx - x) * 0.001f }
    }

    /** लैंडस्केप / छोटे आकार में भी छूने का खाना कम से कम इतना? */
    fun minTouchDp(): Float = min(pitch, rowPitch) / dp

    companion object {
        const val DEFAULT_KEY_SCALE = 0.8f

        // ---- फ़ोटो रूप के अनुपात (कीबोर्ड की ऊँचाई / चौड़ाई के हिस्से)
        const val PHOTO_BAR_SIDE = 0.045f
        const val PHOTO_T1_TOP = 0.012f
        const val PHOTO_T1_BOTTOM = 0.118f
        const val PHOTO_T2_BOTTOM = 0.208f
        /** bg_typewriter_cavity.webp में धुरी का केंद्र (ऊँचाई का 24%) - tools/kb1_photo/README.md */
        const val PHOTO_AXLE = 0.240f
        const val PHOTO_AXLE_H = 0.011f
        const val PHOTO_KEYS_TOP = 0.275f
        const val PHOTO_KEYS_BOTTOM = 0.855f
        /** cavity का अंदरूनी तल कहाँ खत्म (नीचे का क्रीम किनारा उसके बाद) */
        const val PHOTO_WELL_BOTTOM = 0.927f
        const val PHOTO_INNER = 0.055f

        /** split: पंक्ति आधी कहाँ से (इकाइयों के हिसाब से) */
        fun splitIndex(row: List<TwKey>): Int {
            val spaces = row.withIndex().filter { it.value.kind == TwKind.SPACE }
            if (spaces.size == 2) return spaces[1].index
            val total = row.sumOf { it.width.toDouble() }
            var acc = 0.0
            row.forEachIndexed { i, k ->
                if (acc + k.width / 2.0 >= total / 2.0) return i
                acc += k.width
            }
            return row.size / 2
        }
    }
}
