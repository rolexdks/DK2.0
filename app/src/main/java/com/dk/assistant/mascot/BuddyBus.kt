package com.dk.assistant.mascot

/**
 * 26 दिसंबर 2026 (मालिक: "अच्छा काम पूरा होने पर हाथ में चमकता तारा"): काम की सूची ([com.dk.assistant.DoneTasks])
 * में सफल काम जुड़ते ही तैरता चंदू ([com.dk.assistant.FloatBuddy]) तारा पकड़े. Android import नहीं.
 */
object BuddyBus {
    @Volatile var onStar: (() -> Unit)? = null
    fun star() { try { onStar?.invoke() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) } }
}
