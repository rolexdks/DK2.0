package com.dk.assistant.games

import android.content.Context
import android.view.View
import android.view.ViewGroup

/**
 * 27 दिसंबर 2026 (मालिक: "पट के ऊपर-नीचे की खाली जगह में, हर खिलाड़ी के कोने के पास उसके रंग का डिब्बा"). बीच में पट
 * (वर्गाकार), ऊपर बाएँ / दाएँ = कोना 0 / 1, नीचे दाएँ / बाएँ = कोना 2 / 3. जो कोना खाली (कम खिलाड़ी) वहाँ कुछ नहीं.
 * छोटा फ़ोन = डिब्बे छोटे और पट थोड़ा छोटा; टैबलेट = डिब्बे की हद 132dp.
 */
class GameTable(c: Context, private val board: View, private val corners: Array<View?>) : ViewGroup(c) {
    private val dp = resources.displayMetrics.density

    init { addView(board); corners.forEach { it?.let { v -> addView(v) } }; clipChildren = false }

    private var box = 0; private var side = 0; private var gap = 0

    /** Pure: (डिब्बा, पट) का नाप - JUnit से जाँचा */
    companion object {
        fun sizes(w: Int, h: Int, dp: Float): Pair<Int, Int> {
            val gap = (6 * dp).toInt()
            val ideal = (w * 0.26f).coerceIn(56 * dp, 132 * dp)
            // पट पूरी चौड़ाई ले सके इतनी ही ऊँचाई डिब्बों को; कम जगह हो तो डिब्बे छोटे (56dp तक), पट बड़ा
            val room = (h - w - 2 * gap) / 2f
            val box = minOf(ideal, maxOf(56 * dp, room)).toInt()
            val side = minOf(w, h - 2 * box - 2 * gap)
            return box to side.coerceAtLeast(0)
        }
    }

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws); val h = MeasureSpec.getSize(hs)
        val (b, s) = sizes(w, h, dp); box = b; side = s; gap = (6 * dp).toInt()
        board.measure(MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY))
        corners.forEach { it?.measure(MeasureSpec.makeMeasureSpec(box, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(box, MeasureSpec.EXACTLY)) }
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l; val h = b - t
        val left = (w - side) / 2
        val total = side + 2 * box + 2 * gap
        val y0 = ((h - total) / 2).coerceAtLeast(0)
        val by = y0 + box + gap
        board.layout(left, by, left + side, by + side)
        val bot = by + side + gap
        corners.getOrNull(0)?.layout(left, y0, left + box, y0 + box)
        corners.getOrNull(1)?.layout(left + side - box, y0, left + side, y0 + box)
        corners.getOrNull(2)?.layout(left + side - box, bot, left + side, bot + box)
        corners.getOrNull(3)?.layout(left, bot, left + box, bot + box)
    }
}
