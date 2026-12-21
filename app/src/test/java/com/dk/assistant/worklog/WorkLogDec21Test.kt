package com.dk.assistant.worklog

import com.dk.assistant.worklog.WorkLogCore.Entry
import com.dk.assistant.worklog.WorkLogCore.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 21 दिसंबर 2026 (मालिक: "DK वर्क लॉग" - बड़े काम का अलग लॉग + काम नहीं हुआ तो "हो गया" न बोले) */
class WorkLogDec21Test {
    private fun src(f: String) = File("src/main/java/com/dk/assistant/$f").readText()

    private fun agent() = Entry(WorkLogCore.AGENT, "Flipkart खोलकर iPhone कवर कार्ट में डालो", "DK Live से", 1_000L).apply { screen = true }

    @Test fun bigTaskStepsAndFailReason() {
        val e = agent()
        WorkLogCore.action(e, 2_000, "1 [flipkart] Flipkart खोलना", "OPENED Flipkart")
        WorkLogCore.action(e, 4_000, "2 [flipkart] लिखना: \"iphone cover\"", "TYPED")
        WorkLogCore.action(e, 6_000, "3 [flipkart] \"ADD\" दबाना", "ERROR: element 12 not found")
        WorkLogCore.close(e, 9_000, "मैं अटक गई — ADD बटन नहीं मिला", cancelled = false)
        assertEquals(Outcome.NOT_DONE, e.outcome)
        assertEquals(3, e.actions); assertEquals(1, e.failedActions)
        assertTrue(WorkLogCore.keep(e))
        val t = WorkLogCore.format(e, 1, 10_000)
        assertTrue(t.contains("नहीं हुआ ✗")); assertTrue(t.contains("ADD बटन नहीं मिला"))
        assertTrue(t.contains("✗ [कदम] 3 [flipkart]")); assertTrue(t.contains("पहला फेल कदम"))
        assertTrue(t.contains("असली कदम: 3 (फेल 1)"))
    }

    @Test fun smallTaskAndChatNotKept() {
        val small = agent()
        WorkLogCore.action(small, 2_000, "1 YouTube खोलना", "OPENED")
        WorkLogCore.close(small, 3_000, null, cancelled = false)
        assertEquals(Outcome.DONE, small.outcome)
        assertFalse(WorkLogCore.keep(small))       // छोटा काम = सामान्य लॉग में ही
        val chat = Entry(WorkLogCore.AGENT, "आज मौसम कैसा है", "", 0L)
        WorkLogCore.close(chat, 1, null, false)
        assertFalse(WorkLogCore.keep(chat))
        assertTrue(WorkLogCore.keep(Entry(WorkLogCore.QUEUE, "a | b | c", "", 0L)))
        assertTrue(WorkLogCore.keep(Entry(WorkLogCore.PC, "वेबसाइट खोजो", "", 0L)))
    }

    @Test fun lastStepFailedButClaimedDoneIsUnverified() {
        val e = agent()
        WorkLogCore.action(e, 2_000, "1 खोलना", "OPENED")
        WorkLogCore.action(e, 3_000, "2 भेजना", "ERROR: send button missing")
        e.said = "मैसेज भेज दिया।"
        WorkLogCore.close(e, 4_000, null, false)
        assertEquals(Outcome.UNVERIFIED, e.outcome)
        assertTrue(WorkLogCore.format(e, 2, 5_000).contains("सच-जाँच"))
    }

    @Test fun cancelledIsStopped() {
        val e = agent(); WorkLogCore.action(e, 2_000, "1", "OK"); WorkLogCore.action(e, 2_500, "2", "OK")
        WorkLogCore.close(e, 3_000, null, cancelled = true)
        assertEquals(Outcome.STOPPED, e.outcome); assertTrue(e.reason.isNotBlank())
    }

    @Test fun lieNoteOnlyAfterRecentFailure() {
        assertNotNull(WorkLogCore.lieNote("हो गया, कार्ट में डाल दिया।", "कार्ट", "ADD नहीं मिला", 10_000, 0, 20_000))
        assertNull(WorkLogCore.lieNote("माफ़ करना, वो काम नहीं हुआ।", "कार्ट", "x", 10_000, 0, 20_000))
        assertNull(WorkLogCore.lieNote("हो गया।", "कार्ट", "x", 10_000, 15_000, 20_000))      // बाद में काम हुआ
        assertNull(WorkLogCore.lieNote("हो गया।", "कार्ट", "x", 10_000, 0, 10_000 + WorkLogCore.LIE_MS + 1))
        assertNull(WorkLogCore.lieNote("हो गया।", "", "", 0, 0, 20_000))
    }

    @Test fun normalLogDropsWorkLinesAndSecretsHidden() {
        val log = "12:00 Live चालू\n12:01 कदम-लॉग • खोज: \"x\"\n12:02 PC-कदम 1 [a] click -> OK\n12:03 PC-जाँच: ठीक\n12:04 गलती: mic"
        assertEquals("12:00 Live चालू\n12:04 गलती: mic", WorkLogCore.dropWork(log))
        val e = agent(); WorkLogCore.step(e, 1, "कदम", "key AIzaSyA1234567890abcdefghijklmn")
        assertFalse(e.steps.last().text.contains("AIzaSyA1234567890"))
    }

    @Test fun savedBlocksCapped() {
        var s = ""
        repeat(WorkLogCore.MAX_KEEP + 5) { s = WorkLogCore.append(s, "काम $it") }
        val b = WorkLogCore.blocks(s)
        assertEquals(WorkLogCore.MAX_KEEP, b.size); assertEquals("काम ${WorkLogCore.MAX_KEEP + 4}", b.last())
    }

    @Test fun wiring() {
        val ui = src("SettingsSystem.kt")
        assertTrue(ui.contains("card(\"DK वर्क लॉग\""))
        assertTrue(ui.indexOf("card(\"DK वर्क लॉग\"") > ui.indexOf("card(\"लॉग\""))
        assertTrue(ui.contains("button(\"वर्क लॉग कॉपी करें\")"))
        assertTrue(ui.contains("WorkLogCore.dropWork("))
        val ar = src("AgentRunner.kt")
        assertTrue(ar.contains("WL.begin(svc, WLC.AGENT, command"))
        assertTrue(ar.contains("WL.end(WLC.AGENT, wl"))
        assertTrue(ar.contains("WL.action(WLC.AGENT"))
        assertTrue(ar.contains("WL.fail(WLC.AGENT, text)"))
        assertTrue(ar.contains("DKLog.d(\"कदम-लॉग • \$kind: \$text\")"))      // पुराना वैसा ही
        val q = src("GeminiLiveQueue.kt")
        assertTrue(q.contains("WL.begin(svc, WLC.QUEUE")); assertTrue(q.contains("WL.end(WLC.QUEUE, wq"))
        val pc = src("ComputerAgent.kt")
        assertTrue(pc.contains("WorkLog.begin(ctx, com.dk.assistant.worklog.WorkLogCore.PC"))
        assertTrue(src("GeminiLiveTurn.kt").contains("com.dk.assistant.worklog.WorkLog.lieNote(reply)"))
        assertTrue(src("GeminiLiveTurn.kt").contains("HonestGuard.unbacked(reply, lastEvidenceAt, now)"))
    }
}
