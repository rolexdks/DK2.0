package com.dk.assistant

/**
 * 15 दिसंबर 2026 (मालिक: "मौजूदा Thinking box और Action card में काम-सूची दिखाओ, हर काम के आगे ⏳ / ✅ / ❌"): DK ऐप
 * खुला हो (पॉपअप तब नहीं दिखता) तो चैट के \"सोच रहा हूँ…\" वाले डिब्बे में यही सूची. सूची ख़त्म होने के बाद [KEEP_MS] तक
 * आख़िरी हालत दिखती है.
 */
object TaskChainUi {
    const val KEEP_MS = 60_000L
    @Volatile private var ended: List<String> = emptyList()
    @Volatile private var endedAt = 0L

    /** सूची ख़त्म - आख़िरी हालत कुछ देर स्क्रीन पर रहे */
    fun finish(q: TaskRunQueue) { ended = lines(q); endedAt = System.currentTimeMillis() }

    fun lines(q: TaskRunQueue): List<String> {
        val res = q.results.toList()
        val oks = res.map { it.ok }
        val done = q.stopped || !q.running
        // 1 जनवरी 2027 (चरण 2): हर काम के आगे हालत - बाकी / चालू / पूरा / विफल / उपयोगकर्ता का इंतज़ार
        return com.dk.assistant.agentic.TaskBoard.withStatus(TaskChain.listLines(q.texts(), oks, done, q.attempt), oks, done, q.asking).mapIndexed { i, l ->
            res.getOrNull(i)?.takeIf { !it.ok && it.why.isNotBlank() }?.let { "$l - ${it.why}" } ?: l
        }
    }

    /** अभी दिखाने वाली सूची (कुछ नहीं = खाली) */
    fun now(): List<String> {
        try {
            val s = DKAccessibilityService.instance
            val q = if (s != null && (DKState.live || QueueSave.live)) s.gemLive.taskQueue else null
            if (q != null && q.running) return lines(q)
        } catch (e: Exception) { Quiet.note(e) }
        return if (System.currentTimeMillis() - endedAt < KEEP_MS) ended else emptyList()
    }
}
