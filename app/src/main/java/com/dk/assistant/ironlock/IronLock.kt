package com.dk.assistant.ironlock

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.view.accessibility.AccessibilityEvent
import com.dk.assistant.DKLog
import com.dk.assistant.Quiet
import org.json.JSONObject

/**
 * 6 दिसंबर 2026 (मालिक): DK आयरन लॉक का दिमाग.
 *
 * चरण: OFF -> (स्विच / आवाज़) TIMER -> टाइमर पूरा = LOCKED -> समय पूरा / सीक्रेट पिन / पहेलियाँ = OFF.
 * LOCKED में पूरी स्क्रीन पर ताला ([IronOverlay], Device Owner हो तो [IronLockActivity] + Lock Task Mode).
 * ताला हटता है सिर्फ़: आती / चलती कॉल, डायलर / अलार्म सामने, या इमरजेंसी उपयोग (गिनती वाला, [IronStore.emgLeft]).
 * हर बात स्थायी मेमोरी में ([IronStore]) - restart / ऐप क्रैश के बाद [IronService] वहीं से सँभालता है.
 */
object IronLock {
    data class State(
        val phase: IronRules.Phase,
        val left: Long,
        val emgActive: Boolean,
        val emgLeftMs: Long,
        val emgLeft: Int,
        val emgMax: Int,
        val puzzle: Boolean,
        val show: Boolean
    )

    /** सामने वाला ऐप (Accessibility से) */
    @Volatile var fg: String = ""
    /** Accessibility न हो तो "फ़ोन करें" के बाद इतनी देर ताला हटा (elapsed) */
    @Volatile private var callGraceUntil = 0L
    private const val CALL_GRACE_MS = 2 * 60_000L

    fun active(c: Context) = IronStore.phase(c) != IronRules.Phase.OFF
    fun locked(c: Context) = IronStore.phase(c) == IronRules.Phase.LOCKED

    /** फ़ीचर चालू करना: टाइमर शुरू. पिन ज़रूरी. */
    fun arm(c: Context, timerMin: Int = IronStore.timerMin(c), lockMin: Int = IronStore.lockMin(c)): String {
        if (!IronStore.hasPin(c)) return "पहले सीक्रेट इमरजेंसी पिन सेट करें"
        if (locked(c)) return "लॉक पहले से लगा है"
        IronStore.setTimerMin(c, timerMin); IronStore.setLockMin(c, lockMin)
        IronStore.setTimerDl(c, IronStore.newDeadline(c, IronRules.clampTimer(timerMin) * IronRules.MIN))
        IronStore.setArmed(c, true)
        IronStore.setPhase(c, IronRules.Phase.TIMER)
        DKLog.d("आयरन लॉक: टाइमर $timerMin मिनट, लॉक $lockMin मिनट")
        IronService.start(c)
        return "आयरन लॉक चालू - ${IronRules.durLabel(timerMin)} बाद ${IronRules.durLabel(lockMin)} का लॉक"
    }

    /** लॉक लगने से पहले बंद (लगने के बाद सिर्फ़ पिन / पहेली / समय) */
    fun cancel(c: Context): Boolean {
        if (locked(c)) return false
        IronStore.setTimerDl(c, null)
        IronStore.setArmed(c, false)
        IronStore.setPhase(c, IronRules.Phase.OFF)
        IronService.stop(c)
        return true
    }

    private fun startLock(c: Context) {
        val min = IronStore.lockMin(c)
        IronStore.beginLock(c, min)
        IronStore.setLockDl(c, IronStore.newDeadline(c, min * IronRules.MIN))
        IronStore.setTimerDl(c, null)
        IronStore.setEmgDl(c, null)
        IronStore.setPhase(c, IronRules.Phase.LOCKED)
        fg = ""   // पुराना (घंटों पहले का) डायलर / घड़ी ताले को न रोके
        DKLog.d("आयरन लॉक: लॉक लगा ($min मिनट)")
        try { IronAdmin.onLock(c) } catch (e: Exception) { Quiet.note(e) }
    }

    /** लॉक खत्म (समय / पिन / पहेली) - फ़ोन सामान्य */
    fun finish(c: Context, how: IronRules.How) {
        if (IronStore.phase(c) == IronRules.Phase.LOCKED) {
            val start = IronStore.lockStart(c)
            val ran = (IronStore.wall() - start).coerceAtLeast(0L)
            IronStore.addHistory(c, IronStore.Entry(start, IronStore.lockTotalMin(c), ran, IronStore.lockEmg(c), how, IronStore.tamper(c)))
        }
        IronStore.setLockDl(c, null); IronStore.setTimerDl(c, null); IronStore.setEmgDl(c, null)
        IronStore.setArmed(c, false)
        IronStore.setPhase(c, IronRules.Phase.OFF)
        DKLog.d("आयरन लॉक: खुला (${how.hi})")
        try { IronAdmin.onUnlock(c) } catch (e: Exception) { Quiet.note(e) }
        IronOverlay.hide()
        IronLockActivity.closeAll()
        IronService.stop(c)
    }

