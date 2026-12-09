package com.dk.assistant.keyboard

/** फ़ोटो धुंधली करना (3 बार box blur ≈ gaussian) - ARGB IntArray पर, Android import नहीं -> JVM test */
object KbBlur {
    fun blur(px: IntArray, w: Int, h: Int, radius: Int): IntArray {
        if (radius < 1 || w < 2 || h < 2) return px
        val a = px.copyOf()
        val b = IntArray(a.size)
        repeat(3) {
            pass(a, b, w, h, radius, true)
            pass(b, a, w, h, radius, false)
        }
        return a
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horiz: Boolean) {
        val len = if (horiz) w else h
        val lines = if (horiz) h else w
        for (l in 0 until lines) {
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            fun at(i: Int): Int {
                val k = i.coerceIn(0, len - 1)
                return if (horiz) src[l * w + k] else src[k * w + l]
            }
            for (i in -r..r) { val c = at(i); sa += c ushr 24; sr += c shr 16 and 0xFF; sg += c shr 8 and 0xFF; sb += c and 0xFF }
            val div = 2 * r + 1
            for (i in 0 until len) {
                val o = if (horiz) l * w + i else i * w + l
                dst[o] = (sa / div shl 24) or (sr / div shl 16) or (sg / div shl 8) or (sb / div)
                val add = at(i + r + 1); val rem = at(i - r)
                sa += (add ushr 24) - (rem ushr 24); sr += (add shr 16 and 0xFF) - (rem shr 16 and 0xFF)
                sg += (add shr 8 and 0xFF) - (rem shr 8 and 0xFF); sb += (add and 0xFF) - (rem and 0xFF)
            }
        }
    }

    /** फ़ोटो का कौन-सा हिस्सा (focus 0..1, zoom 1..3) दिखे - स्रोत में काटने का आयत (left, top, right, bottom) */
    fun crop(srcW: Int, srcH: Int, dstW: Int, dstH: Int, fx: Float, fy: Float, zoom: Float): IntArray {
        val target = dstW.toFloat() / dstH.coerceAtLeast(1)
        var cw = srcW.toFloat(); var ch = cw / target
        if (ch > srcH) { ch = srcH.toFloat(); cw = ch * target }
        cw /= zoom.coerceIn(1f, 3f); ch /= zoom.coerceIn(1f, 3f)
        val l = ((srcW - cw) * fx.coerceIn(0f, 1f)).toInt()
        val t = ((srcH - ch) * fy.coerceIn(0f, 1f)).toInt()
        return intArrayOf(l, t, (l + cw).toInt().coerceAtMost(srcW), (t + ch).toInt().coerceAtMost(srcH))
    }
}
