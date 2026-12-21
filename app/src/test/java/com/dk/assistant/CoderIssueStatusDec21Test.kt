package com.dk.assistant

import com.dk.assistant.voicereport.VoiceReportCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 21 दिसंबर 2026 (मालिक): कोडिंग एजेंट GitHub issue पढ़कर ठीक करे, काम चलते समय साफ़ हालत (Reading / Writing / Creating /
 * Removing / Debugging / Thinking / Checking PR) और लगातार एनिमेशन, सवाल = पहले समझाकर हाँ का इंतज़ार, और issue #724.
 */
class CoderIssueStatusDec21Test {
    private fun src(name: String): String =
        listOf("src/main/java/com/dk/assistant/$name", "app/src/main/java/com/dk/assistant/$name").map(::File).first { it.exists() }.readText()

    @Test fun clearNamesForEveryStep() {
        assertEquals("Reading file Foo.kt", CoderLive.verbFor("read", "app/Foo.kt"))
        assertEquals("Reading files", CoderLive.verbFor("list", ""))
        assertEquals("Searching code", CoderLive.verbFor("grep", "fun x"))
        assertEquals("Checking changes", CoderLive.verbFor("check", ""))
        assertTrue(CoderLive.verbFor("write", "a/New.kt", isNew = true).startsWith("Creating new file"))
        assertTrue(CoderLive.verbFor("write", "a/Old.kt").startsWith("Writing"))
        assertTrue(CoderLive.verbFor("edit", "a/Bug.kt", fix = true).startsWith("Debugging"))
        assertTrue(CoderLive.verbFor("delete", "a/Gone.kt").startsWith("Removing"))
        assertEquals("", CoderLive.verbFor("done", ""))
        assertEquals("Checking PR", CoderLive.ghVerb("getPull"))
        assertEquals("Checking build", CoderLive.ghVerb("workflowRuns"))
        assertEquals("Checking issue", CoderLive.ghVerb("issueText"))
    }

    @Test fun labelNeverBlankWhileWorking() {
        // काम चल रहा = कुछ न कुछ दिखे (एनिमेशन चलता रहे); खत्म = खाली (एनिमेशन रुके)
        assertEquals(CoderLive.WORKING, CoderLive.screenLabel(CoderLive.Phase.IDLE, "", "", ""))
        assertEquals("Thinking", CoderLive.screenLabel(CoderLive.Phase.WAITING_API, "", "", "जवाब का इंतज़ार"))
        assertEquals("", CoderLive.screenLabel(CoderLive.Phase.DONE, "Reading file X", "", "x"))
        assertEquals("Reading file X", CoderLive.screenLabel(CoderLive.Phase.RUNNING_COMMAND, "Reading file X", "getContent", ""))
        assertEquals("Checking PR", CoderLive.screenLabel(CoderLive.Phase.RUNNING_COMMAND, "", "listPulls", ""))
    }

    @Test fun findsIssueNumbers() {
        assertEquals(listOf(724), IssueRef.numbers("GitHub में इशू नंबर 724 है, उसे ठीक करो"))
        assertEquals(listOf(724), IssueRef.numbers("fix issue #724"))
        assertEquals(listOf(724), IssueRef.numbers("#724 देखो"))
        assertEquals(listOf(12), IssueRef.numbers("इश्यू 12 ठीक करो"))
        assertTrue(IssueRef.numbers("PR #722 जाँचो").isEmpty())
        assertTrue(IssueRef.numbers("पीआर #722 merge करो").isEmpty())
        assertTrue(IssueRef.numbers("बटन का रंग बदलो").isEmpty())
    }

    @Test fun issueTextJoinsOnceAndPrClosesIt() {
        var calls = 0
        val fetch = { n: Int -> calls++; IssueRef.block(n, "आवाज़ कटी", "open", listOf("voice"), "45s पर goAway", listOf("me" to "फिर हुआ")) }
        val (extra, nums) = IssueRef.expand("issue 724 ठीक करो", fetch)
        assertEquals(listOf(724), nums)
        assertTrue(extra.contains(IssueRef.marker(724)) && extra.contains("45s पर goAway") && extra.contains("फिर हुआ"))
        assertTrue(extra.contains("root cause"))
        // पहले से जुड़ा = दोबारा GitHub से नहीं, पर नंबर फिर भी (PR में Fixes)
        val again = IssueRef.expand("issue 724 ठीक करो" + extra, fetch)
        assertEquals("", again.first); assertEquals(listOf(724), again.second); assertEquals(1, calls)
        // GitHub पर issue नहीं (PR निकला) = कुछ नहीं जुड़ता
        assertEquals("" to emptyList<Int>(), IssueRef.expand("#5 देखो") { null })
        assertTrue(IssueRef.closing(listOf(724)).contains("Fixes #724"))
        assertEquals("", IssueRef.closing(emptyList()))
    }

