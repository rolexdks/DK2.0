package com.dk.assistant

/**
 * 7 दिसंबर 2026 (मालिक: "स्पीड सुधारनी है - पहले नापो"): हर काम (फ़ोन का काम / आवाज़ की कमांड) का चरण-वार समय.
 *  - आवाज़ मिली (आपका बोलना खत्म) → पहली कार्रवाई (perform)
 *  - AI कॉल (गिनती + कुल ms), waitSettle (स्क्रीन थमना), जाँच (verify / waitForeground), Gemini के turn
 * पिछले [KEEP] काम सेटिंग्स → "स्पीड रिपोर्ट" में. हर नाप [LatencyBoard.stage] में भी (median / p95).
 * Android import नहीं -> JVM test ([SpeedReportTest]).
 */
object SpeedReport {
    const val KEEP = 20
    /** इतने पुराने खुले काम से नहीं जुड़ते (कोई काम खत्म दर्ज न हो पाया तो अगला उससे न चिपके) */
    private const val JOIN_MS = 10 * 60_000L
    /** Gemini का tool वाला turn काम शुरू होने से पहले आता है - इतनी देर तक अगले काम में जोड़ो */
    private const val PENDING_MS = 10_000L
    /** काम खत्म होने के बाद Gemini का जवाब वाला turn - इतनी देर तक उसी काम में */
    private const val AFTER_MS = 30_000L

    class Run internal constructor(val label: String, val heardAt: Long, val startAt: Long) {
        @Volatile var firstActionAt = 0L; internal set
        var aiCalls = 0; internal set
        var aiMs = 0L; internal set
        var settles = 0; internal set
        var settleMs = 0L; internal set
        var verifies = 0; internal set
        var verifyMs = 0L; internal set
        var geminiTurns = 0; internal set
        var geminiMs = 0L; internal set
        var path = ""; internal set
        var endAt = 0L; internal set
        var ok = true; internal set
        internal var refs = 1
        val open get() = endAt == 0L
        val firstActionMs get() = if (firstActionAt >= heardAt && firstActionAt > 0) firstActionAt - heardAt else -1L
        val totalMs get() = if (endAt >= heardAt && endAt > 0) endAt - heardAt else -1L
    }

    private val lock = Any()
    private val done = ArrayDeque<Run>()
    @Volatile private var cur: Run? = null
    private var pendingMs = 0L
    private var pendingTurns = 0
    private var pendingAt = 0L

    /**
     * नया काम शुरू. [join] = पहले से खुला काम (जैसे Live का phone_task, जिसके अंदर AI एजेंट चला) उसी में गिनो.
     * [heardAt] = आपका बोलना खत्म (epoch ms); 0 / पुराना = अभी.
     */
    fun begin(label: String, heardAt: Long = 0L, join: Boolean = true, now: Long = System.currentTimeMillis()): Run = synchronized(lock) {
        if (join) cur?.takeIf { it.open && now - it.startAt < JOIN_MS }?.let { it.refs++; return it }
        val h = if (heardAt in (now - 60_000L)..now) heardAt else now
        val r = Run(label.replace('\n', ' ').take(60), h, now)
        if (pendingTurns > 0 && now - pendingAt < PENDING_MS) { r.geminiTurns += pendingTurns; r.geminiMs += pendingMs }
        pendingTurns = 0; pendingMs = 0L
        cur = r
        r
    }

    /** काम खत्म (हर [begin] का एक [end]); आख़िरी [end] पर सूची में */
    fun end(r: Run, ok: Boolean = true, now: Long = System.currentTimeMillis()) = synchronized(lock) {
        if (!ok) r.ok = false
        r.refs--
        if (r.refs > 0 || !r.open) return@synchronized
        r.endAt = now
        done.addLast(r); while (done.size > KEEP) done.removeFirst()
        if (cur === r) cur = null
        LatencyBoard.stage("काम: आवाज़ → काम पूरा", r.totalMs)
    }

