package com.dk.assistant.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * बटनों वाला हिस्सा - एक ही Canvas view (हल्का + तेज़, 4 GB फ़ोन पर भी). दबाने पर ऊपर बड़ा अक्षर (preview),
 * लंबा दबाना = दूसरे अक्षर (popup में उँगली खिसकाकर चुनें), ⌫ दबाए रखो = लगातार मिटे, स्पेस पर उँगली खिसकाओ = कर्सर चले.
 * दो उँगलियों से तेज़ टाइपिंग: नई उँगली पड़ते ही पिछला बटन लिख दिया जाता है.
 */
@SuppressLint("ViewConstructor")
class KbView(context: Context) : View(context) {
    interface Listener {
        fun onKey(k: Key)
        fun onText(s: String)
        fun onDeleteRepeat()
        fun onCursor(steps: Int)
        fun onLangLong()
        fun onPress(k: Key)
    }

    var listener: Listener? = null
    private val dp = resources.displayMetrics.density
    var theme = KbTheme()
        set(v) { field = v; updateFonts(); requestLayout(); invalidate() }
    var rows: List<List<Key>> = emptyList()
        set(v) { field = v; layoutKeys(); invalidate() }
    var shifted = false
        set(v) { field = v; invalidate() }
    var capsLock = false
        set(v) { field = v; invalidate() }
    /** Enter बटन पर क्या (EditorInfo action: 2 go, 3 search, 4 send, 5 next, 6 done, 0 नई पंक्ति) */
    var action = 0
        set(v) { field = v; invalidate() }
    var popupOn = true
    /** फ़ोटो हो तो बटन थोड़े पारदर्शी */
    var overPhoto = false
        set(v) { field = v; invalidate() }

    private data class Cell(val key: Key, val r: RectF)
    private var cells: List<Cell> = emptyList()

