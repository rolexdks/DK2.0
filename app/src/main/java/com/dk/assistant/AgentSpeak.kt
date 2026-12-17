package com.dk.assistant

import android.content.Context
import kotlinx.coroutines.launch

/**
 * 17 दिसंबर 2026 (मालिक का MASTER PROMPT, Module 4): सब-एजेंट (Browser / Coder / Research / WhatsApp / Memory / Telegram / Call)
 * काम करते समय कैसे बोलें - Setting → Voice & Persona:
 *  - [STEPS] "हर कदम बोलो": हर कदम की छोटी लाइन आवाज़ में (4 s में एक से ज़्यादा नहीं).
 *  - [FINAL] "सिर्फ़ आख़िरी नतीजा (Bubble)": कदम सिर्फ़ bubble / स्क्रीन पर, आवाज़ में सिर्फ़ नतीजा = पहले जैसा (डिफ़ॉल्ट).
 */
object AgentSpeak {
    const val PREF = "agent_speak_mode"
    const val STEPS = "steps"
    const val FINAL = "final"
    const val GAP_MS = 4_000L

    fun mode(c: Context): String = if (Prefs.str(c, PREF, FINAL) == STEPS) STEPS else FINAL
    fun everyStep(c: Context) = mode(c) == STEPS
    fun set(c: Context, m: String) = Prefs.edit(c) { putString(PREF, if (m == STEPS) STEPS else FINAL) }

    /** कदम का बोलने लायक छोटा रूप (emoji / निशान हटाकर, 90 अक्षर) - खाली = न बोलो */
    fun spoken(step: String): String? {
        val t = step.replace(Regex("[\\p{So}\\p{Cn}\\uFE0F\\u200D]"), "").replace(Regex("[`*_#>|\\[\\]{}]"), " ")
            .replace(Regex("https?://\\S+"), "").replace(Regex("\\s+"), " ").trim()
        if (t.length < 3) return null
        return if (t.length <= 90) t else t.take(87).substringBeforeLast(' ') + "…"
    }

    @Volatile private var lastAt = 0L
    /** 4 s में एक बार से ज़्यादा नहीं (वरना DK लगातार बोलता रहे) */
    fun allow(now: Long): Boolean {
        if (now - lastAt < GAP_MS) return false
        lastAt = now
        return true
    }

    /** Live की हिदायत (सिर्फ़ जब मालिक ने खुद चुना हो) */
    fun liveNote(c: Context): String = try {
        if (Prefs.str(c, PREF, "").isEmpty()) "" else if (everyStep(c))
            "\nAGENT SPEAK MODE = EVERY STEP: while any sub-agent / tool task is running, say one very short line for each step you take (e.g. 'Chrome khol raha hoon', 'search kar raha hoon'), then the result.\n"
        else "\nAGENT SPEAK MODE = FINAL RESULT ONLY: do not narrate intermediate steps of tools / sub-agents aloud; steps show in the chat bubble. Speak only the final result in one or two short lines.\n"
    } catch (e: Exception) { Quiet.note(e); "" }

    // ---- हर एजेंट के कदम ([TaskStatus] - Browser / Coder / Research / WhatsApp / Telegram / Call सब यहीं से गुज़रते हैं)
    @Volatile private var app: Context? = null
    @Volatile private var lastSpoken = ""
    private val listener = TaskStatus.Listener { j, ended ->
        val c = app ?: return@Listener
        if (ended || j.steps == 0 || j.last.isBlank() || j.last == lastSpoken) return@Listener
        try {
            if (!everyStep(c) || DKState.live) return@Listener
            if (!allow(System.currentTimeMillis())) return@Listener
            val t = spoken(j.last) ?: return@Listener
            lastSpoken = j.last
            val svc = DKAccessibilityService.instance ?: return@Listener
            svc.scope.launch { try { svc.speaker.speak(t) } catch (e: Exception) { Quiet.note(e) } }
        } catch (e: Exception) { Quiet.note(e) }
    }

    fun install(c: Context) { app = c.applicationContext; TaskStatus.listen(listener) }
}
