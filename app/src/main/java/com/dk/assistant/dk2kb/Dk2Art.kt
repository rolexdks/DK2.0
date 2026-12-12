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
            color = Color.argb(135, 52, 52, 56)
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

        /** फ़ोटो की चाबी: बाहर 1px गहरी लकीर -> क्रोम अँगूठी (ऊपर-बाएँ उजली, नीचे-दाएँ गहरी) -> अंदर गहरी नाली + दाँत -> चेहरा */
        fun drawCap(w: Int, h: Int, red: Boolean): Bitmap {
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val cv = Canvas(b)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val fw = w.toFloat()
            val fh = h.toFloat()
            val ring = fh * 0.105f
            fun rr(inset: Float) = RectF(inset, inset, fw - inset, fh - inset)
            fun round(c: Canvas, r: RectF, paint: Paint) = c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, paint)

            // 1) बाहर की गहरी पतली रेखा (अँगूठी का किनारा)
            p.color = 0xFF4A4B4E.toInt()
            round(cv, rr(0f), p)
            // 2) क्रोम अँगूठी: धूसर, ऊपर-बाएँ उजली, नीचे-दाएँ गहरी
            p.shader = LinearGradient(fw * 0.1f, 0f, fw * 0.45f, fh, intArrayOf(0xFFF3F3F2.toInt(), 0xFFCFD0D0.toInt(), 0xFF9C9EA0.toInt(), 0xFF6E7073.toInt()),
                floatArrayOf(0f, 0.38f, 0.75f, 1f), Shader.TileMode.CLAMP)
            round(cv, rr(fh * 0.014f + 0.5f), p)
            p.shader = null
            // अँगूठी के बाहरी हिस्से पर उजली पतली धार
            p.style = Paint.Style.STROKE
            p.strokeWidth = ring * 0.20f
            p.shader = LinearGradient(0f, 0f, 0f, fh, intArrayOf(0xEEFFFFFF.toInt(), 0x88FFFFFF.toInt(), 0x22FFFFFF), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            round(cv, rr(ring * 0.24f), p)
            p.shader = null
            p.style = Paint.Style.FILL
            // 3) अंदर की गहरी नाली
            p.shader = LinearGradient(0f, 0f, 0f, fh, 0xFF5E6064.toInt(), 0xFF8E9094.toInt(), Shader.TileMode.CLAMP)
            round(cv, rr(ring * 0.90f), p)
            p.shader = null
            // 4) चेहरा
            val face = rr(ring * 1.08f)
            if (red) {
                p.shader = RadialGradient(face.centerX(), face.top + face.height() * 0.42f, maxOf(face.width(), face.height()) * 0.62f,
                    intArrayOf(0xFFE8332F.toInt(), RED, 0xFFC81D1C.toInt(), 0xFFA21414.toInt()), floatArrayOf(0f, 0.45f, 0.85f, 1f), Shader.TileMode.CLAMP)
            } else {
                p.shader = RadialGradient(face.centerX(), face.top + face.height() * 0.40f, maxOf(face.width(), face.height()) * 0.66f,
                    intArrayOf(0xFFF2F1EE.toInt(), FACE, 0xFFE2E1DC.toInt(), 0xFFD3D2CD.toInt()), floatArrayOf(0f, 0.5f, 0.86f, 1f), Shader.TileMode.CLAMP)
            }
            round(cv, face, p)
            // ऊपर के किनारे पर अँगूठी की हल्की परछाईं
            p.shader = LinearGradient(0f, face.top, 0f, face.top + face.height() * 0.22f, if (red) 0x50300000 else 0x30000000, 0, Shader.TileMode.CLAMP)
            round(cv, face, p)
            p.shader = null
            // 5) दाँत (knurl): अंदर के किनारे पर बारीक गहरी लकीरें
            val path = Path().apply { addRoundRect(rr(ring * 0.62f), (fh - ring * 1.24f) / 2f, (fh - ring * 1.24f) / 2f, Path.Direction.CW) }
            val pm = PathMeasure(path, true)
            val len = pm.length
            val stepLen = (fh * 0.042f).coerceAtLeast(2.2f)
            val n = (len / stepLen).toInt()
            val pos = FloatArray(2)
            val tan = FloatArray(2)
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = (fh * 0.011f).coerceAtLeast(0.8f)
            for (i in 0 until n) {
                pm.getPosTan(i * len / n, pos, tan)
                // अंदर की ओर normal (CW path: बाएँ हाथ = अंदर)
                val nx = -tan[1]
                val ny = tan[0]
                val shade = ((pos[1] / fh) * 0.6f + 0.25f).coerceIn(0f, 1f)
                p.color = Color.argb((80 + 80 * shade).toInt(), 38, 38, 42)
                val l0 = -ring * 0.22f
                val l1 = ring * 0.38f
                cv.drawLine(pos[0] + nx * l0, pos[1] + ny * l0, pos[0] + nx * l1, pos[1] + ny * l1, p)
            }
            p.style = Paint.Style.FILL
            // 6) चेहरे के किनारे की बारीक उजली लकीर (नीचे की तरफ़ - रोशनी नीचे से लौटती)
            p.style = Paint.Style.STROKE
            p.strokeWidth = (fh * 0.012f).coerceAtLeast(0.8f)
            p.shader = LinearGradient(0f, face.top, 0f, face.bottom, 0x00FFFFFF, if (red) 0x66FFB0A8 else 0x99FFFFFF.toInt(), Shader.TileMode.CLAMP)
            round(cv, RectF(face.left + p.strokeWidth / 2, face.top + p.strokeWidth / 2, face.right - p.strokeWidth / 2, face.bottom - p.strokeWidth / 2), p)
            return b
        }
    }
}
