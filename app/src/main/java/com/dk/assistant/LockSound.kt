package com.dk.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer

/**
 * 29 नवंबर 2026 (मालिक): "फ़ोन लॉक होगा और अनलॉक होगा, तो एक साउंड आना चाहिए - लॉक और अनलॉक के लिए
 * अलग-अलग साउंड, ताकि वॉइस कमांड से फ़ोन लॉक / अनलॉक हो तो DK बोलने के साथ साउंड भी आए".
 *
 *  LOCK   = [R.raw.dk_lock]   छोटा "क्लिक" + नीचे जाता "ठक" (ताला बंद)
 *  UNLOCK = [R.raw.dk_unlock] ऊपर चढ़ती "टिंग-टिंग" (ताला खुला)
 * आवाज़ें DK की अपनी बनाई हैं (tools/sounds/lock_sounds.py).
 *
 * साउंड तभी जब सच में हुआ: लॉक = Android ने स्क्रीन लॉक की, अनलॉक = फ़ोन सच में खुला
 * ("पहले से खुला था" / "PIN नहीं डल पाया" = कोई साउंड नहीं - वरना झूठा भरोसा).
 * DK की आवाज़ वाली धारा (USAGE_ASSISTANT) पर बजता है - DK जितना सुनाई देता है, उतना ही यह.
 */
object LockSound {
    const val LOCK = "lock"
    const val UNLOCK = "unlock"
    /** [unlockNow] का "फ़ोन खुल गया" वाला जवाब (PhoneUnlocker / DKAccessibilityScreen) */
    const val UNLOCKED = "phone unlock ho gaya"
    /** एक साथ दो रास्तों से वही काम (Live + तुरंत वाला) = साउंड एक ही बार */
    const val GAP_MS = 1_500L

    @Volatile private var last = ""
    @Volatile private var lastAt = 0L

    /** लॉक कमांड का नतीजा: "ok" = लॉक हुआ */
    fun forLock(result: String?): String? = if (result == "ok") LOCK else null

    /** अनलॉक कमांड का नतीजा: सिर्फ़ सच में खुला तो */
    fun forUnlock(result: String?): String? = if (result == UNLOCKED) UNLOCK else null

    /** अभी-अभी वही साउंड बजा? (दोहराव नहीं) */
    fun repeat(kind: String, now: Long, lastKind: String, lastAtMs: Long): Boolean =
        kind == lastKind && now - lastAtMs < GAP_MS

    fun raw(kind: String): Int = if (kind == LOCK) R.raw.dk_lock else R.raw.dk_unlock

    fun play(c: Context, kind: String?) {
        if (kind == null) return
        val now = System.currentTimeMillis()
        if (repeat(kind, now, last, lastAt)) return
        last = kind; lastAt = now
        try {
            val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            val mp = MediaPlayer.create(c.applicationContext, raw(kind), attrs, 0) ?: return
            mp.setOnCompletionListener { it.release() }
            mp.setOnErrorListener { p, _, _ -> p.release(); true }
            mp.start()
        } catch (e: Exception) { DKLog.caught("LockSound.play", e) }
    }
}
