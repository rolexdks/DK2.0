package com.dk.assistant.ironlock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.dk.assistant.DKLog
import com.dk.assistant.Quiet
import com.dk.assistant.R

/**
 * 6 दिसंबर 2026: DK आयरन लॉक की हमेशा चलने वाली सेवा (Foreground Service, type specialUse).
 * TIMER / LOCKED में हर सेकंड [IronLock.tick] - ताला दिखाना / हटाना, सूचना में बचा समय.
 * START_STICKY: सिस्टम / क्रैश से मरी तो Android ख़ुद फिर चलाता है; restart पर [IronBoot], और DK की Accessibility
 * हर घटना पर जाँचती है ([IronLock.onEvent]). ओवरले DK के process के साथ ही मरता है - क्रैश में फ़ोन फँसता नहीं.
 */
class IronService : Service() {
    private val h = Handler(Looper.getMainLooper())
    private var lastNote = ""
    private var lastNoteAt = 0L
    private val loop = object : Runnable {
        override fun run() {
            step()
            h.postDelayed(this, if (IronOverlay.showing || IronLock.locked(this@IronService)) TICK_MS else IDLE_TICK_MS)
        }
    }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { poke() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        inst = this
        running = true
        try {
            val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_TIME_CHANGED) }
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(screen, f)
        } catch (e: Exception) { Quiet.note(e) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val n = note(this, "DK आयरन लॉक")
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(NOTIF_ID, n)
        } catch (e: Exception) {
            DKLog.d("आयरन लॉक: foreground सेवा नहीं चली: ${e.javaClass.simpleName}: ${e.message?.take(120)}")
        }
        if (!IronLock.active(this)) { stopNow(); return START_NOT_STICKY }
        h.removeCallbacks(loop); h.post(loop)
        return START_STICKY
    }

    private fun step() {
        val s = try { IronLock.tick(this) } catch (e: Exception) {
            // एक गलती से ताला अटके नहीं - अगली टिक में फिर
            DKLog.d("आयरन लॉक टिक: ${e.message}"); return
        }
        if (s.phase == IronRules.Phase.OFF) { IronOverlay.hide(); stopNow(); return }
        if (s.phase == IronRules.Phase.LOCKED) {
            if (IronAdmin.isOwner(this)) { if (s.show) IronLockActivity.open(this) }
            else if (s.show) IronOverlay.show(this, s) else IronOverlay.hide()
            IronOverlay.update(s); IronLockActivity.update(s)
        }
        val txt = when {
            s.phase == IronRules.Phase.TIMER -> "${IronRules.clock(s.left)} बाद लॉक लगेगा (${IronRules.durLabel(IronStore.lockMin(this))})"
            s.emgActive -> "इमरजेंसी उपयोग: ${IronRules.clock(s.emgLeftMs)} बचे • फिर लॉक"
            else -> "फ़ोन ${IronRules.clock(s.left)} बाद खुलेगा • ${IronRules.badge(s.emgLeft, s.emgMax)}"
        }
        val now = IronStore.elapsed()
        if (txt != lastNote && now - lastNoteAt >= NOTE_GAP_MS) {
            lastNote = txt; lastNoteAt = now
            try { (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID, note(this, txt)) } catch (e: Exception) { Quiet.note(e) }
        }
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        try { unregisterReceiver(screen) } catch (e: Exception) { Quiet.note(e) }
        if (inst === this) inst = null
        running = false
        super.onDestroy()
    }

    private fun stopNow() {
        h.removeCallbacksAndMessages(null)
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (e: Exception) { Quiet.note(e) }
        stopSelf()
    }

    companion object {
        private const val CHANNEL = "dk_iron_lock"
        private const val NOTIF_ID = 4720
        const val TICK_MS = 1_000L
        const val IDLE_TICK_MS = 5_000L
        private const val NOTE_GAP_MS = 15_000L
        @Volatile var running = false
        @Volatile private var inst: IronService? = null

        fun start(c: Context) {
            val i = Intent(c, IronService::class.java)
            try { if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i) }
            catch (e: Exception) { DKLog.d("आयरन लॉक: सेवा शुरू नहीं हुई: ${e.message?.take(120)}") }
        }

        fun stop(c: Context) {
            inst?.let { s -> s.h.post { s.stopNow() } } ?: try { c.stopService(Intent(c, IronService::class.java)) } catch (e: Exception) { Quiet.note(e) }
        }

        /** अभी एक टिक (स्क्रीन चालू / ऐप बदला) */
        fun poke() { inst?.let { s -> s.h.post { s.step() } } }

        fun note(c: Context, text: String): Notification {
            val nm = c.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "DK आयरन लॉक", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
            }
            val open = PendingIntent.getActivity(c, 4720,
                Intent(c, com.dk.assistant.SettingsActivity::class.java).putExtra("section", "ironlock").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(c, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(c)
            return b.setSmallIcon(R.drawable.ic_lock).setContentTitle("DK आयरन लॉक").setContentText(text)
                .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open).build()
        }
    }
}
