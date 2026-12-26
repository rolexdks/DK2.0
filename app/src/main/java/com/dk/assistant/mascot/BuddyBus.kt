package com.dk.assistant.mascot

/**
 * 26 दिसंबर 2026 (मालिक: "अच्छा काम पूरा होने पर हाथ में चमकता तारा"): काम की सूची ([com.dk.assistant.DoneTasks])
 * में सफल काम जुड़ते ही तैरता चंदू ([com.dk.assistant.FloatBuddy]) तारा पकड़े. Android import नहीं.
 * 27 दिसंबर 2026: island वाला चंदू ([ChanduIcon]) भी [starAt] देखकर तारा पकड़ता है.
 */
object BuddyBus {
    @Volatile var onStar: (() -> Unit)? = null
    /** आख़िरी सफल काम कब (System.currentTimeMillis), 0 = कभी नहीं */
    @Volatile var starAt: Long = 0L; private set
    fun star() {
        starAt = System.currentTimeMillis()
        try { onStar?.invoke() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }
}
