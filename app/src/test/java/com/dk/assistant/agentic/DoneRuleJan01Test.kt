package com.dk.assistant.agentic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1 जनवरी 2027 (मालिक: "जो झूठा हो रहा है, उसे सही करो"): खाली / टूटा जवाब = "हो गया" नहीं; एजेंटिक काम 2 मिनट पर नहीं कटता */
class DoneRuleJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    @Test fun emptyReplyIsNotDoneInAgentic() {
        assertFalse(DoneRule.done(hasDoneKey = false, doneVal = false, hasActions = false, agentic = true, chat = false))
        assertTrue(DoneRule.idle(hasDoneKey = false, hasActions = false, agentic = true, chat = false))
        // मॉडल ने साफ़ "done": true लिखा = वही (सबूत वाली जाँच आगे पहले जैसी)
        assertTrue(DoneRule.done(true, true, false, true, false))
        assertFalse(DoneRule.idle(true, false, true, false))
        // बाकी मोड पहले जैसे
        assertTrue(DoneRule.done(false, false, false, agentic = false, chat = false))
        assertTrue(DoneRule.done(false, false, false, agentic = true, chat = true))
        assertFalse(DoneRule.done(false, false, true, agentic = false, chat = false))
        assertFalse(DoneRule.STOP.contains("हो गया।"))
    }

    @Test fun runnerUsesDoneRule() {
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("DoneRule.done(resp.has(\"done\")"))
        assertFalse(r.contains("resp.optBoolean(\"done\", !hasActions)"))
        assertTrue(r.contains("DoneRule.MAX_IDLE) { sayFailed(com.dk.assistant.agentic.DoneRule.STOP); return }"))
    }

    @Test fun agenticWorkNotCutAtTwoMinutes() {
        assertEquals(30 * 60_000L, WorkFlow.lateWaitMs(true, 120_000L))
        assertEquals(120_000L, WorkFlow.lateWaitMs(false, 120_000L))
        val q = src("GeminiLiveQueue.kt")
        assertTrue(q.contains("WorkFlow.lateWaitMs(agentic, SiteWork.waitMs(req))"))
        assertTrue(q.contains("WorkFlow.lateWaitMs(agentic, TaskQueue.queueWaitMs(req))"))
    }
}