    /** suspend वाला काम भी नाप लो (inline = अंदर suspend call चल सकती है) */
    inline fun <T> track(label: String, heardAt: Long = 0L, join: Boolean = true, block: () -> T): T {
        val r = begin(label, heardAt, join)
        var ok = false
        try { return block().also { ok = true } } finally { end(r, ok) }
    }

    private fun open(): Run? = cur?.takeIf { it.open }

    /** पहली कार्रवाई (perform) - सिर्फ़ पहली बार गिनती */
    fun action(now: Long = System.currentTimeMillis()) {
        val r = synchronized(lock) { open()?.takeIf { it.firstActionAt == 0L }?.also { it.firstActionAt = now } } ?: return
        LatencyBoard.stage("काम: आवाज़ → पहली कार्रवाई", r.firstActionMs)
    }

    fun path(p: String) = synchronized(lock) { open()?.let { if (it.path.isBlank()) it.path = p } }

    fun ai(ms: Long) {
        synchronized(lock) { open()?.let { it.aiCalls++; it.aiMs += ms.coerceAtLeast(0) } }
        LatencyBoard.stage("काम: AI कॉल", ms)
    }

    fun settle(ms: Long) {
        synchronized(lock) { open()?.let { it.settles++; it.settleMs += ms.coerceAtLeast(0) } }
        LatencyBoard.stage("काम: स्क्रीन थमना (waitSettle)", ms)
    }

    fun verify(ms: Long) {
        synchronized(lock) { open()?.let { it.verifies++; it.verifyMs += ms.coerceAtLeast(0) } }
        LatencyBoard.stage("काम: जाँच (verify)", ms)
    }

    /** Gemini Live का एक turn ([what] = कौन सा हिस्सा) */
    fun gemini(what: String, ms: Long, now: Long = System.currentTimeMillis()) {
        if (ms < 0 || ms > 120_000) return
        LatencyBoard.stage("Gemini turn: $what", ms)
        synchronized(lock) {
            val r = open() ?: done.lastOrNull()?.takeIf { now - it.endAt < AFTER_MS }
            if (r != null) { r.geminiTurns++; r.geminiMs += ms; return }
            if (now - pendingAt > PENDING_MS) { pendingTurns = 0; pendingMs = 0L }
            pendingTurns++; pendingMs += ms; pendingAt = now
        }
    }

    fun all(): List<Run> = synchronized(lock) { done.toList() }

    fun clear() = synchronized(lock) { done.clear(); cur = null; pendingTurns = 0; pendingMs = 0L }

    private fun f(ms: Long) = when {
        ms < 0 -> "?"
        ms < 1000 -> "$ms ms"
        else -> "%.1f s".format(ms / 1000.0)
    }

    fun line(r: Run): String {
        val head = "\"${r.label}\"" + (if (r.path.isNotBlank()) " • ${r.path}" else "") + (if (r.ok) "" else " • ✗ गड़बड़")
        return head + "\n  आवाज़→पहली कार्रवाई ${f(r.firstActionMs)} • कुल ${f(r.totalMs)}" +
            "\n  AI ${r.aiCalls}× ${f(r.aiMs)} • स्क्रीन थमना ${r.settles}× ${f(r.settleMs)} • जाँच ${r.verifies}× ${f(r.verifyMs)}" +
            " • Gemini ${r.geminiTurns} turn ${f(r.geminiMs)}"
    }

    fun text(): String {
        val a = all()
        if (a.isEmpty()) return "अभी कोई काम नहीं नापा - DK से कोई काम कराइए (जैसे \"YouTube पर गाना चलाओ\"), फिर \"ताज़ा करें\""
        val first = a.map { it.firstActionMs }.filter { it >= 0 }
        val total = a.map { it.totalMs }.filter { it >= 0 }
        val sum = "पिछले ${a.size} काम • आवाज़→पहली कार्रवाई median ${f(LatencyBoard.pct(first, 0.5))}" +
            " • कुल median ${f(LatencyBoard.pct(total, 0.5))} • AI कॉल कुल ${a.sumOf { it.aiCalls }}"
        return sum + "\n\n" + a.asReversed().joinToString("\n\n") { line(it) }
    }
}
