package com.dk.assistant.caption

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * 31 दिसंबर 2026 (मालिक: "कर्सर वहाँ जा रहा था, लेकिन टैप नहीं कर पा रहा था"): DK का अपना टैप / स्वाइप (dispatchGesture)
 * असली उँगली जैसा सबसे ऊपर वाली खिड़की पर गिरता है. उसी जगह चंदू या नतीजे वाला कार्ड हो = टैप DK की अपनी खिड़की खा जाती थी.
 * अब हर gesture के पल DK की छूने लायक खिड़कियाँ आर-पार (FLAG_NOT_TOUCHABLE), gesture पूरा होते ही वापस.
 *
 * खिड़कियाँ [add] से अपना switch देती हैं: true = आर-पार हो जाओ, false = पहले जैसी. main thread पर चलता है.
 */
object GesturePass {
    private val hooks = CopyOnWriteArrayList<(Boolean) -> Unit>()
    private val depth = AtomicInteger(0)
    /** आर-पार होने का बदलाव WindowManager तक पहुँचे - फिर gesture */
    const val SETTLE_MS = 48L

    fun add(h: (Boolean) -> Unit) { hooks.addIfAbsent(h) }
    fun remove(h: (Boolean) -> Unit) { hooks.remove(h) }
    val passing: Boolean get() = depth.get() > 0

    suspend fun <T> around(block: suspend () -> T): T {
        if (hooks.isEmpty()) return block()
        val first = depth.getAndIncrement() == 0
        if (first) {
            withContext(Dispatchers.Main) { hooks.forEach { runCatching { it(true) } } }
            delay(SETTLE_MS)
        }
        try {
            return block()
        } finally {
            if (depth.decrementAndGet() == 0) withContext(NonCancellable + Dispatchers.Main) { hooks.forEach { runCatching { it(false) } } }
        }
    }
}
