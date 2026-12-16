package com.dk.assistant

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 2 दिसंबर 2026: Android 11+ का अपना रिकॉर्ड - "पिछली बार ऐप क्यों बंद हुआ".
 *
 * यह वही जानकारी है जो Android सिस्टम रखता है (ApplicationExitInfo): सिस्टम ने मारा, मेमोरी कम थी,
 * ANR (अटका), native crash, या ऐप ने खुद exitProcess/killProcess किया (REASON_EXIT_SELF).
 * इससे अंदाज़ा नहीं - पक्का पता चलता है कि बंद होने में ऐप का अपना कोड ज़िम्मेदार था या फ़ोन.
 */
object CrashInfo {

    fun reason(r: Int): String = when (r) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "ऐप ने खुद बंद किया (exitProcess / killProcess)"
        ApplicationExitInfo.REASON_SIGNALED -> "सिस्टम के signal से बंद"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "मेमोरी कम थी - Android ने बंद किया"
        ApplicationExitInfo.REASON_CRASH -> "ऐप crash हुआ (Java/Kotlin गलती)"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash (C/C++ हिस्सा)"
        ApplicationExitInfo.REASON_ANR -> "ऐप अटका (ANR) - Android ने रोका"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "ऐप शुरू ही नहीं हो पाया"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "इजाज़त बदलने पर Android ने बंद किया"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "ज़्यादा बैटरी/CPU - Android ने बंद किया"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "आपने खुद बंद किया (Active apps → Stop / force stop)"
        ApplicationExitInfo.REASON_USER_STOPPED -> "आपने खुद बंद किया"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "निर्भर हिस्सा मरा (जैसे WebView)"
        ApplicationExitInfo.REASON_OTHER -> "दूसरी वजह"
        else -> "वजह ${r}"
    }

    /** नई सबसे ऊपर, [max] तक - खाली = Android 11 से नीचे या कुछ नहीं */
    @android.annotation.SuppressLint("NewApi")
    fun recent(c: Context, max: Int = 6): String {
        if (Build.VERSION.SDK_INT < 30) return ""
        return try {
            val am = c.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return ""
            val fmt = SimpleDateFormat("dd MMM HH:mm:ss", Locale.US)
            // 16 दिसंबर 2026 (मालिक: "साफ़ करने के बाद भी दिखता है"): यह Android का अपना रिकॉर्ड है - ऐप इसे मिटा नहीं सकता.
            // इसलिए "सब साफ़ करें" के बाद का ही दिखाओ ([AllLogs.P_CLEARED_AT])
            val since = try { Prefs.long(c, AllLogs.P_CLEARED_AT, 0L) } catch (_: Throwable) { 0L }
            am.getHistoricalProcessExitReasons(c.packageName, 0, if (since > 0) max * 4 else max)
                .filter { AllLogs.afterClear(it.timestamp, since) }
                .sortedByDescending { it.timestamp }
                .take(max)
                .joinToString("\n") { e ->
                    val d = e.description?.trim().orEmpty()
                    fmt.format(Date(e.timestamp)) + " — " + reason(e.reason) + (if (d.isEmpty()) "" else " • " + d.take(120))
                }
        } catch (e: Throwable) { "" }
    }
}
