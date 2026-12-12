package com.dk.assistant

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 12 दिसंबर 2026 (मालिक): हल्के काम = कंपनी का हल्का मॉडल, कोडिंग/बग = सबसे पावरफुल; DK कंप्यूटर की तेज़ खोज; बग की अलग-अलग नीति */
class CoderTierDec12Test {
    private fun src(n: String) = listOf(java.io.File("src/main/java/com/dk/assistant/$n"), java.io.File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()


    @Test fun codingAgentsAlwaysHeavyTalkAgentsLight() {
        for (a in listOf(Seven.Agent.CODER, Seven.Agent.DEBUGGER, Seven.Agent.PLANNER, Seven.Agent.REVIEWER, Seven.Agent.QA, Seven.Agent.EXPLAINER))
            assertTrue(a.name, CoderTier.heavy(a))
        for (a in listOf(Seven.Agent.MANAGER, Seven.Agent.PROMPT, Seven.Agent.GIT, Seven.Agent.DEPLOY, Seven.Agent.PERF, Seven.Agent.TESTER))
            assertFalse(a.name, CoderTier.heavy(a))
        assertFalse(CoderTier.useLight(Seven.Agent.MANAGER, false, listOf("x")))
        assertFalse(CoderTier.useLight(Seven.Agent.CODER, true, listOf("x")))
        assertFalse(CoderTier.useLight(Seven.Agent.MANAGER, true, emptyList()))
        assertTrue(CoderTier.useLight(Seven.Agent.MANAGER, true, listOf("x")))
    }

    @Test fun groqLightModelsSameCompanyHeavyNotIncluded() {
        val ranked = CoderModels.rank("groq", CoderModels.KNOWN.getValue("groq"))
        val light = CoderTier.light("groq", ranked)
        assertTrue(light.isNotEmpty())
        assertFalse("भारी (पहला) हल्के में नहीं", ranked.first() in light)
        assertTrue(light.all { it in ranked })
        assertTrue(light.size <= CoderTier.MAX_LIGHT)
        // 20-30B वाले पहले, 100B+ नहीं
        assertTrue(light.none { CoderModels.sizeB(it) >= 100 })
    }

    @Test fun liteAndFlashPreferredTinyAndHugeAvoided() {
        assertTrue(CoderTier.lightness("glm-4.7-flash") > CoderTier.lightness("glm-5.3"))
        assertTrue(CoderTier.lightness("gemini-3.5-flash-lite") > CoderTier.lightness("gemini-3.8-flash"))
        assertTrue(CoderTier.lightness("qwen3-1.5b") < CoderTier.lightness("qwen3-14b"))
        assertTrue(CoderTier.lightness("nvidia/nemotron-3-ultra-550b-a55b") < 0)
        assertTrue(CoderTier.lightness("openrouter/free") < 0)
    }

    @Test fun singleModelOrCustomHasNoLight() {
        assertTrue(CoderTier.light("groq", listOf("only-one")).isEmpty())
        assertTrue(CoderTier.light(CoderPick.CUSTOM, listOf("a-8b", "b-20b")).isEmpty())
    }

    @Test fun geminiLightIsFlashLiteFirst() {
        val l = CoderTier.geminiLight(listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite"))
        assertEquals("gemini-3.5-flash-lite", l.first())
        assertFalse("gemini-3.8-flash" in l)
        // सूची में lite नहीं = जाने-माने Flash-Lite
        assertTrue(CoderTier.geminiLight(listOf("gemini-3.8-flash", "gemini-3.6-flash")).first().contains("lite"))
    }

    @Test fun lightCopyOnlyForPickedCompanyAndQuiet() {
        val p = Providers.byId("groq")!!
        val plain = CoderAi(p, "k", "openai/gpt-oss-120b", p.baseUrl)
        assertNull("कंपनी न चुनी = पहले जैसा", plain.lightCopy(listOf("openai/gpt-oss-20b")))
        val root = CoderAi(p, "k", "openai/gpt-oss-120b", p.baseUrl).pinCompany(listOf("openai/gpt-oss-120b", "qwen/qwen3.8-27b", "openai/gpt-oss-20b"))
        assertEquals(listOf("openai/gpt-oss-120b", "qwen/qwen3.8-27b", "openai/gpt-oss-20b"), root.companyList())
        val l = root.lightCopy(listOf("qwen/qwen3.8-27b", "openai/gpt-oss-20b"))
        assertNotNull(l)
        assertEquals("qwen/qwen3.8-27b", l!!.model)
        assertEquals(listOf("openai/gpt-oss-20b"), l.fallbackList().map { it.model })
        assertTrue("बटन का चुना मॉडल न बदले", l.quiet && l.fallbackList().all { it.quiet })
        assertFalse("मूल कड़ी वैसी ही", root.quiet)
        assertTrue(l.companyOnly && !l.waitOnLimit)
        assertNull(l.hop)
        assertTrue(l.withThink(ThinkLevel.LOW).quiet)
    }

    @Test fun computerSearchManyQueriesAtOnce() {
        assertEquals(listOf("a"), ComputerSpeed.queries(JSONObject().put("query", " a ")))
        val q = ComputerSpeed.queries(JSONObject().put("query", "x").put("queries", JSONArray(listOf("y", "X", "", "z", "w", "v", "u"))))
        assertEquals(listOf("x", "y", "z", "w", "v"), q)
        assertTrue(ComputerSpeed.queries(JSONObject()).isEmpty())
    }

    @Test fun computerSearchCacheSkipsRepeatButNeverCachesErrors() {
        ComputerSpeed.clear()
        var t = 1_000L; var calls = 0
        val now = { t }
        assertEquals("r1", ComputerSpeed.cached("Q", 6, now) { calls++; "r1" })
        assertEquals("r1", ComputerSpeed.cached(" q ", 6, now) { calls++; "r2" })
        assertEquals(1, calls)
        t += ComputerSpeed.CACHE_MS + 1
        assertEquals("r3", ComputerSpeed.cached("q", 6, now) { calls++; "r3" })
        try { ComputerSpeed.cached("bad", 6, now) { throw java.io.IOException("x") } } catch (_: java.io.IOException) {}
        assertEquals("ok", ComputerSpeed.cached("bad", 6, now) { "ok" })
        ComputerSpeed.clear()
    }

    @Test fun computerPromptTellsParallelQueries() {
        val src = src("ComputerAgent.kt")
        assertTrue(src.contains("{\"queries\":[...]}"))
        assertTrue(src.contains("ComputerSpeed.cached("))
        assertTrue(src.contains("ai.withModel(GeminiModels.LIGHT, GeminiModels.LIGHT_CHAIN)"))
    }

    @Test fun fixPolicyChangesEveryRoundAndRepeatSkipsFirst() {
        val names = (1..FixPolicy.LADDER.size).map { FixPolicy.forRound(it, false).name }
        assertEquals(FixPolicy.LADDER.size, names.distinct().size)
        assertEquals("exact", FixPolicy.forRound(1, false).name)
        assertEquals("reread", FixPolicy.forRound(1, true).name)
        val n3 = FixPolicy.note(3, false)
        assertTrue(n3.startsWith("STRATEGY 3"))
        assertTrue(n3.contains("exact") && n3.contains("reread"))
        assertTrue(FixPolicy.hi(2, false).contains("नीति 2"))
        // सीढ़ी के आख़िर के बाद फिर शुरू से (कभी crash नहीं)
        assertNotNull(FixPolicy.forRound(50, false))
        assertTrue(FixPolicy.LADDER.any { it.ai.contains("never delete or weaken an old test") })
    }

    @Test fun teamUsesPolicyAndLightTier() {
        val team = src("SevenTeam.kt")
        assertTrue(team.contains("FixPolicy.note(sigs.size, repeat)"))
        val run = src("SevenRunner.kt")
        assertTrue(run.contains("CoderTier.lightFor(") && run.contains("ai.lightCopy("))
    }
}
