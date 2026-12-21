package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 21 दिसंबर 2026 (मालिक): "जब तक यूज़र न बोले कॉल उठाने को, तब तक DK कॉल न उठाए" */
class CallNoAutoAnswerDec21Test {
    @Test fun geminiCannotAnswerOnItsOwn() {
        for (h in listOf("", "हम्म", "हा", "जी", "अ", "the", "राहुल का कॉल आ रहा है, उठाऊँ या काट दूँ?", "मत उठाओ")) {
            assertTrue(h, CallEarRules.liveAnswerBlocked(CallReply.ANSWER, "Gemini", true, h))
            assertTrue(h, CallEarRules.liveAnswerBlocked(CallReply.ANSWER_SPEAKER, "Gemini", true, h))
        }
    }

    @Test fun userClearWordsStillAnswer() {
        for (h in listOf("डीके कॉल उठा लो", "उठा लो", "हाँ", "pick up the call", "रिसीव करो", "स्पीकर पर डाल दो", "मत काटो, उठा लो")) {
            assertTrue(h, CallReply.clearPick(h))
            assertFalse(h, CallEarRules.liveAnswerBlocked(CallReply.ANSWER, "Gemini", true, h))
        }
    }

    @Test fun phoneOwnPathOnlyBlocksGemini_andInCallUnchanged() {
        assertFalse(CallEarRules.liveAnswerBlocked(CallReply.ANSWER, "फ़ोन ने सुना: \"उठा लो\"", true, ""))
        assertFalse("कॉल उठ चुकी = रोक नहीं", CallEarRules.liveAnswerBlocked(CallReply.SPEAKER_ON, "Gemini", false, ""))
        assertFalse(CallEarRules.liveAnswerBlocked(CallReply.REJECT, "Gemini", true, ""))
    }

    @Test fun noiseWordsDoNotAnswer() {
        for (h in listOf("हम्म", "हा", "जी", "han")) assertNull(h, CallReply.parse(h))
        assertEquals(CallReply.ANSWER, CallReply.parse("हाँ"))
        assertEquals(CallReply.ANSWER, CallReply.parse("जी हाँ"))
    }
}
