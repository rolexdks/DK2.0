package com.dk.assistant.rakshak

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.Guard
import com.dk.assistant.GuardRules
import com.dk.assistant.Prefs
import com.dk.assistant.Quiet
import com.dk.assistant.AppLockRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 18 दिसंबर 2026 (मालिक): **DK रक्षक** (Find My DK) - Android हिस्सा. नियम [RakshakRules] में.
 * SMS "HELP" ([RakshakSmsReceiver]) -> उसी नंबर पर लोकेशन (SMS + इंटरनेट हो तो WhatsApp), सायरन + DK की आवाज़ जब तक सीक्रेट
 * PIN न डले ([RakshakActivity]), आवाज़ कम करो तो फिर पूरी, स्क्रीन बंद करो तो फिर जले, पावर मेनू खुले तो बंद,
 * हर N मिनट पर फिर लोकेशन. फ़ोन बंद-चालू हो तब भी फिर शुरू ([RakshakBoot]).
 */
object Rakshak {
    private const val K_ON = "rk_on"
    private const val K_SIM = "rk_sim"
    private const val K_PIN = "rk_pin"
    private const val K_INTERVAL = "rk_interval"
    private const val K_CODE = "rk_code"
    private const val K_ACTIVE = "rk_active"
    private const val K_SENDERS = "rk_senders"
    private const val K_LOG = "rk_log"

    fun on(c: Context) = Prefs.bool(c, K_ON, false)
    fun setOn(c: Context, v: Boolean) { Prefs.edit(c) { putBoolean(K_ON, v) }; DKLog.d("${RakshakRules.NAME}: " + if (v) "चालू" else "बंद") }
    fun sim(c: Context) = Prefs.str(c, K_SIM, "").trim()
    fun setSim(c: Context, n: String) = Prefs.edit(c) { putString(K_SIM, n.trim()) }
    fun pinSet(c: Context) = Prefs.str(c, K_PIN, "").isNotBlank()
    fun setPin(c: Context, pin: String): Boolean {
        if (!RakshakRules.pinOk(pin)) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        Prefs.edit(c) { putString(K_PIN, AppLockRules.seal(pin, salt)) }
        return true
    }
    fun pinOk(c: Context, pin: String) = AppLockRules.check(pin, Prefs.str(c, K_PIN, ""))
    fun interval(c: Context) = RakshakRules.interval(Prefs.str(c, K_INTERVAL, RakshakRules.DEFAULT_INTERVAL.toString()).toIntOrNull() ?: 0)
    fun setInterval(c: Context, m: Int) = Prefs.edit(c) { putString(K_INTERVAL, RakshakRules.interval(m).toString()) }
    fun code(c: Context) = Prefs.str(c, K_CODE, "").trim()
    fun setCode(c: Context, v: String) = Prefs.edit(c) { putString(K_CODE, v.trim().lowercase().filter { it.isLetterOrDigit() }.take(16)) }

