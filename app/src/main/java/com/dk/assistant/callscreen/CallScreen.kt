package com.dk.assistant.callscreen

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.dk.assistant.DKLog
import com.dk.assistant.Quiet
import com.dk.assistant.SafeFile
import com.dk.assistant.plus.FeatureFlags
import java.io.File
import kotlinx.coroutines.Job

/**
 * 19 दिसंबर 2026 (मालिक): "डीके कॉलर आईडी" - Settings का स्विच, घंटी कितनी देर बजती है, सहेजे संदेश, मालिक को सूचना.
 * स्विच बंद = कुछ नहीं (पुरानी DK कॉलिंग पहले जैसी).
 */
object CallScreen {
    private const val FILE = "dk_call_messages.json"
    private const val PREFS = "dk_call_screen"
    const val K_RING = "ring_sec"
    private const val CH = "dk_call_screen"
    private const val NOTE_ID = 47_310

    /** DK अभी कॉल पर बात कर रहा है */
    @Volatile var active = false
    @Volatile private var timer: Job? = null

    fun on(c: Context): Boolean = FeatureFlags.on(c, FeatureFlags.CALL_SCREEN)

    /** "डीके, कॉल उठाकर बात करो" - स्विच चालू हो तभी */
    fun talkAsked(c: Context, heard: String): Boolean = on(c) && !active && CallScreenCore.isTalkCommand(heard)

    /** अधूरी बात में "उठाकर ..." (स्विच चालू) = पूरी बात का इंतज़ार */
    fun waitMore(c: Context, partial: String): Boolean = on(c) && !active && (CallScreenCore.isTalkCommand(partial) || CallScreenCore.talkPrefix(partial))

    fun ringSec(c: Context): Int = try {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(K_RING, CallScreenCore.DEFAULT_RING_SEC)
    } catch (_: Exception) { CallScreenCore.DEFAULT_RING_SEC }

    fun setRingSec(c: Context, s: Int) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(K_RING, s).apply()

    fun schedule(j: Job) { timer?.cancel(); timer = j }
    fun cancelTimer() { timer?.cancel(); timer = null }

    /** कौन-सा नंबर सेव है, यह पता कर सकते हैं? (कॉन्टैक्ट पढ़ने की इजाज़त) */
    fun canTell(c: Context): Boolean = ContextCompat.checkSelfPermission(c, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** नंबर फ़ोन के कॉन्टैक्ट में सेव है? (इजाज़त न हो / नंबर छिपा = नहीं) */
    fun saved(c: Context, number: String): Boolean {
        if (number.isBlank()) return false
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return false
        return try {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            c.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup._ID), null, null, null)?.use { it.moveToFirst() } == true
        } catch (e: Exception) { Quiet.note(e); false }
    }

    // ------------------------------------------------------------ संदेश (फ़ोन पर ही)

    private fun file(c: Context) = File(c.filesDir, FILE)

    @Synchronized fun all(c: Context): List<CallScreenCore.Msg> = CallScreenCore.decode(SafeFile.read(file(c)) { it.trim().startsWith("[") })

    @Synchronized fun save(c: Context, m: CallScreenCore.Msg) {
        try { SafeFile.write(file(c), CallScreenCore.encode(CallScreenCore.add(all(c), m))) }
        catch (e: Exception) { DKLog.d("कॉल संदेश सेव नहीं हुआ: ${e.message}") }
    }

    @Synchronized fun clear(c: Context) = SafeFile.delete(file(c))

    // ------------------------------------------------------------ मालिक को बताना

    private fun channel(nm: NotificationManager) {
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null)
            nm.createNotificationChannel(NotificationChannel(CH, "डीके कॉलर आईडी", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true); vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 700)
            })
    }

    fun notify(c: Context, title: String, text: String, loud: Boolean = false) {
        try {
            val nm = c.getSystemService(NotificationManager::class.java) ?: return
            channel(nm)
            val open = c.packageManager.getLaunchIntentForPackage(c.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            @Suppress("DEPRECATION")
            val b = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(c, CH) else android.app.Notification.Builder(c)
            b.setSmallIcon(android.R.drawable.sym_call_incoming).setContentTitle(title).setContentText(text)
                .setStyle(android.app.Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
                .setCategory(android.app.Notification.CATEGORY_CALL)
            open?.let { b.setContentIntent(PendingIntent.getActivity(c, NOTE_ID, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)) }
            nm.notify(if (loud) NOTE_ID + 1 else NOTE_ID, b.build())
        } catch (e: Exception) { Quiet.note(e) }
    }

    /** डिलीवरी / ज़रूरी: फ़ोन ज़ोर से काँपे + सूचना - "फ़ोन उठाकर बात करें" */
    fun alertOwner(c: Context, who: String, kind: CallScreenCore.Kind, said: String) {
        notify(c, "${kind.hi} कॉल: $who - फ़ोन पर बात करें", if (said.isBlank()) "कॉल चालू है, DK ने आपसे जोड़ दिया।" else "कहा: \"${said.take(160)}\"", loud = true)
        try {
            val v = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
                else @Suppress("DEPRECATION") c.getSystemService(android.os.Vibrator::class.java)
            if (Build.VERSION.SDK_INT >= 26) v?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 600, 250, 600, 250, 900), -1))
        } catch (e: Exception) { Quiet.note(e) }
    }
}
