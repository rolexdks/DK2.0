package com.dk.assistant

import com.dk.assistant.Seven.Agent
import com.dk.assistant.Seven.Member
import com.dk.assistant.SevenTeamTest.FakeAi
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v5.2 (मालिक): 11 की जगह 7 काम करने वाले एजेंट + 1 समझाने वाला. जुड़े एजेंट एक सदस्य, काम का तरीका वही.
 * मैनेजर सबसे पहले; सवाल → समझाने वाला; काम → प्लानर (पहले जड़/कारण) → कोडर → रिव्यूअर → टेस्टर → डिबगर → गिट/रिलीज़;
 * काम ख़त्म → समझाने वाला नतीजा बताए. कोई "max 3" सीमा नहीं - रुकना सिर्फ़ हूबहू वही गलती लगातार 10 बार.
 */
class CoderSevenAgentsTest {

    @Test fun team_is7Workers_plusExplainer_withMerges() {
        assertEquals(8, Member.values().size)
        assertEquals(7, Member.WORKERS.size)
        assertFalse(Member.EXPLAINER in Member.WORKERS)
        // जोड़े हुए
        assertEquals(Member.MANAGER, Agent.MANAGER.member); assertEquals(Member.MANAGER, Agent.PROMPT.member)
        assertEquals(Member.GIT_RELEASE, Agent.GIT.member); assertEquals(Member.GIT_RELEASE, Agent.DEPLOY.member)
        assertEquals(Member.REVIEWER, Agent.REVIEWER.member); assertEquals(Member.REVIEWER, Agent.PERF.member)
        assertEquals(Member.TESTER, Agent.TESTER.member); assertEquals(Member.TESTER, Agent.QA.member)
        // वैसे ही
        assertEquals(Member.PLANNER, Agent.PLANNER.member)
        assertEquals(Member.CODER, Agent.CODER.member)
        assertEquals(Member.DEBUGGER, Agent.DEBUGGER.member)
        assertEquals(Member.EXPLAINER, Agent.EXPLAINER.member)
        // हर सदस्य के पास कम से कम एक ज़िम्मेदारी; स्क्रीन पर बस 8 नाम
        assertEquals(Member.values().toSet(), Agent.values().map { it.member }.toSet())
        assertEquals("🌿 गिट/रिलीज़", Member.GIT_RELEASE.label)
    }

    @Test fun oneModelPerMember() {
        for (a in Agent.values()) for (b in Agent.values())
            if (a.member == b.member) assertEquals("$a/$b", TeamModels.fast(a), TeamModels.fast(b))
        assertTrue(TeamModels.fast(Agent.PERF))           // रिव्यूअर का हिस्सा = रिव्यूअर का मज़बूत मॉडल
        assertFalse(TeamModels.fast(Agent.QA))            // टेस्टर का हिस्सा = टेस्टर वाला मॉडल
        assertFalse(TeamModels.fast(Agent.PROMPT))        // मैनेजर का हिस्सा
    }

    // नवंबर 2026 (मालिक, audit K1): v5.2 का "गिनती-सीमा नहीं, 10 बार वही गलती" हटाकर AGENTS.md नियम 15 (3 बार वही गलती / 8 राउंड)
    @Test fun loop_followsAgentsMdRule15_3SameOr8Rounds() {
        assertEquals(3, FixLoop.TEAM_SAME_LIMIT)
        assertEquals(8, FixLoop.TEAM_CAP)
        // अलग-अलग गलतियाँ = आगे बढ़ रहे हैं, पर 8 राउंड पर रुककर रिपोर्ट
        assertEquals(FixLoop.Next.FIX_AGAIN, FixLoop.nextTeam((1..7).map { "e$it" }))
        assertEquals(FixLoop.Next.STOP_CAP, FixLoop.nextTeam((1..8).map { "e$it" }))
        assertEquals(FixLoop.Next.STOP_CAP, FixLoop.nextTeam((1..50).map { "e$it" }))
        // वही गलती 2 बार = अभी कोशिश; 3 बार लगातार = अटक गए
        assertEquals(FixLoop.Next.FIX_AGAIN, FixLoop.nextTeam(List(2) { "same" }))
        assertEquals(FixLoop.Next.STOP_STUCK, FixLoop.nextTeam(List(3) { "same" }))
        assertEquals(FixLoop.Next.STOP_STUCK, FixLoop.nextTeam(listOf("a", "b") + List(3) { "same" }))
        // बीच में एक अलग गलती = गिनती फिर से
        assertEquals(FixLoop.Next.FIX_AGAIN, FixLoop.nextTeam(List(2) { "same" } + "other" + List(2) { "same" }))
        // खाली signature पर कभी "अटका" नहीं (पर 8 की सीमा फिर भी)
        assertEquals(FixLoop.Next.FIX_AGAIN, FixLoop.nextTeam(List(5) { "" }))
        assertEquals(FixLoop.Next.STOP_CAP, FixLoop.nextTeam(List(12) { "" }))
        // कोडर/QA की कोशिशें भी 8 पर रुकें
        assertFalse(FixLoop.capped(7)); assertTrue(FixLoop.capped(8))
        // पुराना नियम (पुरानी टीम के लिए) जैसा का तैसा
        assertEquals(FixLoop.Next.STOP_STUCK, FixLoop.next(List(FixLoop.SAME_LIMIT) { "x" }))
    }

