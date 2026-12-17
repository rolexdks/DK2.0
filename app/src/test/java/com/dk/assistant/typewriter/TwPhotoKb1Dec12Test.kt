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
 * उसी दिन दूसरा बदलाव (मालिक: "flat, किनारे से किनारे, बिना 3D फ्रेम; सिर्फ़ एक पट्टी; सीधी कड़ी रॉड housing के खाँचों से;
 * बटन + रॉड साथ 4dp; ⚙ और सब-मिटाओ हटाने नहीं") - दो पट्टियों वाली जाँचें इसी के हिसाब से बदलीं.
 * 17 दिसंबर 2026 (मालिक: "बटन से जुड़ी हर रॉड साथ खिसके"): दूरी 4dp -> 6dp, Shift / ⌫ / 123 भी 2 रॉड - वही जाँचें नए नियम पर
 * (बाकी सब वैसी ही; नई जाँचें [TwLinkedRodsDec17Test] में).
 */
class TwPhotoKb1Dec12Test {
    private val dp = 2.75f
    private fun geo(wDp: Float = 411f, hDp: Float = 260f, rows: List<List<TwKey>> = TwLayouts.rows(TwLang.EN, TwPage.LETTERS, false)) =
        TwGeometry(wDp * dp, hDp * dp, dp, rows, TwGeometry.DEFAULT_KEY_SCALE, false, photo = true)

    private fun file(p: String): File = listOf(File(p), File("app/$p")).first { it.exists() || it.parentFile?.exists() == true }

    @Test fun flatEdgeToEdgeWithSingleToolbar() {
        for (h in listOf(200f, 260f, 340f)) {
            val g = geo(hDp = h)
            assertNull("दूसरी पट्टी नहीं", g.suggest)
            assertEquals(0f, g.strip.l, 0.01f); assertEquals(g.w, g.strip.r, 0.01f); assertEquals(0f, g.strip.t, 0.01f)
            assertTrue("पट्टी ~46dp", g.strip.h <= 46f * dp + 0.5f && (h < 240f || abs(g.strip.h - 46f * dp) < 0.5f))
            // कोई बाहरी फ्रेम / ट्रे नहीं: cavity पट्टी के नीचे से कीबोर्ड के नीचे तक, x = 0..w
            assertEquals(TwRect(0f, g.strip.b, g.w, g.h), g.well)
            assertEquals(0f, g.wellCorner, 0f)
            assertEquals(g.strip.b, g.housing.t, 0.01f)
            assertTrue("धुरी housing में", g.rodY > g.housing.t && g.rodY < g.housing.b)
            assertTrue("बटन housing के नीचे", g.keys.minOf { it.cap.t } > g.housing.b)
            assertTrue("बटन कीबोर्ड के अंदर", g.keys.all { it.cap.b <= g.h })
            // किनारों से कम से कम 12dp
            assertTrue(g.keys.all { it.cap.l >= 12f * dp - 0.5f && it.cap.r <= g.w - 12f * dp + 0.5f })
            assertEquals(g.strip.b, g.stripBottom, 0.01f)
            assertNull("पट्टी पर बटन नहीं", g.hit(g.w / 2f, g.strip.cy))
            assertTrue(g.hit(g.w / 2f, g.rowCenters[0]) != null)
        }
    }

    @Test fun photoLayoutMatchesReference() {
        val g = geo()
        // 4 पंक्तियाँ: 10 / 9 / Shift+7+⌫ / 123 ☺ Space ↵
        assertEquals(listOf(10, 9, 9, 4), (0..3).map { r -> g.keys.count { it.row == r } })
        val row1 = g.keys.filter { it.row == 0 }
        val row2 = g.keys.filter { it.row == 1 }
        assertEquals(g.w / 2f, (row2.first().cap.cx + row2.last().cap.cx) / 2f, g.w * 0.01f)
        assertTrue(row2.first().cap.l - row1.first().cap.l > g.w * 0.03f)
        assertTrue(row1.all { abs(it.cap.w - it.cap.h) < 0.5f })
        fun units(kind: TwKind) = g.keys.first { it.key.kind == kind }.let { g.unitW(it.key) }
        assertEquals(1.5f, units(TwKind.SHIFT), 0.001f)
        assertEquals(1.5f, units(TwKind.DELETE), 0.001f)
        assertEquals(1.4f, units(TwKind.SYMBOLS), 0.001f)
        assertEquals(1.0f, units(TwKind.EMOJI), 0.001f)
        assertEquals(4.6f, units(TwKind.SPACE), 0.001f)
        assertEquals(2.2f, units(TwKind.ENTER), 0.001f)
        val space = g.keys.first { it.key.kind == TwKind.SPACE }
        val enter = g.keys.first { it.key.kind == TwKind.ENTER }
        assertEquals(4.6f / 2.2f, (space.cap.w + g.pitch - g.capD) / (enter.cap.w + g.pitch - g.capD), 0.02f)
        // पुराना vector रूप वैसा ही
        val old = TwGeometry(411f * dp, 260f * dp, dp, g.rows)
        assertTrue(old.suggest == null && old.unitW(space.key) == space.key.width && old.strip.l > 0f)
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
                k.key.kind == TwKind.ENTER || TwRodMap.twin(g, k) -> assertEquals(2, mine.size)
                else -> {
                    assertEquals(1, mine.size)
                    assertEquals(k.cap.cx, mine[0].cx, 0.01f)
                }
            }
            mine.filter { it.kind == TwRodKind.LEVER }.forEach { r ->
                // ऊपरी सिरा housing के अंदर, 6dp दबने पर भी खाँचा-गाइड के पीछे
                assertTrue("सिरा housing में", r.top > g.housing.t && r.top + TwPhotoLayers.ROD_DP * dp < TwRodMap.slotRect(g, r.cx).b)
                assertTrue("रॉड बटन के पीछे खत्म", r.bottom <= k.cap.b)
                val sl = TwRodMap.slotRect(g, r.cx)
                assertEquals(r.cx, sl.cx, 0.01f)
                assertTrue("खाँचा रॉड जितना चौड़ा", sl.w * TwRodMap.SLOT_HOLE >= r.w * 0.8f || sl.w >= g.pitch * 0.5f - 0.5f)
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

    @Test fun toolbarKeepsSettingsClearGhostWithoutDk() {
        val g = geo()
        val idle = TwStrip(g.strip, 0f, 0f, g.suggest, flat = true)
        val cy = g.strip.cy
        assertEquals(TwZone.KEYBOARD, idle.zone(idle.keyboard.cx, cy))
        assertEquals(TwZone.LANGUAGE, idle.zone(idle.language.cx, cy))
        assertEquals(TwZone.CENTER, idle.zone(idle.center.cx, cy))
        assertEquals(TwZone.CLEAR, idle.zone(idle.clear.cx, cy))
        assertEquals(TwZone.SETTINGS, idle.zone(idle.settings.cx, cy))
        assertEquals(TwZone.GHOST, idle.zone(idle.ghost.cx, cy))
        // 12 दिसंबर 2026 (मालिक: "भूत के बगल वाला DK हटाओ"): क्रम (दाएँ से): भूत | ⚙ | सब-मिटाओ; भूत सबसे दाएँ
        assertEquals(idle.ghost.l, idle.settings.r, 0.01f)
        assertTrue(idle.ghost.r <= g.strip.r)
        assertEquals("भूत के दाएँ अब कोई बटन नहीं", TwZone.GHOST, idle.zone(g.strip.r - 1f, cy))
        assertTrue("बीच में DKAI + लहर की जगह", idle.center.w > g.strip.h * 2.5f)
        val typing = TwStrip(g.strip, 1f, 0f, g.suggest, flat = true)
        assertFalse(typing.sideButtons)
        // मालिक: ⚙ और सब-मिटाओ टाइपिंग में भी नहीं हटते
        assertEquals(TwZone.SETTINGS, typing.zone(typing.settings.cx, cy))
        assertEquals(TwZone.CLEAR, typing.zone(typing.clear.cx, cy))
        assertEquals(idle.settings, typing.settings)
        assertEquals(TwZone.GHOST, typing.zone(typing.ghost.cx, cy))
        assertTrue("टाइपिंग में सुझाव चौड़े", typing.center.w > idle.center.w)
        assertEquals(TwZone.CENTER, typing.zone(g.strip.l + 2f, cy))
        assertEquals(1, typing.slotAt(typing.words.cx))
        // पुराना (flat नहीं) व्यवहार वैसा ही: टाइपिंग में ⚙ छिपता है
        val old = TwStrip(g.strip, 1f)
        assertEquals("पुराने रूप में टाइपिंग पर ⚙ छिपा", 0f, old.settings.w, 0.01f)
    }

    @Test fun typedLineShowsCurrentLineAndHidesPasswords() {
        assertEquals("hello wor", TwStrip.typedLine("first line\nhello wor", false))
        assertEquals("••••", TwStrip.typedLine("abcd", true))
        assertEquals("", TwStrip.typedLine("", false))
    }

    @Test fun realRasterAssetsPresentAndTransparent() {
        val d = file("src/main/res/drawable-xxhdpi")
        listOf("bg_mechanical_cavity.webp", "axle_housing.webp", "bar_toolbar.webp", "rod_lever_vertical.png", "rod_slot_guide.png",
            "rod_spacebar_bottom_bracket.png", "rod_collar.png",
            "key_round_normal.png", "key_round_pressed.png", "key_pill_normal.png", "key_pill_pressed.png", "key_red_normal.png",
            "key_red_pressed.png", "key_space_normal.png", "key_space_pressed.png", "ic_squiggle_line.png", "ic_kb1_settings.png",
            "ic_kb1_clear_all.png", "ic_kb1_ghost.png", "ic_kb1_theme.png").forEach { assertTrue("$it नहीं", File(d, it).isFile) }
        // पुराना मोटा फ्रेम / दो पट्टियाँ अब नहीं
        listOf("ic_kb1_dk.png", "bg_typewriter_cavity.webp", "bar_tier1.webp", "bar_tier2.webp", "rod_vertical_lever.png").forEach { assertFalse(it, File(d, it).exists()) }
        listOf("rod_lever_vertical.png", "rod_slot_guide.png", "rod_spacebar_bottom_bracket.png", "rod_collar.png", "ic_squiggle_line.png").forEach { n ->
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
        assertTrue(src.contains("R.drawable.bg_mechanical_cavity") && src.contains("R.drawable.rod_lever_vertical") &&
            src.contains("R.drawable.rod_spacebar_bottom_bracket") && src.contains("R.drawable.axle_housing") &&
            src.contains("R.drawable.rod_slot_guide") && src.contains("R.drawable.bar_toolbar"))
        // बटन और रॉड साथ-साथ 6dp (17 दिसंबर 2026 से; पहले 4dp); रॉड कड़ी (लंबाई नहीं बदलती)
        assertEquals(6f, TwPhotoLayers.ROD_DP, 0f); assertEquals(6f, TwPhotoLayers.SPACE_DP, 0f)
        assertEquals(6f, TwPhotoKeyView.PRESS_DP, 0f); assertEquals(1f, TwRodView.PRESS_SCALE_Y, 0f)
        assertTrue(src.contains("STIFFNESS_HIGH") && src.contains("DAMPING_RATIO_MEDIUM_BOUNCY"))
        // हर spring की मंज़िल तय (पुराना crash: SpringForce() बिना final position)
        assertFalse(src.contains("SpringForce()"))
        assertFalse("धातु / बटन Canvas से नहीं", src.contains("drawRoundRect") || src.contains("drawCircle") || src.contains("LinearGradient"))
        val svc = file("src/main/java/com/dk/assistant/typewriter/TwKeyboardService.kt").readText()
        assertTrue(svc.contains("TwPhotoLayers(this)") && svc.contains("v.photo = layers") && svc.contains("v.typedText ="))
        val view = file("src/main/java/com/dk/assistant/typewriter/TwKeyboardView.kt").readText()
        assertTrue(view.contains("photo?.press(i, true)") && view.contains("photo?.press(i, false)"))
        assertTrue(view.contains("R.drawable.ic_kb1_settings") && view.contains("R.drawable.ic_kb1_clear_all") && view.contains("R.drawable.ic_kb1_ghost"))
        assertFalse("DK बटन हटा", view.contains("ic_kb1_dk"))
        assertTrue(view.contains("BRAND = \"DKAI\""))
        assertFalse(svc.contains("TwZone.DK") || svc.contains("openDkApp"))
    }
}
