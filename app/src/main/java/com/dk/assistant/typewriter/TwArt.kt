package com.dk.assistant.typewriter

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 11 दिसंबर 2026 (मालिक: "reference फोटो जैसा हूबहू - क्रीम ढाँचा, एक पट्टी, ऊपर एल्युमिनियम रॉड + पेंच, हर बटन का टाइपबार,
 * उभरे बटन, लाल ⌫, स्पेस के नीचे सिर्फ़ दो छोटे रोलर"): मिला-जुला तरीका.
 *
 * - तस्वीर वाले हिस्से = छोटी WebP फ़ाइलें (`assets/kb/tw/`, कुल ~90 KB, `tools/tw_assets/gen.py` से बनीं): ढाँचा, पट्टी,
 *   बेज प्लेट, चमड़े जैसी काली ज़मीन, रॉड, पेंच, टाइपबार, रोलर, बटन की अँगूठी / चेहरा / दीवार, लाल ⌫.
 *   ये 9-slice / 3-slice में खिंचती हैं (कोने कभी नहीं खिंचते) - Resize पर हर आकार में साफ़.
 * - कोड में: अक्षर (हर भाषा में वही बटन-फ़ाइल), आइकन, छाया, दबने की चाल, थीम का रंग (ColorMatrix).
 *
 * परतें (पीछे -> आगे): क्रीम ढाँचा -> पट्टी -> काली ज़मीन -> बेज प्लेट (नीचे की 2 पंक्तियाँ) -> कंघी-प्लेट + रॉड + पेंच
 * -> हर बटन का टाइपबार (रॉड से नीचे, बटन के नीचे जोड़) + छोटे लीवर / स्प्रिंग -> स्पेस के 2 रोलर -> बटन.
 */
class TwArt(private var theme: TwTheme, typeface: Typeface?, private val assets: AssetManager? = null) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val bmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val m = Matrix()
    private val rf = RectF()
    private val dst = RectF()
    private val src = Rect()
    private val path = Path()
    private var face: Typeface = typeface ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)

    // थीम के रंग (PEARL = फ़ाइलें जैसी हैं, filter नहीं)
    private var fFrame: ColorFilter? = null
    private var fStrip: ColorFilter? = null
    private var fFace: ColorFilter? = null
    private var fMetal: ColorFilter? = null
    private var fBase: ColorFilter? = null
    private val shadowF = PorterDuffColorFilter(0xFF000000.toInt(), PorterDuff.Mode.SRC_IN)

    init { setTheme(theme) }

    fun setTheme(t: TwTheme) {
        theme = t
        fFrame = tint(t.body, REF_BODY)
        fStrip = tint(t.strip, REF_BODY)
        fFace = tint(t.cap, REF_CAP)
        fMetal = tint(t.ring, REF_RING)
        // बेज प्लेट: PEARL पर फ़ाइल वाला बेज, बाकी थीम में ढाँचे के रंग से
        fBase = if (t.id == TwTheme.PEARL && t.body == REF_BODY) null else tint(TwTheme.mix(t.body, t.body2, 0.6f), REF_BODY)
        leatherSh = null
    }

    fun setTypeface(t: Typeface?) { face = t ?: Typeface.create(Typeface.SERIF, Typeface.BOLD) }

    /** बटन की हालत: दबाव 0..1, shift (0 बंद, 1 एक बार, 2 caps lock) */
    interface Keys {
        fun press(i: Int): Float
        val shift: Int
        /** अंग्रेज़ी अक्षर हमेशा बड़े (टाइपराइटर जैसे) दिखें */
        val capsLabels: Boolean
    }

    // ---------------- फ़ाइलें ----------------

    private val cache = HashMap<String, Bitmap?>()

    private fun tex(name: String): Bitmap? = cache.getOrPut(name) {
        runCatching {
            assets?.open("kb/tw/$name.webp")?.use { BitmapFactory.decodeStream(it) }?.also { it.setHasMipMap(true) }
        }.getOrNull()
    }

    private val sized = object : LinkedHashMap<String, Bitmap>(32, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Bitmap>?) = size > 48
    }

    /**
     * 11 दिसंबर 2026: बड़ी फ़ाइल को छोटे बटन पर सीधे खींचने से धातु की अँगूठी दानेदार (aliasing) दिखती थी.
     * इसलिए पहले आधा-आधा करके (box filter) लगभग सही ऊँचाई [dstH] पर लाकर रखते हैं; 4px के खाँचों में cache.
     */
    private fun tex(name: String, dstH: Float): Bitmap? {
        val b = tex(name) ?: return null
        if (dstH <= 0f || b.height <= dstH * 1.5f) return b
        val th = (ceil(dstH / 4f) * 4f).toInt().coerceAtLeast(4)
        return sized.getOrPut("$name@$th") {
            var cur = b
            while (cur.height / 2 >= th) {
                val n = Bitmap.createScaledBitmap(cur, max(1, cur.width / 2), max(1, cur.height / 2), true)
                if (cur !== b) cur.recycle()
                cur = n
            }
            val tw = max(1, (b.width.toLong() * th / b.height).toInt())
            if (cur.height == th) cur else Bitmap.createScaledBitmap(cur, tw, th, true).also { if (cur !== b) cur.recycle() }
        }
    }

    /** 9-slice: [inset] = फ़ाइल के कोने (px), [dInset] = कैनवस पर कोने का आकार */
    private fun nine(c: Canvas, b: Bitmap, inset: Int, l: Float, t: Float, r: Float, bt: Float, dInset: Float, p: Paint = bmp) {
        val di = min(dInset, min((r - l) / 2f, (bt - t) / 2f))
        val xs = intArrayOf(0, inset, b.width - inset, b.width)
        val ys = intArrayOf(0, inset, b.height - inset, b.height)
        val dx = floatArrayOf(l, l + di, r - di, r)
        val dy = floatArrayOf(t, t + di, bt - di, bt)
        for (j in 0..2) for (i in 0..2) {
            src.set(xs[i], ys[j], xs[i + 1], ys[j + 1])
            // 0.5px आपस में चढ़ाकर ताकि जोड़ की पतली रेखा न दिखे
            dst.set(dx[i] - if (i > 0) 0.5f else 0f, dy[j] - if (j > 0) 0.5f else 0f, dx[i + 1], dy[j + 1])
            if (dst.width() > 0f && dst.height() > 0f) c.drawBitmap(b, src, dst, p)
        }
    }

    /** आड़ा 3-slice: दोनों सिरे = फ़ाइल की आधी ऊँचाई (गोल सिरे कभी नहीं खिंचते) */
    private fun threeH(c: Canvas, b: Bitmap, l: Float, t: Float, r: Float, bt: Float, p: Paint = bmp, capSrc: Int = b.height / 2) {
        val h = bt - t
        val cap = min(h * capSrc / b.height, (r - l) / 2f)
        src.set(0, 0, capSrc, b.height); dst.set(l, t, l + cap, bt); c.drawBitmap(b, src, dst, p)
        src.set(capSrc, 0, b.width - capSrc, b.height); dst.set(l + cap - 0.5f, t, r - cap + 0.5f, bt); c.drawBitmap(b, src, dst, p)
        src.set(b.width - capSrc, 0, b.width, b.height); dst.set(r - cap, t, r, bt); c.drawBitmap(b, src, dst, p)
    }


    private fun with(f: ColorFilter?, alpha: Int = 255): Paint { bmp.colorFilter = f; bmp.alpha = alpha; return bmp }

    private var leatherSh: Shader? = null
    private var leatherScale = 0f

    // ---------------- पूरा कीबोर्ड ----------------

    fun draw(c: Canvas, g: TwGeometry, s: Keys, drawKeys: Boolean = true) {
        body(c, g)
        mechanismBack(c, g, if (drawKeys) s else null)
        mechanismFront(c, g)
        if (drawKeys) g.keys.forEachIndexed { i, k -> key(c, g, k, s.press(i), s) }
    }

    private fun lin(y0: Float, y1: Float, colors: IntArray, stops: FloatArray): Shader =
        LinearGradient(0f, y0, 0f, y1, colors, stops, Shader.TileMode.CLAMP)

    private fun linX(x0: Float, x1: Float, colors: IntArray, stops: FloatArray): Shader =
        LinearGradient(x0, 0f, x1, 0f, colors, stops, Shader.TileMode.CLAMP)

    /** ढाँचा + पट्टी + काली ज़मीन + बेज प्लेट */
    fun body(c: Canvas, g: TwGeometry) {
        val t = theme
        val r = g.corner
        // नीचे हल्की छाया (काली ज़मीन पर भी किनारा दिखे)
        fill.shader = null
        fill.color = 0x30000000
        c.drawRoundRect(rf.set2(g.body.l, g.body.t + r * 0.1f, g.body.r, g.body.b), r, r, fill)
        val frame = tex("frame")
        if (frame != null) nine(c, frame, 56, g.body.l, g.body.t, g.body.r, g.body.b - r * 0.06f, r, with(fFrame))
        else { fill.color = t.body; c.drawRoundRect(rf.set2(g.body.l, g.body.t, g.body.r, g.body.b), r, r, fill) }

        // काली ज़मीन (चमड़े जैसी बनावट) - पहले चारों ओर का गड्ढा (ऊपर छाया)
        val w = g.well
        val wr = g.wellCorner
        fill.color = 0x55000000
        c.drawRoundRect(rf.set2(w.l - g.dp * 0.8f, w.t - g.dp * 1.2f, w.r + g.dp * 0.8f, w.b + g.dp * 0.6f), wr + g.dp, wr + g.dp, fill)
        leather(c, g)
        fill.shader = lin(w.t, w.t + g.rowPitch * 0.7f, intArrayOf(0xB0000000.toInt(), 0x00000000), floatArrayOf(0f, 1f))
        c.drawRoundRect(rf.set2(w.l, w.t, w.r, w.t + g.rowPitch * 0.7f), wr, wr, fill)
        fill.shader = null
        // दोनों ओर के गहरे-धूसर खड़े पट्टे (काली ज़मीन के किनारे)
        val side = g.sideStrip
        for (left in listOf(true, false)) {
            val x0 = if (left) w.l else w.r - side
            fill.shader = linX(x0, x0 + side, if (left) intArrayOf(0xFF1A1A1B.toInt(), 0xFF3A3A3C.toInt(), 0xFF202021.toInt())
                else intArrayOf(0xFF202021.toInt(), 0xFF3A3A3C.toInt(), 0xFF1A1A1B.toInt()), floatArrayOf(0f, 0.5f, 1f))
            c.drawRect(x0, w.t + wr * 0.5f, x0 + side, g.baseTop, fill)
        }
        fill.shader = null

        // नीचे की ढलान वाली बेज प्लेट (नीचे की दो पंक्तियाँ इसी पर) + नीचे का धँसा किनारा (छाया, रॉड नहीं)
        val bp = g.base
        fill.shader = lin(bp.b - g.dp, g.well.b, intArrayOf(0xFF161616.toInt(), 0xFF2A2A2A.toInt(), 0xFF111111.toInt()), floatArrayOf(0f, 0.5f, 1f))
        c.drawRoundRect(rf.set2(w.l, bp.b - g.dp * 4, w.r, w.b), wr, wr, fill)
        fill.shader = null
        // प्लेट के ऊपर पड़ती छाया (काली ज़मीन से नीचे उतरती ढलान)
        fill.color = 0x66000000
        c.drawRoundRect(rf.set2(bp.l, bp.t - g.dp * 1.5f, bp.r, bp.t + g.dp * 3f), g.baseCorner, g.baseCorner, fill)
        tex("base")?.let { nine(c, it, 22, bp.l, bp.t, bp.r, bp.b, g.baseCorner.coerceAtLeast(g.sideStrip * 1.4f), with(fBase)) }
            ?: run { fill.color = 0xFFCFC2A6.toInt(); c.drawRect(bp.l, bp.t, bp.r, bp.b, fill) }
        stripPlate(c, g)
    }

    private fun leather(c: Canvas, g: TwGeometry) {
        val w = g.well
        val wr = g.wellCorner
        val lb = tex("leather")
        val sc = g.dp * 0.5f
        if (lb != null) {
            if (leatherSh == null || leatherScale != sc) {
                leatherSh = BitmapShader(lb, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                leatherScale = sc
            }
            m.reset(); m.setScale(sc, sc)
            leatherSh!!.setLocalMatrix(m)
            fill.shader = leatherSh
            fill.colorFilter = if (theme.id == TwTheme.PEARL) null else tint(theme.trayTop, 0xFF161616.toInt())
            fill.color = 0xFF000000.toInt()
            c.drawRoundRect(rf.set2(w.l, w.t, w.r, w.b), wr, wr, fill)
            fill.shader = null
            fill.colorFilter = null
        } else {
            fill.color = theme.trayTop
            c.drawRoundRect(rf.set2(w.l, w.t, w.r, w.b), wr, wr, fill)
        }
    }

    /** इकलौती क्रीम पट्टी (नीचे हल्की छाया) */
    private fun stripPlate(c: Canvas, g: TwGeometry) {
        val st = g.strip
        val sr = st.h * 0.24f
        fill.shader = lin(st.b - st.h * 0.1f, st.b + st.h * 0.22f, intArrayOf(0x70000000, 0x00000000), floatArrayOf(0f, 1f))
        c.drawRoundRect(rf.set2(st.l + sr * 0.3f, st.b - st.h * 0.1f, st.r - sr * 0.3f, st.b + st.h * 0.22f), sr, sr, fill)
        fill.shader = null
        tex("strip")?.let { nine(c, it, 22, st.l, st.t, st.r, st.b, sr, with(fStrip)) }
            ?: run { fill.color = theme.strip; c.drawRoundRect(rf.set2(st.l, st.t, st.r, st.b), sr, sr, fill) }
    }

    /** रॉड से हर बटन तक का टाइपबार: x, ऊपर, नीचे (दबने पर नीचे का सिरा साथ जाता) */
    private fun barFor(g: TwGeometry, k: TwKeyGeo): Boolean =
        k.row < g.rows.size - 1 && k.key.kind != TwKind.SPACE

    /** रॉड पर कॉलर कहाँ: हर टाइपबार का x (पास-पास वाले एक) */
    private fun barXs(g: TwGeometry): List<Float> {
        val out = ArrayList<Float>()
        g.keys.filter { barFor(g, it) }.map { it.cap.cx }.sorted().forEach { x ->
            if (out.isEmpty() || x - out.last() > g.pitch * 0.3f) out.add(x)
        }
        return out
    }

    /**
     * पीछे: कंघी-प्लेट, चमकदार एल्युमिनियम रॉड (दोनों सिरों पर पेंच), हर बटन का टाइपबार (रॉड पर पकड़, बटन के नीचे जोड़)
     * और बीच-बीच के छोटे लीवर / स्प्रिंग. [s] मिला = दबे बटन का टाइपबार भी साथ नीचे.
     */
    fun mechanismBack(c: Canvas, g: TwGeometry, s: Keys? = null) {
        val l = g.rodL
        val r = g.rodR
        // 11 दिसंबर 2026: रॉड = फोटो से लिया असली टुकड़ा (कॉलर + नीचे की बेज कंघी समेत), हर टाइपबार की जगह एक.
        // फोटो के पैमाने: बटन 62px, टुकड़ा 34px ऊँचा, रॉड केंद्र टुकड़े के केंद्र से 1.5px ऊपर, छड़ 10px चौड़ी
        val sc = g.capD / REF_KEY
        val tileH = ROD_TILE_H * sc
        val tileT = g.rodY - (ROD_TILE_H / 2f - ROD_CENTER_UP) * sc
        val tileB = tileT + tileH
        val xs = barXs(g)
        val half = g.pitch / 4f
        tex("rod", tileH)?.let { b ->
            // सादी रॉड (बिना कॉलर): टुकड़े का बायाँ किनारा पूरी लंबाई में
            val edge = max(1, b.width / 24)
            src.set(0, 0, edge, b.height); dst.set(l, tileT, r, tileB)
            c.drawBitmap(b, src, dst, with(fMetal))
            for (x in xs) {
                dst.set(x - half, tileT, x + half, tileB)
                c.drawBitmap(b, null, dst, with(fMetal))
            }
        }

        // टाइपबार: चपटी स्टील पट्टी, टुकड़े के नीचे से बटन के नीचे तक (हर बटन की अपनी)
        val bar = tex("typebar")
        if (bar != null) {
            val bw = BAR_REF_W * sc
            g.keys.forEachIndexed { i, k ->
                if (!barFor(g, k)) return@forEachIndexed
                val d = travel(k, if (s == null) 0f else s.press(i))
                val x = k.cap.cx
                val top = tileB - sc * 1.5f + d * 0.25f
                val bottom = k.cap.cy + d + min(k.cap.h, k.cap.w) * 0.72f
                dst.set(x - bw / 2f + g.dp * 1.4f, top + g.dp * 1.6f, x + bw / 2f + g.dp * 1.4f, bottom + g.dp * 1.6f)
                c.drawBitmap(bar, null, dst, with(shadowF, 0x80))
                dst.set(x - bw / 2f, top, x + bw / 2f, bottom)
                c.drawBitmap(bar, null, dst, with(fMetal))
            }
        }
        levers(c, g)
        // दोनों सिरों के पेंच
        tex("screw", g.screwD)?.let { b ->
            val sd = g.screwD
            for (x in listOf(l + sd * 0.42f, r - sd * 0.42f)) {
                fill.color = 0x77000000
                c.drawCircle(x + sd * 0.06f, g.rodY + sd * 0.1f, sd / 2f, fill)
                dst.set(x - sd / 2f, g.rodY - sd / 2f, x + sd / 2f, g.rodY + sd / 2f)
                c.drawBitmap(b, null, dst, with(fMetal))
            }
        }
        bmp.colorFilter = null; bmp.alpha = 255
    }

    /** तस्वीर जैसे छोटे लीवर / स्प्रिंग: पहली-दूसरी पंक्ति के दोनों सिरों पर, और नीचे की प्लेट पर कुछ जोड़ */
    private fun levers(c: Canvas, g: TwGeometry) {
        if (g.rows.size < 3) return
        val bar = tex("typebar") ?: return
        val sc = g.capD / REF_KEY
        val bw = BAR_REF_W * sc * 0.8f
        val top = g.rodY + (ROD_TILE_H / 2f + ROD_CENTER_UP) * sc - sc * 1.5f
        val r1 = g.keys.filter { it.row == g.rows.size - 3 }
        val r2 = g.keys.filter { it.row == g.rows.size - 2 }
        if (r1.isEmpty() || r2.isEmpty()) return
        // बाएँ / दाएँ: रॉड से उतरता एक अलग लीवर, नीचे स्प्रिंग
        val first = r1.first(); val last = r1.last()
        for ((x, y) in listOf(first.cap.l - g.barW * 1.2f to first.cap.b + g.rowPitch * 0.55f, last.cap.r + g.barW * 1.2f to last.cap.b + g.rowPitch * 0.55f)) {
            if (x < g.well.l + g.sideStrip || x > g.well.r - g.sideStrip) continue
            dst.set(x - bw / 2f, top, x + bw / 2f, y)
            c.drawBitmap(bar, null, dst, with(fMetal))
            spring(c, x + g.barW * 1.6f, y - g.rowPitch * 0.55f, y - g.barW, g.barW * 0.9f)
        }
        // नीचे की प्लेट पर (तीसरी पंक्ति के बीच) दो छोटे जोड़ - तस्वीर में X/C और B/N के बीच
        val pairs = listOf(0.28f, 0.66f)
        for (f in pairs) {
            val k = r2.getOrNull((r2.size * f).toInt()) ?: continue
            val nxt = r2.getOrNull((r2.size * f).toInt() + 1) ?: continue
            if (k.key.kind != TwKind.LETTER || nxt.key.kind != TwKind.LETTER) continue
            val x = (k.cap.r + nxt.cap.l) / 2f
            val y = k.cap.cy + k.cap.h * 0.42f
            knuckle(c, x, y, g.barW * 1.7f)
        }
    }

    /** छोटा कुंडलीदार स्प्रिंग (खड़ा) */
    private fun spring(c: Canvas, x: Float, t: Float, b: Float, w: Float) {
        if (b <= t) return
        stroke.shader = null
        val turns = 7
        val step = (b - t) / turns
        stroke.strokeWidth = max(1f, w * 0.32f)
        for (pass in 0..1) {
            stroke.color = if (pass == 0) 0xAA000000.toInt() else 0xFFCFCFCC.toInt()
            stroke.strokeWidth = if (pass == 0) max(1.4f, w * 0.45f) else max(1f, w * 0.26f)
            path.reset()
            path.moveTo(x - w / 2f, t)
            for (i in 0 until turns) {
                val y0 = t + i * step
                path.quadTo(x + w, y0 + step * 0.25f, x + w / 2f, y0 + step * 0.5f)
                path.quadTo(x - w, y0 + step * 0.75f, x - w / 2f, y0 + step)
            }
            c.drawPath(path, stroke)
        }
    }

    /** छोटा गोल जोड़ (knuckle) - फोटो वाले रोलर जैसा ही असली धातु का पुर्ज़ा, छोटा */
    private fun knuckle(c: Canvas, x: Float, y: Float, d: Float) {
        val b = tex("roller", d * 1.4f) ?: return
        val w = d
        val h = w * b.height / b.width
        dst.set(x - w / 2f + d * 0.12f, y - h / 2f + d * 0.18f, x + w / 2f + d * 0.12f, y + h / 2f + d * 0.18f)
        c.drawBitmap(b, null, dst, with(shadowF, 0x60))
        dst.set(x - w / 2f, y - h / 2f, x + w / 2f, y + h / 2f)
        c.drawBitmap(b, null, dst, with(fMetal))
    }

    /** स्पेसबार के नीचे सिर्फ़ दो छोटे रोलर / ब्रैकेट (बाएँ और दाएँ). नीचे कोई लंबी रॉड नहीं. */
    fun mechanismFront(c: Canvas, g: TwGeometry) {
        val b = tex("roller") ?: return
        g.keys.filter { it.key.kind == TwKind.SPACE }.forEach { sp ->
            val w = min(sp.cap.h * 0.46f, sp.cap.w * 0.12f)
            val h = w * b.height / b.width
            for (f in listOf(0.18f, 0.82f)) {
                val x = sp.cap.l + sp.cap.w * f
                val top = sp.cap.b - sp.cap.h * 0.04f
                dst.set(x - w / 2f + g.dp * 1.5f, top + g.dp * 1.5f, x + w / 2f + g.dp * 1.5f, top + h + g.dp * 1.5f)
                c.drawBitmap(b, null, dst, with(shadowF, 0x60))
                dst.set(x - w / 2f, top, x + w / 2f, top + h)
                c.drawBitmap(b, null, dst, with(fMetal))
            }
        }
        bmp.colorFilter = null; bmp.alpha = 255
    }

    // ---------------- एक बटन ----------------

    /** दबने पर कितना नीचे (px): पूरा दबा = ~5dp (छोटे बटन पर कम) */
    fun travel(k: TwKeyGeo, p: Float): Float = p * min(min(k.cap.h, k.cap.w) * 0.16f, 5f * dpOf(k))

    private var dpCache = 1f
    private fun dpOf(@Suppress("UNUSED_PARAMETER") k: TwKeyGeo) = dpCache

    fun key(c: Canvas, g: TwGeometry, k: TwKeyGeo, p: Float, s: Keys) {
        dpCache = g.dp
        val d = travel(k, p)
        val cap = k.cap
        // दबने पर 0.94 तक छोटा (बीच से)
        val sc = 1f - PRESS_SCALE * p.coerceIn(0f, 1.2f)
        val hw = cap.w / 2f * sc; val hh = cap.h / 2f * sc
        val cx = cap.cx; val cy = cap.cy + d
        if (k.round) round(c, k, cx, cy, hh, p, s)
        else pill(c, k, cx - hw, cy - hh, cx + hw, cy + hh, p, s)
    }

    /** मुलायम छाया: दबने पर छोटी और गहरी */
    private fun shadow(c: Canvas, l: Float, t: Float, r: Float, b: Float, p: Float) {
        val h = b - t
        val lift = (1f - p).coerceIn(0f, 1f)
        // फोटो: उठे बटन की छाया नीचे बेज प्लेट पर गहरी और लंबी पड़ती है
        val off = h * (0.06f + 0.24f * lift)
        val grow = h * (0.03f + 0.12f * lift)
        val a = (0x78 + 0x30 * p.coerceIn(0f, 1f)).toInt()
        val rad = (h / 2f + grow)
        val cx = (l + r) / 2f + off * 0.35f; val cy = (t + b) / 2f + off
        m.reset(); m.setScale(1f, 1f)
        fill.shader = RadialGradient(cx, cy, max(1f, rad * 1.05f), intArrayOf((a shl 24), ((a * 0.55f).toInt() shl 24), 0), floatArrayOf(0f, 0.72f, 1f), Shader.TileMode.CLAMP)
        if (r - l <= h * 1.08f) c.drawCircle(cx, cy, rad * 1.05f, fill)
        else {
            fill.shader = null
            for (j in 0..3) {
                val e = grow * (1f - j / 4f)
                fill.color = ((a / 4) shl 24)
                c.drawRoundRect(rf.set2(l - e + off * 0.35f, t + off - e, r + e + off * 0.35f, b + off + e), rad, rad, fill)
            }
        }
        fill.shader = null
    }

    /** गोल बटन: छाया -> धातु की दीवार (उठा हुआ) -> क्रोम अँगूठी -> क्रीम गुंबद चेहरा -> serif अक्षर */
    private fun round(c: Canvas, k: TwKeyGeo, cx: Float, cy: Float, r: Float, p: Float, s: Keys) {
        val t = theme
        val lift = (1f - p).coerceIn(0f, 1f)
        shadow(c, cx - r, cy - r, cx + r, cy + r, p)
        tex("key_base", 2f * r * 1.08f)?.let { b ->
            val wall = r * WALL_ROUND * (0.3f + 0.7f * lift)
            val full = r * WALL_ROUND
            val bh = 2f * r * b.height / b.width
            dst.set(cx - r, cy - r + wall - full, cx + r, cy - r + wall - full + bh)
            c.drawBitmap(b, null, dst, with(fMetal))
        }
        dst.set(cx - r, cy - r, cx + r, cy + r)
        tex("key_face", 2f * r)?.let { c.drawBitmap(it, null, dst, with(fFace)) }
        tex("key_ring", 2f * r)?.let { c.drawBitmap(it, null, dst, with(fMetal)) }
        bmp.colorFilter = null; bmp.alpha = 255
        val fr = r * LABEL_FRAC
        // दबा = ऊपर की चमक थोड़ी कम
        if (p > 0.01f) { fill.shader = null; fill.color = ((p.coerceIn(0f, 1f) * 0x22).toInt() shl 24); c.drawCircle(cx, cy, r * FACE_FRAC, fill) }
        when (k.key.kind) {
            TwKind.EMOJI -> if (!icon(c, "ic_emoji", cx, cy, fr * 1.3f, t.ink)) smiley(c, cx, cy, fr * 0.62f, t.ink)
            else -> label(c, displayLabel(k.key, s), cx, cy, fr, t.ink, "")
        }
    }

    private fun pill(c: Canvas, k: TwKeyGeo, l: Float, tp: Float, r: Float, b: Float, p: Float, s: Keys) {
        val t = theme
        val h = b - tp
        val lift = (1f - p).coerceIn(0f, 1f)
        val red = k.key.kind == TwKind.DELETE
        shadow(c, l, tp, r, b, p)
        tex("pill_base", h * 1.09f)?.let { bb ->
            val full = (h / 2f) * WALL_PILL
            val wall = full * (0.3f + 0.7f * lift)
            val ph = bb.width / 3f   // फ़ाइल में बटन की ऊँचाई (चौड़ाई = 3 x ऊँचाई)
            val bh = h * bb.height / ph
            threeH(c, bb, l, tp + wall - full, r, tp + wall - full + bh, with(fMetal), capSrc = (ph / 2f).toInt())
        }
        tex(if (red) "pill_red" else "pill_face", h)?.let { threeH(c, it, l, tp, r, b, with(if (red) null else fFace)) }
        tex("pill_ring", h)?.let { threeH(c, it, l, tp, r, b, with(fMetal)) }
        bmp.colorFilter = null; bmp.alpha = 255
        if (p > 0.01f) {
            val fi = h / 2f * (1f - FACE_FRAC_PILL)
            fill.shader = null; fill.color = ((p.coerceIn(0f, 1f) * 0x22).toInt() shl 24)
            c.drawRoundRect(rf.set2(l + fi, tp + fi, r - fi, b - fi), h / 2f - fi, h / 2f - fi, fill)
        }
        val inset = h / 2f * (1f - LABEL_FRAC_PILL)
        val fl = l + inset; val ft = tp + inset; val fr = r - inset; val fb = b - inset
        val cx = (fl + fr) / 2f
        val cy = (ft + fb) / 2f
        val ih = fb - ft
        when (k.key.kind) {
            TwKind.DELETE -> if (!icon(c, "ic_backspace", cx, cy, ih * 0.82f, WHITE)) backspaceIcon(c, cx, cy, ih * 0.4f, WHITE)
            TwKind.SHIFT -> {
                // चालू shift = अंदर भरा तीर (पुराना संकेत वही), ऊपर असली छपा हुआ PNG तीर
                if (s.shift > 0 || !icon(c, "ic_shift", cx, cy, ih * 0.78f, t.ink)) shiftIcon(c, cx, cy, ih * 0.5f, t.ink, s.shift)
            }
            TwKind.ENTER -> if (!icon(c, "ic_enter", cx, cy, ih * 0.74f, t.ink)) enterIcon(c, cx, cy, ih * 0.46f, t.ink)
            TwKind.SPACE -> Unit
            else -> label(c, k.key.label, cx, cy, ih * 0.62f, t.ink, "", serifLight = true)
        }
    }

    private val iconF = HashMap<Int, ColorFilter>()

    /** 12 दिसंबर 2026: असली फ़ोटो से कटे PNG/WebP निशान (स्याही के रंग में). फ़ाइल न मिले तो false. */
    private fun icon(c: Canvas, name: String, cx: Float, cy: Float, size: Float, ink: Int): Boolean {
        val b = tex(name, size) ?: return false
        val sc = size / max(b.width, b.height)
        val w = b.width * sc; val h = b.height * sc
        dst.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
        bmp.colorFilter = iconF.getOrPut(ink) { PorterDuffColorFilter(ink, PorterDuff.Mode.SRC_IN) }
        c.drawBitmap(b, null, dst, bmp)
        bmp.colorFilter = null
        return true
    }

    fun displayLabel(k: TwKey, s: Keys): String =
        if (k.letter && s.capsLabels && k.label.length == 1 && k.label[0] in 'a'..'z') k.label.uppercase() else k.label

    /** उभरा (deboss) serif अक्षर */
    private fun label(c: Canvas, l: String, cx: Float, cy: Float, r: Float, ink: Int, hint: String, serifLight: Boolean = false) {
        text.typeface = if (serifLight) Typeface.create(face, Typeface.NORMAL) else face
        text.shader = null
        val size = when {
            l.length <= 1 -> r * 1.36f
            l.length == 2 -> r * 0.95f
            else -> r * 0.78f
        }
        text.textSize = size
        val maxW = r * 1.75f
        val w = text.measureText(l)
        if (w > maxW) text.textSize = size * maxW / w
        val base = cy - (text.descent() + text.ascent()) / 2f
        text.color = 0x66FFFFFF
        c.drawText(l, cx, base + max(1f, r * 0.035f), text)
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
        fill.shader = null
        fill.color = (color and 0xFFFFFF) or 0x22000000
        c.drawRoundRect(rf.set2(cx - w, cy - h, cx + w, cy + h), s * 0.14f, s * 0.14f, fill)
        c.drawRoundRect(rf.set2(cx - w, cy - h, cx + w, cy + h), s * 0.14f, s * 0.14f, stroke)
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

    private fun tint(target: Int, ref: Int): ColorFilter? {
        if ((target and 0xFFFFFF) == (ref and 0xFFFFFF)) return null
        fun ch(v: Int, s: Int) = (((v shr s) and 0xFF).coerceAtLeast(1)).toFloat()
        val cm = ColorMatrix()
        cm.setScale(ch(target, 16) / ch(ref, 16), ch(target, 8) / ch(ref, 8), ch(target, 0) / ch(ref, 0), 1f)
        return ColorMatrixColorFilter(cm)
    }

    companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val BLACK = 0xFF000000.toInt()
        /** गोल बटन: चेहरा / बाहरी त्रिज्या (key_ring.webp) */
        const val FACE_FRAC = 0.83f
        const val FACE_FRAC_PILL = 0.82f
        /** अक्षर का आकार पहले जैसा ही रहे (12 दिसंबर: असली फ़ोटो वाली पतली अँगूठी से चेहरा बड़ा हुआ) */
        const val LABEL_FRAC = 0.745f
        const val LABEL_FRAC_PILL = 0.75f
        /** बटन की दीवार (त्रिज्या के हिस्से में) - key_base.webp / pill_base.webp */
        const val WALL_ROUND = 0.16f
        const val WALL_PILL = 0.18f
        /** दबने पर कितना छोटा (0.94) */
        const val PRESS_SCALE = 0.06f
        /** फोटो के नाप (px): बटन का व्यास, रॉड वाला टुकड़ा, रॉड-केंद्र का ऊपर खिसकना, टाइपबार फ़ाइल की चौड़ाई */
        const val REF_KEY = 62f
        const val ROD_TILE_H = 34f
        const val ROD_CENTER_UP = 1.5f
        const val BAR_REF_W = 13f
        /** फ़ाइलों के मूल रंग (PEARL) - दूसरी थीम में इन्हीं से ColorMatrix */
        val REF_BODY = 0xFFF2EBDC.toInt()
        val REF_CAP = 0xFFF7F4EA.toInt()
        val REF_RING = 0xFFC9C9C6.toInt()
        /** सारी फ़ाइलें (टेस्ट: सब मौजूद और छोटी) */
        val TEXTURES = listOf("frame", "strip", "base", "leather", "rod", "screw", "typebar", "roller",
            "key_base", "key_ring", "key_face", "pill_base", "pill_ring", "pill_face", "pill_red",
            "ic_shift", "ic_backspace", "ic_enter", "ic_emoji")

        private fun RectF.set2(l: Float, t: Float, r: Float, b: Float): RectF { set(l, t, r, b); return this }
    }
}
