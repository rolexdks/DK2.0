package com.dk.assistant.caption

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import com.dk.assistant.DKState
import com.dk.assistant.Mode

/**
 * 31 दिसंबर 2026 (मालिक: "चंदू के हाथ में छोटा सा टैबलेट / लैपटॉप - जब काम करेगा तो लैपटॉप पे दिखेगा, और जब डन हो जाएगा तो
 * नोटपैड में ... ये अपने कंप्यूटर में लिखे"): चंदू की खिड़की में नीचे, उसके हाथों के आगे.
 * काम चलते = काली स्क्रीन पर DK के असली कदम (आख़िरी 3) अक्षर-अक्षर टाइप; सच्चा नतीजा आया = पीला नोटपैड (लाल हाशिया, लाइनें)
 * पर "✓ ..." या "! कारण". बाकी समय कुछ नहीं (चंदू अकेला). लिखा सिर्फ़ [CaptionBus] से (वही जो सच में हुआ) - [LaptopNote].
 */
class LaptopView(c: Context) : View(c) {
    private val d = c.resources.displayMetrics.density
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3B82F6.toInt() }
    private val bodyDark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E40AF.toInt() }
    private val screen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0F172A.toInt() }
    private val note = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFF7C2.toInt() }
    private val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x553B82F6; strokeWidth = 1f }
    private val margin = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xAAE5484D.toInt(); strokeWidth = 1.5f }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF7DF9A6.toInt(); typeface = android.graphics.Typeface.MONOSPACE }
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1F2430.toInt() }
    private val r = RectF()
    private var sig = ""
    private var startedAt = 0L

    override fun onDraw(cv: Canvas) {
        val now = System.currentTimeMillis()
        val m = DKState.shownMode()
        val res = CaptionCore.result
        val st = LaptopNote.state(CaptionBus.items(), CaptionBus.dkAt(), res, CaptionCore.showCard(res, DKState.lastUserAt, now),
            m == Mode.WORKING || m == Mode.THINKING, now)
        if (st.show == LaptopNote.Show.NONE) {
            sig = ""
            if (isAttachedToWindow) postInvalidateDelayed(400L)
            return
        }
        val s = st.show.name + st.lines.joinToString("|")
        if (s != sig) { sig = s; startedAt = SystemClock.uptimeMillis() }
        val ms = SystemClock.uptimeMillis() - startedAt
        val w = width.toFloat(); val h = height.toFloat()
        // ढक्कन (स्क्रीन) ऊपर 78%, नीचे कीबोर्ड वाला हिस्सा
        val lidH = h * 0.78f
        r.set(0f, 0f, w, lidH); cv.drawRoundRect(r, 6 * d, 6 * d, body)
        r.set(w * 0.05f, lidH * 0.07f, w * 0.95f, lidH * 0.93f)
        val inner = RectF(r)
        if (st.show == LaptopNote.Show.NOTE) {
            cv.drawRoundRect(inner, 3 * d, 3 * d, note)
            var y = inner.top + inner.height() / 4
            while (y < inner.bottom) { cv.drawLine(inner.left, y, inner.right, y, rule); y += inner.height() / 4 }
            val mx = inner.left + inner.width() * 0.1f
            cv.drawLine(mx, inner.top, mx, inner.bottom, margin)
            pen.textSize = inner.height() / 5.2f
            wrap(cv, LaptopNote.typed(st.lines.firstOrNull().orEmpty(), ms), mx + 2 * d, inner, pen, 3)
        } else {
            cv.drawRoundRect(inner, 3 * d, 3 * d, screen)
            ink.textSize = inner.height() / 4.6f
            // पहले वाली लाइनें पूरी, आख़िरी अक्षर-अक्षर + चमकता कर्सर
            val lines = st.lines.mapIndexed { i, t -> if (i == st.lines.lastIndex) LaptopNote.typed(t, ms) else t }
            var y = inner.top + ink.textSize * 1.05f
            for (t in lines) {
                cv.drawText(fit("> $t", inner.width() - 4 * d, ink), inner.left + 2 * d, y, ink)
                y += ink.textSize * 1.15f
            }
            if ((SystemClock.uptimeMillis() / 450) % 2 == 0L) {
                val last = fit("> " + lines.lastOrNull().orEmpty(), inner.width() - 4 * d, ink)
                val x = inner.left + 2 * d + ink.measureText(last)
                cv.drawRect(x, y - ink.textSize * 2.05f, x + ink.textSize * 0.5f, y - ink.textSize * 1.2f, ink)
            }
        }
        r.set(-w * 0.04f, lidH, w * 1.04f, h); cv.drawRoundRect(r, 4 * d, 4 * d, bodyDark)
        if (isAttachedToWindow) postInvalidateDelayed(60L)
    }

    private fun fit(t: String, maxW: Float, p: Paint): String {
        if (p.measureText(t) <= maxW) return t
        var k = t.length
        while (k > 1 && p.measureText(t.take(k) + "…") > maxW) k--
        return t.take(k) + "…"
    }

    private fun wrap(cv: Canvas, t: String, x: Float, box: RectF, p: Paint, maxLines: Int) {
        val maxW = box.right - x - 2 * d
        var rest = t; var y = box.top + box.height() / 4 - p.textSize * 0.25f; var n = 0
        while (rest.isNotEmpty() && n < maxLines) {
            var k = rest.length
            while (k > 1 && p.measureText(rest.take(k)) > maxW) k--
            if (k < rest.length) rest.take(k).lastIndexOf(' ').takeIf { it > 0 }?.let { k = it + 1 }
            val line = if (n == maxLines - 1 && k < rest.length) fit(rest, maxW, p) else rest.take(k)
            cv.drawText(line.trimEnd(), x, y, p)
            rest = rest.drop(k); y += box.height() / 4; n++
        }
    }
}
