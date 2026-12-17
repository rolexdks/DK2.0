package com.dk.assistant.dkkb

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.concurrent.Executors

/**
 * 17 दिसंबर 2026 (मालिक: "वाइब्रेशन अच्छा सा फील नहीं हो रहा है... वाइब्रेशन बढ़ाने का भी ऑप्शन होना चाहिए, जितना बढ़ाना है
 * उतना बढ़ा सके"): जड़ - पहले हर टैप पर सिर्फ़ View.performHapticFeedback(KEYBOARD_TAP) था: ताक़त फ़ोन तय करता था (कई फ़ोन पर
 * बहुत हल्की या बंद), बदलने का कोई रास्ता नहीं, और यह main thread पर system को binder call था (आवाज़ से पहले).
 * अब अपना कंपन: [strength] 10-100% (⚙ पैनल), छोटा साफ़ झटका (टाइपराइटर की चोट जैसा, भिनभिनाहट नहीं), अलग thread पर.
 */
class DkHaptics(context: Context) {
    private val vib: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()
    private val amp = runCatching { vib?.hasAmplitudeControl() == true }.getOrDefault(false)
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "dk-haptics").apply { isDaemon = true } }

    var enabled = true
    /** 10-100 (%) */
    var strength = DEFAULT
        set(v) { field = v.coerceIn(MIN, MAX) }

    /** आख़िरी झटके का हिसाब - test */
    var lastMs = 0L
        private set
    var lastAmp = 0
        private set

    /** बटन दबा: [heavy] = Space / ⌫ / Enter (थोड़ा भारी), [light] = cursor खिसकना / विकल्प खुलना (हल्की टिक) */
    fun tap(heavy: Boolean = false, light: Boolean = false) {
        if (!enabled) return
        val v = vib ?: return
        val f = strength / 100f * when { light -> LIGHT; heavy -> HEAVY; else -> 1f }
        lastMs = durationFor(f, amp)
        lastAmp = amplitudeFor(f)
        val ms = lastMs; val a = lastAmp
        worker.execute {
            runCatching {
                if (amp) v.vibrate(VibrationEffect.createOneShot(ms, a))
                else v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
    }

    fun release() { worker.shutdownNow() }

    companion object {
        const val MIN = com.dk.assistant.dk2kb.Dk2Prefs.VIBE_MIN
        const val MAX = com.dk.assistant.dk2kb.Dk2Prefs.VIBE_MAX
        const val DEFAULT = com.dk.assistant.dk2kb.Dk2Prefs.VIBE_DEFAULT
        const val HEAVY = 1.25f
        const val LIGHT = 0.5f
        /** ताक़त (0..1.25) → तीव्रता 1-255: 10% पर भी महसूस हो (≈55), 100% = पूरी (255) */
        fun amplitudeFor(f: Float): Int = (AMP_MIN + (AMP_MAX - AMP_MIN) * f.coerceIn(0f, 1f)).toInt().coerceIn(1, AMP_MAX)
        /**
         * लंबाई: तीव्रता बदल सकने वाले फ़ोन पर छोटा साफ़ झटका 12-22ms (टाइपराइटर की चोट); जिन फ़ोन पर तीव्रता नहीं बदलती,
         * वहाँ ताक़त = लंबाई (6-40ms).
         */
        fun durationFor(f: Float, ampControl: Boolean): Long =
            if (ampControl) (MS_MIN + (MS_MAX - MS_MIN) * f.coerceIn(0f, 1.25f) / 1.25f).toLong()
            else (NO_AMP_MS_MIN + (NO_AMP_MS_MAX - NO_AMP_MS_MIN) * f.coerceIn(0f, 1.25f) / 1.25f).toLong()
        private const val AMP_MIN = 55f
        private const val AMP_MAX = 255
        private const val MS_MIN = 12f
        private const val MS_MAX = 22f
        private const val NO_AMP_MS_MIN = 6f
        private const val NO_AMP_MS_MAX = 40f
    }
}
