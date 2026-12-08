package com.dk.assistant.fx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 8 दिसंबर 2026 (मालिक): चारों ओर पूरा रंग + दो सफ़ेद पट्टियाँ आमने-सामने, एक-दूसरे के पीछे चलतीं */
class EdgeGlowSparkTest {
    private fun alpha(c: Int) = (c ushr 24) and 0xFF

    @Test fun twoWhiteSparksExactlyOpposite() {
        val (c, p) = EdgeGlowRules.sparkStops()
        assertEquals(c.size, p.size)
        for (i in 1 until p.size) assertTrue("क्रम बढ़ता", p[i] >= p[i - 1])
        assertEquals(0f, p.first(), 0f); assertEquals(1f, p.last(), 0f)
        for (x in c) assertEquals("सफ़ेद", 0xFFFFFF, x and 0xFFFFFF)
        val heads = p.indices.filter { alpha(c[it]) == 255 }.map { p[it] }
        assertTrue(heads.contains(0.5f) && heads.contains(1f))
        // बीच का बड़ा हिस्सा पारदर्शी = नीचे का पूरा रंग दिखे
        val mid = p.indices.filter { p[it] in 0.05f..0.4f }
        assertTrue(mid.all { alpha(c[it]) == 0 })
    }

    @Test fun tailFadesBehindHead() {
        val (c, p) = EdgeGlowRules.sparkStops()
        val tail = p.indices.filter { p[it] > 0.5f - EdgeGlowRules.SPARK_LEN && p[it] <= 0.5f }
        for (i in 1 until tail.size) assertTrue(alpha(c[tail[i]]) >= alpha(c[tail[i - 1]]))
    }

    @Test fun viewDrawsFullRingPlusSparks() {
        val v = listOf(File("src/main/java/com/dk/assistant/fx/EdgeGlowView.kt"), File("app/src/main/java/com/dk/assistant/fx/EdgeGlowView.kt")).first { it.exists() }.readText()
        assertTrue(v.contains("EdgeGlowRules.sparkStops()"))
        assertTrue(v.contains("a * EdgeGlowRules.RING_FULL"))
        assertTrue(EdgeGlowRules.RING_FULL in 0.4f..0.95f)
    }
}
