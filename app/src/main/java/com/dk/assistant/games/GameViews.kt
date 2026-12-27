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

/**
 * 27 दिसंबर 2026 (मालिक: "साँप असली जैसे, सीढ़ियाँ लकड़ी की, खानों के अंक पढ़े जाएँ, शुरू और अंत के खाने वही; साँप पर उतरने
 * और सीढ़ी चढ़ने की हलचल"). [fly] = कोई गोटी सीढ़ी / साँप पर चल रही है.
 */
@SuppressLint("ViewConstructor")
class SnakeView(c: Context) : SquareBoard(c) {
    var pos = IntArray(0)
        set(v) { field = v; invalidate() }
    var seats = 0
    /** कुर्सी का रंग */
    var colors = IntArray(0)
    /** (कुर्सी, कहाँ से, कहाँ तक, साँप?) + [flyT] 0..1 */
    var fly: Pair<Int, Pair<Int, Int>>? = null
    var flyT = 0f
        set(v) { field = v; invalidate() }
    private val snakeColors = intArrayOf(0xFF2E9E5B.toInt(), 0xFFE0662B.toInt(), 0xFF7E57C2.toInt(), 0xFFD84343.toInt(), 0xFF1E88A8.toInt())
    private val cellColors = intArrayOf(0xFFFFF4D6.toInt(), 0xFFDDF3E4.toInt(), 0xFFFFE1E1.toInt(), 0xFFDCEBFF.toInt(), 0xFFF1E4FF.toInt())

    fun ctr(n: Int): Pair<Float, Float> {
        val s = width / 10f
        val (r, c2) = SnakeLadder.cellRowCol(n.coerceIn(1, 100)); return c2 * s + s / 2 to (9 - r) * s + s / 2
    }

    /** साँप / सीढ़ी पर t (0..1) पर बीच का बिंदु (चित्र वाले रास्ते पर ही) */
    fun along(from: Int, to: Int, t: Float): Pair<Float, Float> {
        val (x1, y1) = ctr(from); val (x2, y2) = ctr(to)
        return if (to < from) GameArt.snakePoint(x1, y1, x2, y2, t, width / 10f * 0.45f) else (x1 + (x2 - x1) * t) to (y1 + (y2 - y1) * t)
    }

    private fun label(cv: Canvas, t: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align) {
        paint.shader = null; paint.textAlign = align; paint.textSize = size; paint.isFakeBoldText = true
        paint.style = Paint.Style.STROKE; paint.strokeWidth = size * 0.22f; paint.strokeJoin = Paint.Join.ROUND
        paint.color = 0xEEFFFFFF.toInt(); cv.drawText(t, x, y, paint)
        paint.style = Paint.Style.FILL; paint.color = color; cv.drawText(t, x, y, paint)
        paint.isFakeBoldText = false; paint.textAlign = Paint.Align.LEFT
    }

