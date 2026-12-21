package com.dk.assistant.voicereport

import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.dk.assistant.DKLog
import com.dk.assistant.NetSpeed
import com.dk.assistant.Quiet
import com.dk.assistant.backend.BackendApi
import com.dk.assistant.backend.BackendConfig
import com.dk.assistant.backend.BackendSession
import java.lang.ref.WeakReference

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
            // 21 दिसंबर 2026 (मालिक: "Live कटते ही ऐप में पॉप-अप + चैट में 'फ़ीडबैक भेजें'; ऐप बाहर हो तो notification से"):
            // पहले हमेशा notification थी. अब: ऐप सामने = छोटा पॉप-अप + चैट कार्ड; ऐप पीछे = notification (उसमें सीधा "भेजें")
            if (!VoiceReportCore.offerOk(ask, s.turns.size, lastNotifyAt, now)) return
            // 21 दिसंबर 2026 (मालिक): सिर्फ़ असली दिक्कत पर पूछो - ठीक रही / सिर्फ़ नेटवर्क की वजह से = कुछ नहीं (GitHub न भरे)
            if (!VoiceReportCore.realIssue(s, found)) { DKLog.d("आवाज़ रिपोर्ट: असली दिक्कत नहीं (ठीक रही / सिर्फ़ नेटवर्क) - फ़ीडबैक नहीं पूछा"); return }
            lastNotifyAt = now
            openOffer(now)
            val app = c.applicationContext
            val problem = ask == VoiceReportCore.Ask.PROBLEM
            // Live बंद करते ही आवाज़ वाली स्क्रीन बंद होती है - थोड़ा रुककर देखो कि अब कौन-सी DK स्क्रीन सामने है
            main.postDelayed({
                val a = topActivity()
                val shown = a != null && VoiceReportPopup.show(a, s, found)
                if (!shown) notify(app, s, found, problem)
            }, POPUP_WAIT_MS)
        } catch (e: Exception) { Quiet.note(e) }
    }

    // ------------------------------------------------------------------ एक-टैप "फ़ीडबैक भेजें" (पॉप-अप / चैट / notification)
    private const val POPUP_WAIT_MS = 700L
    private val main = Handler(Looper.getMainLooper())

    @Volatile var offer = VoiceReportCore.Offer.NONE; private set
    @Volatile var offerAt = 0L; private set
    @Volatile var doneAt = 0L; private set
    @Volatile var offerLine = ""; private set
    @Volatile var sentNumber = 0; private set

    private fun openOffer(now: Long) { offer = VoiceReportCore.Offer.OPEN; offerAt = now; doneAt = 0L; offerLine = ""; sentNumber = 0 }

    /** चैट कार्ड दिखाना है? */
    fun cardShown(): Boolean = last != null && VoiceReportCore.cardShown(offer, offerAt, doneAt, System.currentTimeMillis())
    /** चैट कार्ड की हालत बदली? (स्क्रीन दोबारा बनाने के लिए) */
    fun cardSig(): String = if (cardShown()) "$offer|$offerAt|$offerLine" else ""

    fun dismiss() { if (offer != VoiceReportCore.Offer.SENDING) offer = VoiceReportCore.Offer.DISMISSED }

    /** विस्तार वाली स्क्रीन से भेजा = पॉप-अप / चैट कार्ड भी "भेज दिया" */
    fun markSent(number: Int) { offer = VoiceReportCore.Offer.SENT; doneAt = System.currentTimeMillis(); sentNumber = number; offerLine = VoiceReportCore.sentLine(number) }

    /**
     * एक टैप: ऐप की पकड़ी दिक्कतें चुनी हुई, मालिक = बोली बातें भी (विस्तार वाली स्क्रीन का पहले से चुना वही).
     * नेटवर्क वाला काम - main thread से नहीं. लौटाता है issue नंबर (0 = नंबर नहीं मिला).
     */
    fun quickSend(c: Context): Result<Int> {
        val s = last ?: return Result.failure(IllegalStateException("कोई ताज़ा आवाज़ बातचीत नहीं"))
        if (offer == VoiceReportCore.Offer.SENT) return Result.success(sentNumber)
        if (offer == VoiceReportCore.Offer.SENDING) return Result.failure(IllegalStateException("पहले वाला फ़ीडबैक अभी जा रहा है"))
        if (!BackendConfig.ready()) return Result.failure(IllegalStateException("DK सर्वर इस ऐप में नहीं जुड़ा"))
        offer = VoiceReportCore.Offer.SENDING; offerLine = "फ़ीडबैक भेज रहा हूँ…"
        return runCatching {
            val found = VoiceReportCore.problems(s)
            val body = VoiceReportCore.toJson(s, VoiceReportCore.autoPicked(found), "", BackendSession.owner(c), appVersion(c),
                "${Build.MANUFACTURER} ${Build.MODEL}", Build.VERSION.RELEASE ?: "", found)
            BackendApi.voiceReport(c, body).optInt("number", 0)
        }.onSuccess { markSent(it) }.onFailure { e ->
            Quiet.note(e)
            offer = VoiceReportCore.Offer.FAILED; offerLine = VoiceReportCore.failLine(e.message)
        }
    }

    private fun appVersion(c: Context): String = try { c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?" } catch (e: Exception) { Quiet.note(e); "?" }

    // ------------------------------------------------------------------ कौन-सी DK स्क्रीन सामने है (पॉप-अप वहीं)
    @Volatile private var top: WeakReference<Activity>? = null
    private fun topActivity(): Activity? = top?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }

    /** [com.dk.assistant.DKApp] में जुड़ता है */
    val tracker = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(a: Activity) { top = WeakReference(a) }
        override fun onActivityPaused(a: Activity) { if (top?.get() === a) top = null }
        override fun onActivityCreated(a: Activity, b: Bundle?) = Unit
        override fun onActivityStarted(a: Activity) = Unit
        override fun onActivityStopped(a: Activity) = Unit
        override fun onActivitySaveInstanceState(a: Activity, b: Bundle) = Unit
        override fun onActivityDestroyed(a: Activity) = Unit
    }

    private fun notify(c: Context, s: VoiceReportCore.Session, found: List<VoiceReportCore.Problem>, problem: Boolean) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = if (problem) CH_PROBLEM else CH_QUIET
        channel(nm, problem)
        val pi = PendingIntent.getActivity(c, NOTIF_ID, Intent(c, VoiceReportActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val line = VoiceReportCore.headline(s, found)
        val b = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(c, ch) else Notification.Builder(c))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(if (problem) "DK आवाज़: दिक्कत मिली - रिपोर्ट भेजें" else "DK आवाज़ बातचीत")
            .setContentText(line).setStyle(Notification.BigTextStyle().bigText(line))
            .setContentIntent(pi).setAutoCancel(true)
            .addAction(Notification.Action.Builder(null, "भेजें", VoiceReportReceiver.pending(c, VoiceReportReceiver.SEND)).build())
            .addAction(Notification.Action.Builder(null, "बदलकर भेजें", pi).build())
            .addAction(Notification.Action.Builder(null, "हटाओ", VoiceReportReceiver.pending(c, VoiceReportReceiver.DISMISS)).build())
        if (!problem && Build.VERSION.SDK_INT >= 26) b.setTimeoutAfter(120_000L)
        nm.notify(NOTIF_ID, b.build())
    }

    private fun channel(nm: NotificationManager, problem: Boolean) {
        val ch = if (problem) CH_PROBLEM else CH_QUIET
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(ch) == null)
            nm.createNotificationChannel(NotificationChannel(ch, if (problem) "आवाज़ बातचीत की दिक्कत" else "आवाज़ बातचीत की राय",
                if (problem) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_MIN))
    }

    /** notification में भेजने का नतीजा (भेजते समय / भेज दिया / नहीं गया) */
    fun notifyLine(c: Context, line: String, done: Boolean) = try {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        channel(nm, false)
        val b = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(c, CH_QUIET) else Notification.Builder(c))
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("DK आवाज़ फ़ीडबैक").setContentText(line)
            .setStyle(Notification.BigTextStyle().bigText(line)).setAutoCancel(true).setOnlyAlertOnce(true)
        if (!done) b.addAction(Notification.Action.Builder(null, "फिर भेजें", VoiceReportReceiver.pending(c, VoiceReportReceiver.SEND)).build())
        if (done && Build.VERSION.SDK_INT >= 26) b.setTimeoutAfter(15_000L)
        nm.notify(NOTIF_ID, b.build())
    } catch (e: Exception) { Quiet.note(e) }

    fun cancel(c: Context) = try {
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID)
    } catch (e: Exception) { Quiet.note(e) }
}
