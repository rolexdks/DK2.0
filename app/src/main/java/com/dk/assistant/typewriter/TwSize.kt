package com.dk.assistant.typewriter

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 9 दिसंबर 2026 (मालिक: "Gboard जैसा Resize"): कीबोर्ड का आकार + जगह.
 * फ़ोन / टैबलेट और खड़ा / लेटा - चारों के लिए अलग सेव ([profile]). सब dp में (स्क्रीन की density बदले तब भी सही).
 *
 * सीमा ([limits]): छोटे से छोटा = हर बटन का छूने का खाना करीब 40dp ऊँचा (कम से कम [MIN_ROW_DP]) और 30dp चौड़ा;
 * बड़े से बड़ा = स्क्रीन की पूरी चौड़ाई और स्क्रीन की ऊँचाई का 60%. Android import नहीं -> JVM test.
 */
data class TwSize(
    /** कीबोर्ड (पट्टी समेत) की ऊँचाई */
    val heightDp: Float,
    /** स्क्रीन की चौड़ाई का हिस्सा (0..1) */
    val widthFrac: Float = 1f,
    /** खाली बची चौड़ाई में कहाँ: -1 = बिल्कुल बाएँ, 0 = बीच, 1 = दाएँ */
    val offsetX: Float = 0f,
    /** नीचे से कितना ऊपर (तैरता / एक-हाथ) */
    val bottomDp: Float = 0f,
) {
    fun save(): String = "$heightDp;$widthFrac;$offsetX;$bottomDp"

    data class Limits(val minH: Float, val maxH: Float, val minWFrac: Float, val maxBottom: Float)

    /** सीमा के अंदर: ऊँचाई min..max, ऊपर खिसकाना इतना कि कीबोर्ड + नीचे की जगह स्क्रीन के 60% से ऊपर न जाए */
    fun clamp(l: Limits): TwSize {
        val hh = heightDp.coerceIn(l.minH, l.maxH)
        val room = max(0f, l.maxH - hh)
        return TwSize(hh, widthFrac.coerceIn(l.minWFrac, 1f), offsetX.coerceIn(-1f, 1f), bottomDp.coerceIn(0f, room))
    }

    /** px में: कीबोर्ड का बायाँ किनारा (screenW = पूरी चौड़ाई px) */
    fun leftPx(screenW: Float): Float {
        val fw = screenW * widthFrac
        val free = screenW - fw
        return free / 2f * (1f + offsetX)
    }

    companion object {
        const val MIN_ROW_DP = 38f
        const val MIN_KEY_W_DP = 30f
        const val MAX_H_FRAC = 0.6f
        /** पट्टी + कंघी + नीचे की पिनें (dp, [TwGeometry] की सबसे छोटी सीमाएँ) - बटन-पंक्तियों के अलावा */
        const val CHROME_MIN_DP = 30f + 12f + 16f

        fun profile(tablet: Boolean, landscape: Boolean): String = (if (tablet) "tablet" else "phone") + "_" + (if (landscape) "land" else "port")

        fun parse(s: String?): TwSize? {
            val f = s?.split(';')?.mapNotNull { it.toFloatOrNull() } ?: return null
            if (f.size != 4) return null
            return TwSize(f[0], f[1], f[2], f[3])
        }

        /** पंक्तियों के लिए ऊँचाई (dp) जिसमें हर पंक्ति [rowDp] की हो */
        fun heightFor(rows: Int, rowDp: Float): Float {
            // TwGeometry: छोटे आकार पर पंक्तियाँ ~ 62% ऊँचाई (बाकी पट्टी / कंघी / पिनें), पर उनकी सबसे छोटी सीमा [CHROME_MIN_DP]
            val byFrac = rows * rowDp / 0.6f
            return max(byFrac, rows * rowDp + CHROME_MIN_DP + 8f)
        }

        fun limits(screenWdp: Float, screenHdp: Float, rows: Int): Limits {
            val maxH = screenHdp * MAX_H_FRAC
            val minH = min(heightFor(rows, MIN_ROW_DP), maxH)
            // 10 गोल बटन (अंदर की चौड़ाई ~93%) में से हर एक कम से कम 30dp
            val minW = min(1f, (10f * MIN_KEY_W_DP / 0.93f) / screenWdp)
            return Limits(minH, maxH, max(0.3f, minW), max(0f, screenHdp * MAX_H_FRAC - minH))
        }

        /** पहली बार / Reset: तस्वीर का अनुपात (ऊँचाई ≈ 0.66 x चौड़ाई), पर सीमा में */
        fun default(screenWdp: Float, screenHdp: Float, tablet: Boolean, landscape: Boolean, rows: Int): TwSize {
            val l = limits(screenWdp, screenHdp, rows)
            val extra = if (rows > 4) 1.2f else 1f
            val h = when {
                tablet && landscape -> screenHdp * 0.42f
                tablet -> screenHdp * 0.3f
                landscape -> heightFor(rows, 40f)
                else -> screenWdp * 0.66f
            } * extra
            return TwSize(h.roundToInt().toFloat(), 1f, 0f, 0f).clamp(l)
        }
    }
}
