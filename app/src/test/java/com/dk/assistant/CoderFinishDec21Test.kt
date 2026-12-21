package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 21 दिसंबर 2026 (मालिक): "AI के जवाब में काम की कमांड नहीं थी (1/3)(2/3) - ये क्यों आ रहा है", "AI जवाब 77s में आया
 * (बड़ा अनुरोध / limit) - ये क्या था", "DK एजेंट 45 जवाबों में काम पूरा नहीं कर पाया - एक काम दूँ तो पूरा करके ही दे".
 */
class CoderFinishDec21Test {
    private fun src(p: String) = listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map { File(it) }.first { it.exists() }.readText()

    @Test fun unclosedThinkIsNotTheAnswer() {
        assertEquals("READ: a.kt", CoderAi.answerText("<think>plan…</think>\nREAD: a.kt"))
        assertEquals("", CoderAi.answerText("<think>I should read a.kt first and then GREP: x"))   // सोच में ही सीमा खत्म = खाली = अगला मॉडल
        assertEquals("CHECK", CoderAi.answerText("CHECK"))
        assertTrue(src("CoderAi.kt").contains("val text = CoderAi.answerText(CoderAi.contentText(msg.opt(\"content\")))"))
    }

    @Test fun tagCommandsAreUnderstood() {
        assertEquals(listOf(Solo.Act.Read("app/A.kt")), Solo.parse("<read>app/A.kt</read>"))
        assertEquals(listOf(Solo.Act.Read("app/B.kt")), Solo.parse("I will look.\n<read path=\"app/B.kt\"/>"))
        assertEquals(listOf(Solo.Act.Grep("fun play")), Solo.parse("<grep>fun play</grep>"))
        assertEquals(listOf(Solo.Act.Check), Solo.parse("<check/>"))
        assertTrue(Solo.parse("Read: a.kt").single() is Solo.Act.Read)                    // छोटे अक्षर पहले से
        assertNull(Solo.loose("READ: a.kt"))
        assertTrue(Solo.parse("I think we should first understand the code.").isEmpty())   // आम बात = कमांड नहीं
    }

    @Test fun oldBigRepliesAreShortened_soRequestsStaySmall() {
        val body = (1..400).joinToString("\n") { "val x$it = $it" }
        val reply = "FILE: app/A.kt\n<<<FILE\n$body\nFILE>>>\nCHECK"
        val short = SevenDebug.shortReply(reply)
        assertTrue(short.contains("FILE: app/A.kt") && short.contains("(400 lines sent earlier)") && short.contains("CHECK"))
        assertTrue(short.length < 200)
        assertEquals(short, SevenDebug.shortReply(short))
        val msgs = mutableListOf("user" to "TASK", "model" to reply, "user" to "OK", "model" to "CHECK", "user" to "clean", "model" to reply, "user" to "x")
        SevenDebug.compact(msgs, keepLast = 2)
        assertEquals(short, msgs[1].second)
        assertEquals(reply, msgs[5].second)                                                   // ताज़ा जवाब पूरा
    }

    @Test fun noCommandReplies_notKeptLong_notCounted_freshStartOnce() {
        assertTrue(Solo.missStub("Plan: " + "x".repeat(3000)).length < 220)
        assertEquals(Solo.EMPTY_REPLY, Solo.missStub(""))
        val f = Solo.freshStart(listOf("app/A.kt"), listOf("app/B.kt"), "बटन जोड़ो")
        assertTrue(f.contains("app/A.kt") && f.contains("app/B.kt") && f.contains("बटन जोड़ो"))
        val t = src("SevenTeam.kt")
        assertTrue(t.contains("soloMsgs.add(\"model\" to if (acts.isEmpty()) Solo.missStub(reply) else"))
        assertTrue(t.contains("if (++misses <= Solo.MISS_FREE) turn--"))
        assertTrue(t.contains("if (!reset) {"))
        assertTrue(t.contains("if (formatErrs.size >= 2) ev(Agent.CODER, \"⚠ AI के जवाब में काम की कमांड नहीं थी"))
    }

    @Test fun bigTaskKeepsGoingWhileItProgresses() {
        assertTrue(Solo.EXTEND_MAX >= 3 && Solo.EXTEND_TURNS >= 30)
        val t = src("SevenTeam.kt")
        assertTrue(t.contains("if (now == mark || extended >= Solo.EXTEND_MAX) break"))
        assertTrue(t.contains("extended++; mark = now; limit += Solo.EXTEND_TURNS"))
        assertFalse(t.contains("for (turn in 1..turns)"))
    }

    @Test fun slowNoteSaysTheRealReason() {
        assertNull(CoderSpeed.slowNote("कोडर", 5_000, 900_000))
        assertTrue(CoderSpeed.slowNote("कोडर", 77_000, 900_000)!!.contains("अनुरोध बड़ा था"))
        assertTrue(CoderSpeed.slowNote("कोडर", 77_000, 20_000)!!.contains("API की तरफ़ से"))
        assertTrue(src("SevenTeam.kt").contains("clock.done(t0, shownAs(a).hi), total)"))
    }
}
