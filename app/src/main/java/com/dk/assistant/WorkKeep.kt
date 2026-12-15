package com.dk.assistant

import android.content.Context
import android.os.PowerManager

/**
 * 15 दिसंबर 2026 (मालिक: "ऐप बदलने, स्क्रीन बंद होने पर भी काम चलता रहे; बैटरी की रोक से सेवा बंद न हो"). कई कामों की सूची
 * चलते समय: हमेशा-चालू सेवा ([KeepAliveService], notification वाली) शुरू + CPU जागता रहे (PARTIAL wake lock, ज़्यादा से
 * ज़्यादा [MAX_MS], सूची ख़त्म = तुरंत छोड़ो). बैटरी की रोक हटी नहीं = लॉग में साफ़ (DK ऐप खुलने पर पहले जैसा "बैटरी रोक हटाएँ").
 */
object WorkKeep {
    const val MAX_MS = 20 * 60_000L
    private var lock: PowerManager.WakeLock? = null

    @Synchronized fun begin(c: Context) {
        try { Setup.startKeepAlive(c) } catch (e: Exception) { Quiet.note(e) }
        try {
            if (lock?.isHeld != true) lock = (c.getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DK:tasklist").apply { setReferenceCounted(false); acquire(MAX_MS) }
        } catch (e: Exception) { Quiet.note(e) }
        if (!Setup.batteryExempt(c)) DKLog.d("काम-सूची: बैटरी की रोक अभी हटी नहीं - Android सेवा रोक सकता है (Settings › DK चालू रखें)")
    }

    @Synchronized fun end() {
        try { lock?.takeIf { it.isHeld }?.release() } catch (e: Exception) { Quiet.note(e) }
        lock = null
    }
}