    /** हर सेकंड: चरण बदलना + बचा समय सेव ([IronService]) */
    fun tick(c: Context): State {
        val emgMax = IronStore.emgMax(c)
        when (IronStore.phase(c)) {
            IronRules.Phase.OFF -> return State(IronRules.Phase.OFF, 0, false, 0, IronStore.emgLeft(c), emgMax, false, false)
            IronRules.Phase.TIMER -> {
                val d = IronStore.timerDl(c)
                val left = IronStore.left(c, d)
                if (d == null || left <= 0L) startLock(c)
                else {
                    IronStore.setTimerDl(c, IronRules.tick(d, left, IronStore.wall()))
                    return State(IronRules.Phase.TIMER, left, false, 0, IronStore.emgLeft(c), emgMax, false, false)
                }
            }
            IronRules.Phase.LOCKED -> Unit
        }
        val d = IronStore.lockDl(c)
        // टूटा / गायब डेटा = फ़ोन न फँसे (ताला हटे)
        if (d == null) { finish(c, IronRules.How.TIME); return tick(c) }
        val left = IronStore.left(c, d)
        if (left <= 0L) { finish(c, IronRules.How.TIME); return tick(c) }
        if (!IronStore.tamper(c) && IronRules.tampered(d, IronStore.wall(), IronStore.elapsed(), IronStore.boot(c))) {
            IronStore.markTamper(c); DKLog.d("आयरन लॉक: सिस्टम घड़ी बदली गई - गिनती पर असर नहीं (elapsed घड़ी)")
        }
        IronStore.setLockDl(c, IronRules.tick(d, left, IronStore.wall()))
        val ed = IronStore.emgDl(c)
        var emgMs = IronStore.left(c, ed)
        if (ed != null && emgMs <= 0L) { IronStore.setEmgDl(c, null); emgMs = 0L; DKLog.d("आयरन लॉक: इमरजेंसी समय पूरा - लॉक वापस") }
        else if (ed != null) IronStore.setEmgDl(c, IronRules.tick(ed, emgMs, IronStore.wall()))
        val emg = emgMs > 0L
        val puzzle = IronRules.puzzleAllowed(IronStore.puzzleOn(c), IronStore.lockTotalMin(c))
        val show = !emg && !callBusy(c) && !IronRules.allowedFg(fg, dialer(c)) && IronStore.elapsed() >= callGraceUntil
        return State(IronRules.Phase.LOCKED, left, emg, emgMs, IronStore.emgLeft(c), emgMax, puzzle, show)
    }

    /** इमरजेंसी उपयोग: N मिनट के लिए सब ऐप खुले (गिनती एक कम). false = बचा नहीं */
    fun emergency(c: Context): Boolean {
        if (!locked(c) || IronStore.left(c, IronStore.emgDl(c)) > 0L) return false
        if (IronStore.emgLeft(c) <= 0) return false
        IronStore.useEmg(c)
        IronStore.setEmgDl(c, IronStore.newDeadline(c, IronStore.emgMin(c) * IronRules.MIN))
        DKLog.d("आयरन लॉक: इमरजेंसी उपयोग (${IronStore.emgMin(c)} मिनट), बचे ${IronStore.emgLeft(c)}")
        try { IronAdmin.onEmergency(c) } catch (e: Exception) { Quiet.note(e) }
        IronOverlay.hide()
        IronLockActivity.closeAll()
        return true
    }

    /** सीक्रेट पिन: सही = लॉक तुरंत टूटे (टाइमर में भी बंद) */
    fun pin(c: Context, pin: String): IronStore.PinResult {
        val r = IronStore.checkPin(c, pin)
        if (r is IronStore.PinResult.Ok) {
            if (locked(c)) finish(c, IronRules.How.PIN) else cancel(c)
        }
        return r
    }

    /** सारी पहेलियाँ पूरी */
    fun puzzleDone(c: Context): Boolean {
        if (!locked(c) || !IronRules.puzzleAllowed(IronStore.puzzleOn(c), IronStore.lockTotalMin(c))) return false
        finish(c, IronRules.How.PUZZLE)
        return true
    }

