package com.dk.assistant.dk2kb

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * 11 दिसंबर 2026 (मालिक: "हर दबाव पर कंपन - जाँचकर पक्का करो कि सच में चलता है").
 *
 * Android 13+ पर USAGE_TOUCH वाला कंपन सिस्टम चुपचाप रोक देता है जब फ़ोन की "Touch feedback" बंद हो या कीबोर्ड की
 * process background मानी जाए. इसलिए 13+ पर सीधा मोटर कंपन USAGE_HARDWARE_FEEDBACK के साथ (background में भी
 * चलने की इजाज़त वाली usage). 13 से नीचे = view.performHapticFeedback (कीबोर्ड की window के लिए सिस्टम खुद) और
 * वह न चले तो सीधा मोटर.
 */
class Dk2Haptic(c: Context) {
    private val vib: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else c.getSystemService(Vibrator::class.java)
    }.getOrNull()

    var enabled = true
    /** आख़िरी दबाने पर: कौन-सा रास्ता चला (जाँच / test के लिए) */
    var lastPath = ""
        private set

    fun tap(v: View?, heavy: Boolean = false) {
        if (!enabled) return
        if (Build.VERSION.SDK_INT >= 33) {
            if (motor(heavy)) { lastPath = "motor:hardware_feedback"; return }
            lastPath = if (view(v)) "view" else "none"
            return
        }
        if (view(v)) { lastPath = "view"; return }
        lastPath = if (motor(heavy)) "motor" else "none"
    }

    @Suppress("DEPRECATION")
    private fun view(v: View?): Boolean = v != null && runCatching {
        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP,
            HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING or (if (Build.VERSION.SDK_INT < 33) HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING else 0))
    }.getOrDefault(false)

    private fun motor(heavy: Boolean): Boolean {
        val vb = vib ?: return false
        if (!vb.hasVibrator()) return false
        return runCatching {
            val e = effect(vb, heavy)
            if (Build.VERSION.SDK_INT >= 33) vb.vibrate(e, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK))
            else @Suppress("DEPRECATION") vb.vibrate(e, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            true
        }.getOrDefault(false)
    }

    private fun effect(vb: Vibrator, heavy: Boolean): VibrationEffect {
        if (Build.VERSION.SDK_INT >= 29 && !vb.hasAmplitudeControl())
            return VibrationEffect.createPredefined(if (heavy) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_CLICK)
        return VibrationEffect.createOneShot(if (heavy) 30L else 20L, if (heavy) 230 else 180)
    }
}
