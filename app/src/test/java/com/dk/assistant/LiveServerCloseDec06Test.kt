package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** दिसंबर 2026 (DKI-406DD9): Google का अपना कटाव (1011/1008/1001) = 1 सेकंड में फिर; लंबी चुप्पी में connection ज़िंदा */
class LiveServerCloseDec06Test {
    @Test fun serverCloseCodes_notNetwork() {
        assertTrue(LiveStay.serverClosed(1011))
        assertTrue(LiveStay.serverClosed(1008))
        assertTrue(LiveStay.serverClosed(1001))
        assertFalse(LiveStay.serverClosed(0))       // ConnectException = नेट
        assertFalse(LiveStay.serverClosed(1006))    // अचानक कटा = नेट
        assertFalse(LiveStay.serverClosed(1007))    // गलत संदेश/key - पुराना रास्ता
        assertFalse(LiveStay.serverClosed(1000))
    }

    @Test fun serverBackoff_withinOneSecond_thenSlowsDown() {
        assertEquals(listOf(250L, 500L, 1_000L, 1_000L, 1_000L), (1..5).map { LiveStay.serverBackoffMs(it, 0.0) })
        assertTrue((1..LiveStay.SERVER_FAST_DROPS).all { LiveStay.serverBackoffMs(it, 1.0) <= 1_000L })
        // लगातार बहुत बार = चक्कर नहीं, पुराना धीमा इंतज़ार
        assertEquals(LiveStay.backoffMs(1, 0.0), LiveStay.serverBackoffMs(LiveStay.SERVER_FAST_DROPS + 1, 0.0))
        // लॉग वाला केस: तीसरा 1011 (#3) पहले 4520 ms, अब 1 सेकंड
        assertTrue(LiveStay.serverBackoffMs(3, 1.0) <= 1_000L)
    }

    @Test fun reconnectLoop_usesServerBackoff_andNoWeakNetForServerClose() {
        val g = LiveSrc.all()
        assertTrue(g.contains("val srvDrop = !goAwayDrop && lasted < 20_000 && LiveStay.serverClosed(code)"))
        assertTrue(g.contains("else if (srvDrop) serverDrops++ else quickDrops++"))
        assertTrue(g.contains("val wait = LiveStay.backoffMs(quickDrops).let { if (srvDrop) LiveStay.serverBackoffMs(serverDrops) else it }"))
        assertTrue(g.contains("LiveSpare.waitAfterSwitch(seamless, wait)"))
    }

    @Test fun silenceGate_keepAlive_sendsOneChunkEvery10s() {
        val g = SilenceStreamGate(chunkMs = 40, keepMs = 1000)
        g.onReal()
        val acts = (1..(25 + 500)).map { g.onSilence() }           // 1s भेजो + 20s चुप्पी
        val after = acts.drop(25)
        assertEquals(2, after.count { it == SilenceStreamGate.Action.SEND })   // हर 10s पर एक
        assertEquals(SilenceStreamGate.Action.SEND, after[249])
        assertTrue(after.none { it == SilenceStreamGate.Action.SEND_THEN_END })
        assertTrue(g.paused)                                          // upload अब भी रुका माना जाता है
        // बंद भी हो सकता है
        val off = SilenceStreamGate(chunkMs = 40, keepMs = 1000, keepAliveMs = 0)
        assertTrue((1..600).map { off.onSilence() }.drop(25).all { it == SilenceStreamGate.Action.SKIP })
    }
}
