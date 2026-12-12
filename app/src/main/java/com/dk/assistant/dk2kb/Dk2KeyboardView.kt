package com.dk.assistant.dk2kb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LightingColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 11 दिसंबर 2026 (मालिक: "DK कीबोर्ड 2 - पुराना मेटल टाइपराइटर, असली 3D"): पूरा कीबोर्ड एक View में (canvas पर).
 * ऊपर से नीचे: एक पतली पट्टी (थीम • English ↕ | सुझाव / घोस्ट की लहर • घोस्ट) -> 16 टाइप-बार वाला धातु मैकेनिज़्म ->
 * चाबियों की 4 पंक्तियाँ (पीछे से डंडियाँ) -> नीचे स्पेसबार की स्प्रिंग + ग्लोब + माइक.
 * हर उँगली (multi-touch) अपनी चाबी अलग धँसाती है; छोड़ते ही ~100ms में स्प्रिंग जैसी वापसी; साथ में ऊपर की टाइप-बार झटका देती है.
 * Android के बाहर का कोई तर्क नहीं - लिखना / आवाज़ / कंपन [Listener] (Dk2Host) करता है.
 */
@SuppressLint("ViewConstructor")
class Dk2KeyboardView(context: Context, private val l: Listener) : View(context) {
    interface Listener {
        /** उँगली लगी (आवाज़ + कंपन यहीं) */
        fun onDown(k: K2Key) = Unit
        fun onKey(k: K2Key) = Unit
        fun onText(t: String) = Unit
        fun onDeleteRepeat() = Unit
        fun onSuggestion(t: String) = Unit
        fun onChip() = Unit
        fun onLang() = Unit
        fun onGhost() = Unit
        fun onClearAll() = Unit
        fun onGlobe(long: Boolean) = Unit
        fun onMic() = Unit
        fun onTheme(n: Int) = Unit
        fun onSound(on: Boolean) = Unit
        fun onHaptic(on: Boolean) = Unit
        fun onPanel(p: Panel) = Unit
        fun onResize(scale: Float, width: Float, done: Boolean) = Unit
    }

    enum class Panel { NONE, MENU, CLIP, EMOJI }

    private val dp = resources.displayMetrics.density
    private val art = Dk2Art(context)

    // ------------------------------------------------------------ बाहर से बदलने वाली हालत
    var rows: List<List<K2Key>> = Dk2Layout.rows(K2Lang.EN, K2Page.LETTERS, false)
        set(v) { field = v; relayout() }
    var otherRows: List<List<K2Key>>? = null
    var shift = 0
        set(v) { field = v; invalidate() }
    var langTitle = "English"
        set(v) { field = v; invalidate() }
    /** खाने में टेक्स्ट है = थीम + English छिपे, "सब चुनकर मिटाओ" दिखे */
    var typing = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var suggestions: List<String> = emptyList()
        set(v) { field = v; invalidate() }
    /** पट्टी की चिप (OTP / कॉपी किया) - null = नहीं */
    var chip: String? = null
        set(v) { field = v; invalidate() }
    var scale = 0.92f
        set(v) { field = v; relayout() }
    var widthFrac = 1f
        set(v) { field = v; relayout() }
    var navInset = 0
        set(v) { if (field != v) { field = v; requestLayout() } }
    var panel = Panel.NONE
        set(v) { field = v; panelScroll = 0f; invalidate() }
    var theme = Dk2Prefs.KB2
    var soundOn = true
    var hapticOn = true
    var clips: List<String> = emptyList()
    var emoji: List<String> = emptyList()
    var resizing = false
        set(v) { field = v; invalidate() }
    var message: String? = null
        set(v) { field = v; invalidate() }
    var ghostOn = false
        set(v) {
            if (field == v) return
            field = v
            ghostChangedAt = now()
            tick()
        }
    /** आवाज़ 0..1 (Dk2Voice से) */
    var ghostLevel = 0f

    var geo: K2Geo = K2Geo(1080f, dp, scale, rows)
        private set

    // ------------------------------------------------------------ एनिमेशन की हालत
    private class Spring(var x: Float = 0f, var v: Float = 0f, var target: Float = 0f)
    private var springs = Array(0) { Spring() }
    private val barAt = LongArray(Dk2Layout.TYPEBARS)
    private val barAmp = FloatArray(Dk2Layout.TYPEBARS)
    private var lastFrame = 0L
    private var ghostChangedAt = 0L
    private var level = 0f
    private var coilPhase = 0f
    private var panelScroll = 0f

    private fun now() = SystemClock.uptimeMillis()

    // ------------------------------------------------------------ paints
    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pBmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    // फ़ोटो: अक्षर गहरे भूरे-काले serif (टाइपराइटर की चाबी जैसे), थोड़े मोटे
    private val typeface: Typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
    private val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val bold: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    private val path = Path()

