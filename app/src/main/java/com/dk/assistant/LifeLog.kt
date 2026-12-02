package com.dk.assistant

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * 2 दिसंबर 2026: "ऐप किस क्रम में खुला/बंद हुआ" का रिकॉर्ड.
 *
 * हर Activity के onCreate / onStart / onResume / onPause / onStop / onDestroy और हर Service के
 * onCreate / onStartCommand / onDestroy / onTaskRemoved पर एक छोटी लाइन `lifecycle_log.txt` में लिखी जाती है.
 * इससे पता चलता है: स्क्रीन खुद बंद हुई (onDestroy, isFinishing=true), सिर्फ़ recreate हुई,
 * या प्रोसेस ही मरा (तो अगली लाइन सीधे "Application.onCreate" होगी).
 *
 * लिखना पीछे के धागे पर होता है (मुख्य धागा कभी नहीं रुकता) और कभी exception नहीं फेंकता.
 */
object LifeLog {
    private const val FILE = "lifecycle_log.txt"
    private const val OLD = "lifecycle_log.old.txt"
    private const val MAX_BYTES = 256L * 1024

    @Volatile private var dir: File? = null
    private val fmt = SimpleDateFormat("dd MMM HH:mm:ss.SSS", Locale.US)
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "dk-life-log").apply { isDaemon = true } }

    fun init(c: Context) {
        try { dir = c.applicationContext.filesDir } catch (e: Throwable) { Quiet.note(e) }
    }

    fun add(what: String) {
        val line = (try { fmt.format(Date()) } catch (_: Throwable) { "" }) + " | " + what
        try { DKLog.d("LIFE $what") } catch (ignore: Throwable) { }
        val d = dir ?: return
        try {
            io.execute {
                try {
                    val f = File(d, FILE)
                    if (f.length() > MAX_BYTES) { val old = File(d, OLD); old.delete(); f.renameTo(old) }
                    f.appendText(line + "\n")
                } catch (e: Throwable) { Quiet.note(e) }
            }
        } catch (e: Throwable) { Quiet.note(e) }
    }

    fun read(c: Context): String = try {
        val d = c.filesDir
        val old = File(d, OLD)
        (if (old.exists()) old.readText() else "") + File(d, FILE).let { if (it.exists()) it.readText() else "" }
    } catch (e: Throwable) { "" }

    fun clear(c: Context) {
        try { File(c.filesDir, FILE).delete(); File(c.filesDir, OLD).delete() } catch (e: Throwable) { Quiet.note(e) }
    }

    /** Application में एक बार जुड़ता है - हर स्क्रीन का पूरा सफ़र */
    object Trace : Application.ActivityLifecycleCallbacks {
        private fun name(a: Activity) = a.javaClass.simpleName

        override fun onActivityCreated(a: Activity, b: Bundle?) = add("Activity ${name(a)} onCreate (savedState=${b != null})")
        override fun onActivityStarted(a: Activity) = add("Activity ${name(a)} onStart")
        override fun onActivityResumed(a: Activity) = add("Activity ${name(a)} onResume")
        override fun onActivityPaused(a: Activity) = add("Activity ${name(a)} onPause")
        override fun onActivityStopped(a: Activity) = add("Activity ${name(a)} onStop")
        override fun onActivitySaveInstanceState(a: Activity, b: Bundle) = Unit
        override fun onActivityDestroyed(a: Activity) =
            add("Activity ${name(a)} onDestroy (isFinishing=${a.isFinishing}, changingConfigurations=${a.isChangingConfigurations})")
    }

    /** एक छोटा हेडर - crash/log के साथ फ़ोन की जानकारी */
    fun device(c: Context): String = try {
        val mi = android.app.ActivityManager.MemoryInfo()
        (c.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(mi)
        "Android ${Build.VERSION.SDK_INT} • ${Build.MANUFACTURER} ${Build.MODEL} • " +
            "मुक्त मेमोरी ${mi.availMem / (1024 * 1024)}MB / ${mi.totalMem / (1024 * 1024)}MB • " +
            "ऐप heap ${(Runtime.getRuntime().totalMemory() / (1024 * 1024))}MB"
    } catch (e: Throwable) { "Android ${Build.VERSION.SDK_INT}" }
}
