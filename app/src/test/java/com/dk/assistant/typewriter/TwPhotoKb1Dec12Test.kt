package com.dk.assistant.typewriter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * 12 दिसंबर 2026 (मालिक: "DK कीबोर्ड 1 = reference फ़ोटो 1:1, असली raster, हर बटन की अपनी रॉड; भूत के बगल में ⚙ + सब-मिटाओ,
 * टाइप करते समय बाकी गायब और पट्टी में टाइप किए अक्षर").
 */
class TwPhotoKb1Dec12Test {
    private val dp = 2.75f
    private fun geo(wDp: Float = 411f, hDp: Float = 260f, rows: List<List<TwKey>> = TwLayouts.rows(TwLang.EN, TwPage.LETTERS, false)) =
        TwGeometry(wDp * dp, hDp * dp, dp, rows, TwGeometry.DEFAULT_KEY_SCALE, false, photo = true)

    private fun file(p: String): File = listOf(File(p), File("app/$p")).first { it.exists() || it.parentFile?.exists() == true }

    @Test fun twoTierBarAboveAxleAboveKeys() {
        for (h in listOf(200f, 260f, 340f)) {
            val g = geo(hDp = h)
            val s2 = g.suggest!!
            assertEquals(g.strip.b, s2.t, 0.01f)
            assertTrue("धुरी पट्टियों के नीचे", g.rodY - g.rodH / 2f >= s2.b - 0.5f)
            assertTrue("धुरी बटनों के ऊपर", g.rodY < g.keys.minOf { it.cap.t })
            assertTrue("बटन cavity के अंदर", g.keys.all { it.cap.b <= g.well.b && it.cap.l >= 0f && it.cap.r <= g.w })
            assertEquals(s2.b, g.stripBottom, 0.01f)
            assertNull("पट्टी पर बटन नहीं", g.hit(g.w / 2f, s2.cy))
            assertTrue(g.hit(g.w / 2f, g.rowCenters[0]) != null)
        }
    }

    @Test fun photoLayoutMatchesReference() {
        val g = geo()
        // 4 पंक्तियाँ: 10 / 9 / Shift+7+⌫ / 123 ☺ Space ↵
        assertEquals(listOf(10, 9, 9, 4), (0..3).map { r -> g.keys.count { it.row == r } })
        val row1 = g.keys.filter { it.row == 0 }
        val row2 = g.keys.filter { it.row == 1 }
        // दूसरी पंक्ति बीच में (दोनों ओर ~5% हाशिया)
        assertEquals(g.w / 2f, (row2.first().cap.cx + row2.last().cap.cx) / 2f, g.w * 0.01f)
        assertTrue(row2.first().cap.l - row1.first().cap.l > g.w * 0.03f)
        // गोल बटन गोल ही
        assertTrue(row1.all { abs(it.cap.w - it.cap.h) < 0.5f })
        assertFalse("पुराना रूप वैसा ही", TwGeometry(411f * dp, 260f * dp, dp, g.rows).suggest != null)
    }

    @Test fun everyKeyOwnsItsRodsAndSpaceHasTwoRodsTwoBrackets() {
        val g = geo()
        val specs = TwRodMap.build(g)
        val by = TwRodMap.byKey(specs)
        g.keys.forEachIndexed { i, k ->
            val mine = by[i].orEmpty().map { specs[it] }
            assertTrue("${k.key.label}: रॉड नहीं", mine.any { it.kind == TwRodKind.LEVER })
            mine.forEach { assertEquals(i, it.key) }
            when {
                k.key.kind == TwKind.SPACE -> {
                    assertEquals(2, mine.count { it.kind == TwRodKind.LEVER })
                    assertEquals(2, mine.count { it.kind == TwRodKind.BRACKET })
                    mine.filter { it.kind == TwRodKind.BRACKET }.forEach { b ->
                        assertTrue("bracket Space के नीचे से झाँके", b.bottom > k.cap.b && b.top < k.cap.b)
                        assertTrue(b.cx > k.cap.l && b.cx < k.cap.r)
                    }
                }
                k.key.kind == TwKind.ENTER -> assertEquals(2, mine.size)
                else -> {
                    assertEquals(1, mine.size)
                    assertEquals(k.cap.cx, mine[0].cx, 0.01f)
                }
            }
            mine.filter { it.kind == TwRodKind.LEVER }.forEach { r ->
                assertTrue("हुक धुरी के ऊपर", r.top < g.rodY - g.rodH / 2f)
                assertTrue("रॉड बटन के पीछे खत्म", r.bottom <= k.cap.b)
            }
        }
        // कोई रॉड दो बटनों की नहीं
        assertEquals(specs.size, by.values.sumOf { it.size })
        // Hindi / numbers में भी हर बटन की रॉड
        listOf(TwLayouts.rows(TwLang.HI, TwPage.LETTERS, false), TwLayouts.rows(TwLang.EN, TwPage.SYMBOLS, false)).forEach { rows ->
            val gg = geo(rows = rows)
            val b = TwRodMap.byKey(TwRodMap.build(gg))
            assertTrue(gg.keys.indices.all { b[it]?.isNotEmpty() == true })
        }
    }

    @Test fun topBarZonesKeepClearAndGhostWhileTyping() {
        val g = geo()
        val idle = TwStrip(g.strip, 0f, 0f, g.suggest)
        val cy = g.strip.cy
        assertEquals(TwZone.SETTINGS, idle.zone(idle.settings.cx, cy))
        assertEquals(TwZone.CLEAR, idle.zone(idle.clear.cx, cy))
        assertEquals(TwZone.GHOST, idle.zone(idle.ghost.cx, cy))
        assertEquals(TwZone.LANGUAGE, idle.zone(idle.language.cx, cy))
        // सेटिंग भूत के ठीक बगल में, सब-मिटाओ उसके बगल में
        assertEquals(idle.ghost.l, idle.settings.r, 0.01f)
        assertEquals(idle.settings.l, idle.clear.r, 0.01f)
        assertNull("Tier 1 का बीच (लहर / टाइप किया टेक्स्ट) छूने पर कुछ नहीं", idle.zone(idle.center.cx, cy))
        assertEquals(TwZone.CENTER, idle.zone(g.w / 2f, g.suggest!!.cy))
        assertEquals(1, idle.slotAt(g.w / 2f))
        val typing = TwStrip(g.strip, 1f, 0f, g.suggest)
        assertFalse(typing.sideButtons)
        assertEquals(TwZone.CLEAR, typing.zone(typing.clear.cx, cy))
        assertEquals(TwZone.GHOST, typing.zone(typing.ghost.cx, cy))
        assertTrue("टाइपिंग में बीच (अक्षरों की जगह) चौड़ा", typing.center.w > idle.center.w)
        assertNull(typing.zone(g.strip.l + 2f, cy))
    }

    @Test fun typedLineShowsCurrentLineAndHidesPasswords() {
        assertEquals("hello wor", TwStrip.typedLine("first line\nhello wor", false))
        assertEquals("••••", TwStrip.typedLine("abcd", true))
        assertEquals("", TwStrip.typedLine("", false))
    }

    @Test fun realRasterAssetsPresentAndTransparent() {
        val d = file("src/main/res/drawable-xxhdpi")
        listOf("bg_typewriter_cavity.webp", "bar_tier1.webp", "bar_tier2.webp", "rod_vertical_lever.png", "rod_spacebar_bottom_bracket.png",
            "key_round_normal.png", "key_round_pressed.png", "key_pill_normal.png", "key_pill_pressed.png", "key_red_normal.png",
            "key_red_pressed.png", "key_space_normal.png", "key_space_pressed.png", "ic_squiggle_line.png", "ic_kb1_settings.png",
            "ic_kb1_clear_all.png", "ic_kb1_ghost.png", "ic_kb1_theme.png").forEach { assertTrue("$it नहीं", File(d, it).isFile) }
        listOf("rod_vertical_lever.png", "rod_spacebar_bottom_bracket.png", "ic_squiggle_line.png").forEach { n ->
            val b = File(d, n).readBytes()
            // PNG IHDR: colour type 6 = RGBA (पारदर्शी पृष्ठभूमि)
            assertEquals("$n RGBA नहीं", 6, b[25].toInt())
        }
        val font = file("src/main/res/font/typewriter_serif.ttf")
        assertTrue(font.isFile && font.length() > 50_000)
        listOf("typewriter_key", "typewriter_space", "typewriter_backspace", "typewriter_return_bell").forEach {
            assertTrue(File(file("src/main/res/raw"), "$it.ogg").isFile)
        }
    }

    @Test fun layersWiredWithSpringsAndNoCanvasShapes() {
        val src = file("src/main/java/com/dk/assistant/typewriter/TwPhotoLayers.kt").readText()
        assertTrue(src.contains("R.drawable.bg_typewriter_cavity") && src.contains("R.drawable.rod_vertical_lever") &&
            src.contains("R.drawable.rod_spacebar_bottom_bracket"))
        assertTrue(src.contains("STIFFNESS_HIGH") && src.contains("DAMPING_RATIO_MEDIUM_BOUNCY"))
        // हर spring की मंज़िल तय (पुराना crash: SpringForce() बिना final position)
        assertFalse(src.contains("SpringForce()"))
        assertFalse("धातु / बटन Canvas से नहीं", src.contains("drawRoundRect") || src.contains("drawCircle") || src.contains("LinearGradient"))
        val svc = file("src/main/java/com/dk/assistant/typewriter/TwKeyboardService.kt").readText()
        assertTrue(svc.contains("TwPhotoLayers(this)") && svc.contains("v.photo = layers") && svc.contains("v.typedText ="))
        val view = file("src/main/java/com/dk/assistant/typewriter/TwKeyboardView.kt").readText()
        assertTrue(view.contains("photo?.press(i, true)") && view.contains("photo?.press(i, false)"))
    }
}
