package com.dk.assistant.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.widget.FrameLayout
import java.io.File

/**
 * पूरे कीबोर्ड की पृष्ठभूमि: DK का midnight-navy gradient + हल्की cyan चमक, या आपकी फ़ोटो
 * (धुंधली + अँधेरी, चुना हुआ हिस्सा) - बटन पढ़ने लायक रहें. फ़ोटो छोटी करके (1/4) धुंधली = तेज़ + कम मेमोरी.
 */
@SuppressLint("ViewConstructor")
class KbRootLayout(context: Context) : FrameLayout(context) {
    private var theme = KbTheme()
    private var photo: File? = null
    private var src: Bitmap? = null
    private var bg: Bitmap? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()

    init { setWillNotDraw(false) }

    fun setTheme(t: KbTheme, photoFile: File?) {
        val changed = photoFile?.lastModified() != photo?.lastModified() || photoFile?.path != photo?.path
        theme = t
        if (changed) {
            photo = photoFile
            src?.recycle()
            src = photoFile?.takeIf { it.exists() }?.let { f -> runCatching { BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 2 }) }.getOrNull() }
        }
        bg = null
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        bg = null
    }

    private fun buildBg(w: Int, h: Int): Bitmap? {
        val s = src ?: return null
        if (w <= 0 || h <= 0) return null
        val sw = (w / 4).coerceAtLeast(8)
        val sh = (h / 4).coerceAtLeast(8)
        val c = KbBlur.crop(s.width, s.height, w, h, theme.focusX, theme.focusY, theme.zoom)
        val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        Canvas(small).drawBitmap(s, Rect(c[0], c[1], c[2], c[3]), Rect(0, 0, sw, sh), Paint(Paint.FILTER_BITMAP_FLAG))
        val r = theme.blur / 2
        if (r > 0) {
            val px = IntArray(sw * sh)
            small.getPixels(px, 0, sw, 0, 0, sw, sh)
            val out = KbBlur.blur(px, sw, sh, r)
            small.setPixels(out, 0, sw, 0, 0, sw, sh)
        }
        return small
    }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val t = theme
        if (src != null) {
            val b = bg ?: buildBg(width, height).also { bg = it }
            if (b != null) {
                dst.set(0f, 0f, w, h)
                cv.drawBitmap(b, null, dst, p)
                p.shader = null
                p.color = 0xFF000000.toInt()
                p.alpha = (255 * t.dim).toInt()
                cv.drawRect(dst, p)
                p.alpha = 255
                return
            }
        }
        p.shader = LinearGradient(0f, 0f, 0f, h, t.bg, t.bg2, Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, w, h, p)
        // हल्की DK चमक (कोई भारी glass नहीं)
        if (t.preset != KbTheme.LIGHT) {
            p.shader = RadialGradient(w * 0.12f, 0f, w * 0.6f, (t.accent and 0x00FFFFFF) or 0x1A000000, 0, Shader.TileMode.CLAMP)
            cv.drawRect(0f, 0f, w, h, p)
            p.shader = RadialGradient(w * 0.9f, h, w * 0.55f, (t.accent2 and 0x00FFFFFF) or 0x14000000, 0, Shader.TileMode.CLAMP)
            cv.drawRect(0f, 0f, w, h, p)
        }
        p.shader = null
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        bg = null
    }
}
