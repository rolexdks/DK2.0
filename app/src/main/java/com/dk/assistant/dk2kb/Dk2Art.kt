package com.dk.assistant.dk2kb

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader

/**
 * 12 दिसंबर 2026 (मालिक की भेजी फ़ोटो जैसा, हू-ब-हू): DK कीबोर्ड 2 की चाबियाँ अब पूरी कोड से (कोई webp नहीं, APK हल्का).
 * हर चाबी = क्रोम की पतली अँगूठी (बाहर उजली, अंदर के किनारे पर बारीक दाँत / knurl) + सफ़ेद-क्रीम सपाट चेहरा;
 * ⌫ = वही अँगूठी + लाल चेहरा. हर आकार का तैयार bitmap और नरम छाया cache में (हर frame में दोबारा नहीं बनता).
 */
class Dk2Art(c: Context) {
    private fun load(c: Context, n: String): Bitmap? = runCatching { c.assets.open("kb2/$n.webp").use { BitmapFactory.decodeStream(it) } }.getOrNull()

    /** थीम कार्ड: DK कीबोर्ड 1 की असली तस्वीर (उसके view से test में बनी, स्थिर WebP) */
    val kb1 = load(c, "kb1_thumb")

    private val caps = HashMap<String, Bitmap>()
    private val shadows = HashMap<String, Bitmap>()

    /** चाबी का तैयार चेहरा: [w] x [h] px (गोल या गोली), [redKey] = लाल ⌫ */
    fun cap(w: Int, h: Int, redKey: Boolean): Bitmap {
        val k = "$w:$h:$redKey"
        caps[k]?.let { return it }
        val b = drawCap(w.coerceAtLeast(2), h.coerceAtLeast(2), redKey)
        caps[k] = b
        if (caps.size > 64) caps.remove(caps.keys.first())
        return b
    }

    /** नरम छाया (blur) - पैड के साथ; [pad] = हर तरफ़ की जगह */
    fun shadow(w: Int, h: Int, pad: Int): Bitmap {
        val k = "$w:$h:$pad"
        shadows[k]?.let { return it }
        val b = Bitmap.createBitmap(w + pad * 2, h + pad * 2, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(160, 46, 46, 50)
            maskFilter = BlurMaskFilter(pad * 0.50f, BlurMaskFilter.Blur.NORMAL)
        }
        val r = RectF(pad.toFloat(), pad.toFloat(), (pad + w).toFloat(), (pad + h).toFloat())
        cv.drawRoundRect(r, h / 2f, h / 2f, p)
        shadows[k] = b
        if (shadows.size > 64) shadows.remove(shadows.keys.first())
        return b
    }

    companion object {
        const val FACE = 0xFFECEBE6.toInt()
        const val INK = 0xFF2E2925.toInt()
        const val RED = 0xFFDF2A27.toInt()
        const val RED_INK = 0xFF8C1210.toInt()
        const val TEAL = 0xFF17A2A0.toInt()
        const val SLATE = 0xFF505359.toInt()
        const val ICON = 0xFF4A4D53.toInt()
        const val BG = 0xFFDDDDDF.toInt()
        const val BG_BAR = 0xFFE1E1E3.toInt()
        const val BAR_LINE = 0xFFCBCBCE.toInt()

        /**
         * फ़ोटो की चाबी: नीचे सफ़ेद-क्रीम बटन, उसके ऊपर **चढ़ाई हुई गोल धातु की रिंग** (bezel) - रिंग का कटाव गोल
         * (torus): बाहर ढलान पर काले दाँत (knurl), ऊपर की चोटी पर तेज़ चमक, अंदर की ढलान गहरी; रिंग चेहरे पर
         * अंदर की ओर हल्की परछाईं डालती है (ऊपर उभरी हुई). चेहरे पर बारीक गोल घिसाई.
         */
        fun drawCap(w: Int, h: Int, red: Boolean): Bitmap {
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val cv = Canvas(b)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val fw = w.toFloat()
            val fh = h.toFloat()
            val ring = fh * 0.095f
            fun rr(inset: Float) = RectF(inset, inset, fw - inset, fh - inset)
            fun round(c: Canvas, r: RectF, paint: Paint) = c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, paint)
            fun band(inset: Float, width: Float, color: Int, shader: Shader? = null) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = width + 0.6f
                p.color = color
                p.shader = shader
                round(cv, rr(inset + width / 2f), p)
                p.shader = null
                p.style = Paint.Style.FILL
            }

