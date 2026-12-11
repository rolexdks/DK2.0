package com.dk.assistant.typewriter

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * 9 दिसंबर 2026 (मालिक: "वाइब्रेशन चालू है फिर भी कीबोर्ड वाइब्रेट नहीं होता - कारण खोजो, हल्का / मध्यम / तेज़"):
 *
 * पहले कंपन कहाँ रुकता था (TwSound.haptic):
 *  1) सिर्फ़ Vibrator.vibrate(effect) - बिना VibrationAttributes / AudioAttributes. Android 12+ पर बिना "touch" usage वाला
 *     कंपन, अगर कीबोर्ड की process उस समय foreground नहीं मानी गई, तो सिस्टम चुपचाप छोड़ देता है (IGNORED_BACKGROUND).
 *  2) view.performHapticFeedback(KEYBOARD_TAP) कभी नहीं बुलाया - यही रास्ता Gboard / AOSP कीबोर्ड लेते हैं: कंपन सिस्टम
 *     (WindowManager) खुद कीबोर्ड की window के लिए करता है, इसलिए background वाली रोक नहीं लगती.
 *  3) झटका बहुत छोटा और धीमा था: डिफ़ॉल्ट 35% = 15ms, ताक़त 108/255. बहुत फ़ोनों की मोटर (ERM) इतने में घूमती ही नहीं.
 *  4) Android 12+ में Vibrator सीधे लेने की जगह VibratorManager.defaultVibrator होना चाहिए.
 *
 * अब: हर दबाने पर दोनों रास्ते - (क) view.performHapticFeedback (KEYBOARD_TAP / CLOCK_TICK / VIRTUAL_KEY, FLAG_IGNORE_VIEW_SETTING,
 * Android 12 तक FLAG_IGNORE_GLOBAL_SETTING भी), (ख) VibratorManager का Vibrator + EFFECT_TICK / EFFECT_CLICK / EFFECT_HEAVY_CLICK
 * (Android 10+) या createOneShot, USAGE_TOUCH (13+) / SONIFICATION (8-12) के साथ. जो सिस्टम चलने दे, वही महसूस होता है.
 * Android 13+ पर फ़ोन की "Touch feedback" बंद हो तो सिस्टम दोनों रोकता है - इसे [diagnose] साफ़ बताता है (Settings में दिखता है).
 */
class TwHaptic(private val c: Context) {
    enum class Level(val id: String, val title: String) {
        OFF("off", "बंद"), LIGHT("light", "हल्का"), MEDIUM("medium", "मध्यम"), STRONG("strong", "तेज़");

        companion object {
            fun of(id: String?): Level = values().firstOrNull { it.id == id } ?: MEDIUM
        }
    }

