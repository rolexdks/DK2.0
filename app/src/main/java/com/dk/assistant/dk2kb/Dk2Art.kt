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
         * फ़ोटो की चाबी (ज़ूम): बाहर बारीक गहरी लकीर -> एकदम पतली चमकती स्टील परत (उजली, बीच में तेज़ चमक,
         * बाहरी धार पर बारीक दाँत) -> अंदर बारीक गहरी लकीर -> हल्का गुंबद वाला सफ़ेद-क्रीम चेहरा.
         */
        fun drawCap(w: Int, h: Int, red: Boolean): Bitmap {
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val cv = Canvas(b)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val fw = w.toFloat()
            val fh = h.toFloat()
            val ring = fh * 0.092f
            fun rr(inset: Float) = RectF(inset, inset, fw - inset, fh - inset)
            fun round(c: Canvas, r: RectF, paint: Paint) = c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, paint)

            // 1) बाहर की गहरी पतली लकीर
            p.color = 0xFF55565A.toInt()
            round(cv, rr(0f), p)
            // 2) स्टील परत: उजली क्रोम - ऊपर-बाएँ लगभग सफ़ेद, बीच धूसर पट्टी, नीचे-दाएँ फिर चमक (असली क्रोम का प्रतिबिंब)
            p.shader = LinearGradient(0f, 0f, fw * 0.35f, fh, intArrayOf(0xFFF4F4F4.toInt(), 0xFFC9CACC.toInt(), 0xFF7E8084.toInt(), 0xFFC6C7C9.toInt(), 0xFFEDEDED.toInt(), 0xFF6F7175.toInt()),
                floatArrayOf(0f, 0.25f, 0.45f, 0.62f, 0.8f, 1f), Shader.TileMode.CLAMP)
            round(cv, rr(fh * 0.012f + 0.4f), p)
            p.shader = null
            // 3) दाँत (knurl): परत की बाहरी आधी चौड़ाई पर बारीक लकीरें
            val path = Path().apply { addRoundRect(rr(ring * 0.36f), (fh - ring * 0.72f) / 2f, (fh - ring * 0.72f) / 2f, Path.Direction.CW) }
            val pm = PathMeasure(path, true)
            val len = pm.length
            val n = (len / (fh * 0.030f).coerceAtLeast(1.8f)).toInt()
            val pos = FloatArray(2)
            val tan = FloatArray(2)
            p.style = Paint.Style.STROKE
            p.strokeWidth = (fh * 0.009f).coerceAtLeast(0.7f)
            for (i in 0 until n) {
                pm.getPosTan(i * len / n, pos, tan)
                val nx = -tan[1]
                val ny = tan[0]
                val shade = (pos[1] / fh).coerceIn(0f, 1f)
                p.color = Color.argb((95 + 100 * shade).toInt(), 34, 34, 38)
                val l = ring * 0.28f
                cv.drawLine(pos[0] - nx * l, pos[1] - ny * l, pos[0] + nx * l, pos[1] + ny * l, p)
            }
            // 4) परत पर तेज़ सफ़ेद चमक (ऊपर-बाएँ और नीचे-दाएँ)
            p.strokeWidth = ring * 0.30f
            p.strokeCap = Paint.Cap.ROUND
            val mid = rr(ring * 0.58f)
            p.color = 0xE6FFFFFF.toInt()
            if (w <= h * 1.15f) {
                cv.drawArc(mid, 200f, 60f, false, p)
                p.color = 0x99FFFFFF.toInt()
                cv.drawArc(mid, 20f, 40f, false, p)
            } else {
                val rad = mid.height() / 2f
                cv.drawLine(mid.left + rad, mid.top, mid.left + rad + (mid.width() - 2 * rad) * 0.45f, mid.top, p)
                cv.drawArc(RectF(mid.left, mid.top, mid.left + 2 * rad, mid.bottom), 200f, 70f, false, p)
                p.color = 0x99FFFFFF.toInt()
                cv.drawLine(mid.right - rad - (mid.width() - 2 * rad) * 0.35f, mid.bottom, mid.right - rad, mid.bottom, p)
            }
            p.strokeCap = Paint.Cap.BUTT
            p.style = Paint.Style.FILL
            // 5) अंदर की बारीक गहरी लकीर
            p.color = 0xFF6E7074.toInt()
            round(cv, rr(ring * 0.94f), p)
            // 6) चेहरा: हल्का गुंबद
            val face = rr(ring * 1.06f)
            if (red) {
                p.shader = RadialGradient(face.centerX(), face.top + face.height() * 0.42f, maxOf(face.width(), face.height()) * 0.62f,
                    intArrayOf(0xFFEA3633.toInt(), RED, 0xFFCB1F1D.toInt(), 0xFFA81616.toInt()), floatArrayOf(0f, 0.45f, 0.85f, 1f), Shader.TileMode.CLAMP)
            } else {
                p.shader = RadialGradient(face.centerX() - face.width() * 0.05f, face.top + face.height() * 0.38f, maxOf(face.width(), face.height()) * 0.64f,
                    intArrayOf(0xFFF6F6F4.toInt(), 0xFFEEEEEB.toInt(), 0xFFE3E2DE.toInt(), 0xFFCFCECA.toInt()), floatArrayOf(0f, 0.5f, 0.86f, 1f), Shader.TileMode.CLAMP)
            }
            round(cv, face, p)
            // ऊपर के किनारे पर परत की परछाईं (चेहरा ज़रा अंदर बैठा)
            p.shader = LinearGradient(0f, face.top, 0f, face.top + face.height() * 0.2f, if (red) 0x55300000 else 0x38000000, 0, Shader.TileMode.CLAMP)
            round(cv, face, p)
            p.shader = null
            // 7) चेहरे के नीचे के किनारे की उजली लकीर
            p.style = Paint.Style.STROKE
            p.strokeWidth = (fh * 0.012f).coerceAtLeast(0.8f)
            p.shader = LinearGradient(0f, face.top, 0f, face.bottom, 0x00FFFFFF, if (red) 0x66FFB0A8 else 0xAAFFFFFF.toInt(), Shader.TileMode.CLAMP)
            round(cv, RectF(face.left + p.strokeWidth / 2, face.top + p.strokeWidth / 2, face.right - p.strokeWidth / 2, face.bottom - p.strokeWidth / 2), p)
            return b
        }
    }
}
