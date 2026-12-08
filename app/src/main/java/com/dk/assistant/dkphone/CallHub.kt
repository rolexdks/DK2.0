package com.dk.assistant.dkphone

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.VideoProfile
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.graphics.drawable.IconCompat
import com.dk.assistant.R
import java.util.concurrent.CopyOnWriteArrayList

/**
 * DK फ़ोन की कॉल का केंद्र। DkInCallService (सिस्टम Telecom इसे खुद जोड़ता है) यहाँ कॉल डालता है;
 * स्क्रीन, नोटिफ़िकेशन, आवाज़ के आदेश - सब यहीं से Call.answer()/disconnect()/setMuted()... चलाते हैं।
 */
object CallHub {
    const val CH_INCOMING = "dkp_incoming_v1"
    const val CH_ONGOING = "dkp_ongoing_v1"
    const val CH_MISC = "dkp_misc_v1"
    const val N_INCOMING = 77101
    const val N_ONGOING = 77102

    @Volatile var service: DkInCallService? = null
    val calls = CopyOnWriteArrayList<Call>()
    @Volatile var audio: CallAudioState? = null
    private val activeSince = HashMap<Call, Long>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    fun changed() = main.post { listeners.forEach { runCatching { it() } } }

    @Suppress("DEPRECATION")
    fun stateOf(call: Call): Int = if (Build.VERSION.SDK_INT >= 31) call.details.state else call.state

    fun number(call: Call?): String = call?.details?.handle?.schemeSpecificPart ?: ""

    fun isIncoming(call: Call): Boolean = stateOf(call) == Call.STATE_RINGING

    /** सबसे ज़रूरी कॉल: बजती → चालू → डायल हो रही → होल्ड */
    fun primary(): Call? {
        val l = calls.toList()
        return l.firstOrNull { stateOf(it) == Call.STATE_RINGING }
            ?: l.firstOrNull { stateOf(it) == Call.STATE_ACTIVE }
            ?: l.firstOrNull { stateOf(it) == Call.STATE_DIALING || stateOf(it) == Call.STATE_CONNECTING || stateOf(it) == Call.STATE_PULLING_CALL }
            ?: l.firstOrNull { stateOf(it) != Call.STATE_DISCONNECTED }
    }

    fun activeSeconds(call: Call?): Long {
        call ?: return 0
        val t = activeSince[call] ?: return 0
        return (System.currentTimeMillis() - t) / 1000
    }

