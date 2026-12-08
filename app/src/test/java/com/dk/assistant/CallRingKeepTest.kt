package com.dk.assistant

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 8 दिसंबर 2026 (मालिक): "मैं कुछ नहीं बोलता फिर भी DK कहता है घंटी चुप कर दी. रिंगटोन बजता रहे; मैं बोलूँ तभी
 * घंटी कम हो, फिर 'DK कॉल उठाओ' = उठाओ, 'DK कॉल काटो' (या गलत सुना) = सिर्फ़ घंटी चुप. बिना बोले कुछ नहीं."
 */
class CallRingKeepTest {
    private fun src(n: String): String {
        val f = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }
        return f.readText()
    }
    private val names = listOf("डीके")
    private val announce = "बॉस, राहुल का कॉल आ रहा है। उठाऊँ या काट दूँ?"

    @Test fun ringerNotLoweredWhenCallArrives() {
        val calls = src("DKAccessibilityCalls.kt")
        val body = calls.substringAfter("callPending = true").substringBefore("DKState.reply(msg)")
        assertFalse("कॉल आते ही (बिना बोले) घंटी धीमी नहीं", body.contains("calls.quietRinger("))
        assertTrue("कॉल ख़त्म = पुरानी आवाज़", calls.contains("calls.restoreRinger()"))
    }

    @Test fun announcementEchoIsNotUserSpeech() {
        // DK के एलान के टुकड़े (माइक में लौटी गूँज) = यूज़र की बात नहीं
        for (t in listOf(announce, "काट दूँ", "या काट दूँ", "उठाऊँ", "काट दूं?", CallReply.SILENCED_SAY, "घंटी चुप कर दी")) {
            assertTrue(t, CallReply.selfEcho(t))
            assertFalse(t, CallReply.userSpoke(t, names))
            assertFalse(t, CallReply.clearCut(t))
            assertNull(t, CallReply.instant(t, final = true, dkTalking = false, names = names))
            assertNull(t, CallReply.ringAct(t))
            assertFalse(t, CallEarRules.duck(t, false, names))
            assertFalse(t, CallEarRules.full(t, false, names))
        }
    }

    @Test fun noiseDoesNotSilenceOrDuck() {
        // घंटी के शोर से बने बेमतलब / छोटे शब्द = घंटी पूरी बजे, चुप नहीं
        for (t in listOf("ना", "नहीं", "no", "हम्म", "अ", "the", "आ")) {
            assertFalse(t, CallReply.clearCut(t))
            assertFalse(t, CallReply.instant(t, final = true, dkTalking = false, names = names) == CallReply.REJECT)
            assertFalse(t, CallReply.ringAct(t) == CallReply.REJECT)
        }
        for (t in listOf("हम्म", "अ", "the", "आ", "")) assertFalse(t, CallEarRules.duck(t, false, names))
    }

    @Test fun answerStillInstant() {
        assertEquals(CallReply.ANSWER, CallReply.instant("डीके कॉल उठाओ", final = false, dkTalking = false, names = names))
        assertEquals(CallReply.ANSWER, CallReply.instant("डीके कॉल उठाओ", final = false, dkTalking = true, names = names))
        assertEquals(CallReply.ANSWER, CallReply.ringAct("डीके कॉल उठा लो"))
        assertTrue(CallEarRules.duck("डीके कॉल उठाओ", false, names))
        assertTrue(CallEarRules.duck("डीके", true, names))
    }

    @Test fun clearCutOnlySilences() {
        for (t in listOf("डीके कॉल काटो", "डीके कॉल काट दो", "कॉल कट करो", "मत उठाओ", "घंटी चुप करो", "साइलेंट कर दो", "cut karo")) {
            assertTrue(t, CallReply.clearCut(t))
            assertTrue(t, CallReply.userSpoke(t, names))
        }
        assertEquals(CallReply.REJECT, CallReply.instant("डीके कॉल काटो", final = true, dkTalking = false, names = names))
        assertEquals(CallReply.REJECT, CallReply.ringAct("डीके कॉल काट दो"))
        // घंटी के समय "काटो" = सिर्फ़ घंटी चुप (कॉल नहीं कटती) - पुराना नियम वैसा ही
        assertTrue(src("DKAccessibilityService.kt").contains("CallReply.REJECT -> if (ringingOnly()) silenceByVoice(\"Live\") else endCall()"))
    }

    @Test fun echoWindowAfterDkSpeaks() {
        assertTrue(CallEarRules.dkTalking(true, 0L, 1_000L))
        assertTrue(CallEarRules.dkTalking(false, 10_000L, 10_000L + CallEarRules.ECHO_MS - 1))
        assertFalse(CallEarRules.dkTalking(false, 10_000L, 10_000L + CallEarRules.ECHO_MS))
        assertFalse(CallEarRules.dkTalking(false, 0L, 99_999L))
        // गूँज की खिड़की में बिना DK नाम की बात = घंटी धीमी नहीं
        assertFalse(CallEarRules.duck("कॉल उठाओ", true, names))
    }

    @Test fun liveCannotSilenceOnItsOwn() {
        assertTrue(CallEarRules.liveSilenceBlocked(CallReply.REJECT, "Gemini", true, ""))
        assertTrue(CallEarRules.liveSilenceBlocked(CallReply.SILENCE, "Gemini", true, "हम्म"))
        assertTrue(CallEarRules.liveSilenceBlocked(CallReply.REJECT, "Gemini", true, announce))
        assertFalse(CallEarRules.liveSilenceBlocked(CallReply.REJECT, "Gemini", true, "डीके कॉल काटो"))
        assertFalse(CallEarRules.liveSilenceBlocked(CallReply.ANSWER, "Gemini", true, ""))
        assertFalse("कॉल उठ चुकी = पहले जैसा", CallEarRules.liveSilenceBlocked(CallReply.REJECT, "Gemini", false, ""))
        assertFalse(CallReply.liveNote("राहुल").contains("if unsure, use silence"))
        assertTrue(CallReply.liveNote("राहुल").contains("never silence or cut on your own"))
    }
}
