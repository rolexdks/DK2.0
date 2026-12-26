package com.dk.assistant.mascot

import com.dk.assistant.WorkState

/**
 * 27 दिसंबर 2026 (मालिक: "island में जहाँ DK का icon दिखता है, वहाँ यह चंदू दिखे और अपने सब काम करे").
 * island का निशान सिर्फ़ 22-34 dp का है - वहाँ दूसरा Filament engine चलाना बैटरी/GPU पर भारी. इसलिए असली 3D
 * मॉडल (mascot/dk_chandu.glb) से ही render किए हुए छोटे frame (res/drawable-nodpi/chandu_isl_*.webp, हर पट्टी में
 * [FRAMES] frame) - ये 2D frame हैं, live 3D नहीं. Android import नहीं (test हो सके).
 */
object ChanduIconPlan {
    const val FRAMES = 12
    const val FRAME_PX = 120
    const val FPS = 10
    /** काम पूरा = कितनी देर तारा पकड़े */
    const val STAR_MS = 3200L

    enum class Strip(val file: String) {
        IDLE("chandu_isl_idle"), LISTEN("chandu_isl_listen"), THINK("chandu_isl_think"),
        SPEAK("chandu_isl_speak"), WORK("chandu_isl_work"), STAR("chandu_isl_star"),
    }

    fun strip(state: WorkState, starAtMs: Long, nowMs: Long): Strip =
        if (starAtMs > 0L && nowMs - starAtMs in 0L until STAR_MS) Strip.STAR
        else when (state) {
            WorkState.IDLE -> Strip.IDLE
            WorkState.LISTENING -> Strip.LISTEN
            WorkState.THINKING -> Strip.THINK
            WorkState.SPEAKING -> Strip.SPEAK
            WorkState.WORKING -> Strip.WORK
        }

    fun frameAt(ms: Long): Int = ((ms * FPS / 1000L) % FRAMES).toInt()
}
