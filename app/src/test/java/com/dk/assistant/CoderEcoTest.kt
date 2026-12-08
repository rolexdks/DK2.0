package com.dk.assistant

import com.dk.assistant.Seven.Agent
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 8 दिसंबर 2026: किफ़ायती मोड ([CoderEco]) - बंद = पुराना रास्ता; चालू = कम टोकन, पर काम वही */
class CoderEcoTest {

    @After fun off() { CoderEco.on = false; CoderEco.small = false }

    // ------------------------------------------------------------------ usage (असली गिनती)
    @Test fun usage_deepseekCacheHit() {
        val u = CoderUsage.openAi(JSONObject("""{"usage":{"prompt_tokens":1200,"completion_tokens":300,"prompt_cache_hit_tokens":1000,"prompt_cache_miss_tokens":200}}"""))!!
        assertEquals(CoderUsage.U(1200, 300, 1000), u)
    }

    @Test fun usage_openAiCachedTokens_andMissing() {
        assertEquals(CoderUsage.U(50, 7, 32), CoderUsage.openAi(JSONObject("""{"usage":{"prompt_tokens":50,"completion_tokens":7,"prompt_tokens_details":{"cached_tokens":32}}}""")))
        assertEquals(-1, CoderUsage.openAi(JSONObject("""{"usage":{"prompt_tokens":50,"completion_tokens":7}}"""))!!.cacheHit)
        assertNull(CoderUsage.openAi(JSONObject("""{"choices":[]}""")))
    }

    @Test fun usage_gemini() {
        val u = CoderUsage.gemini(JSONObject("""{"usageMetadata":{"promptTokenCount":900,"candidatesTokenCount":100,"thoughtsTokenCount":50,"cachedContentTokenCount":600}}"""))!!
        assertEquals(CoderUsage.U(900, 150, 600), u)
    }

    @Test fun callLog_tableShowsAgentTokensAndBiggest() {
        val l = CallLog()
        l.add("कोडर", 30_000, listOf("सिस्टम" to 4_000, "READ A.kt" to 20_000), CoderUsage.U(9_000, 500, 4_000))
        l.add("मैनेजर", 3_000, listOf("सिस्टम" to 2_000, "पहला संदेश" to 1_000), null)
        val t = l.table()
        assertTrue(t, t.contains("| 1 | कोडर | 9.0k | 4.0k | READ A.kt"))
        assertTrue(t, t.contains("| 2 | मैनेजर | ≈1.0k | – | सिस्टम"))
        assertEquals(2, l.calls)
        assertEquals(10_000, l.total())
    }

    // ------------------------------------------------------------------ बातचीत छोटी
    @Test fun budget_onlyInEco() {
        assertEquals(500_000, CoderEco.budget(500_000, eco = false))
        assertEquals(150_000, CoderEco.budget(500_000, eco = true))
        assertEquals(60_000, CoderEco.budget(60_000, eco = true))
    }

    @Test fun compact_keepsFirstAndLast4_shortensOldResultsAndReplies() {
        val big = "----- BEGIN app/A.kt (lines 1-900 of 900) -----\n" + "x\n".repeat(3_000) + "----- END app/A.kt -----"
        val reply = "READ: app/B.kt\nFILE: app/A.kt\n<<<FIND\n" + "old\n".repeat(1_000) + "FIND>>>\n<<<REPLACE\n" + "new\n".repeat(1_000) + "REPLACE>>>\nCHECK"
        val msgs = mutableListOf("user" to "TASK", "model" to reply, "user" to big, "model" to "READ: x", "user" to big, "model" to reply, "user" to big)
        CoderEco.compact(msgs)
        assertEquals("TASK", msgs[0].second)
        assertTrue(msgs[1].second, msgs[1].second.startsWith("(EARLIER YOUR REPLY"))
        assertTrue(msgs[1].second, msgs[1].second.contains("READ: app/B.kt") && msgs[1].second.contains("FILE app/A.kt: 1 FIND/REPLACE") && msgs[1].second.contains("CHECK"))
        assertFalse(msgs[1].second.contains("old\nold"))
        assertTrue(msgs[2].second, msgs[2].second.startsWith("(EARLIER RESULT") && msgs[2].second.contains("read app/A.kt lines 1-900 of 900"))
        // आख़िरी 4 जैसे के तैसे
        assertEquals(big, msgs[4].second); assertEquals(reply, msgs[5].second); assertEquals(big, msgs[6].second)
        // दोबारा चलाने पर वही (cache का prefix नहीं बदलता)
        val again = msgs.toList(); CoderEco.compact(msgs); assertEquals(again, msgs)
    }

    @Test fun resultSummary_searchAndEdits() {
        val s = CoderEco.resultSummary("=== SEARCH fun sub IN src (3) ===\nsrc/Calc.kt:4: fun sub\nsrc/B.kt:9: fun sub\n" +
            "OK src/Calc.kt: 1 change(s) applied\nCHECK: clean ✓ (1 files changed)\n" + "y".repeat(5_000))
        assertTrue(s, s.contains("search fun sub IN src: 3 hits in Calc.kt, B.kt"))
        assertTrue(s, s.contains("OK src/Calc.kt") && s.contains("CHECK clean"))
    }

