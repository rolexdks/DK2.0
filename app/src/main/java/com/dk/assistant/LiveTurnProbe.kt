package com.dk.assistant

/**
 * 18 दिसंबर 2026 (मालिक: "वहाँ पे टेस्ट करने का भी ऑप्शन हो - यूज़र बोले और रुकने के बाद कितनी देर में जवाब आ रहा है,
 * लाइव टेस्ट"): Live की आख़िरी बात का समय - आप चुप हुए -> फ़ोन ने "बात खत्म" पहचाना -> Gemini का पहला टुकड़ा -> बजना.
 * Settings का कार्ड हर 300 ms [text] पढ़ता है. Android import नहीं -> JVM test.
 */
object LiveTurnProbe {
    @Volatile var speechEndAt = 0L
    @Volatile var endpointAt = 0L
    @Volatile var firstChunkAt = 0L
    @Volatile var firstPlayAt = 0L
    @Volatile var filler = ""
    @Volatile var turns = 0
    private val recent = ArrayDeque<Long>()

    fun ended(speechEnd: Long, endpoint: Long) {
        speechEndAt = speechEnd; endpointAt = endpoint; firstChunkAt = 0; firstPlayAt = 0; filler = ""
    }

    fun played(chunkAt: Long, playAt: Long) {
        if (speechEndAt == 0L || firstPlayAt != 0L) return
        firstChunkAt = chunkAt; firstPlayAt = playAt; turns++
        val total = playAt - speechEndAt
        if (total in 0..60_000) synchronized(recent) { recent.addLast(total); while (recent.size > 10) recent.removeFirst() }
    }

    fun said(line: String) { filler = line }

    /** pure: पिछली 10 बातों का औसत (ms), कुछ नहीं = -1 */
    fun average(): Long = synchronized(recent) { if (recent.isEmpty()) -1 else recent.sum() / recent.size }

    fun clear() { speechEndAt = 0; endpointAt = 0; firstChunkAt = 0; firstPlayAt = 0; filler = ""; turns = 0; synchronized(recent) { recent.clear() } }

    /** pure: दिखाने वाली लाइनें */
    fun text(now: Long): String = text(now, speechEndAt, endpointAt, firstChunkAt, firstPlayAt, filler, average())

    fun text(now: Long, se: Long, ep: Long, fc: Long, fp: Long, fill: String, avg: Long): String {
        if (se == 0L) return "अभी कोई बात नहीं मापी — DK Live चालू करके कुछ बोलिए, फिर रुकिए"
        val b = StringBuilder()
        b.append("आप चुप हुए → फ़ोन ने बात खत्म पहचानी: ").append(if (ep > 0) "${ep - se} ms" else "…").append('\n')
        val from = if (ep > 0) ep else se
        b.append("→ Gemini की पहली आवाज़ आई: ").append(if (fc > 0) "${fc - from} ms" else "इंतज़ार… (${now - from} ms)").append('\n')
        b.append("→ स्पीकर में बजी: ").append(if (fp > 0 && fc > 0) "${fp - fc} ms" else "…").append('\n')
        b.append("कुल (चुप होने से जवाब तक): ").append(if (fp > 0) "${fp - se} ms" else "${now - se} ms (अभी चल रहा)")
        if (fill.isNotBlank()) b.append("\nदेर हुई तो DK ने पहले कहा: \"").append(fill).append('"')
        if (avg >= 0) b.append("\nपिछली बातों का औसत: ").append(avg).append(" ms")
        return b.toString()
    }
}
