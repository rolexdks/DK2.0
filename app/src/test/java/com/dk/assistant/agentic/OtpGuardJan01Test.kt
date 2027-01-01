package com.dk.assistant.agentic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1 जनवरी 2027 (मालिक, एजेंटिक चरण 4): OTP सिर्फ़ अनुमति से, इसी काम के ऐप / साइट का, काम शुरू होने के बाद आया;
 * "बैंक या भुगतान वाला OTP कभी मत पढ़ो और मत भरो"; OTP मॉडल / log / कहीं नहीं; न मिले या शक = पूछो.
 */
class OtpGuardJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    private val t0 = 1_000_000_000L
    private val now = t0 + 60_000L
    private val sms = "com.google.android.apps.messaging"
    private val swiggy = "in.swiggy.android"
    private val brands = OtpGuard.brandWords(swiggy, "Swiggy", "swiggy pe login karo aur biryani order karo")

    @Test fun takesFreshOtpOfThisApp() {
        val p = OtpGuard.pick(listOf(OtpGuard.Note(sms, "AX-SWIGGY: 482913 is your OTP to login to Swiggy", t0 + 30_000)), t0, now, swiggy, brands)
        assertEquals("482913", p.code); assertEquals(OtpGuard.Why.OK, p.why)
        // ऐप की अपनी notification भी
        assertEquals("5521", OtpGuard.pick(listOf(OtpGuard.Note(swiggy, "Your code 5521", t0 + 5_000)), t0, now, swiggy, brands).code)
    }

    @Test fun neverOldOtp() {
        val p = OtpGuard.pick(listOf(OtpGuard.Note(sms, "482913 is your Swiggy OTP", t0 - 5_000)), t0, now, swiggy, brands)
        assertNull(p.code); assertEquals(OtpGuard.Why.OLD, p.why)
        // काम के बाद आया पर 10 मिनट से पुराना
        assertNull(OtpGuard.pick(listOf(OtpGuard.Note(sms, "482913 is your Swiggy OTP", t0 + 1_000)), t0, t0 + 11 * 60_000L, swiggy, brands).code)
    }

    @Test fun neverBankOrPaymentOtp() {
        for (t in listOf("123456 is OTP for txn of Rs 500 at Swiggy on HDFC card XX1234",
                "OTP 908172 for payment of ₹249 to Swiggy", "Your UPI PIN reset OTP is 4455 - Swiggy",
                "ICICI Bank: 772211 is the OTP for Swiggy")) {
            val p = OtpGuard.pick(listOf(OtpGuard.Note(sms, t, t0 + 10_000)), t0, now, swiggy, brands)
            assertNull(t, p.code); assertEquals(t, OtpGuard.Why.BANK, p.why)
        }
        // पेमेंट ऐप की notification
        assertNull(OtpGuard.pick(listOf(OtpGuard.Note("com.phonepe.app", "Swiggy verification code 3344", t0 + 10_000)), t0, now, swiggy, brands).code)
        assertTrue(OtpGuard.bank("Paytm: 1234 is your OTP"))
        assertFalse(OtpGuard.bank("482913 is your OTP to login to Swiggy"))
    }

    @Test fun neverOtherAppsOtp() {
        val p = OtpGuard.pick(listOf(OtpGuard.Note(sms, "Your Zomato login OTP is 5566", t0 + 10_000)), t0, now, swiggy, brands)
        assertNull(p.code); assertEquals(OtpGuard.Why.OTHER_APP, p.why)
        assertFalse("login / order / karo जैसे शब्द ऐप नहीं पहचानते", brands.contains("login") || brands.contains("order") || brands.contains("karo"))
        assertTrue(brands.contains("swiggy"))
    }

    @Test fun twoDifferentSourcesIsSuspicious() {
        val p = OtpGuard.pick(listOf(OtpGuard.Note(swiggy, "Swiggy OTP 1111", t0 + 10_000), OtpGuard.Note(sms, "Swiggy OTP 2222", t0 + 20_000)), t0, now, swiggy, brands)
        assertNull(p.code); assertEquals(OtpGuard.Why.SUSPICIOUS, p.why)
        // एक ही जगह से दोबारा भेजा = सबसे नया
        assertEquals("2222", OtpGuard.pick(listOf(OtpGuard.Note(sms, "Swiggy OTP 1111", t0 + 10_000), OtpGuard.Note(sms, "Swiggy OTP 2222", t0 + 20_000)), t0, now, swiggy, brands).code)
    }

    @Test fun askLinesNeverContainDigits() {
        for (w in OtpGuard.Why.values()) assertFalse(w.name, OtpGuard.askLine(w).any { it.isDigit() })
    }

    @Test fun runnerUsesGuardedOtpAndHidesIt() {
        val r = src("AgentRunner.kt")
        val fill = r.substringAfter("private suspend fun fillOtp(").substringBefore("@Volatile private var taskStartAt")
        assertTrue(fill.contains("AgenticMode.otpFor(svc, taskStartAt"))
        assertTrue(fill.contains("Redact.hide(code)") && fill.contains("Redact.hide(fill)"))
        assertTrue(fill.contains("OtpGuard.Why.BANK"))
        assertFalse("OTP कभी log में नहीं", fill.contains("DKLog.d(") || fill.contains("WorkLog"))
        assertFalse(src("agentic/AgenticMode.kt").contains("fun latestOtp("))
        assertTrue(r.contains("taskStartAt = System.currentTimeMillis()"))
    }
}
