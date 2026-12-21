package com.dk.assistant.voicereport

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.dk.assistant.DKLog
import com.dk.assistant.NetSpeed
import com.dk.assistant.Quiet

/**
 * 21 दिसंबर 2026 (मालिक): आवाज़ बातचीत ख़त्म -> हिसाब ([VoiceReportCore]) + notification "रिपोर्ट भेजें".
 * दिक्कत मिली = आवाज़ वाली notification; ठीक रही = चुप notification (2 मिनट में अपने-आप हटे).
 * दबाने पर [VoiceReportActivity] - एक बटन से GitHub issue (सर्वर के ज़रिए, user को GitHub नहीं खोलना).
 */
object VoiceReport {
    val rec = VoiceReportCore.Recorder()
    @Volatile var last: VoiceReportCore.Session? = null
        private set

    @Volatile private var lastNotifyAt = 0L
    private const val CH_PROBLEM = "dk_voice_report"
    private const val CH_QUIET = "dk_voice_report_quiet"
    const val NOTIF_ID = 7410

    fun begin() = try { rec.begin() } catch (e: Exception) { Quiet.note(e) }
    fun latency(ms: Long, breakdown: String) = try { rec.latency(ms, breakdown) } catch (e: Exception) { Quiet.note(e) }
    fun turn(heard: String, reply: String) = try { rec.turn(heard, reply) } catch (e: Exception) { Quiet.note(e) }
    fun drop(code: Int, reason: String, seamless: Boolean) = try { rec.drop(code, reason, seamless) } catch (e: Exception) { Quiet.note(e) }
    fun event(what: String) = try { rec.event(what) } catch (e: Exception) { Quiet.note(e) }

    fun net(c: Context): VoiceReportCore.Net = try {
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val type = when {
            caps == null -> "कोई नेटवर्क नहीं"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "मोबाइल डेटा"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "दूसरा"
        } + if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) " (VPN)" else ""
        VoiceReportCore.Net(type, NetSpeed.level.name, caps?.linkDownstreamBandwidthKbps ?: -1,
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true)
    } catch (e: Exception) { Quiet.note(e); VoiceReportCore.Net() }

    /** बातचीत ख़त्म (DKAccessibilityService से, run() के बाद) */
    fun end(c: Context, reason: String, failed: Boolean, counters: Map<String, Long>, stats: String) {
        try {
            val s = rec.end(reason, failed, counters, net(c), stats) ?: return
            last = s
            val found = VoiceReportCore.problems(s)
            val ask = VoiceReportCore.ask(s, found)
            DKLog.d("आवाज़ रिपोर्ट: ${s.turns.size} बारी, औसत देरी ${VoiceReportCore.sec(s.avgLatencyMs)}, दिक्कतें ${found.size} -> $ask")
            val now = System.currentTimeMillis()
            if (VoiceReportCore.shouldNotify(ask, s.turns.size, lastNotifyAt, now)) { lastNotifyAt = now; notify(c, s, found, ask == VoiceReportCore.Ask.PROBLEM) }
        } catch (e: Exception) { Quiet.note(e) }
    }

    private fun notify(c: Context, s: VoiceReportCore.Session, found: List<VoiceReportCore.Problem>, problem: Boolean) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = if (problem) CH_PROBLEM else CH_QUIET
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(ch) == null)
            nm.createNotificationChannel(NotificationChannel(ch, if (problem) "आवाज़ बातचीत की दिक्कत" else "आवाज़ बातचीत की राय",
                if (problem) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_MIN))
        val pi = PendingIntent.getActivity(c, NOTIF_ID, Intent(c, VoiceReportActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val line = VoiceReportCore.headline(s, found)
        val b = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(c, ch) else Notification.Builder(c))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(if (problem) "DK आवाज़: दिक्कत मिली - रिपोर्ट भेजें" else "DK आवाज़ बातचीत")
            .setContentText(line).setStyle(Notification.BigTextStyle().bigText(line))
            .setContentIntent(pi).setAutoCancel(true)
            .addAction(Notification.Action.Builder(null, "रिपोर्ट भेजें", pi).build())
        if (!problem && Build.VERSION.SDK_INT >= 26) b.setTimeoutAfter(120_000L)
        nm.notify(NOTIF_ID, b.build())
    }

    fun cancel(c: Context) = try {
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID)
    } catch (e: Exception) { Quiet.note(e) }
}
