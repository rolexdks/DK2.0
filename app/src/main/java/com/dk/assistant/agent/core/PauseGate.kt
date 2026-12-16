package com.dk.assistant.agent.core

import kotlinx.coroutines.delay

/**
 * 16 दिसंबर 2026 (DK कंप्यूटर एजेंट ऑडिट): चलते काम को "रोकें (Pause)" / "आगे बढ़ाएँ (Resume)".
 * पहले सिर्फ़ Stop (पूरा काम रद्द) था. Pause = अगला कदम शुरू होने से पहले काम ठहरता है (चल रहा कदम पूरा होता है), Resume = वहीं से आगे.
 * pure Kotlin (coroutines) -> JVM unit test.
 */
class PauseGate {
    @Volatile var paused: Boolean = false
        private set
    /** Pause रहते बीता कुल समय (ms) - समय-सीमा वाले काम इसे नहीं गिनते */
    @Volatile var pausedMs: Long = 0L
        private set

    fun pause() { paused = true }
    fun resume() { paused = false }

    /** Pause हो तो resume होने तक रुको (cancel होते ही बाहर). true = रुका था */
    suspend fun await(stepMs: Long = 250L): Boolean {
        if (!paused) return false
        while (paused) { delay(stepMs); pausedMs += stepMs }
        return true
    }
}
