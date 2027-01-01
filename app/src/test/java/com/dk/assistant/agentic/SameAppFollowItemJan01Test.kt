package com.dk.assistant.agentic

import com.dk.assistant.LocalRouter
import com.dk.assistant.agent.core.AppAgent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1 जनवरी 2027 (मालिक): "डाइट कोक ऐड हुआ, उसी ऐप में रह के बोला 'एक रेड बुल भी ऐड कर दो' - DK बोला 'सीधे ऐप में डालने का सिस्टम नहीं'".
 * कोई भी सामान, कोई भी दुकान-ऐप, एक के बाद एक.
 */
class SameAppFollowItemJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    @Test fun addWithoutAppOrCartIsAddItem() {
        assertTrue(SameApp.addItem("एक रेड बुल भी ऐड कर दो"))
        assertTrue(SameApp.addItem("अमूल बटर भी डाल दो"))
        assertTrue(SameApp.addItem("add one maggi"))
        assertTrue(SameApp.addItem("दो किलो आलू भी जोड़ दो"))
        assertFalse(SameApp.addItem("रेड बुल हटा दो"))
        assertFalse(SameApp.addItem("मौसम कैसा है"))
        assertFalse(SameApp.addItem("ऐड कैसे करते हैं?"))
    }

    @Test fun becomesCartGoalWithCleanItem() {
        val g = SameApp.cartGoal("एक रेड बुल भी ऐड कर दो", "एक रेड बुल भी")
        assertEquals("रेड बुल सर्च करके उसे भी कार्ट में ऐड कर दो", g)
        assertTrue(LocalRouter.isCartGoal(g))
        assertTrue(AppAgent.inApp(g))
        assertEquals("रेड बुल", AppAgent.cleanQuery(g))
        assertTrue(SameApp.cartGoal("ऐड कर दो", "").contains("कार्ट में ऐड"))
        assertFalse(LocalRouter.isCartGoal("एक रेड बुल भी ऐड कर दो"))   // जड़: पहले यह कार्ट वाला काम नहीं माना जाता था
    }

    @Test fun wiring() {
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("sameAppGoal(goal)?.let { g ->"))
        assertTrue(r.contains("\"ऐड कर\", \"एड कर\", \"डाल दो\""))
        assertTrue(src("GeminiLiveQueue.kt").contains("LocalRouter.isCartGoal(req) || com.dk.assistant.agentic.SameApp.addItem(req)"))
        assertTrue(src("GeminiLiveSetup.kt").contains("never answer that you cannot add items"))
    }
}
