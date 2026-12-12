package com.dk.assistant.dk2kb

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader

/**
 * 11 दिसंबर 2026: थीम कार्ड की छोटी तस्वीर. DK कीबोर्ड 2 = असली कीबोर्ड छोटा करके ([bmp]);
 * DK कीबोर्ड 1 = उसका रूप (आइवरी गोल बटन, चाँदी की रिंग, क्रीम ढाँचा) - उसके code को बिना छुए, यहीं बना छोटा चित्र.
 */
object Dk2Thumb {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun draw(c: Canvas, r: RectF, n: Int, bmp: Bitmap?) {
        c.save()
        val rad = r.height() * 0.10f
        val clip = android.graphics.Path().apply { addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW) }
        c.clipPath(clip)
        if (bmp != null) {
            p.shader = null
            p.color = 0xFFEEEFF2.toInt()
            c.drawRect(r, p)
            p.color = Color.BLACK // पूरा अपारदर्शी (पिछला रंग alpha न दे)
            c.drawBitmap(bmp, null, fit(bmp, r), p)
        } else if (n == 2) drawKb(c, r, 0xFFF4F4F6.toInt(), 0xFFE9EAEE.toInt(), 0xFFF3F1EC.toInt(), true)
        else drawKb(c, r, 0xFFF1E9DA.toInt(), 0xFFDCCFB8.toInt(), 0xFFFBF8F1.toInt(), false)
        c.restore()
    }

    private fun fit(b: Bitmap, r: RectF): RectF {
        val s = minOf(r.width() / b.width, r.height() / b.height)
        val w = b.width * s
        val h = b.height * s
        return RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2)
    }

    private fun drawKb(c: Canvas, r: RectF, top: Int, bot: Int, cap: Int, kb2: Boolean) {
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, top, bot, Shader.TileMode.CLAMP)
        c.drawRect(r, p)
        p.shader = null
        val rows = listOf(10, 9, 9, 4)
        val u = r.width() / 10.6f
        val rh = r.height() / 5.2f
        val y0 = r.top + rh * 1.1f
        if (kb2) { // टाइप-बार की झलक
            p.color = 0xFF9EA3AA.toInt()
            for (i in 0 until 16) c.drawRect(r.left + (i + 0.5f) * r.width() / 16 - 0.8f, r.top + rh * 0.25f, r.left + (i + 0.5f) * r.width() / 16 + 0.8f, y0 - rh * 0.2f, p)
        }
        rows.forEachIndexed { ri, n ->
            val y = y0 + ri * rh + rh / 2
            val widths = when (ri) { 2 -> listOf(1.5f) + List(7) { 1f } + 1.5f; 3 -> listOf(1.5f, 1f, 5f, 2.5f); else -> List(n) { 1f } }
            var x = r.left + (r.width() - widths.sum() * u) / 2
            for (w in widths) {
                val d = minOf(u * 0.82f, rh * 0.80f)
                val kw = if (w <= 1f) d else w * u - (u - d)
                val kr = RectF(x + w * u / 2 - kw / 2, y - d / 2, x + w * u / 2 + kw / 2, y + d / 2)
                p.color = 0x33000000
                c.drawRoundRect(RectF(kr.left, kr.top + d * 0.12f, kr.right, kr.bottom + d * 0.12f), d / 2, d / 2, p)
                p.shader = LinearGradient(0f, kr.top, 0f, kr.bottom, 0xFFF4F5F7.toInt(), 0xFF8D929A.toInt(), Shader.TileMode.CLAMP)
                c.drawRoundRect(kr, d / 2, d / 2, p)
                val inner = RectF(kr.left + d * 0.13f, kr.top + d * 0.13f, kr.right - d * 0.13f, kr.bottom - d * 0.13f)
                val red = kb2 && ri == 2 && w > 1f && x > r.centerX()
                p.shader = RadialGradient(inner.centerX(), inner.top + inner.height() * 0.3f, inner.width().coerceAtLeast(inner.height()),
                    if (red) 0xFFE0302A.toInt() else cap, if (red) 0xFF8E1410.toInt() else 0xFFD9D3C7.toInt(), Shader.TileMode.CLAMP)
                c.drawRoundRect(inner, inner.height() / 2, inner.height() / 2, p)
                p.shader = null
                x += w * u
            }
        }
    }

        /** DK कीबोर्ड 1 की तस्वीर (assets/kb2/kb1_thumb.webp) */
    fun kb1Bitmap(c: android.content.Context): Bitmap? = runCatching { c.assets.open("kb2/kb1_thumb.webp").use { android.graphics.BitmapFactory.decodeStream(it) } }.getOrNull()

    /** सेटिंग कार्ड के लिए: असली DK कीबोर्ड 2 (DK Photo टाइपराइटर) को [w] px चौड़ा बनाकर तस्वीर */
    fun kb2Bitmap(c: android.content.Context, w: Int): Bitmap? = runCatching {
        val v = com.dk.assistant.dkkb.DKTypewriterKeyboardView(c, object : com.dk.assistant.dkkb.DKTypewriterKeyboardView.Listener {})
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.measuredWidth.coerceAtLeast(1), v.measuredHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        b
    }.getOrNull()
}