    /** "फ़ोन करें": डायलर (112 भी यहीं से) */
    fun openDialer(c: Context) {
        callGraceUntil = IronStore.elapsed() + if (com.dk.assistant.Setup.accessibilityOn()) 0L else CALL_GRACE_MS
        IronOverlay.hide()
        try {
            c.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { Quiet.note(e) }
    }

    fun dialer(c: Context): String? = try { (c.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager)?.defaultDialerPackage } catch (e: Exception) { Quiet.note(e); null }

    /** कॉल आ रही / चल रही */
    @Suppress("DEPRECATION")
    fun callBusy(c: Context): Boolean = try {
        val tm = c.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        (tm?.callState ?: TelephonyManager.CALL_STATE_IDLE) != TelephonyManager.CALL_STATE_IDLE
    } catch (e: SecurityException) { Quiet.note(e); false } catch (e: Exception) { Quiet.note(e); false }

    /** Accessibility घटना: सामने वाला ऐप + नोटिफ़िकेशन पट्टी बंद + service ज़िंदा */
    fun onEvent(svc: AccessibilityService, e: AccessibilityEvent) {
        if (IronStore.phase(svc) == IronRules.Phase.OFF) return
        if (!IronService.running) IronService.start(svc)
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString().orEmpty()
        if (pkg.isEmpty() || pkg == svc.packageName || isKeyboard(svc, pkg)) return
        if (pkg == "com.android.systemui") {
            val cls = e.className?.toString().orEmpty()
            // ताला लगा हो तो नोटिफ़िकेशन पट्टी से कोई ऐप न खुले (कॉल के समय नहीं; पावर मेनू नहीं)
            if (IronOverlay.showing && !callBusy(svc) && !cls.contains("GlobalActions", true) && !cls.contains("Power", true)) {
                val act = if (Build.VERSION.SDK_INT >= 31) AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE else AccessibilityService.GLOBAL_ACTION_BACK
                try { svc.performGlobalAction(act) } catch (ex: Exception) { Quiet.note(ex) }
            }
            return
        }
        fg = pkg
        IronService.poke()
    }

    private fun isKeyboard(c: Context, pkg: String): Boolean {
        val ime = try { Settings.Secure.getString(c.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty() } catch (e: Exception) { Quiet.note(e); "" }
        return ime.substringBefore('/') == pkg || pkg.contains("inputmethod", true) || pkg.contains("keyboard", true)
    }

    /** DK के आवाज़ / एजेंट वाले काम - लॉक में सिर्फ़ कॉल-अलार्म वाले */
    fun deny(c: Context, type: String): String? {
        if (!locked(c) || IronRules.actionAllowed(type)) return null
        if (IronStore.left(c, IronStore.emgDl(c)) > 0L) return null
        return IronRules.DENY_SAY
    }

    /** "डीके, आयरन लॉक ऑन करो, 20 मिनट टाइमर, 2 घंटे लॉक" */
    fun voice(c: Context, a: JSONObject): String {
        val on = a.optBoolean("on", true)
        if (locked(c)) return "ERROR_DENIED: बॉस, आयरन लॉक लग चुका है - अब आवाज़ से नहीं हटेगा। सिर्फ़ सीक्रेट पिन से खुलेगा, या समय पूरा होने पर।"
        if (!on) {
            if (!active(c)) return "SAID: आयरन लॉक पहले से बंद है।"
            cancel(c)
            return "SAID: ठीक है बॉस, आयरन लॉक बंद कर दिया - लॉक नहीं लगेगा।"
        }
        if (!IronStore.hasPin(c)) {
            openSettings(c)
            return "ERROR_DENIED: बॉस, पहले सीक्रेट इमरजेंसी पिन सेट करना होगा - आयरन लॉक की सेटिंग खोल दी है।"
        }
        if (!IronOverlay.ready() && !IronAdmin.isOwner(c)) {
            openSettings(c)
            return "ERROR_PERM: बॉस, DK Accessibility चालू होनी चाहिए - आयरन लॉक की सेटिंग खोल दी है।"
        }
        val t = a.optInt("timer_min", 0).takeIf { it > 0 } ?: IronStore.timerMin(c)
        val l = a.optInt("lock_min", 0).takeIf { it > 0 } ?: IronStore.lockMin(c)
        arm(c, t, l)
        return "SAID: ठीक है बॉस, आयरन लॉक चालू - ${IronRules.durLabel(t)} बाद फ़ोन ${IronRules.durLabel(l)} के लिए लॉक हो जाएगा।"
    }

    private fun openSettings(c: Context) {
        try {
            c.startActivity(Intent(c, com.dk.assistant.SettingsActivity::class.java).putExtra("section", "ironlock").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { Quiet.note(e) }
    }

    /** बैटरी बचत से छूट है? */
    fun batteryFree(c: Context): Boolean = try {
        (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(c.packageName)
    } catch (e: Exception) { Quiet.note(e); false }
}
