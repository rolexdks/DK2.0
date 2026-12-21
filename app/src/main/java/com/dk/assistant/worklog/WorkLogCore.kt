package com.dk.assistant.worklog

import com.dk.assistant.HonestGuard
import com.dk.assistant.auto.AutoText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 21 दिसंबर 2026 (मालिक: "बड़े काम का अलग लॉग - DK वर्क लॉग"): कई कदम वाला काम (ऐप / ब्राउज़र खोलो → खोजो → लिखो →
 * कार्ट में डालो, या एक साथ 3-4 काम) = एक block: क्या काम, हर कदम + नतीजा, कौन-सा कदम फेल, क्यों रुका, DK ने क्या कहा,
 * और "सच-जाँच" (काम नहीं हुआ पर DK ने "हो गया" कहा). छोटे काम (ऐप खोलना, गाना) यहाँ नहीं - वे सामान्य लॉग में.
 * Android नहीं = JVM test. key / OTP / लंबे नंबर [AutoText.clean] से छिपे.
 */
object WorkLogCore {
    /** काम कहाँ से चला - हर धारा में एक समय पर एक काम */
    const val AGENT = "agent"      // AgentRunner (स्क्रीन पढ़कर कदम)
    const val QUEUE = "queue"      // कई काम की कतार (DK Live)
    const val PC = "pc"            // DK कंप्यूटर (ब्राउज़र / फ़ाइल)

    const val MAX_STEPS = 80
    const val MAX_KEEP = 40
    /** "काम नहीं हुआ" के बाद इतनी देर में DK "हो गया" बोले = झूठ पकड़ो */
    const val LIE_MS = 120_000L

    enum class Outcome(val hi: String) {
        RUNNING("अभी चल रहा है"), DONE("हुआ ✓"), NOT_DONE("नहीं हुआ ✗"), STOPPED("बीच में रोका गया"),
        UNVERIFIED("पक्का नहीं - स्क्रीन पर सबूत नहीं ⚠"), ASKED("आपसे पूछकर रुका ❓")
    }

    data class Step(val at: Long, val kind: String, val text: String, val ok: Boolean?)

    class Entry(val ch: String, val goal: String, val source: String, val startAt: Long) {
        val steps = ArrayList<Step>()
        var actions = 0
        var failedActions = 0
        var screen = false
        var outcome = Outcome.RUNNING
        var reason = ""
        var said = ""
        var endAt = 0L
        val lies = ArrayList<String>()
        var lastActionFailed = false
        /** DK ने खुद कहा "नहीं हुआ" */
        var failed = false
    }

    fun clean(s: String, max: Int = 200) = AutoText.clean(s).trim().let { if (it.length > max) it.take(max) + "…" else it }

    fun step(e: Entry, at: Long, kind: String, text: String, ok: Boolean? = null) {
        if (e.steps.size >= MAX_STEPS) e.steps.removeAt(1)
        e.steps.add(Step(at, clean(kind, 30), clean(text), ok))
    }

    /** एक असली कदम (tap / type / खोलना) और उसका नतीजा */
    fun action(e: Entry, at: Long, what: String, result: String) {
        val bad = HonestGuard.actionFailed(result)
        e.actions++; if (bad) e.failedActions++
        e.lastActionFailed = bad
        step(e, at, "कदम", "$what → ${result.take(140)}", !bad)
    }

    /**
     * काम ख़त्म: नतीजा तय करो. [failReason] = DK ने खुद "नहीं हुआ" कहा. [cancelled] = रोका गया.
     * आख़िरी कदम फेल + DK ने "हो गया" कहा = सबूत नहीं (और सच-जाँच में दर्ज).
     */
    fun close(e: Entry, at: Long, failReason: String?, cancelled: Boolean, asked: Boolean = false) {
        e.endAt = at
        when {
            e.outcome != Outcome.RUNNING -> Unit
            cancelled -> { e.outcome = Outcome.STOPPED; if (e.reason.isBlank()) e.reason = "काम रोका गया (आपने रोका / नया काम आया / समय पूरा)" }
            failReason != null -> { e.outcome = Outcome.NOT_DONE; e.reason = clean(failReason, 300) }
            asked -> e.outcome = Outcome.ASKED
            e.lastActionFailed && HonestGuard.claimsDone(e.said) -> {
                e.outcome = Outcome.UNVERIFIED
                e.reason = "आख़िरी कदम फेल हुआ था"
                e.lies.add("आख़िरी कदम फेल था पर DK ने कहा: \"${e.said.take(100)}\"")
            }
            else -> e.outcome = Outcome.DONE
        }
    }

