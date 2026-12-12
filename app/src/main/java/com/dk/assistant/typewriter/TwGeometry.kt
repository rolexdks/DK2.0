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
     * true = फ़ोटो वाला रूप ([TwPhotoLayers]). 12 दिसंबर 2026 (दूसरा बदलाव, मालिक: "flat, बिना फ्रेम, एक ही पट्टी"):
     * ऊपर किनारे से किनारे एक पट्टी ([FLAT_BAR_DP]), उसके नीचे धुरी-housing ([housing], रॉड इसी के खाँचों में घुसती हैं),
     * फिर बटन (दोनों ओर [FLAT_SIDE_DP]). false = पुराना vector रूप (जैसा था).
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
    /** फ़ोटो (flat) रूप: पट्टी के ठीक नीचे की धुरी-housing (axle_housing.webp). पुराना रूप = धुरी के आसपास की पतली पट्टी */
    val housing: TwRect

    init {
        val n = max(1, rows.size)
        val innerL: Float
        val innerR: Float
        val pillD: Float
        if (photo) {
            // 12 दिसंबर 2026 (मालिक: "बाहर का मोटा 3D फ्रेम / ट्रे नहीं - Gboard जैसा flat, किनारे से किनारे; सिर्फ़ एक पट्टी ~46dp"):
            // पट्टी (0..w) -> धुरी-housing (फ़ोटो के अनुपात में) -> बटन (दोनों ओर कम से कम 12dp) -> Space के bracket की जगह
            val barH = (FLAT_BAR_DP * dp).coerceAtMost(h * 0.2f)
            strip = TwRect(0f, 0f, w, barH)
            suggest = null
            val hh = (w * FLAT_HOUSING_ASPECT).coerceIn(16f * dp, 30f * dp).coerceAtMost(h * 0.12f)
            housing = TwRect(0f, barH, w, barH + hh)
            well = TwRect(0f, barH, w, h)
            tray = well
            wellCorner = 0f
            sideStrip = 0f
            keysTop = housing.b + FLAT_GAP_DP * dp
            keysBottom = h - max(FLAT_BOTTOM_DP * dp, h * 0.05f)
            rowPitch = (keysBottom - keysTop) / n
            innerL = max(FLAT_SIDE_DP * dp, w * 0.03f)
            innerR = w - innerL
        } else {
            // 11 दिसंबर 2026: सारे अनुपात reference फोटो (766 x 513) से नापे
            val margin = h * 0.022f
            val stripH = (h * 0.118f).coerceIn(30f * dp, 46f * dp).coerceAtMost(h * 0.2f)
            val sideIn = w * 0.035f
            strip = TwRect(sideIn, margin, w - sideIn, margin + stripH)
            suggest = null
            housing = TwRect(0f, 0f, 0f, 0f)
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
        val maxUnits = max(10f, rows.maxOfOrNull { r -> r.sumOf { unitW(it).toDouble() }.toFloat() } ?: 10f)
        pitch = (innerR - innerL - gapW) / maxUnits
        if (photo) {
            // फ़ोटो: गोल बटन = खाने का ~86% (keyScale 0.8 पर), पंक्ति की ऊँचाई का ~84% तक
            capD = min(pitch * keyScale * 1.075f, rowPitch * 0.84f)
            // धुरी axle_housing.webp में जहाँ है वहीं
            rodY = housing.t + housing.h * FLAT_AXLE
            rodH = max(2f * dp, housing.h * FLAT_AXLE_H)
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
        rodL = if (photo) 0f else well.l + sideStrip * 0.4f
        rodR = if (photo) w else well.r - sideStrip * 0.4f
        screwD = rodH * 1.55f
        val inset = (pitch - capD) / 2f
        val out = ArrayList<TwKeyGeo>()
        val centers = ArrayList<Float>()
        rows.forEachIndexed { ri, row ->
            val cy = keysTop + rowPitch * (ri + 0.5f)
            centers.add(cy)
            val units = row.sumOf { unitW(it).toDouble() }.toFloat()
            val splitAt = if (split) splitIndex(row) else -1
            var x = (innerL + innerR) / 2f - (units * pitch + gapW) / 2f
            val top = cy - rowPitch / 2f
            val bot = cy + rowPitch / 2f
            row.forEachIndexed { ci, k ->
                if (ci == splitAt) x += gapW
                val cw = unitW(k) * pitch
                val round = unitW(k) <= 1.05f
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

    /**
     * फ़ोटो (flat) रूप की चौड़ाइयाँ (मालिक की spec): Shift / ⌫ 1.5, 123 1.4, ☺ 1.0, Space 4.6, Enter 2.2.
     * सिर्फ़ अक्षरों वाले पन्ने के मानक बटन (बाकी पन्ने / Phone / split जैसे थे). पुराना रूप = [TwKey.width].
     */
    fun unitW(k: TwKey): Float {
        if (!photo) return k.width
        return when {
            (k.kind == TwKind.SHIFT || k.kind == TwKind.DELETE || k.kind == TwKind.MORE) && abs(k.width - 1.45f) < 0.01f -> FLAT_SHIFT_W
            (k.kind == TwKind.SYMBOLS || k.kind == TwKind.LETTERS) && abs(k.width - 1.45f) < 0.01f -> FLAT_123_W
            k.kind == TwKind.SPACE && abs(k.width - 4.9f) < 0.01f -> FLAT_SPACE_W
            k.kind == TwKind.ENTER && abs(k.width - 2.6f) < 0.01f -> FLAT_ENTER_W
            else -> k.width
        }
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

        // ---- 12 दिसंबर 2026 flat रूप (dp / फ़ोटो के अनुपात) - tools/kb1_photo/README.md
        const val FLAT_BAR_DP = 46f
        const val FLAT_SIDE_DP = 12f
        const val FLAT_GAP_DP = 6f
        const val FLAT_BOTTOM_DP = 12f
        /** axle_housing.webp = 1440 x 96 (ऊँचाई / चौड़ाई) */
        const val FLAT_HOUSING_ASPECT = 96f / 1440f
        /** housing में धुरी का केंद्र और मोटाई (ऊँचाई का हिस्सा) */
        const val FLAT_AXLE = 0.55f
        const val FLAT_AXLE_H = 0.27f
        const val FLAT_SHIFT_W = 1.5f
        const val FLAT_123_W = 1.4f
        const val FLAT_SPACE_W = 4.6f
        const val FLAT_ENTER_W = 2.2f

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
