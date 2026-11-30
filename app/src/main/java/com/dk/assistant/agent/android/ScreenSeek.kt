package com.dk.assistant.agent.android

import android.os.Build
import android.view.WindowManager
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.Prefs
import com.dk.assistant.ScreenLook
import com.dk.assistant.agent.core.SeeTap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 30 नवंबर 2026 (मालिक: "काम करते समय स्क्रीन देखता रहे - देखकर बटन दबाए"): नाम/ID से बटन न मिले तो screenshot देखकर उसकी जगह.
 * निजता: सिर्फ़ जब मालिक ने "स्क्रीन देखना" चालू किया हो; पासवर्ड वाली स्क्रीन / लॉक फ़ोन = कभी नहीं.
 */
object ScreenSeek {
    suspend fun find(svc: DKAccessibilityService, what: String): Pair<Int, Int>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        if (!Prefs.screenshot(svc)) { DKLog.d("स्क्रीन देखकर बटन: स्क्रीन देखना बंद है"); return null }
        if (svc.hasPasswordField()) return null
        val km = svc.getSystemService(android.app.KeyguardManager::class.java)
        if (km?.isKeyguardLocked == true) return null
        val keys = Prefs.liveGeminiKeys(svc)
        if (keys.isEmpty()) return null
        val img = svc.screenshotBase64(width = 720, quality = 70) ?: return null
        val text = try { svc.readScreen().text } catch (_: Exception) { "" }
        val b = svc.getSystemService(WindowManager::class.java)?.maximumWindowMetrics?.bounds ?: return null
        val reply = withContext(Dispatchers.IO) { ScreenLook.vision(keys, SeeTap.prompt(what, text), img, svc) }
        val p = SeeTap.parse(reply, b.width(), b.height())
        DKLog.d("स्क्रीन देखकर बटन \"${what.take(30)}\": ${if (p != null) "मिला" else "नहीं मिला"}")
        return p
    }
}
