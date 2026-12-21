package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 21 दिसंबर 2026 (मालिक): कॉल चलते हुए दूसरी कॉल = DK चुप, कोई कॉल न कटे; एलान 2 बार; एलान के बीच "कॉल उठा लो" */
class CallWaitingDec21Test {
    private val W = CallWaitRules
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    @Test fun secondCallDuringCall_isWaiting() {
        assertTrue(W.waiting(W.OFFHOOK, W.RINGING, false))
        assertTrue("WhatsApp कॉल चल रही + SIM घंटी", W.waiting(W.IDLE, W.RINGING, true))
        assertFalse("आम घंटी", W.waiting(W.IDLE, W.RINGING, false))
        assertFalse(W.waiting(W.RINGING, W.OFFHOOK, false))
        assertTrue(W.stillWaiting(true, W.RINGING))
        assertFalse("यूज़र ने उठाई/काटी = waiting ख़त्म", W.stillWaiting(true, W.OFFHOOK))
        assertFalse(W.stillWaiting(true, W.IDLE))
    }

    @Test fun waitingWiredInCallManager() {
        val s = src("CallManager.kt")
        assertTrue(s.contains("(state == TelephonyManager.CALL_STATE_RINGING && !waiting)"))
        assertTrue(s.contains("|| waiting ||"))
        // waiting = एलान / ड्राइविंग मोड का काटना कुछ नहीं (onRinging से पहले लौटना)
        assertTrue(s.indexOf("if (wait) {") in 0 until s.indexOf("DrivingMode.onRinging"))
    }

    @Test fun announceTwiceOnly() {
        assertEquals(2, W.ANNOUNCE_TIMES)
        assertTrue(W.announceAgain(ringing = true, pending = true, silenced = false, inCall = false, userSpeaking = false))
        assertFalse(W.announceAgain(ringing = false, pending = true, silenced = false, inCall = false, userSpeaking = false))
        assertFalse("उठ गई", W.announceAgain(ringing = true, pending = false, silenced = false, inCall = false, userSpeaking = false))
        assertFalse("चुप कहा", W.announceAgain(ringing = true, pending = true, silenced = true, inCall = false, userSpeaking = false))
        assertFalse("यूज़र बोल रहा", W.announceAgain(ringing = true, pending = true, silenced = false, inCall = false, userSpeaking = true))
        val c = src("DKAccessibilityCalls.kt")
        assertTrue(c.contains("scope.launch { announceSecond(msg, whoNote) }"))
        assertTrue(c.contains("VolumeKeep.raiseForCall(this)"))
    }

    @Test fun callPickWorksWhileDkSpeaks() {
        val names = listOf("डीके")
        assertEquals(CallReply.ANSWER, CallReply.barge("कॉल उठा लो", names))
        assertEquals(CallReply.ANSWER, CallReply.barge("फोन उठा लो", names))
        assertEquals(CallReply.ANSWER, CallReply.barge("call utha lo", names))
        assertEquals(CallReply.ANSWER_SPEAKER, CallReply.barge("कॉल उठा के स्पीकर पर डाल दो", names))
        // गूँज / अकेला टुकड़ा = पहले जैसा कुछ नहीं
        assertNull(CallReply.barge("बॉस, राहुल का कॉल आ रहा है। उठाऊँ या काट दूँ?", names))
        assertNull(CallReply.barge("उठा लो", names))
        assertNull(CallReply.barge("कॉल मत उठाओ", names))
    }
}
