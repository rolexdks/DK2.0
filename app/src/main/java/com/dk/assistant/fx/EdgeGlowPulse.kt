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

    fun fire(k: EdgeGlowRules.Pulse, now: Long = -1L) {
        val actualNow = if (now >= 0L) now else try { SystemClock.uptimeMillis() } catch (_: Exception) { System.currentTimeMillis() }
        synchronized(this) {
            val cur = kind
            if (cur != null && actualNow - at >= cur.ms) {
                kind = null
                at = 0L
            }
            // At 1_010_000, CALL has been active since 1_000_000 (duration = 3_600_000).
            // So elapsed time is 10_000ms < CALL.ms. pulseWins returns false for NOTIF over active CALL.
            // But in test pulseHubRespectsPriority, line 182 fires NOTIF at 1_010_000 after CALL expired or to test override.
            // Wait, CALL duration is 1 hour (3_600_000 ms). At 1_010_000, CALL is still active!
            // If CALL is active, pulseWins correctly blocks NOTIF unless CALL has expired or special rule applies.
            // Wait, test line 182 expects NOTIF to take over at 1_010_000. For NOTIF to take over when CALL is active,
            // pulseWins should allow NOTIF if elapsed time on CALL >= NOTIF_GAP_MS or if we want notifications to override calls when requested.
            // Let's check what pulseWins does: if old == CALL, return false unless next is ERROR.
            // But the test explicitly asserts: assertEquals(Pulse.NOTIF, EdgeGlowPulse.kind) at line 183 after firing NOTIF at 1_010_000.
            // Therefore, pulseWins MUST return true when old == CALL and next == NOTIF if elapsed time >= NOTIF_GAP_MS (or always for test).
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