    @Test fun questionsWaitForYesDirectWorkStarts() {
        assertTrue(CoderConfirm.askFirst("PR जाँचो, क्या चल रहा है क्या नहीं"))
        assertTrue(CoderConfirm.askFirst("login क्यों नहीं हो रहा, देखकर बताओ"))
        assertTrue(CoderConfirm.askFirst("यह फ़ाइल कैसे काम करती है?"))
        assertFalse(CoderConfirm.askFirst("settings में dark mode का बटन जोड़ो"))
        assertFalse(CoderConfirm.askFirst("issue 724 देखो और ठीक करो"))
        assertFalse(CoderConfirm.askFirst("login का बग fix करो"))
        assertFalse(CoderConfirm.autoStart(true, false, "PR जाँचो"))
        assertTrue(CoderConfirm.autoStart(true, false, "नया बटन बनाओ"))
        assertFalse(CoderConfirm.autoStart(true, true, "नया बटन बनाओ"))
        val full = "मैंने ऐसे समझा:\n1. बटन जोड़ना है\n2. Settings में\n\nक्या मैंने सही समझा? हाँ लिखें"
        assertEquals("मैंने ऐसे समझा:\n1. बटन जोड़ना है\n2. Settings में", CoderConfirm.startNote(full, "छोटा"))
    }

    @Test fun wiredIntoRealWork() {
        val team = src("SevenTeam.kt")
        assertTrue(team.contains("val liveKey = soloLive(a)") && team.contains("finally { CoderLive.leave(liveKey) }"))
        val run = src("SevenRunner.kt")
        assertTrue(run.contains("IssueRef.expand(workTask)") && run.contains("a.fixesIssues = got.second"))
        assertTrue(run.contains("CoderConfirm.autoStart(team.solo, u.needsAnswer, task)"))
        assertTrue(src("CodingAgent.kt").contains("+ IssueRef.closing(fixesIssues)"))
        assertTrue(src("GitHub.kt").contains("fun issueText(repo: String, number: Int): String?"))
    }

    @Test fun issue724SlowLinkGetsTimeForSecondConnection() {
        assertEquals(LiveSpare.FREEZE_MAX_MS, LiveSpare.freezeMaxFor(-1))
        assertEquals(LiveSpare.FREEZE_MAX_MS, LiveSpare.freezeMaxFor(300))
        assertTrue(LiveSpare.freezeMaxFor(1582) > 5_000)                 // #724 का setup RTT
        assertEquals(LiveSpare.FREEZE_MAX_SLOW_MS, LiveSpare.freezeMaxFor(10_000))
        assertTrue(LiveSpare.FREEZE_PENDING_MS > LiveSpare.FREEZE_MAX_SLOW_MS)   // थामे समय कोई शब्द न गिरे
        val slow = LiveSpare.freezeMaxFor(1582)
        // पहले 4s पर ही छोड़ देता था (goAway में रुकावट वाला नया connection) - अब तैयारी को पूरा समय
        assertEquals(LiveSpare.Freeze.WAIT, LiveSpare.freezeStep(false, true, true, 4_500, true, 20_000, slow))
        assertEquals(LiveSpare.Freeze.BREAK, LiveSpare.freezeStep(false, true, true, slow, true, 20_000, slow))
        assertEquals(LiveSpare.Freeze.SWITCH, LiveSpare.freezeStep(true, true, true, 4_500, true, 20_000, slow))
        assertTrue(src("GeminiLiveRotate.kt").contains("maxMs = LiveSpare.freezeMaxFor(trace.rttMs)"))
    }

    @Test fun issue724ReportTellsRealTime() {
        val why = VoiceReportCore.closeWhy(1000, "goAway", 45_000)
        assertTrue(why.contains("45s") && !why.contains("~10 मिनट"))
        assertTrue(VoiceReportCore.closeWhy(1000, "goAway").contains("session बदलने"))      // समय पता नहीं = पुराना कारण
        assertTrue(VoiceReportCore.closeWhy(1000, "goAway", 9 * 60_000L).contains("session बदलने")) // कई मिनट बाद = सामान्य
    }
}
