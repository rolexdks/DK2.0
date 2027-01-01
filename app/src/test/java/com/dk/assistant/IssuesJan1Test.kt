package com.dk.assistant

import com.dk.assistant.agent.social.WaDelete
import com.dk.assistant.agentic.AgenticCore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1 जनवरी 2027: issue #777 (PickBox क्रैश) और #778 (Live session अटका / ViewGroup / दोनों मैसेज) */
class IssuesJan1Test {
    private fun src(rel: String): String =
        listOf(File("src/main/java/com/dk/assistant/$rel"), File("app/src/main/java/com/dk/assistant/$rel")).first { it.exists() }.readText()

    @Test fun pickBoxNoRemoveDuringDetach() {
        val s = src("ui/PickBox.kt")
        val det = s.substringAfter("override fun onViewDetachedFromWindow(v: View) {").substringBefore("\n            }")
        assertFalse("detach के बीच removeView नहीं", det.contains("dismiss()"))
        assertTrue(det.contains("later.post { dropLater(open) }"))
    }

    @Test fun zombieWaitsAfterBusy() {
        val end = 100_000L
        // phone_task 9s चला, अभी खत्म - बात पुरानी है पर Gemini को जवाब का समय
        assertFalse(LiveRecover.zombie(end + 9_500, end, 0L, end - 500, busy = false, speechMs = 800, words = true, busyUntil = end + 9_000))
        assertTrue(LiveRecover.zombie(end + 13_500, end, 0L, end - 500, busy = false, speechMs = 800, words = true, busyUntil = end + 9_000))
        // पुराना बर्ताव (busy कभी नहीं) वैसा ही
        assertTrue(LiveRecover.zombie(end + 4_000, end, 0L, end - 500, busy = false, speechMs = 800, words = true))
        assertTrue(src("GeminiLive.kt").contains("if (zBusy) zBusyAt = now"))
    }

    @Test fun noRawViewNames() {
        val tap = JSONObject().put("type", "click").put("id", 4)
        val l = AgenticCore.narrate(tap, "ViewGroup (4)", "OK clicked", female = true)!!
        assertFalse(l, l.contains("ViewGroup"))
        assertEquals("टैप कर रही हूँ।", l)
        val l2 = AgenticCore.narrate(tap, "android.widget.FrameLayout Search", "OK clicked")!!
        assertFalse(l2, l2.contains("FrameLayout"))
    }

    @Test fun deleteHowMany() {
        assertEquals(2, WaDelete.howMany("ठीक है दोनों मेस् डेलेट कर दो"))
        assertEquals(2, WaDelete.howMany("delete both messages"))
        assertEquals(2, WaDelete.howMany("दो मैसेज डिलीट करो"))
        assertEquals(3, WaDelete.howMany("last 3 messages delete"))
        assertEquals(1, WaDelete.howMany("हां मिटा दो"))
        assertEquals(1, WaDelete.howMany("मैसेज डिलीट कर दो"))
        assertEquals(2, WaDelete.ownerMany("और एक मैसेज भेज दो • ठीक है दोनों मेस् डेलेट कर दो • हां मिटा दो"))
        assertEquals(1, WaDelete.ownerMany("दो मैसेज भेज दो • हां मिटा दो"))
        assertTrue(WaDelete.isDelete("दोनों मैसेज डेलेट कर दो"))
    }
}
