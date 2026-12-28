package com.dk.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 28 दिसंबर 2026 (GitHub issue #763): "session अटका" के बाद 20s में न जुड़ना = बातचीत बंद; दो बार "सब रोको" = DK की आवाज़ कटी */
class LiveReconnectDec28Test {
    private fun src(p: String) = File("src/main/java/com/dk/assistant/$p").readText()

    @Test fun stuckResumeRetriesFreshOnce() {
        assertTrue(LiveRecover.freshRetry(hadHandle = true, alreadyTried = false))
        assertFalse(LiveRecover.freshRetry(hadHandle = true, alreadyTried = true))      // एक ही बार (चक्कर नहीं)
        assertFalse(LiveRecover.freshRetry(hadHandle = false, alreadyTried = false))    // नई बातचीत भी न जुड़ी = पहले जैसा साफ़ कारण
        val s = src("GeminiLive.kt")
        val i = s.indexOf("cancelRace(rc, \"20s में नहीं जुड़ा\")")
        val j = s.indexOf("LiveRecover.freshRetry(handle != null, freshTried)")
        val k = s.indexOf("throw Fatal(\"धीमा नेट")
        assertTrue(i in 1 until j && j < k)                                               // बंद करने से पहले नई बातचीत
    }

    @Test fun secondStopAllDoesNotCutVoice() {
        val t = 1_000_000L
        assertTrue(StopAll.again(t, t + 5_000, busy = false))
        assertFalse(StopAll.again(t, t + 5_000, busy = true))                            // नया काम चल रहा = फिर रोको
        assertFalse(StopAll.again(t, t + StopAll.AGAIN_MS + 1, busy = false))
        assertFalse(StopAll.again(0L, t, busy = false))
        assertTrue(src("GeminiLiveQueue.kt").contains("StopAll.again(StopAll.stoppedAt, System.currentTimeMillis(), StopAll.busy(svc))"))
        assertTrue(src("StopAll.kt").contains("if (DKState.live) DKState.set(Mode.LISTENING)"))
    }
}
