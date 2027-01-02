package com.dk.assistant.agentic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 2 जनवरी 2027 (मालिक): काम बोला = एजेंटिक मोड अपने-आप ऑन, काम खत्म / नॉर्मल बातचीत = बंद, फिर काम = फिर ऑन */
class AgenticAutoSwitchJan02Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    @Test fun taskTurnsOnWhenOff() {
        assertTrue(AgenticMode.autoOnDecide(auto = true, switchOn = false, isTask = true))
        assertFalse(AgenticMode.autoOnDecide(auto = true, switchOn = false, isTask = false))   // बातचीत
        assertFalse(AgenticMode.autoOnDecide(auto = true, switchOn = true, isTask = true))     // पहले से ऑन
        assertFalse(AgenticMode.autoOnDecide(auto = false, switchOn = false, isTask = true))   // अपने-आप बंद किया
    }

    @Test fun offOnlyIfDkTurnedItOn() {
        assertTrue(AgenticMode.autoOffDecide(held = true, switchOn = true, taskRunning = false))
        assertFalse(AgenticMode.autoOffDecide(held = false, switchOn = true, taskRunning = false))   // मालिक ने खुद ऑन किया
        assertFalse(AgenticMode.autoOffDecide(held = true, switchOn = true, taskRunning = true))    // काम अभी चल रहा
    }

    @Test fun wiring() {
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("autoAgentic(command, speak, prev != null)"))
        assertTrue(r.contains("com.dk.assistant.agentic.AgenticMode.autoOff(svc)"))
        assertTrue(src("GeminiLiveQueue.kt").contains("AgenticMode.autoOn(svc, true)"))
        assertTrue(src("agentic/AgenticMode.kt").contains("putBoolean(PREF_AUTO_HELD, false)"))
    }
}
