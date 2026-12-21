package com.dk.assistant

import com.dk.assistant.Seven.Agent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 7-एजेंट सिस्टम: पूरा क्रम नकली (scripted) AI के साथ - हर एजेंट को उसका अपना prompt, सही क्रम, गलत बदलाव कभी लागू नहीं */
class SevenTeamTest {

    /** हर एजेंट के लिए तय जवाबों की कतार; कौन-सा एजेंट किस prompt से कब बुलाया गया, सब दर्ज */
    class FakeAi(vararg script: Pair<Agent, String>) : TeamAi {
        private val q = script.groupBy({ it.first }, { it.second }).mapValues { ArrayDeque(it.value) }.toMutableMap()
        val calls = mutableListOf<Agent>()
        val prompts = mutableMapOf<Agent, String>()
        val lastUser = mutableMapOf<Agent, String>()
        override suspend fun ask(agent: Agent, system: String, msgs: List<Pair<String, String>>): String {
            calls.add(agent); prompts[agent] = system; lastUser[agent] = msgs.last().second
            return q[agent]?.removeFirstOrNull() ?: error("$agent के लिए जवाब नहीं बचा (calls: $calls)")
        }
    }

    class FakeGit(private val tests: ArrayDeque<TeamTest>) : TeamGit {
        val log = mutableListOf<String>()
        override suspend fun backup(task: String) = "backup/dk-1022-1430".also { log.add("backup") }
        override suspend fun branch(task: String) = "feature/dk-x".also { log.add("branch") }
        override suspend fun pushAndTest(commit: String, title: String, summary: String, rootCause: String, onStep: (String) -> Unit): TeamTest {
            log.add("push:$commit"); return tests.removeFirst()
        }
        override suspend fun ready() = "https://github.com/u/r/pull/7".also { log.add("ready") }
        override val prUrl = "https://github.com/u/r/pull/7"
    }

    private val calc = """package app

fun add(a: Int, b: Int): Int {
    return a + b
}
"""
    private fun files() = MemoryFiles(mapOf("src/Calc.kt" to calc))

    private val managerFeature = """{"kind":"feature","brief":"add sub()","acceptance":["sub(5,3)=2"]}"""
    private val planRead = """{"read":["src/Calc.kt"]}"""
    private val planOne = """{"steps":[{"file":"src/Calc.kt","action":"edit","change":"add sub function","anchor":"fun add"}],"risks":["add() नहीं बदलना"]}"""
    private val goodEdit = """FILE: src/Calc.kt
<<<FIND
fun add(a: Int, b: Int): Int {
    return a + b
}
FIND>>>
<<<REPLACE
fun add(a: Int, b: Int): Int {
    return a + b
}

fun sub(a: Int, b: Int): Int {
    return a - b
}
REPLACE>>>"""
    private val pass = """{"pass":true,"problems":[]}"""
    private val gitMsg = """{"commit":"Add sub()","title":"sub() जोड़ा"}"""

    @Test fun question_answeredWithoutCodeChange() = runBlocking {
        val ai = FakeAi(Agent.MANAGER to """{"kind":"question","answer":"add() दो संख्याएँ जोड़ता है"}""")
        val out = SevenTeam(ai, files(), null) { _, _ -> }.run("add() क्या करता है?")
        assertTrue(out.answerOnly)
        assertEquals("add() दो संख्याएँ जोड़ता है", out.report)
    }

    // ---------------------------------------------------------------- user का नियम: build पास होने पर ही PR
    /** असली Git जैसा: पहले PR नहीं; branch build -> openPr -> PR का चेक */
    class LaterGit(private val tests: ArrayDeque<TeamTest>) : TeamGit {
        val log = mutableListOf<String>()
        private var url = ""
        override suspend fun backup(task: String) = "backup/dk-1022-1500".also { log.add("backup") }
        override suspend fun branch(task: String) = "feature/dk-y".also { log.add("branch") }
        override suspend fun pushAndTest(commit: String, title: String, summary: String, rootCause: String, onStep: (String) -> Unit): TeamTest {
            val t = tests.removeFirst()
            log.add((if (url.isBlank()) "branch-build:" else "pr-check:") + t.ok); return t
        }
        override suspend fun ready() = url.also { log.add("ready") }
        override val prUrl: String get() = url
        override suspend fun openPr(): String { log.add("openPr"); url = "https://github.com/u/r/pull/9"; return url }
    }

    @Test fun everyAgentPromptHasItsShareOfTheRule() {
        assertTrue(Seven.Prompts.TESTER.contains("a PR is opened only after it passes"))
        assertTrue(Seven.Prompts.MANAGER.contains("never call the work \"done\" before"))
        assertTrue(Seven.Prompts.GIT.contains("opens the PR only after the build passes"))
    }

}
