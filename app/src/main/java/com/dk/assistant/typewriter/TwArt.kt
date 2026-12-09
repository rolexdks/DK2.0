package com.dk.assistant.typewriter

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 9 दिसंबर 2026 (मालिक: "तस्वीर जैसा हूबहू, एक-एक detail"): टाइपराइटर कीबोर्ड की पूरी कला - हर frame vector से बनती है
 * (bitmap नहीं), इसलिए Resize पर कुछ भी खिंचता / धुँधला नहीं होता: गोल बटन गोल ही रहते हैं, सिर्फ़ [TwGeometry] बदलती है.
 *
 * परतें (पीछे -> आगे): क्रीम-चाँदी ढाँचा -> अंदर की ट्रे (ऊपर अँधेरी) -> पीछे की स्टील छड़ + कंघी के हुक
 * -> हर बटन का स्टील लीवर (दबने पर थोड़ा झुकता) -> बटन (छाया, मोटाई, चाँदी की अँगूठी, मोती चेहरा, उभरा serif अक्षर)
 * -> स्पेस / ↵ के नीचे की पिनें + स्प्रिंग -> सामने की छड़ और उठा किनारा.
 *
 * तेज़ी: हर gradient एक बार "इकाई" आकार में बनता है और हर बटन के लिए सिर्फ़ Matrix बदलता है (हर frame नई चीज़ नहीं).
 */
