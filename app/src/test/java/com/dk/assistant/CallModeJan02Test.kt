package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2 जनवरी 2027: Live कटे / बंद हो = DK का लगाया कॉल मोड अटका न रहे (दूसरी ऐप की कॉल / Bluetooth / असली कॉल को न छेड़े) */
class CallModeJan02Test {
    private val comm = 3   // AudioManager.MODE_IN_COMMUNICATION
    private val normal = 0

    @Test fun stuckOnlyWhenDkLeftIt() {
        assertTrue("DK ने लगाया, झंडा गिर गया = अटका", CallSpeakerRule.stuck(comm, touched = true, active = false, phoneCall = false, btBusy = false))
        assertFalse("अभी Live चालू = ठीक", CallSpeakerRule.stuck(comm, touched = true, active = true, phoneCall = false, btBusy = false))
        assertFalse("WhatsApp जैसी दूसरी ऐप की कॉल = न छेड़ो", CallSpeakerRule.stuck(comm, touched = false, active = false, phoneCall = false, btBusy = false))
        assertFalse("असली फ़ोन कॉल", CallSpeakerRule.stuck(comm, touched = true, active = false, phoneCall = true, btBusy = false))
        assertFalse("Bluetooth वाला इस्तेमाल", CallSpeakerRule.stuck(comm, touched = true, active = false, phoneCall = false, btBusy = true))
        assertFalse("पहले से normal", CallSpeakerRule.stuck(normal, touched = true, active = false, phoneCall = false, btBusy = false))
    }

    @Test fun timings() {
        assertTrue(CallSpeakerRule.DROP_RELEASE_MS in 1_000L..5_000L)
        assertEquals(1_500L, CallSpeakerRule.AFTER_END_CHECK_MS)
    }
}
