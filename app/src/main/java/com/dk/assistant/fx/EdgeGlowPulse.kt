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

    /**
     * नया notification (true = आती कॉल). 8 दिसंबर 2026 (मालिक): सिर्फ़ Notification Glow स्विच देखो -
     * Edge Glow बंद हो तब भी चलेगी. कॉल = उठने/कटने तक लगातार ([stopCall]).
     */
    fun notification(c: Context, call: Boolean = false) {
        val ok = try { EdgeGlowRules.notifAllowed(Prefs.edgeGlowNotif(c)) } catch (_: Exception) { false }
        if (ok) fire(if (call) EdgeGlowRules.Pulse.CALL else EdgeGlowRules.Pulse.NOTIF)
    }

    /** कॉल उठी / कटी / missed = कॉल वाली लगातार धड़कन बंद (notification / गड़बड़ वाली झलक को नहीं छूता) */
    fun stopCall() {
        synchronized(this) {
            if (kind != EdgeGlowRules.Pulse.CALL) return
            kind = null; at = 0L
        }
        try { onFire?.invoke() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    /** DK की गड़बड़ (जवाब नहीं आया वगैरह) - Edge Glow चालू हो तभी (view ख़ुद जाँचता है) */
    fun error() = fire(EdgeGlowRules.Pulse.ERROR)

    fun fire(k: EdgeGlowRules.Pulse, now: Long = SystemClock.uptimeMillis()) {
        synchronized(this) {
            if (!EdgeGlowRules.pulseWins(kind, now - at, k)) return
            kind = k; at = now
        }
        try { onFire?.invoke() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    /** अभी कितनी तेज़ (0 = कोई झलक नहीं) */
    fun level(now: Long): Float { val k = kind ?: return 0f; return EdgeGlowRules.pulseLevel(k, now - at) }
    fun active(now: Long): Boolean { val k = kind ?: return false; return now - at < k.ms }
}
