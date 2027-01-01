package com.dk.assistant.agent

import com.dk.assistant.agent.core.AppAgent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 4 दिसंबर 2026 मालिक: "सार्वभौमिक ऐप-नियंत्रण एजेंट" - हर ऐप में एक ही तरीका; खोज में पूरा आदेश नहीं;
 * एक बार में एक कदम; "हो गया" = स्क्रीन पर सबूत; OTP / कार्ड छिपे; "COD कर दो" = वहीं से आगे; ऐप-संकेत सूची.
 */
class AppAgentTest {
    @Test fun inAppVsSimple() {
        assertTrue(AppAgent.inApp("DK Blinkit खोलो और Diet Coke सर्च करके कार्ट में डालो"))
        assertTrue(AppAgent.inApp("Amazon पर चार्जर खोजो"))
        assertTrue(AppAgent.inApp("WhatsApp पर राहुल को संदेश भेजो"))
        assertTrue(AppAgent.inApp("इसे कैश ऑन डिलीवरी से प्रोसेस करो"))
        assertFalse(AppAgent.inApp("WhatsApp खोलो"))
        assertFalse(AppAgent.inApp("टॉर्च जलाओ"))
        assertFalse(AppAgent.inApp("फ़ोन लॉक करो"))
    }

    @Test fun searchTermNeverWholeCommand() {
        val b = AppAgent.localIntent("DK Blinkit खोलो और Diet Coke सर्च करके कार्ट में डालो")
        assertEquals("Blinkit", b.app)
        assertEquals("Diet Coke", b.query)
        assertEquals("Zomato", AppAgent.localIntent("Zomato खोलो और पिज़्ज़ा खोजो").app)
        assertEquals("पिज़्ज़ा", AppAgent.localIntent("Zomato खोलो और पिज़्ज़ा खोजो").query)
        assertEquals("चार्जर", AppAgent.localIntent("Amazon पर चार्जर खोजो").query)
        assertEquals("sugar 1 kg", AppAgent.localIntent("ब्लिंकिट से एक किलो चीनी मँगाओ").query)
        assertEquals("Diet Coke", AppAgent.cleanQuery("search Diet Coke add to cart"))
        assertEquals("Head and Shoulders", AppAgent.cleanQuery("Head and Shoulders"))
    }

    @Test fun parsesModelJson() {
        val i = AppAgent.parseIntent("```json\n{\"app\":\"Blinkit\",\"goal\":\"add Diet Coke to cart\",\"query\":\"Diet Coke सर्च करके\"," +
            "\"steps\":[\"open\",\"search\",\"add\"],\"risky\":[],\"ask\":\"\"}\n```")
        assertNotNull(i)
        assertEquals("Diet Coke", i!!.query)
        assertEquals(3, i.steps.size)
        assertTrue(AppAgent.intentNote(i).contains("SEARCH TERM=\"Diet Coke\""))
        val r = AppAgent.parseIntent("{\"app\":\"Blinkit\",\"goal\":\"place order COD\",\"query\":\"\",\"steps\":[],\"risky\":[\"place order\"],\"ask\":\"\"}")!!
        assertTrue(AppAgent.intentNote(r).contains("RISKY STEPS") && AppAgent.intentNote(r).contains("own words"))
        assertEquals("कौन-सा?", AppAgent.parseIntent("{\"goal\":\"x\",\"ask\":\"कौन-सा?\"}")!!.ask)
        assertNull(AppAgent.parseIntent("माफ़ कीजिए"))
        assertNull(AppAgent.parseIntent(null))
    }

    @Test fun loopRuleOneStepProof() {
        val r = AppAgent.LOOP_RULE
        assertTrue(r.contains("only ONE screen-changing action"))
        assertTrue(r.contains("element id first, then by visible text, then by x,y"))
        assertTrue(r.contains("popup") && r.contains("Loading"))
        assertTrue(r.contains("\"proof\"") && r.contains("Never do more than the user asked"))
        assertTrue(AppAgent.proofOk("Added to cart", "[3] Added to cart\n[4] Go to cart"))
        assertTrue(AppAgent.proofOk("खोलें", "[7] खोलें\n[8] अनइंस्टॉल करें"))
        assertFalse(AppAgent.proofOk("Added to cart", "[1] ADD\n[2] Diet Coke ₹40"))
        assertFalse(AppAgent.proofOk("", "[1] anything"))
    }

