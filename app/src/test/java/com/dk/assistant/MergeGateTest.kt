package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4 दिसंबर 2026: screenshot वाला UI Preview merge नहीं रोकता; "आगे करो" = खुले PR का काम आगे; workflow 80 मिनट */
class MergeGateTest {
    private fun run(id: Long, name: String, st: String = "completed", c: String = "success", ev: String = "pull_request") =
        GitHub.Run(id, name, st, c, "u$id", ev)

    @Test fun uiPreviewCancelDoesNotBlock() {
        val runs = listOf(run(5, "UI Preview (Android emulator screenshots)", c = "cancelled", ev = "workflow_dispatch"),
            run(4, "PR build check"), run(3, "Code check (detekt + Android Lint)"), run(2, "Build DK APK & UAAG Android Emulator Check"))
        val req = MergeGate.required(runs)
        assertEquals(3, req.size)
        assertTrue(req.none { it.name.startsWith("UI Preview") })
        assertTrue(req.all { it.conclusion == "success" })
    }

    @Test fun runningUiPreviewIsNotWaitedFor() {
        val req = MergeGate.required(listOf(run(9, "UI Preview (Android emulator screenshots)", st = "in_progress", c = ""), run(8, "PR build check")))
        assertTrue(req.all { it.status == "completed" })
    }

    @Test fun realFailuresStillBlock() {
        val req = MergeGate.required(listOf(run(4, "PR build check", c = "failure"), run(3, "Beta gate")))
        assertEquals("failure", req.first { it.name == "PR build check" }.conclusion)
    }

    @Test fun newestRunPerWorkflowWins() {
        // GitHub नया पहले देता है: दोबारा चलाया (पास) पुराने cancel को ढकता है
        val req = MergeGate.required(listOf(run(7, "PR build check"), run(6, "PR build check", c = "cancelled")))
        assertEquals(1, req.size); assertEquals(7L, req[0].id)
    }

    @Test fun stoppedMeansRerunNotCodeFix() {
        assertTrue(MergeGate.stopped(run(1, "PR build check", c = "cancelled")))
        assertTrue(MergeGate.stopped(run(1, "PR build check", c = "timed_out")))
        assertFalse(MergeGate.stopped(run(1, "PR build check", c = "failure")))
        assertFalse(MergeGate.stopped(run(1, "PR build check", st = "in_progress", c = "")))
    }

    @Test fun continueWithOpenPrGoesOn() {
        assertTrue(MergeGate.continuesPr(CoderHistory.Logic.isContinue("आगे करो"), hasCheckpoint = false, openPr = 578))
        assertFalse(MergeGate.continuesPr(true, hasCheckpoint = true, openPr = 578))   // चौकी है = पुराना resume रास्ता
        assertFalse(MergeGate.continuesPr(true, hasCheckpoint = false, openPr = null)) // PR भी नहीं = "कोई रुका काम नहीं"
        assertFalse(MergeGate.continuesPr(CoderHistory.Logic.isContinue("नया बटन जोड़ो"), false, 578))
    }

    private fun src(p: String): String {
        val f = listOf(File(p), File("../$p")).first { it.exists() }
        return f.readText()
    }

    @Test fun wiring() {
        val runner = src("app/src/main/java/com/dk/assistant/SevenRunner.kt")
        val a = runner.indexOf("MergeGate.continuesPr("); val b = runner.indexOf("कोई रुका हुआ काम नहीं मिला")
        assertTrue("खुले PR वाली जाँच \"कोई काम नहीं\" से पहले", a in 1 until b)
        assertTrue(runner.contains("RepoDoctorRunner.scan(c, focus = n, mergeNow = wantMerge)"))
        val agent = src("app/src/main/java/com/dk/assistant/CodingAgent.kt")
        assertTrue(agent.contains("MergeGate.required(gh.runsFor(repo, st.headSha))"))
        assertTrue(agent.contains("MergeGate.stopped(it)") && agent.contains("gh.rerunAll(repo, r.id)"))
        assertTrue(src("app/src/main/java/com/dk/assistant/CoderTeam.kt").contains("mergeWanted = p.number"))
        assertTrue(src("app/src/main/java/com/dk/assistant/RepoDoctor.kt").contains("!MergeGate.shotsOnly(it.name)"))
    }

    @Test fun uiWorkflowLongerAndFaster() {
        val wf = src(".github/workflows/ui-preview.yml")
        assertTrue(wf.contains("timeout-minutes: 80")); assertFalse(wf.contains("timeout-minutes: 50"))
        assertTrue(wf.contains("EXTRA_SHOTS=0") && wf.contains("EXTRA_SHOTS=1") && wf.contains("all_extra"))
        assertTrue(src(".github/ui/shots.sh").contains("\"\${EXTRA_SHOTS:-1}\" = 1"))
        assertTrue(wf.lines().first().contains(MergeGate.SHOTS_ONLY))   // workflow का नाम = MergeGate जिसे छोड़ता है
    }
}