    private fun relayout() {
        val w = if (width > 0) width.toFloat() else resources.displayMetrics.widthPixels.toFloat()
        geo = K2Geo(w, dp, scale, rows, widthFrac)
        if (springs.size != geo.cells.size) springs = Array(geo.cells.size) { Spring() }
        pointers.clear()
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec).takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        if (abs(geo.width - w) > 0.5f) {
            geo = K2Geo(w.toFloat(), dp, scale, rows, widthFrac)
            if (springs.size != geo.cells.size) springs = Array(geo.cells.size) { Spring() }
        }
        setMeasuredDimension(w, (geo.height + navInset).toInt())
    }

    // ============================================================ ड्रॉ
    override fun onDraw(c: Canvas) {
        val t = now()
        val dt = if (lastFrame == 0L) 16f else (t - lastFrame).coerceIn(1, 40).toFloat()
        lastFrame = t
        val busy = step(dt / 1000f, t)
        val g = geo
        drawBody(c)
        drawBar(c, g, t)
        drawMech(c, g, t)
        drawRods(c, g, t)
        drawBase(c, g)
        for ((i, cell) in g.cells.withIndex()) drawKey(c, cell, springs.getOrNull(i)?.x ?: 0f)
        if (alt != null) drawAlt(c)
        when (panel) {
            Panel.MENU -> drawMenu(c, g)
            Panel.CLIP -> drawClips(c, g)
            Panel.EMOJI -> drawEmoji(c, g)
            Panel.NONE -> Unit
        }
        if (resizing) drawResize(c, g)
        if (busy || ghostOn || coilVisible(t)) postInvalidateOnAnimation()
        else lastFrame = 0L
    }

    private fun tick() { lastFrame = 0L; postInvalidateOnAnimation() }

    /** हर चाबी की स्प्रिंग (धँसना / वापसी) - true = अभी चल रही */
    private fun step(dt: Float, t: Long): Boolean {
        var busy = false
        // धँसना तेज़ (k ज़्यादा), वापसी ~100ms में हल्के उछाल के साथ
        for (s in springs) {
            val down = s.target > s.x
            val k = if (down) 5200f else 1400f
            val damp = if (down) 120f else 44f
            var rem = dt
            while (rem > 0f) {
                val h = min(rem, 0.004f)
                val a = -k * (s.x - s.target) - damp * s.v
                s.v += a * h
                s.x += s.v * h
                rem -= h
            }
            if (abs(s.x - s.target) < 0.004f && abs(s.v) < 0.05f) { s.x = s.target; s.v = 0f } else busy = true
        }
        for (i in barAt.indices) if (barAt[i] != 0L && t - barAt[i] < BAR_MS) busy = true
        // आवाज़ का स्तर धीरे-धीरे (लहर झटके से न कूदे)
        val target = if (ghostOn) ghostLevel else 0f
        level += (target - level) * min(1f, dt * 9f)
        coilPhase += dt * (3.2f + level * 9f)
        return busy
    }

    private fun drawBody(c: Canvas) {
        // फ़ोटो: पूरा हल्का धूसर (#DDDDDF), ऊपर की पट्टी ज़रा उजली
        pFill.shader = null
        pFill.color = Dk2Art.BG
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), pFill)
        pFill.color = Dk2Art.BG_BAR
        c.drawRect(0f, 0f, width.toFloat(), geo.barH, pFill)
    }

    // ------------------------------------------------------------ ऊपर की पट्टी
    private val themeR = RectF()
    private val langR = RectF()
    private val clearR = RectF()
    private val ghostR = RectF()
    private val midR = RectF()

    private fun barLayout(g: K2Geo) {
        val h = g.barH
        val l = g.kbL + 6 * dp
        themeR.set(l + 2 * dp, h / 2 - 11 * dp, l + 24 * dp, h / 2 + 11 * dp)
        pText.textSize = 15 * dp * min(1f, g.kbW / (360 * dp))
        pText.typeface = medium
        val tw = pText.measureText(langTitle)
        langR.set(themeR.right + 24 * dp, 4 * dp, themeR.right + 32 * dp + tw + 14 * dp, h - 4 * dp)
        clearR.set(l, h / 2 - 14 * dp, l + 128 * dp, h / 2 + 14 * dp)
        ghostR.set(g.kbL + g.kbW - 50 * dp, h / 2 - 17 * dp, g.kbL + g.kbW - 16 * dp, h / 2 + 17 * dp)
        val left = if (typing) clearR.right + 8 * dp else langR.right + 16 * dp
        midR.set(left, 3 * dp, ghostR.left - 6 * dp, h - 3 * dp)
    }

    private fun drawBar(c: Canvas, g: K2Geo, t: Long) {
        barLayout(g)
        val h = g.barH
        if (!typing) {
            drawThemeIcon(c, themeR, panel == Panel.MENU)
            pText.color = Dk2Art.SLATE
            pText.typeface = medium
            pText.textAlign = Paint.Align.LEFT
            val ty = h / 2 - (pText.descent() + pText.ascent()) / 2
            c.drawText(langTitle, langR.left + 4 * dp, ty, pText)
            pText.textAlign = Paint.Align.CENTER
            // ऊपर-नीचे वाला छोटा तीर
            val ax = langR.right - 9 * dp
            pLine.color = 0xFF8A8D93.toInt(); pLine.strokeWidth = 1.3f * dp
            path.reset()
            path.moveTo(ax - 3.2f * dp, h / 2 - 2.2f * dp); path.lineTo(ax, h / 2 - 5.6f * dp); path.lineTo(ax + 3.2f * dp, h / 2 - 2.2f * dp)
            path.moveTo(ax - 3.2f * dp, h / 2 + 2.2f * dp); path.lineTo(ax, h / 2 + 5.6f * dp); path.lineTo(ax + 3.2f * dp, h / 2 + 2.2f * dp)
            c.drawPath(path, pLine)
            // पतली खड़ी विभाजक रेखा
            pLine.color = 0x40505660; pLine.strokeWidth = 1f * dp
            c.drawLine(langR.right + 8 * dp, 13 * dp, langR.right + 8 * dp, h - 13 * dp, pLine)
        } else {
            drawClearAll(c, clearR)
        }
        // बीच: घोस्ट की लहर / चिप / सुझाव / संदेश
        val coil = coilVisible(t)
        if (coil) drawCoil(c, t)
        else if (message != null) drawCenterText(c, message!!, 0xFF8A3B2E.toInt())
        else if (chip != null) drawChip(c, chip!!)
        else drawSuggestions(c)
        drawGhost(c, ghostR, t)
        // पट्टी के नीचे बारीक आड़ी रेखा
        pLine.color = Dk2Art.BAR_LINE; pLine.strokeWidth = max(1f, 1f * dp)
        c.drawLine(0f, h - 0.5f * dp, width.toFloat(), h - 0.5f * dp, pLine)
    }

    private fun drawThemeIcon(c: Canvas, r: RectF, on: Boolean) {
        val s = min(r.width(), r.height()) * 0.86f
        val b = RectF(r.centerX() - s / 2, r.centerY() - s / 2, r.centerX() + s / 2, r.centerY() + s / 2)
        pFill.shader = LinearGradient(0f, b.top, 0f, b.bottom, 0xFF22B5B2.toInt(), 0xFF0E8A88.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(b, s * 0.24f, s * 0.24f, pFill)
        pFill.shader = null
        if (on) { pLine.color = 0x9917A2A0.toInt(); pLine.strokeWidth = 2 * dp; c.drawRoundRect(RectF(b.left - 2 * dp, b.top - 2 * dp, b.right + 2 * dp, b.bottom + 2 * dp), s * 0.3f, s * 0.3f, pLine) }
        // ऊपर छोटी चाबियों की क्यारी (2 पंक्ति), नीचे 2 चौड़ी पट्टियाँ = छोटी टाइपराइटर मशीन
        pFill.color = Color.WHITE
        val pad = s * 0.17f
        val kw = (s - pad * 2) / 5f
        for (row in 0..1) for (i in 0..4) {
            val x = b.left + pad + i * kw + (if (row == 1) kw * 0.25f else 0f)
            if (row == 1 && i == 4) continue
            val y = b.top + pad + row * kw * 0.95f
            c.drawRoundRect(RectF(x + kw * 0.12f, y, x + kw * 0.82f, y + kw * 0.68f), kw * 0.2f, kw * 0.2f, pFill)
        }
        val y0 = b.top + pad + kw * 2.15f
        c.drawRoundRect(RectF(b.left + pad, y0, b.right - pad, y0 + kw * 0.55f), kw * 0.27f, kw * 0.27f, pFill)
        c.drawRoundRect(RectF(b.left + pad + kw * 0.6f, y0 + kw * 0.85f, b.right - pad - kw * 0.6f, y0 + kw * 1.35f), kw * 0.25f, kw * 0.25f, pFill)
    }

    private fun drawClearAll(c: Canvas, r: RectF) {
        pFill.color = 0xFFFFFFFF.toInt()
        pFill.setShadowLayer(2 * dp, 0f, 1 * dp, 0x33000000)
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, pFill)
        pFill.clearShadowLayer()
        pLine.color = 0x33505660; pLine.strokeWidth = 1 * dp
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, pLine)
        // ✕ गोल में
        val cx = r.left + r.height() / 2 + 2 * dp
        val cy = r.centerY()
        pFill.color = Dk2Art.SLATE
        c.drawCircle(cx, cy, 7.5f * dp, pFill)
        pLine.color = Color.WHITE; pLine.strokeWidth = 1.7f * dp
        c.drawLine(cx - 3 * dp, cy - 3 * dp, cx + 3 * dp, cy + 3 * dp, pLine)
        c.drawLine(cx + 3 * dp, cy - 3 * dp, cx - 3 * dp, cy + 3 * dp, pLine)
        pText.color = Dk2Art.SLATE; pText.typeface = bold; pText.textSize = 12.5f * dp
        pText.textAlign = Paint.Align.LEFT
        c.drawText(CLEAR_ALL, cx + 11 * dp, cy - (pText.descent() + pText.ascent()) / 2, pText)
        pText.textAlign = Paint.Align.CENTER
    }

    private fun drawCenterText(c: Canvas, s: String, color: Int) {
        pText.color = color; pText.typeface = bold; pText.textSize = 13 * dp
        c.drawText(ellipsize(s, midR.width() - 8 * dp), midR.centerX(), midR.centerY() - (pText.descent() + pText.ascent()) / 2, pText)
    }

    private fun drawChip(c: Canvas, s: String) {
        pText.typeface = bold; pText.textSize = 13.5f * dp
        val tw = min(pText.measureText(s) + 28 * dp, midR.width() - 8 * dp)
        val r = RectF(midR.centerX() - tw / 2, midR.top + 5 * dp, midR.centerX() + tw / 2, midR.bottom - 5 * dp)
        pFill.color = 0xFFFFFFFF.toInt()
        pFill.setShadowLayer(2.5f * dp, 0f, 1 * dp, 0x40000000)
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, pFill)
        pFill.clearShadowLayer()
        pLine.color = Dk2Art.TEAL; pLine.strokeWidth = 1.2f * dp
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, pLine)
        pText.color = Dk2Art.SLATE
        c.drawText(ellipsize(s, r.width() - 16 * dp), r.centerX(), r.centerY() - (pText.descent() + pText.ascent()) / 2, pText)
    }

    private fun sugSlots(): List<Pair<RectF, String>> {
        val s = suggestions.take(3)
        if (s.isEmpty()) return emptyList()
        val order = if (s.size == 3) listOf(s[1], s[0], s[2]) else s
        val w = midR.width() / order.size
        return order.mapIndexed { i, t -> RectF(midR.left + i * w, midR.top, midR.left + (i + 1) * w, midR.bottom) to t }
    }

    private fun drawSuggestions(c: Canvas) {
        val slots = sugSlots()
        pText.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        slots.forEachIndexed { i, (r, t) ->
            val best = t == suggestions.firstOrNull()
            pText.color = if (best) 0xFF1F2328.toInt() else 0xFF4A4F57.toInt()
            pText.textSize = (if (best) 15.5f else 14.5f) * dp
            pText.isFakeBoldText = best
            c.drawText(ellipsize(t, r.width() - 6 * dp), r.centerX(), r.centerY() - (pText.descent() + pText.ascent()) / 2, pText)
            pText.isFakeBoldText = false
            if (i > 0) { pLine.color = 0x33505660; pLine.strokeWidth = 1 * dp; c.drawLine(r.left, r.top + 9 * dp, r.left, r.bottom - 9 * dp, pLine) }
        }
    }

    private fun ellipsize(s: String, w: Float): String {
        if (pText.measureText(s) <= w) return s
        var e = s
        while (e.length > 1 && pText.measureText("$e…") > w) e = e.dropLast(1)
        return "$e…"
    }

    /** घोस्ट: गोल सिर, नीचे लहरदार किनारा, दो सफ़ेद आँखें. चालू = हल्की चमक + थिरकन */
    private fun drawGhost(c: Canvas, r: RectF, t: Long) {
        val on = ghostOn
        val wob = if (on) sin(t / 38.0).toFloat() * 0.9f * dp else 0f
        val cx = r.centerX() + wob
        val s = min(r.width(), r.height()) * 0.62f
        val top = r.centerY() - s / 2
        if (on) {
            val pulse = 0.55f + 0.45f * sin(t / 180.0).toFloat()
            pFill.shader = RadialGradient(cx, r.centerY(), s * 0.95f, intArrayOf(Color.argb((150 * pulse).toInt(), 23, 162, 160), 0x0017A2A0), null, Shader.TileMode.CLAMP)
            c.drawCircle(cx, r.centerY(), s * 0.95f, pFill)
            pFill.shader = null
        }
        val w = s * 0.78f
        val l = cx - w / 2
        path.reset()
        path.moveTo(l, top + w / 2)
        path.arcTo(RectF(l, top, l + w, top + w), 180f, 180f)
        val bottom = top + s
        path.lineTo(l + w, bottom - s * 0.08f)
        val waves = 3
        val ww = w / waves
        for (i in 0 until waves) {
            val x1 = l + w - i * ww
            path.quadTo(x1 - ww * 0.25f, bottom + s * 0.04f, x1 - ww * 0.5f, bottom - s * 0.10f)
            path.quadTo(x1 - ww * 0.75f, bottom - s * 0.24f, x1 - ww, bottom - s * 0.08f)
        }
        path.close()
        pFill.shader = LinearGradient(0f, top, 0f, bottom, 0xFF1A1B1E.toInt(), 0xFF050506.toInt(), Shader.TileMode.CLAMP)
        c.drawPath(path, pFill)
        pFill.shader = null
        pFill.color = Color.WHITE
        val ey = top + w * 0.48f
        c.drawOval(RectF(cx - w * 0.25f, ey - w * 0.11f, cx - w * 0.09f, ey + w * 0.11f), pFill)
        c.drawOval(RectF(cx + w * 0.09f, ey - w * 0.11f, cx + w * 0.25f, ey + w * 0.11f), pFill)
    }

    // ------------------------------------------------------------ घोस्ट की कुंडलीदार लहर
    private fun coilReveal(t: Long): Float {
        val e = (t - ghostChangedAt).toFloat()
        return if (ghostOn) (e / COIL_IN_MS).coerceIn(0f, 1f) else if (ghostChangedAt == 0L) 0f else (1f - e / COIL_OUT_MS).coerceIn(0f, 1f)
    }

    private fun coilVisible(t: Long) = coilReveal(t) > 0f

    private fun drawCoil(c: Canvas, t: Long) {
        val rv = coilReveal(t)
        val ease = 1f - (1f - rv) * (1f - rv)
        val lv = if (ghostOn) level else level * rv
        val pitch = 11.5f * dp
        val x0 = midR.left + 4 * dp
        val x1 = midR.right - 4 * dp
        // बंद होते समय: पहले ऊँचाई घटे, फिर लंबाई दाएँ से सिमटे
        val reveal = if (ghostOn) ease else min(1f, rv * 1.6f)
        val amp = if (ghostOn) lv else lv * min(1f, rv * 2f)
        val pts = Dk2Coil.points(x0, x1, midR.centerY() + 2 * dp, pitch, amp, coilPhase, reveal, midR.height() * 0.84f, loud = 7.5f, narrow = 1.9f)
        if (pts.size < 4) return
        path.reset()
        path.moveTo(pts[0], pts[1])
        var i = 2
        while (i < pts.size) { path.lineTo(pts[i], pts[i + 1]); i += 2 }
        pLine.shader = null
        pLine.color = 0x2A000000; pLine.strokeWidth = 3.2f * dp
        c.save(); c.translate(0f, 1.4f * dp); c.drawPath(path, pLine); c.restore()
        pLine.color = 0xFF0B0B0D.toInt(); pLine.strokeWidth = 2.1f * dp
        c.drawPath(path, pLine)
        // चमक (glossy): ऊपर की तरफ़ पतली उजली लकीर
        pLine.color = 0x55FFFFFF; pLine.strokeWidth = 0.6f * dp
        c.save(); c.translate(-0.5f * dp, -1.0f * dp); c.drawPath(path, pLine); c.restore()
    }

    // ------------------------------------------------------------ मैकेनिज़्म (फ़ोटो जैसा: बीच में 17 ऊँची स्टील की टाइप-बार, ऊपर मुड़ा हुक)
    private fun barSwing(i: Int, t: Long): Float {
        val at = barAt[i]
        if (at == 0L) return 0f
        val e = (t - at).toFloat()
        if (e >= BAR_MS) return 0f
        val a = barAmp[i]
        return if (e < 35f) a * sin(e / 35f * Math.PI.toFloat() / 2f)
        else a * exp(-(e - 35f) / 48f) * cos((e - 35f) / 40f)
    }

    private val chromeCols = intArrayOf(0xFF6F7276.toInt(), 0xFFE9EAEB.toInt(), 0xFFFFFFFF.toInt(), 0xFFB3B5B8.toInt(), 0xFF5D6064.toInt())
    private val chromePos = floatArrayOf(0f, 0.3f, 0.45f, 0.7f, 1f)

    /**
     * चपटी धातु की पट्टी (फ़ोटो ज़ूम): गोल नहीं - दबाकर चपटी की हुई पट्टी, दो सपाट हिस्से (आधा उजला ऊपर दिखता,
     * आधा गहरा नीचे दबा) बीच में तीखी धार; बाएँ बारीक चमक, दाएँ बारीक काली किनारी. रंग गहरा स्टील (gunmetal), चाँदी नहीं.
     */
    private val flatCols = intArrayOf(0xFFC9CAC8.toInt(), 0xFF8A8B88.toInt(), 0xFF6E6F6C.toInt(), 0xFF3E3F3C.toInt(), 0xFF2E2F2D.toInt(), 0xFF141414.toInt())
    private val flatPos = floatArrayOf(0f, 0.14f, 0.48f, 0.52f, 0.86f, 1f)
    private val legCols = intArrayOf(0xFFF0F0EE.toInt(), 0xFFB4B5B2.toInt(), 0xFF8E8F8C.toInt(), 0xFF5A5B58.toInt(), 0xFF454643.toInt(), 0xFF1A1A1A.toInt())
    /** [lift] 1 = ऊपर उठी (छाया दूर), 0 = पूरी अंदर दबी (छाया पास) */
    private fun strip(c: Canvas, x: Float, y0: Float, y1: Float, w: Float, shadow: Boolean = true, silver: Boolean = false, lift: Float = 1f) {
        if (y1 <= y0) return
        if (shadow) {
            pFill.shader = null
            pFill.color = Color.argb((40 + 14 * (1 - lift)).toInt(), 0, 0, 0)
            val o = w * (0.35f + 0.6f * lift)
            c.drawRect(x - w / 2 + o, y0 + o * 0.6f, x + w / 2 + o, y1 + o * 0.6f, pFill)
        }
        pFill.color = Color.BLACK
        pFill.shader = LinearGradient(x - w / 2, 0f, x + w / 2, 0f, if (silver) legCols else flatCols, flatPos, Shader.TileMode.CLAMP)
        c.drawRect(x - w / 2, y0, x + w / 2, y1, pFill)
        pFill.shader = null
        // खड़ी बारीक घिसाई (brushed) की धारियाँ
        pLine.shader = null
        pLine.strokeWidth = max(0.6f, w * 0.06f)
        pLine.color = 0x22FFFFFF
        c.drawLine(x - w * 0.22f, y0, x - w * 0.22f, y1, pLine)
        pLine.color = 0x1A000000
        c.drawLine(x + w * 0.30f, y0, x + w * 0.30f, y1, pLine)
    }

    /**
     * फ़ोटो (ज़ूम करके): टाइप-बार के पीछे पूरी पट्टी में धँसा हुआ गहरा खाँचा; हर बार ऊपर एक काली गोल-सिर वाली झिरी
     * से "अंदर से निकलकर" आती है - झिरी के अंदर बार का सिर मुड़ा (हुक) और अँधेरे में डूबा, नीचे बाहर चपटी पट्टी.
     */
    private fun drawMech(c: Canvas, g: K2Geo, t: Long) {
        val pitch = (g.barR - g.barL) / (Dk2Layout.TYPEBARS - 1)
        val sw = pitch * 0.42f
        val bw = pitch * 0.30f
        val top = g.mechTop + g.mechH * 0.17f
        val slotH = g.mechH * 0.56f
        val bottom = g.rowsTop + g.rowH * 2.45f
        // 1) धँसा हुआ खाँचा (फ़ोटो: #DD -> #B3, किनारे नरम)
        val rl = g.barL - pitch * 0.75f
        val rr = g.barR + pitch * 0.9f
        val rt = top + slotH * 0.25f
        val rb = bottom
        val fade = pitch * 0.9f
        val deep = 0xFFB4B4B2.toInt()
        pFill.color = Color.BLACK
        pFill.shader = LinearGradient(0f, rt, 0f, rt + slotH * 0.75f, Dk2Art.BG, deep, Shader.TileMode.CLAMP)
        c.drawRect(rl + fade, rt, rr - fade, rb, pFill)
        pFill.shader = LinearGradient(rl, 0f, rl + fade, 0f, 0x00B4B4B2, deep, Shader.TileMode.CLAMP)
        c.save(); c.clipRect(rl, rt, rl + fade, rb)
        c.drawRect(rl, rt, rl + fade, rb, pFill); c.restore()
        pFill.shader = LinearGradient(rr - fade, 0f, rr, 0f, deep, 0x00B4B4B2, Shader.TileMode.CLAMP)
        c.save(); c.clipRect(rr - fade, rt, rr, rb)
        c.drawRect(rr - fade, rt, rr, rb, pFill); c.restore()
        // खाँचे के ऊपरी किनारे की हल्की छाया (गहराई)
        pFill.shader = LinearGradient(0f, rt, 0f, rt + slotH * 0.35f, 0x00000000, 0x14000000, Shader.TileMode.CLAMP)
        c.drawRect(rl + fade * 0.5f, rt, rr - fade * 0.5f, rt + slotH * 0.35f, pFill)
        pFill.shader = null
        for (i in 0 until Dk2Layout.TYPEBARS) {
            val x = g.barX(i)
            val s = barSwing(i, t)
            val slot = RectF(x - sw / 2, top, x + sw / 2, top + slotH)
            // 2) झिरी: काली, ऊपर गोल, किनारे पर उजली धार (धातु में कटा छेद)
            pFill.color = 0x33FFFFFF
            c.drawRoundRect(RectF(slot.left - 0.6f * dp, slot.top - 0.3f * dp, slot.right + 0.9f * dp, slot.bottom + 0.8f * dp), sw / 2, sw / 2, pFill)
            pFill.color = Color.BLACK
            pFill.shader = LinearGradient(slot.left, 0f, slot.right, 0f, intArrayOf(0xFF2E2D2A.toInt(), 0xFF060606.toInt(), 0xFF020202.toInt(), 0xFF1C1C1C.toInt()),
                floatArrayOf(0f, 0.35f, 0.7f, 1f), Shader.TileMode.CLAMP)
            c.drawRoundRect(slot, sw / 2, sw / 2, pFill)
            pFill.shader = null
            // 3) बार: दबाने पर ऊपर उछलकर (प्लेटन की ओर) लौटती है
            c.save()
            c.translate(0f, -s * 4.5f * dp)
            val bx = x - sw * 0.10f
            strip(c, bx, top + slotH * 0.62f, bottom, bw)
            // झिरी के अंदर: पट्टी ऊपर जाकर पीछे (अंदर) की ओर नरम मोड़ लेती है - मोड़ पर चमक, ऊपर अँधेरे में गुम
            c.save()
            c.clipRect(slot.left + sw * 0.06f, slot.top, slot.right - sw * 0.16f, slot.bottom)
            val inL = bx - bw / 2
            val inR = bx + bw / 2
            val bendY = top + sw * 0.62f
            // अंदर वाला हिस्सा (ऊपर की ओर पतला होता, पीछे जाता)
            path.reset()
            path.moveTo(inL, slot.bottom)
            path.lineTo(inL, bendY + sw * 0.2f)
            path.quadTo(inL, bendY - sw * 0.05f, inL + bw * 0.35f, bendY - sw * 0.12f)
            path.lineTo(inR + bw * 0.1f, bendY - sw * 0.18f)
            path.quadTo(inR + bw * 0.2f, bendY + sw * 0.1f, inR, bendY + sw * 0.35f)
            path.lineTo(inR, slot.bottom)
            path.close()
            pFill.color = Color.BLACK
            pFill.shader = LinearGradient(0f, bendY - sw * 0.2f, 0f, slot.bottom, intArrayOf(0xFF1A1A1A.toInt(), 0xFFB8B9B7.toInt(), 0xFF8A8B88.toInt(), 0xFF6A6B68.toInt()),
                floatArrayOf(0f, 0.22f, 0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawPath(path, pFill)
            pFill.shader = null
            // मोड़ (soft corner) की उजली धार
            pLine.shader = null
            pLine.color = 0xCCEDEDEB.toInt(); pLine.strokeWidth = max(0.8f, bw * 0.16f)
            path.reset()
            path.moveTo(inL + bw * 0.08f, bendY + sw * 0.45f)
            path.quadTo(inL + bw * 0.08f, bendY + sw * 0.02f, inL + bw * 0.55f, bendY - sw * 0.06f)
            c.drawPath(path, pLine)
            // दाईं ओर गहरी परछाईं (पट्टी झिरी की दीवार से अंदर जाती)
            pFill.color = 0x99000000.toInt()
            c.drawRect(inR, bendY, inR + bw * 0.35f, slot.bottom, pFill)
            c.restore()
            c.restore()
            // 4) झिरी का अँधेरा ऊपर (गहराई)
            pFill.color = Color.BLACK
            pFill.shader = LinearGradient(0f, slot.top, 0f, slot.top + slotH * 0.45f, 0xEE000000.toInt(), 0x00000000, Shader.TileMode.CLAMP)
            c.drawRoundRect(slot, sw / 2, sw / 2, pFill)
            pFill.shader = null
            // झिरी की धातु-किनारी (कटे छेद का होंठ)
            pLine.color = 0x66FFFFFF; pLine.strokeWidth = max(0.6f, 0.5f * dp)
            c.drawArc(RectF(slot.left - 0.3f * dp, slot.top - 0.3f * dp, slot.right + 0.3f * dp, slot.top + sw + 0.3f * dp), 180f, 180f, false, pLine)
        }
    }

    /** हर चाबी के नीचे की मोटी गहरी डंडी + बाएँ किनारे / बीच के पिवट (फ़ोटो जैसी जगहों पर) */
    private fun drawRods(c: Canvas, g: K2Geo, t: Long) {
        val sw = g.u * 0.10f
        for ((i, cell) in g.cells.withIndex()) {
            if (cell.row >= g.rows.lastIndex) continue
            val p = springs.getOrNull(i)?.x ?: 0f
            // दबाने पर पूरी डंडी अंदर/नीचे धँसती है (बटन उसी पर लगा, साथ जाता) - छाया पास आती
            val off = p * PRESS_DP * dp
            val y0 = cell.cy + off
            val y1 = cell.slotB + g.rowH * 0.5f + off
            strip(c, cell.cx, y0, y1, sw, lift = 1f - p.coerceIn(0f, 1f))
        }
        // पिवट (गोल घुंडी + पीछे खड़ी पतली छड़): पंक्ति 2 में पहली चाबी के बाएँ; पंक्ति 3 में 1-2, 3-4 और आख़िरी दो के बीच; पंक्ति 4 में 1-2 के बीच
        fun gap(row: Int, after: Int): Pair<Float, Float>? {
            val a = g.cells.firstOrNull { it.row == row && it.col == after } ?: return null
            val b = g.cells.firstOrNull { it.row == row && it.col == after + 1 } ?: return null
            return (a.right + b.left) / 2f to a.cy
        }
        val pts = ArrayList<Pair<Float, Float>>()
        g.cells.firstOrNull { it.row == 1 && it.col == 0 }?.let { if (it.key.round) pts.add(it.left - g.u * 0.07f to it.cy - g.rowH * 0.05f) }
        if (g.rows.size >= 4) {
            val n3 = g.rows[2].size
            listOf(0, 2, n3 - 2).distinct().forEach { gap(2, it)?.let { q -> pts.add(q.first to q.second - g.rowH * 0.07f) } }
            gap(3, 0)?.let { pts.add(it) }
        }
        for ((x, y) in pts) pivot(c, g, x, y)
    }

    private fun pivot(c: Canvas, g: K2Geo, x: Float, y: Float) {
        strip(c, x, y - g.rowH * 0.62f, y + g.rowH * 0.55f, g.u * 0.065f)
        val w = g.u * 0.17f
        val h = g.rowH * 0.34f
        val r = RectF(x - w / 2, y - h / 2, x + w / 2, y + h / 2)
        pFill.color = 0x30000000
        c.drawRoundRect(RectF(r.left + 1.2f * dp, r.top + 1.8f * dp, r.right + 1.2f * dp, r.bottom + 1.8f * dp), w * 0.3f, w * 0.3f, pFill)
        pFill.color = Color.BLACK
        pFill.shader = LinearGradient(r.left, 0f, r.right, 0f, chromeCols, chromePos, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, w * 0.3f, w * 0.3f, pFill)
        pFill.shader = null
        pLine.shader = null
        pLine.color = 0x99404246.toInt(); pLine.strokeWidth = max(1f, 0.7f * dp)
        c.drawLine(r.left + w * 0.12f, r.top + h * 0.3f, r.right - w * 0.12f, r.top + h * 0.3f, pLine)
        c.drawLine(r.left + w * 0.12f, r.bottom - h * 0.3f, r.right - w * 0.12f, r.bottom - h * 0.3f, pLine)
        c.drawRoundRect(r, w * 0.3f, w * 0.3f, pLine)
    }

    // ------------------------------------------------------------ नीचे का आधार: स्पेसबार के नीचे दो स्प्रिंग-जोड़ + ग्लोब + माइक
    private val globeR = RectF()
    private val micR = RectF()

    private fun drawBase(c: Canvas, g: K2Geo) {
        val s = min(22 * dp, g.baseH * 0.5f)
        val cy = g.baseTop + g.baseH * 0.45f
        val gx = g.kbL + g.kbW * 0.075f
        val mx = g.kbL + g.kbW * 0.925f
        globeR.set(gx - s, cy - s, gx + s, cy + s)
        micR.set(mx - s, cy - s, mx + s, cy + s)
        val sp = g.find(K2Kind.SPACE)
        if (sp != null && g.rows.size == 4 && sp.row == g.rows.lastIndex) {
            val p = springs.getOrNull(g.cells.indexOf(sp))?.x ?: 0f
            val off = p * PRESS_DP * dp
            val legW = g.u * 0.12f
            // पैर पूरे स्पेस के साथ नीचे धँसते हैं
            val legTop = sp.bottom + legW * 0.55f + off
            val legBot = sp.bottom + g.u * 0.60f + off
            // स्प्रिंग: स्पेस के ठीक नीचे आड़ी मोटी कुंडली, दबने पर साथ नीचे
            for ((a, b) in listOf(0.115f to 0.26f, 0.745f to 0.87f)) {
                coilH(c, sp.left + a * sp.w, sp.left + b * sp.w, sp.bottom + g.u * 0.15f + off * 0.85f, g.u * 0.30f)
            }
            // पैर (फ़ोटो): चपटी धातु पट्टी, ऊपर नरम कोने से मुड़ी (स्प्रिंग की ओर), नीचे सीधा कटा सिरा
            for ((f, dir) in listOf(0.10f to 1f, 0.34f to -1f, 0.72f to 1f, 0.885f to -1f)) {
                val x = sp.left + f * sp.w
                val r = legW * 0.9f
                strip(c, x, legTop + r, legBot, legW, silver = true)
                pLine.shader = null; pLine.color = 0x66FFFFFF; pLine.strokeWidth = max(0.6f, legW * 0.12f)
                c.drawLine(x - legW * 0.4f, legBot - legW * 0.06f, x + legW * 0.2f, legBot - legW * 0.06f, pLine)
                // मोड़: चौथाई घेरा (सपाट पट्टी मुड़ी हुई)
                val cxE = x + dir * r
                val ro = r + legW / 2
                pLine.color = Color.BLACK
                pLine.strokeWidth = legW
                pLine.strokeCap = Paint.Cap.BUTT
                pLine.shader = RadialGradient(cxE, legTop + r, ro, intArrayOf(0xFF2A2B29.toInt(), 0xFF2A2B29.toInt(), 0xFF7C7D7A.toInt(), 0xFFD8D9D7.toInt(), 0xFF5E5F5C.toInt()),
                    floatArrayOf(0f, (r - legW / 2) / ro, (r - legW * 0.1f) / ro, (r + legW * 0.25f) / ro, 1f), Shader.TileMode.CLAMP)
                c.drawArc(RectF(cxE - r, legTop, cxE + r, legTop + 2 * r), if (dir > 0) 180f else 270f, 90f, false, pLine)
                pLine.shader = null
                pLine.strokeCap = Paint.Cap.ROUND
                // ऊपर का आड़ा टुकड़ा (स्पेस के नीचे टिका)
                val hx0 = min(cxE, cxE + dir * legW * 0.8f)
                val hx1 = max(cxE, cxE + dir * legW * 0.8f)
                pFill.color = Color.BLACK
                pFill.shader = LinearGradient(0f, legTop - legW / 2, 0f, legTop + legW / 2, legCols, flatPos, Shader.TileMode.CLAMP)
                c.drawRect(hx0, legTop - legW / 2, hx1, legTop + legW / 2, pFill)
                pFill.shader = null
            }
        }
        drawGlobe(c, gx, cy, g.u * 0.21f)
        drawMicIcon(c, mx, cy, g.u * 0.21f, Dk2Art.ICON)
    }

    /** आड़ी स्प्रिंग (फ़ोटो): अंदर गहरा, ऊपर से एक-एक मोटा स्टील छल्ला - सामने उजला, नीचे गहरा */
    private fun coilH(c: Canvas, x0: Float, x1: Float, cy: Float, h: Float) {
        val r = RectF(x0, cy - h / 2, x1, cy + h / 2)
        pFill.shader = null
        pFill.color = 0x33000000
        c.drawRoundRect(RectF(r.left + 1.2f * dp, r.top + 2.2f * dp, r.right + 1.8f * dp, r.bottom + 2.6f * dp), h * 0.4f, h * 0.4f, pFill)
        // चाँदी का बेलन (ऊपर उजला, बीच गहरी पट्टी, फिर चमक, नीचे गहरा)
        pFill.color = Color.BLACK
        pFill.shader = LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(0xFFD6D7D4.toInt(), 0xFF8C8D8A.toInt(), 0xFF3A3B38.toInt(), 0xFFB4B5B2.toInt(), 0xFF5E5F5C.toInt(), 0xFF1E1F1D.toInt()),
            floatArrayOf(0f, 0.22f, 0.42f, 0.62f, 0.82f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(r, h * 0.28f, h * 0.28f, pFill)
        pFill.shader = null
        // छल्लों के बीच की गहरी तिरछी दरारें + हर छल्ले की उजली धार
        val pitch = h * 0.42f
        val n = max(3, ((x1 - x0) / pitch).toInt())
        val step = (x1 - x0) / n
        c.save(); c.clipRect(r)
        for (k in 1 until n) {
            val x = x0 + k * step
            path.reset()
            path.moveTo(x - step * 0.18f, r.top)
            path.quadTo(x + step * 0.22f, cy, x - step * 0.05f, r.bottom)
            pLine.shader = null
            pLine.color = 0xEE101010.toInt(); pLine.strokeWidth = step * 0.26f
            c.drawPath(path, pLine)
            c.save(); c.translate(-step * 0.2f, 0f)
            pLine.color = 0xBBF2F2F0.toInt(); pLine.strokeWidth = step * 0.09f
            c.drawPath(path, pLine)
            c.restore()
        }
        c.restore()
        pLine.color = 0xFF4A4B4E.toInt(); pLine.strokeWidth = max(1f, 0.6f * dp)
        c.drawRoundRect(r, h * 0.28f, h * 0.28f, pLine)
    }

    private fun drawGlobe(c: Canvas, x: Float, y: Float, r: Float) {
        pLine.color = Dk2Art.ICON; pLine.strokeWidth = 1.6f * dp; pLine.shader = null
        c.drawCircle(x, y, r, pLine)
        c.drawOval(RectF(x - r * 0.45f, y - r, x + r * 0.45f, y + r), pLine)
        c.drawLine(x, y - r, x, y + r, pLine)
        c.drawLine(x - r, y, x + r, y, pLine)
        val dy = r * 0.52f
        val dx = r * 0.86f
        c.drawLine(x - dx, y - dy, x + dx, y - dy, pLine)
        c.drawLine(x - dx, y + dy, x + dx, y + dy, pLine)
    }

    /** फ़ोटो: पतला लंबा माइक, नीचे आधा घेरा + डंडी + आधार */
    private fun drawMicIcon(c: Canvas, x: Float, y: Float, r: Float, col: Int) {
        pLine.shader = null
        pLine.color = col; pLine.strokeWidth = max(1.2f * dp, r * 0.11f)
        val w = r * 0.40f
        c.drawRoundRect(RectF(x - w, y - r * 1.15f, x + w, y + r * 0.30f), w, w, pLine)
        path.reset()
        path.addArc(RectF(x - r * 0.78f, y - r * 0.70f, x + r * 0.78f, y + r * 0.62f), 10f, 160f)
        c.drawPath(path, pLine)
        c.drawLine(x, y + r * 0.62f, x, y + r * 1.05f, pLine)
        c.drawLine(x - r * 0.48f, y + r * 1.05f, x + r * 0.48f, y + r * 1.05f, pLine)
    }

    // ------------------------------------------------------------ चाबी
    private val dimFilters = HashMap<Int, LightingColorFilter>()

    private fun drawKey(c: Canvas, cell: K2Cell, p: Float) {
        val k = cell.key
        val red = k.kind == K2Kind.DELETE
        val off = p * PRESS_DP * dp
        val w = cell.w.toInt().coerceAtLeast(2)
        val h = cell.h.toInt().coerceAtLeast(2)
        // नरम छाया: आम हालत में बड़ी-गहरी नीचे, दबने पर छोटी-हल्की
        val pad = (h * 0.28f).toInt().coerceAtLeast(4)
        val sh = art.shadow(w, h, pad)
        val q = p.coerceIn(0f, 1.2f)
        pBmp.alpha = (255 * (1f - 0.62f * q)).toInt().coerceIn(40, 255)
        val shrink = 1f - 0.07f * q
        val sy = cell.top + h * 0.10f * (1f - q) + off * 0.9f + 1.5f * dp
        val sw = (w + pad * 2) * shrink
        val shh = (h + pad * 2) * shrink
        c.drawBitmap(sh, null, RectF(cell.cx - sw / 2, sy - pad * shrink + h * (1 - shrink) / 2, cell.cx + sw / 2, sy - pad * shrink + shh + h * (1 - shrink) / 2), pBmp)
        pBmp.alpha = 255
        // चेहरा (रिंग + गुंबद), दबने पर नीचे खिसका और रिंग की चमक कम
        val capB: Bitmap = art.cap(w, h, red)
        val dim = (q * 10).toInt().coerceIn(0, 10)
        pBmp.colorFilter = if (dim > 0) dimFilters.getOrPut(dim) { val m = (255 * (1f - 0.006f * dim)).toInt(); LightingColorFilter(Color.rgb(m, m, m), 0) } else null
        // डंडी के साथ अंदर धँसता: नीचे खिसका + ज़रा छोटा (दूर गया)
        val ks = 1f - 0.04f * q
        val dw = w * ks / 2f
        val dh = h * ks / 2f
        val ccy = cell.top + h / 2f + off
        c.drawBitmap(capB, null, RectF(cell.cx - dw, ccy - dh, cell.cx + dw, ccy + dh), pBmp)
        pBmp.colorFilter = null
        drawLabel(c, cell, cell.cx, cell.cy + off, red)
    }

    private fun drawLabel(c: Canvas, cell: K2Cell, x: Float, y: Float, red: Boolean) {
        val k = cell.key
        val s = cell.h
        when (k.kind) {
            K2Kind.SHIFT -> drawShift(c, x, y, s * 0.26f)
            K2Kind.DELETE -> drawDelete(c, x, y, s * 0.22f)
            K2Kind.ENTER -> drawEnter(c, x, y, s * 0.25f)
            K2Kind.EMOJI -> drawSmile(c, x, y, s * 0.24f)
            K2Kind.SPACE -> if (k.label.isNotBlank()) text(c, k.label, x, y, s * 0.28f, typeface, Dk2Art.INK)
            K2Kind.NUM, K2Kind.ABC -> text(c, k.label, x, y, s * 0.44f, typeface, Dk2Art.INK)
            K2Kind.LETTER -> {
                val dev = k.label.any { it.code in 0x0900..0x097F }
                val size = if (dev) s * 0.40f else if (k.label.length > 1) s * 0.36f else s * 0.46f
                text(c, k.label, x, y, size, typeface, Dk2Art.INK)
            }
        }
        if (red) Unit
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, tf: Typeface, col: Int) {
        pText.typeface = tf; pText.textSize = size; pText.color = col
        // फ़ोटो: serif अक्षर हल्का-सा मोटा (टाइपराइटर की स्याही) - पूरा bold नहीं
        if (tf === typeface) { pText.style = Paint.Style.FILL_AND_STROKE; pText.strokeWidth = size * 0.028f }
        c.drawText(s, x, y - (pText.descent() + pText.ascent()) / 2, pText)
        pText.style = Paint.Style.FILL; pText.strokeWidth = 0f
    }

    /** ऊपर वाला खोखला तीर (⇧). shift 1 = भरा हल्का, 2 (caps lock) = भरा गहरा + नीचे लकीर */
    private fun drawShift(c: Canvas, x: Float, y: Float, r: Float) {
        path.reset()
        path.moveTo(x, y - r)
        path.lineTo(x + r, y + r * 0.05f)
        path.lineTo(x + r * 0.45f, y + r * 0.05f)
        path.lineTo(x + r * 0.45f, y + r * 0.75f)
        path.lineTo(x - r * 0.45f, y + r * 0.75f)
        path.lineTo(x - r * 0.45f, y + r * 0.05f)
        path.lineTo(x - r, y + r * 0.05f)
        path.close()
        if (shift > 0) { pFill.color = if (shift == 2) Dk2Art.INK else 0xFF6D625A.toInt(); c.drawPath(path, pFill) }
        pLine.color = Dk2Art.INK; pLine.strokeWidth = max(1.2f * dp, r * 0.11f)
        c.drawPath(path, pLine)
        if (shift == 2) c.drawLine(x - r * 0.55f, y + r * 1.05f, x + r * 0.55f, y + r * 1.05f, pLine)
    }

    /** फ़ोटो: लाल चेहरे पर गहरे-लाल रेखा वाला ⌫ (अंदर से खाली), बीच में गहरा-लाल ✕ */
    private fun drawDelete(c: Canvas, x: Float, y: Float, r: Float) {
        val w = r * 1.45f
        val hh = r * 0.95f
        path.reset()
        path.moveTo(x - w, y)
        path.lineTo(x - w * 0.42f, y - hh)
        path.lineTo(x + w, y - hh)
        path.lineTo(x + w, y + hh)
        path.lineTo(x - w * 0.42f, y + hh)
        path.close()
        pLine.color = Dk2Art.RED_INK; pLine.strokeWidth = max(1.4f * dp, r * 0.17f)
        c.drawPath(path, pLine)
        val cx = x + w * 0.24f
        val d = r * 0.42f
        c.drawLine(cx - d, y - d, cx + d, y + d, pLine)
        c.drawLine(cx + d, y - d, cx - d, y + d, pLine)
    }

    /** मुड़ा हुआ तीर (↵) */
    private fun drawEnter(c: Canvas, x: Float, y: Float, r: Float) {
        pLine.color = Dk2Art.INK; pLine.strokeWidth = max(1.2f * dp, r * 0.10f)
        path.reset()
        path.moveTo(x + r * 1.1f, y - r * 0.9f)
        path.lineTo(x + r * 1.1f, y + r * 0.05f)
        path.quadTo(x + r * 1.1f, y + r * 0.45f, x + r * 0.7f, y + r * 0.45f)
        path.lineTo(x - r * 1.0f, y + r * 0.45f)
        c.drawPath(path, pLine)
        path.reset()
        path.moveTo(x - r * 0.45f, y - r * 0.1f)
        path.lineTo(x - r * 1.05f, y + r * 0.45f)
        path.lineTo(x - r * 0.45f, y + r * 1.0f)
        c.drawPath(path, pLine)
    }

    /** फ़ोटो: गोल चेहरा, दो आँखें, खुली मुस्कान में सफ़ेद दाँत */
    private fun drawSmile(c: Canvas, x: Float, y: Float, r: Float) {
        pLine.color = Dk2Art.INK; pLine.strokeWidth = max(1.2f * dp, r * 0.12f)
        c.drawCircle(x, y, r * 1.12f, pLine)
        pFill.color = Dk2Art.INK
        c.drawOval(RectF(x - r * 0.50f, y - r * 0.52f, x - r * 0.22f, y - r * 0.12f), pFill)
        c.drawOval(RectF(x + r * 0.22f, y - r * 0.52f, x + r * 0.50f, y - r * 0.12f), pFill)
        val m = RectF(x - r * 0.66f, y - r * 0.30f, x + r * 0.66f, y + r * 0.78f)
        c.drawArc(m, 0f, 180f, true, pFill)
        pFill.color = Dk2Art.FACE
        c.drawRect(x - r * 0.50f, y + r * 0.24f, x + r * 0.50f, y + r * 0.38f, pFill)
    }

    // ------------------------------------------------------------ लंबा दबाना: दूसरे अक्षर
    private class Alt(val cell: K2Cell, val items: List<String>, var sel: Int, val rect: RectF)
    private var alt: Alt? = null

    private fun drawAlt(c: Canvas) {
        val a = alt ?: return
        pFill.color = 0xFFFDFCF9.toInt()
        pFill.setShadowLayer(6 * dp, 0f, 2 * dp, 0x55000000)
        c.drawRoundRect(a.rect, 14 * dp, 14 * dp, pFill)
        pFill.clearShadowLayer()
        pLine.color = 0xFFB9BDC4.toInt(); pLine.strokeWidth = 1.5f * dp
        c.drawRoundRect(a.rect, 14 * dp, 14 * dp, pLine)
        val w = a.rect.width() / a.items.size
        a.items.forEachIndexed { i, s ->
            val cx = a.rect.left + w * (i + 0.5f)
            if (i == a.sel) { pFill.color = Dk2Art.TEAL; c.drawRoundRect(RectF(cx - w / 2 + 3 * dp, a.rect.top + 3 * dp, cx + w / 2 - 3 * dp, a.rect.bottom - 3 * dp), 10 * dp, 10 * dp, pFill) }
            text(c, s, cx, a.rect.centerY(), a.rect.height() * 0.45f, typeface, if (i == a.sel) Color.WHITE else Dk2Art.INK)
        }
    }

    // ------------------------------------------------------------ पॉपअप (थीम + सेटिंग)
    private val panelR = RectF()
    private val cardR = arrayOf(RectF(), RectF())
    private val menuRows = Array(4) { RectF() }
    private val closeR = RectF()
    private var thumbs: Array<Bitmap?> = arrayOfNulls(2)
    private var clipRows: List<Pair<RectF, String>> = emptyList()
    private var emojiCells: List<Pair<RectF, String>> = emptyList()
    private val backR = RectF()
    private val emojiAbcR = RectF()
    private val emojiDelR = RectF()

    private fun panelFrame(c: Canvas, g: K2Geo) {
        panelR.set(g.kbL + 6 * dp, g.barH + 4 * dp, g.kbL + g.kbW - 6 * dp, g.height - 4 * dp)
        pFill.color = 0xFFF8F8FA.toInt()
        pFill.setShadowLayer(8 * dp, 0f, 3 * dp, 0x50000000)
        c.drawRoundRect(panelR, 18 * dp, 18 * dp, pFill)
        pFill.clearShadowLayer()
        pLine.color = 0x22000000; pLine.strokeWidth = 1 * dp
        c.drawRoundRect(panelR, 18 * dp, 18 * dp, pLine)
    }

    private fun drawMenu(c: Canvas, g: K2Geo) {
        panelFrame(c, g)
        val inner = RectF(panelR.left + 10 * dp, panelR.top + 10 * dp, panelR.right - 10 * dp, panelR.bottom - 8 * dp)
        val cardH = min(inner.height() * 0.46f, 120 * dp)
        val gap = 10 * dp
        val cw = (inner.width() - gap) / 2
        for (i in 0..1) {
            val r = cardR[i]
            r.set(inner.left + i * (cw + gap), inner.top, inner.left + i * (cw + gap) + cw, inner.top + cardH)
            val sel = theme == i + 1
            pFill.color = Color.WHITE
            pFill.setShadowLayer(3 * dp, 0f, 1.5f * dp, 0x33000000)
            c.drawRoundRect(r, 12 * dp, 12 * dp, pFill)
            pFill.clearShadowLayer()
            pLine.color = if (sel) Dk2Art.TEAL else 0x22000000; pLine.strokeWidth = (if (sel) 2.2f else 1f) * dp
            c.drawRoundRect(r, 12 * dp, 12 * dp, pLine)
            val th = RectF(r.left + 8 * dp, r.top + 8 * dp, r.right - 8 * dp, r.bottom - 26 * dp)
            Dk2Thumb.draw(c, th, i + 1, if (i == 1) thumb(th) else art.kb1)
            pText.textAlign = Paint.Align.LEFT
            pText.typeface = bold; pText.textSize = 12.5f * dp; pText.color = Dk2Art.SLATE
            c.drawText(if (i == 0) "DK कीबोर्ड 1" else "DK कीबोर्ड 2", r.left + 10 * dp, r.bottom - 9 * dp, pText)
            pText.textAlign = Paint.Align.CENTER
            if (sel) check(c, r.right - 16 * dp, r.bottom - 14 * dp, 8 * dp)
        }
        val rowsTop = inner.top + cardH + 8 * dp
        val rh = ((inner.bottom - rowsTop) / 4f).coerceAtMost(44 * dp)
        val names = listOf("क्लिपबोर्ड", "कीबोर्ड का आकार", "आवाज़", "कंपन")
        val subs = listOf("कॉपी किया हुआ देखें", "हैंडल वाले डिब्बे से", "", "")
        for (i in 0..3) {
            val r = menuRows[i]
            r.set(inner.left, rowsTop + i * rh, inner.right, rowsTop + (i + 1) * rh)
            if (i > 0) { pLine.color = 0x1A000000; pLine.strokeWidth = 1 * dp; c.drawLine(r.left + 8 * dp, r.top, r.right - 8 * dp, r.top, pLine) }
            val iy = r.centerY()
            menuIcon(c, i, r.left + 16 * dp, iy, min(9 * dp, rh * 0.28f))
            pText.textAlign = Paint.Align.LEFT
            pText.typeface = bold; pText.textSize = min(14 * dp, rh * 0.40f); pText.color = 0xFF24282E.toInt()
            c.drawText(names[i], r.left + 36 * dp, iy - (pText.descent() + pText.ascent()) / 2, pText)
            if (subs[i].isNotEmpty()) {
                val nw = pText.measureText(names[i])
                pText.typeface = Typeface.DEFAULT; pText.textSize = min(11.5f * dp, rh * 0.33f); pText.color = 0xFF7A7F87.toInt()
                c.drawText(subs[i], r.left + 44 * dp + nw, iy - (pText.descent() + pText.ascent()) / 2, pText)
            }
            pText.textAlign = Paint.Align.CENTER
            when (i) {
                0, 1 -> chevron(c, r.right - 12 * dp, iy)
                2 -> toggle(c, r.right - 26 * dp, iy, soundOn)
                3 -> toggle(c, r.right - 26 * dp, iy, hapticOn)
            }
        }
    }

    /** KB2 कार्ड की छोटी तस्वीर = यही कीबोर्ड छोटा करके (एक बार बनती है) */
    private fun thumb(r: RectF): Bitmap? {
        thumbs[1]?.let { return it }
        if (width <= 0 || geo.height <= 0f) return null
        return runCatching {
            val full = Bitmap.createBitmap(width, geo.height.toInt(), Bitmap.Config.ARGB_8888)
            val cv = Canvas(full)
            panelDraw = false
            drawBody(cv); drawBar(cv, geo, 0L); drawMech(cv, geo, 0L); drawRods(cv, geo, 0L); drawBase(cv, geo)
            for ((i, cell) in geo.cells.withIndex()) drawKey(cv, cell, springs.getOrNull(i)?.x ?: 0f)
            panelDraw = true
            val sc = min(r.width() * 2 / full.width, r.height() * 2 / full.height)
            Bitmap.createScaledBitmap(full, (full.width * sc).toInt().coerceAtLeast(1), (full.height * sc).toInt().coerceAtLeast(1), true).also { full.recycle(); thumbs[1] = it }
        }.getOrNull()
    }
    private var panelDraw = true

    private fun check(c: Canvas, x: Float, y: Float, r: Float) {
        pFill.color = Dk2Art.TEAL
        c.drawCircle(x, y, r, pFill)
        pLine.color = Color.WHITE; pLine.strokeWidth = 1.8f * dp
        path.reset(); path.moveTo(x - r * 0.45f, y); path.lineTo(x - r * 0.1f, y + r * 0.38f); path.lineTo(x + r * 0.5f, y - r * 0.35f)
        c.drawPath(path, pLine)
    }

    private fun chevron(c: Canvas, x: Float, y: Float) {
        pLine.color = 0xFF8A8F97.toInt(); pLine.strokeWidth = 1.8f * dp
        path.reset(); path.moveTo(x - 4 * dp, y - 6 * dp); path.lineTo(x + 1 * dp, y); path.lineTo(x - 4 * dp, y + 6 * dp)
        c.drawPath(path, pLine)
    }

    private fun toggle(c: Canvas, x: Float, y: Float, on: Boolean) {
        val r = RectF(x - 18 * dp, y - 10 * dp, x + 18 * dp, y + 10 * dp)
        pFill.color = if (on) Dk2Art.TEAL else 0xFFC9CCD2.toInt()
        c.drawRoundRect(r, 10 * dp, 10 * dp, pFill)
        pFill.color = Color.WHITE
        pFill.setShadowLayer(1.5f * dp, 0f, 0.8f * dp, 0x55000000)
        c.drawCircle(if (on) r.right - 10 * dp else r.left + 10 * dp, y, 8 * dp, pFill)
        pFill.clearShadowLayer()
    }

    private fun menuIcon(c: Canvas, i: Int, x: Float, y: Float, r: Float) {
        pLine.color = 0xFF4A4F57.toInt(); pLine.strokeWidth = 1.6f * dp
        when (i) {
            0 -> { // क्लिपबोर्ड
                c.drawRoundRect(RectF(x - r * 0.8f, y - r * 0.85f, x + r * 0.8f, y + r), 2.5f * dp, 2.5f * dp, pLine)
                c.drawRoundRect(RectF(x - r * 0.4f, y - r * 1.12f, x + r * 0.4f, y - r * 0.62f), 1.5f * dp, 1.5f * dp, pLine)
            }
            1 -> { // आकार: डिब्बा + हैंडल
                c.drawRect(x - r, y - r * 0.7f, x + r, y + r * 0.7f, pLine)
                pFill.color = 0xFF4A4F57.toInt()
                c.drawRoundRect(RectF(x - r * 0.45f, y - r * 0.95f, x + r * 0.45f, y - r * 0.55f), r * 0.2f, r * 0.2f, pFill)
            }
            2 -> { // आवाज़
                path.reset(); path.moveTo(x - r, y - r * 0.35f); path.lineTo(x - r * 0.45f, y - r * 0.35f); path.lineTo(x + r * 0.15f, y - r * 0.9f)
                path.lineTo(x + r * 0.15f, y + r * 0.9f); path.lineTo(x - r * 0.45f, y + r * 0.35f); path.lineTo(x - r, y + r * 0.35f); path.close()
                c.drawPath(path, pLine)
                c.drawArc(RectF(x - r * 0.3f, y - r * 0.7f, x + r * 0.9f, y + r * 0.7f), -50f, 100f, false, pLine)
            }
            else -> { // कंपन
                c.drawRoundRect(RectF(x - r * 0.45f, y - r, x + r * 0.45f, y + r), 2 * dp, 2 * dp, pLine)
                c.drawLine(x - r * 0.85f, y - r * 0.45f, x - r * 0.85f, y + r * 0.45f, pLine)
                c.drawLine(x + r * 0.85f, y - r * 0.45f, x + r * 0.85f, y + r * 0.45f, pLine)
            }
        }
    }

    private fun drawClips(c: Canvas, g: K2Geo) {
        panelFrame(c, g)
        backR.set(panelR.left + 6 * dp, panelR.top + 4 * dp, panelR.left + 40 * dp, panelR.top + 38 * dp)
        pLine.color = Dk2Art.SLATE; pLine.strokeWidth = 2 * dp
        val bx = backR.centerX(); val by = backR.centerY()
        path.reset(); path.moveTo(bx + 4 * dp, by - 7 * dp); path.lineTo(bx - 3 * dp, by); path.lineTo(bx + 4 * dp, by + 7 * dp)
        c.drawPath(path, pLine)
        pText.textAlign = Paint.Align.LEFT
        pText.typeface = bold; pText.textSize = 14.5f * dp; pText.color = 0xFF24282E.toInt()
        c.drawText("क्लिपबोर्ड", backR.right + 4 * dp, by - (pText.descent() + pText.ascent()) / 2, pText)
        pText.textAlign = Paint.Align.CENTER
        val top = backR.bottom + 4 * dp
        val rh = 40 * dp
        val out = ArrayList<Pair<RectF, String>>()
        if (clips.isEmpty()) {
            pText.typeface = Typeface.DEFAULT; pText.textSize = 13 * dp; pText.color = 0xFF7A7F87.toInt()
            c.drawText("अभी कुछ कॉपी नहीं किया", panelR.centerX(), top + 30 * dp, pText)
        }
        clips.forEachIndexed { i, s ->
            val r = RectF(panelR.left + 10 * dp, top + i * (rh + 6 * dp) - panelScroll, panelR.right - 10 * dp, top + i * (rh + 6 * dp) + rh - panelScroll)
            if (r.bottom > panelR.bottom - 4 * dp || r.top < top - 1) return@forEachIndexed
            pFill.color = Color.WHITE
            pFill.setShadowLayer(2 * dp, 0f, 1 * dp, 0x26000000)
            c.drawRoundRect(r, 10 * dp, 10 * dp, pFill)
            pFill.clearShadowLayer()
            pText.textAlign = Paint.Align.LEFT
            pText.typeface = Typeface.DEFAULT; pText.textSize = 13.5f * dp; pText.color = 0xFF2A2E34.toInt()
            c.drawText(ellipsize(s.replace('\n', ' '), r.width() - 24 * dp), r.left + 12 * dp, r.centerY() - (pText.descent() + pText.ascent()) / 2, pText)
            pText.textAlign = Paint.Align.CENTER
            out.add(r to s)
        }
        clipRows = out
    }

    private fun drawEmoji(c: Canvas, g: K2Geo) {
        panelFrame(c, g)
        val bottomH = 40 * dp
        val area = RectF(panelR.left + 6 * dp, panelR.top + 6 * dp, panelR.right - 6 * dp, panelR.bottom - bottomH - 4 * dp)
        val cols = 8
        val cs = area.width() / cols
        val rowsN = max(1, (area.height() / cs).toInt())
        val out = ArrayList<Pair<RectF, String>>()
        pText.typeface = Typeface.DEFAULT; pText.textSize = cs * 0.55f; pText.color = Color.BLACK
        val first = (panelScroll / cs).toInt().coerceAtLeast(0) * cols
        for (i in 0 until cols * rowsN) {
            val e = emoji.getOrNull(first + i) ?: break
            val r = RectF(area.left + (i % cols) * cs, area.top + (i / cols) * cs, area.left + (i % cols + 1) * cs, area.top + (i / cols + 1) * cs)
            c.drawText(e, r.centerX(), r.centerY() - (pText.descent() + pText.ascent()) / 2, pText)
            out.add(r to e)
        }
        emojiCells = out
        emojiAbcR.set(panelR.left + 10 * dp, panelR.bottom - bottomH, panelR.left + 90 * dp, panelR.bottom - 6 * dp)
        emojiDelR.set(panelR.right - 90 * dp, panelR.bottom - bottomH, panelR.right - 10 * dp, panelR.bottom - 6 * dp)
        for ((r, lab) in listOf(emojiAbcR to "ABC", emojiDelR to "⌫")) {
            val cap = art.cap(r.width().toInt(), r.height().toInt(), lab == "⌫")
            c.drawBitmap(cap, r.left, r.top, pBmp)
            if (lab == "⌫") drawDelete(c, r.centerX(), r.centerY(), r.height() * 0.22f) else text(c, lab, r.centerX(), r.centerY(), r.height() * 0.32f, bold, Dk2Art.INK)
        }
    }

    // ------------------------------------------------------------ आकार बदलना (Gboard जैसा डिब्बा + हैंडल)
    private val rzFrame = RectF()
    private val rzTop = RectF()
    private val rzLeft = RectF()
    private val rzRight = RectF()
    private val rzDone = RectF()
    private val rzReset = RectF()

    private fun drawResize(c: Canvas, g: K2Geo) {
        pFill.color = 0x66101418
        c.drawRect(0f, g.barH, width.toFloat(), g.height, pFill)
        rzFrame.set(g.kbL + 3 * dp, g.barH + 3 * dp, g.kbL + g.kbW - 3 * dp, g.height - 3 * dp)
        pLine.color = Dk2Art.TEAL; pLine.strokeWidth = 2.5f * dp
        c.drawRoundRect(rzFrame, 12 * dp, 12 * dp, pLine)
        rzTop.set(rzFrame.centerX() - 28 * dp, rzFrame.top - 4 * dp, rzFrame.centerX() + 28 * dp, rzFrame.top + 14 * dp)
        rzLeft.set(rzFrame.left - 4 * dp, rzFrame.centerY() - 26 * dp, rzFrame.left + 14 * dp, rzFrame.centerY() + 26 * dp)
        rzRight.set(rzFrame.right - 14 * dp, rzFrame.centerY() - 26 * dp, rzFrame.right + 4 * dp, rzFrame.centerY() + 26 * dp)
        pFill.color = Dk2Art.TEAL
        c.drawRoundRect(rzTop, 7 * dp, 7 * dp, pFill)
        c.drawRoundRect(rzLeft, 7 * dp, 7 * dp, pFill)
        c.drawRoundRect(rzRight, 7 * dp, 7 * dp, pFill)
        pLine.color = Color.WHITE; pLine.strokeWidth = 1.6f * dp
        c.drawLine(rzTop.centerX() - 12 * dp, rzTop.centerY() - 2 * dp, rzTop.centerX() + 12 * dp, rzTop.centerY() - 2 * dp, pLine)
        c.drawLine(rzTop.centerX() - 12 * dp, rzTop.centerY() + 2 * dp, rzTop.centerX() + 12 * dp, rzTop.centerY() + 2 * dp, pLine)
        val cx = rzFrame.centerX(); val cy = rzFrame.centerY()
        rzDone.set(cx - 96 * dp, cy - 20 * dp, cx - 6 * dp, cy + 20 * dp)
        rzReset.set(cx + 6 * dp, cy - 20 * dp, cx + 96 * dp, cy + 20 * dp)
        for ((r, s) in listOf(rzDone to "✓ Done", rzReset to "Reset")) {
            pFill.color = if (s.startsWith("✓")) Dk2Art.TEAL else Color.WHITE
            pFill.setShadowLayer(3 * dp, 0f, 1 * dp, 0x55000000)
            c.drawRoundRect(r, 20 * dp, 20 * dp, pFill)
            pFill.clearShadowLayer()
            text(c, s, r.centerX(), r.centerY(), 14 * dp, bold, if (s.startsWith("✓")) Color.WHITE else Dk2Art.SLATE)
        }
    }

    // ============================================================ छूना
    private class Ptr(val cellIdx: Int, val downAt: Long, val x0: Float, val y0: Float)
    private val pointers = HashMap<Int, Ptr>()
    private var longRun: Runnable? = null
    private var repeatRun: Runnable? = null
    private var dragMode = 0 // resize: 1 ऊपर, 2 बाएँ, 3 दाएँ
    private var dragY0 = 0f
    private var dragX0 = 0f
    private var dragScale0 = 1f
    private var dragW0 = 1f
    private var scrollY0 = 0f
    private var scroll0 = 0f

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (resizing) return resizeTouch(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                down(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) move(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                up(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_CANCEL -> { pointers.keys.toList().forEach { cancel(it) } }
        }
        return true
    }

    private fun down(id: Int, x: Float, y: Float) {
        val g = geo
        if (y < g.barH) {
            if (pointers.isEmpty()) barDown = true
            barX = x; barY = y; return
        }
        if (panel != Panel.NONE) { panelDown = true; scrollY0 = y; scroll0 = panelScroll; barX = x; barY = y; return }
        if (globeR.contains(x, y) || micR.contains(x, y)) { iconDown = if (globeR.contains(x, y)) 1 else 2; iconAt = now(); postLongIcon(); return }
        val cell = g.hit(x, y) ?: return
        val idx = g.cells.indexOf(cell)
        if (idx < 0) return
        pointers[id] = Ptr(idx, now(), x, y)
        press(idx, 1f)
        l.onDown(cell.key)
        if (cell.key.kind == K2Kind.DELETE) {
            l.onKey(cell.key)
            val r = object : Runnable {
                override fun run() { if (pointers.values.any { it.cellIdx == idx }) { l.onDeleteRepeat(); kickBar(cell.bar, 0.6f); postDelayed(this, 55) } }
            }
            repeatRun = r
            postDelayed(r, 420)
        } else if (cell.key.alts.isNotEmpty()) {
            val r = Runnable { if (pointers[id]?.cellIdx == idx) openAlt(cell) }
            longRun = r
            postDelayed(r, 360)
        }
        tick()
    }

    private var barDown = false
    private var panelDown = false
    private var iconDown = 0
    private var iconAt = 0L
    private var iconLongDone = false
    private var barX = 0f
    private var barY = 0f

    private fun postLongIcon() {
        iconLongDone = false
        postDelayed({ if (iconDown == 1 && now() - iconAt >= 450) { iconLongDone = true; l.onGlobe(true) } }, 460)
    }

    private fun move(id: Int, x: Float, y: Float) {
        if (panelDown && (panel == Panel.CLIP || panel == Panel.EMOJI)) { panelScroll = (scroll0 + (scrollY0 - y)).coerceAtLeast(0f); invalidate(); return }
        val a = alt
        val p = pointers[id] ?: return
        if (a != null && a.cell == geo.cells.getOrNull(p.cellIdx)) {
            val w = a.rect.width() / a.items.size
            a.sel = ((x - a.rect.left) / w).toInt().coerceIn(0, a.items.lastIndex)
            invalidate()
        }
    }

    private fun up(id: Int, x: Float, y: Float) {
        if (barDown && pointers.isEmpty()) { barDown = false; barTap(x, y); return }
        if (panelDown) {
            panelDown = false
            if (abs(y - scrollY0) < 12 * dp) panelTap(x, y)
            return
        }
        if (iconDown != 0) {
            val which = iconDown
            iconDown = 0
            if (!iconLongDone) { if (which == 1) l.onGlobe(false) else l.onMic() }
            return
        }
        val p = pointers.remove(id) ?: return
        longRun?.let { removeCallbacks(it) }; longRun = null
        if (pointers.isEmpty()) repeatRun?.let { removeCallbacks(it) }
        release(p.cellIdx)
        val cell = geo.cells.getOrNull(p.cellIdx) ?: return
        val a = alt
        if (a != null && a.cell == cell) {
            alt = null
            l.onText(a.items[a.sel])
            invalidate()
            return
        }
        if (cell.key.kind != K2Kind.DELETE) {
            if (cell.key.kind == K2Kind.EMOJI) { l.onPanel(Panel.EMOJI); return }
            l.onKey(cell.key)
        }
    }

    private fun cancel(id: Int) {
        val p = pointers.remove(id) ?: return
        release(p.cellIdx)
        alt = null
        longRun?.let { removeCallbacks(it) }
        repeatRun?.let { removeCallbacks(it) }
    }

    private fun openAlt(cell: K2Cell) {
        val items = listOf(cell.key.text) + cell.key.alts
        val iw = 38 * dp
        val w = iw * items.size
        val h = 46 * dp
        var l0 = cell.cx - iw / 2
        l0 = l0.coerceIn(4 * dp, width - w - 4 * dp)
        val top = (cell.top - h - 6 * dp).coerceAtLeast(geo.barH + 2 * dp)
        alt = Alt(cell, items, if (items.size > 1) 1 else 0, RectF(l0, top, l0 + w, top + h))
        invalidate()
    }

    private fun barTap(x: Float, y: Float) {
        if (ghostR.contains(x, y) || x > ghostR.left - 4 * dp) { l.onGhost(); return }
        if (typing && x < clearR.right + 4 * dp) { l.onClearAll(); return }
        if (!typing && themeR.contains(x, y) || (!typing && x < themeR.right + 2 * dp)) { l.onPanel(if (panel == Panel.MENU) Panel.NONE else Panel.MENU); return }
        if (!typing && x < langR.right + 4 * dp) { l.onLang(); return }
        if (coilVisible(now())) return
        if (chip != null) { l.onChip(); return }
        sugSlots().firstOrNull { it.first.contains(x, y.coerceIn(it.first.top, it.first.bottom)) }?.let { l.onSuggestion(it.second) }
    }

    private fun panelTap(x: Float, y: Float) {
        when (panel) {
            Panel.MENU -> {
                if (!panelR.contains(x, y)) { l.onPanel(Panel.NONE); return }
                cardR.forEachIndexed { i, r -> if (r.contains(x, y)) { theme = i + 1; invalidate(); l.onTheme(i + 1); return } }
                when {
                    menuRows[0].contains(x, y) -> l.onPanel(Panel.CLIP)
                    menuRows[1].contains(x, y) -> { l.onPanel(Panel.NONE); startResize() }
                    menuRows[2].contains(x, y) -> { soundOn = !soundOn; invalidate(); l.onSound(soundOn) }
                    menuRows[3].contains(x, y) -> { hapticOn = !hapticOn; invalidate(); l.onHaptic(hapticOn) }
                }
            }
            Panel.CLIP -> {
                if (backR.contains(x, y)) { l.onPanel(Panel.MENU); return }
                clipRows.firstOrNull { it.first.contains(x, y) }?.let { l.onText(it.second); l.onPanel(Panel.NONE) }
            }
            Panel.EMOJI -> {
                if (emojiAbcR.contains(x, y)) { l.onPanel(Panel.NONE); return }
                if (emojiDelR.contains(x, y)) { l.onKey(K2Key("⌫", K2Kind.DELETE)); return }
                emojiCells.firstOrNull { it.first.contains(x, y) }?.let { l.onText(it.second) }
            }
            Panel.NONE -> Unit
        }
    }

    fun startResize() { resizing = true; panel = Panel.NONE }

    private fun resizeTouch(e: MotionEvent): Boolean {
        val x = e.x; val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val slop = 14 * dp
                dragMode = when {
                    RectF(rzTop.left - slop, rzTop.top - slop, rzTop.right + slop, rzTop.bottom + slop).contains(x, y) -> 1
                    RectF(rzLeft.left - slop, rzLeft.top - slop, rzLeft.right + slop, rzLeft.bottom + slop).contains(x, y) -> 2
                    RectF(rzRight.left - slop, rzRight.top - slop, rzRight.right + slop, rzRight.bottom + slop).contains(x, y) -> 3
                    else -> 0
                }
                dragY0 = e.rawY; dragX0 = e.rawX; dragScale0 = scale; dragW0 = widthFrac
            }
            MotionEvent.ACTION_MOVE -> when (dragMode) {
                1 -> {
                    val keysH = geo.height - geo.barH
                    val ns = (dragScale0 * (keysH + (dragY0 - e.rawY)) / keysH).coerceIn(Dk2Prefs.SCALE_MIN, Dk2Prefs.SCALE_MAX)
                    if (abs(ns - scale) > 0.004f) { scale = ns; l.onResize(scale, widthFrac, false) }
                }
                2, 3 -> {
                    val dx = (e.rawX - dragX0) * (if (dragMode == 2) -2f else 2f)
                    val nw = (dragW0 + dx / width).coerceIn(Dk2Prefs.WIDTH_MIN, 1f)
                    if (abs(nw - widthFrac) > 0.003f) { widthFrac = nw; l.onResize(scale, widthFrac, false) }
                }
            }
            MotionEvent.ACTION_UP -> {
                if (dragMode == 0) {
                    if (rzDone.contains(x, y)) { resizing = false; l.onResize(scale, widthFrac, true) }
                    else if (rzReset.contains(x, y)) { scale = 0.92f; widthFrac = 1f; l.onResize(scale, widthFrac, false) }
                }
                dragMode = 0
            }
        }
        return true
    }

    // ============================================================ एनिमेशन (बाहर से भी - घोस्ट)
    private fun press(idx: Int, depth: Float) {
        val s = springs.getOrNull(idx) ?: return
        s.target = depth
        geo.cells.getOrNull(idx)?.let { kickBar(it.bar, depth) }
    }

    private fun release(idx: Int) {
        springs.getOrNull(idx)?.target = 0f
        tick()
    }

    private fun kickBar(i: Int, amp: Float) {
        if (i !in barAt.indices) return
        barAt[i] = now()
        barAmp[i] = amp.coerceIn(0.3f, 1f)
        tick()
    }

    /** घोस्ट ने लिखा: वही चाबी अपने-आप धँसे-उठे ([depth] हल्का = पास वाली / स्पेसबार) */
    fun ghostPress(cell: K2Cell, depth: Float) {
        val idx = geo.cells.indexOfFirst { it.row == cell.row && it.col == cell.col }
        if (idx < 0) return
        press(idx, depth)
        tick()
        postDelayed({ if (pointers.values.none { it.cellIdx == idx }) release(idx) }, GHOST_HOLD_MS)
    }

    /** test / तस्वीर: चाबी को सीधे दबी हालत में रखो */
    fun setPressedForShot(label: String, depth: Float = 1f) {
        val idx = geo.cells.indexOfFirst { it.key.label == label || (label == " " && it.key.kind == K2Kind.SPACE) }
        if (idx < 0) return
        springs[idx].x = depth; springs[idx].target = depth
        barAt[geo.cells[idx].bar] = now() - 34
        barAmp[geo.cells[idx].bar] = 1f
    }

    /** test: अभी किस चाबी की स्प्रिंग कितनी धँसी */
    fun depthOf(label: String): Float = geo.cells.indexOfFirst { it.key.label == label }.let { if (it < 0) -1f else springs[it].x }

    fun targetOf(label: String): Float = geo.cells.indexOfFirst { it.key.label == label }.let { if (it < 0) -1f else springs[it].target }

    /** test: समय आगे (एनिमेशन) */
    fun advance(ms: Long) {
        var left = ms.toFloat()
        while (left > 0f) { val d = min(16f, left); step(d / 1000f, now()); left -= d }
    }

    /** test / तस्वीर: लहर पूरी फैली हुई दिखे */
    fun ghostForShot(level: Float) {
        ghostOn = true
        ghostLevel = level
        this.level = level
        ghostChangedAt = now() - COIL_IN_MS.toLong() - 10
    }

    fun clearThumb() { thumbs[1] = null }

    companion object {
        const val PRESS_DP = 5f
        const val BAR_MS = 240L
        const val COIL_IN_MS = 420f
        const val COIL_OUT_MS = 520f
        const val GHOST_HOLD_MS = 70L
        const val CLEAR_ALL = "सब चुनकर मिटाओ"
    }
}
