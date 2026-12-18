package com.dk.assistant

/**
 * 18 दिसंबर 2026 (मालिक: "यूज़र बोलना खत्म करे और तुरंत जवाब शुरू हो, पर साँस लेने पर न कटे; सेटिंग में
 * कितनी देर रुकना है, वह और अच्छे से"): Live में "बात खत्म" से पहले का अतिरिक्त धैर्य अब मालिक तय करता है
 * (पहले हमेशा [LiveListen.PATIENCE_MS] = 350 ms).
 *
 * नियम:
 *  - साफ़ पूरा वाक्य (caption) = आधा-से-थोड़ा-ज़्यादा धैर्य ([COMPLETE_PCT]%) -> जवाब जल्दी शुरू.
 *  - अधूरा / "और, तो, कि…" / साँस वाला ठहराव = पूरा धैर्य (वहाँ [TurnEnd] पहले से लंबा रुकता है) -> बीच में नहीं कटता.
 *
 * Android import नहीं -> JVM test. Prefs वाला हिस्सा [load] / [save] में.
 */
object LiveEndTune {
    const val KEY = "live_end_patience_ms"
    const val MIN_MS = 100
    const val MAX_MS = 800
    const val STEP_MS = 50
    /** default = पुराना व्यवहार ([LiveListen.PATIENCE_MS]) - कोई बदलाव तब तक नहीं जब तक मालिक न बदले */
    const val DEFAULT_MS = LiveListen.PATIENCE_MS
    const val COMPLETE_PCT = 60

    @Volatile var patienceMs: Int = DEFAULT_MS

    /** pure: स्लाइडर / सेव का मान सही दायरे में, [STEP_MS] पर */
    fun clamp(ms: Int): Int = ((ms.coerceIn(MIN_MS, MAX_MS) + STEP_MS / 2) / STEP_MS * STEP_MS).coerceIn(MIN_MS, MAX_MS)

    /** pure: साफ़ पूरा वाक्य हो तो कितना धैर्य */
    fun forComplete(base: Int): Int = clamp(base) * COMPLETE_PCT / 100

    /** pure: आम चुप्पी (अधूरा / पता नहीं) पर कितना धैर्य */
    fun forGeneral(base: Int): Int = clamp(base)

    /** pure: पुराने 350 ms के ऊपर/नीचे कितना (आम चुप्पी) - [GeminiLiveMic] में पुराने जोड़ के बाद लगता है */
    fun generalDelta(base: Int = patienceMs): Int = forGeneral(base) - LiveListen.PATIENCE_MS

    /** pure: साफ़ पूरा वाक्य वाले जल्दी-खत्म पर पुराने 350 ms से कितना कम/ज़्यादा */
    fun completeDelta(base: Int = patienceMs): Int = forComplete(base) - LiveListen.PATIENCE_MS

    /** pure: स्लाइडर पर दिखाने वाली लाइन */
    fun label(ms: Int): String {
        val m = clamp(ms)
        val feel = when {
            m <= 200 -> "बहुत तेज़ (रुक-रुक कर बोलें तो कट सकता है)"
            m <= 300 -> "तेज़"
            m <= 450 -> "संतुलित (सुझाया गया)"
            m <= 600 -> "धैर्य वाला (साँस लेने पर नहीं कटेगा)"
            else -> "बहुत धैर्य (जवाब थोड़ा देर से)"
        }
        return "$m ms • $feel • पूरा वाक्य = ${forComplete(m)} ms"
    }

    fun load(c: android.content.Context) { patienceMs = clamp(Prefs.str(c, KEY, DEFAULT_MS.toString()).toIntOrNull() ?: DEFAULT_MS) }

    fun save(c: android.content.Context, ms: Int) { val v = clamp(ms); patienceMs = v; Prefs.edit(c) { putString(KEY, v.toString()) } }
}
