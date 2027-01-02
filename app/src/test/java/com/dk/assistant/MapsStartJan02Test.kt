package com.dk.assistant

import com.dk.assistant.agentic.AgenticCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2 जनवरी 2027: Maps में Start दबे बिना "हो गया" नहीं + कार्ट की तीसरी कोशिश = ऐप बंद करके नए सिरे से */
class MapsStartJan02Test {
    private val maps = "com.google.android.apps.maps"

    @Test fun wantsStartOnlyForNavigation() {
        assertTrue(MapsStart.wantsStart("नासिक का रास्ता लगाओ"))
        assertTrue(MapsStart.wantsStart("मैप में पुणे के लिए नेविगेशन शुरू करो"))
        assertTrue(MapsStart.wantsStart("मुझे शिर्डी ले चलो"))
        assertTrue(MapsStart.wantsStart("navigate to Mumbai"))
        assertFalse("सिर्फ़ दिखाओ = पहले जैसा", MapsStart.wantsStart("नासिक का रास्ता दिखाओ"))
        assertFalse(MapsStart.wantsStart("पुणे कितनी दूर है"))
        assertTrue("दिखाओ + नेविगेशन = Start", MapsStart.wantsStart("नेविगेशन दिखाओ और शुरू करो"))
    }

    @Test fun navigatingNeedsNavScreen() {
        assertFalse("झलक में Start बटन = नेविगेशन नहीं", MapsStart.navigating("45 मिनट (32 km) शुरू करें"))
        assertTrue(MapsStart.navigating("Head north on MG Road Exit navigation Re-center"))
        assertTrue(MapsStart.navigating("नेविगेशन बंद करें  आवाज़ वाले निर्देश"))
    }

    @Test fun nextStep() {
        val preview = "45 min (32 km) Start"
        assertEquals(MapsStart.Step.NOT_MAPS, MapsStart.next("com.android.systemui", preview, listOf("Start"), false, false, 0))
        assertEquals(MapsStart.Step.TAP_START, MapsStart.next(maps, preview, listOf("Steps", "Start"), false, false, 0))
        assertEquals("दबा चुका = रुको", MapsStart.Step.WAIT, MapsStart.next(maps, preview, listOf("Start"), true, false, 3))
        assertEquals(MapsStart.Step.WAIT, MapsStart.next(maps, "Nashik", listOf("Directions"), false, false, 1))
        assertEquals(MapsStart.Step.TAP_DIRECTIONS, MapsStart.next(maps, "Nashik", listOf("Directions"), false, false, 4))
        assertEquals(MapsStart.Step.DONE, MapsStart.next(maps, "Exit navigation", listOf("Start"), true, false, 5))
        assertFalse("लंबा नाम Start नहीं", MapsStart.isStart("Start a new list"))
        assertTrue(MapsStart.isStart("शुरू करें"))
    }

    @Test fun judgeNeedsStartTapped() {
        val go = TaskQueue.Item("नासिक का रास्ता लगाओ", "maps")
        val preview = TaskChain.judge(go, TaskChain.Facts(pkg = maps, screen = "45 मिनट (32 km) शुरू करें"))
        assertEquals("Start दिखा पर दबा नहीं = FAIL (दोबारा)", TaskChain.Verdict.FAIL, preview.verdict)
        assertEquals(MapsStart.NOT_STARTED, preview.proof)
        assertEquals(TaskChain.Verdict.OK, TaskChain.judge(go, TaskChain.Facts(pkg = maps, screen = "Head north Exit navigation")).verdict)
        assertEquals(TaskChain.Verdict.UNKNOWN, TaskChain.judge(go, TaskChain.Facts(pkg = "com.android.systemui")).verdict)
        val view = TaskQueue.Item("नासिक का रास्ता दिखाओ", "maps")
        assertEquals(TaskChain.Verdict.OK, TaskChain.judge(view, TaskChain.Facts(pkg = maps, screen = "45 मिनट (32 km) शुरू करें")).verdict)
    }

    @Test fun cartThirdTryRestartsApp() {
        assertFalse(AgenticCore.restartTry(1))
        assertFalse(AgenticCore.restartTry(2))
        assertTrue(AgenticCore.restartTry(3))
        val w = AgenticCore.cartWay(3, "Horlicks Classic")
        assertTrue(w.contains("CLOSED and OPENED FRESH") && w.contains("Horlicks Classic"))
        assertTrue(w.contains("NOT in the cart") && w.contains("Do NOT repeat"))
    }
}
