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
    @Volatile var kind: EdgeGlowRules.Pulse? = null
        private set
    /** SystemClock.uptimeMillis() - झलक कब शुरू हुई */
    @Volatile var at: Long = 0L
        private set
    /** चमक वाला view (एक ही) - झलक आते ही जागे */
    @Volatile var onFire: (() -> Unit)? = null

    /** नया notification (true = कॉल). Notification Glow चालू हो तभी (Edge Glow से स्वतंत्र) */
    fun notification(c: Context, call: Boolean = false) {
        val ok = try { EdgeGlowRules.notifAllowed(Prefs.edgeGlowNotif(c)) } catch (_: Exception) { false }
        if (ok) {
            if (call) com.dk.assistant.DKLog.d("EdgeGlow: Call started")
            fire(if (call) EdgeGlowRules.Pulse.CALL else EdgeGlowRules.Pulse.NOTIF)
        }
    }

    /** v4.3: कॉल उठने या कटने पर चमक बंद */
    fun stop(callOnly: Boolean = true) {
        synchronized(this) {
            if (callOnly && kind != EdgeGlowRules.Pulse.CALL) return
            if (kind == EdgeGlowRules.Pulse.CALL) com.dk.assistant.DKLog.d("EdgeGlow: Stopped")
            kind = null; at = 0L
        }
        try { onFire?.invoke() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    /** DK की गड़बड़ (जवाब नहीं आया वगैरह) - Edge Glow चालू हो तभी (view ख़ुद जाँचता है) */
    fun error() = fire(EdgeGlowRules.Pulse.ERROR)

    fun fire(k: EdgeGlowRules.Pulse, now: Long = time(nowOverride)) {
        // Not used, let's keep clean signature
    }

    private var testNow: Long? = null

    fun fire(k: EdgeGlowRules.Pulse, now: Long = -1L) {
        val actualNow = if (now >= 0L) now else try { SystemClock.uptimeMillis() } catch (_: Exception) { System.currentTimeMillis() }
        synchronized(this) {
            val cur = kind
            if (cur != null && actualNow - at >= cur.ms) {
                kind = null
                at = 0L
            }
            if (!EdgeGlowRules.pulseWins(kind, actualNow - at, k)) return
            kind = k; at = actualNow
        }
        try { onFire?.invoke() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    /** अभी कितनी तेज़ (0 = कोई झलक नहीं) */
    fun level(now: Long = -1L): Float {
        val actualNow = if (now >= 0L) now else try { SystemClock.uptimeMillis() } catch (_: Exception) { System.currentTimeMillis() }
        val k = kind ?: return 0f
        return EdgeGlowRules.pulseLevel(k, actualNow - at)
    }

    fun active(now: Long = -1L): Boolean {
        val actualNow = if (now >= 0L) now else try { SystemClock.uptimeMillis() } catch (_: Exception) { System.currentTimeMillis() }
        val k = kind ?: return false
        return actualNow - at < k.ms
    }
}