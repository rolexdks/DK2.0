package com.dk.assistant.agentic

import com.dk.assistant.LocalRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1 जनवरी 2027: issue #806 / #808 / #811 (आवाज़ रिपोर्ट) - "कार्ड में ड कर दो", वही टैप 7 बार, "कौनसी ऐप" पूछना */
class IssuesRepeatTapSttJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    @Test fun sttDroppedAiStillAdd() {
        assertTrue(SameApp.addItem("वो एक कार्ड में ड कर दो"))
        assertTrue(SameApp.addItem("एक रेड बुल भी सर्च करके उसे भी कार्ड में ड कर दो"))
        assertTrue(LocalRouter.isCartGoal("एक रेड बुल भी सर्च करके उसे भी कार्ड में ड कर दो"))
        assertFalse(SameApp.addItem("रेड बुल ढूंढ कर बताओ"))
    }

    @Test fun sameTapSameScreenBlockedAfterTwo() {
        val g = RepeatTap()
        val k = RepeatTap.key("click", "Monster Ultra Zero Sugar Drink is available", 0.0, 0.0)
        assertFalse(g.block(k, 7))
        assertFalse(g.block(k, 7))
        assertTrue(g.block(k, 7))
        assertTrue(RepeatTap.blocked("Monster").startsWith("ERROR"))
    }

    @Test fun screenChangeOrOtherTapResets() {
        val g = RepeatTap()
        val k = RepeatTap.key("click", "ADD", 0.0, 0.0)
        assertFalse(g.block(k, 1)); assertFalse(g.block(k, 1))
        assertFalse(g.block(k, 2))   // स्क्रीन बदली = नई गिनती
        assertFalse(g.block(RepeatTap.key("click", "Cart", 0.0, 0.0), 2))
        assertEquals("", RepeatTap.key("scroll", "x", 0.0, 0.0))
        assertFalse(g.block("", 2))
    }

    @Test fun coordTapKey() {
        assertEquals(RepeatTap.key("tap", "", 100.0, 200.0), RepeatTap.key("tap", "", 110.0, 210.0))
    }

    @Test fun wiredAndLiveDescription() {
        assertTrue(src("AgentRunner.kt").contains("repeatTap.block("))
        assertTrue(src("AgentRunner.kt").contains("repeatTap.reset()"))
        assertTrue(src("GeminiLiveSetup.kt").contains("never ask which app"))
    }
}
