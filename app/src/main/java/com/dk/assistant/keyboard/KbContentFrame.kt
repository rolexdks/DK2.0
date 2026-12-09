package com.dk.assistant.keyboard

import android.content.Context
import android.view.View
import android.widget.FrameLayout

/**
 * बटन + पैनल का डिब्बा. ऊँचाई हमेशा बटनों (पहला बच्चा, KbView) जितनी - पैनल (इमोजी, अनुवाद...) उससे
 * लंबा नहीं होता, अंदर scroll होता है. वरना सिस्टम AT_MOST स्क्रीन देता है और पैनल पूरी स्क्रीन ढक लेता.
 */
class KbContentFrame(c: Context) : FrameLayout(c) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val keys = getChildAt(0)
        if (keys == null) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val w = MeasureSpec.getSize(widthMeasureSpec)
        keys.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val h = keys.measuredHeight
        val ws = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
        val hs = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        for (i in 1 until childCount) {
            val v = getChildAt(i)
            if (v.visibility != View.GONE) v.measure(ws, hs)
        }
        setMeasuredDimension(w, h)
    }
}