    private val vib: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else c.getSystemService(Vibrator::class.java)
    }.getOrNull()

    var level: Level = Level.MEDIUM

    /** आख़िरी दबाने पर क्या हुआ (जाँच के लिए; टेक्स्ट नहीं) */
    var lastView: Boolean? = null
        private set
    var lastMotor: Boolean? = null
        private set

    fun load(ctx: Context) { level = TwPrefs.haptic(ctx) }

    fun tap(v: View?) {
        val l = level
        if (l == Level.OFF) return
        lastView = v?.let { runCatching { it.performHapticFeedback(viewConst(l), viewFlags(Build.VERSION.SDK_INT)) }.getOrDefault(false) }
        lastMotor = motor(l)
    }

    private fun motor(l: Level): Boolean {
        val vb = vib ?: return false
        if (!vb.hasVibrator()) return false
        return runCatching {
            val e = effect(l, vb)
            // 11 दिसंबर 2026 (मालिक: "Haptic चालू है फिर भी कंपन नहीं"): जड़ - Android 13+ पर USAGE_TOUCH वाला कंपन (1) फ़ोन की
            // "Touch feedback" बंद हो तो सिस्टम पूरा दबा देता है (intensity 0), और (2) कीबोर्ड की process background मानी जाए तो
            // IGNORED_BACKGROUND. उसी समय view वाला रास्ता भी उसी सेटिंग से बंद = कुछ भी नहीं हिलता. USAGE_HARDWARE_FEEDBACK
            // (बटन / कीबोर्ड जैसा असली "छूने का झटका") दोनों रोक से बाहर है - DK Settings में चुना कंपन अब हमेशा महसूस होता है.
            if (Build.VERSION.SDK_INT >= 33) vb.vibrate(e, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK))
            else @Suppress("DEPRECATION") vb.vibrate(e, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            true
        }.getOrDefault(false)
    }

    private fun effect(l: Level, vb: Vibrator): VibrationEffect {
        val (ms, amp) = spec(l)
        // मोटर ताक़त नहीं बदल सकती = predefined असर (सिस्टम खुद सही झटका चुनता है), वरना अपना छोटा तेज़ झटका
        if (Build.VERSION.SDK_INT >= 29 && !vb.hasAmplitudeControl()) {
            return VibrationEffect.createPredefined(when (l) {
                Level.LIGHT -> VibrationEffect.EFFECT_TICK
                Level.STRONG -> VibrationEffect.EFFECT_HEAVY_CLICK
                else -> VibrationEffect.EFFECT_CLICK
            })
        }
        return VibrationEffect.createOneShot(ms, amp)
    }

    /** फ़ोन की सिस्टम सेटिंग "Touch feedback / Haptic feedback" चालू? */
    fun systemTouchOn(): Boolean =
        runCatching { Settings.System.getInt(c.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0 }.getOrDefault(true)

    /** कंपन क्यों नहीं आ रहा - हर कारण एक पंक्ति (खाली = सब ठीक) */
    fun diagnose(): List<String> {
        val out = ArrayList<String>()
        if (level == Level.OFF) out.add("DK कीबोर्ड में कंपन \"बंद\" चुना है")
        val vb = vib
        if (vb == null || !vb.hasVibrator()) out.add("इस फ़ोन में कंपन मोटर नहीं मिली")
        if (!systemTouchOn()) out.add(
            if (Build.VERSION.SDK_INT >= 33) "फ़ोन की सेटिंग में \"Touch feedback / Haptic feedback\" बंद है - DK फिर भी सीधे मोटर (hardware feedback) से कंपन करता है"
            else "फ़ोन की सेटिंग में \"Touch feedback\" बंद है (DK फिर भी सीधे मोटर से कंपन करता है)")
        val pm = runCatching { c.getSystemService(PowerManager::class.java) }.getOrNull()
        if (pm?.isPowerSaveMode == true) out.add("बैटरी सेवर चालू है - कई फ़ोन इसमें छूने का कंपन बंद कर देते हैं")
        val am = runCatching { c.getSystemService(AudioManager::class.java) }.getOrNull()
        if (am?.ringerMode == AudioManager.RINGER_MODE_SILENT) out.add("फ़ोन पूरा साइलेंट (कंपन भी बंद) मोड में है")
        return out
    }

    companion object {
        /** हर ताक़त: (ms, ताक़त 1..255). पुराना 12-22ms / 108 बहुत हल्का था */
        fun spec(l: Level): Pair<Long, Int> = when (l) {
            Level.OFF -> 0L to 0
            Level.LIGHT -> 14L to 110
            Level.MEDIUM -> 22L to 190
            Level.STRONG -> 34L to 255
        }

        fun viewConst(l: Level): Int = when (l) {
            Level.LIGHT -> HapticFeedbackConstants.CLOCK_TICK
            Level.STRONG -> HapticFeedbackConstants.VIRTUAL_KEY
            else -> HapticFeedbackConstants.KEYBOARD_TAP
        }

        @Suppress("DEPRECATION")
        fun viewFlags(sdk: Int): Int = HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING or
            (if (sdk < 33) HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING else 0)
    }
}
