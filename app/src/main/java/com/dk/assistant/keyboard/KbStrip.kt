package com.dk.assistant.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * ऊपर की पतली पट्टी (44dp): बाएँ DK कणों वाला गोला; लिखते समय = सुझाव (बीच वाला = ऑटो-करेक्ट होगा, cyan),
 * खाली हो तो = टूलबार बटन (Settings में चुने क्रम में). दाएँ = कीबोर्ड छिपाओ / पैनल बंद करो.
 */
@SuppressLint("ViewConstructor")
class KbStrip(context: Context) : View(context) {
    interface Listener {
        fun onLogo()
        fun onTool(t: KbTool)
        fun onSuggestion(i: Int, s: String)
        fun onSuggestionLong(i: Int, s: String)
        fun onHide()
    }

    var listener: Listener? = null
    private val dp = resources.displayMetrics.density
    var theme = KbTheme()
        set(v) { field = v; invalidate() }
    var tools: List<KbTool> = KbToolbar().shown
        set(v) { field = v; invalidate() }
    /** सुझाव; [primary] = ऑटो-करेक्ट वाला (रंगीन) */
    var suggestions: List<String> = emptyList()
        set(v) { field = v; invalidate() }
    var primary = -1
        set(v) { field = v; invalidate() }
    /** कोई पैनल खुला? तब दाएँ = ✕ और बीच में उसका नाम */
    var panelTitle: String? = null
        set(v) { field = v; invalidate() }
    /** पासवर्ड खाने में कुछ टूल नहीं (माइक / अनुवाद) */
    var hidden: Set<KbTool> = emptySet()
        set(v) { field = v; invalidate() }
    var active: KbTool? = null
        set(v) { field = v; invalidate() }
    var listening = false
        set(v) { field = v; invalidate() }
    var phase = 0f

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val zones = ArrayList<Pair<RectF, () -> Unit>>()
    private val longZones = ArrayList<Pair<RectF, () -> Unit>>()
    private var downAt: RectF? = null
    private var downTime = 0L

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (HEIGHT_DP * dp).toInt())
    }

    private fun shownTools() = tools.filter { it !in hidden }

    override fun onDraw(cv: Canvas) {
        zones.clear()
        longZones.clear()
        val t = theme
        val hh = height.toFloat()
        val w = width.toFloat()
        // लोगो
        val logo = RectF(0f, 0f, hh, hh)
        KbIcons.orb(cv, logo.centerX(), logo.centerY(), hh * 0.3f, t.accent, t.accent2, p, phase)
        zones.add(logo to { listener?.onLogo() })
        // दाएँ: छिपाओ / बंद
        val right = RectF(w - hh, 0f, w, hh)
        p.style = Paint.Style.FILL
        p.color = t.sub
        KbIcons.draw(cv, if (panelTitle != null) KbIcons.CLOSE else KbIcons.HIDE, right, min(hh * 0.5f, 22 * dp), p)
        zones.add(right to { listener?.onHide() })
        val mid = RectF(logo.right, 0f, right.left, hh)
        val title = panelTitle
        when {
            title != null -> {
                tp.textSize = 14f * dp
                tp.color = t.text
                cv.drawText(title, mid.centerX(), mid.centerY() - (tp.fontMetrics.ascent + tp.fontMetrics.descent) / 2, tp)
            }
            suggestions.isNotEmpty() -> drawSuggestions(cv, mid)
            else -> drawTools(cv, mid)
        }
        // नीचे पतली DK लकीर
        p.color = t.accent
        p.alpha = 40
        cv.drawRect(0f, hh - dp * 0.8f, w, hh, p)
        p.alpha = 255
    }

    private fun drawSuggestions(cv: Canvas, mid: RectF) {
        val t = theme
        val n = suggestions.size.coerceAtMost(3)
        val cw = mid.width() / n
        tp.textSize = 15.5f * dp
        val fm = tp.fontMetrics
        // बीच वाला सबसे अच्छा (Gboard जैसा): क्रम 1,0,2
        val order = when (n) { 3 -> listOf(1, 0, 2); 2 -> listOf(0, 1); else -> listOf(0) }
        for (slot in 0 until n) {
            val i = order[slot]
            val s = suggestions.getOrNull(i) ?: continue
            val r = RectF(mid.left + slot * cw, 0f, mid.left + (slot + 1) * cw, mid.height())
            tp.color = if (i == primary) t.accent else t.text
            tp.isFakeBoldText = i == primary
            var label = s
            while (label.length > 1 && tp.measureText(label) > cw - 8 * dp) label = label.dropLast(1)
            if (label != s) label += "…"
            cv.drawText(label, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2, tp)
            if (slot > 0) {
                p.color = t.sub
                p.alpha = 60
                cv.drawRect(r.left, r.height() * 0.3f, r.left + dp, r.height() * 0.7f, p)
                p.alpha = 255
            }
            zones.add(r to { listener?.onSuggestion(i, s) })
            longZones.add(r to { listener?.onSuggestionLong(i, s) })
        }
        tp.isFakeBoldText = false
    }

    private fun drawTools(cv: Canvas, mid: RectF) {
        val t = theme
        val l = shownTools()
        if (l.isEmpty()) return
        val cw = min(mid.width() / l.size, 52 * dp)
        val start = mid.left + (mid.width() - cw * l.size) / 2
        l.forEachIndexed { i, tool ->
            val r = RectF(start + i * cw, 0f, start + (i + 1) * cw, mid.height())
            val on = tool == active || (tool == KbTool.MIC && listening)
            if (on) {
                p.color = t.accent
                p.alpha = 50
                cv.drawRoundRect(r.left + 4 * dp, r.top + 6 * dp, r.right - 4 * dp, r.bottom - 6 * dp, 10 * dp, 10 * dp, p)
                p.alpha = 255
            }
            p.color = if (on) t.accent else if (tool == KbTool.MIC) t.accent else t.sub
            val icon = when (tool) {
                KbTool.LANG -> KbIcons.GLOBE
                KbTool.MIC -> KbIcons.MIC
                KbTool.TRANSLATE -> KbIcons.TRANSLATE
                KbTool.EMOJI -> KbIcons.EMOJI
                KbTool.CLIP -> KbIcons.CLIP
                KbTool.THEME -> KbIcons.PALETTE
                KbTool.SETTINGS -> KbIcons.TUNE
            }
            KbIcons.draw(cv, icon, r, min(r.height() * 0.5f, 22 * dp), p)
            zones.add(r to { listener?.onTool(tool) })
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downAt = zones.firstOrNull { it.first.contains(e.x, e.y) }?.first
                downTime = e.eventTime
            }
            MotionEvent.ACTION_UP -> {
                val z = downAt
                downAt = null
                if (z != null && z.contains(e.x, e.y)) {
                    val long = e.eventTime - downTime > KbView.LONG_MS * 2
                    val lz = if (long) longZones.firstOrNull { it.first == z } else null
                    if (lz != null) lz.second() else zones.firstOrNull { it.first == z }?.second?.invoke()
                }
            }
            MotionEvent.ACTION_CANCEL -> downAt = null
        }
        return true
    }

    companion object {
        const val HEIGHT_DP = 44f
    }
}
