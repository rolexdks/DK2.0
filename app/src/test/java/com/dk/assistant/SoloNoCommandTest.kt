package com.dk.assistant

import com.dk.assistant.Seven.Agent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 7 दिसंबर 2026 (मालिक का काम 3, रिपोर्ट: "AI ने 3 बार लगातार काम की कोई कमांड नहीं भेजी", 0 फ़ाइल, फिर भी लंबा मनगढ़ंत
 * "यह कैसे काम करेगा"). जड़: एक-दिमाग वाला कोडर {"web":…} खोज नहीं पहचानता था, और 0 बदलाव पर भी AI-समझाना चलता था.
 */
class SoloNoCommandTest {
    private val calc = "package app\n\nfun add(a: Int, b: Int): Int {\n    return a + b\n}\n"
    private val manager = """{"kind":"feature","brief":"add sub()","acceptance":["sub(5,3)=2"]}"""
    private val addSub = "FILE: src/Calc.kt\n<<<FIND\n    return a + b\n}\nFIND>>>\n<<<REPLACE\n    return a + b\n}\n\nfun sub(a: Int, b: Int): Int = a - b\nREPLACE>>>\nDONE: Add sub\nsub() जोड़ा।"
    private val webAsk = """{"web":{"query":"cloudflare flux-2-klein-4b multipart input","mode":"docs"}}"""

    @Test fun soloCoder_webSearch_isUsed_notCountedAsNoCommand() = runBlocking {
        val asked = mutableListOf<AgentWeb.Ask>()
        val web = AgentWeb.Searcher { a -> asked.add(a); AgentWeb.format(a, """{"api":"exa","results":[{"title":"Docs","url":"https://developers.cloudflare.com","content":"multipart form"}]}""") }
        // पहले यही 3 खोज-माँगें "3 बार कोई कमांड नहीं" बनकर काम रोक देती थीं
        val ai = SoloCoderTest.FakeAi(Agent.MANAGER to manager,
            Agent.CODER to webAsk, Agent.CODER to webAsk, Agent.CODER to webAsk, Agent.CODER to addSub)
        val git = SoloCoderTest.FakeGit(ArrayDeque(listOf(TeamTest(true, "", "https://ci/1"))))
        val f = MemoryFiles(mapOf("src/Calc.kt" to calc))
        val out = SevenTeam(ai, f, git, web = web) { _, _ -> }.run("पहले docs पढ़ो, फिर Calc में sub() जोड़ो")
        assertEquals(true, out.testOk)
        assertEquals(3, asked.size)
        assertTrue(ai.systems[1].contains("WEB SEARCH TOOL"))
        assertTrue(ai.history[2].last().second.contains(Solo.AFTER_WEB))
        assertTrue(f.staged()["src/Calc.kt"]!!.contains("fun sub("))
    }

    @Test fun notOwner_noWebTool_inSoloPrompt() = runBlocking {
        val ai = SoloCoderTest.FakeAi(Agent.MANAGER to manager, Agent.CODER to addSub)
        val git = SoloCoderTest.FakeGit(ArrayDeque(listOf(TeamTest(true, "", "https://ci/1"))))
        SevenTeam(ai, MemoryFiles(mapOf("src/Calc.kt" to calc)), git) { _, _ -> }.run("Calc में sub() जोड़ो")
        assertFalse(ai.systems[1].contains("WEB SEARCH TOOL"))
    }

    @Test fun threeProseReplies_stillStop_andNoInventedExplainWhenNothingChanged() = runBlocking {
        val plan = "मैं पहले docs पढ़ूँगा, फिर config बनाऊँगा। RESULT: **फ़ेल** für die Bilder"
        // EXPLAINER के लिए कोई जवाब नहीं - बुलाया गया तो FakeAi error देगा
        // 21 दिसंबर 2026: 3 बार बिना कमांड = पहले एक बार साफ़ बातचीत से नई शुरुआत (FRESH START), फिर भी 3 बार = तब रुको
        val ai = SoloCoderTest.FakeAi(Agent.MANAGER to manager, Agent.CODER to plan, Agent.CODER to plan, Agent.CODER to plan,
            Agent.CODER to plan, Agent.CODER to plan, Agent.CODER to plan)
        val git = SoloCoderTest.FakeGit(ArrayDeque())
        val out = SevenTeam(ai, MemoryFiles(mapOf("src/Calc.kt" to calc)), git, aiResult = true) { _, _ -> }.run("इमेज बनाओ")
        assertEquals(false, out.testOk)
        assertTrue(out.report.contains("3 बार लगातार काम की कोई कमांड नहीं भेजी"))
        assertFalse(Agent.EXPLAINER in ai.calls)
        assertFalse(out.brief, out.brief.contains("यह कैसे काम करेगा"))
        assertFalse(out.brief, out.brief.contains("RESULT:") || out.brief.contains("für"))
        assertTrue(ai.history[2].last().second.contains("Do NOT write a plan"))
        assertTrue(ai.history[4].last().second.startsWith("FRESH START"))
        assertTrue(git.log.none { it.startsWith("push:") })
    }
}
