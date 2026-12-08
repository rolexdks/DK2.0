package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 8 दिसंबर 2026 (मालिक): कोडिंग एजेंट - चुनी कंपनी पहले; उसके सब मॉडल / keys फेल (limit खत्म, key गलत, सर्वर, नेट) =
 * काम बीच में न रुके, तुरंत अगली कंपनी (जिसकी key भरी है) का मॉडल, और बटन पर वही दिखे.
 */
class CoderHopTest {

    @Test fun orderChosenFirstThenOnlyReadyCompanies() {
        val ready = setOf("groq", "zai", CoderPick.CUSTOM)
        assertEquals(listOf("gemini", "groq", "zai", CoderPick.CUSTOM), CoderHop.order("gemini", CoderPick.ALL_COMPANIES) { it in ready })
        assertEquals(listOf("zai", "groq", CoderPick.CUSTOM), CoderHop.order("zai", CoderPick.ALL_COMPANIES) { it in ready })
        assertEquals(listOf("nvidia"), CoderHop.order("nvidia", CoderPick.ALL_COMPANIES) { false })
    }

    @Test fun firstWorkingCompanyWins() {
        val tried = mutableListOf<Int>()
        val (i, r) = CoderHop.attempt(3, 0, { n -> tried.add(n); if (n == 0) throw AiException(429, "limit") else "ok $n" })
        assertEquals(1, i); assertEquals("ok 1", r); assertEquals(listOf(0, 1), tried)
        // पहले से बदली कंपनी (active = 2) से शुरू, फिर घूमकर बाकी
        val t2 = mutableListOf<Int>()
        val (j, _) = CoderHop.attempt(3, 2, { n -> t2.add(n); if (n != 1) throw java.net.SocketTimeoutException("t") else "x" })
        assertEquals(1, j); assertEquals(listOf(2, 0, 1), t2)
    }

    @Test fun allFailClearMessage() {
        try {
            CoderHop.attempt(2, 0, { n -> throw AiException(if (n == 0) 429 else 401, "e$n") })
            fail("throw होना था")
        } catch (e: AiException) {
            assertTrue(e.message!!.contains(CoderHop.ALL_FAILED))
            assertTrue(e.message!!.contains("limit खत्म") && e.message!!.contains("key गलत"))
        }
        // एक ही कंपनी = वही असली गलती (पहले जैसा)
        try { CoderHop.attempt(1, 0, { throw AiException(404, "gone") }); fail() } catch (e: AiException) { assertEquals("gone", e.message) }
    }

    @Test fun reasonsAndText() {
        assertEquals("limit खत्म", CoderHop.reason(AiException(429, "x")))
        assertEquals("सर्वर नहीं चल रहा", CoderHop.reason(AiException(503, "x")))
        assertTrue(CoderHop.reason(java.net.SocketTimeoutException("t")).contains("timeout"))
        assertEquals("नेट की दिक्कत", CoderHop.reason(java.io.IOException("net")))
        val t = CoderHop.text("gemini", "groq", "openai/gpt-oss-120b", "limit खत्म")
        assertTrue(t.contains("Gemini") && t.contains("Groq") && t.contains("gpt-oss-120b") && t.contains("limit खत्म") && t.contains("जारी"))
        assertFalse(t.contains("()"))
    }
}