    override fun onDraw(cv: Canvas) {
        val s = width / 10f
        paint.style = Paint.Style.FILL; paint.shader = null
        paint.textAlign = Paint.Align.LEFT
        for (n in 1..100) {
            val (row, col) = SnakeLadder.cellRowCol(n)
            val x = col * s; val y = (9 - row) * s
            paint.color = cellColors[(row + col) % cellColors.size]
            cv.drawRect(x, y, x + s, y + s, paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = dp * 0.8f; paint.color = 0x22000000
            cv.drawRect(x, y, x + s, y + s, paint); paint.style = Paint.Style.FILL
        }
        for ((a, b) in SnakeLadder.LADDERS) { val (x1, y1) = ctr(a); val (x2, y2) = ctr(b); GameArt.ladder(cv, x1, y1, x2, y2, s) }
        var i = 0
        for ((a, b) in SnakeLadder.SNAKES) { val (x1, y1) = ctr(a); val (x2, y2) = ctr(b); GameArt.snake(cv, x1, y1, x2, y2, s, snakeColors[i++ % snakeColors.size]) }
        // अंक साँप / सीढ़ी के ऊपर, सफ़ेद किनारे के साथ - हमेशा पढ़े जाएँ
        for (n in 1..100) {
            val (row, col) = SnakeLadder.cellRowCol(n)
            val x = col * s; val y = (9 - row) * s
            label(cv, n.toString(), x + s * 0.08f, y + s * 0.32f, s * 0.3f, 0xFF2F3A45.toInt(), Paint.Align.LEFT)
            if (n == 1 || n == 100) label(cv, if (n == 1) "शुरू" else "अंत", x + s / 2, y + s * 0.9f, s * 0.24f,
                if (n == 1) 0xFF2E7D32.toInt() else 0xFFC62828.toInt(), Paint.Align.CENTER)
        }
        // गोटियाँ: एक खाने में कई = थोड़ी अलग
        val spots = HashMap<Int, MutableList<Int>>()
        for (k in 0 until seats) {
            if (fly?.first != k) spots.getOrPut(pos.getOrElse(k) { 0 }.coerceAtLeast(1)) { ArrayList() }.add(k)
        }
        val draw = ArrayList<Triple<Float, Float, Pair<Int, Float>>>()
        for ((n, who) in spots) {
            val (x, y) = ctr(n)
            who.forEachIndexed { j, k -> val (ox, oy, sc) = GameArt.spread(who.size, j, s); draw.add(Triple(x + ox, y + oy, k to sc)) }
        }
        fly?.let { (k, ft) -> val (x, y) = along(ft.first, ft.second, flyT); draw.add(Triple(x, y, k to 1.1f)) }
        for ((x, y, ks) in draw.sortedBy { it.second }) GameArt.pawn(cv, x, y, s * 0.3f * ks.second, colors.getOrElse(ks.first) { GameColors.SEAT[ks.first % 4] })
    }
}

/**
 * 27 दिसंबर 2026 (मालिक: "लूडो का पट साफ़ और सुंदर: साफ़ रंग, साफ़ रास्ते, सुरक्षित खानों पर तारे. गोटियाँ 3D; जो चल सकती हैं
 * वे हल्का उछलें; एक खाने में कई हों तो थोड़ी अलग दिखें").
 */
@SuppressLint("ViewConstructor")
class LudoView(c: Context, private val onToken: (Int, Int) -> Unit) : SquareBoard(c) {
    var state: Ludo.State? = null
        set(v) { field = v; invalidate() }
    /** इस बारी में चल सकने वाली गोटियाँ (रंग, गोटी) - उछलती हैं */
    var movable: Pair<Int, List<Int>>? = null
        set(v) { field = v; bounce(v != null); invalidate() }
    private var phase = 0f
    private var anim: android.animation.ValueAnimator? = null
    private val board = 0xFFFFFDF7.toInt()
    private val line = 0xFFC9C3B6.toInt()