    @Test fun replySummary_fullFile() {
        val s = CoderEco.replySummary("FILE: src/N.kt\n<<<FILE\na\nb\nc\nFILE>>>\nDONE: add N")
        assertTrue(s, s.contains("FILE src/N.kt: full content (3 lines)") && s.contains("DONE: add N"))
    }

    // ------------------------------------------------------------------ बड़ी फ़ाइल
    @Test fun outline_bigCodeFile_linesAndRangeHint() {
        val src = (1..2_000).joinToString("\n") { i -> if (i % 100 == 0) "    fun f$i() {" else "    val x$i = $i // filler filler" }
        assertTrue(CoderEco.wantsOutline("a/Big.kt", src, null))
        assertFalse(CoderEco.wantsOutline("a/Big.kt", src, 10))
        assertFalse(CoderEco.wantsOutline("a/big.xml", src, null))
        val o = CoderEco.outline("a/Big.kt", src)
        assertTrue(o, o.contains("100|     fun f100()") && o.contains("2000|     fun f2000()"))
        assertTrue(o, o.contains("READ: a/Big.kt:1-"))
        assertTrue(o.length < CoderEco.OUTLINE_CHARS + 400)
    }

    // ------------------------------------------------------------------ फ़ोन पर खोज
    @Test fun find_variantsAndContent() {
        assertTrue(CoderFind.variants("EdgeGlow").containsAll(listOf("edgeglow", "edge_glow")))
        assertTrue(CoderFind.variants("edge_glow").contains("edgeglow"))
        val ws = mapOf(
            "app/src/main/java/x/EdgeGlowView.kt" to "class EdgeGlowView { fun draw() {} }",
            "app/src/main/res/values/edge_glow.xml" to "<color name=\"edge_glow_color\"/>",
            "app/src/main/java/x/Other.kt" to "val glowOn = true // uses EdgeGlowView",
            "app/src/main/java/x/Nothing.kt" to "fun unrelated() {}",
        )
        val p = CoderFind.find(ws, "edge glow ka color badlo EdgeGlow")
        assertEquals(setOf("app/src/main/java/x/EdgeGlowView.kt", "app/src/main/res/values/edge_glow.xml"), p.take(2).map { it.path }.toSet())
        assertFalse(p.any { it.path.endsWith("Nothing.kt") })
        assertTrue(CoderFind.hints(p, ws).contains("LIKELY PLACES"))
        assertTrue(CoderFind.find(ws, "रंग बदलो").isEmpty())
    }

    @Test fun near_names() {
        assertTrue(CoderFind.near("settingscoder", "settingcoder"))
        assertFalse(CoderFind.near("settings", "voiceengine"))
    }

    @Test fun pollBackoff() {
        assertEquals(8_000, CoderEco.pollMs(10_000)); assertEquals(15_000, CoderEco.pollMs(90_000)); assertEquals(30_000, CoderEco.pollMs(300_000))
    }

    @Test fun ownReview_onlyBiggerChangesInEco() {
        assertTrue(Solo.needsOwnReview(2, 10))
        assertFalse(Solo.needsOwnReviewEco(2, 10))
        assertTrue(Solo.needsOwnReviewEco(3, 10)); assertTrue(Solo.needsOwnReviewEco(1, 80))
    }

    @Test fun memoryText_short() {
        val m = CoderEco.memoryText(mapOf("a/A.kt" to "lines 1-40 of 40"), mapOf("a/A.kt" to "added sub"), listOf("e: A.kt:3 Unresolved reference"))
        assertTrue(m.contains("READ BEFORE: a/A.kt (lines 1-40 of 40)") && m.contains("CHANGED BEFORE") && m.contains("FAILED BEFORE"))
    }

    @Test fun checkpoint_memRoundTrip() {
        val k = CoderHistory.Checkpoint("t", "task", SevenPlus.Understanding(Seven.Kind.FEATURE, "b", "", "", emptyList(), emptyList(), emptyList(), emptyList()), "pause", mem = "READ BEFORE: x")
        assertEquals("READ BEFORE: x", CoderHistory.Logic.ck(CoderHistory.Logic.ckJson(k))!!.mem)
        // पुरानी सेव (mem नहीं) भी पढ़ी जाए
        val old = JSONObject(CoderHistory.Logic.ckJson(k)).apply { remove("mem") }.toString()
        assertEquals("", CoderHistory.Logic.ck(old)!!.mem)
    }

    @Test fun workNote_callsSection() {
        val n = WorkNote(task = "x")
        assertFalse(n.markdown().contains("AI कॉल"))
        n.calls = "| 1 | कोडर |"
        assertTrue(n.markdown().contains("### 📊 AI कॉल (टोकन)\n| 1 | कोडर |"))
    }

