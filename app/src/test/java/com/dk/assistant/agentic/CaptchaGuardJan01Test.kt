package com.dk.assistant.agentic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1 जनवरी 2027 (मालिक, चरण 5): कैप्चा कभी न पढ़ो, न हल करो, न बायपास करो; हाइलाइट करके "कैप्चा भरिए", भरते ही अपने-आप आगे */
class CaptchaGuardJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    private val empty = """
        [0] TextView "Login" @540,200
        [1] EditText "Mobile number" {click,edit} @540,400
        [2] ImageView (captcha image) @540,600
        [3] EditText "Enter captcha" {click,edit,focused} @540,700
        [4] Button "Submit" {click} @540,900
    """.trimIndent()

    @Test fun seesCaptchaAndWaitsForOwner() {
        assertTrue(CaptchaGuard.seen(empty))
        assertEquals(3, CaptchaGuard.fieldId(empty))
        assertTrue(CaptchaGuard.pending(empty))
        val filled = empty.replace("[3] EditText \"Enter captcha\"", "[3] EditText \"xK7pQ\" (Enter captcha)")
        assertFalse("मालिक ने भर दिया = आगे", CaptchaGuard.pending(filled))
        assertFalse(CaptchaGuard.pending("[0] TextView \"Welcome Ravi\" @1,1"))
    }

    @Test fun robotCheckbox() {
        val s = "[0] CheckBox \"I'm not a robot\" {click} @100,100\n[1] Button \"Login\" {click} @100,300"
        assertTrue(CaptchaGuard.pending(s))
        assertEquals(0, CaptchaGuard.fieldId(s))
        assertFalse(CaptchaGuard.pending(s.replace("{click}", "{click,checked}")))
    }

    @Test fun passiveRecaptchaNoticeIsNotACaptcha() {
        assertFalse(CaptchaGuard.seen("[0] EditText \"Email\" {edit} @1,1\n[1] TextView \"This site is protected by reCAPTCHA and the Google Privacy Policy\" @1,2"))
    }

    @Test fun linesNeverSolveIt() {
        assertTrue(CaptchaGuard.ASK.startsWith("कैप्चा भरिए"))
        assertTrue(CaptchaGuard.NOTE.contains("NEVER read, type into, change or solve a captcha"))
    }

    @Test fun runnerStopsForCaptchaAndSendsNoImage() {
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("CaptchaGuard.pending(screen.text)"))
        assertTrue(r.contains("if (!captchaWait(screen.text)) return"))
        assertTrue(r.contains("!com.dk.assistant.agentic.CaptchaGuard.seen(screen.text)) shot = svc.screenshotBase64()"))
        val w = r.substringAfter("private suspend fun captchaWait(").substringBefore("private suspend fun sayFailed(")
        assertFalse("कैप्चा DK कभी नहीं भरता", w.contains("\"type\"") || w.contains("typeText") || w.contains("ACTION_SET_TEXT") || w.contains("ACTION_CLICK"))
        assertTrue(w.contains("TapCursor.point("))
    }
}
