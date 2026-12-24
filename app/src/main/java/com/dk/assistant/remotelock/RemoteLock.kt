package com.dk.assistant.remotelock

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.app.Notification
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import com.dk.assistant.AppLockRules
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.DKNotifListener
import com.dk.assistant.Guard
import com.dk.assistant.PhoneLockStore
import com.dk.assistant.Prefs
import com.dk.assistant.Quiet
import com.dk.assistant.ironlock.IronAdmin
import com.dk.assistant.rakshak.RakshakRules
import com.dk.assistant.rakshak.RakshakWa
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * 24 दिसंबर 2026 (मालिक): **DK रिमोट लॉक** - अलग फ़ीचर (रक्षक से अलग, उसके बंद होने पर भी चले).
 * किसी भी फ़ोन से इस फ़ोन के WhatsApp पर:
 *  - "DK LOCK <कोड>"   → स्क्रीन लॉक
 *  - "DK UNLOCK <कोड>" → फ़ोन अनलॉक (फ़ोन का PIN / पैटर्न DK में सेव हो - Settings → फ़ोन लॉक / अनलॉक)
 * कोड = मालिक का अपना अलग कोड (4-8 अंक), Settings → सुरक्षा → DK रिमोट लॉक में रखें / बदलें. कोड सिर्फ़ hash में रहता है.
 * ग़लत कोड = कोई जवाब नहीं; 5 बार ग़लत = वह भेजने वाला 1 घंटा अनदेखा. ग्रुप के मैसेज नहीं.
 * कोड वाला मैसेज न आवाज़ में पढ़ा जाता है, न याद रखा जाता है, न ऑटो-रिप्लाई.
 */
object RemoteLock {
    private const val K_ON = "remote_lock_on"
    private const val K_HASH = "remote_lock_hash"
    private const val K_NO_CODE = "remote_lock_no_code"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val seen = ConcurrentHashMap<String, String>()
    private val strikes = ConcurrentHashMap<String, Pair<Int, Long>>()

    fun on(c: Context) = Prefs.bool(c, K_ON, false)
    fun setOn(c: Context, v: Boolean) { Prefs.edit(c) { putBoolean(K_ON, v) } }
    fun hasCode(c: Context) = Prefs.str(c, K_HASH, "").isNotBlank()
    fun lockNoCode(c: Context) = Prefs.bool(c, K_NO_CODE, false)
    fun setLockNoCode(c: Context, v: Boolean) { Prefs.edit(c) { putBoolean(K_NO_CODE, v) } }
    fun check(c: Context, code: String) = code.isNotEmpty() && AppLockRules.check(code, Prefs.str(c, K_HASH, ""))

    /** नया कोड: पहले से कोड हो तो [old] सही होना ज़रूरी. null = सेव, नहीं तो कारण */
    fun setCode(c: Context, code: String, old: String?): String? {
        if (!RemoteLockRules.codeOk(code)) return "${RemoteLockRules.CODE_MIN}–${RemoteLockRules.CODE_MAX} अंक का कोड डालें"
        if (AppLockRules.weakPin(code)) return "बहुत आसान कोड (1111 / 1234) — दूसरा डालें"
        if (hasCode(c) && (old == null || !check(c, old))) return "पुराना कोड ग़लत है"
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        Prefs.edit(c) { putString(K_HASH, AppLockRules.seal(code, salt)) }
        strikes.clear()
        return null
    }

    /** चालू करने से पहले क्या बाकी है (खाली = सब तैयार) */
    fun missing(c: Context): List<String> = buildList {
        if (!hasCode(c)) add("रिमोट लॉक कोड रखें")
        if (!DKNotifListener.enabled(c)) add("Notification access (WhatsApp पढ़ने के लिए)")
        if (DKAccessibilityService.instance == null) add("DK की Accessibility")
    }

