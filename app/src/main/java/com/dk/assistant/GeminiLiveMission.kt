package com.dk.assistant

import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 2 जनवरी 2027 (मालिक, वीडियो): DK लाइव से आया मिशन (जुड़े हुए कई कदम). AgentRunner पूरा मिशन चलाता है (योजना, हर कदम, दो बार जाँच,
 * रिपोर्ट चैट में); यहाँ सिर्फ़: Gemini को तुरंत "शुरू हुआ" (tool लंबा न अटके), हर असली कदम DK लाइव की आवाज़ में ([liveSteps]),
 * और आख़िर में छोटा सार SYSTEM NOTE से. DK लाइव बीच में बंद हो गया = फ़ोन की अपनी आवाज़ में सार.
 */
internal fun GeminiLive.missionTask(req: String): String {
    val before = DKState.lastReply
    val launchedAt = System.currentTimeMillis()
    com.dk.assistant.agentic.AgenticMode.autoOn(svc, true)
    com.dk.assistant.agentic.Mission.lastSpoken = ""
    val job = agent.run(req, speak = false)
    liveSteps(job)
    svc.scope.launch {
        val done = withTimeoutOrNull(com.dk.assistant.agentic.Mission.WAIT_MS) { job.join() } != null
        if (!done) job.cancel()
        val full = DKState.lastReply.takeIf { it != before && it.isNotBlank() }.orEmpty()
        val spoken = com.dk.assistant.agentic.Mission.lastSpoken.ifBlank { if (!done) "मिशन तय समय में पूरा नहीं हुआ, इसलिए रोक दिया।" else full.take(300) }
        if (StopAll.stoppedAt >= launchedAt || spoken.isBlank()) return@launch
        if (stopped || !ready) { try { svc.speaker.speak(spoken) } catch (e: Exception) { Quiet.note(e) }; return@launch }
        if (!(waitQuiet(45_000) || waitQuiet(45_000))) { log("मिशन: Gemini चुप नहीं हुआ - सार चैट / task_status में"); return@launch }
        if (stopped || !ready) return@launch
        visionNote(com.dk.assistant.agentic.Mission.liveReport(spoken, full), evidence = true)
        log("मिशन ख़त्म - DK लाइव को सार भेजा")
    }
    return com.dk.assistant.agentic.Mission.LIVE_STARTED
}
