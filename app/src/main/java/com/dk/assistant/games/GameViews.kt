package com.dk.assistant.games

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.dk.assistant.ui.ClayTheme
import com.dk.assistant.ui.NeonTheme
import kotlin.math.hypot
import kotlin.math.min

/** 27 दिसंबर 2026: Game Hub के बोर्ड (Canvas). रंग [ClayTheme] से - थीम के साथ बदलें; खिलाड़ियों के रंग तय. */
object GameColors {
    val SEAT = intArrayOf(0xFFE5484D.toInt(), 0xFF30A46C.toInt(), 0xFFF5B700.toInt(), 0xFF3E7BFA.toInt())
    fun soft(c: Int) = NeonTheme.mix(ClayTheme.t.surface, c, if (ClayTheme.t.light) 0.28f else 0.38f)
}

/** चौकोर बोर्ड */
abstract class SquareBoard(c: Context) : View(c) {
    protected val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val dp = resources.displayMetrics.density
    override fun onMeasure(w: Int, h: Int) {
        val ws = MeasureSpec.getSize(w); val hs = MeasureSpec.getSize(h)
        val s = if (hs == 0) ws else min(ws, hs)
        setMeasuredDimension(s, s)
    }
}

@SuppressLint("ViewConstructor")
class TttView(c: Context, private val onTap: (Int) -> Unit) : SquareBoard(c) {
    var board = IntArray(9)
        set(v) { field = v; invalidate() }
    var enabledTap = true

