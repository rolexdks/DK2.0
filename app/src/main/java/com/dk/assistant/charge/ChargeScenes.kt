package com.dk.assistant.charge

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * 9 दिसंबर 2026 (मालिक की भेजी 10 तस्वीरें, "डॉट वाला हटा दो, अच्छा नहीं दिख रहा"):
 * हर थीम अब बिंदुओं (dots) से नहीं, चिकनी चमकती रेखाओं / आकारों (vector + neon glow) से बनती है -
 * बिजली की अंगूठी, काँच की बैटरी, हरी अंगूठी + पौधा, जेलीफ़िश, आग की अंगूठी, कमल, अंतरिक्ष यात्री, टेक अंगूठियाँ,
 * रेत-घड़ी, सर्पिल ऊर्जा. सब कुछ दृश्य के बीच (0,0) से R के हिस्से में बनता है.
 *
 * फ़्रेम में नई चीज़ें नहीं बनतीं: Path / Paint / Shader पहले से बने (आकार या थीम बदलने पर ही नए).
 */
class ChargeScenes {
    private val st = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val path2 = Path()
    private val clip = Path()
    private val oval = RectF()
    private val mx = Matrix()
    private val petalO = Path(); private val petalM = Path(); private val petalI = Path(); private val leaf = Path()

    private var preparedR = -1f
    private var preparedId = ""
    private var pal = intArrayOf(Color.WHITE, Color.WHITE, Color.WHITE, Color.WHITE)
    private var bg: Shader? = null
    private var liquid: Shader? = null
    private var fire: Shader? = null
    private var fireCore: Shader? = null
    private var sweep: Shader? = null
    private var jelly: Shader? = null
    private var petal: Shader? = null
    private var planet: Shader? = null
    private var visor: Shader? = null
    private var sand: Shader? = null
    private var orb: Shader? = null

    /** 0 = हल्की (बैटरी सेवर / भारी फ़ोन: बाहरी चमक कम), 1 = पूरी */
    var quality = 1

