package com.dk.assistant.fx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 8 दिसंबर 2026 (मालिक): चारों ओर पूरा रंग + दो सफ़ेद पट्टियाँ आमने-सामने, एक-दूसरे के पीछे चलतीं */
class EdgeGlowSparkTest {
    private fun alpha(c: Int) = (c ushr 24) and 0xFF

    // 8 दिसंबर 2026 (रात, मालिक): दो पट्टियाँ आमने-सामने, हर एक पूरी सफ़ेद और 2-3 इंच लंबी, सारे रंगों के ऊपर घूमतीं
    @Test fun twoWhiteSparksExactlyOpposite() {
        assertEquals(2, EdgeGlowRules.SPARK_COUNT)
        for (h in floatArrayOf(0f, 0.08f, 0.49f, 0.73f, 0.999f)) {
            val a = EdgeGlowRules.sparkHead(h, 0); val b = EdgeGlowRules.sparkHead(h, 1)
            assertEquals(h, a, 1e-5f)
            var d = b - a; if (d < 0) d += 1f
            assertEquals("ठीक आमने-सामने", 0.5f, d, 1e-5f)
            assertTrue(b in 0f..1f)
        }
    }

    @Test fun sparkIsLong_2to3Inches_sameOnEveryEdge() {
        // 1 इंच = 160 dp; 400 dp ≈ 2.5 इंच
        assertTrue(EdgeGlowRules.SPARK_LEN_DP / 160f in 2f..3f)
        val d = 2.75f; val perimeter = 2f * (393f + 873f) * d          // आम फ़ोन (393 x 873 dp)
        assertEquals(400f * d, EdgeGlowRules.sparkLenPx(d, perimeter), 0.01f)
        // छोटी स्क्रीन: एक पट्टी घेरे के 22% से लंबी नहीं - दोनों के बीच रंग दिखता रहे
        assertEquals(0.22f * 1000f, EdgeGlowRules.sparkLenPx(3f, 1000f), 0.01f)
        assertTrue(EdgeGlowRules.SPARK_COUNT * EdgeGlowRules.SPARK_MAX_FRAC < 0.5f)
        val v = listOf(File("src/main/java/com/dk/assistant/fx/EdgeGlowView.kt"), File("app/src/main/java/com/dk/assistant/fx/EdgeGlowView.kt")).first { it.exists() }.readText()
        assertTrue("किनारे की असली लंबाई पर (कोण पर नहीं)", v.contains("measure.getSegment(") && v.contains("EdgeGlowRules.sparkLenPx(dp, perimeter)"))
        assertTrue(!v.contains("sparkStops") && !v.contains("sparkShader"))
    }

    @Test fun sparkIsFullyWhite_onlyTinyTailFades() {
        val p = EdgeGlowRules.sparkPieces()
        // टुकड़े बिना छेद के पूँछ 0 से सिर 1 तक
        assertEquals(0f, p.first()[0], 0f); assertEquals(1f, p.last()[1], 0f)
        for (i in 1 until p.size) assertEquals(p[i - 1][1], p[i][0], 1e-6f)
        // तेज़ी बढ़ती, आख़िरी (सबसे लंबा) टुकड़ा पूरा सफ़ेद
        for (i in 1 until p.size) assertTrue(p[i][2] >= p[i - 1][2])
        assertEquals(1f, p.last()[2], 0f)
        val solid = p.filter { it[2] >= 0.999f }.sumOf { (it[1] - it[0]).toDouble() }
        assertTrue("कम से कम 85% पट्टी पूरी सफ़ेद: $solid", solid >= 0.85)
        val v = listOf(File("src/main/java/com/dk/assistant/fx/EdgeGlowView.kt"), File("app/src/main/java/com/dk/assistant/fx/EdgeGlowView.kt")).first { it.exists() }.readText()
        assertTrue("सफ़ेद, कोई रंग नहीं", v.contains("color = 0xFFFFFFFF.toInt()"))
        // सफ़ेद पट्टी रंग जितनी चौड़ी पर हर परत ज़्यादा तेज़ = नीचे का रंग ढक जाए
        val r = EdgeGlowRules.RING_LAYERS; val s = EdgeGlowRules.SPARK_LAYERS
        assertEquals(r.size, s.size)
        for (i in r.indices) { assertEquals(r[i][0], s[i][0], 1e-4f); assertTrue(s[i][1] >= r[i][1]) }
    }

    @Test fun viewDrawsFullRingPlusSparks() {
        val v = listOf(File("src/main/java/com/dk/assistant/fx/EdgeGlowView.kt"), File("app/src/main/java/com/dk/assistant/fx/EdgeGlowView.kt")).first { it.exists() }.readText()
        assertTrue(v.contains("drawSparks(c, "))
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

    // 8 दिसंबर 2026 (रात, मालिक: "बिखरा-बिखरा नहीं, AMOLED जैसी साफ़ सख़्त रोशनी, चौड़ा नहीं - पतला")
    @Test fun glowIsThinCrispAndSmooth() {
        val r = EdgeGlowRules.RING_LAYERS
        assertTrue("पतली: बाहर की चमक 16 dp से कम (पहले 52)", r.first()[0] <= 16f)
        assertTrue("बीच की साफ़ रेखा", r.last()[0] in 2f..3.2f)
        assertEquals(1f, r.last()[1], 0f)
        for (i in 1 until r.size) {
            assertTrue("बाहर से अंदर पतली होती", r[i][0] < r[i - 1][0])
            assertTrue("बाहर से अंदर तेज़ होती", r[i][1] > r[i - 1][1])
            // नरम: पास की दो परतों की चौड़ाई में बड़ा उछाल नहीं (पट्टी जैसा किनारा नहीं)
            assertTrue("नरम ${r[i - 1][0]} -> ${r[i][0]}", r[i - 1][0] - r[i][0] < 3f)
        }
        // Power saving: बीच की रेखा हमेशा, कुछ परतें छूटें
        assertTrue(EdgeGlowRules.liteLayer(r.size - 1, r.size))
        assertTrue((r.indices).count { EdgeGlowRules.liteLayer(it, r.size) } < r.size)
    }
}
