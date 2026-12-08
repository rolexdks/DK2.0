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

    // 8 दिसंबर 2026 (दोपहर, मालिक: "रंग पूरा रहे, एकदम पतला है - थोड़ा चौड़ा, अच्छा दिखे")
    @Test fun colourStaysFullEvenWhenDkIsIdle() {
        // Live में खाली बैठे (READY) भी रंग की तेज़ी पहले (~24%) से कहीं ज़्यादा
        val ready = EdgeGlowRules.ringLevel(EdgeGlowRules.brightness(EdgeGlowRules.Look.READY, 0f, -1f, 0f, false)) *
            EdgeGlowRules.userLevel(EdgeGlowRules.intensityFactor(EdgeGlowRules.INTENSITY_DEF)) * EdgeGlowRules.RING_FULL
        assertTrue("रंग फीका नहीं: $ready", ready > 0.6f)
        assertTrue(EdgeGlowRules.ringLevel(0f) >= EdgeGlowRules.RING_MIN)
        assertEquals(1f, EdgeGlowRules.ringLevel(1f), 1e-4f)
        // सबसे कम user तेज़ी (30%) पर भी रंग साफ़
        assertTrue(EdgeGlowRules.userLevel(EdgeGlowRules.intensityFactor(0)) >= 0.6f)
    }

    @Test fun glowIsWiderAndSoft() {
        val r = EdgeGlowRules.RING_LAYERS
        assertTrue("बाहर की चमक चौड़ी (पहले 30 dp)", r.first()[0] >= 44f)
        assertTrue("बीच की तेज़ रेखा मोटी (पहले 1.8 dp)", r.last()[0] >= 3f)
        assertEquals(1f, r.last()[1], 0f)
        for (i in 1 until r.size) {
            assertTrue("बाहर से अंदर पतली होती", r[i][0] < r[i - 1][0])
            assertTrue("बाहर से अंदर तेज़ होती", r[i][1] > r[i - 1][1])
            // नरम: पास की दो परतों की चौड़ाई में बड़ा उछाल नहीं (पट्टी जैसा किनारा नहीं)
            assertTrue("नरम ${r[i - 1][0]} -> ${r[i][0]}", r[i - 1][0] - r[i][0] < 10f)
        }
        val s = EdgeGlowRules.SPARK_LAYERS
        assertTrue("सफ़ेद पट्टी रंग से पतली - रंग ढके नहीं", s.first()[0] < r.first()[0])
        // Power saving: बीच की रेखा हमेशा, कुछ परतें छूटें
        assertTrue(EdgeGlowRules.liteLayer(r.size - 1, r.size))
        assertTrue((r.indices).count { EdgeGlowRules.liteLayer(it, r.size) } < r.size)
    }
}
