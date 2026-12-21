package com.dk.assistant

import com.dk.assistant.Seven.Agent
import com.dk.assistant.SevenTeamTest.FakeAi
import com.dk.assistant.SevenTeamTest.FakeGit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "आगे करो": टीम ठीक वहीं से आगे बढ़े जहाँ रुकी थी - पूरे हुए हिस्से (branch, कदम, टेस्ट) दोबारा नहीं */
class TeamProgressTest {

    private val calcSub = """package app

fun add(a: Int, b: Int): Int {
    return a + b
}

fun sub(a: Int, b: Int): Int {
    return a + b
}
"""
    private val pass = """{"pass":true,"problems":[]}"""
    private val gitMsg = """{"commit":"Add sub()","title":"sub() जोड़ा"}"""
    private val pre = SevenPlus.Understanding(Seven.Kind.FEATURE, "add sub()", "Calc में sub() जोड़ना", "add fun sub(a,b)=a-b to src/Calc.kt",
        listOf("sub(5,3)=2"), emptyList(), emptyList(), emptyList())

    @Test fun json_roundTrip() {
        val p = TeamProgress(TeamProgress.CODED, "src/Calc.kt:7 - plus instead of minus", mapOf("src/Calc.kt" to "add sub"),
            "CalcTest FAILED", "https://ci/3", "Add sub()", "sub() जोड़ा", "backup/dk-1", qaOk = true)
        assertEquals(p, TeamProgress.parse(p.json()))
        assertNull(TeamProgress.parse(""))
        assertNull(TeamProgress.parse("{broken"))
    }

    @Test fun checkpoint_keepsTeamProgress() {
        val k = CoderHistory.Checkpoint("t1", "task", pre, "pause", team = TeamProgress(TeamProgress.PASSED).json())
        val back = CoderHistory.Logic.ck(CoderHistory.Logic.ckJson(k))!!
        assertEquals(TeamProgress.PASSED, TeamProgress.parse(back.team)!!.phase)
    }

    @Test fun resume_afterPass_noTestsNoCodingAgain() = runBlocking {
        val ai = FakeAi()                                          // कोई AI कॉल नहीं होनी चाहिए
        val git = FakeGit(ArrayDeque())                           // कोई टेस्ट/push नहीं होना चाहिए
        val team = SevenTeam(ai, MemoryFiles(mapOf("src/Calc.kt" to calcSub)), git) { _, _ -> }
        team.resumeFrom = TeamProgress(TeamProgress.PASSED, changes = mapOf("src/Calc.kt" to "add sub"), commit = "Add sub()", backup = "backup/dk-old")
        val out = team.run("Calc में sub() जोड़ो", pre)
        assertEquals(true, out.testOk)
        assertTrue(ai.calls.isEmpty())
        assertEquals(listOf("branch", "ready"), git.log)          // backup दोबारा नहीं, push/टेस्ट दोबारा नहीं
        assertTrue(out.short, out.short.startsWith("✅ काम हो गया"))
    }

}
