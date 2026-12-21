package com.dk.assistant

import org.junit.Assert.*
import org.junit.Test

class CoderSpeedTest {
    private val small = listOf("val a = 1\nval b = 2" to "val a = 1\nval b = 3")

    @Test fun changedCountsOnlyRealLines() {
        assertEquals(2, CoderSpeed.changed("a\nb\nc", "a\nB\nc"))
        assertEquals(1, CoderSpeed.changed("a", "a\nnew"))
        assertEquals(0, CoderSpeed.changed("  a\n", "a"))
    }

    @Test fun clockReportsWhereTimeWent() {
        var t = 0L
        val c = CoderSpeed.Clock { t }
        val a = c.start(); t += 90_000; assertEquals(90_000, c.done(a))
        val b = c.start(); t += 30_000; c.done(b)
        c.reviewSkipped(); c.briefSkipped(); t += 60_000
        assertEquals(2, c.calls)
        val r = c.report()
        assertTrue(r, r.contains("कुल 3 मिनट 0s"))
        assertTrue(r, r.contains("AI के जवाब 2 मिनट 0s (2 कॉल, सबसे लंबी 90s)"))
        assertTrue(r, r.contains("इंतज़ार 1 मिनट 0s"))
        assertTrue(r, r.contains("बचाई कॉल: 2"))
    }

    @Test fun slowNoteOnlyForSlowCalls() {
        assertNull(CoderSpeed.slowNote("कोडर", 5_000))
        assertTrue(CoderSpeed.slowNote("कोडर", 75_000)!!.contains("75s"))
    }
}
