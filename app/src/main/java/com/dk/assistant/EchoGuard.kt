package com.dk.assistant

import android.content.Context
import com.dk.assistant.onboard.CalibrationPlus
import com.dk.assistant.plus.FeatureFlags

/**
 * 17 दिसंबर 2026 (मालिक का MASTER PROMPT, Module 2): Echo Guard - कैलिब्रेशन में नापी गूँज से DK बोलते समय टोकने की सीमा.
 * बंद (डिफ़ॉल्ट) या नापा नहीं = 1.0 = पहले जैसा. [GeminiLive.applyMicStyle] में MicStyle के गुणक पर लगता है.
 */
object EchoGuard {
    fun leak(c: Context): Int = Prefs.str(c, CalibrationPlus.P_ECHO_LEAK_DB, "").toIntOrNull() ?: -1

    fun factor(c: Context): Double = try {
        val l = leak(c)
        if (l < 0 || !FeatureFlags.on(c, FeatureFlags.ECHO_GUARD)) 1.0 else CalibrationPlus.echoFactor(l)
    } catch (e: Exception) { Quiet.note(e); 1.0 }

    /** कैलिब्रेशन का नतीजा सेव + ज़रूरत हो तो Echo Guard चालू */
    fun save(c: Context, leakDb: Int, noiseDb: Int) {
        Prefs.edit(c) { putString(CalibrationPlus.P_ECHO_LEAK_DB, leakDb.toString()); putString(CalibrationPlus.P_NOISE_DB, noiseDb.toString()) }
        if (CalibrationPlus.echoFactor(leakDb) > 1.0) FeatureFlags.set(c, FeatureFlags.ECHO_GUARD, true)
    }
}