    @Test fun loadingWait() {
        assertTrue(AppAgent.busy("[1] Loading..."))
        assertTrue(AppAgent.busy("[1] ProgressBar"))
        assertFalse(AppAgent.busy("[1] Diet Coke\n[2] ₹40\n[3] ADD"))
        val play = (1..12).joinToString("\n") { "[$it] item $it" } + "\n[13] ProgressBar"
        assertFalse(AppAgent.busy(play))   // Play Store डाउनलोड की पट्टी = लोडिंग नहीं
    }

    @Test fun secretsHidden() {
        assertEquals("[5] Your OTP is ••••", AppAgent.mask("[5] Your OTP is 482913"))
        assertEquals("[2] Card ••••", AppAgent.mask("[2] Card 4111 1111 1111 1111"))
        assertEquals("[2] 1 item ₹45", AppAgent.mask("[2] 1 item ₹45"))
        assertTrue(AppAgent.privateScreen("[1] Enter OTP", false))
        assertTrue(AppAgent.privateScreen("[1] Diet Coke", true))
        assertFalse(AppAgent.privateScreen("[1] Diet Coke ₹40", false))
    }

    @Test fun continuesPreviousTask() {
        val m = AppAgent.Memo("Blinkit में Diet Coke कार्ट में डालो", "com.grofers.customerapp", "click -> CLICKED; ", 1_000L)
        assertTrue(AppAgent.followUp("इसे कैश ऑन डिलीवरी से प्रोसेस करो"))
        assertTrue(AppAgent.followUp("COD कर दो"))
        assertFalse(AppAgent.followUp("आज मौसम कैसा है"))
        val n = AppAgent.memoNote(m, "COD कर दो", 2_000L)!!
        assertTrue(n.contains("PREVIOUS TASK") && n.contains("Diet Coke") && n.contains("do not restart"))
        assertNull(AppAgent.memoNote(m, "COD कर दो", 1_000L + AppAgent.MEMO_MS + 1))
        assertNull(AppAgent.memoNote(m, "आज मौसम कैसा है", 2_000L))
        assertEquals("Blinkit में Diet Coke कार्ट में डालो → COD कर दो", AppAgent.memoGoal(m, "COD कर दो", 2_000L))
    }

    @Test fun appHintsList() {
        val json = File("src/main/assets/app_hints.json").readText()
        assertNotNull(AppAgent.hintFor(json, "com.grofers.customerapp"))
        assertTrue(AppAgent.hintFor(json, "com.android.vending")!!.contains("Open"))
        assertNull(AppAgent.hintFor(json, "com.some.newapp"))   // सूची में नहीं = सामान्य लूप
        assertNull(AppAgent.hintFor("not json", "com.whatsapp"))
    }

    @Test fun hooksInRunner() {
        val s = File("src/main/java/com/dk/assistant/AgentRunner.kt").readText()
        assertTrue(s.contains("AppAgent.LOOP_RULE") && s.contains("AppAgent.intentPrompt(goal)") && s.contains("AppAgent.localIntent(goal)"))
        assertTrue(s.contains("if (inApp && !shopGoal && moved)"))
        assertTrue(s.contains("AppAgent.busy(screen.text)") && s.contains("AppAgent.privateScreen(screen.text, svc.hasPasswordField())"))
        assertTrue(s.contains("AppAgent.mask(screen.text)") && s.contains("AppAgent.proofOk(resp.optString(\"proof\")"))
        assertTrue(s.contains("AutoSafety.Stuck(agLim.stuckFails, Int.MAX_VALUE)") && s.contains("AppAgentStore.save(") && s.contains("AppAgentStore.hint(svc"))
        assertTrue("पुराना loop बना रहे", s.contains("while (step < MAX_STEPS)") && s.contains("if (shopGoal && moved)"))
    }
}
