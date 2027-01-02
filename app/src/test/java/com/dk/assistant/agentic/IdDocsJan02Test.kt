package com.dk.assistant.agentic

import com.dk.assistant.agent.master.MasterRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 2 जनवरी 2027 (मालिक): "आधार कार्ड डाउनलोड नहीं करती. सिर्फ़ बैंक वाले काम / OTP के लिए मना करे. आधार, पैन ऑफ़िशियल वेबसाइट से
 * डाउनलोड करे; OTP इसी फ़ोन में आए तो खुद भरे, नहीं तो पूछे 'OTP क्या है'; पैन का नंबर दिया = नंबर से डाउनलोड".
 */
class IdDocsJan02Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    @Test fun detectsDownload() {
        assertEquals(IdDocs.Doc.AADHAAR, IdDocs.asks("मेरा आधार कार्ड डाउनलोड कर दो 1234 5678 9012"))
        assertEquals(IdDocs.Doc.AADHAAR, IdDocs.asks("download my aadhaar card"))
        assertEquals(IdDocs.Doc.PAN, IdDocs.asks("पैन कार्ड डाउनलोड करके दो ABCDE1234F"))
        assertEquals(IdDocs.Doc.PAN, IdDocs.asks("e-pan download karo"))
        assertNull("बैंक = मना", IdDocs.asks("आधार से बैंक खाता लिंक करके डाउनलोड करो"))
        assertNull("भेजना = डाउनलोड नहीं", IdDocs.asks("मेरा आधार नंबर राहुल को भेज दो"))
        assertNull(IdDocs.asks("आधार क्या होता है"))
    }

    @Test fun numbersAndSites() {
        assertTrue(IdDocs.hasAadhaarNo("आधार 1234 5678 9012"))
        assertFalse(IdDocs.hasAadhaarNo("आधार कार्ड डाउनलोड करो"))
        assertTrue(IdDocs.hasPanNo("pan abcde1234f"))
        assertTrue(IdDocs.hasMobile("मोबाइल 98765 43210"))
        assertEquals(IdDocs.PAN_PROTEAN, IdDocs.startUrl(IdDocs.Doc.PAN, "पैन ABCDE1234F डाउनलोड"))
        assertEquals(IdDocs.PAN_URL, IdDocs.startUrl(IdDocs.Doc.PAN, "पैन कार्ड डाउनलोड आधार 123456789012"))
        assertTrue(IdDocs.official("https://myaadhaar.uidai.gov.in/genricDownloadAadhaar"))
        assertTrue(IdDocs.official("https://eportal.incometax.gov.in/iec/foservices/"))
        assertFalse(IdDocs.official("https://uidai.gov.in.fake-site.com/"))
        assertFalse(IdDocs.official("https://aadhaar-download-free.in/"))
        assertEquals("आधार कार्ड डाउनलोड करने के लिए अपना 12 अंकों का आधार नंबर बोलिए।", IdDocs.missing(IdDocs.Doc.AADHAAR, "आधार डाउनलोड करो"))
        assertNull(IdDocs.missing(IdDocs.Doc.AADHAAR, "आधार डाउनलोड करो 123456789012"))
    }

    @Test fun noteAllowsButBankStays() {
        val n = IdDocs.note(IdDocs.Doc.AADHAAR, "आधार डाउनलोड 123456789012")
        assertTrue(n.contains("do NOT refuse") && n.contains("fill_otp") && n.contains("OTP क्या है") && n.contains("never"))
        assertFalse("नोट में नंबर नहीं", n.contains("123456789012"))
        assertEquals(OtpRule.Fill.NEVER, OtpRule.decide("Enter OTP sent by your bank", "", true))
        assertEquals(OtpRule.Fill.AUTO, OtpRule.decide("Download Aadhaar\nEnter OTP", "com.android.chrome", false))
        assertTrue(IdDocs.ASK_OTP.contains("OTP क्या है"))
    }

    @Test fun masterNoLongerBlocks() {
        assertFalse(MasterRules.sharesSecret("मेरा आधार कार्ड डाउनलोड करके दे दो"))
        assertTrue(MasterRules.sharesSecret("मेरा OTP उसको भेज दो"))
        assertTrue(MasterRules.sharesSecret("मेरा आधार नंबर राहुल को भेज दो"))
    }

    @Test fun maskForLogs() {
        val m = IdDocs.mask("आधार 1234 5678 9012 पैन ABCDE1234F डाउनलोड")
        assertFalse(m.contains("5678") || m.contains("ABCDE1234F"))
        assertTrue(m.contains("डाउनलोड"))
    }

    @Test fun wired() {
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("IdDocs.asks(goal)") && r.contains("IdDocs.note(d, goal)") && r.contains("IdDocs.ASK_OTP") && r.contains("IdDocs.mask(goal)"))
        assertTrue(src("agentic/AgenticCore.kt").contains("IdDocs.LIVE"))
        assertTrue(src("agent/master/DkMaster.kt").contains("IdDocs.mask(req)"))
    }
}
