package com.dk.assistant.agentic

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * 2 जनवरी 2027 (मालिक, वीडियो): मिशन चलाने वाला - योजना -> हर कदम (अब तक के सामान के साथ) -> दो बार जाँच ->
 * नहीं हुआ तो दूसरे तरीके से (कुल [Mission.MAX_TRIES]) -> अगला कदम -> आख़िर में नतीजे.
 * असली फ़ोन वाले काम lambdas में आते हैं ([com.dk.assistant.AgentRunner] से) - test में नकली. Android import नहीं.
 */
class MissionRun(
    /** AI योजनाकार (system, prompt) -> JSON; null = नहीं चला */
    private val ai: suspend (String, String) -> String?,
    /** एक स्क्रीन-कदम: (कदम, एजेंट का नोट) -> (एजेंट ने सफल बताया?, उसकी आख़िरी बात) */
    private val runStep: suspend (Mission.Step, String) -> Pair<Boolean, String>,
    /** DK खुद वेबसाइट लिखे (Forge) -> (बनी?, फ़ाइल का पता / वजह) */
    private val forge: suspend (Mission.Step, Mission.Carry) -> Pair<Boolean, String>,
    /** अभी की स्क्रीन: (ऐप, text) */
    private val screen: suspend () -> Pair<String, String>,
    /** चिप-पट्टी + अभी की लाइन बदली */
    private val progress: (chips: String, line: String) -> Unit = { _, _ -> },
    private val log: (String) -> Unit = {},
    private val stopped: () -> Boolean = { false },
    private val gapMs: Long = Mission.VERIFY_GAP_MS,
) {
    data class Outcome(val title: String, val steps: List<Mission.Step>, val results: List<Mission.Result>, val carry: Mission.Carry, val stopped: Boolean)

    var title = ""
        private set

    /** योजना (AI, नहीं तो फ़ोन का बँटवारा) */
    suspend fun plan(raw: String): List<Mission.Step> {
        val txt = try { ai(Mission.PLAN_SYSTEM, Mission.planPrompt(raw)) } catch (e: CancellationException) { throw e } catch (e: Exception) { log("मिशन योजना AI: ${e.message}"); null }
        val p = Mission.parsePlan(txt)
        title = try { txt?.let { Regex("\"title\"\\s*:\\s*\"([^\"]{1,80})\"").find(it)?.groupValues?.get(1) }.orEmpty() } catch (_: Exception) { "" }
        log("मिशन योजना: ${if (p != null) "AI ${p.size} कदम" else "फ़ोन का बँटवारा"}")
        return p ?: Mission.localPlan(raw)
    }

    /** काम के बाद दो बार जाँच (दूसरी बार थोड़ा रुककर, नई स्क्रीन पर) */
    suspend fun verify(s: Mission.Step, said: String, agentOk: Boolean): Mission.Check {
        suspend fun once(): Mission.Check {
            val (pkg, text) = try { screen() } catch (e: CancellationException) { throw e } catch (e: Exception) { "" to "" }
            if (text.isBlank()) return Mission.Check(Mission.Verdict.UNKNOWN)
            val r = try { ai(Mission.VERIFY_SYSTEM, Mission.verifyPrompt(s, said, pkg, text)) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            return Mission.parseVerdict(r)
        }
        val a = once()
        // पहली ही जाँच में साफ़ "नहीं हुआ" = दोबारा पूछने की ज़रूरत नहीं
        if (a.verdict == Mission.Verdict.FAIL) return a
        delay(gapMs)
        val b = once()
        return Mission.merge(a, b, agentOk).also { log("मिशन जाँच ${s.n}: ${a.verdict} + ${b.verdict} -> ${it.verdict} ${it.proof}") }
    }

    suspend fun run(raw: String, steps: List<Mission.Step>): Outcome {
        val carry = Mission.Carry()
        val results = ArrayList<Mission.Result>()
        var halted = false
        for ((i, s) in steps.withIndex()) {
            if (stopped()) { halted = true; break }
            // पिछला कदम नहीं हुआ और यह उसी पर टिका है (उसका logo / link चाहिए) = आगे चलाना गलत
            val prev = results.lastOrNull()
            if (prev != null && !prev.ok && Mission.needsPrev(s, prev.step)) {
                log("मिशन: कदम ${s.n} पिछले (${prev.step.n}) पर टिका है, वह नहीं हुआ - रुक रहा हूँ")
                break
            }
            progress(Mission.chips(steps, results, i), "${s.n}/${steps.size} • ${s.chip}: ${s.goal.take(80)}")
            var attempt = 0
            var why = ""
            var last: Mission.Result? = null
            while (attempt < Mission.MAX_TRIES && !stopped()) {
                attempt++
                val (agentOk, said) = try {
                    if (s.kind == Mission.Kind.FORGE) forge(s, carry) else runStep(s, Mission.stepNote(raw, steps, i, carry, attempt, why))
                } catch (e: CancellationException) { throw e } catch (e: Exception) { false to "गड़बड़: ${e.message}" }
                if (stopped()) { halted = true; break }
                val c = if (s.kind == Mission.Kind.FORGE) Mission.Check(if (agentOk) Mission.Verdict.OK else Mission.Verdict.FAIL, said.take(140))
                    else verify(s, said, agentOk)
                val ok = Mission.passed(c, agentOk)
                val (_, scr) = try { screen() } catch (e: CancellationException) { throw e } catch (e: Exception) { "" to "" }
                if (ok) Mission.absorb(carry, s, said, scr)
                last = Mission.Result(s, ok, said.trim(), c.proof, attempt, checked = c.verdict == Mission.Verdict.OK)
                log("मिशन कदम ${s.n} कोशिश $attempt: ${if (ok) "हुआ" else "नहीं हुआ"} (${c.verdict}) ${c.proof}")
                if (ok) break
                why = c.proof.ifBlank { said.take(120) }
                // FORGE दोबारा = वही लंबा काम; एक बार और काफ़ी
                if (s.kind == Mission.Kind.FORGE && attempt >= 2) break
            }
            if (halted && last == null) break
            last?.let { results += it }
            progress(Mission.chips(steps, results, -1), "${s.n}/${steps.size} • ${s.chip}: ${if (last?.ok == true) "हो गया" else "नहीं हुआ"}")
            if (halted) break
        }
        return Outcome(title, steps, results, carry, halted)
    }
}
