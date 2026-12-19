package com.dk.assistant.callscreen

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.dk.assistant.Quiet

/**
 * 20 दिसंबर 2026 (मालिक: "जब कॉलर बोले 'हाँ बात कराओ' या मुझसे बात करनी हो, तो DK ट्रांसफर करे - रिंगटोन फिर से बजने
 * लगे, मैं उठाऊँ और बात करूँ"). कॉल चालू रहती है (कॉलर को DK कहता है "लाइन पर बने रहिए"), मालिक के फ़ोन पर रिंगटोन +
 * काँपना + सूचना "बात करें". दबाया = DK हटता है, कॉल की आवाज़ मालिक के कान पर, कॉल स्क्रीन सामने.
 * DK बात कर रहा हो तब भी सूचना में "मैं बात करूँगा" - दबाते ही वही.
 */
object CallHandover {
    const val ACTION_TAKE = "com.dk.assistant.CALL_SCREEN_TAKE"
    private const val CH = "dk_call_take"
    const val NOTE_ID = 47_320

    /** मालिक ने "बात करें" / "मैं बात करूँगा" दबाया */
    @Volatile var takeAsked = false
    @Volatile private var ring: Ringtone? = null
    @Volatile private var rx: BroadcastReceiver? = null

    fun register(c: Context) {
        takeAsked = false
        if (rx != null) return
        val r = object : BroadcastReceiver() { override fun onReceive(ctx: Context?, i: Intent?) { if (i?.action == ACTION_TAKE) takeAsked = true } }
        try { ContextCompat.registerReceiver(c, r, IntentFilter(ACTION_TAKE), ContextCompat.RECEIVER_NOT_EXPORTED); rx = r } catch (e: Exception) { Quiet.note(e) }
    }

    fun unregister(c: Context) {
        rx?.let { try { c.unregisterReceiver(it) } catch (e: Exception) { Quiet.note(e) } }
        rx = null
    }

    private fun take(c: Context): PendingIntent = PendingIntent.getBroadcast(c, NOTE_ID,
        Intent(ACTION_TAKE).setPackage(c.packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun channel(nm: NotificationManager) {
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null)
            nm.createNotificationChannel(NotificationChannel(CH, "डीके कॉलर आईडी - बात करें", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null); enableVibration(false)          // रिंगटोन / काँपना हम खुद चलाते हैं
            })
    }

    /** सूचना: [button] दबाते ही मालिक कॉल पर */
    fun note(c: Context, title: String, text: String, button: String) {
        try {
            val nm = c.getSystemService(NotificationManager::class.java) ?: return
            channel(nm)
            val pi = take(c)
            @Suppress("DEPRECATION")
            val b = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(c, CH) else android.app.Notification.Builder(c)
            b.setSmallIcon(android.R.drawable.sym_call_incoming).setContentTitle(title).setContentText(text)
                .setStyle(android.app.Notification.BigTextStyle().bigText(text)).setOngoing(true)
                .setCategory(android.app.Notification.CATEGORY_CALL).setContentIntent(pi)
            @Suppress("DEPRECATION")
            b.addAction(android.app.Notification.Action.Builder(android.R.drawable.sym_action_call, button, pi).build())
            nm.notify(NOTE_ID, b.build())
        } catch (e: Exception) { Quiet.note(e) }
    }

    fun clearNote(c: Context) {
        try { c.getSystemService(NotificationManager::class.java)?.cancel(NOTE_ID) } catch (e: Exception) { Quiet.note(e) }
    }

    /** मालिक के फ़ोन पर रिंगटोन (बार-बार) + काँपना */
    fun startRing(c: Context) {
        stopRing()
        try {
            val uri = RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_RINGTONE) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val r = RingtoneManager.getRingtone(c, uri)
            if (r != null) {
                r.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                if (Build.VERSION.SDK_INT >= 28) r.isLooping = true
                r.play(); ring = r
            }
        } catch (e: Exception) { Quiet.note(e) }
        try {
            if (Build.VERSION.SDK_INT >= 26) vibrator(c)?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 900, 600, 900, 600), 0))
        } catch (e: Exception) { Quiet.note(e) }
    }

    /** रिंग पूरी (बजती रहे) - Android 9 से पहले looping नहीं, तो बीच-बीच में फिर */
    fun keepRinging() { try { ring?.let { if (!it.isPlaying) it.play() } } catch (e: Exception) { Quiet.note(e) } }

    fun stopRing(c: Context? = null) {
        try { ring?.stop() } catch (e: Exception) { Quiet.note(e) }
        ring = null
        if (c != null) try { vibrator(c)?.cancel() } catch (e: Exception) { Quiet.note(e) }
    }

    private fun vibrator(c: Context): android.os.Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) c.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") c.getSystemService(android.os.Vibrator::class.java)
}
