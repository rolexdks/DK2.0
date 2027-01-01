package com.dk.assistant.agentic

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 31 दिसंबर 2026 (मालिक): DK एजेंटिक मोड - बंद = पहले जैसा, चालू = बिना रोक-टोक, अनुमति के बिना OTP / ऑर्डर / भुगतान नहीं */
class AgenticCoreTest {
    @Test fun offKeepsOldLimits() {
        val n = AgenticCore.limits(false)
        assertEquals(20, n.maxSteps); assertEquals(5, n.stuckFails); assertEquals(20, n.chatTurns)
        assertEquals(6, n.agentTurns); assertEquals(1500, n.historyChars); assertEquals(700, n.chatOutTokens)
        val a = AgenticCore.limits(true)
        assertTrue(a.maxSteps > n.maxSteps && a.historyChars > n.historyChars && a.agentTurns > n.agentTurns)
    }

    @Test fun voiceToggle() {
        assertEquals(AgenticCore.Toggle.ON, AgenticCore.toggle("DK एजेंटिक मोड ऑन करो"))
        assertEquals(AgenticCore.Toggle.ON, AgenticCore.toggle("agentic mode chalu karo"))
        assertEquals(AgenticCore.Toggle.OFF, AgenticCore.toggle("एजेंटिक मोड बंद कर दो"))
        assertEquals(AgenticCore.Toggle.STATUS, AgenticCore.toggle("एजेंटिक मोड चालू है क्या"))
        assertNull(AgenticCore.toggle("ब्लिंकिट खोलो"))
        assertTrue(AgenticCore.toggleReply(AgenticCore.Toggle.ON, false).contains("ऑन कर दिया"))
    }

    @Test fun grantsOnlyFromOwnerWords() {
        assertFalse(AgenticCore.grantsFromWords("ब्लिंकिट में डाइट कोक कार्ट में डालो").any)
        val all = AgenticCore.grantsFromWords("पिज़्ज़ा ऑर्डर करो, OTP वगैरह सब खुद भर लेना, बिना पूछे")
        // 1 जनवरी 2027 (मालिक: "DK कभी पैसा न भेजे - मेरे हाँ कहने पर भी नहीं"): "बिना पूछे" = OTP + कार्ट/बुकिंग, भुगतान कभी नहीं ([MoneyLock])
        assertTrue(all.otp && all.order); assertFalse(all.pay)
        val otp = AgenticCore.grantsFromWords("OTP खुद भर लेना")
        assertTrue(otp.otp); assertFalse(otp.order)
        assertTrue(AgenticCore.grantsFromWords("कैश ऑन डिलीवरी कर देना").order)
        assertFalse(AgenticCore.grantsFromWords("ऑर्डर करने से पहले पूछ लेना").any)
    }

    @Test fun otpOnlyWithHint() {
        assertEquals("482913", AgenticCore.otpFrom("482913 is your OTP for Domino's"))
        assertEquals("4829", AgenticCore.otpFrom("आपका ओटीपी 4829 है"))
        assertNull(AgenticCore.otpFrom("आपका ऑर्डर ₹45900 का है"))
        assertNull(AgenticCore.otpFrom("call 98765 43210"))
        assertTrue(AgenticCore.asksOtp("Enter OTP sent to your number"))
    }

    @Test fun narrateOnlyWhatReallyHappened() {
        val click = JSONObject().put("type", "click").put("id", 4)
        assertNull(AgenticCore.narrate(click, "Add to cart", "ERROR: not found"))
        assertEquals("कार्ट में ऐड कर रहा हूँ।", AgenticCore.narrate(click, "Add to cart", "OK"))
        assertEquals("कैश ऑन डिलीवरी चुन रही हूँ।", AgenticCore.narrate(click, "Cash on Delivery", "OK", female = true))
        assertEquals("सर्च बार पर टैप कर रहा हूँ।", AgenticCore.narrate(click, "Search for products", "OK"))
        assertTrue(AgenticCore.narrate(JSONObject().put("type", "open_app").put("name", "Blinkit"), "", "OPENED")!!.startsWith("Blinkit खोल"))
        assertTrue(AgenticCore.narrate(JSONObject().put("type", "app_search").put("query", "diet coke"), "", "OK")!!.contains("diet coke"))
    }

    @Test fun websiteWhenAppMissing() {
        assertEquals("https://pizzaonline.dominos.co.in/", AgenticCore.siteFor("मेरे लिए कोई रेगुलर साइज पिज़्ज़ा देखो"))
        assertEquals("https://blinkit.com/", AgenticCore.siteFor("blinkit में diet coke"))
        assertNull(AgenticCore.siteFor("मौसम बताओ"))
    }

    @Test fun heavyTasks() {
        assertTrue(AgenticCore.heavy("ब्लिंकिट खोलो, डाइट कोक सर्च करो और फिर कार्ट में ऐड करके ऑर्डर कर दो"))
        assertFalse(AgenticCore.heavy("व्हाट्सएप खोलो"))
    }

    @Test fun rulesTellTheAi() {
        val n = AgenticCore.phoneNote(AgenticCore.Grants(otp = true))
        assertTrue(n.contains("fill_otp") && n.contains("open_url") && n.contains("never tap Pay"))
        assertTrue(AgenticCore.phoneNote(AgenticCore.Grants(pay = true)).contains("NEVER type a UPI PIN"))
        assertTrue(AgenticCore.liveLine(false, AgenticCore.Grants()).contains("एजेंटिक मोड ऑन कर दूँ"))
    }

    @Test fun wiredInApp() {
        val root = listOf("src/main/java/com/dk/assistant", "app/src/main/java/com/dk/assistant").map { File(it) }.first { it.exists() }
        val runner = File(root, "AgentRunner.kt").readText()
        assertTrue(runner.contains("AgenticCore.toggle(goal)") && runner.contains("\"fill_otp\"") && runner.contains("AgenticCore.LIMIT_LINE"))
        assertTrue(runner.contains("AgenticCore.narrate(") && runner.contains("AgenticCore.siteFor("))
        assertTrue(File(root, "DkSettings.kt").readText().contains("Item(\"agentic\""))
        assertTrue(File(root, "backend/Plan.kt").readText().contains("AGENTIC(\"DK एजेंटिक मोड\", Level.BASIC)"))
    }
}