    private val cb = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            if (state == Call.STATE_ACTIVE && !activeSince.containsKey(call)) {
                activeSince[call] = System.currentTimeMillis()
                app?.let { c -> if (DkPhonePrefs.on(c, DkPhonePrefs.AUTO_RECORD)) DkRecordService.start(c, number(call)) }
            }
            if (state == Call.STATE_DISCONNECTED) onGone(call)
            refreshNotifications(); changed()
        }
        override fun onDetailsChanged(call: Call, details: Call.Details) { changed() }
    }

    fun onAdded(c: Context, call: Call) {
        app = c.applicationContext
        calls.add(call)
        call.registerCallback(cb)
        if (stateOf(call) == Call.STATE_ACTIVE) activeSince[call] = System.currentTimeMillis()
        refreshNotifications()
        if (!isIncoming(call)) DkInCallActivity.open(c) // बाहर जाती कॉल - सीधे स्क्रीन
        else if (!isScreenInteractiveUnlocked(c)) DkInCallActivity.open(c) // लॉक/बंद स्क्रीन: full-screen intent के साथ यह भी
        changed()
    }

    fun onRemoved(call: Call) {
        call.unregisterCallback(cb)
        onGone(call)
        calls.remove(call)
        refreshNotifications(); changed()
    }

    private fun onGone(call: Call) {
        activeSince.remove(call)
        if (calls.none { it !== call && stateOf(it) != Call.STATE_DISCONNECTED }) {
            app?.let { DkRecordService.stop(it) }
        }
    }

    private fun isScreenInteractiveUnlocked(c: Context): Boolean {
        val pm = c.getSystemService(android.os.PowerManager::class.java)
        val km = c.getSystemService(android.app.KeyguardManager::class.java)
        return (pm?.isInteractive ?: true) && !(km?.isKeyguardLocked ?: false)
    }

    // ---------------- कार्रवाई (सिर्फ़ Telecom API) ----------------
    fun answer(): Boolean {
        val call = calls.firstOrNull { stateOf(it) == Call.STATE_RINGING } ?: return false
        call.answer(VideoProfile.STATE_AUDIO_ONLY); return true
    }

    fun decline(message: String? = null): Boolean {
        val call = calls.firstOrNull { stateOf(it) == Call.STATE_RINGING } ?: return false
        if (message.isNullOrBlank()) call.reject(false, null) else call.reject(true, message)
        return true
    }

    fun end(): Boolean {
        val call = primary() ?: return false
        if (stateOf(call) == Call.STATE_RINGING) call.reject(false, null) else call.disconnect()
        return true
    }

    fun setMuted(on: Boolean): Boolean { val s = service ?: return false; s.setMuted(on); return true }
    fun isMuted() = audio?.isMuted ?: false

    fun setSpeaker(on: Boolean): Boolean {
        val s = service ?: return false
        s.setAudioRoute(if (on) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE)
        return true
    }
    fun isSpeaker() = audio?.route == CallAudioState.ROUTE_SPEAKER

    fun setBluetooth(): Boolean { val s = service ?: return false; s.setAudioRoute(CallAudioState.ROUTE_BLUETOOTH); return true }

    fun hold(on: Boolean): Boolean {
        val call = primary() ?: return false
        if (on) call.hold() else call.unhold(); return true
    }
    fun isHeld() = primary()?.let { stateOf(it) == Call.STATE_HOLDING } ?: false

    fun dtmf(ch: Char) {
        val call = primary() ?: return
        call.playDtmfTone(ch); main.postDelayed({ runCatching { call.stopDtmfTone() } }, 160)
    }

    // ---------------- नोटिफ़िकेशन ----------------
    fun channels(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = c.getSystemService(NotificationManager::class.java)
        // घंटी Telecom खुद बजाता है - इसलिए चैनल चुप (दोहरी आवाज़ नहीं)
        nm.createNotificationChannel(NotificationChannel(CH_INCOMING, "आने वाली कॉल (DK फ़ोन)", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null); enableVibration(false); lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        })
        nm.createNotificationChannel(NotificationChannel(CH_ONGOING, "चालू कॉल (DK फ़ोन)", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_MISC, "DK फ़ोन", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun pi(c: Context, action: String, req: Int): PendingIntent =
        PendingIntent.getBroadcast(c, req, Intent(c, DkPhoneActionReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun refreshNotifications() {
        val c = app ?: return
        channels(c)
        val nm = c.getSystemService(NotificationManager::class.java)
        val ringing = calls.firstOrNull { stateOf(it) == Call.STATE_RINGING }
        val live = calls.firstOrNull { val s = stateOf(it); s == Call.STATE_ACTIVE || s == Call.STATE_DIALING || s == Call.STATE_HOLDING || s == Call.STATE_CONNECTING }
        val open = PendingIntent.getActivity(c, 1, DkInCallActivity.intent(c), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            if (ringing != null) {
                val num = number(ringing)
                val ct = ContactsRepo.byNumber(c, num)
                val name = ct?.name ?: num.ifEmpty { "छुपा नंबर" }
                val pb = Person.Builder().setName(name).setImportant(true)
                DkPhotos.resolve(c, num, ct?.photoUri)?.let { pb.setIcon(IconCompat.createWithBitmap(Ice.circle(it, 192))) }
                val b = NotificationCompat.Builder(c, CH_INCOMING)
                    .setSmallIcon(R.drawable.ic_dk)
                    .setContentTitle(name).setContentText("आने वाली कॉल · DK फ़ोन")
                    .setCategory(NotificationCompat.CATEGORY_CALL).setPriority(NotificationCompat.PRIORITY_MAX)
                    .setOngoing(true).setAutoCancel(false).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setContentIntent(open).setFullScreenIntent(open, true)
                    .setStyle(NotificationCompat.CallStyle.forIncomingCall(pb.build(), pi(c, DkPhoneActionReceiver.DECLINE, 11), pi(c, DkPhoneActionReceiver.ANSWER, 12)))
                nm.notify(N_INCOMING, b.build())
            } else nm.cancel(N_INCOMING)

            if (live != null && ringing == null) {
                val num = number(live)
                val name = ContactsRepo.byNumber(c, num)?.name ?: num
                val st = when (stateOf(live)) { Call.STATE_ACTIVE -> "कॉल चालू"; Call.STATE_HOLDING -> "होल्ड पर"; else -> "कॉल लग रही है..." }
                val b = NotificationCompat.Builder(c, CH_ONGOING)
                    .setSmallIcon(R.drawable.ic_dk).setContentTitle(name).setContentText(st + if (DkRecordService.isRecording) " · ● रिकॉर्डिंग" else "")
                    .setOngoing(true).setCategory(NotificationCompat.CATEGORY_CALL).setContentIntent(open)
                    .setUsesChronometer(activeSince[live] != null).setWhen(activeSince[live] ?: System.currentTimeMillis())
                    .addAction(R.drawable.dkp_call_end, "काटें", pi(c, DkPhoneActionReceiver.HANGUP, 13))
                    .addAction(R.drawable.dkp_speaker, if (isSpeaker()) "स्पीकर बंद" else "स्पीकर", pi(c, DkPhoneActionReceiver.SPEAKER, 14))
                nm.notify(N_ONGOING, b.build())
            } else nm.cancel(N_ONGOING)
        }
    }
}
