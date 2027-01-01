package com.dk.assistant.agentic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1 जनवरी 2027 (issues #789, #794): मालिक की बारी चलते एजेंटिक कदम का text Live को नहीं ("session अटका" पर कटना बंद) */
class AgenticStepNoStuckJan01Test {
    @Test fun stepWaitsForOwnerTurn() {
        assertTrue(WorkFlow.stepDue(false, false, 0, 10_000, userTurn = false))
        assertFalse("मालिक बोल रहा / जवाब बाकी = कदम रुके", WorkFlow.stepDue(false, false, 0, 10_000, userTurn = true))
    }

    @Test fun ownerTurnOpen() {
        assertTrue("बोल रहा", WorkFlow.userTurnOpen(true, false, false, 0, 0))
        assertTrue("जवाब बन रहा", WorkFlow.userTurnOpen(false, true, false, 0, 0))
        assertTrue("बात खत्म, Gemini से अभी कुछ नहीं", WorkFlow.userTurnOpen(false, false, true, 5_000, 0))
        assertFalse("Gemini ने सुन लिया", WorkFlow.userTurnOpen(false, false, true, 5_000, 5_400))
        assertFalse("कोई बारी नहीं", WorkFlow.userTurnOpen(false, false, false, 0, 0))
    }

    @Test fun liveStepsUsesIt() {
        val f = listOf(File("src/main/java/com/dk/assistant/GeminiLiveQueue.kt"), File("app/src/main/java/com/dk/assistant/GeminiLiveQueue.kt")).first { it.exists() }
        assertTrue(f.readText().contains("WorkFlow.userTurnOpen(turnDet.inSpeech, generating, timeline.active"))
    }
}
