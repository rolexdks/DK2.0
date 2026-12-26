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
        assertTrue(PickRules.showSearch(11))
        val l = listOf("मॉडल", "Gemini Flash", "gemini pro", "GPT")
        val h = listOf(true, false, false, false)
        assertEquals(listOf(0, 1, 2, 3), PickRules.filter(l, h, "  "))
        assertEquals(listOf(0, 1, 2), PickRules.filter(l, h, "GEMINI"))
        assertEquals(0, PickRules.scrollTo(listOf(false, true, false)))
        assertEquals(2, PickRules.scrollTo(listOf(false, false, false, true)))
        assertEquals(0, PickRules.scrollTo(listOf(false, false)))
    }
}
