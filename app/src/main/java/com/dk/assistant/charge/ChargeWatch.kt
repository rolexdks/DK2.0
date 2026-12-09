package com.dk.assistant.charge

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.dk.assistant.DKLog
import com.dk.assistant.Quiet
import com.dk.assistant.R

/**
 * 9 दिसंबर 2026: चार्जर लगा / हटा पहचानना और DK चार्जिंग स्क्रीन खोलना - Android के नियमों के अंदर.
 *
 * - Android 8+ पर POWER_CONNECTED manifest receiver को नहीं मिलता, इसलिए DK का process चलते समय
 *   एक runtime receiver (बाहर से बंद = NOT_EXPORTED). सेटिंग बंद = कोई receiver नहीं.
 * - सिर्फ़ चार्जिंग के दौरान BATTERY_CHANGED सुनते हैं (बचा समय सीखने को); चार्जर हटते ही बंद.
 * - स्क्रीन तभी खुलती है जब फ़ोन बंद / लॉक हो (या "इस्तेमाल में भी" चालू). तार हिलने पर बार-बार न खुले: 5 सेकंड की रोक.
 * - Android 10+ पीछे से स्क्रीन खोलने पर रोक लगाता है: DK का Accessibility चालू (सिस्टम से जुड़ा) हो तो सीधे खुलती है,
 *   वरना एक सामान्य नोटिफ़िकेशन (टैप करके खोलो). full-screen intent / overlay / लॉक हटाना - कुछ नहीं.
 */
object ChargeWatch {
    private const val CH = "dk_charge"
    private const val NOTE_ID = 7_412
    private const val DEBOUNCE_MS = 5_000L

    val eta = ChargeEta()
    @Volatile private var lastLaunchMs = 0L
    private var powerRx: BroadcastReceiver? = null
    private var battRx: BroadcastReceiver? = null

    @Synchronized fun sync(c: Context) {
        val app = c.applicationContext
        if (!ChargePrefs.on(app)) { stopAll(app); return }
        if (powerRx == null) {
            val r = object : BroadcastReceiver() {
                override fun onReceive(cx: Context, i: Intent) {
                    when (i.action) {
                        Intent.ACTION_POWER_CONNECTED -> connected(cx.applicationContext)
                        Intent.ACTION_POWER_DISCONNECTED -> disconnected(cx.applicationContext)
                    }
                }
            }
            val f = IntentFilter().apply { addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED) }
            try { register(app, r, f); powerRx = r } catch (e: Exception) { DKLog.caught("ChargeWatch.sync", e) }
        }
        if (plugged(app)) startBattery(app)   // ऐप चार्जिंग के बीच शुरू हुआ: बचा समय सीखना शुरू, पर स्क्रीन अपने-आप नहीं
    }

    private fun register(app: Context, r: BroadcastReceiver, f: IntentFilter): Intent? =
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED) else app.registerReceiver(r, f)

    @Synchronized private fun stopAll(app: Context) {
        powerRx?.let { try { app.unregisterReceiver(it) } catch (e: Exception) { Quiet.note(e) } }
        powerRx = null
        stopBattery(app)
    }

    @Synchronized private fun startBattery(app: Context) {
        if (battRx != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(cx: Context, i: Intent) { feed(i) }
        }
        try { register(app, r, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { feed(it) }; battRx = r } catch (e: Exception) { DKLog.caught("ChargeWatch.batt", e) }
    }

    @Synchronized private fun stopBattery(app: Context) {
        battRx?.let { try { app.unregisterReceiver(it) } catch (e: Exception) { Quiet.note(e) } }
        battRx = null
        eta.reset()
    }

    /** BATTERY_CHANGED से बचे समय का हिसाब (स्क्रीन भी इसी को बुलाती है) */
    fun feed(i: Intent) {
        val pct = ChargeData.pct(i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), i.getIntExtra(BatteryManager.EXTRA_SCALE, -1))
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        synchronized(eta) { eta.feed(System.currentTimeMillis(), pct, plugged && st != BatteryManager.BATTERY_STATUS_DISCHARGING) }
    }

    private fun plugged(c: Context): Boolean = try {
        (c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    } catch (e: Exception) { Quiet.note(e); false }

    private fun connected(app: Context) {
        startBattery(app)
        val now = System.currentTimeMillis()
        if (now - lastLaunchMs < DEBOUNCE_MS) return
        val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        val km = app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (!shouldShow(pm.isInteractive, km.isKeyguardLocked, ChargePrefs.inUse(app))) return
        lastLaunchMs = now
        if (canOpenFromBackground(Build.VERSION.SDK_INT, com.dk.assistant.DKAccessibilityService.instance != null)) {
            ChargeActivity.open(app)
        } else notifyTap(app)
    }

    private fun disconnected(app: Context) {
        stopBattery(app)
        lastLaunchMs = 0L
        ChargeActivity.closeAll()
        try { (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTE_ID) } catch (e: Exception) { Quiet.note(e) }
    }

    /** स्क्रीन बंद या लॉक = दिखाओ; फ़ोन खुला इस्तेमाल में = सिर्फ़ तब जब मालिक ने चुना हो */
    fun shouldShow(interactive: Boolean, locked: Boolean, inUse: Boolean) = !interactive || locked || inUse

    /** Android 9 तक कोई रोक नहीं; 10+ पर सिर्फ़ तब जब सिस्टम से जुड़ी Accessibility सेवा चालू हो */
    fun canOpenFromBackground(sdk: Int, accessibilityBound: Boolean) = sdk < 29 || accessibilityBound

    /** विकल्प: सामान्य नोटिफ़िकेशन (full-screen intent नहीं) - टैप करने पर चार्जिंग स्क्रीन */
    private fun notifyTap(app: Context) {
        try {
            if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CH) == null)
                nm.createNotificationChannel(NotificationChannel(CH, "DK चार्जिंग एनिमेशन", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null); enableVibration(false) })
            val pi = PendingIntent.getActivity(app, NOTE_ID, ChargeActivity.intent(app, null), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(NOTE_ID, Notification.Builder(app, CH).setSmallIcon(R.drawable.ic_dk)
                .setContentTitle(com.dk.assistant.UiLang.s("चार्जिंग शुरू"))
                .setContentText(com.dk.assistant.UiLang.s("DK चार्जिंग एनिमेशन देखने के लिए टैप करें"))
                .setContentIntent(pi).setAutoCancel(true).setOnlyAlertOnce(true).build())
        } catch (e: Exception) { DKLog.caught("ChargeWatch.notify", e) }
    }
}
