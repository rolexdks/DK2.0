package com.dk.assistant.typewriter

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LightingColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.abs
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
        // क्रोम: ऊपर सफ़ेद चमक -> धूसर -> बीच में गहरी पट्टी (क्षितिज का प्रतिबिंब) -> नीचे फिर चमक
        ringSh = LinearGradient(0f, -1f, 0f, 1f,
            intArrayOf(TwTheme.mix(ring, WHITE, 0.9f), TwTheme.mix(ring, WHITE, 0.45f), TwTheme.mix(ring, BLACK, 0.15f), TwTheme.mix(ring, BLACK, 0.55f),
                TwTheme.mix(ring, BLACK, 0.2f), TwTheme.mix(ring, WHITE, 0.55f), TwTheme.mix(ring, WHITE, 0.8f)),
            floatArrayOf(0f, 0.2f, 0.42f, 0.55f, 0.7f, 0.88f, 1f), Shader.TileMode.CLAMP)
        faceSh = RadialGradient(-0.2f, -0.3f, 1.3f,
            intArrayOf(TwTheme.mix(t.cap, WHITE, 0.75f), TwTheme.mix(t.cap, WHITE, 0.2f), t.cap, TwTheme.mix(t.cap, BLACK, 0.16f)),
            floatArrayOf(0f, 0.3f, 0.62f, 1f), Shader.TileMode.CLAMP)
        redSh = LinearGradient(0f, 0f, 0f, 1f, intArrayOf(TwTheme.mix(t.danger, WHITE, 0.3f), t.danger, TwTheme.mix(t.danger, BLACK, 0.35f),
            TwTheme.mix(t.danger, BLACK, 0.1f)), floatArrayOf(0f, 0.45f, 0.85f, 1f), Shader.TileMode.CLAMP)
        ivorySh = LinearGradient(0f, 0f, 0f, 1f, intArrayOf(TwTheme.mix(t.cap, WHITE, 0.75f), t.cap, TwTheme.mix(t.cap, BLACK, 0.12f)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        shadowSh = RadialGradient(0f, 0f, 1f, intArrayOf(0xA0000000.toInt(), 0x60000000, 0x00000000), floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP)
        steelV = LinearGradient(-1f, 0f, 1f, 0f, intArrayOf(TwTheme.mix(ring, BLACK, 0.55f), TwTheme.mix(ring, WHITE, 0.85f), TwTheme.mix(ring, WHITE, 0.2f),
            TwTheme.mix(ring, BLACK, 0.35f), TwTheme.mix(ring, BLACK, 0.65f)), floatArrayOf(0f, 0.3f, 0.5f, 0.75f, 1f), Shader.TileMode.CLAMP)
        steelH = LinearGradient(0f, -1f, 0f, 1f, intArrayOf(TwTheme.mix(ring, BLACK, 0.55f), TwTheme.mix(ring, WHITE, 0.85f), TwTheme.mix(ring, WHITE, 0.15f),
            TwTheme.mix(ring, BLACK, 0.35f), TwTheme.mix(ring, BLACK, 0.65f)), floatArrayOf(0f, 0.3f, 0.5f, 0.75f, 1f), Shader.TileMode.CLAMP)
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
        val sk = skin
        if (sk != null && g.photo) {
            photo(c, g, s, drawKeys, sk)
            return
        }
        
        // Photo 1 Final Design Layout & Styling
        // 1. Behind keys: Deep black background + beige bottom plate
        plate(c, g)

        // 2. Typebars (Wires): Clean thin silver wires from top rail to top edge of keys, behind keys
        if (drawKeys) {
            g.keys.forEachIndexed { i, k ->
                if (k.key.kind != TwKind.SPACE) {
                    stem(c, g, k, s.press(i))
                }
            }
        }

        // 3. Top Silver Rail with Bolts at both ends
        val railL = g.body.l + g.body.w * 0.03f
        val railR = g.body.r - g.body.w * 0.03f
        val railThickness = g.body.h * 0.024f
        val railYPos = g.rodY
        steelRod(c, railL, railR, railYPos, railThickness)
        bolt(c, g.body.l + g.body.w * 0.05f, railYPos, g.body.h * 0.018f)
        bolt(c, g.body.r - g.body.w * 0.05f, railYPos, g.body.h * 0.018f)

        // 4. Keys (Round Ivory, Oval Shift/Space/123/Enter, Glossy Red Backspace)
        if (drawKeys) {
            g.keys.forEachIndexed { i, k ->
                val p = s.press(i)
                photoKeyNew(c, g, k, p > 0.01f, s)
            }
        }

        // 5. Decorative Rollers under Space key (no heavy rods or springs)
        g.keys.firstOrNull { it.key.kind == TwKind.SPACE }?.let { sp ->
            val rx1 = sp.cap.cx - sp.cap.w * 0.3f
            val rx2 = sp.cap.cx + sp.cap.w * 0.3f
            val ry = sp.cap.cy + sp.cap.h / 2f
            val rail = g.body.b - g.corner * 0.5f
            roller(c, g, rx1, ry, rail, sp.cap.h)
            roller(c, g, rx2, ry, rail, sp.cap.h)
        }

        // 6. Outer Cream / Ivory Casing with smooth rounded corners
        body(c, g)
    }

    private fun plate(c: Canvas, geo: TwGeometry) {
        val r = geo.body
        val cr = r.h * 0.06f

        // 1. deep black top area for typebars (wires)
        rf.set(r.l + 4f, r.t + 4f, r.r - 4f, r.b - 4f)
        fill.shader = lin(r.l, r.t, r.l, r.b, 0xFF08080A.toInt(), 0xFF121215.toInt())
        c.drawRoundRect(rf, cr, cr, fill)

        // 2. light beige-cream plate behind bottom two key rows (Shift and Space rows)
        val beigeTop = r.t + r.h * 0.50f
        rf.set(r.l + 6f, beigeTop, r.r - 6f, r.b - 6f)
        fill.shader = lin(r.l, beigeTop, r.l, r.b, 0xFFD8D0BE.toInt(), 0xFFC7BDAB.toInt())
        c.drawRoundRect(rf, cr * 0.5f, cr * 0.5f, fill)

        // beige plate top subtle border
        stroke.shader = lin(r.l, beigeTop, r.r, beigeTop, 0x40FFFFFF, 0x20000000)
        stroke.strokeWidth = 2f
        c.drawLine(r.l + 8f, beigeTop, r.r - 8f, beigeTop, stroke)
    }

    private fun photoKeyNew(c: Canvas, geo: TwGeometry, k: TwKeyGeo, pressed: Boolean, s: Keys) {
        val dy = if (pressed) travel(k, 1f) else 0f
        val cx = k.cap.cx
        val cy = k.cap.cy + dy
        val rx = (k.cap.r - k.cap.l) / 2f
        val ry = (k.cap.b - k.cap.t) / 2f

        val isRound = k.key.kind == TwKind.LETTER || k.key.kind == TwKind.EMOJI || k.key.kind == TwKind.SYMBOLS || k.key.kind == TwKind.MORE
        val isDanger = k.key.kind == TwKind.DELETE

        if (isRound) {
            val r = kotlin.math.min(rx, ry)
            // shadow under key (decreases when pressed)
            fill.shader = null
            fill.color = if (pressed) 0x25000000 else 0x50000000
            val shadowOff = if (pressed) r * 0.04f else r * 0.12f
            c.drawCircle(cx, cy + shadowOff, r * 0.98f, fill)

            // thick silver outer ring
            stroke.shader = lin(cx - r, cy - r, cx + r, cy + r, 0xFFFFFFFF.toInt(), 0xFF7A7A80.toInt())
            stroke.strokeWidth = r * 0.22f
            c.drawCircle(cx, cy, r, stroke)

            // inner silver bezel edge
            stroke.shader = lin(cx - r, cy - r, cx + r, cy + r, 0xFF555555.toInt(), 0xFFD0D0D0.toInt())
            stroke.strokeWidth = r * 0.05f
            c.drawCircle(cx, cy, r * 0.88f, stroke)

            // 3D ivory cap face
            fill.shader = lin(cx - r, cy - r, cx + r, cy + r, 0xFFFFFFFF.toInt(), 0xFFEAE3D2.toInt())
            c.drawCircle(cx, cy, r * 0.84f, fill)

            // glossy top highlight
            rf.set(cx - r * 0.7f, cy - r * 0.78f, cx + r * 0.7f, cy - r * 0.15f)
            fill.shader = lin(cx, cy - r * 0.78f, cx, cy - r * 0.15f, 0x90FFFFFF.toInt(), 0x00FFFFFF)
            c.drawOval(rf, fill)

            // label or icon
            if (k.key.kind == TwKind.EMOJI) {
                smiley(c, cx, cy, r * 0.52f, 0xFF1B1B1B.toInt())
            } else {
                label(c, displayLabel(k.key, s), cx, cy, r, 0xFF1B1B1B.toInt(), k.key.hint)
            }
        } else {
            // oval key (Shift, 123, Space, Enter, Backspace)
            rf.set(cx - rx, cy - ry, cx + rx, cy + ry)
            val cr = ry

            // shadow under key
            fill.shader = null
            fill.color = if (pressed) 0x25000000 else 0x50000000
            val shadowOff = if (pressed) ry * 0.04f else ry * 0.12f
            rf.offset(0f, shadowOff)
            c.drawRoundRect(rf, cr, cr, fill)
            rf.offset(0f, -shadowOff)

            // thick silver outer ring
            stroke.shader = lin(cx - rx, cy - ry, cx + rx, cy + ry, 0xFFFFFFFF.toInt(), 0xFF7A7A80.toInt())
            stroke.strokeWidth = ry * 0.22f
            c.drawRoundRect(rf, cr, cr, stroke)

            // key cap face
            if (isDanger) {
                fill.shader = lin(cx - rx, cy - ry, cx + rx, cy + ry, 0xFFFF2A2A.toInt(), 0xFFB30000.toInt())
            } else {
                fill.shader = lin(cx - rx, cy - ry, cx + rx, cy + ry, 0xFFFFFFFF.toInt(), 0xFFEAE3D2.toInt())
            }
            rf.inset(ry * 0.08f, ry * 0.08f)
            c.drawRoundRect(rf, cr * 0.88f, cr * 0.88f, fill)

            // glossy top highlight
            rf.set(cx - rx * 0.85f, cy - ry * 0.85f, cx + rx * 0.85f, cy - ry * 0.1f)
            fill.shader = lin(cx, cy - ry * 0.85f, cx, cy - ry * 0.1f, 0x80FFFFFF.toInt(), 0x00FFFFFF)
            c.drawRoundRect(rf, cr * 0.5f, cr * 0.5f, fill)

            // label / icon
            val ink = if (isDanger) WHITE else 0xFF1B1B1B.toInt()
            when (k.key.kind) {
                TwKind.DELETE -> backspaceIcon(c, cx, cy, ry * 0.65f, WHITE)
                TwKind.SHIFT -> shiftIcon(c, cx, cy, ry * 0.70f, ink, s.shift)
                TwKind.ENTER -> enterIcon(c, cx, cy, ry * 0.65f, ink)
                TwKind.SPACE -> Unit
                else -> label(c, displayLabel(k.key, s), cx, cy, ry, ink, k.key.hint)
            }
        }
    }

    /**
     * 9 दिसंबर 2026 (मालिक: "ब्रश्ड स्टील, सपाट नहीं"): ब्रश की हुई धातु की धारियाँ - छोटा (128px) टुकड़ा कोड में बनता है
     * (कोई बड़ी PNG फ़ाइल नहीं) और BitmapShader से दोहराया जाता है. आड़ी लंबी धारियाँ = असली brushed metal.
     */
    private val brushed: Shader by lazy {
        val n = BRUSH_PX
        val px = IntArray(n * n)
        val rnd = java.util.Random(BRUSH_SEED)
        for (y in 0 until n) {
            var v = rnd.nextGaussian() * 0.5
            val row = rnd.nextGaussian() * 0.6
            for (x in 0 until n) {
                v = v * 0.92 + rnd.nextGaussian() * 0.25
                val a = ((row + v) * 26).toInt().coerceIn(-60, 60)
                px[y * n + x] = if (a >= 0) (a shl 24) or 0xFFFFFF else ((-a) shl 24)
            }
        }
        BitmapShader(Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    /** [r] के ऊपर ब्रश धारियाँ (धातु पर हल्की, [alpha] 0..255) */
    private fun brush(c: Canvas, r: RectF, rad: Float, alpha: Int, scaleX: Float = 3f) {
        m.reset(); m.setScale(scaleX, 1f)
        brushed.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = brushed
        fill.alpha = alpha
        c.drawRoundRect(r, rad, rad, fill)
        fill.shader = null
        fill.alpha = 255
    }

    private fun lin(y0: Float, y1: Float, colors: IntArray, stops: FloatArray): Shader =
        LinearGradient(0f, y0, 0f, y1, colors, stops, Shader.TileMode.CLAMP)

    private fun lin(x0: Float, y0: Float, x1: Float, y1: Float, c0: Int, c1: Int): Shader =
        LinearGradient(x0, y0, x1, y1, c0, c1, Shader.TileMode.CLAMP)

    private fun lin(x0: Float, y0: Float, x1: Float, y1: Float, colors: IntArray, stops: FloatArray): Shader =
        LinearGradient(x0, y0, x1, y1, colors, stops, Shader.TileMode.CLAMP)

    private fun linX(x0: Float, x1: Float, colors: IntArray, stops: FloatArray): Shader =
        LinearGradient(x0, 0f, x1, 0f, colors, stops, Shader.TileMode.CLAMP)

    fun body(c: Canvas, g: TwGeometry) {
        val t = theme
        val r = g.corner
        val bb = g.body.b - r * 0.08f
        // काली (AMOLED) ज़मीन पर भी किनारा दिखे: बाहर पतली धूसर रेखा + नीचे गहरी छाया
        fill.shader = null
        fill.color = 0x38000000
        c.drawRoundRect(rf.set2(g.body.l, g.body.t + r * 0.12f, g.body.r, g.body.b), r, r, fill)
        // मोटा क्रीम-चाँदी ढाँचा: ऊपर चमक, बीच क्रीम, नीचे गहरा (गोल धातु)
        fill.color = 0xFF000000.toInt()
        fill.shader = lin(0f, g.h, intArrayOf(TwTheme.mix(t.body, WHITE, 0.55f), TwTheme.mix(t.body, WHITE, 0.15f), t.body, t.body2,
            TwTheme.mix(t.body2, BLACK, 0.18f)), floatArrayOf(0f, 0.06f, 0.35f, 0.82f, 1f))
        c.drawRoundRect(rf.set2(g.body.l, g.body.t, g.body.r, bb), r, r, fill)
        fill.shader = null
        brush(c, rf.set2(g.body.l, g.body.t, g.body.r, bb), r, 0x30)
        // दाएँ-बाएँ गोलाई (बेवल): किनारों पर हल्का अँधेरा, अंदर चमक
        val bw = r * 0.9f
        fill.color = 0xFF000000.toInt()
        fill.shader = linX(g.body.l, g.body.l + bw, intArrayOf(0x40000000, 0x30FFFFFF, 0x00FFFFFF), floatArrayOf(0f, 0.35f, 1f))
        c.drawRoundRect(rf.set2(g.body.l, g.body.t, g.body.l + bw, bb), r, r, fill)
        fill.shader = linX(g.body.r - bw, g.body.r, intArrayOf(0x00FFFFFF, 0x18FFFFFF, 0x48000000), floatArrayOf(0f, 0.65f, 1f))
        c.drawRoundRect(rf.set2(g.body.r - bw, g.body.t, g.body.r, bb), r, r, fill)
        fill.shader = null
        // ऊपर की चमकदार धार (specular) + बाहर की पतली रेखा
        stroke.shader = null
        stroke.strokeWidth = max(1f, g.dp * 1.1f)
        stroke.color = 0xCCFFFFFF.toInt()
        val sw = stroke.strokeWidth
        c.drawRoundRect(rf.set2(g.body.l + sw, g.body.t + sw, g.body.r - sw, bb - sw), r, r, stroke)
        stroke.strokeWidth = max(1f, g.dp * 0.6f)
        stroke.color = 0x66000000
        c.drawRoundRect(rf.set2(g.body.l + 0.5f, g.body.t + 0.5f, g.body.r - 0.5f, bb - 0.5f), r, r, stroke)

        // अंदर की ट्रे: पहले चारों ओर ढलान (ऊपर की दीवार छाया में, नीचे की दीवार पर रोशनी)
        val tr = g.tray
        val tc = r * 0.55f
        val wall = max(2f * g.dp, r * 0.22f)
        fill.color = 0xFF000000.toInt()
        fill.shader = lin(tr.t - wall, tr.b + wall, intArrayOf(TwTheme.mix(t.body2, BLACK, 0.45f), TwTheme.mix(t.body2, BLACK, 0.2f),
            TwTheme.mix(t.body, WHITE, 0.4f)), floatArrayOf(0f, 0.5f, 1f))
        c.drawRoundRect(rf.set2(tr.l - wall, tr.t - wall, tr.r + wall, tr.b + wall), tc + wall, tc + wall, fill)
        // ट्रे की ज़मीन: बटनों के पीछे गहरा काला (अंदर का पुर्ज़ा दिखे), नीचे की ओर स्टील
        fill.shader = lin(tr.t, tr.b, intArrayOf(t.trayTop, t.trayTop, TwTheme.mix(t.trayTop, t.trayBottom, 0.35f),
            TwTheme.mix(t.trayTop, t.trayBottom, 0.85f), t.trayBottom, TwTheme.mix(t.trayBottom, BLACK, 0.15f)),
            floatArrayOf(0f, 0.38f, 0.58f, 0.78f, 0.93f, 1f))
        c.drawRoundRect(rf.set2(tr.l, tr.t, tr.r, tr.b), tc, tc, fill)
        fill.shader = null
        // नीचे वाले स्टील फ़र्श पर ब्रश धारियाँ
        c.save()
        c.clipRect(tr.l, tr.t + tr.h * 0.5f, tr.r, tr.b)
        brush(c, rf.set2(tr.l, tr.t, tr.r, tr.b), tc, 0x40)
        c.restore()
        // भीतरी छाया: ऊपर गहरी पट्टी, दोनों ओर पतली
        fill.color = 0xFF000000.toInt()
        fill.shader = lin(tr.t, tr.t + tr.h * 0.12f, intArrayOf(0xCC000000.toInt(), 0x00000000), floatArrayOf(0f, 1f))
        c.drawRoundRect(rf.set2(tr.l, tr.t, tr.r, tr.t + tr.h * 0.12f), tc, tc, fill)
        val sideSh = tr.w * 0.025f
        fill.shader = linX(tr.l, tr.l + sideSh, intArrayOf(0x99000000.toInt(), 0x00000000), floatArrayOf(0f, 1f))
        c.drawRect(tr.l, tr.t + tc, tr.l + sideSh, tr.b - tc, fill)
        fill.shader = linX(tr.r - sideSh, tr.r, intArrayOf(0x00000000, 0x99000000.toInt()), floatArrayOf(0f, 1f))
        c.drawRect(tr.r - sideSh, tr.t + tc, tr.r, tr.b - tc, fill)
        fill.shader = null
        stroke.strokeWidth = max(1f, g.dp * 1.2f)
        stroke.color = 0x99000000.toInt()
        c.drawRoundRect(rf.set2(tr.l, tr.t, tr.r, tr.b), tc, tc, stroke)

        stripPlate(c, g)
    }

    /** पट्टी की प्लेट (उठी हुई, नीचे छाया, ऊपर चमक) */
    private fun stripPlate(c: Canvas, g: TwGeometry) {
        val t = theme
        val st = g.strip
        val sr = st.h * 0.16f
        fill.color = 0x55000000
        c.drawRoundRect(rf.set2(st.l, st.t + st.h * 0.1f, st.r, st.b + st.h * 0.14f), sr, sr, fill)
        fill.color = 0xFF000000.toInt()
        fill.shader = lin(st.t, st.b, intArrayOf(TwTheme.mix(t.strip, WHITE, 0.6f), t.strip, TwTheme.mix(t.strip, BLACK, 0.1f)),
            floatArrayOf(0f, 0.35f, 1f))
        c.drawRoundRect(rf.set2(st.l, st.t, st.r, st.b), sr, sr, fill)
        fill.shader = null
        brush(c, rf.set2(st.l, st.t, st.r, st.b), sr, 0x22)
        stroke.color = 0x33000000
        stroke.strokeWidth = max(1f, g.dp * 0.6f)
        c.drawRoundRect(rf.set2(st.l, st.t, st.r, st.b), sr, sr, stroke)
        stroke.color = 0xDDFFFFFF.toInt()
        c.drawLine(st.l + sr, st.t + stroke.strokeWidth, st.r - sr, st.t + stroke.strokeWidth, stroke)
    }

    // ---------------- 10 दिसंबर 2026: असली फ़ोटो-skin (chrome render जैसा) ----------------

    /** render से बनी तस्वीरें; null = पुराना vector रूप */
    var skin: TwSkin? = null
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val src = Rect()

    private fun photo(c: Canvas, g: TwGeometry, s: Keys, drawKeys: Boolean, sk: TwSkin) {
        plate(c, g, sk)
        stripPlate(c, g)
        if (!drawKeys) return
        g.keys.forEachIndexed { i, k -> stem(c, g, k, s.press(i)) }
        g.keys.forEachIndexed { i, k -> photoKey(c, g, k, s.press(i), s, sk) }
    }

    /** प्लेट तीन आड़े हिस्सों में: ऊपर (पंखा + छड़) -> बटनों से ऊपर, बीच का खाली स्टील -> बटनों के पीछे, नीचे (स्प्रिंग) -> नीचे */
    private fun plate(c: Canvas, g: TwGeometry, sk: TwSkin) {
        val b = sk.plate
        val ph = b.height.toFloat()
        val a = (ph * TwSkin.PLATE_TOP).toInt()
        val z = (ph * TwSkin.PLATE_BOTTOM).toInt()
        fill.shader = null
        fill.color = 0x40000000
        c.drawRoundRect(rf.set2(0f, g.corner * 0.15f, g.w, g.h), g.corner, g.corner, fill)
        bmpPaint.colorFilter = null
        src.set(0, 0, b.width, a)
        c.drawBitmap(b, src, rf.set2(0f, 0f, g.w, g.keysTop), bmpPaint)
        src.set(0, a, b.width, z)
        c.drawBitmap(b, src, rf.set2(0f, g.keysTop, g.w, g.keysBottom), bmpPaint)
        src.set(0, z, b.width, b.height)
        c.drawBitmap(b, src, rf.set2(0f, g.keysBottom, g.w, g.h), bmpPaint)
    }

    /** प्लेट पर छड़ का y (हुक इसी से लटकते हैं) */
    fun photoRailY(g: TwGeometry): Float = g.keysTop * TwSkin.PLATE_RAIL / TwSkin.PLATE_TOP

    /** हर बटन से ऊपर हुक तक पतली स्टील की टाँग (render जैसी) - बटन इसे ढक लेते हैं */
    private fun stem(c: Canvas, g: TwGeometry, k: TwKeyGeo, p: Float) {
        val d = travel(k, p)
        val w = max(g.dp * 1.1f, k.cap.h * 0.07f)
        val top = g.keysTop - g.rowPitch * 0.08f
        val xs = if (k.round) listOf(k.cap.cx) else listOf(k.cap.l + k.cap.h * 0.5f, k.cap.r - k.cap.h * 0.5f)
        xs.forEach { x ->
            stroke.shader = null
            stroke.strokeWidth = w * 1.4f
            stroke.color = 0x66000000
            c.drawLine(x + w * 0.6f, k.cap.cy + d, x + w * 0.6f, top, stroke)
            m.reset(); m.setScale(w / 2f, 1f); m.postTranslate(x, 0f)
            steelV.setLocalMatrix(m)
            stroke.strokeWidth = w
            stroke.color = 0xFF000000.toInt()
            stroke.shader = steelV
            c.drawLine(x, k.cap.cy + d, x, top, stroke)
            stroke.shader = null
        }
    }

    private fun photoKey(c: Canvas, g: TwGeometry, k: TwKeyGeo, p: Float, s: Keys, sk: TwSkin) {
        val t = theme
        val d = travel(k, p)
        val cap = k.cap
        val l = cap.l
        val tp = cap.t + d
        val r = cap.r
        val b = cap.b + d
        val h = b - tp
        val lift = 1f - p
        // नीचे की नरम छाया (दबने पर छोटी)
        val shY = (tp + b) / 2f + h * (0.06f + 0.14f * lift)
        val rx = (r - l) / 2f * (1.08f - 0.06f * p)
        val ry = h / 2f * (1.04f - 0.06f * p)
        m.reset(); m.setScale(rx, ry); m.postTranslate((l + r) / 2f + h * 0.04f * lift, shY)
        shadowSh.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = shadowSh
        if (k.round) c.drawCircle((l + r) / 2f + h * 0.04f * lift, shY, rx * 1.15f, fill)
        else c.drawRoundRect(rf.set2(l - h * 0.08f, shY - ry * 1.1f, r + h * 0.12f, shY + ry * 1.1f), ry, ry, fill)
        fill.shader = null
        val f = 1f - 0.16f * p
        bmpPaint.colorFilter = if (p > 0.01f) LightingColorFilter(TwTheme.mix(WHITE, BLACK, 1f - f), 0) else null
        val red = k.key.kind == TwKind.DELETE
        if (k.round) {
            src.set(0, 0, sk.round.width, sk.round.height)
            c.drawBitmap(sk.round, src, rf.set2(l, tp, r, b), bmpPaint)
        } else slice3(c, if (red) sk.red else sk.pill, l, tp, r, b)
        bmpPaint.colorFilter = null
        val cx = (l + r) / 2f
        val cy = (tp + b) / 2f
        if (k.round) {
            val fr = h / 2f * 0.8f
            when (k.key.kind) {
                TwKind.EMOJI -> smiley(c, cx, cy, fr * 0.62f, t.ink)
                else -> label(c, displayLabel(k.key, s), cx, cy, fr, t.ink, "")
            }
            return
        }
        val ih = h * 0.76f
        when (k.key.kind) {
            TwKind.DELETE -> backspaceIcon(c, cx, cy, ih * 0.5f, WHITE)
            TwKind.SHIFT -> shiftIcon(c, cx, cy, ih * 0.52f, t.ink, s.shift)
            TwKind.ENTER -> enterIcon(c, cx, cy, ih * 0.5f, t.ink)
            TwKind.SPACE -> Unit
            else -> label(c, k.key.label, cx, cy, ih * 0.62f, t.ink, "")
        }
    }

    /** गोली की तस्वीर: दोनों गोल सिरे वैसे ही, सिर्फ़ बीच का हिस्सा खिंचता है (कभी अंडाकार नहीं) */
    private fun slice3(c: Canvas, b: Bitmap, l: Float, tp: Float, r: Float, bt: Float) {
        val h = bt - tp
        val sh = b.height
        val capS = min((sh * 0.62f).toInt(), b.width / 2)
        val capD = min(h * 0.62f, (r - l) / 2f)
        src.set(0, 0, capS, sh)
        c.drawBitmap(b, src, rf.set2(l, tp, l + capD, bt), bmpPaint)
        // बीच: सिरे के ठीक पास की पतली पट्टी खिंचती है (तस्वीर बाएँ-दाएँ एक जैसी) -> जोड़ पर कोई रेखा नहीं
        if (r - l > capD * 2f) {
            src.set(capS, 0, capS + 2, sh)
            c.drawBitmap(b, src, rf.set2(l + capD - 0.5f, tp, r - capD + 0.5f, bt), bmpPaint)
        }
        src.set(b.width - capS, 0, b.width, sh)
        c.drawBitmap(b, src, rf.set2(r - capD, tp, r, bt), bmpPaint)
    }

    /** टाइपबार की x जगहें (हर आधे खाने पर एक) */
    private fun barXs(g: TwGeometry): FloatArray {
        val l = g.tray.l + g.corner * 0.6f
        val r = g.tray.r - g.corner * 0.6f
        val step = g.pitch * 0.5f
        val n = max(1, ((r - l) / step).toInt())
        val x0 = (l + r) / 2f - (n - 1) * step / 2f
        return FloatArray(n) { x0 + it * step }
    }

    /**
     * पीछे: स्लॉट वाली स्टील प्लेट, उस पर ऊँचे घुमावदार ∩ टाइपबार (बटनों के पीछे नीचे उतरते), बीच से एक लंबी
     * चमकदार छड़ जिस पर सारी भुजाएँ जुड़ी. [s] मिला = दबे बटन वाला टाइपबार थोड़ा ऊपर उठता है.
     */
    fun mechanismBack(c: Canvas, g: TwGeometry, s: Keys? = null) {
        val l = g.tray.l + g.corner * 0.5f
        val r = g.tray.r - g.corner * 0.5f
        val xs = barXs(g)
        // हर टाइपबार का उठना (दबे बटन से सबसे पास वाला)
        val lift = FloatArray(xs.size)
        if (s != null) g.keys.forEachIndexed { i, k ->
            val p = s.press(i)
            if (p > 0.01f && k.round) {
                var bi = 0
                for (j in xs.indices) if (abs(xs[j] - k.cap.cx) < abs(xs[bi] - k.cap.cx)) bi = j
                lift[bi] = max(lift[bi], p)
            }
        }
        val keysTop = g.rowCenters.firstOrNull()?.let { it - g.rowPitch / 2f } ?: (g.rodY + g.rodH * 4)
        // उठा टाइपबार पट्टी के पीछे जाए (ऊपर न चढ़े)
        c.save()
        c.clipRect(0f, g.strip.b, g.w, g.h)
        // स्लॉट प्लेट (छड़ के पीछे हल्की धातु की पट्टी)
        val pt = g.combTop + (g.rodY - g.combTop) * 0.55f
        val pb = g.rodY + (keysTop - g.rodY) * 0.65f
        fill.color = 0xFF000000.toInt()
        fill.shader = lin(pt, pb, intArrayOf(TwTheme.mix(theme.ring, BLACK, 0.35f), TwTheme.mix(theme.ring, WHITE, 0.15f),
            TwTheme.mix(theme.ring, BLACK, 0.5f)), floatArrayOf(0f, 0.3f, 1f))
        c.drawRect(l, pt, r, pb, fill)
        fill.shader = null
        brush(c, rf.set2(l, pt, r, pb), 0f, 0x40)
        val hw = max(g.dp * 1.4f, g.pitch * 0.11f)
        fill.color = 0xE0000000.toInt()
        xs.forEach { x -> c.drawRoundRect(rf.set2(x - hw * 0.45f, pt + (pb - pt) * 0.18f, x + hw * 0.45f, pb), hw * 0.3f, hw * 0.3f, fill) }

        // ऊँचे घुमावदार टाइपबार: पीछे की ओर (छड़ तक) ∩ घूमकर आगे बटनों के पीछे नीचे
        val bw = max(1.3f * g.dp, g.pitch * 0.075f)
        val down = keysTop + g.rowPitch * 0.35f
        for (i in xs.indices) {
            val x = xs[i]
            val up = lift[i] * g.rowPitch * 0.14f
            val top = g.combTop - up
            path.reset()
            path.moveTo(x - hw, g.rodY + g.rodH)
            path.lineTo(x - hw, top + hw)
            path.cubicTo(x - hw, top - hw * 0.35f, x + hw, top - hw * 0.35f, x + hw, top + hw)
            path.lineTo(x + hw, down - up)
            stroke.shader = null
            stroke.strokeWidth = bw * 1.5f
            stroke.color = 0x99000000.toInt()
            c.save(); c.translate(bw * 0.5f, bw * 0.7f); c.drawPath(path, stroke); c.restore()
            stroke.strokeWidth = bw
            m.reset(); m.setScale(hw * 1.3f, 1f); m.postTranslate(x, 0f)
            steelV.setLocalMatrix(m)
            stroke.color = 0xFF000000.toInt()
            stroke.shader = steelV
            c.drawPath(path, stroke)
            stroke.shader = null
            // ऊपर की गोलाई पर चमक
            stroke.strokeWidth = max(0.8f, bw * 0.35f)
            stroke.color = 0xCCFFFFFF.toInt()
            path.reset()
            path.moveTo(x - hw * 0.8f, top + hw * 0.6f)
            path.quadTo(x, top - hw * 0.15f, x + hw * 0.6f, top + hw * 0.4f)
            c.drawPath(path, stroke)
        }
        // लंबी चमकदार छड़ + दोनों सिरों पर बोल्ट
        steelRod(c, l, r, g.rodY, g.rodH * 1.25f)
        bolt(c, l + g.rodH * 0.8f, g.rodY, g.rodH * 1.3f)
        bolt(c, r - g.rodH * 0.8f, g.rodY, g.rodH * 1.3f)
        c.restore()
    }

    /**
     * आगे (स्पेस / ↵ के नीचे): खड़े स्टील सहारे, छोटे रोलर (खाँचे वाले बेलन), कुंडलीदार स्प्रिंग, पकड़ (bracket),
     * नीचे की आड़ी छड़, स्टील का भीतरी किनारा और सामने का मोटा क्रीम-स्टील होंठ (बेवल के साथ).
     */
    fun mechanismFront(c: Canvas, g: TwGeometry) {
        val t = theme
        val railH = max(2.2f * g.dp, g.rodH * 1.05f)
        val l = g.tray.l + g.corner * 0.4f
        val r = g.tray.r - g.corner * 0.4f
        // नीचे की दूसरी पतली पटरी (फ़्रेम)
        steelRod(c, l, r, g.railY + (g.lipTop - g.railY) * 0.62f, railH * 0.6f)
        steelRod(c, l, r, g.railY, railH)
        g.keys.filter { it.key.kind == TwKind.SPACE || it.key.kind == TwKind.ENTER }.forEach { k ->
            val space = k.key.kind == TwKind.SPACE
            val posts = if (space) listOf(0.1f, 0.9f) else listOf(0.16f)
            posts.forEach { pin(c, g, k.cap.l + k.cap.w * it, k.cap.b, g.lipTop, k.cap.h) }
            val rollers = if (space) listOf(0.3f, 0.7f) else listOf(0.55f)
            rollers.forEach { roller(c, g, k.cap.l + k.cap.w * it, k.cap.b, g.railY, k.cap.h) }
        }
        val last = g.rows.lastIndex
        g.keys.filter { it.row == last && it.key.kind != TwKind.SPACE && it.key.kind != TwKind.ENTER }.forEach { k ->
            stud(c, k.cap.cx, k.cap.b, g.railY, max(1.6f * g.dp, k.cap.h * 0.08f))
            bracket(c, k.cap.cx, g.railY, max(1.6f * g.dp, k.cap.h * 0.08f) * 1.8f, railH)
        }
        // सामने का मोटा होंठ
        val lip = g.lipTop
        val cr = g.corner
        val bot = g.h - cr * 0.08f
        fill.color = 0xFF000000.toInt()
        fill.shader = lin(lip, bot, intArrayOf(TwTheme.mix(t.body, WHITE, 0.75f), TwTheme.mix(t.body, WHITE, 0.2f), t.body, t.body2,
            TwTheme.mix(t.body2, BLACK, 0.25f)), floatArrayOf(0f, 0.12f, 0.4f, 0.8f, 1f))
        path.reset()
        path.moveTo(0f, lip)
        path.lineTo(g.w, lip)
        path.lineTo(g.w, bot - cr)
        path.quadTo(g.w, bot, g.w - cr, bot)
        path.lineTo(cr, bot)
        path.quadTo(0f, bot, 0f, bot - cr)
        path.close()
        c.drawPath(path, fill)
        fill.shader = null
        c.save(); c.clipPath(path); brush(c, rf.set2(0f, lip, g.w, bot), 0f, 0x30); c.restore()
        // ट्रे के मुँह पर स्टील की भीतरी धार + होंठ की ऊपरी चमक + नीचे की छाया
        stroke.shader = null
        stroke.strokeWidth = max(1.5f, g.dp * 1.6f)
        stroke.color = TwTheme.mix(t.ring, BLACK, 0.45f)
        c.drawLine(g.tray.l + cr * 0.3f, lip, g.tray.r - cr * 0.3f, lip, stroke)
        stroke.strokeWidth = max(1f, g.dp * 1f)
        stroke.color = 0xEEFFFFFF.toInt()
        c.drawLine(g.tray.l + cr * 0.3f, lip + g.dp * 1.4f, g.tray.r - cr * 0.3f, lip + g.dp * 1.4f, stroke)
        stroke.color = 0x55000000
        c.drawLine(cr, bot - stroke.strokeWidth, g.w - cr, bot - stroke.strokeWidth, stroke)
    }

    private fun steelRod(c: Canvas, l: Float, r: Float, y: Float, h: Float) {
        fill.shader = null
        fill.color = 0x77000000
        c.drawRoundRect(rf.set2(l, y - h / 2f + h * 0.35f, r, y + h / 2f + h * 0.45f), h / 2f, h / 2f, fill)
        m.reset(); m.setScale(1f, h / 2f); m.postTranslate(0f, y)
        steelH.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = steelH
        c.drawRoundRect(rf.set2(l, y - h / 2f, r, y + h / 2f), h / 2f, h / 2f, fill)
        fill.shader = null
        stroke.shader = null
        stroke.strokeWidth = max(0.8f, h * 0.16f)
        stroke.color = 0xEEFFFFFF.toInt()
        c.drawLine(l + h, y - h * 0.18f, r - h, y - h * 0.18f, stroke)
    }

    private fun bolt(c: Canvas, x: Float, y: Float, rad: Float) {
        fill.shader = null
        fill.color = 0x88000000.toInt()
        c.drawCircle(x + rad * 0.15f, y + rad * 0.25f, rad, fill)
        m.reset(); m.setScale(rad, rad); m.postTranslate(x, y)
        ringSh.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = ringSh
        c.drawCircle(x, y, rad, fill)
        fill.shader = null
        stroke.shader = null
        stroke.strokeWidth = max(1f, rad * 0.22f)
        stroke.color = 0x99000000.toInt()
        c.drawLine(x - rad * 0.5f, y, x + rad * 0.5f, y, stroke)
    }

    /** खड़ा स्टील सहारा + कुंडलीदार स्प्रिंग + नीचे पकड़ */
    private fun pin(c: Canvas, g: TwGeometry, x: Float, top: Float, bottom: Float, keyH: Float) {
        val w = max(g.dp * 2.2f, keyH * 0.11f)
        val h = bottom - top
        if (h <= 0) return
        fill.shader = null
        fill.color = 0x77000000
        c.drawRect(x - w / 2f + w * 0.4f, top, x + w / 2f + w * 0.4f, bottom, fill)
        m.reset(); m.setScale(w / 2f, 1f); m.postTranslate(x, 0f)
        steelV.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = steelV
        c.drawRect(x - w / 2f, top, x + w / 2f, bottom, fill)
        fill.shader = null
        bracket(c, x, g.railY, w * 1.9f, max(2.2f * g.dp, g.rodH * 1.05f))
        // स्प्रिंग: झुके छल्ले, हर छल्ले पर चमक (गोल तार)
        val coils = 5
        val sTop = top + (g.railY - top) * 0.08f
        val sBot = g.railY - (g.railY - top) * 0.22f
        val step = (sBot - sTop) / coils
        if (step <= 0) return
        stroke.shader = null
        for (i in 0 until coils) {
            val y = sTop + i * step
            stroke.strokeWidth = max(1f, w * 0.38f)
            stroke.color = TwTheme.mix(theme.ring, BLACK, 0.55f)
            c.drawLine(x - w * 1.25f, y, x + w * 1.25f, y + step * 0.75f, stroke)
            stroke.strokeWidth = max(0.6f, w * 0.14f)
            stroke.color = 0xDDFFFFFF.toInt()
            c.drawLine(x - w * 1.1f, y - w * 0.08f, x + w * 1.1f, y + step * 0.75f - w * 0.08f, stroke)
        }
    }

    /** छोटा रोलर: धुरी पर खाँचे वाले बेलन (तस्वीर में स्पेस के नीचे) */
    private fun roller(c: Canvas, g: TwGeometry, x: Float, top: Float, rail: Float, keyH: Float) {
        val h = rail - top
        if (h <= 2f) return
        val w = max(g.dp * 7f, keyH * 0.5f)
        val rh = min(h * 0.62f, w * 0.85f)
        val cy = top + h * 0.5f
        // धुरी (ऊपर स्पेस से जुड़ी) + पकड़ की दो टाँगें
        stud(c, x - w * 0.42f, top, rail, max(1.2f * g.dp, w * 0.09f))
        stud(c, x + w * 0.42f, top, rail, max(1.2f * g.dp, w * 0.09f))
        fill.shader = null
        fill.color = 0x88000000.toInt()
        c.drawRoundRect(rf.set2(x - w / 2f + w * 0.06f, cy - rh / 2f + rh * 0.12f, x + w / 2f + w * 0.06f, cy + rh / 2f + rh * 0.12f), rh * 0.25f, rh * 0.25f, fill)
        m.reset(); m.setScale(1f, rh / 2f); m.postTranslate(0f, cy)
        steelH.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = steelH
        c.drawRoundRect(rf.set2(x - w / 2f, cy - rh / 2f, x + w / 2f, cy + rh / 2f), rh * 0.25f, rh * 0.25f, fill)
        fill.shader = null
        // खाँचे
        stroke.shader = null
        stroke.strokeWidth = max(0.8f, w * 0.05f)
        for (j in 1..3) {
            val gx = x - w / 2f + w * j / 4f
            stroke.color = 0xAA000000.toInt()
            c.drawLine(gx, cy - rh / 2f, gx, cy + rh / 2f, stroke)
            stroke.color = 0x88FFFFFF.toInt()
            c.drawLine(gx + stroke.strokeWidth, cy - rh / 2f, gx + stroke.strokeWidth, cy + rh / 2f, stroke)
        }
        stroke.strokeWidth = max(0.8f, rh * 0.1f)
        stroke.color = 0xEEFFFFFF.toInt()
        c.drawLine(x - w * 0.45f, cy - rh * 0.22f, x + w * 0.45f, cy - rh * 0.22f, stroke)
    }

    /** छड़ पर कसने वाली छोटी पकड़ */
    private fun bracket(c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        m.reset(); m.setScale(1f, h); m.postTranslate(0f, y)
        steelH.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = steelH
        c.drawRoundRect(rf.set2(x - w / 2f, y - h, x + w / 2f, y + h), w * 0.2f, w * 0.2f, fill)
        fill.shader = null
        stroke.shader = null
        stroke.strokeWidth = max(0.8f, h * 0.2f)
        stroke.color = 0x99000000.toInt()
        c.drawRoundRect(rf.set2(x - w / 2f, y - h, x + w / 2f, y + h), w * 0.2f, w * 0.2f, stroke)
    }

    private fun stud(c: Canvas, x: Float, top: Float, bottom: Float, w: Float) {
        if (bottom <= top) return
        fill.shader = null
        fill.color = 0x66000000
        c.drawRect(x - w / 2f + w * 0.5f, top, x + w / 2f + w * 0.5f, bottom, fill)
        m.reset(); m.setScale(max(1f, w) / 2f, 1f); m.postTranslate(x, 0f)
        steelV.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = steelV
        c.drawRect(x - w / 2f, top, x + w / 2f, bottom, fill)
        fill.shader = null
    }

    // ---------------- एक बटन ----------------

    /** दबने पर कितना नीचे (px) */
    fun travel(k: TwKeyGeo, p: Float): Float = p * min(k.cap.h, k.cap.w) * 0.16f

    /** टाइप-बार लीवर: बटन के नीचे से ऊपर छड़ तक पतली स्टील भुजा + बटन के नीचे छोटा तना. दबने पर लीवर थोड़ा झुकता है */
    fun lever(c: Canvas, g: TwGeometry, k: TwKeyGeo, p: Float) {
        val d = travel(k, p)
        val w = max(g.dp * 1.3f, k.cap.h * 0.095f)
        val xs = if (k.key.kind == TwKind.SPACE) listOf(k.cap.l + k.cap.w * 0.3f, k.cap.r - k.cap.w * 0.3f)
        else listOf(k.cap.cx)
        xs.forEach { x ->
            val bx = x + p * w * 0.6f
            val by = k.cap.cy + d
            val tx = x
            val ty = g.pivotY
            stroke.shader = null
            stroke.strokeWidth = w * 1.3f
            stroke.color = 0x99000000.toInt()
            c.drawLine(bx + w * 0.45f, by + w * 0.3f, tx + w * 0.45f, ty + w * 0.3f, stroke)
            m.reset(); m.setScale(w / 2f, 1f); m.postTranslate((bx + tx) / 2f, 0f)
            steelV.setLocalMatrix(m)
            stroke.strokeWidth = w
            stroke.color = 0xFF000000.toInt()
            stroke.shader = steelV
            c.drawLine(bx, by, tx, ty, stroke)
            stroke.shader = null
            // बटन के नीचे का तना (अगली पंक्ति की ओर) + जोड़ की पकड़
            val stemB = k.cap.b + d + g.rowPitch * 0.12f
            if (k.round) {
                fill.color = 0xFF000000.toInt()
                fill.shader = steelV
                c.drawRect(bx - w * 0.5f, by, bx + w * 0.5f, stemB, fill)
                fill.shader = null
            }
            fill.color = 0xFF000000.toInt()
            fill.shader = steelV
            c.drawRoundRect(rf.set2(bx - w * 1.1f, by - k.cap.h * 0.6f, bx + w * 1.1f, by - k.cap.h * 0.3f), w * 0.4f, w * 0.4f, fill)
            fill.shader = null
        }
    }

    fun key(c: Canvas, g: TwGeometry, k: TwKeyGeo, p: Float, s: Keys) {
        val d = travel(k, p)
        val cap = k.cap
        if (k.round) round(c, g, k, cap.cx, cap.cy + d, cap.h / 2f, p, s)
        else pill(c, g, k, cap.l, cap.t + d, cap.r, cap.b + d, p, s)
    }

    /** गोल बटन: गहरी छाया (दबने पर छोटी), स्टील की मोटाई, चमकदार क्रोम अँगूठी, थोड़ा धँसा ivory चेहरा, बीच में चमक */
    private fun round(c: Canvas, g: TwGeometry, k: TwKeyGeo, cx: Float, cy: Float, r: Float, p: Float, s: Keys) {
        val t = theme
        val lift = 1f - p
        val shY = cy + r * (0.08f + 0.26f * lift)
        m.reset(); m.setScale(r * (1.14f - 0.1f * p), r * (1.08f - 0.1f * p)); m.postTranslate(cx + r * 0.08f * lift, shY)
        shadowSh.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = shadowSh
        c.drawCircle(cx + r * 0.08f * lift, shY, r * 1.25f, fill)
        fill.shader = null
        // स्टील की मोटाई (बेलन का किनारा)
        val sk = r * 0.13f * (0.35f + 0.65f * lift)
        m.reset(); m.setScale(r, 1f); m.postTranslate(cx, 0f)
        steelV.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = steelV
        c.drawCircle(cx, cy + sk, r, fill)
        fill.shader = null
        fill.color = 0x55000000
        c.drawCircle(cx, cy + sk, r, fill)
        // क्रोम अँगूठी
        m.reset(); m.setScale(r, r); m.postTranslate(cx, cy)
        ringSh.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = ringSh
        c.drawCircle(cx, cy, r, fill)
        fill.shader = null
        stroke.shader = null
        stroke.strokeWidth = max(0.8f, r * 0.035f)
        stroke.color = 0x88000000.toInt()
        c.drawCircle(cx, cy, r - stroke.strokeWidth / 2f, stroke)
        // अँगूठी की ऊपर-बाएँ तेज़ चमक
        stroke.strokeWidth = max(1f, r * 0.06f)
        stroke.color = 0xEEFFFFFF.toInt()
        rf.set2(cx - r * 0.91f, cy - r * 0.91f, cx + r * 0.91f, cy + r * 0.91f)
        c.drawArc(rf, 200f, 70f, false, stroke)
        stroke.color = 0x99FFFFFF.toInt()
        c.drawArc(rf, 30f, 50f, false, stroke)
        // चेहरा: अँगूठी के अंदर पतली काली खाँच, फिर ivory
        val fr = r * 0.8f
        fill.color = TwTheme.mix(t.ring, BLACK, 0.6f)
        c.drawCircle(cx, cy, fr + r * 0.03f, fill)
        m.reset(); m.setScale(fr, fr); m.postTranslate(cx, cy)
        faceSh.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = faceSh
        c.drawCircle(cx, cy, fr, fill)
        fill.shader = null
        // धँसा चेहरा: ऊपर भीतरी छाया, नीचे रोशनी
        stroke.strokeWidth = r * 0.07f
        stroke.color = 0x30000000
        rf.set2(cx - fr + stroke.strokeWidth / 2f, cy - fr + stroke.strokeWidth / 2f, cx + fr - stroke.strokeWidth / 2f, cy + fr - stroke.strokeWidth / 2f)
        c.drawArc(rf, 195f, 150f, false, stroke)
        stroke.color = 0x90FFFFFF.toInt()
        c.drawArc(rf, 25f, 130f, false, stroke)
        // बीच की चमक (glossy)
        gloss(c, cx - fr * 0.62f, cy - fr * 0.86f, cx + fr * 0.62f, cy - fr * 0.06f, 0x88)
        if (p > 0.01f) { fill.color = ((p * 0x26).toInt() shl 24); c.drawCircle(cx, cy, fr, fill) }
        when (k.key.kind) {
            TwKind.EMOJI -> smiley(c, cx, cy, fr * 0.62f, t.ink)
            else -> label(c, displayLabel(k.key, s), cx, cy, fr, t.ink, "")   // तस्वीर में ऊपर छोटे अंक नहीं - लंबा दबाओ = अंक
        }
    }

    /** ऊपर से नीचे फीकी होती सफ़ेद अंडाकार चमक (शीशे / चमकदार प्लास्टिक जैसी) */
    private fun gloss(c: Canvas, l: Float, tp: Float, r: Float, b: Float, alpha: Int, tint: Int = WHITE) {
        val rgb = tint and 0xFFFFFF
        fill.color = 0xFF000000.toInt()
        fill.shader = lin(tp, b, intArrayOf((alpha shl 24) or rgb, rgb), floatArrayOf(0f, 1f))
        c.drawOval(rf.set2(l, tp, r, b), fill)
        fill.shader = null
    }

    private fun pill(c: Canvas, g: TwGeometry, k: TwKeyGeo, l: Float, tp: Float, r: Float, b: Float, p: Float, s: Keys) {
        val t = theme
        val h = b - tp
        val rad = h / 2f
        val lift = 1f - p
        // गहरी छाया (दबने पर छोटी)
        fill.shader = null
        fill.color = (((0x70 * (1f - 0.45f * p)).toInt()) shl 24)
        c.drawRoundRect(rf.set2(l + h * 0.03f, tp + h * (0.1f + 0.2f * lift), r + h * 0.07f * lift, b + h * (0.1f + 0.2f * lift)), rad, rad, fill)
        // स्टील की मोटाई
        val sk = h * 0.09f * (0.35f + 0.65f * lift)
        m.reset(); m.setScale(1f, h / 2f); m.postTranslate(0f, (tp + b) / 2f + sk)
        steelH.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = steelH
        c.drawRoundRect(rf.set2(l, tp + sk, r, b + sk), rad, rad, fill)
        fill.shader = null
        fill.color = 0x66000000
        c.drawRoundRect(rf.set2(l, tp + sk, r, b + sk), rad, rad, fill)
        // क्रोम अँगूठी
        m.reset(); m.setScale(1f, h / 2f); m.postTranslate(0f, (tp + b) / 2f)
        ringSh.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = ringSh
        c.drawRoundRect(rf.set2(l, tp, r, b), rad, rad, fill)
        fill.shader = null
        stroke.shader = null
        stroke.strokeWidth = max(0.8f, h * 0.03f)
        stroke.color = 0x88000000.toInt()
        c.drawRoundRect(rf.set2(l, tp, r, b), rad, rad, stroke)
        val inset = h * 0.11f
        val fl = l + inset; val ft = tp + inset; val fr = r - inset; val fb = b - inset
        val frad = (fb - ft) / 2f
        fill.color = TwTheme.mix(t.ring, BLACK, 0.6f)
        c.drawRoundRect(rf.set2(fl - h * 0.025f, ft - h * 0.025f, fr + h * 0.025f, fb + h * 0.025f), frad, frad, fill)
        val red = k.key.kind == TwKind.DELETE
        val sh = if (red) redSh else ivorySh
        m.reset(); m.setScale(1f, fb - ft); m.postTranslate(0f, ft)
        sh.setLocalMatrix(m)
        fill.color = 0xFF000000.toInt()
        fill.shader = sh
        c.drawRoundRect(rf.set2(fl, ft, fr, fb), frad, frad, fill)
        fill.shader = null
        // ऊपर की चमक: लाल = शीशे जैसी तेज़, ivory = हल्की
        val ih = fb - ft
        if (red) {
            // लाल काँच: ऊपर पतली सफ़ेद चमक + लाली लिए चौड़ी चमक (रंग लाल ही रहे)
            gloss(c, fl + frad * 0.45f, ft + ih * 0.06f, fr - frad * 0.45f, ft + ih * 0.55f, 0xA0, TwTheme.mix(t.danger, WHITE, 0.2f))
            gloss(c, fl + frad * 0.8f, ft + ih * 0.03f, fr - frad * 0.8f, ft + ih * 0.12f, 0xE0)
        } else gloss(c, fl + frad * 0.45f, ft + ih * 0.04f, fr - frad * 0.45f, ft + ih * 0.52f, 0x80)
        stroke.strokeWidth = max(1f, h * 0.035f)
        stroke.color = 0x30000000
        c.drawLine(fl + frad, fb - stroke.strokeWidth, fr - frad, fb - stroke.strokeWidth, stroke)
        if (red) {
            // नीचे की ओर भीतर से चमकता लाल (काँच जैसा)
            stroke.color = 0x66FF9A90
            c.drawLine(fl + frad, fb - ih * 0.16f, fr - frad, fb - ih * 0.16f, stroke)
        }
        if (p > 0.01f) { fill.color = ((p * 0x26).toInt() shl 24); c.drawRoundRect(rf.set2(fl, ft, fr, fb), frad, frad, fill) }
        val cx = (fl + fr) / 2f
        val cy = (ft + fb) / 2f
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

    /** 📋 क्लिपबोर्ड आइकन (चिप के लिए): तख़्ती + ऊपर की पकड़ + दो लाइनें. [s] = आधी ऊँचाई */
    fun clipIcon(c: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        stroke.shader = null
        stroke.color = color
        stroke.strokeWidth = max(1f, s * 0.16f)
        val w = s * 0.72f
        c.drawRoundRect(rf.set2(cx - w, cy - s * 0.82f, cx + w, cy + s), s * 0.18f, s * 0.18f, stroke)
        fill.shader = null
        fill.color = color
        c.drawRoundRect(rf.set2(cx - w * 0.5f, cy - s * 1.05f, cx + w * 0.5f, cy - s * 0.6f), s * 0.12f, s * 0.12f, fill)
        c.drawLine(cx - w * 0.5f, cy - s * 0.1f, cx + w * 0.5f, cy - s * 0.1f, stroke)
        c.drawLine(cx - w * 0.5f, cy + s * 0.35f, cx + w * 0.25f, cy + s * 0.35f, stroke)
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
        private const val BRUSH_PX = 128
        private const val BRUSH_SEED = 9122026L

        private fun RectF.set2(l: Float, t: Float, r: Float, b: Float): RectF { set(l, t, r, b); return this }
    }
}