            // 1) बटन का चेहरा (रिंग के नीचे तक फैला)
            val face = rr(ring * 0.6f)
            if (red) {
                p.shader = RadialGradient(face.centerX(), face.top + face.height() * 0.42f, maxOf(face.width(), face.height()) * 0.6f,
                    intArrayOf(0xFFEA3633.toInt(), RED, 0xFFCB1F1D.toInt(), 0xFFA81616.toInt()), floatArrayOf(0f, 0.45f, 0.85f, 1f), Shader.TileMode.CLAMP)
            } else {
                p.shader = RadialGradient(face.centerX() - face.width() * 0.05f, face.top + face.height() * 0.4f, maxOf(face.width(), face.height()) * 0.6f,
                    intArrayOf(0xFFF6F6F3.toInt(), 0xFFEEEDE9.toInt(), 0xFFE2E1DC.toInt(), 0xFFD2D1CC.toInt()), floatArrayOf(0f, 0.5f, 0.86f, 1f), Shader.TileMode.CLAMP)
            }
            round(cv, face, p)
            p.shader = null
            // घिसाई (तय seed)
            val rnd = java.util.Random(7L * w + h)
            p.style = Paint.Style.STROKE
            p.strokeWidth = (fh * 0.006f).coerceAtLeast(0.5f)
            val maxR = face.height() / 2f
            val ex = (face.width() - face.height()).coerceAtLeast(0f) / 2f
            var rad = maxR * 0.06f
            while (rad < maxR) {
                p.color = if (rnd.nextBoolean()) Color.argb(10 + rnd.nextInt(10), 255, 255, 255) else Color.argb(6 + rnd.nextInt(8), 0, 0, 0)
                cv.drawRoundRect(RectF(face.centerX() - rad - ex, face.centerY() - rad, face.centerX() + rad + ex, face.centerY() + rad), rad, rad, p)
                rad += p.strokeWidth * (1.6f + rnd.nextFloat() * 1.6f)
            }
            p.style = Paint.Style.FILL
            // 2) रिंग की परछाईं चेहरे पर (अंदर की ओर, नीचे-दाएँ ज़्यादा) - रिंग ऊपर उभरी दिखे
            p.style = Paint.Style.STROKE
            p.strokeWidth = ring * 0.55f
            p.shader = LinearGradient(0f, 0f, fw * 0.3f, fh, if (red) 0x30200000 else 0x22000000, if (red) 0x66200000 else 0x48000000, Shader.TileMode.CLAMP)
            round(cv, rr(ring + ring * 0.2f), p)
            p.shader = null
            p.style = Paint.Style.FILL

            // 3) धातु की रिंग - गोल कटाव: बाहर से अंदर तक रोशनी का प्रोफ़ाइल
            // गोल कटाव: बाहर (0) मध्यम, 40% पर चोटी (सबसे उजली), अंदर की ढलान धीरे गहरी - चिकना, धारीदार नहीं
            val steps = 18
            val bw = ring / steps
            for (i in 0 until steps) {
                val u = (i + 0.5f) / steps
                val t = 0.12f + 0.88f * kotlin.math.cos(((u - 0.40f) * 3.0f).coerceIn(-1.5f, 1.5f)).coerceAtLeast(0f)
                val g = (50 + 200 * t).toInt().coerceIn(0, 255)
                band(i * bw, bw, Color.rgb(g, g, (g - 3).coerceAtLeast(0)))
            }
            // ऊपर-बाएँ से रोशनी: रिंग पर तिरछी उजली/गहरी परत
            p.style = Paint.Style.STROKE
            p.strokeWidth = ring
            p.shader = LinearGradient(fw * 0.1f, 0f, fw * 0.9f, fh, intArrayOf(0x50FFFFFF, 0x00FFFFFF, 0x30000000, 0x60000000), floatArrayOf(0f, 0.4f, 0.7f, 1f), Shader.TileMode.CLAMP)
            round(cv, rr(ring / 2f), p)
            p.shader = null
            // 4) दाँत (knurl): बाहरी ढलान पर बारीक काली लकीरें
            val km = bw * 3.5f
            val path = Path().apply { addRoundRect(rr(km), (fh - km * 2) / 2f, (fh - km * 2) / 2f, Path.Direction.CW) }
            val pm = PathMeasure(path, true)
            val len = pm.length
            val n = (len / (fh * 0.034f).coerceAtLeast(2f)).toInt()
            val pos = FloatArray(2)
            val tan = FloatArray(2)
            p.strokeWidth = (fh * 0.013f).coerceAtLeast(0.8f)
            for (i in 0 until n) {
                pm.getPosTan(i * len / n, pos, tan)
                val nx = -tan[1]
                val ny = tan[0]
                val l = bw * 2.6f
                p.color = 0xC8141414.toInt()
                cv.drawLine(pos[0] - nx * l, pos[1] - ny * l, pos[0] + nx * l, pos[1] + ny * l, p)
            }
            // 5) चोटी पर तेज़ चमक (पतली गोल लाइनिंग) - ऊपर-बाएँ और नीचे-दाएँ टुकड़े
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = bw * 1.8f
            val peak = rr(bw * 7.5f)
            p.color = 0xF0FFFFFF.toInt()
            if (w <= h * 1.15f) {
                cv.drawArc(peak, 195f, 75f, false, p)
                p.color = 0xA0FFFFFF.toInt()
                cv.drawArc(peak, 15f, 45f, false, p)
            } else {
                val rd = peak.height() / 2f
                cv.drawLine(peak.left + rd, peak.top, peak.left + rd + (peak.width() - 2 * rd) * 0.5f, peak.top, p)
                cv.drawArc(RectF(peak.left, peak.top, peak.left + 2 * rd, peak.bottom), 195f, 75f, false, p)
                p.color = 0xA0FFFFFF.toInt()
                cv.drawLine(peak.right - rd - (peak.width() - 2 * rd) * 0.3f, peak.bottom, peak.right - rd, peak.bottom, p)
            }
            p.strokeCap = Paint.Cap.BUTT
            // 6) सबसे बाहर और रिंग-चेहरे के जोड़ पर बारीक काली लकीर
            p.strokeWidth = (fh * 0.012f).coerceAtLeast(0.7f)
            p.color = 0xFF1E1E1D.toInt()
            round(cv, rr(p.strokeWidth / 2f), p)
            p.strokeWidth = (fh * 0.008f).coerceAtLeast(0.6f)
            p.color = 0x881E1E1D.toInt()
            round(cv, rr(ring), p)
            p.style = Paint.Style.FILL
            return b
        }
    }
}
