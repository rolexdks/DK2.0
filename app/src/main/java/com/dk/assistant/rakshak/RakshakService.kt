package com.dk.assistant.rakshak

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
import com.dk.assistant.DKLog
import com.dk.assistant.Quiet
import com.dk.assistant.R

/**
 * 18 दिसंबर 2026 (मालिक): **DK प्रोटेक्टर** की हमेशा चलने वाली सेवा (Foreground Service).
 * प्रोटेक्टर चालू = DK का process पीछे ज़िंदा रहता है (ऐप बंद, Live बंद, फ़ोन लॉक - तब भी SMS / notification तुरंत सुने जाएँ).
 * START_STICKY: Android ने मारा तो खुद फिर चलती है; फ़ोन चालू होने पर [RakshakBoot] से.
 * सायरन चल रहा हो तो notification में पूरी स्क्रीन की चेतावनी (fullScreenIntent) - लॉक स्क्रीन के ऊपर [RakshakActivity].
 */
class RakshakService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val n = note(this)
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(NOTIF_ID, n)
        } catch (e: Exception) {
            DKLog.d("${ProtectorRules.NAME}: सेवा foreground नहीं हुई: ${e.javaClass.simpleName}: ${e.message?.take(120)}")
        }
        if (!Rakshak.on(this) && !Rakshak.active) {
            try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (e: Exception) { Quiet.note(e) }
            stopSelf(); running = false
            return START_NOT_STICKY
        }
        running = true
        return START_STICKY
    }

    override fun onDestroy() { running = false; super.onDestroy() }

    companion object {
        private const val CHANNEL = "dk_protector"
        private const val CHANNEL_ALERT = "dk_protector_alert"
        private const val NOTIF_ID = 4731
        private const val ALERT_ID = 4732
        @Volatile var running = false

        /** चालू करो (स्विच ऑन / फ़ोन चालू / कोड आया) - न चले तो भी बाकी काम चलता है */
        fun start(c: Context) {
            val i = Intent(c, RakshakService::class.java)
            try { if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i) }
            catch (e: Exception) { DKLog.d("${ProtectorRules.NAME}: सेवा शुरू नहीं हुई: ${e.message?.take(120)}") }
        }

        /** स्विच बंद / सायरन रुका = notification ताज़ा (बंद हो तो सेवा भी बंद) */
        fun refresh(c: Context) {
            if (Rakshak.on(c) || Rakshak.active) { if (running) try { nm(c).notify(NOTIF_ID, note(c)) } catch (e: Exception) { Quiet.note(e) } else start(c) }
            else try { c.stopService(Intent(c, RakshakService::class.java)) } catch (e: Exception) { Quiet.note(e) }
        }

        private fun nm(c: Context) = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        private fun channels(c: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val m = nm(c)
            if (m.getNotificationChannel(CHANNEL) == null)
                m.createNotificationChannel(NotificationChannel(CHANNEL, ProtectorRules.NAME, NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
            if (m.getNotificationChannel(CHANNEL_ALERT) == null)
                m.createNotificationChannel(NotificationChannel(CHANNEL_ALERT, ProtectorRules.NAME + " - चेतावनी", NotificationManager.IMPORTANCE_HIGH).apply {
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                })
        }

        private fun note(c: Context): Notification {
            channels(c)
            val alarm = Rakshak.active
            val ch = if (alarm) CHANNEL_ALERT else CHANNEL
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(c, ch) else @Suppress("DEPRECATION") Notification.Builder(c)
            b.setSmallIcon(R.drawable.ic_lock).setOngoing(true).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
            if (alarm) {
                val full = PendingIntent.getActivity(c, NOTIF_ID, Intent(c, RakshakActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                // 19 दिसंबर 2026: लॉक स्क्रीन पर कुछ न दिखे (काली स्क्रीन) - notification का text छिपा
                b.setVisibility(Notification.VISIBILITY_SECRET)
                b.setContentTitle("⚠ यह फ़ोन आपका नहीं है").setContentText(ProtectorRules.screen(com.dk.assistant.Prefs.userName(c), Rakshak.trusted(c)))
                    .setCategory(Notification.CATEGORY_ALARM).setFullScreenIntent(full, true).setContentIntent(full)
            } else {
                val open = PendingIntent.getActivity(c, NOTIF_ID + 1,
                    Intent(c, com.dk.assistant.SettingsActivity::class.java).putExtra("section", "rakshak").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                b.setContentTitle(ProtectorRules.NAME + " चालू").setContentText("फ़ोन सुरक्षित - खो जाए तो किसी भी फ़ोन से गुप्त कोड भेजें").setContentIntent(open)
            }
            return b.build()
        }

        /** मालिक के लिए एक बार की ख़बर (जैसे: 5 बार ग़लत कोड) - पिन कभी नहीं */
        fun alert(c: Context, text: String) {
            try {
                channels(c)
                val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(c, CHANNEL_ALERT) else @Suppress("DEPRECATION") Notification.Builder(c)
                nm(c).notify(ALERT_ID, b.setSmallIcon(R.drawable.ic_lock).setContentTitle(ProtectorRules.NAME).setContentText(text)
                    .setStyle(Notification.BigTextStyle().bigText(text)).setAutoCancel(true).build())
            } catch (e: Exception) { Quiet.note(e) }
        }
    }
}
