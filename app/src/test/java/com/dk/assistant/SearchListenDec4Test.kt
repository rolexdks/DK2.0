package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** नकली नाम - असली ऐप / चीज़ नहीं */
class SearchListenDec4Test {
    @Test fun queryShownIgnoresCaseAndSpaces() {
        assertTrue(SearchFlow.shown(listOf("Results for  FOO   bar 2 kg"), "foo bar 2 KG"))
        assertFalse(SearchFlow.shown(listOf("Search \"anything\""), "foo bar"))
        assertFalse(SearchFlow.shown(listOf("x"), "  "))
    }

    @Test fun screenChangeNeedsRealDifference() {
        val a = listOf("Home", "Cat", "Item1", "Item2", "Item3", "Item4", "Item5", "Item6", "Item7", "Item8", "Item9", "Item10")
        assertFalse(SearchFlow.changed(a, a))
        assertTrue(SearchFlow.changed(a, listOf("Home", "Zed 1", "Zed 2", "Zed 3")))
    }

    @Test fun answerIsFirstFullTurnAfterAsk() {
        val turns = listOf("पहले की बात" to 100L, "हाँ वही वाल…" to 250L, "हाँ वही वाला" to 300L, "और कुछ" to 400L)
        assertEquals("हाँ वही वाला", OwnerAsk.answerAfter(turns, 200L))
        assertNull(OwnerAsk.answerAfter(turns, 500L))
    }

    @Test fun noteCarriesQuestionAndTookNoteSaysOk() {
        assertTrue(OwnerAsk.note("कौन सा वाला?").contains("कौन सा वाला?"))
        assertTrue(OwnerAsk.TOOK_NOTE.contains("ठीक है"))
    }
}