    private fun granted(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED
    fun smsIn(c: Context) = granted(c, Manifest.permission.RECEIVE_SMS)
    fun smsOut(c: Context) = granted(c, Manifest.permission.SEND_SMS)
    fun location(c: Context) = granted(c, Manifest.permission.ACCESS_FINE_LOCATION) || granted(c, Manifest.permission.ACCESS_COARSE_LOCATION)
    fun bgLocation(c: Context) = Build.VERSION.SDK_INT < 29 || granted(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    fun missing(c: Context) = RakshakRules.missing(RakshakRules.simOk(sim(c)), pinSet(c), smsIn(c), smsOut(c), location(c))

    @Volatile var active = false
        private set
    /** [RakshakWa] अभी फ़ोन खोलकर WhatsApp भेज रहा है = रक्षक की स्क्रीन / पावर-मेनू जाँच चुप (काम बीच में न रुके) */
    @Volatile var sending = false
    /** WhatsApp से HELP भेजने वाले का आख़िरी notification (उसी के अंदर से जवाब - लॉक पर भी, ऐप खोले बिना) */
    private val waKeys = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val waPkg = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val waSeen = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun idKey(id: String) = if (RakshakRules.waOnly(id)) id.lowercase() else RakshakRules.norm(id)

    /** पीछे का काम (रक्षक के अपने scope में) */
    fun later(c: Context, block: suspend () -> Unit) { scope.launch { try { block() } catch (e: Exception) { note(c, "गलती: ${e.message?.take(40)}") } } }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var alarmJob: Job? = null
    private var trackJob: Job? = null
    private val lastSent = HashMap<String, Long>()

    fun senders(c: Context): List<String> = try {
        val a = JSONArray(Prefs.str(c, K_SENDERS, "[]")); (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
    } catch (_: Exception) { emptyList() }
    private fun setSenders(c: Context, l: List<String>) = Prefs.edit(c) { putString(K_SENDERS, JSONArray(l).toString()) }

    // ------------------------------------------------------------------ SMS आया

    /** [RakshakSmsReceiver] से: किसी नंबर से SMS. HELP नहीं = कुछ नहीं */
    fun onSms(c: Context, from: String, body: String) {
        val app = c.applicationContext
        if (!on(app) || !pinSet(app)) return
        if (!RakshakRules.isTrigger(body, code(app))) return
        if (!RakshakRules.replyable(from)) { note(app, "HELP आया पर नंबर जवाब लायक नहीं ($from)"); return }
        if (RakshakRules.same(from, sim(app))) { note(app, "अपने ही नंबर से HELP - अनदेखा"); return }
        note(app, "HELP आया: $from")
        start(app, from)
    }

    /**
     * 18 दिसंबर 2026 (मालिक: "दूसरे नंबर से हेल्प लिखा पर कुछ नहीं हुआ"): [DKNotifListener] से - WhatsApp पर नया मैसेज.
     * पहले सिर्फ़ SMS सुना जाता था; WhatsApp पर "HELP" लिखने पर कुछ नहीं होता था. अब वही नियम (कोड-शब्द समेत), ग्रुप नहीं.
     */
    fun onWhatsApp(c: Context, key: String, pkg: String, title: String, extras: android.os.Bundle, canReply: Boolean, vararg ids: String?) {
        val app = c.applicationContext
        if (!RakshakRules.isWa(pkg) || !on(app) || !pinSet(app)) return
        if (extras.getBoolean(android.app.Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return
        val msgs = extras.getParcelableArray(android.app.Notification.EXTRA_MESSAGES)
        val last = msgs?.lastOrNull()?.let { (it as? android.os.Bundle)?.getCharSequence("text")?.toString() }
        val text = last ?: extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (!RakshakRules.isTrigger(text, code(app))) return
        // WhatsApp वही notification बार-बार ताज़ा करता है (हमारा जवाब जुड़ने पर भी) - एक ही HELP मैसेज पर एक ही बार
        val at = (msgs?.lastOrNull() as? android.os.Bundle)?.getLong("time", 0L) ?: 0L
        val fp = "$key|$at|$text"
        if (at > 0L && waSeen.put(key, fp) == fp) return
        val person = if (Build.VERSION.SDK_INT >= 28) senderKey(msgs?.lastOrNull() as? android.os.Bundle) else null
        val number = RakshakRules.waSender(title, *ids, person)
        if (number.isNotEmpty() && RakshakRules.same(number, sim(app))) return
        val id = RakshakRules.waId(number, title)
        if (canReply) { waKeys[idKey(id)] = key; waPkg[idKey(id)] = pkg }
        note(app, "WhatsApp पर HELP आया: ${if (number.isNotEmpty()) number else title}")
        start(app, id)
    }

    /** WhatsApp के मैसेज में भेजने वाले की पहचान (अक्सर "91…@s.whatsapp.net") */
    @Suppress("DEPRECATION")
    private fun senderKey(b: android.os.Bundle?): String? = try {
        if (b == null || Build.VERSION.SDK_INT < 28) null
        else (b.get("sender_person") as? android.app.Person)?.let { p -> p.key ?: p.uri }
    } catch (_: Exception) { null }

    @Synchronized
    fun start(c: Context, from: String) {
        val app = c.applicationContext
        val list = RakshakRules.addSender(senders(app), from)
        setSenders(app, list)
        Prefs.edit(app) { putBoolean(K_ACTIVE, true) }
        if (list.any { RakshakRules.sameId(it, from) }) scope.launch { sendTo(app, from, 0) }      // इस नंबर को तुरंत
        if (active) return
        active = true
        DKLog.d("${RakshakRules.NAME}: शुरू - सायरन + लोकेशन (${list.size} नंबर, हर ${interval(app)} मिनट)")
        alarmJob = scope.launch { runAlarm(app) }
        trackJob = scope.launch { track(app) }
    }

    /** फ़ोन फिर चालू हुआ और रक्षक चल रहा था = फिर शुरू (PIN डले बिना बंद नहीं) */
    fun resume(c: Context) {
        val app = c.applicationContext
        if (!Prefs.bool(app, K_ACTIVE, false) || active || !on(app)) return
        val l = senders(app)
        if (l.isEmpty()) { Prefs.edit(app) { putBoolean(K_ACTIVE, false) }; return }
        note(app, "फ़ोन फिर चालू हुआ - रक्षक फिर शुरू")
        start(app, l.first())
    }

    /** [RakshakActivity] से: PIN सही = सब बंद. @return सही था? */
    fun stop(c: Context, pin: String): Boolean {
        val app = c.applicationContext
        if (!pinOk(app, pin)) { note(app, "गलत PIN डाला गया"); return false }
        val l = senders(app)
        active = false
        alarmJob?.cancel(); trackJob?.cancel(); alarmJob = null; trackJob = null
        Prefs.edit(app) { putBoolean(K_ACTIVE, false); putString(K_SENDERS, "[]") }
        synchronized(lastSent) { lastSent.clear() }
        RakshakWa.clear(app)
        note(app, "सही PIN - रक्षक बंद")
        scope.launch {
            l.forEach { to ->
                waKeys[idKey(to)]?.let { k -> com.dk.assistant.DKNotifListener.reply(app, k, RakshakRules.STOPPED_MSG) }
                if (!RakshakRules.waOnly(to)) sms(app, to, RakshakRules.STOPPED_MSG)
            }
            waKeys.clear(); waPkg.clear()
        }
        RakshakActivity.closeAll()
        return true
    }

    // ------------------------------------------------------------------ लोकेशन भेजना

    private suspend fun track(c: Context) {
        var n = 0
        var last = System.currentTimeMillis()
        while (active && kotlinx.coroutines.currentCoroutineContext().isActive) {
            delay(10_000)
            val now = System.currentTimeMillis()
            if (now < RakshakRules.nextAt(last, interval(c))) continue
            last = now; n++
            senders(c).forEach { sendTo(c, it, n) }
        }
    }

    private suspend fun sendTo(c: Context, to: String, n: Int) {
        val key = idKey(to)
        val now = System.currentTimeMillis()
        if (n == 0) synchronized(lastSent) {
            if (!RakshakRules.replyNow(lastSent[key] ?: 0L, now)) return
            lastSent[key] = now
        }
        val fix = try { Guard.preciseFix(c) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { com.dk.assistant.Quiet.note(e); null }
        val time = SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(Date())
        val msg = RakshakRules.message(fix?.lat, fix?.lon, fix?.accM ?: -1f, fix?.gps ?: false, battery(c), time, n)
        val upd = if (n > 0) " (अपडेट #$n)" else ""
        val where = if (fix == null) " • लोकेशन नहीं मिली" else ""
        // 1) WhatsApp notification के अंदर से (HELP WhatsApp पर आया हो) - लॉक स्क्रीन पर भी, ऐप खोले बिना, तुरंत
        var waDone = false
        waKeys[key]?.let { k ->
            val err = com.dk.assistant.DKNotifListener.reply(c, k, msg)
            waDone = err == null
            note(c, (if (waDone) "WhatsApp लोकेशन (notification से): $to" else "WhatsApp notification से नहीं गया: ${err?.take(40)}") + upd)
        }
        // 2) SMS - असली नतीजा (रिचार्ज / नेटवर्क न हो तो "गया" नहीं माना जाता)
        val smsOk: Boolean? = if (RakshakRules.waOnly(to)) false else if (!smsOut(c)) false else RakshakWa.smsSent(c, to, msg)
        if (!RakshakRules.waOnly(to)) note(c, when (smsOk) {
            true -> "लोकेशन SMS भेजा: $to"
            false -> "SMS नहीं गया (रिचार्ज/नेटवर्क?): $to"
            null -> "SMS का पता नहीं चला: $to"
        } + upd + where)
        // 3) WhatsApp ऐप से (लॉक हो तो खुद खोलकर, भेजकर, फिर लॉक)
        val pkg = waPkg[key] ?: RakshakRules.WA_PKGS.firstOrNull { installed(c, it) } ?: "com.whatsapp"
        if (RakshakRules.waOpen(n, smsOk, waDone, netOn(c), DKAccessibilityService.instance != null, installed(c, pkg), !RakshakRules.waOnly(to)))
            note(c, "WhatsApp लोकेशन: $to • " + RakshakWa.send(c, to, msg, pkg) + upd)
        else if (!waDone && smsOk != true) note(c, "WhatsApp नहीं भेजा: " + when {
            RakshakRules.waOnly(to) -> "नंबर पता नहीं"
            !netOn(c) -> "इंटरनेट नहीं"
            DKAccessibilityService.instance == null -> "Accessibility बंद"
            else -> "WhatsApp नहीं मिला"
        })
    }

    private fun sms(c: Context, to: String, msg: String): Boolean {
        if (!smsOut(c)) return false
        return try {
            @Suppress("DEPRECATION")
            val sm = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(android.telephony.SmsManager::class.java) else android.telephony.SmsManager.getDefault()
            sm.sendMultipartTextMessage(to, null, sm.divideMessage(msg), null, null); true
        } catch (e: Exception) { DKLog.d("रक्षक SMS: ${e.message}"); false }
    }

    private fun battery(c: Context): Int = try { c.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1 } catch (_: Exception) { -1 }

    private fun netOn(c: Context): Boolean = try {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        cm?.getNetworkCapabilities(cm.activeNetwork)?.let { it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && it.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) } == true
    } catch (_: Exception) { false }

    private fun installed(c: Context, pkg: String) = try { c.packageManager.getLaunchIntentForPackage(pkg) != null } catch (_: Exception) { false }

    // ------------------------------------------------------------------ सायरन

    private val ALARM: AudioAttributes by lazy {
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    }

    private class State {
        var alarmVol = -1
        var filter = -1
        var track: AudioTrack? = null
        var voice: AudioTrack? = null
        var tts: TextToSpeech? = null
        var vib: Vibrator? = null
        var screenOff: BroadcastReceiver? = null
        var wake: PowerManager.WakeLock? = null
    }

    private suspend fun runAlarm(c: Context) {
        val st = State()
        try { ring(c, st) }
        catch (e: kotlinx.coroutines.CancellationException) { DKLog.d("रक्षक सायरन: रुका (${e.message})") }
        catch (e: Exception) { DKLog.d("रक्षक सायरन: ${e.javaClass.simpleName} ${e.message}") }
        finally { restore(c, st); DKLog.d("रक्षक सायरन बंद") }
    }

    @Suppress("DEPRECATION")
    private suspend fun ring(c: Context, st: State) {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        try { st.alarmVol = am.getStreamVolume(AudioManager.STREAM_ALARM) } catch (e: Exception) { Quiet.note(e) }
        try {
            val nm = c.getSystemService(NotificationManager::class.java)
            if (nm != null && nm.isNotificationPolicyAccessGranted && nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) {
                st.filter = nm.currentInterruptionFilter; nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            }
        } catch (e: Exception) { Quiet.note(e) }
        try { st.wake = c.getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dk:rakshak")?.apply { acquire(6 * 60 * 60_000L) } } catch (e: Exception) { Quiet.note(e) }
        // स्क्रीन बंद की (power बटन) = फिर जलाओ, रक्षक की स्क्रीन फिर ऊपर
        try {
            val r = object : BroadcastReceiver() { override fun onReceive(ctx: Context?, i: Intent?) { if (active && !sending) RakshakActivity.show(c) } }
            ContextCompat.registerReceiver(c, r, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
            st.screenOff = r
        } catch (e: Exception) { Quiet.note(e) }
        RakshakActivity.show(c)
        try {
            val v = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator else (c.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
            v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 900, 300), 0), ALARM); st.vib = v
        } catch (e: Exception) { Quiet.note(e) }
        // आवाज़ कम की = तुरंत फिर पूरी (PIN डले बिना कम नहीं)
        val volJob = scope.launch {
            while (isActive) {
                try { if (am.getStreamVolume(AudioManager.STREAM_ALARM) < maxVol) am.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0) } catch (e: Exception) { Quiet.note(e) }
                delay(RakshakRules.VOLUME_CHECK_MS)
            }
        }
        val rate = 22_050
        val pcm = GuardRules.sirenPcm(rate, 1_200)
        st.track = try {
            AudioTrack.Builder().setAudioAttributes(ALARM)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build().apply { write(pcm, 0, pcm.size); setLoopPoints(0, pcm.size, -1) }
        } catch (e: Exception) { DKLog.d("रक्षक: सायरन track नहीं बना (${e.message})"); null }
        val line = RakshakRules.say(Prefs.userName(c))
        val clip = try { com.dk.assistant.voice.HeyDk.clipPcm(c, line) } catch (_: Exception) { null }
        if (clip == null) st.tts = phoneTts(c)
        try {
            while (active) {
                try { st.track?.let { it.reloadStaticData(); it.play() } } catch (e: Exception) { Quiet.note(e) }
                delay(RakshakRules.SIREN_MS)
                try { st.track?.pause() } catch (e: Exception) { Quiet.note(e) }
                say(st, clip, line)
                RakshakActivity.show(c)          // किसी ने home / back से हटाया हो
            }
        } finally { volJob.cancel() }
    }

    private suspend fun say(st: State, clip: ByteArray?, line: String) {
        if (clip != null && clip.size > 1000) {
            val rate = com.dk.assistant.voice.engine.VoiceEngine.RATE
            val tr = try {
                AudioTrack.Builder().setAudioAttributes(ALARM)
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(clip.size).build()
            } catch (_: Exception) { null }
            if (tr != null) {
                st.voice?.release(); st.voice = tr
                try { tr.write(clip, 0, clip.size); tr.play(); delay(clip.size * 1000L / (rate * 2) + 300); tr.stop() } catch (e: Exception) { Quiet.note(e) }
                return
            }
        }
        val t = st.tts ?: return
        try { t.speak(line, TextToSpeech.QUEUE_FLUSH, null, "dk_rakshak"); delay(7_000) } catch (e: Exception) { Quiet.note(e) }
    }

    private fun phoneTts(c: Context): TextToSpeech? = try {
        var tts: TextToSpeech? = null
        tts = TextToSpeech(c) { ok -> if (ok == TextToSpeech.SUCCESS) { tts?.setAudioAttributes(ALARM); tts?.language = Locale("hi", "IN") } }
        tts
    } catch (_: Exception) { null }

    private fun restore(c: Context, st: State) {
        st.screenOff?.let { try { c.unregisterReceiver(it) } catch (e: Exception) { Quiet.note(e) } }
        try { st.track?.stop() } catch (e: Exception) { Quiet.note(e) }
        try { st.track?.release() } catch (e: Exception) { Quiet.note(e) }
        try { st.voice?.release() } catch (e: Exception) { Quiet.note(e) }
        try { st.tts?.stop(); st.tts?.shutdown() } catch (e: Exception) { Quiet.note(e) }
        try { st.vib?.cancel() } catch (e: Exception) { Quiet.note(e) }
        try { st.wake?.takeIf { it.isHeld }?.release() } catch (e: Exception) { Quiet.note(e) }
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (st.alarmVol >= 0) try { am.setStreamVolume(AudioManager.STREAM_ALARM, st.alarmVol, 0) } catch (e: Exception) { Quiet.note(e) }
        if (st.filter >= 0) try { c.getSystemService(NotificationManager::class.java)?.setInterruptionFilter(st.filter) } catch (e: Exception) { Quiet.note(e) }
    }

    // ------------------------------------------------------------------ पावर मेनू

    /** accessibility event: रक्षक चालू हो और पावर मेनू / ऊपर का पैनल खुले = तुरंत बंद (फ़ोन बंद / आवाज़ कम न हो) */
    fun onEvent(svc: DKAccessibilityService, e: AccessibilityEvent) {
        // WhatsApp भेजते समय (फ़ोन खोलना / लॉक स्क्रीन systemui की है) BACK न दबे - वरना PIN वाला हिस्सा बंद
        if (!active || sending || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString().orEmpty()
        if (pkg != "android" && !pkg.contains("systemui")) return
        val texts = ArrayList<String>()
        e.text?.forEach { it?.toString()?.let(texts::add) }
        try { (e.source ?: svc.rootInActiveWindow)?.let { collect(it, texts, 0) } } catch (ex: Exception) { Quiet.note(ex) }
        if (GuardRules.isPowerMenu(texts) || GuardRules.isQuickSettings(texts)) {
            try {
                if (Build.VERSION.SDK_INT >= 31) svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            } catch (ex: Exception) { Quiet.note(ex) }
            note(svc.applicationContext, "पावर मेनू / पैनल खोलने की कोशिश - बंद किया")
            RakshakActivity.show(svc)
        }
    }

    private fun collect(n: AccessibilityNodeInfo, out: MutableList<String>, depth: Int) {
        if (out.size > 150 || depth > 12) return
        n.text?.toString()?.takeIf { it.isNotBlank() }?.let(out::add)
        n.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(out::add)
        for (i in 0 until n.childCount) n.getChild(i)?.let { collect(it, out, depth + 1) }
    }

    // ------------------------------------------------------------------ रिकॉर्ड

    fun note(c: Context, what: String) {
        DKLog.d("${RakshakRules.NAME}: $what")
        try {
            val a = JSONArray(Prefs.str(c, K_LOG, "[]"))
            val l = (0 until a.length()).map { a.optString(it) }.toMutableList()
            l.add(0, SimpleDateFormat("dd MMM hh:mm a", Locale.US).format(Date()) + " • " + what)
            Prefs.edit(c) { putString(K_LOG, JSONArray(l.take(40)).toString()) }
        } catch (e: Exception) { Quiet.note(e) }
    }

    fun log(c: Context): List<String> = try {
        val a = JSONArray(Prefs.str(c, K_LOG, "[]")); (0 until a.length()).map { a.optString(it) }
    } catch (_: Exception) { emptyList() }
}
