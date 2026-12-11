package com.dk.assistant.typewriter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 11 दिसंबर 2026 (मालिक: "फोटो जैसा क्रीम टाइपराइटर कीबोर्ड - तस्वीरें + कोड, APK ज़्यादा न बढ़े") */
class TwCreamSkinDec11Test {
    private val dir = listOf(File("src/main/assets/kb/tw"), File("app/src/main/assets/kb/tw")).first { it.isDirectory }

    @Test fun everyTextureExistsAndIsSmall() {
        TwArt.TEXTURES.forEach { assertTrue("$it.webp नहीं", File(dir, "$it.webp").isFile) }
        val total = dir.listFiles()!!.sumOf { it.length() }
        assertTrue("तस्वीरें ${total / 1024}KB - 300KB से कम रखें", total < 300 * 1024)
        val unused = dir.listFiles()!!.map { it.nameWithoutExtension }.filter { it !in TwArt.TEXTURES }
        assertEquals("बेकार तस्वीरें $unused", emptyList<String>(), unused)
    }

    private fun geo(wDp: Float = 411f, hDp: Float = 280f, dp: Float = 3f) =
        TwGeometry(wDp * dp, hDp * dp, dp, TwLayouts.rows(TwLang.EN, TwPage.LETTERS, false), TwGeometry.DEFAULT_KEY_SCALE, false)

    @Test fun basePlateFullyVisibleBelowSpacebar() {
        for (h in listOf(220f, 280f, 340f)) {
            val g = geo(hDp = h)
            val space = g.keys.first { it.key.kind == TwKind.SPACE }
            assertTrue("$h: बेस प्लेट स्पेसबार के नीचे दिखे", g.base.b > space.cap.b + g.dp * 4f)
            assertTrue("$h: बेस प्लेट बॉडी के अंदर", g.base.b < g.body.b)
            assertTrue("$h: तीसरी पंक्ति बेस पर", g.baseTop < g.rowCenters[2])
            assertTrue("$h: दूसरी पंक्ति काले हिस्से में", g.baseTop > g.rowCenters[1])
        }
    }

    @Test fun rodWithScrewsSpansTheTop() {
        val g = geo()
        assertTrue(g.rodY > g.strip.b && g.rodY < g.keysTop)
        assertTrue(g.rodL < g.keys.minOf { it.cap.l } && g.rodR > g.keys.maxOf { it.cap.r })
        assertTrue(g.screwD > g.rodH)
    }
}
