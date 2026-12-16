package com.dk.assistant.agent.core

/**
 * 16 दिसंबर 2026 (DK कंप्यूटर एजेंट ऑडिट): x,y वाले टैप / स्वाइप की जाँच.
 *
 * जड़ (ऑडिट): AgentRunner AI को screenshot 540px चौड़ा भेजता है ([com.dk.assistant.DKAccessibilityService.screenshotBase64])
 * पर "SCREEN SIZE" असली pixels (जैसे 1080x2400) और `tap` का नियम "screen pixel" - चित्र छोटा है यह AI को कहीं नहीं बताया जाता था.
 * चित्र देखकर दिया x,y = असली जगह का आधा (गलत बटन). साथ ही ऋण (negative) x,y पर GestureDescription गलती फेंकता था.
 *
 * pure Kotlin -> JVM unit test.
 */
object TapGuard {
    /** screenshot की चौड़ाई (DKAccessibilityService.screenshotBase64 का default) */
    const val SHOT_W = 540

    /** स्क्रीन के बाहर कितनी छूट (नीचे की navigation पट्टी displayMetrics में नहीं गिनी जाती) */
    private const val SLACK = 0.12f

    /** ठीक x,y (स्क्रीन के अंदर खिसकाया) या null = बेतुका (NaN / बहुत बाहर) */
    fun fit(x: Float, y: Float, w: Int, h: Int): Pair<Float, Float>? {
        if (w <= 0 || h <= 0 || x.isNaN() || y.isNaN() || x.isInfinite() || y.isInfinite()) return null
        if (x < -w * SLACK || y < -h * SLACK || x > w * (1 + SLACK) || y > h * (1 + SLACK)) return null
        return x.coerceIn(1f, w - 1f) to y.coerceIn(1f, h * (1 + SLACK))
    }

    /** AI के लिए: चित्र छोटा है, x,y असली स्क्रीन pixels में दो */
    fun shotNote(screenW: Int, screenH: Int, shotW: Int = SHOT_W): String {
        if (screenW <= 0 || screenH <= 0) return ""
        val sw = shotW.coerceAtMost(screenW).coerceAtLeast(1)
        val sh = (screenH.toLong() * sw / screenW).toInt()
        val k = screenW.toFloat() / sw
        return "SCREENSHOT NOTE: the attached screenshot is scaled to ${sw}x$sh, the real screen is ${screenW}x$screenH. " +
            "Prefer {\"type\":\"click\",\"id\":N} from SCREEN ELEMENTS. If you must use tap/swipe, x,y MUST be REAL SCREEN pixels " +
            "(screenshot x,y multiplied by ${"%.2f".format(java.util.Locale.US, k)})."
    }
}
