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
    // 18 दिसंबर 2026: DK प्रोटेक्टर
    private const val K_TRUST = "rk_trusted"
    private const val K_TRIGGER = "rk_trigger"
    private const val K_STOP = "rk_stop"
    private const val K_TEMPLATE = "rk_template"
    private const val K_STRIKES = "rk_strikes"
    private const val K_SETUP = "rk_setup_asked"
    private const val K_CODE_ONLY = "rk_code_only"
    /** 19 दिसंबर 2026: जिन्होंने सही HELP भेजा (इन्हीं से पिन बिना "STOP DK" चलता है) */
    private const val K_HELPERS = "rk_helpers"
    /** 19 दिसंबर 2026: पिन कितने अंक का (खाने उतने; पिन ख़ुद नहीं) + काली स्क्रीन पर ग़लत पिन की रोक */
    private const val K_PIN_LEN = "rk_pin_len"
    private const val K_SCREEN_LOCK = "rk_screen_lock"

    fun on(c: Context) = Prefs.bool(c, K_ON, false)
    fun setOn(c: Context, v: Boolean) {
        Prefs.edit(c) { putBoolean(K_ON, v) }; DKLog.d("${RakshakRules.NAME}: " + if (v) "चालू" else "बंद")
        RakshakService.refresh(c.applicationContext)        // चालू = हमेशा पीछे चलने वाली सेवा; बंद = सेवा भी बंद
    }
    fun sim(c: Context) = Prefs.str(c, K_SIM, "").trim()
    fun setSim(c: Context, n: String) = Prefs.edit(c) { putString(K_SIM, n.trim()) }
    fun pinSet(c: Context) = Prefs.str(c, K_PIN, "").isNotBlank()
    fun setPin(c: Context, pin: String): Boolean {
        if (!RakshakRules.pinOk(pin)) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        Prefs.edit(c) { putString(K_PIN, AppLockRules.seal(pin, salt)); putString(K_PIN_LEN, pin.length.toString()) }
        return true
    }
    fun pinOk(c: Context, pin: String) = AppLockRules.check(pin, Prefs.str(c, K_PIN, ""))
    /** पिन कितने अंक का (0 = पता नहीं - पुराना पिन; सही पिन एक बार डले तो याद) */
    fun pinLen(c: Context): Int = Prefs.str(c, K_PIN_LEN, "").toIntOrNull() ?: 0
    fun learnPinLen(c: Context, n: Int) { if (n in RakshakRules.PIN_MIN..RakshakRules.PIN_MAX && pinLen(c) != n) Prefs.edit(c) { putString(K_PIN_LEN, n.toString()) } }

    fun screenLock(c: Context): ProtectorRules.ScreenLock = try {
        val p = Prefs.str(c, K_SCREEN_LOCK, "").split(',')
        if (p.size != 3) ProtectorRules.ScreenLock() else ProtectorRules.ScreenLock(p[0].toInt(), p[1].toInt(), p[2].toLong())
    } catch (_: Exception) { ProtectorRules.ScreenLock() }
    private fun setScreenLock(c: Context, s: ProtectorRules.ScreenLock) = Prefs.edit(c) { putString(K_SCREEN_LOCK, "${s.wrong},${s.round},${s.until}") }
    /** काली स्क्रीन पर ग़लत पिन. @return नई हालत (रोका गया तो [ProtectorRules.ScreenLock.until] आगे) */
    @Synchronized fun screenWrong(c: Context): ProtectorRules.ScreenLock {
        val now = System.currentTimeMillis()
        val old = screenLock(c)
        val s = ProtectorRules.screenWrong(old, now)
        setScreenLock(c, s)
        note(c, "काली स्क्रीन पर ग़लत PIN" + if (ProtectorRules.screenLocked(s, now) && !ProtectorRules.screenLocked(old, now))
            " • ${ProtectorRules.SCREEN_MAX_WRONG} बार - ${ProtectorRules.screenLockMs(s.round) / 60_000} मिनट पिन का खाना बंद" else "")
        return s
    }
    fun interval(c: Context) = RakshakRules.interval(Prefs.str(c, K_INTERVAL, RakshakRules.DEFAULT_INTERVAL.toString()).toIntOrNull() ?: 0)
    fun setInterval(c: Context, m: Int) = Prefs.edit(c) { putString(K_INTERVAL, RakshakRules.interval(m).toString()) }
    fun code(c: Context) = Prefs.str(c, K_CODE, "").trim()
    fun setCode(c: Context, v: String) = Prefs.edit(c) { putString(K_CODE, v.trim().lowercase().filter { it.isLetterOrDigit() }.take(16)) }

    /** भरोसेमंद नंबर (लोकेशन इन्हें भी; लौटाने के लिए इन्हीं पर कॉल) */
    fun trusted(c: Context): List<String> = ProtectorRules.parseTrusted(Prefs.str(c, K_TRUST, ""))
    fun setTrusted(c: Context, l: List<String>) = Prefs.edit(c) { putString(K_TRUST, l.joinToString(",")) }
    fun trigger(c: Context) = ProtectorRules.phrase(Prefs.str(c, K_TRIGGER, ""), ProtectorRules.DEFAULT_TRIGGER)
    fun stopWord(c: Context) = ProtectorRules.phrase(Prefs.str(c, K_STOP, ""), ProtectorRules.DEFAULT_STOP)
    fun setPhrases(c: Context, help: String, stop: String): Boolean {
        if (!ProtectorRules.phraseOk(help) || !ProtectorRules.phraseOk(stop) || ProtectorRules.compact(help) == ProtectorRules.compact(stop)) return false
        Prefs.edit(c) { putString(K_TRIGGER, help.trim()); putString(K_STOP, stop.trim()) }; return true
    }
    fun template(c: Context) = Prefs.str(c, K_TEMPLATE, "").takeIf { ProtectorRules.templateOk(it) } ?: ProtectorRules.DEFAULT_TEMPLATE
    fun setTemplate(c: Context, t: String) = Prefs.edit(c) { putString(K_TEMPLATE, if (ProtectorRules.templateOk(t)) t.trim() else "") }
    /** सेटअप की इजाज़तें एक बार माँगी जा चुकीं (बार-बार पॉपअप नहीं) */
    /** 19 दिसंबर 2026: सिर्फ़ गुप्त कोड (पिन बिना) से भी HELP चले - शुरू में चालू ([ProtectorRules.codeOnly]) */
    fun codeOnly(c: Context) = Prefs.bool(c, K_CODE_ONLY, true)
    fun setCodeOnly(c: Context, v: Boolean) = Prefs.edit(c) { putBoolean(K_CODE_ONLY, v) }

    fun setupAsked(c: Context) = Prefs.bool(c, K_SETUP, false)
    fun markSetupAsked(c: Context) = Prefs.edit(c) { putBoolean(K_SETUP, true) }

    private fun strikes(c: Context, k: String): ProtectorRules.Strikes = try {
        val o = org.json.JSONObject(Prefs.str(c, K_STRIKES, "{}")).optJSONObject(k)
        if (o == null) ProtectorRules.Strikes() else ProtectorRules.Strikes(o.optInt("n"), o.optLong("f"), o.optLong("b"))
    } catch (_: Exception) { ProtectorRules.Strikes() }
    @Synchronized private fun setStrikes(c: Context, k: String, s: ProtectorRules.Strikes) {
        try {
            val all = org.json.JSONObject(Prefs.str(c, K_STRIKES, "{}"))
            if (s == ProtectorRules.Strikes()) all.remove(k)
            else all.put(k, org.json.JSONObject().put("n", s.count).put("f", s.firstAt).put("b", s.blockedUntil))
            Prefs.edit(c) { putString(K_STRIKES, all.toString()) }
        } catch (e: Exception) { Quiet.note(e) }
    }

    private fun granted(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED
    fun smsIn(c: Context) = granted(c, Manifest.permission.RECEIVE_SMS)
    fun smsOut(c: Context) = granted(c, Manifest.permission.SEND_SMS)
    fun location(c: Context) = granted(c, Manifest.permission.ACCESS_FINE_LOCATION) || granted(c, Manifest.permission.ACCESS_COARSE_LOCATION)
    fun bgLocation(c: Context) = Build.VERSION.SDK_INT < 29 || granted(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    fun missing(c: Context) = ProtectorRules.missing(trusted(c).isNotEmpty(), pinSet(c), smsIn(c), smsOut(c), location(c))

    @Volatile var active = false
        private set
    /** [RakshakWa] अभी फ़ोन खोलकर WhatsApp भेज रहा है = रक्षक की स्क्रीन / पावर-मेनू जाँच चुप (काम बीच में न रुके) */
    @Volatile var sending = false
        set(v) { field = v; RakshakOverlay.passThrough(v) }      // भेजते समय काली परत रहे, पर छूना आर-पार
    /**
     * 19 दिसंबर 2026 (मालिक: "हमेशा नहीं बजेगा - बैटरी"): सायरन + आवाज़ + कंपन इस समय तक ([ProtectorRules.RING_MS] = 5 मिनट,
     * हर सही HELP पर फिर से). उसके बाद चुप - पर फ़ोन लॉक, काली परत और हर N मिनट की लोकेशन पिन / STOP तक जारी.
     */
    @Volatile private var ringUntil = 0L
    private var callAt = 0L
    /** WhatsApp से HELP भेजने वाले का आख़िरी notification (उसी के अंदर से जवाब - लॉक पर भी, ऐप खोले बिना) */
    private val waKeys = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val waPkg = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val waSeen = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** किस माध्यम से कोड आया (लॉग के लिए) */
    private val lastVia = java.util.concurrent.ConcurrentHashMap<String, ProtectorRules.Via>()
    private fun idKey(id: String) = if (ProtectorRules.notifOnly(id)) id.lowercase() else RakshakRules.norm(id)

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

    private fun helpers(c: Context): List<String> = try {
        val a = JSONArray(Prefs.str(c, K_HELPERS, "[]")); (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
    } catch (_: Exception) { emptyList() }
    /** इस नंबर / WhatsApp नाम से सही HELP आया था? (पिन बिना STOP सिर्फ़ इन्हीं से) */
    fun isHelper(c: Context, from: String): Boolean = active && idKey(from).isNotEmpty() && helpers(c).any { idKey(it) == idKey(from) }
    @Synchronized private fun addHelper(c: Context, from: String) {
        val l = helpers(c)
        if (from.isBlank() || l.any { idKey(it) == idKey(from) }) return
        Prefs.edit(c) { putString(K_HELPERS, JSONArray((l + from.trim()).takeLast(10)).toString()) }
    }

    /**
     * 19 दिसंबर 2026: WhatsApp पर सेव नाम से कोड आया (नंबर notification में नहीं) = फ़ोन के contacts से उसी नाम का नंबर -
     * ताकि उसी नंबर पर SMS भी जाए (पहले "wa:<नाम>" = सिर्फ़ WhatsApp, SMS कभी नहीं).
     */
    private fun contactNumber(c: Context, name: String): String {
        val n = name.trim()
        if (n.isEmpty() || !granted(c, Manifest.permission.READ_CONTACTS)) return ""
        return try {
            c.contentResolver.query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER),
                android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " = ?", arrayOf(n), null)?.use { cur ->
                var out = ""
                while (out.isEmpty() && cur.moveToNext()) {
                    val num = cur.getString(0).orEmpty()
                    if (RakshakRules.replyable(num)) out = num.filter { it.isDigit() || it == '+' }
                }
                out
            } ?: ""
        } catch (e: Exception) { Quiet.note(e); "" }
    }

    // ------------------------------------------------------------------ SMS आया

    /**
     * [RakshakSmsReceiver] से: किसी नंबर से SMS. 18 दिसंबर 2026 (DK प्रोटेक्टर): अब सिर्फ़ "HELP DK <पिन>" / "STOP DK <पिन>" -
     * पिन ग़लत / न हो = कुछ नहीं, कोई जवाब नहीं. @return कोड जैसा मैसेज था (बाकी DK इसे न पढ़े / न बोले)?
     */
    fun onSms(c: Context, from: String, body: String): Boolean {
        val app = c.applicationContext
        if (!on(app) || !pinSet(app)) return false
        val cmd = ProtectorRules.parse(body, trigger(app), stopWord(app)).let { ProtectorRules.codeOnly(it, body, trigger(app), codeOnly(app)) }
            .let { ProtectorRules.stopFromHelper(it, body, stopWord(app), isHelper(app, from)) }
        if (cmd is ProtectorRules.Cmd.None) return false
        if (!RakshakRules.replyable(from)) { note(app, "कोड आया पर नंबर जवाब लायक नहीं (${ProtectorRules.mask(from)})"); return true }
        handle(app, cmd, from, ProtectorRules.Via.SMS)
        return true
    }

    /**
     * [DKNotifListener] से - WhatsApp / मैसेंजर (Telegram, Messenger, Instagram, Signal…) / SMS ऐप पर नया मैसेज.
     * जवाब उसी notification के "जवाब दें" से (लॉक पर भी, ऐप खोले बिना). ग्रुप नहीं.
     * @return कोड वाला मैसेज था = true (तब ऑटो-रिप्लाई / आवाज़ में पढ़ना / notification याद रखना नहीं - पिन कहीं न दिखे/बोले)
     */
    fun onWhatsApp(c: Context, key: String, pkg: String, title: String, extras: android.os.Bundle, canReply: Boolean, vararg ids: String?): Boolean {
        val app = c.applicationContext
        val sms = ProtectorRules.isSmsApp(pkg)
        if ((!RakshakRules.isWa(pkg) && !ProtectorRules.isChat(pkg) && !sms) || !on(app) || !pinSet(app)) return false
        if (extras.getBoolean(android.app.Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return false
        val msgs = extras.getParcelableArray(android.app.Notification.EXTRA_MESSAGES)
        val last = msgs?.lastOrNull()?.let { (it as? android.os.Bundle)?.getCharSequence("text")?.toString() }
        val text = last ?: extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString().orEmpty()
        var cmd = ProtectorRules.parse(text, trigger(app), stopWord(app)).let { ProtectorRules.codeOnly(it, text, trigger(app), codeOnly(app)) }
        // सिर्फ़ "STOP DK" (पिन बिना) - भेजने वाला पता चलने के बाद जाँच कि उसी ने HELP भेजा था
        val stopOnly = cmd is ProtectorRules.Cmd.None && ProtectorRules.stopFromHelper(cmd, text, stopWord(app), true) !is ProtectorRules.Cmd.None
        if (cmd is ProtectorRules.Cmd.None && !stopOnly) return false
        // ऐप वही notification बार-बार ताज़ा करता है (हमारा जवाब जुड़ने पर भी) - एक ही कोड मैसेज पर एक ही बार
        val at = (msgs?.lastOrNull() as? android.os.Bundle)?.getLong("time", 0L) ?: 0L
        val fp = "$key|$at|${text.hashCode()}"
        if (at > 0L && waSeen.put(key, fp) == fp) return true
        // SMS ऐप: SMS रिसीवर यही मैसेज सुन चुका (या सुनेगा) - दोबारा नहीं; बस notification छिपे (पिन लॉक स्क्रीन पर न दिखे)
        if (sms) return !stopOnly
        val person = if (Build.VERSION.SDK_INT >= 28) senderKey(msgs?.lastOrNull() as? android.os.Bundle) else null
        val via = ProtectorRules.via(pkg)
        val number = RakshakRules.waSender(title, *ids, person).ifBlank { if (via == ProtectorRules.Via.WHATSAPP) contactNumber(app, title) else "" }
        val id = if (via == ProtectorRules.Via.WHATSAPP) RakshakRules.waId(number, title) else ProtectorRules.imId(number, title)
        if (stopOnly) {
            cmd = ProtectorRules.stopFromHelper(cmd, text, stopWord(app), isHelper(app, id))
            if (cmd is ProtectorRules.Cmd.None) return false
        }
        if (canReply) { waKeys[idKey(id)] = key; waPkg[idKey(id)] = pkg }
        handle(app, cmd, id, via)
        return true
    }

    /** कोड जाँचो: ग़लत = चुप (5 बार = 1 घंटा अनदेखा + मालिक को ख़बर); सही HELP = शुरू / ताज़ा लोकेशन; सही STOP = बंद */
    private fun handle(app: Context, cmd: ProtectorRules.Cmd, from: String, via: ProtectorRules.Via) {
        val who = from.trim()           // लॉग में पूरा (सिर्फ़ मालिक के फ़ोन में); बाहर भेजी ख़बर में छिपा ([ProtectorRules.mask])
        val now = System.currentTimeMillis()
        val sk = idKey(from)
        val st = strikes(app, sk)
        if (ProtectorRules.blocked(st, now)) { DKLog.d("${ProtectorRules.NAME}: रोका हुआ भेजने वाला ($who) - अनदेखा"); return }
        if (RakshakRules.same(from, sim(app))) { note(app, "अपने ही नंबर से कोड - अनदेखा"); return }
        val pin = when (cmd) { is ProtectorRules.Cmd.Help -> cmd.pin; is ProtectorRules.Cmd.Stop -> cmd.pin; else -> return }
        // 19 दिसंबर 2026: जिस नंबर से HELP आया था, उसी से पिन बिना "STOP DK" = बंद (मालिक पिन भूल जाए तब भी)
        if (ProtectorRules.helperStop(cmd)) {
            if (!isHelper(app, from)) return
            note(app, "STOP कोड (HELP भेजने वाले नंबर से) • ${ProtectorRules.viaLabel(via)} • $who")
            stopNow(app)
            return
        }
        if (ProtectorRules.pinNeeded(cmd) && !pinOk(app, pin)) {
            val (ns, nowBlocked) = ProtectorRules.wrong(st, now)
            setStrikes(app, sk, ns)
            note(app, "ग़लत कोड • ${ProtectorRules.viaLabel(via)} • $who" + if (nowBlocked) " • ${ProtectorRules.MAX_WRONG} बार - 1 घंटा अनदेखा" else "")
            if (nowBlocked) tellOwner(app, ProtectorRules.blockedNote(from))
            return                          // कोई जवाब नहीं - सामने वाले को पता ही न चले
        }
        setStrikes(app, sk, ProtectorRules.Strikes())
        if (cmd is ProtectorRules.Cmd.Stop) {
            note(app, "STOP कोड सही • ${ProtectorRules.viaLabel(via)} • $who")
            stopNow(app)
            return
        }
        lastVia[idKey(from)] = via
        addHelper(app, from)
        note(app, (if (active) "फिर HELP कोड (ताज़ा लोकेशन)" else "HELP कोड सही - शुरू") + " • ${ProtectorRules.viaLabel(via)} • $who")
        start(app, from)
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
        // भेजने वाला (कोई भी अनजान नंबर) हमेशा सूची में - भरोसेमंद नंबर उसकी जगह नहीं खाते ([ProtectorRules.withSender])
        val list = ProtectorRules.withTrusted(ProtectorRules.withSender(senders(app), from, trusted(app)), trusted(app), sim(app))
        setSenders(app, list)
        Prefs.edit(app) { putBoolean(K_ACTIVE, true) }
        ringUntil = ProtectorRules.ringUntil(System.currentTimeMillis())     // हर सही HELP = फिर 5 मिनट बजे
        RakshakService.start(app)
        // जिस माध्यम से कोड आया, पहले उसी में (इसी भेजने वाले को), फिर भरोसेमंद नंबरों को
        if (list.any { RakshakRules.sameId(it, from) }) scope.launch {
            sendTo(app, from, 0)
            trusted(app).filter { t -> !RakshakRules.sameId(t, from) }.forEach { t -> sendTo(app, t, 0) }
        }
        if (active) return
        active = true
        DKLog.d("${RakshakRules.NAME}: शुरू - सायरन + लोकेशन (${list.size} नंबर, हर ${interval(app)} मिनट)")
        alarmJob = scope.launch { runAlarm(app) }
        trackJob = scope.launch { track(app) }
        RakshakService.refresh(app)         // notification में पूरी स्क्रीन की चेतावनी (लॉक स्क्रीन के ऊपर)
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
        stopNow(app)
        return true
    }

    /** सही पिन (ऐप में या "STOP DK <पिन>" मैसेज से) = सायरन, लोकेशन, स्क्रीन सब बंद; पूछने वालों को ख़बर */
    private fun stopNow(app: Context) {
        val l = senders(app)
        active = false
        ringUntil = 0L
        RakshakOverlay.close()
        alarmJob?.cancel(); trackJob?.cancel(); alarmJob = null; trackJob = null
        Prefs.edit(app) { putBoolean(K_ACTIVE, false); putString(K_SENDERS, "[]"); putString(K_HELPERS, "[]"); putString(K_SCREEN_LOCK, "") }
        synchronized(lastSent) { lastSent.clear() }
        RakshakWa.clear(app)
        note(app, "सही PIN - रक्षक बंद")
        scope.launch {
            l.forEach { to ->
                waKeys[idKey(to)]?.let { k -> com.dk.assistant.DKNotifListener.reply(app, k, RakshakRules.STOPPED_MSG) }
                if (!ProtectorRules.notifOnly(to)) sms(app, to, RakshakRules.STOPPED_MSG)
            }
            waKeys.clear(); waPkg.clear(); lastVia.clear()
        }
        RakshakActivity.closeAll()
        RakshakService.refresh(app)
    }

    /** मालिक को ख़बर: इस फ़ोन पर notification + भरोसेमंद नंबरों पर SMS (हमलावर को कुछ नहीं) */
    private fun tellOwner(app: Context, text: String) {
        RakshakService.alert(app, text)
        scope.launch { trusted(app).forEach { t -> sms(app, t, text) } }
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
        val fix = locate(c)
        val link = fix?.let { RakshakRules.mapsLink(it.lat, it.lon) }
        val where = fix?.let { ProtectorRules.where(it.ageMs, it.gps, it.accM) }.orEmpty()
        val msg = (if (n > 0) "#$n " else "") + ProtectorRules.reply(template(c), Prefs.userName(c), trusted(c), link, where, battery(c))
        note(c, "लोकेशन" + (lastVia[key]?.let { " • " + ProtectorRules.viaLabel(it) } ?: "") + " • $to • " + (link?.let { "$it $where" } ?: "नहीं मिली"))
        val upd = if (n > 0) " (अपडेट #$n)" else ""
        val miss = if (fix == null) " • लोकेशन नहीं मिली" else ""
        // 1) WhatsApp notification के अंदर से (HELP WhatsApp पर आया हो) - लॉक स्क्रीन पर भी, ऐप खोले बिना, तुरंत
        var waDone = false
        waKeys[key]?.let { k ->
            val err = com.dk.assistant.DKNotifListener.reply(c, k, msg)
            waDone = err == null
            note(c, (if (waDone) "WhatsApp लोकेशन (notification से): $to" else "WhatsApp notification से नहीं गया: ${err?.take(40)}") + upd)
        }
        // 2) SMS - असली नतीजा (रिचार्ज / नेटवर्क न हो तो "गया" नहीं माना जाता)
        val smsOk: Boolean? = if (ProtectorRules.notifOnly(to)) false else if (!smsOut(c)) false else RakshakWa.smsSent(c, to, msg)
        if (!ProtectorRules.notifOnly(to)) note(c, when (smsOk) {
            true -> "लोकेशन SMS भेजा: $to"
            false -> "SMS नहीं गया (रिचार्ज/नेटवर्क?): $to"
            null -> "SMS का पता नहीं चला: $to"
        } + upd + miss)
        // 3) WhatsApp ऐप से (लॉक हो तो खुद खोलकर, भेजकर, फिर लॉक)
        val pkg = waPkg[key] ?: RakshakRules.WA_PKGS.firstOrNull { installed(c, it) } ?: "com.whatsapp"
        if (RakshakRules.waOpen(n, smsOk, waDone, netOn(c), DKAccessibilityService.instance != null, installed(c, pkg), !ProtectorRules.notifOnly(to)))
            note(c, "WhatsApp लोकेशन: $to • " + RakshakWa.send(c, to, msg, pkg) + upd)
        else if (!waDone && smsOk != true) note(c, "WhatsApp नहीं भेजा: " + when {
            ProtectorRules.notifOnly(to) -> "नंबर पता नहीं"
            !netOn(c) -> "इंटरनेट नहीं"
            DKAccessibilityService.instance == null -> "Accessibility बंद"
            else -> "WhatsApp नहीं मिला"
        })
    }

    /**
     * लोकेशन: पहले GPS से ताज़ा ([ProtectorRules.GPS_WAIT_MS] तक), न मिले तो फ़ोन की आख़िरी ज्ञात (GPS / नेटवर्क / fused) -
     * कितनी पुरानी है वह साथ में ([GuardRules.Fix.ageMs]).
     */
    private suspend fun locate(c: Context): GuardRules.Fix? {
        val f = try { Guard.preciseFix(c, ProtectorRules.GPS_WAIT_MS) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Quiet.note(e); null }
        return f ?: lastKnown(c)
    }

    @Suppress("MissingPermission")
    private fun lastKnown(c: Context): GuardRules.Fix? {
        if (!location(c)) return null
        val lm = c.getSystemService(android.location.LocationManager::class.java) ?: return null
        val all = try { lm.getProviders(false) } catch (_: Exception) { emptyList<String>() }
        val best = all.mapNotNull { p -> try { lm.getLastKnownLocation(p) } catch (_: Exception) { null } }.maxByOrNull { it.elapsedRealtimeNanos } ?: return null
        val age = (android.os.SystemClock.elapsedRealtimeNanos() - best.elapsedRealtimeNanos) / 1_000_000L
        return GuardRules.Fix(best.latitude, best.longitude, if (best.hasAccuracy()) best.accuracy else -1f, best.provider == android.location.LocationManager.GPS_PROVIDER, age)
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
        // 19 दिसंबर 2026 (जड़ #2 - "फ़ोन नहीं बजता"): पहले MODE_IN_COMMUNICATION (DK लाइव का कॉल-mode स्पीकर / Bluetooth / कोई
        // इंटरनेट-कॉल ऐप अटका) को "कॉल चल रही" मानकर सायरन हमेशा चुप रहता था. अब वह असली कॉल नहीं ([RakshakRules.callMode]) -
        // और अटका कॉल-mode हटाकर सायरन पूरी आवाज़ में
        try { if (am.mode == AudioManager.MODE_IN_COMMUNICATION && !inCall(c)) am.mode = AudioManager.MODE_NORMAL } catch (e: Exception) { Quiet.note(e) }
        // 19 दिसंबर 2026: पहले काली परत ऊपर, फिर फ़ोन लॉक (स्क्रीन बंद) - पावर से खोलो तो फ़ोन का लॉक / वॉलपेपर नहीं, यही परत
        RakshakActivity.show(c)
        scope.launch { delay(3_000); if (active) lockScreen(c) }
        // आवाज़ कम की = तुरंत फिर पूरी (PIN डले बिना कम नहीं) - सिर्फ़ बजने के 5 मिनट में
        val volJob = scope.launch {
            while (isActive) {
                if (ProtectorRules.ringing(System.currentTimeMillis(), ringUntil)) try { if (am.getStreamVolume(AudioManager.STREAM_ALARM) < maxVol) am.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0) } catch (e: Exception) { Quiet.note(e) }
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
        val line = ProtectorRules.say(trusted(c))
        val clip = try { com.dk.assistant.voice.HeyDk.clipPcm(c, line) } catch (_: Exception) { null }
        if (clip == null) st.tts = phoneTts(c)
        var wasInCall = false
        var loud = false
        try {
            while (active) {
                // फ़ोन लौटाने वाली कॉल चल रही है (स्क्रीन के बटन से / किसी ने कॉल किया) = सायरन थमे, बात हो सके; कॉल ख़त्म = फिर
                // 19 दिसंबर 2026 (मालिक): कॉल आए = सिर्फ़ उठाना + बात; कॉल की स्क्रीन से हटे (होम / कोई ऐप) = तुरंत काली स्क्रीन
                // (कॉल चलती रहती है); कॉल ख़त्म = तुरंत फिर लॉक + काली स्क्रीन + सिर्फ़ पिन का खाना
                if (inCall(c)) {
                    if (!wasInCall) {
                        wasInCall = true; callAt = System.currentTimeMillis()
                        RakshakOverlay.hideForCall()                  // काली परत हटे - कॉल उठाओ / बात करो
                        if (callMode(c) == AudioManager.MODE_RINGTONE) RakshakActivity.closeAll()
                        if (loud) { loud = false; quiet(st) }
                    }
                    if (System.currentTimeMillis() - callAt > 3_000) guardCall(c)   // कॉल की स्क्रीन आने का समय

                    delay(700); continue
                }
                if (ProtectorRules.callEnded(wasInCall, false)) {
                    wasInCall = false
                    note(c, "कॉल ख़त्म - फिर लॉक + काली स्क्रीन")
                    lockScreen(c)
                    RakshakActivity.show(c)
                }
                // 5 मिनट बज लिया = चुप (बैटरी); लॉक + परत + लोकेशन जारी. फिर HELP आए = [ringUntil] आगे = फिर बजे
                if (!ProtectorRules.ringing(System.currentTimeMillis(), ringUntil)) {
                    if (loud) { loud = false; quiet(st); note(c, "5 मिनट बजा - अब चुप (फ़ोन लॉक, लोकेशन जारी)") }
                    if (RakshakOverlay.ready()) RakshakActivity.show(c)      // परत बनी रहे (स्क्रीन ज़बरदस्ती नहीं जलती)
                    delay(2_000); continue
                }
                if (!loud) { loud = true; buzz(c, st) }
                try { st.track?.let { it.reloadStaticData(); it.play() } } catch (e: Exception) { Quiet.note(e) }
                delay(RakshakRules.SIREN_MS)
                try { st.track?.pause() } catch (e: Exception) { Quiet.note(e) }
                say(st, clip, line)
                RakshakActivity.show(c)          // किसी ने home / back से हटाया हो
            }
        } finally { volJob.cancel() }
    }

    private fun callMode(c: Context): Int = try { (c.getSystemService(Context.AUDIO_SERVICE) as AudioManager).mode } catch (_: Exception) { 0 }

    /** कॉल चलते हुए: कॉल की स्क्रीन के सिवा कुछ सामने = काली स्क्रीन ऊपर ([ProtectorRules.coverDuringCall]) */
    fun guardCall(c: Context) {
        if (!active || sending) return
        val fg = DKAccessibilityService.instance?.currentPackage().orEmpty()
        if (ProtectorRules.coverDuringCall(callMode(c), fg, c.packageName)) RakshakActivity.show(c, overCall = true)
    }

    private fun buzz(c: Context, st: State) {
        try {
            val v = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator else (c.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
            v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 900, 300), 0), ALARM); st.vib = v
        } catch (e: Exception) { Quiet.note(e) }
    }

    private fun quiet(st: State) {
        try { st.track?.pause() } catch (e: Exception) { Quiet.note(e) }
        try { st.tts?.stop() } catch (e: Exception) { Quiet.note(e) }
        try { st.vib?.cancel() } catch (e: Exception) { Quiet.note(e) }
    }

    /** 19 दिसंबर 2026: ग़लत पिन = फ़ोन तुरंत लॉक (स्क्रीन बंद), पहले से लॉक हो तब भी; WhatsApp भेजते समय नहीं */
    fun lockNow(c: Context) {
        if (sending || Build.VERSION.SDK_INT < 28) return
        try { DKAccessibilityService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) } catch (e: Exception) { Quiet.note(e) }
        note(c, "ग़लत PIN - फ़ोन फिर लॉक")
    }

    /** कॉल चल रही है? (बजती / बात) */
    fun inCall(c: Context): Boolean = try {
        val m = (c.getSystemService(Context.AUDIO_SERVICE) as AudioManager).mode
        RakshakRules.callMode(m, System.currentTimeMillis() - callTapAt)
    } catch (_: Exception) { false }

    /** स्क्रीन से लौटाने वाली कॉल का बटन कब दबा (तभी WhatsApp/इंटरनेट वाली कॉल को "कॉल चल रही" मानें) */
    @Volatile private var callTapAt = 0L
    fun callTapped() { callTapAt = System.currentTimeMillis() }

    /** 19 दिसंबर 2026: सायरन शुरू होते ही फ़ोन लॉक (Accessibility से) - फिर ऊपर काली स्क्रीन; WhatsApp भेजते समय नहीं */
    private fun lockScreen(c: Context) {
        if (sending || Build.VERSION.SDK_INT < 28) return
        try {
            val km = c.getSystemService(android.app.KeyguardManager::class.java)
            if (km?.isKeyguardLocked == true) return
            DKAccessibilityService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
            note(c, "फ़ोन लॉक किया")
        } catch (e: Exception) { Quiet.note(e) }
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
        // 19 दिसंबर 2026: कॉल के बीच कॉल की स्क्रीन से हटे = तुरंत काली स्क्रीन (700ms की जाँच का इंतज़ार नहीं)
        if (active && !sending && e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && inCall(svc)) {
            val p = e.packageName?.toString().orEmpty()
            if (p != "android" && !p.contains("systemui") && ProtectorRules.coverDuringCall(callMode(svc), p, svc.packageName)) RakshakActivity.show(svc, overCall = true)
        }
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
