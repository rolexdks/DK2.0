package com.dk.assistant.dkkb

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.dk.assistant.R

/**
 * 12 दिसंबर 2026: असली फ़ोटो-जैसी बटन तस्वीरें (res/drawable-xxhdpi/key_*.png) - कोई Canvas ड्रॉइंग नहीं,
 * सिर्फ़ PNG को सही जगह खींचना. लंबे बटन (Shift / ⌫ / Space / Enter) = बायाँ आधा + (ज़रूरत हो तो बीच की पतली पट्टी फैली) + दायाँ आधा,
 * ताकि धातु की गोल रिंग कभी चपटी न हो.
 *
 * insets = PNG में बटन के चारों ओर की परछाईं (px, बटन की बॉडी से बाहर) - extraction के समय नापा.
 */
class DkKeyArt(res: Resources) {
    class Img(val bmp: Bitmap, val l: Int, val t: Int, val r: Int, val b: Int) {
        val bodyW get() = bmp.width - l - r
        val bodyH get() = bmp.height - t - b
    }

    private fun load(res: Resources, id: Int, l: Int, t: Int, r: Int, b: Int): Img {
        // inScaled=false: xxhdpi PNG के असली px - हर फ़ोन पर insets सही रहें
        val o = BitmapFactory.Options().apply { inScaled = false }
        return Img(BitmapFactory.decodeResource(res, id, o), l, t, r, b)
    }

    private val normal = mapOf(
        DkArt.ROUND to load(res, R.drawable.key_round_normal, 2, 1, 3, 5),
        DkArt.PILL to load(res, R.drawable.key_pill_normal, 2, 2, 4, 6),
        DkArt.RED to load(res, R.drawable.key_red_normal, 3, 2, 3, 6),
        DkArt.SPACE to load(res, R.drawable.key_space_normal, 3, 3, 7, 8),
    )
    private val pressed = mapOf(
        DkArt.ROUND to load(res, R.drawable.key_round_pressed, 2, 2, 2, 2),
        DkArt.PILL to load(res, R.drawable.key_pill_pressed, 2, 2, 2, 2),
        DkArt.RED to load(res, R.drawable.key_red_pressed, 2, 2, 2, 2),
        DkArt.SPACE to load(res, R.drawable.key_space_pressed, 4, 3, 3, 3),
    )

    // 14 दिसंबर 2026 (मालिक: "Darkmatter Edition - सिर्फ़ गोल बटन काले, अक्षर हल्के; ⌫ लाल ही"):
    // वही असली PNG, सिर्फ़ cream चेहरा काला (धातु की रिंग, परछाईं, insets सब वही) - key_dm_*.png
    private val dmNormal = mapOf(
        DkArt.ROUND to load(res, R.drawable.key_dm_round_normal, 2, 1, 3, 5),
        DkArt.PILL to load(res, R.drawable.key_dm_pill_normal, 2, 2, 4, 6),
        DkArt.SPACE to load(res, R.drawable.key_dm_space_normal, 3, 3, 7, 8),
    )
    private val dmPressed = mapOf(
        DkArt.ROUND to load(res, R.drawable.key_dm_round_pressed, 2, 2, 2, 2),
        DkArt.PILL to load(res, R.drawable.key_dm_pill_pressed, 2, 2, 2, 2),
        DkArt.SPACE to load(res, R.drawable.key_dm_space_pressed, 4, 3, 3, 3),
    )

    /**
     * 30 दिसंबर 2026 (मालिक: वीडियो जैसा): "." = स्लेटी धातु का गोल बटन (वही chrome घेरा, चेहरा धातु का) - वही insets
     */
    private val metalNormal = load(res, R.drawable.key_metal_normal, 2, 1, 3, 5)
    private val metalPressed = load(res, R.drawable.key_metal_pressed, 2, 2, 2, 2)

    /** धातु वाला गोल बटन ("."); Darkmatter में भी धातु ही */
    fun drawMetal(c: Canvas, down: Boolean, body: RectF, paint: Paint) {
        val im = if (down) metalPressed else metalNormal
        val sx = body.width() / im.bodyW
        val sy = body.height() / im.bodyH
        dst.set(body.left - im.l * sx, body.top - im.t * sy, body.right + im.r * sx, body.bottom + im.b * sy)
        c.drawBitmap(im.bmp, null, dst, paint)
    }

    /** true = Darkmatter (काले बटन); ⌫ (RED) हमेशा लाल */
    var darkmatter = false

    fun img(art: DkArt, down: Boolean): Img {
        if (darkmatter) (if (down) dmPressed else dmNormal)[art]?.let { return it }
        return (if (down) pressed else normal).getValue(art)
    }

    private val src = Rect()
    private val dst = RectF()

    /** बटन की बॉडी (धातु रिंग का बाहरी किनारा) = body; परछाईं उसके बाहर अपने-आप */
    fun draw(c: Canvas, art: DkArt, down: Boolean, body: RectF, paint: Paint) {
        val im = img(art, down)
        val sy = body.height() / im.bodyH
        val top = body.top - im.t * sy
        val bottom = body.bottom + im.b * sy
        if (art == DkArt.ROUND) {
            val sx = body.width() / im.bodyW
            dst.set(body.left - im.l * sx, top, body.right + im.r * sx, bottom)
            c.drawBitmap(im.bmp, null, dst, paint)
            return
        }
        val left = body.left - im.l * sy
        val right = body.right + im.r * sy
        val w = im.bmp.width
        val h = im.bmp.height
        // PNG का बीच (src px) - बायाँ आधा + दायाँ आधा; बीच में जोड़ सिर्फ़ सीधे हिस्से पर, गोल सिरे कभी नहीं खिंचते
        val cx = im.l + im.bodyW / 2
        // जोड़ पूरे px पर - आधे px पर दोनों टुकड़े हल्के पड़ते और बीच में पतली रेखा दिखती
        val mid = Math.round((left + right) / 2f).toFloat()
        val srcHalf = ((right - left) / 2f / sy).toInt()
        if (srcHalf <= cx) {
            src.set(0, 0, srcHalf, h); dst.set(left, top, mid, bottom); c.drawBitmap(im.bmp, src, dst, paint)
            src.set(w - srcHalf, 0, w, h); dst.set(mid, top, right, bottom); c.drawBitmap(im.bmp, src, dst, paint)
        } else {
            val dl = Math.round(left + cx * sy).toFloat()
            val dr = Math.round(right - (w - cx) * sy).toFloat()
            src.set(0, 0, cx, h); dst.set(left, top, dl, bottom); c.drawBitmap(im.bmp, src, dst, paint)
            src.set(cx - 1, 0, cx + 1, h); dst.set(dl, top, dr, bottom); c.drawBitmap(im.bmp, src, dst, paint)
            src.set(cx, 0, w, h); dst.set(dr, top, right, bottom); c.drawBitmap(im.bmp, src, dst, paint)
        }
    }
}