    private val keyP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val hintP = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.RIGHT }
    private val iconP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val popP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tmp = RectF()

    private val h = Handler(Looper.getMainLooper())

    // एक उँगली का हाल
    private inner class Touch(val id: Int, var cell: Cell?, val x0: Float, val y0: Float) {
        var longDone = false
        var repeating = false
        var cursorMode = false
        var lastCursorX = x0
        var alts: List<String> = emptyList()
        var altRect = RectF()
        var altSel = -1
        val longRun = Runnable { onLong(this) }
        val repeatRun: Runnable = object : Runnable {
            override fun run() {
                listener?.onDeleteRepeat()
                h.postDelayed(this, REPEAT_MS)
            }
        }
    }

    private val touches = HashMap<Int, Touch>()
    private var pressed: Cell? = null

    init { updateFonts() }

    private fun updateFonts() {
        val tf = when (theme.font) {
            "bold" -> Typeface.DEFAULT_BOLD
            "mono" -> Typeface.MONOSPACE
            "serif" -> Typeface.SERIF
            else -> Typeface.create("sans-serif", Typeface.NORMAL)
        }
        textP.typeface = tf
        hintP.typeface = tf
    }

    fun rowHeightPx(): Float {
        val land = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val base = (if (land) 40f else 54f) * theme.height
        return base * dp
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val screenH = resources.displayMetrics.heightPixels
        val land = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val n = max(rows.size, 4)
        var hh = (n * rowHeightPx() + PAD_V * 2 * dp).toInt()
        val cap = (screenH * (if (land) 0.52f else 0.42f)).toInt()
        hh = min(hh, cap)
        setMeasuredDimension(w, hh)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { layoutKeys() }

    private fun layoutKeys() {
        val w = width.toFloat()
        val hh = height.toFloat()
        if (w <= 0 || hh <= 0 || rows.isEmpty()) { cells = emptyList(); return }
        val padH = 3f * dp
        val rowH = (hh - PAD_V * 2 * dp) / rows.size
        val gap = 3f * dp
        val out = ArrayList<Cell>()
        val maxUnits = rows.maxOf { r -> r.sumOf { it.width.toDouble() } }.toFloat().coerceAtLeast(10f)
        val unit = (w - padH * 2) / maxUnits
        rows.forEachIndexed { ri, r ->
            val units = r.sumOf { it.width.toDouble() }.toFloat()
            // बड़े बटन (⇧ ⌫ स्पेस ...) वाली पंक्ति पूरी चौड़ाई भरे - बची जगह बड़े बटनों में बँटे.
            // सिर्फ़ अक्षरों वाली छोटी पंक्ति (जैसे asdf...) बीच में.
            val wide = r.filter { it.width > 1f }.sumOf { it.width.toDouble() }.toFloat()
            val extra = (maxUnits - units) * unit
            var x = if (wide > 0f) padH else padH + extra / 2
            val y = PAD_V * dp + ri * rowH
            for (k in r) {
                val kw = k.width * unit + if (wide > 0f && k.width > 1f) extra * k.width / wide else 0f
                out.add(Cell(k, RectF(x + gap / 2, y + gap, x + kw - gap / 2, y + rowH - gap)))
                x += kw
            }
        }
        cells = out
    }

    private fun isAccent(k: Key) = k.code == Codes.ENTER

    override fun onDraw(cv: Canvas) {
        val t = theme
        val rad = t.radiusDp * dp
        val alpha = if (overPhoto) t.keyAlpha.coerceAtMost(0.85f) else t.keyAlpha
        textP.textSize = 21f * dp * t.textScale
        hintP.textSize = 10f * dp * t.textScale
        borderP.strokeWidth = t.borderDp * dp
        for (c in cells) {
            val k = c.key
            val down = pressed === c || touches.values.any { it.cell === c }
            val base = when {
                isAccent(k) -> t.accent
                k.special && k.code != Codes.SPACE -> t.keySpecial
                else -> t.key
            }
            keyP.shader = null
            if (isAccent(k)) {
                keyP.shader = android.graphics.LinearGradient(c.r.left, c.r.top, c.r.right, c.r.bottom, t.accent, t.accent2, android.graphics.Shader.TileMode.CLAMP)
            }
            keyP.color = if (down && !isAccent(k)) mix(base, t.accent, 0.28f) else base
            keyP.alpha = (255 * (if (isAccent(k)) 1f else alpha)).toInt()
            cv.drawRoundRect(c.r, rad, rad, keyP)
            if (t.borderDp > 0f && (t.border ushr 24) > 0) {
                borderP.color = if (down) t.accent else t.border
                cv.drawRoundRect(c.r, rad, rad, borderP)
            }
            drawLabel(cv, c)
        }
        // लंबा दबाने वाला popup
        touches.values.firstOrNull { it.alts.isNotEmpty() }?.let { drawAlts(cv, it) }
        // दबाए बटन का बड़ा preview
        if (popupOn) {
            touches.values.firstOrNull { it.alts.isEmpty() && !it.cursorMode && it.cell?.key?.special == false }?.cell?.let { drawPreview(cv, it) }
        }
    }

    private fun drawLabel(cv: Canvas, c: Cell) {
        val k = c.key
        val t = theme
        val r = c.r
        val icon = when (k.code) {
            Codes.DELETE -> KbIcons.BACKSPACE
            Codes.SHIFT -> KbIcons.SHIFT
            Codes.LANG -> KbIcons.GLOBE
            Codes.EMOJI -> KbIcons.EMOJI
            Codes.ENTER -> when (action) {
                2, 5 -> KbIcons.GO
                3 -> KbIcons.SEARCH
                4 -> KbIcons.SEND
                6 -> KbIcons.DONE
                else -> KbIcons.ENTER
            }
            else -> null
        }
        if (icon != null) {
            iconP.style = if (k.code == Codes.SHIFT && !shifted && !capsLock) Paint.Style.STROKE else Paint.Style.FILL
            iconP.strokeWidth = 1.6f
            iconP.color = when {
                k.code == Codes.ENTER -> 0xFF06121C.toInt()
                k.code == Codes.SHIFT && capsLock -> t.accent
                k.code == Codes.SHIFT && shifted -> t.text
                else -> t.sub
            }
            KbIcons.draw(cv, icon, r, min(r.height() * 0.5f, 22f * dp), iconP)
            if (k.code == Codes.SHIFT && capsLock) {
                iconP.style = Paint.Style.FILL
                cv.drawRoundRect(r.centerX() - 6 * dp, r.bottom - 7 * dp, r.centerX() + 6 * dp, r.bottom - 5 * dp, dp, dp, iconP)
            }
            return
        }
        val label = k.label
        val small = k.special || label.length > 2
        val size = when {
            k.code == Codes.SPACE -> 12.5f
            small -> 14f
            else -> 21f
        } * dp * t.textScale
        textP.textSize = size
        textP.color = if (k.code == Codes.SPACE || k.special) t.sub else t.text
        val fm = textP.fontMetrics
        val y = r.centerY() - (fm.ascent + fm.descent) / 2
        cv.drawText(fit(label, r.width() - 6 * dp), r.centerX(), y, textP)
        if (k.code == Codes.SPACE) {
            // DK की पतली चमकती लकीर
            keyP.shader = null
            keyP.color = t.accent
            keyP.alpha = 90
            cv.drawRoundRect(r.centerX() - 14 * dp, r.bottom - 6 * dp, r.centerX() + 14 * dp, r.bottom - 4.5f * dp, dp, dp, keyP)
        }
        if (k.hint.isNotEmpty()) {
            hintP.color = t.sub
            cv.drawText(k.hint, r.right - 4 * dp, r.top + hintP.textSize + 1.5f * dp, hintP)
        }
    }

    private fun fit(s: String, w: Float): String {
        if (textP.measureText(s) <= w) return s
        var e = s
        while (e.length > 1 && textP.measureText("$e…") > w) e = e.dropLast(1)
        return "$e…"
    }

    private fun drawPreview(cv: Canvas, c: Cell) {
        val t = theme
        val r = c.r
        val pw = max(r.width() * 1.25f, 44f * dp)
        val ph = r.height() * 1.15f
        val top = max(0f, r.top - ph - 4 * dp)
        tmp.set(r.centerX() - pw / 2, top, r.centerX() + pw / 2, top + ph)
        if (tmp.left < 0) tmp.offset(-tmp.left, 0f)
        if (tmp.right > width) tmp.offset(width - tmp.right, 0f)
        popP.shader = null
        popP.color = mix(t.key, t.accent, 0.18f)
        cv.drawRoundRect(tmp, t.radiusDp * dp, t.radiusDp * dp, popP)
        borderP.color = t.accent
        borderP.strokeWidth = 1.2f * dp
        cv.drawRoundRect(tmp, t.radiusDp * dp, t.radiusDp * dp, borderP)
        textP.textSize = 28f * dp * t.textScale
        textP.color = t.text
        val fm = textP.fontMetrics
        cv.drawText(c.key.label, tmp.centerX(), tmp.centerY() - (fm.ascent + fm.descent) / 2, textP)
    }

    private fun drawAlts(cv: Canvas, tc: Touch) {
        val t = theme
        popP.shader = null
        popP.color = mix(t.keySpecial, t.bg, 0.2f)
        cv.drawRoundRect(tc.altRect, t.radiusDp * dp, t.radiusDp * dp, popP)
        borderP.color = t.accent
        borderP.strokeWidth = 1.2f * dp
        cv.drawRoundRect(tc.altRect, t.radiusDp * dp, t.radiusDp * dp, borderP)
        val cw = tc.altRect.width() / tc.alts.size
        textP.textSize = 20f * dp * t.textScale
        val fm = textP.fontMetrics
        tc.alts.forEachIndexed { i, a ->
            val l = tc.altRect.left + i * cw
            if (i == tc.altSel) {
                popP.color = t.accent
                tmp.set(l + 2 * dp, tc.altRect.top + 2 * dp, l + cw - 2 * dp, tc.altRect.bottom - 2 * dp)
                cv.drawRoundRect(tmp, t.radiusDp * dp, t.radiusDp * dp, popP)
            }
            textP.color = if (i == tc.altSel) 0xFF06121C.toInt() else t.text
            cv.drawText(a, l + cw / 2, tc.altRect.centerY() - (fm.ascent + fm.descent) / 2, textP)
        }
    }

    private fun cellAt(x: Float, y: Float): Cell? {
        cells.firstOrNull { it.r.contains(x, y) }?.let { return it }
        // बटनों के बीच की खाली जगह = सबसे पास वाला
        var best: Cell? = null
        var bd = Float.MAX_VALUE
        for (c in cells) {
            val dx = max(0f, max(c.r.left - x, x - c.r.right))
            val dy = max(0f, max(c.r.top - y, y - c.r.bottom))
            val d = dx * dx + dy * dy
            if (d < bd) { bd = d; best = c }
        }
        return if (bd < (12 * dp) * (12 * dp)) best else null
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                // तेज़ टाइपिंग: पहले वाली उँगली का बटन अभी लिखो
                touches.values.toList().forEach { if (!it.longDone && !it.cursorMode && !it.repeating && it.cell?.key?.code != Codes.SHIFT) release(it, fire = true) }
                val i = e.actionIndex
                val x = e.getX(i)
                val y = e.getY(i)
                val c = cellAt(x, y) ?: return true
                val tc = Touch(e.getPointerId(i), c, x, y)
                touches[tc.id] = tc
                listener?.onPress(c.key)
                h.postDelayed(tc.longRun, if (c.key.code == Codes.DELETE) REPEAT_START_MS else LONG_MS)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val tc = touches[e.getPointerId(i)] ?: continue
                    move(tc, e.getX(i), e.getY(i))
                }
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = e.getPointerId(e.actionIndex)
                touches[id]?.let { release(it, fire = true) }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                touches.values.toList().forEach { release(it, fire = false) }
                invalidate()
            }
        }
        return true
    }

    private fun move(tc: Touch, x: Float, y: Float) {
        val c = tc.cell ?: return
        if (tc.alts.isNotEmpty()) {
            val cw = tc.altRect.width() / tc.alts.size
            tc.altSel = ((x - tc.altRect.left) / cw).toInt().coerceIn(0, tc.alts.size - 1)
            return
        }
        if (c.key.code == Codes.SPACE) {
            if (!tc.cursorMode && abs(x - tc.x0) > CURSOR_START_DP * dp) {
                tc.cursorMode = true
                h.removeCallbacks(tc.longRun)
                tc.lastCursorX = x
            }
            if (tc.cursorMode) {
                val step = CURSOR_STEP_DP * dp
                val n = ((x - tc.lastCursorX) / step).toInt()
                if (n != 0) {
                    listener?.onCursor(n)
                    tc.lastCursorX += n * step
                }
            }
            return
        }
        if (tc.repeating || tc.longDone) return
        // उँगली दूसरे बटन पर खिसकी (लंबा दबाने से पहले) = वह बटन
        val now = cellAt(x, y)
        if (now != null && now !== c) {
            h.removeCallbacks(tc.longRun)
            tc.cell = now
            h.postDelayed(tc.longRun, if (now.key.code == Codes.DELETE) REPEAT_START_MS else LONG_MS)
        }
    }

    private fun onLong(tc: Touch) {
        val c = tc.cell ?: return
        val k = c.key
        when {
            k.code == Codes.DELETE -> {
                tc.repeating = true
                listener?.onKey(k)
                h.postDelayed(tc.repeatRun, REPEAT_MS)
            }
            k.code == Codes.LANG -> {
                tc.longDone = true
                listener?.onLangLong()
            }
            k.alts.isNotEmpty() -> {
                tc.longDone = true
                tc.alts = listOf(if (shifted && k.label.length == 1) k.label.uppercase() else k.label) + k.alts
                val cw = max(c.r.width(), 34f * dp)
                val wTot = cw * tc.alts.size
                var l = c.r.centerX() - cw / 2
                if (l + wTot > width - 2 * dp) l = width - 2 * dp - wTot
                if (l < 2 * dp) l = 2 * dp
                val hh = c.r.height()
                val top = max(0f, c.r.top - hh - 6 * dp)
                tc.altRect = RectF(l, top, l + wTot, top + hh)
                tc.altSel = if (tc.alts.size > 1) 1 else 0
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                invalidate()
            }
        }
    }

    private fun release(tc: Touch, fire: Boolean) {
        h.removeCallbacks(tc.longRun)
        h.removeCallbacks(tc.repeatRun)
        touches.remove(tc.id)
        val c = tc.cell ?: return
        if (!fire) return
        when {
            tc.alts.isNotEmpty() -> tc.alts.getOrNull(tc.altSel)?.let { listener?.onText(it) }
            tc.cursorMode || tc.repeating || tc.longDone -> Unit
            else -> listener?.onKey(c.key)
        }
    }

    /** बाहर से (जैसे दूसरा पैनल खुला) - दबे बटन छोड़ो */
    fun cancelTouches() {
        touches.values.toList().forEach { release(it, fire = false) }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelTouches()
    }

    companion object {
        const val LONG_MS = 380L
        const val REPEAT_START_MS = 400L
        const val REPEAT_MS = 55L
        const val CURSOR_START_DP = 14f
        const val CURSOR_STEP_DP = 11f
        const val PAD_V = 4f

        fun mix(a: Int, b: Int, f: Float): Int {
            fun ch(s: Int) = (((a shr s) and 0xFF) * (1 - f) + ((b shr s) and 0xFF) * f).toInt() and 0xFF
            return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
    }
}
