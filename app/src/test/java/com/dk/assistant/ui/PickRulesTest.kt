package com.dk.assistant.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 26 दिसंबर 2026 (मालिक: सेटिंग का तैरता चुनाव-डिब्बा) - ऊँचाई / ऊपर-नीचे खुलना / खोज का हिसाब */
class PickRulesTest {
    @Test fun quarterScreenFourRows() {
        // 2400 px स्क्रीन: डिब्बा ~600 px = 4 पंक्ति x 150
        assertEquals(150, PickRules.rowPx(2400, 120))
        assertEquals(600, PickRules.heightPx(10, 150))
        // छोटी स्क्रीन पर भी उँगली भर की पंक्ति
        assertEquals(120, PickRules.rowPx(1200, 120))
        // कम विकल्प = उतनी ही पंक्तियाँ, ज़्यादा = 4 (बाकी अंदर सरकें)
        assertEquals(300, PickRules.heightPx(2, 150))
        assertEquals(150, PickRules.heightPx(0, 150))
        assertEquals(700, PickRules.heightPx(30, 150, headerPx = 100))
    }

    @Test fun opensBelowElseAbove() {
        // नीचे जगह = ठीक नीचे
        assertEquals(500, PickRules.top(400, 500, 600, 0, 2400))
        assertFalse(PickRules.opensUp(400, 500, 600, 0, 2400))
        // नीचे कम = ठीक ऊपर
        assertEquals(1400, PickRules.top(2000, 2100, 600, 0, 2400))
        assertTrue(PickRules.opensUp(2000, 2100, 600, 0, 2400))
        // दोनों तरफ़ कम = ज़्यादा जगह वाली तरफ़, स्क्रीन के अंदर
        assertEquals(300, PickRules.top(300, 400, 700, 0, 1000))
        assertEquals(0, PickRules.top(600, 700, 700, 0, 1000))
    }

    @Test fun searchAndScroll() {
        assertFalse(PickRules.showSearch(10))
        // 27 दिसंबर 2026 (मालिक: "बीच में कोई ... खोज का खाना न हो"): अब कितने भी विकल्प हों, खोज नहीं
        assertFalse(PickRules.showSearch(11))
        assertFalse(PickRules.showSearch(500))
        val l = listOf("मॉडल", "Gemini Flash", "gemini pro", "GPT")
        val h = listOf(true, false, false, false)
        assertEquals(listOf(0, 1, 2, 3), PickRules.filter(l, h, "  "))
        assertEquals(listOf(0, 1, 2), PickRules.filter(l, h, "GEMINI"))
        assertEquals(0, PickRules.scrollTo(listOf(false, true, false)))
        assertEquals(2, PickRules.scrollTo(listOf(false, false, false, true)))
        assertEquals(0, PickRules.scrollTo(listOf(false, false)))
    }

    // 27 दिसंबर 2026 (मालिक: "विकल्प उसी कार्ड के अंदर, एक बार में 4, नीला + ✓, हर सूची का अपना नाम")
    @Test fun inlineGroupsAndFourRows() {
        assertEquals(1, PickRules.visibleRows(0))
        assertEquals(3, PickRules.visibleRows(3))
        assertEquals(4, PickRules.visibleRows(40))
        // शीर्षक -> अपनी सूची; खाली सूची छूटे
        val h = listOf(true, false, false, true, true, false)
        val g = PickRules.groups(h)
        assertEquals(listOf(0 to listOf(1, 2), 4 to listOf(5)), g)
        assertEquals(listOf(-1 to listOf(0, 1)), PickRules.groups(listOf(false, false)))
        // ✓ वाली सूची पहले खुली
        assertEquals(1, PickRules.openGroup(g, listOf(false, false, false, false, false, true)))
        assertEquals(0, PickRules.openGroup(g, List(6) { false }))
        // नीला: हल्की/गहरी थीम
        assertEquals(0xFF2563EB.toInt(), PickRules.blue(true))
        assertEquals(0xFF4C8DFF.toInt(), PickRules.blue(false))
        assertTrue(PickRules.selMix(false) > PickRules.selMix(true))
    }

    private fun src(p: String) = java.io.File("src/main/java/com/dk/assistant/$p").readText()

    @Test fun noFloatingBoxNoSearchEverywhere() {
        val pb = src("ui/PickBox.kt")
        assertFalse("तैरता डिब्बा नहीं", pb.contains("PopupWindow("))
        assertFalse("खोज का खाना नहीं", pb.contains("EditText("))
        assertTrue("चुने पर नीला", pb.contains("PickRules.blue(k.light)"))
        assertTrue("हर विकल्प के साथ ▶", pb.contains("it.action?.let"))
        assertTrue(src("ui/CollapsibleSection.kt").contains("setTag(R.id.pick_inline, PickBox.CARD_BODY)"))
        val th = src("SettingsTheme.kt")
        assertTrue("Themes: कार्ड के अंदर 4, बाकी सरकें", th.contains("PickRules.visibleRows(cards.size)"))
        assertTrue("Themes: नीला ✓", th.contains("tick.text = if (sel) \"✓\" else \"\""))
        assertTrue(src("voice/engine/VoiceEngineCard.kt").contains("action = \"▶\" to { preview(e, n) }"))
        assertTrue(src("SettingsPersonaVoice.kt").contains("action = \"▶\" to { hearVoice(p, v, status) }"))
    }
}
