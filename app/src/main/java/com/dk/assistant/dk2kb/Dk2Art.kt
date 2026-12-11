package com.dk.assistant.dk2kb

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader

/**
 * 11 दिसंबर 2026: DK कीबोर्ड 2 की तस्वीरें - assets/kb2 की webp फ़ाइलें (tools/dk2kb_assets/gen.py से बनीं, कुल ~13KB) +
 * हर चाबी के आकार का तैयार "cap" (धातु-रिंग + क्रीम गुंबद / लाल बैकस्पेस) और नरम छाया का cache (हर frame में दोबारा नहीं बनता).
 */
class Dk2Art(c: Context) {
    private fun load(c: Context, n: String): Bitmap? = runCatching { c.assets.open("kb2/$n.webp").use { BitmapFactory.decodeStream(it) } }.getOrNull()

    val body = load(c, "body")
    val ring = load(c, "ring")
    val red = load(c, "red")
    val typebar = load(c, "typebar")
    val mech = load(c, "mech")
    val spring = load(c, "spring")
    /** थीम कार्ड: DK कीबोर्ड 1 की असली तस्वीर (उसके view से test में बनी, स्थिर WebP) */
    val kb1 = load(c, "kb1_thumb")

    private val caps = HashMap<String, Bitmap>()
    private val shadows = HashMap<String, Bitmap>()
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    /** गोली (pill) वाली तस्वीर को बीच से खींचकर चौड़ा करो - दोनों गोल सिरे वैसे ही (3-slice) */
    fun pill(cv: Canvas, b: Bitmap?, r: RectF, p: Paint = bmpPaint) {
        b ?: return
        val half = b.height / 2
        val hh = r.height() / 2f
        val mid = (r.width() - r.height()).coerceAtLeast(0f)
        val e = if (mid <= 0f) r.width() / 2f else hh
        cv.drawBitmap(b, Rect(0, 0, half, b.height), RectF(r.left, r.top, r.left + e, r.bottom), p)
        cv.drawBitmap(b, Rect(b.width - half, 0, b.width, b.height), RectF(r.right - e, r.top, r.right, r.bottom), p)
        if (mid > 0f) cv.drawBitmap(b, Rect(half, 0, b.width - half, b.height), RectF(r.left + e - 0.5f, r.top, r.right - e + 0.5f, r.bottom), p)
    }

    /** चाबी का तैयार चेहरा: [w] x [h] px, [kind] = "cream" / "red" */
    fun cap(w: Int, h: Int, redKey: Boolean): Bitmap {
        val k = "$w:$h:$redKey"
        caps[k]?.let { return it }
        val b = Bitmap.createBitmap(w.coerceAtLeast(2), h.coerceAtLeast(2), Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        val full = RectF(0f, 0f, w.toFloat(), h.toFloat())
        val inset = h * 0.115f
        val dome = RectF(inset, inset, w - inset, h - inset)
        val rad = dome.height() / 2f
        if (redKey) {
            pill(cv, red, dome)
        } else {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            // क्रीम-आइवरी गुंबद: बीच-ऊपर उजला, किनारे की तरफ़ हल्का गहरा
            p.shader = RadialGradient(dome.centerX() - dome.width() * 0.10f, dome.top + dome.height() * 0.30f,
                maxOf(dome.width(), dome.height()) * 0.78f,
                intArrayOf(0xFFFFFEFB.toInt(), CREAM, 0xFFE4DFD5.toInt(), 0xFFCFC8BB.toInt()), floatArrayOf(0f, 0.38f, 0.80f, 1f), Shader.TileMode.CLAMP)
            cv.drawRoundRect(dome, rad, rad, p)
            // रिंग के नीचे की अंदरूनी परछाईं (ऊपर का किनारा)
            p.shader = LinearGradient(0f, dome.top, 0f, dome.top + dome.height() * 0.35f, 0x40000000, 0x00000000, Shader.TileMode.CLAMP)
            cv.drawRoundRect(dome, rad, rad, p)
            // गुंबद की चमक
            p.shader = RadialGradient(dome.centerX() - dome.width() * 0.08f, dome.top + dome.height() * 0.30f, dome.height() * 0.42f,
                0x90FFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
            cv.drawRoundRect(dome, rad, rad, p)
        }
        pill(cv, ring, full)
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
            color = Color.argb(150, 40, 38, 44)
            maskFilter = BlurMaskFilter(pad * 0.55f, BlurMaskFilter.Blur.NORMAL)
        }
        val r = RectF(pad.toFloat(), pad.toFloat(), (pad + w).toFloat(), (pad + h).toFloat())
        cv.drawRoundRect(r, h / 2f, h / 2f, p)
        shadows[k] = b
        if (shadows.size > 64) shadows.remove(shadows.keys.first())
        return b
    }

    companion object {
        const val CREAM = 0xFFF3F1EC.toInt()
        const val INK = 0xFF2A211C.toInt()
        const val TEAL = 0xFF17A2A0.toInt()
        const val SLATE = 0xFF3B4048.toInt()
        const val ICON = 0xFF71757D.toInt()
        const val BG_TOP = 0xFFF4F4F6.toInt()
        const val BG_BOT = 0xFFE9EAEE.toInt()
    }
}
