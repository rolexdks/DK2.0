package com.dk.assistant.agent.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.dk.assistant.DKLog
import com.dk.assistant.agent.social.SharedItem
import com.dk.assistant.agent.social.StoryAsk
import java.io.File

/**
 * 30 नवंबर 2026 (मालिक: "मोटिवेशन वाला स्टोरी - खुद लिखकर लगा दो"): DK का लिखा टेक्स्ट = साफ़ स्टोरी फोटो (1080x1920,
 * गहरा रंग, बीच में बड़े अक्षर). फिर वही फोटो [SharedMedia] में (मालिक की "share की" फोटो की तरह) - आगे का पोस्ट वाला रास्ता वही.
 * IO thread पर बुलाओ.
 */
object StoryCard {
    private const val W = 1080
    private const val H = 1920
    private val THEMES = listOf(
        intArrayOf(0xFF0F2027.toInt(), 0xFF2C5364.toInt()),
        intArrayOf(0xFF1D2671.toInt(), 0xFFC33764.toInt()),
        intArrayOf(0xFF134E5E.toInt(), 0xFF71B280.toInt()),
        intArrayOf(0xFF232526.toInt(), 0xFF414345.toInt()),
        intArrayOf(0xFF42275A.toInt(), 0xFF734B6D.toInt()),
    )

    fun make(c: Context, text: String): SharedItem? {
        val t = StoryAsk.clean(text)
        if (t.isBlank()) return null
        return try {
            val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
            val cv = Canvas(bmp)
            val th = THEMES[(t.hashCode() and 0x7fffffff) % THEMES.size]
            cv.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(), th[0], th[1], Shader.TileMode.CLAMP) })
            // अक्षर का आकार: छोटा टेक्स्ट = बड़े अक्षर
            val size = when { t.length <= 60 -> 84f; t.length <= 120 -> 70f; t.length <= 200 -> 58f; else -> 48f }
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = size; typeface = Typeface.DEFAULT_BOLD; setShadowLayer(8f, 0f, 3f, 0x66000000) }
            val width = W - 160
            val lay = StaticLayout.Builder.obtain(t, 0, t.length, p, width).setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0f, 1.25f).build()
            cv.save(); cv.translate(80f, ((H - lay.height) / 2f).coerceAtLeast(120f)); lay.draw(cv); cv.restore()
            val f = File(c.cacheDir, "dk_story_${System.currentTimeMillis()}.png")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            val item = SharedMedia.add(c, Uri.fromFile(f), "image/png")
            f.delete()
            item
        } catch (e: Exception) { DKLog.d("स्टोरी फोटो नहीं बनी: ${e.javaClass.simpleName}"); null }
    }
}
