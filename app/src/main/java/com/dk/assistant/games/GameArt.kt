package com.dk.assistant.games

import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.dk.assistant.ui.NeonTheme
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 27 दिसंबर 2026 (मालिक: "गोटियाँ असली लूडो जैसी 3D - ऊपर गोल सिर, नीचे चौड़ा आधार, छाया; असली जैसा बिंदियों वाला पासा
 * जो 3D में घूमे; साँप असली जैसे - सिर, आँखें, जीभ, धारीदार शरीर, पतली पूँछ; सीढ़ियाँ लकड़ी की - दो डंडे, बीच की पट्टियाँ").
 * सिर्फ़ Canvas पर चित्र (कोई चित्र-फ़ाइल नहीं).
 */
object GameArt {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    fun lighter(c: Int, f: Float) = NeonTheme.mix(c, 0xFFFFFFFF.toInt(), f)
    fun darker(c: Int, f: Float) = NeonTheme.mix(c, 0xFF000000.toInt(), f)

    /**
     * गोटी: नीचे ज़मीन पर छाया, चौड़ा आधार, ऊपर पतली गर्दन और गोल सिर. ([x], [y]) = खाने का बीच, [r] = आधा चौड़ापन.
     */
    fun pawn(cv: Canvas, x: Float, y: Float, r: Float, color: Int, lift: Float = 0f) {
        val baseY = y + r * 0.55f
        // ज़मीन की छाया (उछलने पर छोटी और हल्की)
        p.shader = null; p.style = Paint.Style.FILL
        p.color = NeonTheme.alpha(0xFF000000.toInt(), (0x55 * (1f - lift * 0.5f)).toInt())
        cv.drawOval(RectF(x - r * 0.95f, baseY - r * 0.22f + r * 0.08f, x + r * 0.95f, baseY + r * 0.3f + r * 0.08f), p)
        cv.save(); cv.translate(0f, -lift * r * 0.9f)
        p.color = 0xFF000000.toInt()   // shader वाले हिस्से पूरे गाढ़े (छाया की हल्की alpha न लगे)
        // आधार (चपटा, चौड़ा)
        p.shader = LinearGradient(x - r, 0f, x + r, 0f, intArrayOf(lighter(color, 0.25f), color, darker(color, 0.35f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        cv.drawOval(RectF(x - r * 0.9f, baseY - r * 0.3f, x + r * 0.9f, baseY + r * 0.22f), p)
        // शरीर: आधार से गर्दन तक पतला होता
        path.reset()
        path.moveTo(x - r * 0.72f, baseY - r * 0.08f)
        path.cubicTo(x - r * 0.55f, y - r * 0.05f, x - r * 0.22f, y - r * 0.2f, x - r * 0.2f, y - r * 0.42f)
        path.lineTo(x + r * 0.2f, y - r * 0.42f)
        path.cubicTo(x + r * 0.22f, y - r * 0.2f, x + r * 0.55f, y - r * 0.05f, x + r * 0.72f, baseY - r * 0.08f)
        path.close()
        cv.drawPath(path, p)
        // गर्दन का छल्ला
        p.shader = LinearGradient(x - r * 0.4f, 0f, x + r * 0.4f, 0f, intArrayOf(lighter(color, 0.35f), darker(color, 0.3f)), null, Shader.TileMode.CLAMP)
        cv.drawOval(RectF(x - r * 0.38f, y - r * 0.52f, x + r * 0.38f, y - r * 0.36f), p)
        // गोल सिर + ऊपर चमक
        val hy = y - r * 0.82f; val hr = r * 0.42f
        p.shader = RadialGradient(x - hr * 0.35f, hy - hr * 0.4f, hr * 1.4f, intArrayOf(lighter(color, 0.55f), color, darker(color, 0.4f)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        cv.drawCircle(x, hy, hr, p)
        p.shader = null
        p.color = NeonTheme.alpha(0xFFFFFFFF.toInt(), 0xAA)
        cv.drawCircle(x - hr * 0.35f, hy - hr * 0.38f, hr * 0.22f, p)
        cv.restore()
    }

    /** एक खाने में कई गोटियाँ: थोड़ी अलग-अलग (गोल घेरे में), आकार ज़रा छोटा */
    fun spread(n: Int, i: Int, cell: Float): Triple<Float, Float, Float> {
        if (n <= 1) return Triple(0f, 0f, 1f)
        val a = -PI / 2 + 2 * PI * i / n + PI / 4
        val d = cell * (if (n == 2) 0.2f else 0.24f)
        return Triple((cos(a) * d).toFloat(), (sin(a) * d * 0.8f).toFloat(), if (n == 2) 0.78f else 0.66f)
    }

    /** पाँच कोनों वाला तारा (सुरक्षित खाना) */
    fun star(cv: Canvas, cx: Float, cy: Float, r: Float, fill: Int, edge: Int) {
        path.reset()
        for (i in 0 until 10) {
            val rr = if (i % 2 == 0) r else r * 0.45f
            val a = -PI / 2 + i * PI / 5
            val x = cx + (cos(a) * rr).toFloat(); val y = cy + (sin(a) * rr).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        p.shader = null; p.style = Paint.Style.FILL; p.color = fill; cv.drawPath(path, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.12f; p.strokeJoin = Paint.Join.ROUND; p.color = edge; cv.drawPath(path, p)
        p.style = Paint.Style.FILL
    }

    // ------------------------------------------------------------------ पासा

    private val cam = Camera()
    private val mx = Matrix()
    private val pts = FloatArray(8)

    /**
     * 3D पासा: [value] सामने, [ax] / [ay] = घुमाव (डिग्री). छह चेहरे, जो कैमरे की ओर हैं वही बनते हैं; रोशनी चेहरे के झुकाव से.
     * (cx, cy) बीच, [size] = किनारे की लंबाई.
     */
    fun dice(cv: Canvas, cx: Float, cy: Float, size: Float, value: Int, ax: Float, ay: Float, az: Float = 0f) {
        val v = value.coerceIn(1, 6)
        // सामने v, पीछे 7-v; बाकी दो जोड़ी
        val others = (1..6).filter { it != v && it != 7 - v }
        val right = others[0]; val top = others.first { it != right && it != 7 - right }
        val faces = listOf(
            Triple(v, 0f, 0f), Triple(7 - v, 0f, 180f),
            Triple(right, 0f, -90f), Triple(7 - right, 0f, 90f),
            Triple(top, -90f, 0f), Triple(7 - top, 90f, 0f))
        val h = size / 2
        // छाया
        p.shader = null; p.style = Paint.Style.FILL; p.color = 0x40000000
        cv.drawOval(RectF(cx - h * 1.05f, cy + h * 0.85f, cx + h * 1.05f, cy + h * 1.3f), p)
        for ((n, fx, fy) in faces) {
            cam.save()
            cam.rotateZ(az); cam.rotateX(ax); cam.rotateY(ay)
            cam.rotateX(fx); cam.rotateY(fy)
            cam.translate(0f, 0f, -h)
            cam.getMatrix(mx); cam.restore()
            mx.postTranslate(cx, cy)
            pts[0] = -h; pts[1] = -h; pts[2] = h; pts[3] = -h; pts[4] = h; pts[5] = h; pts[6] = -h; pts[7] = h
            mx.mapPoints(pts)
            val area = ((pts[2] - pts[0]) * (pts[5] - pts[1]) - (pts[4] - pts[0]) * (pts[3] - pts[1]))
            if (area <= 0f) continue            // पीठ वाला चेहरा
            val light = (area / (size * size)).coerceIn(0f, 1f)
            cv.save(); cv.concat(mx)
            face(cv, h, n, 0.72f + 0.28f * light)
            cv.restore()
        }
    }

    private fun face(cv: Canvas, h: Float, n: Int, light: Float) {
        val base = NeonTheme.mix(0xFF9AA3B2.toInt(), 0xFFFFFFFF.toInt(), light)
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(-h, -h, h, h, lighter(base, 0.2f), darker(base, 0.06f), Shader.TileMode.CLAMP)
        cv.drawRoundRect(RectF(-h, -h, h, h), h * 0.32f, h * 0.32f, p)
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = h * 0.04f; p.color = darker(base, 0.18f)
        cv.drawRoundRect(RectF(-h, -h, h, h), h * 0.32f, h * 0.32f, p)
        p.style = Paint.Style.FILL
        val pip = h * 0.19f; val o = h * 0.5f
        val spots = when (n) {
            1 -> listOf(0f to 0f)
            2 -> listOf(-o to -o, o to o)
            3 -> listOf(-o to -o, 0f to 0f, o to o)
            4 -> listOf(-o to -o, o to -o, -o to o, o to o)
            5 -> listOf(-o to -o, o to -o, 0f to 0f, -o to o, o to o)
            else -> listOf(-o to -o, o to -o, -o to 0f, o to 0f, -o to o, o to o)
        }
        val ink = if (n == 1) 0xFFD32F2F.toInt() else 0xFF1E2330.toInt()
        for ((x, y) in spots) {
            p.shader = RadialGradient(x - pip * 0.3f, y - pip * 0.3f, pip * 1.3f, darker(ink, 0.1f), lighter(ink, 0.25f), Shader.TileMode.CLAMP)
            cv.drawCircle(x, y, if (n == 1) pip * 1.35f else pip, p)
        }
        p.shader = null
    }

    // ------------------------------------------------------------------ साँप / सीढ़ी

    /** साँप का रास्ता: मुँह (x1,y1) से पूँछ (x2,y2) तक लहराता. t 0..1 */
    fun snakePoint(x1: Float, y1: Float, x2: Float, y2: Float, t: Float, wave: Float): Pair<Float, Float> {
        val dx = x2 - x1; val dy = y2 - y1; val len = hypot(dx, dy).coerceAtLeast(1f)
        val nx = -dy / len; val ny = dx / len
        val w = sin(t * PI * 3).toFloat() * wave * (1f - t * 0.4f)
        return (x1 + dx * t + nx * w) to (y1 + dy * t + ny * w)
    }

    fun snake(cv: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, cell: Float, color: Int) {
        val steps = 46
        val wave = cell * 0.45f
        val head = cell * 0.2f
        val dark = darker(color, 0.4f); val belly = lighter(color, 0.35f)
        p.shader = null; p.style = Paint.Style.FILL
        // छाया
        for (i in steps downTo 0) {
            val t = i / steps.toFloat()
            val (x, y) = snakePoint(x1, y1, x2, y2, t, wave)
            val r = head * (1f - 0.82f * t) * 0.92f
            p.color = 0x30000000; cv.drawCircle(x + cell * 0.04f, y + cell * 0.06f, r, p)
        }
        // शरीर (पूँछ से सिर की ओर) - धारियाँ
        for (i in steps downTo 1) {
            val t = i / steps.toFloat()
            val (x, y) = snakePoint(x1, y1, x2, y2, t, wave)
            val r = head * (1f - 0.82f * t) * 0.92f
            p.color = dark; cv.drawCircle(x, y, r * 1.08f, p)
            p.color = if ((i / 3) % 2 == 0) color else belly
            cv.drawCircle(x, y, r, p)
        }
        // सिर
        val (hx, hy) = snakePoint(x1, y1, x2, y2, 0f, wave)
        val (nx2, ny2) = snakePoint(x1, y1, x2, y2, 0.04f, wave)
        val ang = Math.toDegrees(atan2((hy - ny2).toDouble(), (hx - nx2).toDouble())).toFloat()
        cv.save(); cv.translate(hx, hy); cv.rotate(ang)
        // जीभ (दो शाखा)
        p.style = Paint.Style.STROKE; p.strokeWidth = cell * 0.035f; p.strokeCap = Paint.Cap.ROUND; p.color = 0xFFD32F2F.toInt()
        cv.drawLine(head * 1.1f, 0f, head * 1.9f, 0f, p)
        cv.drawLine(head * 1.9f, 0f, head * 2.25f, -head * 0.3f, p)
        cv.drawLine(head * 1.9f, 0f, head * 2.25f, head * 0.3f, p)
        p.style = Paint.Style.FILL
        p.color = dark; cv.drawOval(RectF(-head * 1.05f, -head * 0.95f, head * 1.35f, head * 0.95f), p)
        p.shader = RadialGradient(head * 0.1f, -head * 0.3f, head * 1.4f, lighter(color, 0.3f), color, Shader.TileMode.CLAMP)
        cv.drawOval(RectF(-head * 0.95f, -head * 0.85f, head * 1.25f, head * 0.85f), p)
        p.shader = null
        // आँखें
        for (s in listOf(-1f, 1f)) {
            p.color = 0xFFFFFFFF.toInt(); cv.drawCircle(head * 0.45f, s * head * 0.42f, head * 0.26f, p)
            p.color = 0xFF111111.toInt(); cv.drawCircle(head * 0.55f, s * head * 0.42f, head * 0.13f, p)
        }
        cv.restore()
    }

    /** लकड़ी की सीढ़ी: दो डंडे + बीच की पट्टियाँ, हल्की छाया */
    fun ladder(cv: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, cell: Float) {
        val dx = x2 - x1; val dy = y2 - y1; val len = hypot(dx, dy).coerceAtLeast(1f)
        val ox = -dy / len * cell * 0.2f; val oy = dx / len * cell * 0.2f
        val wood = 0xFFB9783F.toInt(); val woodDark = 0xFF6E4320.toInt(); val rung = 0xFFD7A15F.toInt()
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        val sh = cell * 0.05f
        // छाया
        p.color = 0x33000000; p.strokeWidth = cell * 0.1f
        cv.drawLine(x1 + ox + sh, y1 + oy + sh, x2 + ox + sh, y2 + oy + sh, p); cv.drawLine(x1 - ox + sh, y1 - oy + sh, x2 - ox + sh, y2 - oy + sh, p)
        // पट्टियाँ
        val n = (len / (cell * 0.34f)).toInt().coerceAtLeast(2)
        for (i in 1 until n) {
            val t = i / n.toFloat()
            val cx = x1 + dx * t; val cy = y1 + dy * t
            p.color = woodDark; p.strokeWidth = cell * 0.085f; cv.drawLine(cx + ox, cy + oy, cx - ox, cy - oy, p)
            p.color = rung; p.strokeWidth = cell * 0.055f; cv.drawLine(cx + ox, cy + oy, cx - ox, cy - oy, p)
        }
        // डंडे
        for (s in listOf(1f, -1f)) {
            p.color = woodDark; p.strokeWidth = cell * 0.11f; cv.drawLine(x1 + s * ox, y1 + s * oy, x2 + s * ox, y2 + s * oy, p)
            p.color = wood; p.strokeWidth = cell * 0.075f; cv.drawLine(x1 + s * ox, y1 + s * oy, x2 + s * ox, y2 + s * oy, p)
            p.color = lighter(wood, 0.35f); p.strokeWidth = cell * 0.022f
            cv.drawLine(x1 + s * ox * 1.1f, y1 + s * oy * 1.1f, x2 + s * ox * 1.1f, y2 + s * oy * 1.1f, p)
        }
        p.style = Paint.Style.FILL
    }
}