class TwArt(private var theme: TwTheme, typeface: Typeface?) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val m = Matrix()
    private val rf = RectF()
    private val path = Path()
    private var face: Typeface = typeface ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)

    // इकाई gradients (केंद्र 0,0 / त्रिज्या 1 या ऊँचाई 0..1)
    private lateinit var ringSh: Shader
    private lateinit var faceSh: Shader
    private lateinit var redSh: Shader
    private lateinit var ivorySh: Shader
    private lateinit var shadowSh: Shader
    private lateinit var steelV: Shader
    private lateinit var steelH: Shader

    init { setTheme(theme) }

    fun setTheme(t: TwTheme) {
        theme = t
        val ring = t.ring
        ringSh = LinearGradient(0f, -1f, 0f, 1f,
            intArrayOf(TwTheme.mix(ring, WHITE, 0.75f), TwTheme.mix(ring, WHITE, 0.2f), TwTheme.mix(ring, BLACK, 0.38f), TwTheme.mix(ring, WHITE, 0.1f), TwTheme.mix(ring, WHITE, 0.6f)),
            floatArrayOf(0f, 0.3f, 0.55f, 0.8f, 1f), Shader.TileMode.CLAMP)
        faceSh = RadialGradient(-0.25f, -0.35f, 1.25f,
            intArrayOf(TwTheme.mix(t.cap, WHITE, 0.6f), t.cap, TwTheme.mix(t.cap, BLACK, 0.13f)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        redSh = LinearGradient(0f, 0f, 0f, 1f, intArrayOf(TwTheme.mix(t.danger, WHITE, 0.18f), t.danger, TwTheme.mix(t.danger, BLACK, 0.28f)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        ivorySh = LinearGradient(0f, 0f, 0f, 1f, intArrayOf(TwTheme.mix(t.cap, WHITE, 0.7f), t.cap, TwTheme.mix(t.cap, BLACK, 0.1f)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        shadowSh = RadialGradient(0f, 0f, 1f, intArrayOf(0x70000000, 0x45000000, 0x00000000), floatArrayOf(0f, 0.72f, 1f), Shader.TileMode.CLAMP)
        steelV = LinearGradient(-1f, 0f, 1f, 0f, intArrayOf(TwTheme.mix(ring, BLACK, 0.45f), TwTheme.mix(ring, WHITE, 0.7f), TwTheme.mix(ring, BLACK, 0.3f), TwTheme.mix(ring, BLACK, 0.55f)),
            floatArrayOf(0f, 0.35f, 0.7f, 1f), Shader.TileMode.CLAMP)
        steelH = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(TwTheme.mix(ring, BLACK, 0.5f), TwTheme.mix(ring, WHITE, 0.75f), TwTheme.mix(ring, BLACK, 0.25f), TwTheme.mix(ring, BLACK, 0.6f)),
            floatArrayOf(0f, 0.35f, 0.7f, 1f), Shader.TileMode.CLAMP)
    }

    fun setTypeface(t: Typeface?) { face = t ?: Typeface.create(Typeface.SERIF, Typeface.BOLD) }

    /** बटन की हालत: दबाव 0..1, shift (0 बंद, 1 एक बार, 2 caps lock) */
    interface Keys {
        fun press(i: Int): Float
        val shift: Int
        /** अंग्रेज़ी अक्षर हमेशा बड़े (टाइपराइटर जैसे) दिखें */
        val capsLabels: Boolean
    }

    // ---------------- पूरा कीबोर्ड ----------------

    fun draw(c: Canvas, g: TwGeometry, s: Keys, drawKeys: Boolean = true) {
        body(c, g)
        mechanismBack(c, g)
        if (drawKeys) {
            // पिछली पंक्ति पहले, ताकि आगे वाली पंक्ति के लीवर पीछे वाले बटनों के बीच से दिखें (तस्वीर जैसे)
            for (pass in 0..1) g.keys.forEachIndexed { i, k ->
                val p = s.press(i)
                if (pass == 0) lever(c, g, k, p) else key(c, g, k, p, s)
            }
        }
        mechanismFront(c, g)
    }

    fun body(c: Canvas, g: TwGeometry) {
        val t = theme
        val r = g.corner
        // नीचे की छाया (ढाँचा उठा हुआ दिखे)
        fill.shader = null
        fill.color = 0x30000000
        c.drawRoundRect(rf.set2(g.body.l, g.body.t + r * 0.12f, g.body.r, g.body.b), r, r, fill)
        fill.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
        fill.shader = LinearGradient(0f, 0f, 0f, g.h, intArrayOf(TwTheme.mix(t.body, WHITE, 0.25f), t.body, t.body2, TwTheme.mix(t.body2, BLACK, 0.12f)),
            floatArrayOf(0f, 0.3f, 0.85f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(rf.set2(g.body.l, g.body.t, g.body.r, g.body.b - r * 0.08f), r, r, fill)
        fill.shader = null
        // ऊपर का चमकदार किनारा
        stroke.shader = null
        stroke.strokeWidth = max(1f, g.dp * 0.8f)
        stroke.color = 0x99FFFFFF.toInt()
        c.drawRoundRect(rf.set2(g.body.l + stroke.strokeWidth, g.body.t + stroke.strokeWidth, g.body.r - stroke.strokeWidth, g.body.b - r * 0.08f - stroke.strokeWidth), r, r, stroke)
        // अंदर की ट्रे
        val tr = g.tray
        val tc = r * 0.55f
        fill.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
        fill.shader = LinearGradient(0f, tr.t, 0f, tr.b, intArrayOf(t.trayTop, TwTheme.mix(t.trayTop, t.trayBottom, 0.55f), t.trayBottom, TwTheme.mix(t.trayBottom, BLACK, 0.1f)),
            floatArrayOf(0f, 0.25f, 0.8f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(rf.set2(tr.l, tr.t, tr.r, tr.b), tc, tc, fill)
        fill.shader = null
        // ट्रे की भीतरी दीवार (गहराई)
        stroke.strokeWidth = max(1.5f, g.dp * 1.6f)
        stroke.color = 0x55000000
        c.drawRoundRect(rf.set2(tr.l, tr.t, tr.r, tr.b), tc, tc, stroke)
        stroke.strokeWidth = max(1f, g.dp * 0.7f)
        stroke.color = 0x66FFFFFF
        c.drawRoundRect(rf.set2(tr.l - g.dp, tr.t - g.dp, tr.r + g.dp, tr.b + g.dp), tc, tc, stroke)
        // पट्टी की प्लेट (उठी हुई, नीचे छाया)
        val st = g.strip
        val sr = st.h * 0.16f
        fill.color = 0x40000000
        c.drawRoundRect(rf.set2(st.l, st.t + st.h * 0.08f, st.r, st.b + st.h * 0.1f), sr, sr, fill)
        fill.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
        fill.shader = LinearGradient(0f, st.t, 0f, st.b, intArrayOf(TwTheme.mix(t.strip, WHITE, 0.5f), t.strip, TwTheme.mix(t.strip, BLACK, 0.08f)),
            floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(rf.set2(st.l, st.t, st.r, st.b), sr, sr, fill)
        fill.shader = null
        stroke.color = 0x22000000
        stroke.strokeWidth = max(1f, g.dp * 0.6f)
        c.drawRoundRect(rf.set2(st.l, st.t, st.r, st.b), sr, sr, stroke)
    }

    /** पीछे: स्टील की आड़ी छड़ (दोनों सिरों पर बोल्ट) और उस पर कंघी के ∩ हुक */
    fun mechanismBack(c: Canvas, g: TwGeometry) {
        val l = g.tray.l + g.corner * 0.5f
        val r = g.tray.r - g.corner * 0.5f
        // कंघी: हर आधे खाने पर एक ∩ हुक
        val hw = max(g.dp * 1.4f, g.pitch * 0.11f)
        val step = g.pitch * 0.5f
        val n = ((r - l - hw * 4) / step).toInt()
        val x0 = (l + r) / 2f - n * step / 2f
        stroke.shader = null
        stroke.strokeWidth = max(1.2f, hw * 0.55f)
        for (i in 0..n) {
            val x = x0 + i * step
            path.reset()
            path.moveTo(x - hw, g.rodY + g.rodH)
            path.lineTo(x - hw, g.combTop + hw)
            path.quadTo(x - hw, g.combTop, x, g.combTop)
            path.quadTo(x + hw, g.combTop, x + hw, g.combTop + hw)
            path.lineTo(x + hw, g.rodY + g.rodH)
            stroke.color = 0xAA000000.toInt()
            c.save(); c.translate(g.dp * 0.6f, g.dp * 0.8f); c.drawPath(path, stroke); c.restore()
            stroke.color = TwTheme.mix(theme.ring, WHITE, 0.35f)
            c.drawPath(path, stroke)
        }
        // छड़
        steelRod(c, l, r, g.rodY, g.rodH)
        bolt(c, l + g.rodH * 0.6f, g.rodY, g.rodH * 1.1f)
        bolt(c, r - g.rodH * 0.6f, g.rodY, g.rodH * 1.1f)
    }

    /** आगे: स्पेस / ↵ के नीचे की पिनें + स्प्रिंग, आड़ी छड़, सामने का उठा किनारा */
    fun mechanismFront(c: Canvas, g: TwGeometry) {
        val t = theme
        val railH = max(2f * g.dp, g.rodH * 0.9f)
        val l = g.tray.l + g.corner * 0.4f
        val r = g.tray.r - g.corner * 0.4f
        steelRod(c, l, r, g.railY, railH)
        // पिनें: लंबी गोलियों (स्पेस, ↵) के नीचे दो-दो
        g.keys.filter { it.key.kind == TwKind.SPACE || it.key.kind == TwKind.ENTER }.forEach { k ->
            val xs = if (k.key.kind == TwKind.SPACE) listOf(k.cap.l + k.cap.w * 0.12f, k.cap.r - k.cap.w * 0.12f) else listOf(k.cap.l + k.cap.w * 0.18f)
            xs.forEach { pin(c, g, it, k.cap.b, g.railY + railH, k.cap.h) }
        }
        // बटनों के नीचे की छोटी खड़ी पिनें (तस्वीर में नीचे की पंक्ति के नीचे)
        val last = g.rows.lastIndex
        g.keys.filter { it.row == last && it.key.kind != TwKind.SPACE && it.key.kind != TwKind.ENTER }.forEach { k ->
            stud(c, k.cap.cx, k.cap.b, g.railY, k.cap.h * 0.08f)
        }
        // सामने का किनारा
        val lip = g.lipTop
        fill.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
        fill.shader = LinearGradient(0f, lip, 0f, g.h, intArrayOf(TwTheme.mix(t.body, WHITE, 0.55f), t.body, t.body2),
            floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
        path.reset()
        val cr = g.corner
        path.moveTo(g.tray.l, lip)
        path.lineTo(g.tray.r, lip)
        path.lineTo(g.w, lip)
        path.lineTo(g.w, g.h - cr)
        path.quadTo(g.w, g.h - cr * 0.08f, g.w - cr, g.h - cr * 0.08f)
        path.lineTo(cr, g.h - cr * 0.08f)
        path.quadTo(0f, g.h - cr * 0.08f, 0f, g.h - cr)
        path.lineTo(0f, lip)
        path.close()
        c.drawPath(path, fill)
        fill.shader = null
        stroke.shader = null
        stroke.strokeWidth = max(1f, g.dp * 0.9f)
        stroke.color = 0x40000000
        c.drawLine(g.tray.l + cr * 0.3f, lip, g.tray.r - cr * 0.3f, lip, stroke)
        stroke.color = 0xAAFFFFFF.toInt()
        c.drawLine(g.tray.l + cr * 0.3f, lip + stroke.strokeWidth, g.tray.r - cr * 0.3f, lip + stroke.strokeWidth, stroke)
    }

    private fun steelRod(c: Canvas, l: Float, r: Float, y: Float, h: Float) {
        m.reset(); m.setScale(1f, h / 2f); m.postTranslate(0f, y)
        steelH.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
        fill.shader = steelH
        c.drawRoundRect(rf.set2(l, y - h / 2f, r, y + h / 2f), h / 2f, h / 2f, fill)
        fill.shader = null
    }

    private fun bolt(c: Canvas, x: Float, y: Float, rad: Float) {
        fill.shader = null
        fill.color = 0x66000000
        c.drawCircle(x + rad * 0.15f, y + rad * 0.2f, rad, fill)
        m.reset(); m.setScale(rad, rad); m.postTranslate(x, y)
        ringSh.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
        fill.shader = ringSh
        c.drawCircle(x, y, rad, fill)
        fill.shader = null
        stroke.shader = null
        stroke.strokeWidth = max(1f, rad * 0.22f)
        stroke.color = 0x88000000.toInt()
        c.drawLine(x - rad * 0.5f, y, x + rad * 0.5f, y, stroke)
    }

    /** स्पेस / ↵ के नीचे: खड़ी स्टील पिन, कुंडलीदार स्प्रिंग, छड़ पर पकड़ */
    private fun pin(c: Canvas, g: TwGeometry, x: Float, top: Float, bottom: Float, keyH: Float) {
        val w = max(g.dp * 2f, keyH * 0.1f)
        val h = bottom - top
        if (h <= 0) return
        m.reset(); m.setScale(w / 2f, 1f); m.postTranslate(x, 0f)
        steelV.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
        fill.shader = steelV
        c.drawRect(x - w / 2f, top, x + w / 2f, bottom, fill)
        // पकड़ (bracket)
        c.drawRoundRect(rf.set2(x - w * 1.6f, bottom - h * 0.32f, x + w * 1.6f, bottom), w * 0.5f, w * 0.5f, fill)
        fill.shader = null
        // स्प्रिंग
        stroke.shader = null
        stroke.strokeWidth = max(1f, w * 0.32f)
        stroke.color = TwTheme.mix(theme.ring, BLACK, 0.35f)
        val coils = 4
        val sTop = top + h * 0.12f
        val sBot = bottom - h * 0.36f
        val step = (sBot - sTop) / coils
        for (i in 0 until coils) {
            val y = sTop + i * step
            c.drawLine(x - w * 1.2f, y, x + w * 1.2f, y + step * 0.7f, stroke)
        }
        stroke.color = 0x55000000
        c.drawLine(x - w * 1.6f, bottom, x + w * 1.6f, bottom, stroke)
    }

    private fun stud(c: Canvas, x: Float, top: Float, bottom: Float, w: Float) {
        if (bottom <= top) return
        m.reset(); m.setScale(max(1f, w) / 2f, 1f); m.postTranslate(x, 0f)
        steelV.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
        fill.shader = steelV
        c.drawRect(x - w / 2f, top, x + w / 2f, bottom, fill)
        fill.shader = null
    }

    // ---------------- एक बटन ----------------

    /** दबने पर कितना नीचे (px) */
    fun travel(k: TwKeyGeo, p: Float): Float = p * min(k.cap.h, k.cap.w) * 0.16f

    /** टाइप-बार लीवर: बटन के बीच से ऊपर कंघी की छड़ तक. दबने पर नीचे का सिरा नीचे जाता है = लीवर थोड़ा झुकता है */
    fun lever(c: Canvas, g: TwGeometry, k: TwKeyGeo, p: Float) {
        val d = travel(k, p)
        val w = max(g.dp * 1.6f, k.cap.h * 0.13f)
        val xs = if (k.key.kind == TwKind.SPACE) listOf(k.cap.l + k.cap.w * 0.3f, k.cap.r - k.cap.w * 0.3f)
        else listOf(k.cap.cx)
        xs.forEach { x ->
            val bx = x + p * w * 0.6f
            val by = k.cap.cy + d
            val tx = x
            val ty = g.pivotY
            // छाया
            stroke.shader = null
            stroke.strokeWidth = w
            stroke.color = 0x66000000
            c.drawLine(bx + w * 0.35f, by + w * 0.2f, tx + w * 0.35f, ty + w * 0.2f, stroke)
            // स्टील
            m.reset(); m.setScale(w / 2f, 1f); m.postTranslate((bx + tx) / 2f, 0f)
            steelV.setLocalMatrix(m)
            stroke.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
            stroke.shader = steelV
            c.drawLine(bx, by, tx, ty, stroke)
            stroke.shader = null
            // बटन के नीचे की पकड़ (लीवर से जोड़)
            fill.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
            fill.shader = steelV
            c.drawRoundRect(rf.set2(bx - w * 0.9f, by - k.cap.h * 0.58f, bx + w * 0.9f, by - k.cap.h * 0.3f), w * 0.4f, w * 0.4f, fill)
            fill.shader = null
        }
    }

    fun key(c: Canvas, g: TwGeometry, k: TwKeyGeo, p: Float, s: Keys) {
        val d = travel(k, p)
        val cap = k.cap
        if (k.round) round(c, g, k, cap.cx, cap.cy + d, cap.h / 2f, p, s)
        else pill(c, g, k, cap.l, cap.t + d, cap.r, cap.b + d, p, s)
    }

    private fun round(c: Canvas, g: TwGeometry, k: TwKeyGeo, cx: Float, cy: Float, r: Float, p: Float, s: Keys) {
        val t = theme
        val lift = 1f - p
        // ज़मीन पर छाया (दबने पर छोटी + पास)
        m.reset(); m.setScale(r * (1.12f - 0.06f * p), r * (1.0f - 0.05f * p)); m.postTranslate(cx + r * 0.06f, cy + r * (0.1f + 0.2f * lift))
        shadowSh.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
        fill.shader = shadowSh
        c.drawCircle(cx + r * 0.06f, cy + r * (0.1f + 0.2f * lift), r * 1.2f, fill)
        fill.shader = null
        // मोटाई (नीचे का गहरा किनारा)
        fill.color = TwTheme.mix(t.ring, BLACK, 0.55f)
        c.drawCircle(cx, cy + r * 0.1f * (0.4f + 0.6f * lift), r, fill)
        // चाँदी की अँगूठी
        m.reset(); m.setScale(r, r); m.postTranslate(cx, cy)
        ringSh.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
        fill.shader = ringSh
        c.drawCircle(cx, cy, r, fill)
        fill.shader = null
        stroke.shader = null
        stroke.strokeWidth = max(0.8f, r * 0.03f)
        stroke.color = 0x66000000
        c.drawCircle(cx, cy, r - stroke.strokeWidth / 2f, stroke)
        // मोती चेहरा
        val fr = r * 0.82f
        fill.color = TwTheme.mix(t.ring, BLACK, 0.4f)
        c.drawCircle(cx, cy, fr + r * 0.025f, fill)
        m.reset(); m.setScale(fr, fr); m.postTranslate(cx, cy)
        faceSh.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
        fill.shader = faceSh
        c.drawCircle(cx, cy, fr, fill)
        fill.shader = null
        // ऊपर की भीतरी छाया (चेहरा थोड़ा धँसा) + नीचे चमक
        stroke.strokeWidth = r * 0.05f
        stroke.color = 0x28000000
        rf.set2(cx - fr + stroke.strokeWidth, cy - fr + stroke.strokeWidth, cx + fr - stroke.strokeWidth, cy + fr - stroke.strokeWidth)
        c.drawArc(rf, 200f, 140f, false, stroke)
        stroke.color = 0x80FFFFFF.toInt()
        c.drawArc(rf, 20f, 140f, false, stroke)
        // दबते समय हल्का अँधेरा
        if (p > 0.01f) { fill.color = ((p * 0x22).toInt() shl 24); c.drawCircle(cx, cy, fr, fill) }
        when (k.key.kind) {
            TwKind.EMOJI -> smiley(c, cx, cy, fr * 0.62f, t.ink)
            else -> label(c, displayLabel(k.key, s), cx, cy, fr, t.ink, "")   // तस्वीर में ऊपर छोटे अंक नहीं - लंबा दबाओ = अंक
        }
    }

    private fun pill(c: Canvas, g: TwGeometry, k: TwKeyGeo, l: Float, tp: Float, r: Float, b: Float, p: Float, s: Keys) {
        val t = theme
        val h = b - tp
        val rad = h / 2f
        val lift = 1f - p
        // छाया
        fill.shader = null
        fill.color = (((0x48 * (1f - 0.4f * p)).toInt()) shl 24)
        c.drawRoundRect(rf.set2(l + h * 0.04f, tp + h * (0.12f + 0.16f * lift), r + h * 0.06f, b + h * (0.12f + 0.16f * lift)), rad, rad, fill)
        // मोटाई
        fill.color = TwTheme.mix(t.ring, BLACK, 0.55f)
        c.drawRoundRect(rf.set2(l, tp + h * 0.08f * (0.4f + 0.6f * lift), r, b + h * 0.08f * (0.4f + 0.6f * lift)), rad, rad, fill)
        // धातु की पतली अँगूठी
        m.reset(); m.setScale(1f, h / 2f); m.postTranslate(0f, (tp + b) / 2f)
        ringSh.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
        fill.shader = ringSh
        c.drawRoundRect(rf.set2(l, tp, r, b), rad, rad, fill)
        fill.shader = null
        val inset = h * 0.1f
        val fl = l + inset; val ft = tp + inset; val fr = r - inset; val fb = b - inset
        val frad = (fb - ft) / 2f
        fill.color = TwTheme.mix(t.ring, BLACK, 0.4f)
        c.drawRoundRect(rf.set2(fl - h * 0.02f, ft - h * 0.02f, fr + h * 0.02f, fb + h * 0.02f), frad, frad, fill)
        val red = k.key.kind == TwKind.DELETE
        val sh = if (red) redSh else ivorySh
        m.reset(); m.setScale(1f, fb - ft); m.postTranslate(0f, ft)
        sh.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt() // shader से पहले पूरा अपारदर्शी (पिछली छाया का alpha न लगे)
        fill.shader = sh
        c.drawRoundRect(rf.set2(fl, ft, fr, fb), frad, frad, fill)
        fill.shader = null
        // ऊपर की चमक
        stroke.shader = null
        stroke.strokeWidth = max(1f, h * 0.04f)
        stroke.color = if (red) 0x55FFFFFF else 0x99FFFFFF.toInt()
        c.drawLine(fl + frad, ft + stroke.strokeWidth * 1.2f, fr - frad, ft + stroke.strokeWidth * 1.2f, stroke)
        stroke.color = 0x22000000
        c.drawLine(fl + frad, fb - stroke.strokeWidth, fr - frad, fb - stroke.strokeWidth, stroke)
        if (p > 0.01f) { fill.color = ((p * 0x22).toInt() shl 24); c.drawRoundRect(rf.set2(fl, ft, fr, fb), frad, frad, fill) }
        val cx = (fl + fr) / 2f
        val cy = (ft + fb) / 2f
        val ih = fb - ft
        when (k.key.kind) {
            TwKind.DELETE -> backspaceIcon(c, cx, cy, ih * 0.5f, WHITE)
            TwKind.SHIFT -> shiftIcon(c, cx, cy, ih * 0.52f, t.ink, s.shift)
            TwKind.ENTER -> enterIcon(c, cx, cy, ih * 0.5f, t.ink)
            TwKind.SPACE -> Unit
            else -> label(c, k.key.label, cx, cy, ih * 0.62f, t.ink, "")
        }
    }

    fun displayLabel(k: TwKey, s: Keys): String =
        if (k.letter && s.capsLabels && k.label.length == 1 && k.label[0] in 'a'..'z') k.label.uppercase() else k.label

    /** उभरा (deboss) serif अक्षर */
    private fun label(c: Canvas, l: String, cx: Float, cy: Float, r: Float, ink: Int, hint: String) {
        text.typeface = face
        text.shader = null
        val size = when {
            l.length <= 1 -> r * 1.18f
            l.length == 2 -> r * 0.95f
            else -> r * 0.78f
        }
        text.textSize = size
        val maxW = r * 1.75f
        val w = text.measureText(l)
        if (w > maxW) text.textSize = size * maxW / w
        val base = cy - (text.descent() + text.ascent()) / 2f
        text.color = 0x99FFFFFF.toInt()
        c.drawText(l, cx, base + max(1f, r * 0.04f), text)
        text.color = ink
        c.drawText(l, cx, base, text)
        if (hint.isNotEmpty()) {
            text.textSize = r * 0.36f
            text.color = (ink and 0x00FFFFFF) or 0x77000000
            c.drawText(hint, cx + r * 0.62f, cy - r * 0.42f, text)
        }
    }

    private fun smiley(c: Canvas, cx: Float, cy: Float, r: Float, ink: Int) {
        stroke.shader = null
        stroke.color = ink
        stroke.strokeWidth = r * 0.16f
        c.drawCircle(cx, cy, r, stroke)
        fill.shader = null
        fill.color = ink
        c.drawCircle(cx - r * 0.36f, cy - r * 0.22f, r * 0.13f, fill)
        c.drawCircle(cx + r * 0.36f, cy - r * 0.22f, r * 0.13f, fill)
        rf.set2(cx - r * 0.52f, cy - r * 0.45f, cx + r * 0.52f, cy + r * 0.55f)
        c.drawArc(rf, 25f, 130f, false, stroke)
    }

    private fun shiftIcon(c: Canvas, cx: Float, cy: Float, s: Float, ink: Int, state: Int) {
        path.reset()
        val hw = s * 0.62f
        path.moveTo(cx, cy - s * 0.62f)
        path.lineTo(cx + hw, cy + s * 0.02f)
        path.lineTo(cx + hw * 0.45f, cy + s * 0.02f)
        path.lineTo(cx + hw * 0.45f, cy + s * 0.48f)
        path.lineTo(cx - hw * 0.45f, cy + s * 0.48f)
        path.lineTo(cx - hw * 0.45f, cy + s * 0.02f)
        path.lineTo(cx - hw, cy + s * 0.02f)
        path.close()
        stroke.shader = null
        stroke.color = ink
        stroke.strokeWidth = s * 0.1f
        if (state > 0) { fill.shader = null; fill.color = ink; c.drawPath(path, fill) }
        c.drawPath(path, stroke)
        if (state == 2) c.drawLine(cx - hw * 0.5f, cy + s * 0.72f, cx + hw * 0.5f, cy + s * 0.72f, stroke)
    }

    private fun backspaceIcon(c: Canvas, cx: Float, cy: Float, s: Float, ink: Int) {
        path.reset()
        val w = s * 1.0f
        val hh = s * 0.6f
        path.moveTo(cx - w, cy)
        path.lineTo(cx - w * 0.45f, cy - hh)
        path.lineTo(cx + w, cy - hh)
        path.lineTo(cx + w, cy + hh)
        path.lineTo(cx - w * 0.45f, cy + hh)
        path.close()
        stroke.shader = null
        stroke.color = ink
        stroke.strokeWidth = s * 0.14f
        c.drawPath(path, stroke)
        val xc = cx + w * 0.22f
        val xr = hh * 0.45f
        c.drawLine(xc - xr, cy - xr, xc + xr, cy + xr, stroke)
        c.drawLine(xc - xr, cy + xr, xc + xr, cy - xr, stroke)
    }

    private fun enterIcon(c: Canvas, cx: Float, cy: Float, s: Float, ink: Int) {
        stroke.shader = null
        stroke.color = ink
        stroke.strokeWidth = s * 0.13f
        path.reset()
        path.moveTo(cx + s * 0.85f, cy - s * 0.6f)
        path.lineTo(cx + s * 0.85f, cy + s * 0.2f)
        path.lineTo(cx - s * 0.8f, cy + s * 0.2f)
        c.drawPath(path, stroke)
        path.reset()
        path.moveTo(cx - s * 0.35f, cy - s * 0.25f)
        path.lineTo(cx - s * 0.8f, cy + s * 0.2f)
        path.lineTo(cx - s * 0.35f, cy + s * 0.65f)
        c.drawPath(path, stroke)
    }

    // ---------------- पट्टी के आइकन ----------------

    fun keyboardIcon(c: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        stroke.shader = null
        stroke.color = color
        stroke.strokeWidth = s * 0.09f
        val w = s * 0.95f; val h = s * 0.62f
        c.drawRoundRect(rf.set2(cx - w, cy - h, cx + w, cy + h), s * 0.14f, s * 0.14f, stroke)
        fill.shader = null
        fill.color = color
        val dot = s * 0.1f
        for (row in 0..1) for (i in 0..4) {
            val x = cx - w * 0.68f + i * w * 0.34f
            val y = cy - h * 0.42f + row * h * 0.42f
            c.drawRect(x - dot, y - dot * 0.8f, x + dot, y + dot * 0.8f, fill)
        }
        c.drawRect(cx - w * 0.45f, cy + h * 0.38f, cx + w * 0.45f, cy + h * 0.38f + dot * 1.4f, fill)
    }

    /** हाथ से लिखी लहर (तस्वीर के बीच वाली). [phase]/[level] = सुनते समय हिलती */
    fun squiggle(c: Canvas, cx: Float, cy: Float, w: Float, h: Float, color: Int, phase: Float = 0f, level: Float = 0f) {
        stroke.shader = null
        stroke.color = color
        stroke.strokeWidth = max(1.2f, h * 0.075f)
        path.reset()
        val l = cx - w / 2f
        val steps = 64
        for (i in 0..steps) {
            val u = i / steps.toFloat()
            val x = l + u * w
            // "m n" जैसी घुमावदार लिखावट: शुरू में ऊँचे फंदे, आख़िर में लंबी पूँछ
            val env = when { u < 0.12f -> u / 0.12f; u > 0.72f -> max(0f, 1f - (u - 0.72f) / 0.28f) * 0.35f; else -> 1f }
            val wave = sin(u * 26f + phase) * (0.55f + level * 0.45f) + sin(u * 9f - phase * 0.6f) * 0.25f * level
            val tail = if (u > 0.72f) -(u - 0.72f) * 0.9f else 0f
            val y = cy + (wave * env * 0.42f + tail) * h * (1f + level * 0.4f) * 0.5f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        c.drawPath(path, stroke)
    }

    fun ghostIcon(c: Canvas, cx: Float, cy: Float, s: Float, color: Int, filled: Boolean) {
        path.reset()
        val w = s * 0.62f
        val top = cy - s * 0.78f
        val bot = cy + s * 0.72f
        path.moveTo(cx - w, bot)
        path.lineTo(cx - w, top + w)
        path.cubicTo(cx - w, top - w * 0.3f, cx + w, top - w * 0.3f, cx + w, top + w)
        path.lineTo(cx + w, bot)
        val n = 3
        val seg = 2 * w / n
        for (i in 0 until n) {
            val x1 = cx + w - seg * (i + 0.5f)
            val x2 = cx + w - seg * (i + 1)
            path.quadTo(x1, bot - seg * 0.75f, x2, bot)
        }
        path.close()
        stroke.shader = null
        stroke.color = color
        stroke.strokeWidth = s * 0.1f
        fill.shader = null
        if (filled) { fill.color = color; c.drawPath(path, fill) } else c.drawPath(path, stroke)
        fill.color = if (filled) WHITE else color
        c.drawOval(rf.set2(cx - w * 0.5f, cy - s * 0.28f, cx - w * 0.14f, cy + s * 0.05f), fill)
        c.drawOval(rf.set2(cx + w * 0.14f, cy - s * 0.28f, cx + w * 0.5f, cy + s * 0.05f), fill)
    }

    fun gearIcon(c: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        fill.shader = null
        fill.color = color
        path.reset()
        val teeth = 8
        val ro = s * 0.78f
        val ri = s * 0.6f
        for (i in 0 until teeth * 2) {
            val a0 = Math.PI * 2 * i / (teeth * 2)
            val a1 = Math.PI * 2 * (i + 1) / (teeth * 2)
            val rr = if (i % 2 == 0) ro else ri
            val x0 = cx + rr * cos(a0).toFloat(); val y0 = cy + rr * sin(a0).toFloat()
            val x1 = cx + rr * cos(a1).toFloat(); val y1 = cy + rr * sin(a1).toFloat()
            if (i == 0) path.moveTo(x0, y0) else path.lineTo(x0, y0)
            path.lineTo(x1, y1)
        }
        path.close()
        path.addCircle(cx, cy, s * 0.26f, Path.Direction.CCW)
        path.fillType = Path.FillType.EVEN_ODD
        c.drawPath(path, fill)
        path.fillType = Path.FillType.WINDING
    }

    /** "सब चुनो + मिटाओ": बिंदीदार चौखटा जिसमें ✕ */
    fun selectAllDeleteIcon(c: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        stroke.shader = null
        stroke.color = color
        stroke.strokeWidth = s * 0.1f
        val w = s * 0.8f; val h = s * 0.66f
        val dash = s * 0.22f
        var x = cx - w
        while (x < cx + w) { c.drawLine(x, cy - h, min(x + dash, cx + w), cy - h, stroke); c.drawLine(x, cy + h, min(x + dash, cx + w), cy + h, stroke); x += dash * 1.8f }
        var y = cy - h
        while (y < cy + h) { c.drawLine(cx - w, y, cx - w, min(y + dash, cy + h), stroke); c.drawLine(cx + w, y, cx + w, min(y + dash, cy + h), stroke); y += dash * 1.8f }
        val xr = s * 0.3f
        c.drawLine(cx - xr, cy - xr, cx + xr, cy + xr, stroke)
        c.drawLine(cx - xr, cy + xr, cx + xr, cy - xr, stroke)
    }

    fun caret(c: Canvas, x: Float, cy: Float, s: Float, color: Int) {
        fill.shader = null
        fill.color = color
        path.reset()
        path.moveTo(x - s, cy - s * 0.5f)
        path.lineTo(x + s, cy - s * 0.5f)
        path.lineTo(x, cy + s * 0.6f)
        path.close()
        c.drawPath(path, fill)
    }

    companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val BLACK = 0xFF000000.toInt()

        private fun RectF.set2(l: Float, t: Float, r: Float, b: Float): RectF { set(l, t, r, b); return this }
    }
}