    private fun fract(x: Float) = x - floor(x)
    private fun h(n: Int): Float = fract(sin(n * 12.9898f) * 43758.547f)
    private fun lighten(c: Int, f: Float = 0.6f) = Color.rgb(
        (Color.red(c) + (255 - Color.red(c)) * f).toInt(), (Color.green(c) + (255 - Color.green(c)) * f).toInt(),
        (Color.blue(c) + (255 - Color.blue(c)) * f).toInt())
    private fun withA(c: Int, a: Int) = Color.argb(a.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

    /** नियॉन रेखा: बाहर फीकी चौड़ी चमक, फिर रंग, बीच में सफ़ेद-सी पतली लौ */
    fun neon(c: Canvas, p: Path, color: Int, w: Float, a: Float = 1f) {
        val al = a.coerceIn(0f, 1f)
        if (al <= 0.01f) return
        st.shader = null
        if (quality > 0) { st.color = color; st.alpha = (al * 26).toInt(); st.strokeWidth = w * 6f; c.drawPath(p, st) }
        st.color = color; st.alpha = (al * 80).toInt(); st.strokeWidth = w * 2.6f; c.drawPath(p, st)
        st.color = color; st.alpha = (al * 235).toInt(); st.strokeWidth = w; c.drawPath(p, st)
        st.color = lighten(color); st.alpha = (al * 210).toInt(); st.strokeWidth = w * 0.4f; c.drawPath(p, st)
    }

    private fun prepare(id: String, R: Float, palette: IntArray) {
        if (R == preparedR && id == preparedId) return
        preparedR = R; preparedId = id; pal = palette
        val p0 = pal[0]; val p1 = pal[1 % pal.size]; val p2 = pal[2 % pal.size]; val p3 = pal[3 % pal.size]
        bg = RadialGradient(0f, 0f, R, intArrayOf(withA(p0, 70), withA(p1, 26), Color.TRANSPARENT), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        liquid = LinearGradient(0f, -0.6f * R, 0f, 0.72f * R, intArrayOf(withA(p2, 235), withA(p1, 220), withA(p3, 235), 0xFF0B2A6B.toInt()), null, Shader.TileMode.CLAMP)
        fire = RadialGradient(0f, 0f, 0.86f * R,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, 0xFFFFF7C2.toInt(), 0xFFFDE047.toInt(), 0xFFF97316.toInt(), 0xFFDC2626.toInt(), 0x00DC2626),
            floatArrayOf(0f, 0.55f, 0.6f, 0.66f, 0.76f, 0.88f, 1f), Shader.TileMode.CLAMP)
        fireCore = RadialGradient(0f, 0f, 0.75f * R, intArrayOf(Color.TRANSPARENT, 0x00FFFFFF, 0xFFFFFBEB.toInt(), 0x00FDE047),
            floatArrayOf(0f, 0.62f, 0.72f, 1f), Shader.TileMode.CLAMP)
        sweep = SweepGradient(0f, 0f, intArrayOf(p0, p2, p1, p3, p0), null)
        jelly = RadialGradient(0f, -0.4f * R, 0.6f * R, intArrayOf(withA(lighten(p0, 0.4f), 170), withA(p0, 70), withA(p1, 20), Color.TRANSPARENT),
            floatArrayOf(0f, 0.45f, 0.8f, 1f), Shader.TileMode.CLAMP)
        petal = LinearGradient(0f, 0f, 0f, -0.62f * R, intArrayOf(withA(p0, 240), withA(p1, 230), withA(lighten(p1, 0.55f), 240)), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        val pr = 0.24f * R
        planet = RadialGradient(0.5f * R - pr * 0.35f, -0.55f * R - pr * 0.35f, pr * 1.5f, intArrayOf(0xFFBFE9FF.toInt(), 0xFF3B82F6.toInt(), 0xFF1E1B4B.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        visor = LinearGradient(-0.07f * R, -0.22f * R, 0.07f * R, -0.12f * R, intArrayOf(0xFF1E3A8A.toInt(), 0xFF7C3AED.toInt(), 0xFFFB923C.toInt()), null, Shader.TileMode.CLAMP)
        sand = LinearGradient(0f, -0.7f * R, 0f, 0.72f * R, intArrayOf(lighten(p2, 0.3f), p0, p1), null, Shader.TileMode.CLAMP)
        orb = RadialGradient(0f, 0f, 0.07f * R, intArrayOf(Color.WHITE, p2, Color.TRANSPARENT), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
        petalShape(petalO, 0.62f * R, 0.15f * R); petalShape(petalM, 0.5f * R, 0.12f * R); petalShape(petalI, 0.34f * R, 0.09f * R)
        petalShape(leaf, 0.17f * R, 0.075f * R)
    }

    private fun petalShape(p: Path, len: Float, w: Float) {
        p.reset(); p.moveTo(0f, 0f)
        p.cubicTo(-w, -len * 0.25f, -w * 0.85f, -len * 0.75f, 0f, -len)
        p.cubicTo(w * 0.85f, -len * 0.75f, w, -len * 0.25f, 0f, 0f)
        p.close()
    }

    /** दृश्य बनाओ: (cx, cy) = बीच, R = आधा आकार, t = सेकंड, level = बैटरी 0..1 (-1 = पता नहीं) */
    fun draw(c: Canvas, theme: ChargeTheme, cx: Float, cy: Float, R: Float, t: Float, level: Float) {
        if (R < 4f) return
        prepare(theme.id, R, theme.palette)
        val lv = if (level < 0f) 0.5f else level.coerceIn(0f, 1f)
        c.save(); c.translate(cx, cy)
        fp.shader = bg; fp.alpha = 255; c.drawCircle(0f, 0f, R, fp); fp.shader = null
        when (theme.id) {
            "liquid" -> liquid(c, R, t, lv)
            "nature" -> nature(c, R, t)
            "jelly" -> jelly(c, R, t)
            "fire" -> fire(c, R, t)
            "lotus" -> lotus(c, R, t)
            "space" -> space(c, R, t)
            "hud" -> hud(c, R, t, lv)
            "time" -> time(c, R, t, lv)
            "infinity" -> galaxy(c, R, t)
            else -> plasma(c, R, t)
        }
        c.restore()
    }

    // ---------------------------------------------------------------- 1. Cosmic: बिजली की अंगूठी
    private fun plasma(c: Canvas, R: Float, t: Float) {
        val w = R * 0.011f
        for (j in 0 until 6) {
            path.reset()
            val dir = if (j % 2 == 0) 1f else -1f
            for (s in 0..120) {
                val a = s / 120f * TAU
                val r = 0.62f + 0.045f * sin(a * 3f + t * 1.3f * dir + j) + 0.028f * sin(a * 7f - t * 2.1f + j * 1.7f) + 0.014f * sin(a * 13f + t * 3.3f + j)
                val x = cos(a) * r * R; val y = sin(a) * r * R
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            neon(c, path, pal[j % pal.size], w * (if (j < 2) 1.4f else 0.8f), 0.55f + 0.25f * sin(t * 1.7f + j))
        }
        // झिलमिलाती बिजली की लकीरें
        for (k in 0 until 4) {
            val f = t * 2.5f + k * 0.37f
            if (fract(f) > 0.45f) continue
            val seed = floor(f).toInt() * 7 + k * 131
            val base = h(seed) * TAU
            path.reset()
            for (j in 0..6) {
                val r = (0.5f + j * 0.05f) * R; val a = base + (h(seed + j) - 0.5f) * 0.16f
                if (j == 0) path.moveTo(cos(a) * r, sin(a) * r) else path.lineTo(cos(a) * r, sin(a) * r)
            }
            neon(c, path, pal[3 % pal.size], w * 0.7f, 1f - fract(f) / 0.45f)
        }
        path.reset(); path.addCircle(0f, 0f, 0.47f * R, Path.Direction.CW)
        neon(c, path, pal[1 % pal.size], w * 0.5f, 0.25f)
    }

    // ---------------------------------------------------------------- 2. काँच की बैटरी + तरल
    private fun liquid(c: Canvas, R: Float, t: Float, lv: Float) {
        val L = -0.36f * R; val Rt = 0.36f * R; val T = -0.6f * R; val B = 0.72f * R; val rr = 0.1f * R
        // नीचे चमकता मंच (फैलती लहरें)
        for (k in 0 until 3) {
            val ph = fract(t * 0.35f + k / 3f)
            oval.set(-(0.42f + ph * 0.4f) * R, B + 0.06f * R - (0.05f + ph * 0.05f) * R, (0.42f + ph * 0.4f) * R, B + 0.06f * R + (0.05f + ph * 0.05f) * R)
            path.reset(); path.addOval(oval, Path.Direction.CW)
            neon(c, path, pal[2 % pal.size], R * 0.008f, (1f - ph) * 0.8f)
        }
        // तरल (असली % तक)
        clip.reset(); oval.set(L + 0.02f * R, T + 0.02f * R, Rt - 0.02f * R, B - 0.02f * R); clip.addRoundRect(oval, rr, rr, Path.Direction.CW)
        c.save(); c.clipPath(clip)
        val surf = B - (B - T) * lv
        for (layer in 0..1) {
            path.reset(); path.moveTo(L, B)
            for (s in 0..40) {
                val x = L + (Rt - L) * s / 40f
                val y = surf + R * (0.022f * sin(x / R * 9f + t * (2.4f + layer)) + 0.012f * sin(x / R * 17f - t * 3.1f + layer * 2f))
                path.lineTo(x, y)
            }
            path.lineTo(Rt, B); path.close()
            fp.shader = liquid; fp.alpha = if (layer == 0) 120 else 230; c.drawPath(path, fp)
        }
        fp.shader = null
        // उठते बुलबुले (छल्ले)
        sp.strokeWidth = R * 0.006f
        for (k in 0 until 9) {
            val ph = fract(t * (0.18f + 0.1f * h(k)) + h(k + 40))
            val y = B - ph * (B - surf); if (y < surf + 0.02f * R) continue
            val x = L + (0.12f + 0.76f * h(k + 9)) * (Rt - L) + 0.02f * R * sin(t * 2f + k)
            sp.color = lighten(pal[2 % pal.size], 0.5f); sp.alpha = (200 * (1f - ph * 0.6f)).toInt()
            c.drawCircle(x, y, R * (0.012f + 0.012f * h(k + 3)), sp)
        }
        c.restore()
        // काँच का ढाँचा + टोपा + चमक
        path.reset(); oval.set(L, T, Rt, B); path.addRoundRect(oval, rr, rr, Path.Direction.CW)
        neon(c, path, pal[1 % pal.size], R * 0.012f, 0.9f)
        path.reset(); oval.set(-0.15f * R, T - 0.12f * R, 0.15f * R, T); path.addRoundRect(oval, 0.03f * R, 0.03f * R, Path.Direction.CW)
        neon(c, path, pal[0], R * 0.01f, 0.9f)
        path.reset(); path.moveTo(L + 0.07f * R, T + 0.1f * R); path.lineTo(L + 0.07f * R, B - 0.14f * R)
        st.shader = null; st.color = Color.WHITE; st.alpha = 50; st.strokeWidth = 0.04f * R; c.drawPath(path, st)
    }

    // ---------------------------------------------------------------- 3. हरी अंगूठी + पौधा
    private fun nature(c: Canvas, R: Float, t: Float) {
        for (k in 0 until 3) {                       // नीचे पानी की लहरें
            val ph = fract(t * 0.3f + k / 3f)
            oval.set(-(0.3f + ph * 0.55f) * R, 0.84f * R - 0.05f * R * (1f + ph), (0.3f + ph * 0.55f) * R, 0.84f * R + 0.05f * R * (1f + ph))
            path.reset(); path.addOval(oval, Path.Direction.CW)
            neon(c, path, pal[2 % pal.size], R * 0.006f, (1f - ph) * 0.6f)
        }
        mx.setRotate(t * 40f); sweep?.setLocalMatrix(mx)
        val w = R * 0.05f
        st.shader = sweep
        if (quality > 0) { st.alpha = 40; st.strokeWidth = w * 3.2f; c.drawCircle(0f, 0f, 0.6f * R, st) }
        st.alpha = 110; st.strokeWidth = w * 1.6f; c.drawCircle(0f, 0f, 0.6f * R, st)
        st.alpha = 255; st.strokeWidth = w; c.drawCircle(0f, 0f, 0.6f * R, st)
        st.shader = null
        path.reset(); path.addCircle(0f, 0f, 0.6f * R, Path.Direction.CW)
        neon(c, path, lighten(pal[2 % pal.size], 0.4f), w * 0.18f, 0.8f)
        // पौधा
        val sway = sin(t * 1.1f)
        val topX = sway * 0.03f * R; val topY = -0.9f * R
        path.reset(); path.moveTo(0f, -0.64f * R); path.quadTo(sway * 0.06f * R, -0.78f * R, topX, topY)
        neon(c, path, pal[0], R * 0.014f, 0.95f)
        for (si in 0..1) {
            val side = if (si == 0) -1f else 1f
            c.save(); c.translate(topX * 0.6f, -0.8f * R); c.rotate(side * (55f + 8f * sway))
            fp.shader = null; fp.color = withA(pal[1 % pal.size], 220); c.drawPath(leaf, fp)
            neon(c, leaf, pal[2 % pal.size], R * 0.007f, 0.9f)
            c.restore()
        }
    }

    // ---------------------------------------------------------------- 4. जेलीफ़िश
    private fun jelly(c: Canvas, R: Float, t: Float) {
        val bob = 0.04f * R * sin(t * 0.9f); val pulse = 1f + 0.08f * sin(t * 1.8f)
        val bw = 0.46f * R * pulse; val by = -0.22f * R + bob; val bh = 0.42f * R * (2f - pulse)
        // रेशे
        for (k in 0 until 9) {
            val x0 = -bw * 0.85f + bw * 1.7f * k / 8f
            path.reset(); path.moveTo(x0, by)
            for (s in 1..24) {
                val f = s / 24f
                path.lineTo(x0 * (1f - 0.3f * f) + 0.07f * R * f * sin(f * 7f - t * 2.6f + k * 0.8f), by + f * (0.95f * R - by))
            }
            neon(c, path, pal[k % 2 + 1], R * (if (k % 2 == 0) 0.008f else 0.005f), 0.5f)
        }
        // गुंबद
        path.reset(); path.moveTo(-bw, by)
        path.cubicTo(-bw, by - bh * 1.3f, bw, by - bh * 1.3f, bw, by)
        for (i in 0 until 6) {
            val x1 = bw - 2f * bw * (i + 1) / 6f; val xm = (bw - 2f * bw * i / 6f + x1) / 2f
            path.quadTo(xm, by + 0.06f * R * (1f + 0.3f * sin(t * 3f + i)), x1, by)
        }
        path.close()
        mx.setTranslate(0f, bob); jelly?.setLocalMatrix(mx)
        fp.shader = jelly; fp.alpha = 255; c.drawPath(path, fp); fp.shader = null
        neon(c, path, pal[0], R * 0.012f, 0.9f)
        for (k in 0 until 4) {                       // गुंबद के अंदर की धारियाँ
            val x = -bw * 0.6f + bw * 1.2f * k / 3f
            path2.reset(); path2.moveTo(x * 0.3f, by - bh * 0.9f); path2.quadTo(x * 0.9f, by - bh * 0.5f, x, by)
            neon(c, path2, pal[3 % pal.size], R * 0.005f, 0.45f)
        }
        sp.strokeWidth = R * 0.005f
        for (k in 0 until 6) {
            val ph = fract(t * 0.08f + h(k + 70)); val x = (h(k + 80) * 2f - 1f) * 0.85f * R
            sp.color = pal[3 % pal.size]; sp.alpha = (sin(ph * PI) * 150).toInt()
            c.drawCircle(x, 0.95f * R - ph * 1.9f * R, R * 0.012f, sp)
        }
    }

    // ---------------------------------------------------------------- 5. आग की अंगूठी
    private fun firePath(R: Float, t: Float, amp: Float, inner: Float, seed: Float) {
        path.reset()
        for (s in 0..180) {
            val a = s / 180f * TAU
            val f1 = max(0f, sin(a * 9f + t * 2.3f + seed)); val f2 = max(0f, sin(a * 14f - t * 3.1f + 1f + seed))
            val fl = (0.11f * f1 * f1 + 0.07f * f2 * f2 + 0.025f * sin(a * 23f + t * 5f)) * amp
            val r = (0.64f + fl) * R
            if (s == 0) path.moveTo(cos(a) * r, sin(a) * r) else path.lineTo(cos(a) * r, sin(a) * r)
        }
        path.close()
        path.addCircle(0f, 0f, inner * R, Path.Direction.CCW)
        path.fillType = Path.FillType.EVEN_ODD
    }

    private fun fire(c: Canvas, R: Float, t: Float) {
        firePath(R, t, 1.4f, 0.5f, 0f)
        fp.shader = fire; fp.alpha = 150; c.drawPath(path, fp)
        firePath(R, t * 1.3f, 1f, 0.52f, 2.1f)
        fp.alpha = 255; c.drawPath(path, fp)
        firePath(R, t * 1.7f, 0.45f, 0.54f, 4.2f)
        fp.shader = fireCore; c.drawPath(path, fp); fp.shader = null
        path.fillType = Path.FillType.WINDING
        path.reset(); path.addCircle(0f, 0f, 0.555f * R, Path.Direction.CW)
        neon(c, path, 0xFFFDE047.toInt(), R * 0.008f, 0.7f)
        st.shader = null; st.strokeWidth = R * 0.006f
        for (k in 0 until 8) {                       // उड़ती चिंगारियाँ (छोटी लकीरें)
            val ph = fract(t * 0.6f + h(k + 11)); val a = h(k + 21) * TAU + t * 0.2f
            val r0 = (0.72f + ph * 0.25f) * R
            st.color = 0xFFFDBA74.toInt(); st.alpha = ((1f - ph) * 220).toInt()
            c.drawLine(cos(a) * r0, sin(a) * r0, cos(a) * (r0 + 0.03f * R), sin(a) * (r0 + 0.03f * R), st)
        }
    }

    // ---------------------------------------------------------------- 6. कमल
    private fun lotus(c: Canvas, R: Float, t: Float) {
        val baseY = 0.12f * R
        for (k in 0 until 3) {                       // पानी की लहरें
            val ph = fract(t * 0.25f + k / 3f)
            oval.set(-(0.25f + ph * 0.65f) * R, baseY + 0.06f * R - 0.06f * R * (1f + ph), (0.25f + ph * 0.65f) * R, baseY + 0.06f * R + 0.06f * R * (1f + ph))
            path.reset(); path.addOval(oval, Path.Direction.CW)
            neon(c, path, pal[2 % pal.size], R * 0.006f, (1f - ph) * 0.7f)
        }
        val open = 0.85f + 0.15f * sin(t * 0.6f)
        c.save(); c.translate(0f, baseY)
        drawPetals(c, petalO, 7, 78f * open, 0.85f, R)
        drawPetals(c, petalM, 5, 52f * open, 0.92f, R)
        drawPetals(c, petalI, 3, 22f * open, 1f, R)
        c.restore()
    }

    private fun drawPetals(c: Canvas, p: Path, n: Int, spread: Float, a: Float, R: Float) {
        for (i in 0 until n) {
            val ang = if (n == 1) 0f else -spread + 2f * spread * i / (n - 1)
            c.save(); c.rotate(ang)
            fp.shader = petal; fp.alpha = (a * 215).toInt(); c.drawPath(p, fp); fp.shader = null
            neon(c, p, lighten(pal[1 % pal.size], 0.5f), R * 0.006f, a * 0.85f)
            c.restore()
        }
    }

    // ---------------------------------------------------------------- 7. अंतरिक्ष यात्री
    private fun space(c: Canvas, R: Float, t: Float) {
        st.shader = null
        for (k in 0 until 34) {                      // टिमटिमाते तारे (4 नोक वाली चमक)
            val x = (fract(h(k) - t * 0.004f) * 2f - 1f) * R; val y = (h(k + 50) * 2f - 1f) * R
            val tw = 0.5f + 0.5f * sin(t * (1f + 2f * h(k + 90)) + k)
            val s = R * (0.008f + 0.014f * h(k + 7)) * (0.6f + 0.4f * tw)
            st.color = Color.WHITE; st.alpha = (60 + 180 * tw).toInt(); st.strokeWidth = R * 0.004f
            c.drawLine(x - s, y, x + s, y, st); c.drawLine(x, y - s, x, y + s, st)
        }
        val pcx = 0.5f * R; val pcy = -0.55f * R; val pr = 0.24f * R
        c.save(); c.translate(pcx, pcy); c.rotate(-18f)
        oval.set(-pr * 1.9f, -pr * 0.42f, pr * 1.9f, pr * 0.42f)
        path.reset(); path.addArc(oval, 180f, 180f); neon(c, path, pal[1 % pal.size], R * 0.008f, 0.5f)
        c.restore()
        fp.shader = planet; fp.alpha = 255; c.drawCircle(pcx, pcy, pr, fp); fp.shader = null
        c.save(); c.translate(pcx, pcy); c.rotate(-18f)
        path.reset(); path.addArc(oval, 0f, 180f); neon(c, path, pal[1 % pal.size], R * 0.01f, 0.9f)
        c.restore()
        // अंतरिक्ष यात्री (धीरे तैरता)
        val ax = -0.22f * R + 0.02f * R * sin(t * 0.5f); val ay = -0.02f * R + 0.05f * R * sin(t * 0.7f)
        c.save(); c.translate(ax, ay); c.rotate(12f * sin(t * 0.3f)); c.scale(1.35f, 1.35f)
        val wave = 0.03f * R * sin(t * 1.4f)
        fp.color = 0xFF94A3B8.toInt()
        oval.set(-0.16f * R, -0.12f * R, 0.1f * R, 0.16f * R); c.drawRoundRect(oval, 0.04f * R, 0.04f * R, fp)
        sp.color = 0xFFE5E7EB.toInt(); sp.alpha = 255; sp.strokeWidth = 0.055f * R
        c.drawLine(-0.1f * R, -0.04f * R, -0.2f * R, 0.06f * R + wave, sp)
        c.drawLine(0.1f * R, -0.04f * R, 0.21f * R, -0.1f * R - wave, sp)
        c.drawLine(-0.05f * R, 0.16f * R, -0.08f * R, 0.32f * R, sp)
        c.drawLine(0.05f * R, 0.16f * R, 0.1f * R, 0.3f * R + wave * 0.5f, sp)
        fp.color = 0xFFF1F5F9.toInt()
        oval.set(-0.11f * R, -0.08f * R, 0.11f * R, 0.18f * R); c.drawRoundRect(oval, 0.05f * R, 0.05f * R, fp)
        c.drawCircle(0f, -0.17f * R, 0.11f * R, fp)
        fp.shader = visor; oval.set(-0.075f * R, -0.22f * R, 0.075f * R, -0.12f * R); c.drawOval(oval, fp); fp.shader = null
        path.reset(); path.addCircle(0f, -0.17f * R, 0.11f * R, Path.Direction.CW)
        neon(c, path, pal[2 % pal.size], R * 0.005f, 0.6f)
        c.save(); c.translate(0.25f * R, -0.14f * R - wave)
        val pulse = 1f + 0.15f * sin(t * 2.2f); c.scale(pulse, pulse)
        fp.shader = orb; c.drawCircle(0f, 0f, 0.07f * R, fp); fp.shader = null
        c.restore()
        c.restore()
    }

    // ---------------------------------------------------------------- 8. टेक अंगूठियाँ
    private fun hud(c: Canvas, R: Float, t: Float, lv: Float) {
        val w = R * 0.012f
        for (k in 0 until 4) {                       // बाहर 4 घूमते टुकड़े
            val r = 0.8f * R; oval.set(-r, -r, r, r)
            path.reset(); path.addArc(oval, t * 30f + k * 90f, 58f); neon(c, path, pal[0], w, 0.85f)
        }
        val r2 = 0.88f * R; oval.set(-r2, -r2, r2, r2)
        for (k in 0 until 2) { path.reset(); path.addArc(oval, -t * 45f + k * 180f, 24f); neon(c, path, pal[2 % pal.size], w * 0.6f, 0.7f) }
        path.reset()                                 // घूमती घड़ी जैसी लकीरें
        val rot = -t * 0.25f
        for (k in 0 until 72) {
            val a = rot + k / 72f * TAU; val l = if (k % 6 == 0) 0.06f else 0.03f
            path.moveTo(cos(a) * 0.7f * R, sin(a) * 0.7f * R); path.lineTo(cos(a) * (0.7f - l) * R, sin(a) * (0.7f - l) * R)
        }
        neon(c, path, pal[1 % pal.size], w * 0.35f, 0.6f)
        val r3 = 0.56f * R; oval.set(-r3, -r3, r3, r3)
        path.reset(); path.addCircle(0f, 0f, r3, Path.Direction.CW); neon(c, path, pal[3 % pal.size], w * 1.4f, 0.15f)
        path.reset(); path.addArc(oval, -90f, 360f * lv.coerceAtLeast(0.01f)); neon(c, path, pal[2 % pal.size], w * 1.4f, 1f)
        val r4 = 0.48f * R; oval.set(-r4, -r4, r4, r4)
        for (k in 0 until 12) { path.reset(); path.addArc(oval, t * 20f + k * 30f, 14f); neon(c, path, pal[0], w * 0.4f, 0.5f) }
    }

    // ---------------------------------------------------------------- 9. रेत-घड़ी
    private fun hw(y: Float): Float {
        val s = (abs(y) / 0.72f).coerceIn(0f, 1f)
        return 0.045f + 0.4f * (1f - (1f - s) * (1f - s)).pow(0.9f)
    }

    private fun time(c: Canvas, R: Float, t: Float, lv: Float) {
        val top = -0.72f; val bot = 0.72f
        clip.reset()
        for (s in 0..40) { val y = top + (bot - top) * s / 40f; if (s == 0) clip.moveTo(-hw(y) * R, y * R) else clip.lineTo(-hw(y) * R, y * R) }
        for (s in 40 downTo 0) { val y = top + (bot - top) * s / 40f; clip.lineTo(hw(y) * R, y * R) }
        clip.close()
        val remain = 1f - lv
        c.save(); c.clipPath(clip)
        fp.shader = sand; fp.alpha = 235
        if (remain > 0.01f) c.drawRect(-0.5f * R, -0.7f * R * remain, 0.5f * R, -0.01f * R, fp)
        val yb = 0.72f - 0.7f * lv
        if (lv > 0.01f) {
            path.reset(); path.moveTo(-0.5f * R, bot * R); path.lineTo(-0.5f * R, (yb + 0.06f) * R)
            path.quadTo(0f, (yb - 0.06f) * R, 0.5f * R, (yb + 0.06f) * R); path.lineTo(0.5f * R, bot * R); path.close()
            c.drawPath(path, fp)
        }
        fp.shader = null
        if (remain > 0.01f && lv < 0.995f) {        // गिरती धार
            st.shader = null; st.color = lighten(pal[2 % pal.size], 0.5f); st.alpha = 170; st.strokeWidth = R * 0.008f
            c.drawLine(0f, 0f, 0f, (yb - 0.05f) * R, st)
            st.alpha = 255; st.strokeWidth = R * 0.012f
            for (k in 0 until 4) {
                val ph = fract(t * 1.4f + k / 4f); val y = ph * (yb - 0.05f) * R
                c.drawLine(0f, y, 0f, y + 0.04f * R, st)
            }
        }
        c.restore()
        neon(c, clip, pal[0], R * 0.011f, 0.95f)
        for (yi in 0..1) {
            val y = if (yi == 0) top - 0.05f else bot + 0.05f
            path.reset(); oval.set(-0.52f * R, (y - 0.035f) * R, 0.52f * R, (y + 0.035f) * R); path.addRoundRect(oval, 0.03f * R, 0.03f * R, Path.Direction.CW)
            neon(c, path, pal[1 % pal.size], R * 0.012f, 0.9f)
        }
        for (xi in 0..1) {
            val x = if (xi == 0) -0.47f else 0.47f
            path.reset(); path.moveTo(x * R, (top - 0.02f) * R); path.lineTo(x * R, (bot + 0.02f) * R)
            neon(c, path, pal[3 % pal.size], R * 0.006f, 0.55f + 0.2f * sin(t * 1.5f + x))
        }
    }

    // ---------------------------------------------------------------- 10. सर्पिल ऊर्जा
    private fun galaxy(c: Canvas, R: Float, t: Float) {
        val tiers = 6
        for (arm in 0 until 3) {
            for (tier in 0 until tiers) {
                path.reset()
                val s0 = tier / tiers.toFloat(); val s1 = (tier + 1) / tiers.toFloat()
                for (q in 0..10) {
                    val s = s0 + (s1 - s0) * q / 10f
                    val r = (0.5f + s * 0.45f) * R
                    val a = arm * (TAU / 3f) + t * 0.5f + s * 3.4f
                    if (q == 0) path.moveTo(cos(a) * r, sin(a) * r) else path.lineTo(cos(a) * r, sin(a) * r)
                }
                neon(c, path, pal[arm % pal.size], R * 0.016f * (1f - s0 * 0.7f), 0.95f * (1f - s0))
            }
        }
        for (arm in 0 until 3) {                     // पतली दूसरी भुजाएँ
            path.reset()
            for (q in 0..30) {
                val s = q / 30f; val r = (0.48f + s * 0.4f) * R
                val a = arm * (TAU / 3f) + PI / 3f + t * 0.5f + s * 3.4f
                if (q == 0) path.moveTo(cos(a) * r, sin(a) * r) else path.lineTo(cos(a) * r, sin(a) * r)
            }
            neon(c, path, pal[3 % pal.size], R * 0.005f, 0.45f)
        }
        path.reset(); path.addCircle(0f, 0f, 0.46f * R, Path.Direction.CW)
        neon(c, path, pal[2 % pal.size], R * 0.008f, 0.55f + 0.2f * sin(t * 2f))
    }

    companion object {
        const val TAU = 6.2831855f
        const val PI = 3.1415927f
    }
}
