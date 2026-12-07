package com.dk.assistant

import com.dk.assistant.agent.core.AppAgent
import com.dk.assistant.agent.core.AppRecipe
import com.dk.assistant.agent.core.SeeTap
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 7 दिसंबर 2026 (मालिक: स्पीड, चरण 3): हल्का AI लूप */
class SpeedLoopTest {
    @Test fun leanScreenshotOnlyWhenAskedOrFewNodes() {
        assertFalse(SeeTap.shotNow(false, 30, "com.whatsapp", "com.dk.assistant", lean = true))
        assertTrue(SeeTap.shotNow(true, 30, "com.whatsapp", "com.dk.assistant", lean = true))
        assertTrue(SeeTap.shotNow(false, 3, "com.whatsapp", "com.dk.assistant", lean = true))
        // पुराना नियम वैसा ही
        assertTrue(SeeTap.shotNow(false, 30, "com.whatsapp", "com.dk.assistant", lean = false))
    }

    @Test fun agentTurnsSix() {
        assertEquals(6, BrainManager.AGENT_TURNS)
        assertEquals(24, BrainManager.PHONE_TURNS)
    }

    @Test fun chainSafeSteps() {
        assertTrue(AppAgent.chainSafe(JSONObject().put("type", "enter")))
        assertTrue(AppAgent.chainSafe(JSONObject().put("type", "type").put("text", "shoes")))
        assertFalse(AppAgent.chainSafe(JSONObject().put("type", "type").put("id", 4).put("text", "shoes")))
        assertFalse(AppAgent.chainSafe(JSONObject().put("type", "click").put("id", 4)))
        assertTrue(AppAgent.LOOP_RULE.contains("only ONE screen-changing action"))
    }

    @Test fun recipes() {
        val p = AppRecipe.plan("Flipkart में running shoes खोजो और पहला प्रोडक्ट खोलो", "flipkart", "running shoes")
        assertNotNull(p); assertTrue(p!!.openFirst)
        assertFalse(AppRecipe.plan("Flipkart में running shoes खोजो", "flipkart", "running shoes")!!.openFirst)
        assertNull(AppRecipe.plan("Flipkart में shoes खोजो और कार्ट में डालो", "flipkart", "shoes"))
        assertNull(AppRecipe.plan("Amazon में shoes खोजो और खरीद लो", "amazon", "shoes"))
        assertNull(AppRecipe.plan("Flipkart खोलो", "flipkart", ""))
    }
}

class SpeedLiveShortTest {
    @Test fun instantResultShort() {
        val q = QuickCommands.Quick(JSONObject().put("type", "torch").put("on", true), "")
        val r = LiveFast.quickResult(q, "OK", already = false)
        assertTrue(r.startsWith("DONE") && r.length < 90)
        assertTrue(LiveFast.quickResult(q, "OK", already = true).startsWith("ALREADY DONE"))
        assertTrue(LiveFast.quickResult(q, "ERROR_NO_TORCH", already = false).startsWith("FAILED"))
    }
}
