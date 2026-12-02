package com.dk.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

/**
 * 2 दिसंबर 2026 (मालिक: "लंबे चलने वाले काम के लिए Foreground Service चालू रखो, सही सूचना के साथ, ताकि सिस्टम ऐप को
 * पीछे जाने पर न मारे। साथ में WakeLock सोच-समझकर").
 *
 * जड़: कोडिंग एजेंट का काम सिर्फ़ ऐप के process (CoderSession.scope) में चलता था - कोई foreground service नहीं.
 * ऐप पीछे गया / स्क्रीन बंद हुई = Android process को कभी भी मार सकता था, और खुलते ही काम अपने-आप फिर शुरू होता था.
 *
 * अब: कोडिंग का असली काम शुरू ([CoderSession.launch], task != null) = यह service (type dataSync) + सूचना
 * "DK कोडिंग एजेंट काम कर रहा है • <अभी का कदम>". काम खत्म / रुका = service और सूचना बंद.
 * WakeLock: PARTIAL (स्क्रीन नहीं, सिर्फ़ CPU), हर बार [WAKE_MS] तक - हर नए कदम पर फिर से उतनी देर; काम अटक जाए तो
 * अपने-आप छूट जाता है (बैटरी नहीं जलती). काम खत्म होते ही तुरंत छोड़ा.
 */
class CoderWorkService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val text = intent?.getStringExtra(EXTRA_TEXT).orEmpty()
        try {
            // startForegroundService के बाद startForeground ज़रूरी (वरना Android ऐप बंद करता है) - रोकने वाले संदेश पर भी पहले यही
            val n = notification(this, text)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(NOTIF_ID, n)
            if (intent?.action == ACTION_STOP || !running) { stopNow(); return START_NOT_STICKY }
            inst = this
            holdWake(this)
        } catch (e: Exception) {
            // Android 12+: पीछे से foreground service शुरू करना मना हो सकता है - ऐप न टूटे, काम पहले जैसा चलता रहे
            DKLog.d("CoderWork: foreground service शुरू नहीं हुई: ${e.javaClass.simpleName}: ${e.message?.take(160)}")
            stopNow()
        }
        // सिस्टम ने service मारी = दोबारा अपने-आप नहीं (काम की चौकी CoderHistory में है, ऐप खुलने पर वहीं से)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (inst === this) inst = null
        releaseWake()
        super.onDestroy()
    }

    private fun stopNow() {
        if (inst === this) inst = null
        releaseWake()
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (e: Exception) { Quiet.note(e) }
        stopSelf()
    }

    companion object {
        private const val CHANNEL = "dk_coder_work"
        private const val NOTIF_ID = 4711
        private const val ACTION_STOP = "com.dk.assistant.CODER_WORK_STOP"
        private const val EXTRA_TEXT = "text"
        /** WakeLock एक बार में इतनी देर तक (हर नए कदम पर फिर से) */
        const val WAKE_MS = 10 * 60 * 1000L
        /** सूचना का पाठ इससे जल्दी दोबारा नहीं बदलता (हर लाइन पर नहीं) */
        const val UPDATE_GAP_MS = 2_000L

        @Volatile private var running = false
        @Volatile private var inst: CoderWorkService? = null
        private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
        @Volatile private var lastUpdate = 0L
        private var wake: PowerManager.WakeLock? = null

        /** कोडिंग का काम शुरू */
        fun start(c: Context, task: String) {
            running = true; lastUpdate = System.currentTimeMillis()
            send(c, Intent(c, CoderWorkService::class.java).putExtra(EXTRA_TEXT, CoderHistory.Logic.title(task)))
        }

        /** नया कदम: सूचना का पाठ + WakeLock की मियाद फिर से (बहुत जल्दी-जल्दी नहीं) */
        fun step(c: Context, line: String) {
            if (!running) return
            val now = System.currentTimeMillis()
            if (now - lastUpdate < UPDATE_GAP_MS) return
            lastUpdate = now
            try {
                c.getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, notification(c, line))
                holdWake(c)
            } catch (e: Exception) { Quiet.note(e) }
        }

        /** काम खत्म / रुका / गलती */
        fun stop(c: Context) {
            if (!running) return
            running = false
            releaseWake()
            val s = inst
            if (s != null) { main.post { s.stopNow() }; return }
            // service अभी शुरू हो रही है - वह खुद running = false देखकर रुकेगी; फिर भी संदेश भेजो
            try { c.startService(Intent(c, CoderWorkService::class.java).setAction(ACTION_STOP)) }
            catch (e: Exception) {
                // service पहले ही बंद / पीछे से start मना - सूचना तो हटे
                Quiet.note(e)
                try { c.getSystemService(NotificationManager::class.java)?.cancel(NOTIF_ID) } catch (x: Exception) { Quiet.note(x) }
            }
        }

        private fun send(c: Context, i: Intent) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) c.startForegroundService(i) else c.startService(i)
            } catch (e: Exception) {
                DKLog.d("CoderWork: service नहीं चली (${e.javaClass.simpleName}) - काम ऐप के अंदर चलता रहेगा")
                running = false
            }
        }

        @Synchronized private fun holdWake(c: Context) {
            val w = wake ?: (c.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DK:coder")?.apply { setReferenceCounted(false) }
                ?.also { wake = it } ?: return
            try { w.acquire(WAKE_MS) } catch (e: Exception) { Quiet.note(e) }
        }

        @Synchronized private fun releaseWake() {
            try { wake?.takeIf { it.isHeld }?.release() } catch (e: Exception) { Quiet.note(e) }
        }

        private fun notification(c: Context, line: String): Notification {
            val nm = c.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                nm?.createNotificationChannel(NotificationChannel(CHANNEL, UiLang.s("कोडिंग एजेंट का काम"), NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(c, 7, Intent(c, CodingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(c, CHANNEL)
                else @Suppress("DEPRECATION") Notification.Builder(c)
            return b.setContentTitle(UiLang.s(Prefs.assistantName(c) + " कोडिंग एजेंट काम कर रहा है"))
                .setContentText(SoloVoice.clean(line).lineSequence().firstOrNull().orEmpty().take(120))
                .setSmallIcon(R.drawable.ic_dk)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
        }
    }
}