    /** यह काम वर्क लॉग में रखना है? स्क्रीन-एजेंट का 1 कदम वाला सफल काम (ऐप खोलना) = छोटा, नहीं */
    fun keep(e: Entry): Boolean = when (e.ch) {
        AGENT -> e.screen && (e.actions >= 2 || e.lies.isNotEmpty() ||
            (e.outcome != Outcome.DONE && e.outcome != Outcome.RUNNING && (e.actions >= 1 || e.steps.size >= 2)))
        else -> true
    }

    val bad: Set<Outcome> = setOf(Outcome.NOT_DONE, Outcome.STOPPED, Outcome.UNVERIFIED)

    /** "काम नहीं हुआ" के बाद DK ने "हो गया" बोला? -> Gemini को सुधार का नोट (null = ठीक) */
    fun lieNote(reply: String, badGoal: String, badReason: String, badAt: Long, okAt: Long, now: Long): String? {
        if (badAt <= 0 || badAt < okAt || now - badAt > LIE_MS || !HonestGuard.claimsDone(reply)) return null
        return "SYSTEM NOTE (this is not the user speaking): the phone reported that the task \"${badGoal.take(120)}\" was NOT done" +
            (if (badReason.isNotBlank()) " (reason: ${badReason.take(160)})" else "") + ". If your last reply told the user it was done, " +
            "that was wrong - correct it now in one short honest line (e.g. \"माफ़ करना, वो काम पूरा नहीं हुआ - ${badReason.take(60)}\"). " +
            "If you already told the user it failed, say nothing. Never say a task is done unless the tool result says it is done."
    }

    private val tf = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val df = SimpleDateFormat("dd MMM HH:mm:ss", Locale.US)

    /** copy करके भेजने लायक block */
    fun format(e: Entry, n: Int, now: Long): String = buildString {
        val src = when (e.ch) { QUEUE -> "कई काम की कतार"; PC -> "DK कंप्यूटर"; else -> "फ़ोन पर स्क्रीन-एजेंट" }
        append("━━━ काम #$n • ${df.format(Date(e.startAt))} • $src${if (e.source.isNotBlank()) " • ${e.source}" else ""} ━━━\n")
        append("काम: \"${e.goal}\"\n")
        append("नतीजा: ${e.outcome.hi}")
        if (e.reason.isNotBlank()) append(" — कारण: ${e.reason}")
        append("\n")
        if (e.said.isNotBlank()) append("DK ने कहा: \"${e.said}\"\n")
        val end = if (e.endAt > 0) e.endAt else now
        append("समय: ${(end - e.startAt) / 1000}s • असली कदम: ${e.actions}${if (e.failedActions > 0) " (फेल ${e.failedActions})" else ""}\n")
        if (e.lies.isNotEmpty()) e.lies.forEach { append("⚠ सच-जाँच: $it\n") }
        if (e.steps.isNotEmpty()) {
            append("कदम:\n")
            e.steps.forEach { s ->
                val mark = when (s.ok) { true -> "✓"; false -> "✗"; null -> "•" }
                append("  ${tf.format(Date(s.at))} +${(s.at - e.startAt) / 1000}s $mark [${s.kind}] ${s.text}\n")
            }
        }
        if (e.outcome in bad) {
            val firstBad = e.steps.firstOrNull { it.ok == false }
            if (firstBad != null) append("पहला फेल कदम: [${firstBad.kind}] ${firstBad.text}\n")
        }
    }

    /** सामान्य लॉग में बड़े काम की कदम वाली लाइनें नहीं (वे वर्क लॉग में) */
    private val WORK_LINE = Regex("(कदम-लॉग • |PC-कदम |PC-जाँच: )")
    fun dropWork(log: String): String = log.lineSequence().filterNot { WORK_LINE.containsMatchIn(it) }.joinToString("\n")

    const val SEP = "\n\u2063\n"
    /** सहेजे block जोड़ो (सबसे नया आख़िर में), [MAX_KEEP] से ज़्यादा पुराने हटाओ */
    fun append(old: String, block: String): String =
        (old.split(SEP).filter { it.isNotBlank() } + block.trim()).takeLast(MAX_KEEP).joinToString(SEP)

    fun blocks(saved: String): List<String> = saved.split(SEP).filter { it.isNotBlank() }
}
