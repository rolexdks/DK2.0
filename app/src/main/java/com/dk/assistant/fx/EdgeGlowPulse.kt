package com.dk.assistant.fx

import android.content.Context
import android.os.SystemClock
import com.dk.assistant.Prefs

/**
 * 7 दिसंबर 2026: नया notification / आती कॉल / गड़बड़ = किनारों पर एक छोटी झलक ([EdgeGlowView] बनाता है).
 * कोई नई service नहीं - [com.dk.assistant.DKNotifListener] और [com.dk.assistant.CallManager] जो पहले से चलते हैं, वहीं से बुलाया जाता है.
 * झलक ख़त्म = चमक अपने-आप DK की पिछली हालत पर.
 */
object EdgeGlowPulse {
    @Volatile private var _kind: EdgeGlowRules.Pulse? = null
    @Volatile private var _at: Long = 0L
    @Volatile private var _callAt: Long = 0L

    val kind: EdgeGlowRules.Pulse? get() {
        val k = _kind
        if (k != null && SystemClock.uptimeMillis() - _at < k.ms) return k
        if (_callAt > 0) return EdgeGlowRules.Pulse.CALL
        return null
    }

    val at: Long get() {
        val k = _kind
        if (k != null && SystemClock.uptimeMillis() - _at < k.ms) return _at
        if (_callAt > 0) return _callAt
        return 0L
    }

    @Volatile var onFire: (() -> Unit)? = null

    fun notification(c: Context, call: Boolean = false) {
        val ok = try { EdgeGlowRules.notifAllowed(Prefs.edgeGlowNotif(c)) } catch (_: Exception) { false }
        if (ok) {
            if (call) com.dk.assistant.DKLog.d("EdgeGlow: Call started")
            fire(if (call) EdgeGlowRules.Pulse.CALL else EdgeGlowRules.Pulse.NOTIF)
        }
    }

    fun stop(callOnly: Boolean = true) {
        synchronized(this) {
            if (callOnly) {
                if (_callAt > 0) com.dk.assistant.DKLog.d("EdgeGlow: Stopped")
                _callAt = 0L
                if (_kind == EdgeGlowRules.Pulse.CALL) { _kind = null; _at = 0L }
            } else {
                if (_callAt > 0 || _kind == EdgeGlowRules.Pulse.CALL) com.dk.assistant.DKLog.d("EdgeGlow: Stopped")
                _kind = null; _at = 0L; _callAt = 0L
            }
        }
        try { onFire?.invoke() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    fun error() = fire(EdgeGlowRules.Pulse.ERROR)

    fun fire(k: EdgeGlowRules.Pulse, now: Long = SystemClock.uptimeMillis()) {
        synchronized(this) {
            if (k == EdgeGlowRules.Pulse.CALL) {
                _callAt = now
                _kind = k
                _at = now
            } else {
                val cur = _kind
                if (cur != null && now - _at >= cur.ms) { _kind = null; _at = 0L }
                val ek = kind
                val ea = at
                if (!EdgeGlowRules.pulseWins(ek, now - ea, k)) return
                _kind = k
                _at = now
            }
        }
        try { onFire?.invoke() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    fun level(now: Long): Float {
        val k = _kind
        if (k != null) {
            val lvl = EdgeGlowRules.pulseLevel(k, now - _at)
            if (lvl > 0f) return lvl
        }
        if (_callAt > 0) return EdgeGlowRules.pulseLevel(EdgeGlowRules.Pulse.CALL, now - _callAt)
        return 0f
    }

    fun active(now: Long): Boolean {
        val k = _kind
        if (k != null && now - _at < k.ms) return true
        return _callAt > 0
    }
}