    // ------------------------------------------------------------------ पूरी टीम (नकली AI) - पुराना बनाम किफ़ायती
    private val calc = "package app\n\nfun add(a: Int, b: Int): Int {\n    return a + b\n}\n"
    private val addSub = "FILE: src/Calc.kt\n<<<FIND\nfun add(a: Int, b: Int): Int {\n    return a + b\n}\nFIND>>>\n<<<REPLACE\nfun add(a: Int, b: Int): Int {\n    return a + b\n}\n\nfun sub(a: Int, b: Int): Int {\n    return a - b\n}\nREPLACE>>>\nCHECK"
    private val managerFeature = """{"kind":"feature","brief":"add sub()","acceptance":["sub(5,3)=2"]}"""

    @Test fun eco_repeatReadIsNotSentTwice_andTableShown() = runBlocking {
        val ai = SoloCoderTest.FakeAi(Agent.MANAGER to managerFeature,
            Agent.CODER to "READ: src/Calc.kt", Agent.CODER to "READ: src/Calc.kt", Agent.CODER to addSub, Agent.CODER to "DONE: Add sub\nsub जोड़ा", Agent.TESTER to """{"pass":true,"cases":["sub(5,3)=2"]}""")
        val evs = mutableListOf<String>()
        val t = SevenTeam(ai, MemoryFiles(mapOf("src/Calc.kt" to calc)), null, ev = { _, s -> evs.add(s) }).apply { solo = true; eco = true }
        val out = t.run("Calc.kt में sub() जोड़ो")
        assertTrue(out.files["src/Calc.kt"]!!.contains("fun sub("))
        val coderCalls = ai.calls.withIndex().filter { it.value == Agent.CODER }.map { it.index }
        val third = ai.history[coderCalls[2]].last().second
        assertTrue(third, third.contains("ALREADY READ"))
        assertTrue(ai.systems[coderCalls[0]].contains("SAVING RULES"))
        assertTrue(evs.joinToString("\n"), evs.any { it.contains("📊 इस काम की AI कॉल") })
        assertTrue(t.callLog.calls >= 5)
    }

    @Test fun ecoOff_oldPath_noSavingRules_noTable() = runBlocking {
        val ai = SoloCoderTest.FakeAi(Agent.MANAGER to managerFeature,
            Agent.CODER to "READ: src/Calc.kt", Agent.CODER to "READ: src/Calc.kt", Agent.CODER to addSub, Agent.CODER to "DONE: Add sub\nsub जोड़ा", Agent.TESTER to """{"pass":true,"cases":["sub(5,3)=2"]}""")
        val evs = mutableListOf<String>()
        val t = SevenTeam(ai, MemoryFiles(mapOf("src/Calc.kt" to calc)), null, ev = { _, s -> evs.add(s) }).apply { solo = true }
        t.run("Calc.kt में sub() जोड़ो")
        val coderCalls = ai.calls.withIndex().filter { it.value == Agent.CODER }.map { it.index }
        assertFalse(ai.history[coderCalls[2]].last().second.contains("ALREADY READ"))
        assertFalse(ai.systems[coderCalls[0]].contains("SAVING RULES"))
        assertFalse(evs.any { it.contains("📊 इस काम की AI कॉल") })
    }

    @Test fun eco_teamBriefNotInSystem() = runBlocking {
        val ai = SoloCoderTest.FakeAi(Agent.MANAGER to managerFeature, Agent.CODER to addSub, Agent.CODER to "DONE: Add sub\nsub जोड़ा", Agent.TESTER to """{"pass":true,"cases":["sub(5,3)=2"]}""")
        val t = SevenTeam(ai, MemoryFiles(mapOf("src/Calc.kt" to calc)), null, ev = { _, _ -> }).apply { solo = true; eco = true }
        t.run("Calc.kt में sub() जोड़ो")
        assertTrue(ai.systems.none { it.contains(TeamMemory.HEADER.trim().take(20)) })
    }

    @Test fun eco_jsonRetrySendsOnlyBadReply() = runBlocking {
        val ai = SoloCoderTest.FakeAi(Agent.MANAGER to "not json at all", Agent.MANAGER to managerFeature, Agent.CODER to addSub, Agent.CODER to "DONE: Add sub\nsub जोड़ा", Agent.TESTER to """{"pass":true,"cases":["sub(5,3)=2"]}""")
        val t = SevenTeam(ai, MemoryFiles(mapOf("src/Calc.kt" to calc)), null, ev = { _, _ -> }).apply { solo = true; eco = true }
        t.run("Calc.kt में sub() जोड़ो")
        val retry = ai.history[1]
        assertEquals(1, retry.size)
        assertTrue(retry[0].second.contains("not json at all") && retry[0].second.contains("ONLY"))
        assertFalse(retry[0].second.contains("USER REQUEST"))
    }
}