    override fun onDraw(cv: Canvas) {
        val k = ClayTheme.t
        val s = width / 3f
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 4 * dp; paint.color = k.gray; paint.strokeCap = Paint.Cap.ROUND
        for (i in 1..2) { cv.drawLine(s * i, 8 * dp, s * i, width - 8 * dp, paint); cv.drawLine(8 * dp, s * i, width - 8 * dp, s * i, paint) }
        paint.strokeWidth = 9 * dp
        for (i in 0 until 9) {
            val cx = (i % 3) * s + s / 2; val cy = (i / 3) * s + s / 2; val r = s * 0.28f
            when (board[i]) {
                1 -> { paint.color = GameColors.SEAT[0]; cv.drawLine(cx - r, cy - r, cx + r, cy + r, paint); cv.drawLine(cx + r, cy - r, cx - r, cy + r, paint) }
                2 -> { paint.color = GameColors.SEAT[3]; cv.drawCircle(cx, cy, r, paint) }
            }
        }
        TicTacToe.winLine(board)?.let { l ->
            paint.color = k.accent; paint.strokeWidth = 6 * dp
            fun ctr(i: Int) = ((i % 3) * s + s / 2) to ((i / 3) * s + s / 2)
            val (a, b) = ctr(l[0]); val (x, y) = ctr(l[2])
            cv.drawLine(a, b, x, y, paint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_UP && enabledTap) {
            val s = width / 3f
            val cell = (e.y / s).toInt().coerceIn(0, 2) * 3 + (e.x / s).toInt().coerceIn(0, 2)
            onTap(cell); performClick()
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}

@SuppressLint("ViewConstructor")
class SnakeView(c: Context) : SquareBoard(c) {
    var pos = IntArray(0)
        set(v) { field = v; invalidate() }
    var seats = 0

    override fun onDraw(cv: Canvas) {
        val k = ClayTheme.t
        val s = width / 10f
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        for (n in 1..100) {
            val (row, col) = SnakeLadder.cellRowCol(n)
            val x = col * s; val y = (9 - row) * s
            paint.color = if ((row + col) % 2 == 0) NeonTheme.mix(k.surface, k.accent, 0.10f) else k.surface
            cv.drawRect(x, y, x + s, y + s, paint)
            paint.color = k.gray; paint.textSize = s * 0.26f
            cv.drawText(n.toString(), x + s * 0.24f, y + s * 0.3f, paint)
        }
        fun ctr(n: Int): Pair<Float, Float> { val (r, c2) = SnakeLadder.cellRowCol(n); return c2 * s + s / 2 to (9 - r) * s + s / 2 }
        paint.strokeCap = Paint.Cap.ROUND
        for ((a, b) in SnakeLadder.LADDERS) {
            val (x1, y1) = ctr(a); val (x2, y2) = ctr(b)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 5 * dp; paint.color = 0xCC30A46C.toInt()
            val dx = (y2 - y1); val dy = -(x2 - x1); val len = hypot(dx, dy).coerceAtLeast(1f); val ox = dx / len * s * 0.14f; val oy = dy / len * s * 0.14f
            cv.drawLine(x1 + ox, y1 + oy, x2 + ox, y2 + oy, paint); cv.drawLine(x1 - ox, y1 - oy, x2 - ox, y2 - oy, paint)
        }
        val path = Path()
        for ((a, b) in SnakeLadder.SNAKES) {
            val (x1, y1) = ctr(a); val (x2, y2) = ctr(b)
            path.reset(); path.moveTo(x1, y1)
            path.cubicTo(x1 + s, (y1 * 2 + y2) / 3, x2 - s, (y1 + y2 * 2) / 3, x2, y2)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 6 * dp; paint.color = 0xCCE5484D.toInt()
            cv.drawPath(path, paint)
            paint.style = Paint.Style.FILL; cv.drawCircle(x1, y1, s * 0.16f, paint)
        }
        paint.style = Paint.Style.FILL
        for (i in 0 until seats) {
            val p = pos.getOrElse(i) { 0 }
            val (x, y) = if (p <= 0) (s * (0.3f + i * 0.45f)) to (width - s * 0.25f) else ctr(p)
            val off = (i - (seats - 1) / 2f) * s * 0.2f
            paint.color = 0x55000000; cv.drawCircle(x + off + dp, y + 2 * dp, s * 0.2f, paint)
            paint.color = GameColors.SEAT[i]; cv.drawCircle(x + off, y, s * 0.2f, paint)
            paint.color = 0xFFFFFFFF.toInt(); paint.textSize = s * 0.22f
            cv.drawText((i + 1).toString(), x + off, y + s * 0.08f, paint)
        }
    }
}

@SuppressLint("ViewConstructor")
class LudoView(c: Context, private val onToken: (Int, Int) -> Unit) : SquareBoard(c) {
    var state: Ludo.State? = null
        set(v) { field = v; invalidate() }
    /** इस बारी में चल सकने वाली गोटियाँ (रंग, गोटी) - चमकती हैं */
    var movable: Pair<Int, List<Int>>? = null
        set(v) { field = v; invalidate() }

    private fun cell() = width / LudoBoard.N.toFloat()

    override fun onDraw(cv: Canvas) {
        val k = ClayTheme.t
        val s = cell()
        val st = state ?: return
        paint.style = Paint.Style.FILL
        paint.color = k.surface; cv.drawRect(0f, 0f, width.toFloat(), width.toFloat(), paint)
        // घर (yard)
        for (col in 0 until 4) {
            val (cx, cy) = LudoBoard.yardCorner(col)
            paint.color = if (col in st.colors) GameColors.SEAT[col] else GameColors.soft(GameColors.SEAT[col])
            cv.drawRoundRect(RectF(cx * s, cy * s, (cx + 6) * s, (cy + 6) * s), s * 0.6f, s * 0.6f, paint)
            paint.color = k.surface
            cv.drawRoundRect(RectF((cx + 0.8f) * s, (cy + 0.8f) * s, (cx + 5.2f) * s, (cy + 5.2f) * s), s * 0.5f, s * 0.5f, paint)
            for (t in 0 until 4) { val (x, y) = LudoBoard.yardSpot(col, t); paint.color = GameColors.soft(GameColors.SEAT[col]); cv.drawCircle(x * s, y * s, s * 0.55f, paint) }
        }
        // रास्ता
        paint.strokeWidth = dp
        LudoBoard.TRACK.forEachIndexed { i, (c2, r) ->
            paint.style = Paint.Style.FILL
            paint.color = when {
                i % 13 == 0 -> GameColors.soft(GameColors.SEAT[i / 13])
                i in Ludo.SAFE -> NeonTheme.mix(k.surface, k.accent, 0.18f)
                else -> k.surface
            }
            cv.drawRect(c2 * s, r * s, (c2 + 1) * s, (r + 1) * s, paint)
            paint.style = Paint.Style.STROKE; paint.color = NeonTheme.alpha(k.gray, 0x66)
            cv.drawRect(c2 * s, r * s, (c2 + 1) * s, (r + 1) * s, paint)
            if (i in Ludo.SAFE && i % 13 != 0) { paint.style = Paint.Style.FILL; paint.color = k.gray; paint.textSize = s * 0.6f; paint.textAlign = Paint.Align.CENTER; cv.drawText("★", (c2 + 0.5f) * s, (r + 0.72f) * s, paint) }
        }
        for (col in 0 until 4) for (step in 1..5) {
            val (c2, r) = LudoBoard.lane(col, step)
            paint.style = Paint.Style.FILL; paint.color = GameColors.soft(GameColors.SEAT[col])
            cv.drawRect(c2 * s, r * s, (c2 + 1) * s, (r + 1) * s, paint)
            paint.style = Paint.Style.STROKE; paint.color = NeonTheme.alpha(k.gray, 0x66)
            cv.drawRect(c2 * s, r * s, (c2 + 1) * s, (r + 1) * s, paint)
        }
        // बीच का घर: चार त्रिकोण
        paint.style = Paint.Style.FILL
        val ctr = 7.5f * s
        val tri = listOf(listOf(6f to 6f, 6f to 9f), listOf(6f to 6f, 9f to 6f), listOf(9f to 6f, 9f to 9f), listOf(6f to 9f, 9f to 9f))
        tri.forEachIndexed { col, pts ->
            paint.color = GameColors.SEAT[col]
            val p = Path(); p.moveTo(pts[0].first * s, pts[0].second * s); p.lineTo(pts[1].first * s, pts[1].second * s); p.lineTo(ctr, ctr); p.close()
            cv.drawPath(p, paint)
        }
        // गोटियाँ
        val glow = movable
        paint.textAlign = Paint.Align.CENTER
        val stack = HashMap<Pair<Float, Float>, Int>()
        for (col in st.colors) for (t in 0 until 4) {
            val rel = st.pos[col][t]
            val sp = LudoBoard.spot(col, rel, t)
            val n = stack.getOrDefault(sp, 0); stack[sp] = n + 1
            val x = (sp.first + n * 0.16f) * s; val y = (sp.second - n * 0.16f) * s
            val r = s * if (rel == Ludo.HOME) 0.28f else 0.38f
            if (glow != null && glow.first == col && t in glow.second) {
                paint.color = NeonTheme.alpha(k.accent, 0x99); cv.drawCircle(x, y, r * 1.55f, paint)
            }
            paint.color = 0x55000000; cv.drawCircle(x + dp, y + 2 * dp, r, paint)
            paint.color = GameColors.SEAT[col]; cv.drawCircle(x, y, r, paint)
            paint.color = 0xFFFFFFFF.toInt(); paint.textSize = r * 1.05f
            cv.drawText((t + 1).toString(), x, y + r * 0.38f, paint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action != MotionEvent.ACTION_UP) return true
        val st = state ?: return true
        val m = movable ?: return true
        val s = cell()
        val col = m.first
        val hit = m.second.minByOrNull { t ->
            val (x, y) = LudoBoard.spot(col, st.pos[col][t], t)
            hypot(x * s - e.x, y * s - e.y)
        } ?: return true
        val (x, y) = LudoBoard.spot(col, st.pos[col][hit], hit)
        if (hypot(x * s - e.x, y * s - e.y) < s * 1.3f) { onToken(col, hit); performClick() }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
