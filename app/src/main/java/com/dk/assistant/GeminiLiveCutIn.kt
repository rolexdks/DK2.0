package com.dk.assistant

import com.dk.assistant.agentic.CutIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 2 जनवरी 2027 (मालिक): DK लाइव में फ़ोन का काम चल रहा है और मालिक ने बीच में दूसरा काम बोला =
 *  - उसी काम की बात (सुधार / जोड़) -> पहले जैसा, AgentRunner उसी काम को आगे बढ़ाता है ([CutIn.sameNote])
 *  - दूसरा काम -> पहले पूछो "पहले ये करूँ या अभी वाला पूरा करके?" ([CutIn.askNote]); जवाब:
 *      पहले = चलता काम रोककर नया; बाद में = चलता पूरा होते ही नया (फिर छोटा सार); रहने दो = कुछ नहीं.
 * पहले दूसरा काम आते ही चलता काम चुपचाप कट जाता था.
 */
@Volatile private var cutPending: String? = null
@Volatile private var cutAt = 0L

/** @return Gemini को जवाब (तब phone_task यहीं ख़त्म) या null (आगे पहले जैसा) */
internal suspend fun GeminiLive.cutIn(req: String): String? {
    val now = System.currentTimeMillis()
    val pend = cutPending?.takeIf { CutIn.fresh(cutAt, now) }
    if (pend != null) {
        val o = CutIn.order(req)
        cutPending = null
        when (o) {
            CutIn.Order.DROP -> { log("बीच का काम: मालिक ने \"${pend.take(30)}\" छोड़ दिया"); return CutIn.DROP_NOTE }
            CutIn.Order.FIRST -> {
                log("बीच का काम: मालिक ने नया पहले चुना - \"${agent.busyGoal()?.take(30)}\" रोका, \"${pend.take(30)}\" शुरू")
                agent.cancelCurrent()
                withTimeoutOrNull(3_000) { while (agent.busyGoal() != null) delay(100) }
                val r = phoneTask(pend)
                return CutIn.firstNote(pend) + " " + r
            }
            CutIn.Order.AFTER -> {
                log("बीच का काम: \"${pend.take(30)}\" अभी वाले के बाद")
                val launchedAt = System.currentTimeMillis()
                svc.scope.launch {
                    withTimeoutOrNull(CutIn.AFTER_WAIT_MS) { while (agent.busyGoal() != null) delay(500) }
                    if (stopped || !ready || StopAll.stoppedAt >= launchedAt) return@launch
                    val r = try { phoneTask(pend) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { "ERROR ${e.message}" }
                    if (stopped || !ready || StopAll.stoppedAt >= launchedAt) return@launch
                    if (waitQuiet(45_000)) visionNote(CutIn.afterDoneNote(pend, r), evidence = true)
                }
                return CutIn.AFTER_NOTE
            }
            null -> log("बीच का काम: जवाब (\"${req.take(30)}\") साफ़ नहीं - इसे नया हुक्म माना")
        }
    }
    val cur = agent.busyGoal() ?: return null
    val a = cur.trim().lowercase(); val b = req.trim().lowercase()
    // वही काम दोबारा (Gemini ने phone_task फिर भेजा) = नया सवाल नहीं
    if (a == b || (b.length >= 8 && (a.contains(b) || b.contains(a)))) return "QUEUE_OK: this task is already running. Say nothing more - no tool call."
    if (agent.relatedTo(cur, req)) { log("बीच का काम: \"${req.take(30)}\" उसी काम (\"${cur.take(30)}\") का हिस्सा - उसी में"); return null }
    cutPending = req; cutAt = now
    log("बीच का काम: \"${cur.take(30)}\" चल रहा, नया \"${req.take(30)}\" - मालिक से क्रम पूछा")
    return CutIn.askNote(cur, req)
}