    /**
     * [DKNotifListener] से, हर नए notification पर (रक्षक से पहले).
     * @return true = यह DK LOCK / UNLOCK आदेश था (तब notification न पढ़ो, न याद रखो, न ऑटो-रिप्लाई)
     */
    fun onWhatsApp(c: Context, key: String, pkg: String, title: String, extras: Bundle, canReply: Boolean): Boolean {
        val app = c.applicationContext
        if (!RakshakRules.isWa(pkg) || !on(app) || !hasCode(app)) return false
        if (extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)) return false
        val msgs = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        val lastB = msgs?.lastOrNull() as? Bundle
        val text = lastB?.getCharSequence("text")?.toString() ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val cmd = RemoteLockRules.parse(text)
        if (cmd is RemoteLockRules.Cmd.None) return false
        // WhatsApp वही notification बार-बार ताज़ा करता है (हमारा जवाब जुड़ने पर भी) - एक मैसेज पर एक ही बार
        val at = lastB?.getLong("time", 0L) ?: 0L
        val fp = "$at|${text.hashCode()}"
        if (at > 0L && seen.put(key, fp) == fp) return true
        val who = title.trim().ifBlank { "?" }
        val now = System.currentTimeMillis()
        val st = strikes[who] ?: (0 to 0L)
        val code = when (cmd) { is RemoteLockRules.Cmd.Lock -> cmd.code; is RemoteLockRules.Cmd.Unlock -> cmd.code; else -> "" }
        val v = RemoteLockRules.verdict(cmd, check(app, code), lockNoCode(app), RemoteLockRules.blocked(st.second, now))
        when (v) {
            RemoteLockRules.Verdict.IGNORE -> DKLog.d("रिमोट लॉक: ${RemoteLockRules.mask(who)} अभी रोका हुआ - अनदेखा")
            RemoteLockRules.Verdict.WRONG -> {
                val n = RemoteLockRules.wrong(st.first, now)
                strikes[who] = n
                DKLog.d("रिमोट लॉक: ग़लत / बिना कोड (${RemoteLockRules.mask(who)})" + if (n.second > 0) " - 1 घंटा अनदेखा" else "")
            }
            RemoteLockRules.Verdict.RUN -> {
                strikes.remove(who)
                scope.launch {
                    val msg = try { if (cmd is RemoteLockRules.Cmd.Unlock) unlock(app) else lock(app) }
                        catch (e: Exception) { Quiet.note(e); RemoteLockRules.UNLOCK_FAIL_MSG }
                    DKLog.d("रिमोट लॉक: ${RemoteLockRules.mask(who)} - $msg")
                    if (canReply) try { DKNotifListener.reply(app, key, msg) } catch (e: Exception) { Quiet.note(e) }
                }
            }
        }
        return true
    }

    /** स्क्रीन लॉक: Accessibility (Android 9+) - नहीं तो Device Admin का lockNow */
    fun lock(c: Context): String {
        val svc = DKAccessibilityService.instance
        if (Build.VERSION.SDK_INT >= 28 && svc != null) {
            try { if (svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) return RemoteLockRules.LOCKED_MSG } catch (e: Exception) { Quiet.note(e) }
        }
        try {
            val d = c.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            if (d != null && d.isAdminActive(IronAdmin.cn(c))) { d.lockNow(); return RemoteLockRules.LOCKED_MSG }
        } catch (e: Exception) { Quiet.note(e) }
        return RemoteLockRules.LOCK_FAIL_MSG
    }

    /** फ़ोन अनलॉक: स्क्रीन जगाओ + (PIN हो तो) मालिक का सेव किया PIN डालो - रक्षक वाला वही रास्ता ([RakshakWa.open]) */
    suspend fun unlock(c: Context): String {
        val svc = DKAccessibilityService.instance ?: return RemoteLockRules.LOCK_FAIL_MSG.replace("लॉक", "अनलॉक")
        Guard.blocksUnlock()?.let { return "⚠️ DK: फ़ोन नहीं खुला - टच मोड चालू है।" }
        val km = c.getSystemService(KeyguardManager::class.java)
        if (km != null && km.isKeyguardSecure && km.isKeyguardLocked && !PhoneLockStore.hasSecret(c)) return RemoteLockRules.NO_PIN_MSG
        if (km != null && !km.isKeyguardLocked && (c.getSystemService(android.os.PowerManager::class.java)?.isInteractive == true))
            return RemoteLockRules.ALREADY_OPEN_MSG
        return if (RakshakWa.open(svc)) RemoteLockRules.UNLOCKED_MSG else RemoteLockRules.UNLOCK_FAIL_MSG
    }
}