    private fun bounce(on: Boolean) {
        anim?.cancel(); anim = null; phase = 0f
        if (!on) return
        anim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 700; repeatCount = android.animation.ValueAnimator.INFINITE
            addUpdateListener { phase = it.animatedFraction; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() { anim?.cancel(); super.onDetachedFromWindow() }

    private fun cell() = width / LudoBoard.N.toFloat()

    /** हर गोटी कहाँ बनेगी (एक खाने में कई = फैली हुई) */
    private fun layout(st: Ludo.State): List<Triple<Int, Int, Triple<Float, Float, Float>>> {
        val s = cell()
        val groups = LinkedHashMap<Pair<Float, Float>, MutableList<Pair<Int, Int>>>()
        for (col in st.colors) for (t in 0 until 4) groups.getOrPut(LudoBoard.spot(col, st.pos[col][t], t)) { ArrayList() }.add(col to t)
        val out = ArrayList<Triple<Int, Int, Triple<Float, Float, Float>>>()
        for ((sp, who) in groups) who.forEachIndexed { j, (col, t) ->
            val (ox, oy, sc) = GameArt.spread(who.size, j, s)
            out.add(Triple(col, t, Triple(sp.first * s + ox, sp.second * s + oy, sc)))
        }
        return out
    }

    override fun onDraw(cv: Canvas) {
        val s = cell()
        val st = state ?: return
        paint.shader = null; paint.style = Paint.Style.FILL
        paint.color = board; cv.drawRoundRect(RectF(0f, 0f, width.toFloat(), width.toFloat()), s * 0.4f, s * 0.4f, paint)
        // घर (yard): रंगीन चौकोर, अंदर सफ़ेद, चार गोल जगह
        for (col in 0 until 4) {
            val (cx, cy) = LudoBoard.yardCorner(col)
            val on = col in st.colors
            val base = if (on) GameColors.SEAT[col] else NeonTheme.mix(board, GameColors.SEAT[col], 0.35f)
            paint.color = base; cv.drawRoundRect(RectF(cx * s + s * 0.15f, cy * s + s * 0.15f, (cx + 6) * s - s * 0.15f, (cy + 6) * s - s * 0.15f), s * 0.5f, s * 0.5f, paint)
            paint.color = board; cv.drawRoundRect(RectF((cx + 1) * s, (cy + 1) * s, (cx + 5) * s, (cy + 5) * s), s * 0.45f, s * 0.45f, paint)
            for (t in 0 until 4) {
                val (x, y) = LudoBoard.yardSpot(col, t)
                paint.color = NeonTheme.mix(board, base, 0.3f); cv.drawCircle(x * s, y * s, s * 0.62f, paint)
                paint.style = Paint.Style.STROKE; paint.strokeWidth = s * 0.08f; paint.color = base; cv.drawCircle(x * s, y * s, s * 0.62f, paint); paint.style = Paint.Style.FILL
            }
        }
        fun sq(c2: Int, r: Int, fill: Int) {
            paint.style = Paint.Style.FILL; paint.color = fill; cv.drawRect(c2 * s, r * s, (c2 + 1) * s, (r + 1) * s, paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = dp; paint.color = line; cv.drawRect(c2 * s, r * s, (c2 + 1) * s, (r + 1) * s, paint)
            paint.style = Paint.Style.FILL
        }
        // रास्ता: सफ़ेद खाने, हर रंग की शुरुआत उसी रंग में, सुरक्षित खानों पर तारा
        LudoBoard.TRACK.forEachIndexed { i, (c2, r) ->
            val start = i % 13 == 0
            sq(c2, r, if (start) GameColors.SEAT[i / 13] else board)
            if (i in Ludo.SAFE) {
                if (start) GameArt.star(cv, (c2 + 0.5f) * s, (r + 0.5f) * s, s * 0.36f, 0xFFFFFFFF.toInt(), GameArt.darker(GameColors.SEAT[i / 13], 0.2f))
                else GameArt.star(cv, (c2 + 0.5f) * s, (r + 0.5f) * s, s * 0.36f, 0xFFE7E1D3.toInt(), 0xFF9C9481.toInt())
            }
        }
        for (col in 0 until 4) for (step in 1..5) { val (c2, r) = LudoBoard.lane(col, step); sq(c2, r, GameColors.SEAT[col]) }
        // बीच का घर: चार त्रिकोण
        val ctr = 7.5f * s
        val tri = listOf(listOf(6f to 6f, 6f to 9f), listOf(6f to 6f, 9f to 6f), listOf(9f to 6f, 9f to 9f), listOf(6f to 9f, 9f to 9f))
        tri.forEachIndexed { col, pts ->
            paint.color = GameColors.SEAT[col]
            val p = Path(); p.moveTo(pts[0].first * s, pts[0].second * s); p.lineTo(pts[1].first * s, pts[1].second * s); p.lineTo(ctr, ctr); p.close()
            cv.drawPath(p, paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = dp; paint.color = 0x55FFFFFF; cv.drawPath(p, paint); paint.style = Paint.Style.FILL
        }
        // गोटियाँ (ऊपर वाली पहले, ताकि नीचे वाली आगे दिखें)
        val glow = movable
        for ((col, t, at) in layout(st).sortedBy { it.third.second }) {
            val (x, y, sc) = at
            val moving = glow != null && glow.first == col && t in glow.second
            val lift = if (moving) kotlin.math.abs(kotlin.math.sin(phase * Math.PI + t * 0.6)).toFloat() else 0f
            if (moving) {
                paint.color = NeonTheme.alpha(GameArt.lighter(GameColors.SEAT[col], 0.4f), 0x88)
                cv.drawOval(RectF(x - s * 0.5f, y + s * 0.02f, x + s * 0.5f, y + s * 0.42f), paint)
            }
            GameArt.pawn(cv, x, y, s * 0.4f * sc * (if (st.pos[col][t] == Ludo.HOME) 0.8f else 1f), GameColors.SEAT[col], lift)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action != MotionEvent.ACTION_UP) return true
        val st = state ?: return true
        val m = movable ?: return true
        val s = cell()
        val mine = layout(st).filter { it.first == m.first && it.second in m.second }
        val hit = mine.minByOrNull { hypot(it.third.first - e.x, it.third.second - s * 0.3f - e.y) } ?: return true
        if (hypot(hit.third.first - e.x, hit.third.second - s * 0.3f - e.y) < s * 1.4f) { onToken(hit.first, hit.second); performClick() }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
