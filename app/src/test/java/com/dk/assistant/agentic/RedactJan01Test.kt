package com.dk.assistant.agentic

import com.dk.assistant.agent.core.AppAgent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1 जनवरी 2027 (मालिक, एजेंटिक चरण 6): Aadhaar, PAN, OTP और खाते के अंक मॉडल को भेजने से पहले छिपाओ (screenshot में भी); log में कभी नहीं */
class RedactJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    @Test fun hidesAadhaarPanAccount() {
        val t = Redact.text("Name: Ravi\nPAN: ABCDE1234F\nAadhaar 1234 5678 9012\nA/c XX4521 debited\nIFSC SBIN0001234")
        assertFalse(t.contains("ABCDE1234F")); assertFalse(t.contains("9012")); assertFalse(t.contains("4521")); assertFalse(t.contains("0001234"))
        assertTrue(t.contains("Name: Ravi"))
        assertFalse(AppAgent.mask("PAN ABCDE1234F").contains("ABCDE1234F"))
        assertFalse(AppAgent.mask("आधार 1234 5678 9012").contains("5678"))
    }

    @Test fun keepsNormalText() {
        val s = "Chicken Biryani ₹249\n2 items\n30 min\nPincode 422001\nMy Account"
        assertEquals(s, Redact.text(s))
        assertEquals("step 3 took 1200 ms", Redact.log("step 3 took 1200 ms"))
    }

    @Test fun filledOtpHiddenEverywhereThenForgotten() {
        Redact.hide("739164", now = 0L)
        assertFalse(Redact.text("Code box: 739164", now = 1_000L).contains("739164"))
        assertFalse(Redact.log("typed 739164", now = 1_000L).contains("739164"))
        assertTrue(Redact.privateShot("Code box: 739164", now = 1_000L))
        assertTrue("थोड़ी देर बाद याद भी नहीं", Redact.text("Code box: 739164", now = 20 * 60_000L).contains("739164"))
        assertFalse(Redact.log("OTP 482913 aaya").contains("482913"))
    }

    @Test fun screenshotBlockedOnlyOnReallyPrivateScreens() {
        assertTrue(Redact.privateShot("Enter Aadhaar number"))
        assertTrue(Redact.privateShot("Enter OTP"))
        assertTrue(Redact.privateShot("PAN ABCDE1234F"))
        assertFalse(Redact.privateShot("My Account\nCards\nOrders\nBiryani ₹249"))
        assertTrue(AppAgent.privateScreen("Aadhaar 1234 5678 9012", false))
    }

    @Test fun logAndModelPathsUseRedact() {
        val d = src("DKLog.kt").substringAfter("fun d(msg: String)").substringBefore("fun caught(")
        assertTrue(d.contains("Redact.log(msg)"))
        assertTrue(src("agent/core/AppAgent.kt").contains("Redact.text(t)"))
        assertTrue(src("agent/core/AppAgent.kt").contains("Redact.privateShot(screen)"))
    }
}
