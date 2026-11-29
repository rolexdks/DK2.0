package com.dk.assistant

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 29 नवंबर 2026 (मालिक): चैट पहले अपनी key से; न चले = तुरंत DK सर्वर, कुछ देर बाद अपनी key फिर (सीढ़ी) */
class OwnKeyRestTest {
    private val gem = Provider("gemini", "Gemini", true, "", "", "gemini-2.5-flash", false, "")
    private fun all(vararg codes: Int) = AllFailedException(codes.map { gem to AiException(it, "x") })

    @After fun reset() = OwnKeyRest.clear()

    @Test fun kinds() {
        assertEquals(OwnKeyRest.Kind.MINUTE, OwnKeyRest.kindOf(AiException(429, "rate")))
        assertEquals(OwnKeyRest.Kind.DAILY, OwnKeyRest.kindOf(AiException(429, "Quota exceeded for metric requests per day")))
        assertEquals(OwnKeyRest.Kind.KEY, OwnKeyRest.kindOf(AiException(403, "denied")))
        assertEquals(OwnKeyRest.Kind.MODEL, OwnKeyRest.kindOf(AiException(404, "no model")))
        assertEquals(OwnKeyRest.Kind.SERVER, OwnKeyRest.kindOf(AiException(503, "busy")))
        assertEquals(OwnKeyRest.Kind.MINUTE, OwnKeyRest.kindOf(all(429, 403)))       // सबसे हल्की
        // key ही नहीं / नेट / रुकावट = कोई रोक नहीं
        assertNull(OwnKeyRest.kindOf(AiException(-1, "NO_KEY")))
        assertNull(OwnKeyRest.kindOf(java.net.UnknownHostException("x")))
        assertNull(OwnKeyRest.kindOf(AllFailedException(listOf(gem to java.net.SocketTimeoutException("t")))))
        assertNull(OwnKeyRest.kindOf(null))
    }

    @Test fun ladderThenOwnKeyAgain() {
        val now = 1_000_000_000L
        assertFalse(OwnKeyRest.resting(now))
        assertEquals(2 * 60_000L, OwnKeyRest.fail(AiException(429, "rate"), now))
        assertTrue("2 मिनट सीधे सर्वर", OwnKeyRest.resting(now + 60_000L))
        assertFalse("फिर अपनी key", OwnKeyRest.resting(now + 2 * 60_000L + 1))
        // फिर फ़ेल = ज़्यादा देर (5, 10, 20, 30, 30)
        val t = now + 3 * 60_000L
        assertEquals(5 * 60_000L, OwnKeyRest.fail(AiException(429, "rate"), t))
        assertEquals(10 * 60_000L, OwnKeyRest.fail(AiException(429, "rate"), t))
        assertEquals(20 * 60_000L, OwnKeyRest.fail(AiException(429, "rate"), t))
        assertEquals(30 * 60_000L, OwnKeyRest.fail(AiException(429, "rate"), t))
        assertEquals(30 * 60_000L, OwnKeyRest.fail(AiException(429, "rate"), t))
        // अपनी key चल गई = सब साफ़, अगली बार फिर 2 मिनट
        OwnKeyRest.ok()
        assertFalse(OwnKeyRest.resting(t))
        assertEquals(2 * 60_000L, OwnKeyRest.fail(AiException(429, "rate"), t))
    }

    @Test fun dailyCappedAndOthers() {
        val now = 5_000_000L
        assertEquals(OwnKeyRest.DAILY_CAP_MS, OwnKeyRest.fail(AiException(429, "per day"), now, toReset = 20 * 3_600_000L))
        assertEquals(40 * 60_000L, OwnKeyRest.restMs(OwnKeyRest.Kind.DAILY, 0, 40 * 60_000L))
        assertEquals(15 * 60_000L, OwnKeyRest.restMs(OwnKeyRest.Kind.KEY, 3))
        assertEquals(60_000L, OwnKeyRest.restMs(OwnKeyRest.Kind.SERVER, 3))
        assertEquals(0L, OwnKeyRest.fail(java.io.IOException("net"), now))
    }
}
