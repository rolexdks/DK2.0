package com.dk.assistant.mascot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import com.dk.assistant.R
import com.dk.assistant.WorkState

/**
 * 27 दिसंबर 2026 (मालिक): island में DK के निशान की जगह चंदू - सुनते समय सिर टेढ़ा, सोचते समय "?",
 * बोलते समय मुँह चले, काम करते समय फुर्ती, काम पूरा = तारा. योजना [ChanduIconPlan] में.
 * हल्का: एक पट्टी (bitmap) सबके लिए साझा, 10 fps, view न दिखे / window छिपे तो रुक जाता है.
 */
class ChanduIcon(context: Context) : View(context) {
    var state: WorkState = WorkState.IDLE
        set(v) { if (field != v) { field = v; invalidate() } }

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val src = Rect()
    private val dst = Rect()
    private val tick = Runnable { invalidate() }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val s = ChanduIconPlan.strip(state, BuddyBus.starAt, System.currentTimeMillis())
        val bm = sheet(context, s) ?: return
        val f = ChanduIconPlan.frameAt(now)
        val fw = bm.width / ChanduIconPlan.FRAMES
        src.set(f * fw, 0, (f + 1) * fw, bm.height)
        val side = minOf(width, height)
        val l = (width - side) / 2; val t = (height - side) / 2
        dst.set(l, t, l + side, t + side)
        canvas.drawBitmap(bm, src, dst, paint)
        if (isShown && windowVisibility == VISIBLE) {
            removeCallbacks(tick)
            postDelayed(tick, 1000L / ChanduIconPlan.FPS)
        }
    }

    override fun onWindowVisibilityChanged(v: Int) {
        super.onWindowVisibilityChanged(v)
        if (v == VISIBLE) invalidate() else removeCallbacks(tick)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    companion object {
        private val cache = HashMap<ChanduIconPlan.Strip, Bitmap?>()

        private fun res(s: ChanduIconPlan.Strip): Int = when (s) {
            ChanduIconPlan.Strip.IDLE -> R.drawable.chandu_isl_idle
            ChanduIconPlan.Strip.LISTEN -> R.drawable.chandu_isl_listen
            ChanduIconPlan.Strip.THINK -> R.drawable.chandu_isl_think
            ChanduIconPlan.Strip.SPEAK -> R.drawable.chandu_isl_speak
            ChanduIconPlan.Strip.WORK -> R.drawable.chandu_isl_work
            ChanduIconPlan.Strip.STAR -> R.drawable.chandu_isl_star
        }

        /** पट्टी एक बार खोलो (main thread पर ही island बनता है) */
        fun sheet(c: Context, s: ChanduIconPlan.Strip): Bitmap? = cache.getOrPut(s) {
            try {
                BitmapFactory.decodeResource(c.resources, res(s), BitmapFactory.Options().apply { inScaled = false })
            } catch (e: Exception) { com.dk.assistant.Quiet.note(e); null }
        }
    }
}
