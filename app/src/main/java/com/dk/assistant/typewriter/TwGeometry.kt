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
    /** 10 दिसंबर 2026 (मालिक: "render वाली तस्वीर जैसा हूबहू"): असली फ़ोटो-skin - ऊपर टाइपबार के पंखे के लिए ज़्यादा जगह */
    val photo: Boolean = false,
) {
    val body = TwRect(0f, 0f, w, h)
    val corner: Float = min(w, h) * 0.065f
    /** अंदर की धातु की ट्रे (जिसमें लीवर / कंघी दिखते हैं) */
    val tray: TwRect
    val strip: TwRect
    /** पीछे की आड़ी स्टील छड़ (कंघी इसी पर) */
    val rodY: Float
    val rodH: Float
    /** कंघी के हुक ऊपर कहाँ तक */
    val combTop: Float
    /** लीवर (टाइप-बार) ऊपर इसी ऊँचाई पर टिके */
    val pivotY: Float
    /** स्पेसबार के नीचे की आड़ी छड़ */
    val railY: Float
    /** सामने का उठा किनारा कहाँ से */
    val lipTop: Float
    val pitch: Float
    val rowPitch: Float
    val capD: Float
    val keys: List<TwKeyGeo>
    val rowCenters: List<Float>
    /** split में बीच की खाली जगह (x), नहीं तो null */
    val splitGap: TwRect?
    /** बटनों की पंक्तियाँ कहाँ से कहाँ तक (photo skin की प्लेट इन्हीं पर बँटती है) */
    val keysTop: Float
    val keysBottom: Float

    init {
        val margin = h * 0.022f
        val stripH = (h * 0.125f).coerceIn(30f * dp, 48f * dp).coerceAtMost(h * 0.2f)
        val topMech = if (photo) margin + stripH else (h * 0.095f).coerceIn(12f * dp, 30f * dp)
        val bottomMech = if (photo) h * 0.15f else (h * 0.125f).coerceIn(16f * dp, 38f * dp)
        val sideIn = w * 0.045f
        strip = TwRect(sideIn, margin, w - sideIn, margin + stripH)
        tray = TwRect(w * 0.022f, strip.b - stripH * 0.15f, w - w * 0.022f, h - bottomMech * 0.28f)
        rodH = max(2.5f * dp, topMech * 0.16f)
        rodY = strip.b + topMech * 0.38f
        combTop = strip.b + topMech * 0.08f
        pivotY = rodY + rodH * 0.5f
        keysTop = strip.b + topMech
        keysBottom = h - bottomMech
        lipTop = h - bottomMech * 0.30f
        railY = keysBottom + bottomMech * 0.34f
        val n = max(1, rows.size)
        rowPitch = (keysBottom - keysTop) / n
        val innerL = w * 0.035f
        val innerR = w - w * 0.035f
        val gapW = if (split) (innerR - innerL) * 0.2f else 0f
        val maxUnits = max(10f, rows.maxOfOrNull { r -> r.sumOf { it.width.toDouble() }.toFloat() } ?: 10f)
        pitch = (innerR - innerL - gapW) / maxUnits
        capD = min(pitch * keyScale, rowPitch * 0.84f)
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
                val capW = if (k.width <= 1.05f) capD else cw - inset * 2f
                val cap = TwRect(x + cw / 2f - capW / 2f, cy - capD / 2f, x + cw / 2f + capW / 2f, cy + capD / 2f)
                // छूने का खाना: पूरी पंक्ति की ऊँचाई; पंक्ति के सिरों पर किनारे तक
                val tl = if (ci == 0) 0f else x
                val tr = if (ci == row.lastIndex) w else x + cw
                val tt = if (ri == 0) strip.b else top
                val tb = if (ri == rows.lastIndex) h else bot
                out.add(TwKeyGeo(k, ri, ci, cap, TwRect(tl, tt, tr, tb)))
                x += cw
            }
        }
        keys = out
        rowCenters = centers
        splitGap = if (split) TwRect((w - gapW) / 2f, keysTop, (w + gapW) / 2f, keysBottom) else null
    }

    /** यह बटन नीचे (x, y) पर? पंक्ति = y से, फिर उसमें सबसे पास वाला (बीच की खाली जगह भी किसी बटन की) */
    fun hit(x: Float, y: Float): TwKeyGeo? {
        if (keys.isEmpty() || y < strip.b) return null
        val ri = rowCenters.indices.minByOrNull { abs(rowCenters[it] - y) } ?: return null
        val inRow = keys.filter { it.row == ri }
        splitGap?.let { g -> if (x >= g.l && x < g.r) return null }
        return inRow.minByOrNull { it.touch.dx(x) + abs(it.cap.cx - x) * 0.001f }
    }

    /** लैंडस्केप / छोटे आकार में भी छूने का खाना कम से कम इतना? */
    fun minTouchDp(): Float = min(pitch, rowPitch) / dp

    companion object {
        const val DEFAULT_KEY_SCALE = 0.8f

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