    @Test fun routing_questionAndTask_explainerFirst() {
        // सवाल + काम एक साथ = पहले समझाने वाला, फिर प्लानर (काम रुकता नहीं)
        assertTrue(Seven.wantsExplain("login क्यों टूटा? ठीक करो"))
        assertFalse(Seven.explainOnly("login क्यों टूटा? ठीक करो"))
        assertTrue(Seven.wantsExplain("यह कैसे हुआ, और fix करो"))
        // सिर्फ़ काम = सीधे प्लानर
        assertFalse(Seven.wantsExplain("sub() जोड़ो"))
        // सिर्फ़ समझाना = समझाने वाला, कोड नहीं
        assertTrue(Seven.explainOnly("login कैसे काम करता है समझाओ"))
        assertTrue(Seven.asksQuestion("क्या हुआ?"))
    }

    @Test fun resultExplain_fromRealOutcome_simpleHindi() {
        val ok = Seven.resultExplain(true, listOf("src/Calc.kt" to "sub() जोड़ा"), emptyList(), "", "", emptyList(), "https://pr/1", true)
        assertTrue(ok, ok.startsWith("🎓 समझाने वाला"))
        for (h in listOf("• क्या हुआ:", "• क्या नहीं हुआ:", "• वजह:", "• कैसे ठीक होगा:")) assertTrue(ok, ok.contains(h))
        assertTrue(ok, ok.contains("src/Calc.kt") && ok.contains("https://pr/1"))
        assertTrue(ok, ok.contains("आपकी मंज़ूरी"))                // merge/release सिर्फ़ मंज़ूरी से
        val bad = Seven.resultExplain(false, emptyList(), listOf(Seven.Bug("crash", "src/Div.kt:2", "b == 0 पर भाग", "guard")),
            "वही गलती 10 बार", "", listOf("जड़ मानी: x"), "", true)
        assertTrue(bad, bad.contains("काम पूरा नहीं माना गया") && bad.contains("वही गलती 10 बार"))
        assertFalse(bad, bad.contains("✅ काम पूरा हुआ"))
        // नॉर्मल मोड: merge की बात ही नहीं
        val normal = Seven.resultExplain(true, listOf("a.kt" to "x"), emptyList(), "", "", emptyList(), "", false)
        assertFalse(normal, normal.contains("merge"))
    }

    private val calc = "fun add(a: Int, b: Int): Int {\n    return a + b\n}\n"
    private val understood = """{"understood":"sub जोड़ना","spec":"add sub(a,b)","acceptance":["sub(5,3)=2"],"not_touch":["add()"],"area":["src/Calc.kt"],"questions":[]}"""
    private val pass = """{"pass":true,"problems":[]}"""

    @Test fun texts_sayTeamOf7_notOf11() {
        val files = listOf("CodingActivity.kt", "SettingsActivity.kt", "SevenRunner.kt", "RepoDoctorRunner.kt", "RepoDoctor.kt", "AgentRunner.kt")
        for (n in files) {
            val s = if (n == "SettingsActivity.kt") SetSrc.all() else File("src/main/java/com/dk/assistant/$n").readText()   // Settings अब कई हिस्सों में
            assertFalse(n, s.contains("\"11 एजेंट") || s.contains("11-एजेंट टीम") || s.contains("11 एजेंट वाली"))
        }
        val live = LiveSrc.all()
        assertFalse(live.contains("11-agent team"))
        assertTrue(File("src/main/assets/ui_en.tsv").readText().contains("7 एजेंट वाली टीम तैयार है"))
    }
}
