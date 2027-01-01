package com.dk.assistant

import android.os.Handler
import android.os.Looper
import android.util.Log

/** Chhota sa logger: Logcat me bhi likhta hai aur app screen par bhi dikhata hai. */
object DKLog {
    private val lines = ArrayDeque<String>()
    private val main: Handler? by lazy {
        try { Handler(Looper.getMainLooper()) } catch (_: Throwable) { null }
    }
    var listener: ((String) -> Unit)? = null
    /** ऑडिट 13 नवंबर 2026: Logcat में सिर्फ़ debug build पर (DKApp तय करता है). Release APK में बातचीत / key वाली
     *  लाइनें Logcat (adb से कोई भी पढ़ सके) में नहीं जातीं - ऐप की डिबग लॉग स्क्रीन और Inspector पहले जैसे */
    @Volatile var toLogcat = false

    private val fmt = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US)
    private var postQueued = false
    /** नवंबर 2026 (स्मूथ): पहले हर लाइन पर 300 लाइनें जोड़कर स्क्रीन को भेजी जाती थीं (कोई देख न रहा हो तब भी).
     *  अब सिर्फ़ जब लॉग स्क्रीन खुली हो, और कई लाइनें मिलकर एक बार (~10/sec) */
    private val emit = Runnable {
        val all = synchronized(this) { postQueued = false; if (listener == null) null else lines.joinToString("\n") }
        if (all != null) listener?.invoke(all)
    }

    @Synchronized
    fun d(msg: String) {
        // 1 जनवरी 2027 (मालिक): आधार / PAN / OTP / खाते के अंक log में कभी नहीं ([com.dk.assistant.agentic.Redact.log])
        val safe = try { com.dk.assistant.agentic.Redact.log(msg) } catch (ex: Throwable) { Quiet.note(ex); msg }
        if (toLogcat) try { Log.d("DK", safe) } catch (ex: Throwable) { Quiet.note(ex) }
        val line = fmt.format(java.util.Date()) + " " + safe
        lines.addLast(line)
        // नवंबर 2026: DK Inspector के लिए फ़ाइल में भी (ऐप बंद होने पर भी बचे) - key/बातचीत छिपाकर, अलग thread पर
        DKBug.logFile?.append(System.currentTimeMillis(), line)
        while (lines.size > 300) lines.removeFirst()
        if (listener != null && !postQueued) { postQueued = true; main?.postDelayed(emit, 100) }
    }

    /**
     * 29 नवंबर 2026 (मालिक: "खाली catch blocks में DKLog.d जोड़कर errors को log करो").
     * पहले कुछ जगह खाली catch (बिना body) था - गलती बिना निशान गायब. अब वहाँ यही (जगह "फ़ाइल.काम" + गलती):
     * काम पहले जैसा ही चलता है (यह कभी कुछ नहीं फेंकता), पर गलती [Quiet] में गिनी जाती है और डिबग लॉग /
     * Inspector फ़ाइल में एक लाइन आती है. रुकवाया गया काम (CancellationException / Interrupted) गलती नहीं - चुप.
     * कैमरा frame जैसी बार-बार वाली जगहें लॉग न भर दें: हर [where] की लाइन [CAUGHT_GAP_MS] में एक बार.
     */
    fun caught(where: String, e: Throwable) {
        try {
            if (e is kotlinx.coroutines.CancellationException || e is InterruptedException) return
            Quiet.note(e)
            if (!caughtDue(where, System.currentTimeMillis())) return
            val m = e.message?.let { ": " + com.dk.assistant.inspector.InspectorCore.redact(it.take(160)) } ?: ""
            d("catch $where: ${e.javaClass.simpleName}$m")
        } catch (ignore: Throwable) { /* लॉग खुद कभी न टूटे */ }
    }

    const val CAUGHT_GAP_MS = 5_000L
    private const val CAUGHT_MAX = 300
    private val caughtAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** इस जगह की लाइन अभी लिखनी है? (pure - JVM test) */
    internal fun caughtDue(where: String, now: Long): Boolean {
        val last = caughtAt[where]
        if (last != null && now - last in 0 until CAUGHT_GAP_MS) return false
        if (last == null && caughtAt.size >= CAUGHT_MAX) caughtAt.clear()
        caughtAt[where] = now
        return true
    }

    internal fun caughtReset() = caughtAt.clear()

    @Synchronized
    fun clear() { lines.clear(); main?.post { listener?.invoke("") } }

    @Synchronized
    fun all(): String = lines.joinToString("\n")
}