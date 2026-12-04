package com.dk.assistant.agent

import com.dk.assistant.agent.core.ShopQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 4 दिसंबर 2026 (PR #578 की जाँच): खोज-शब्द साफ़ करते समय नाम/दशमलव न बिगड़ें; click गलत बड़े डिब्बे पर न जाए */
class ShopSearchCleanTest {
    @Test fun englishUnchanged() {
        for (q in listOf("Sugar 1.5 kg", "Lay's chips", "Open Secret dry fruits", "Buy 1 Get 1 offer", "M.D.H masala", "black t-shirt under 500"))
            assertEquals(q, ShopQuery.forSearch(q))
    }

    @Test fun hindiKnownItemKeepsDecimal() {
        assertEquals("atta 500 g", ShopQuery.forSearch("आधा किलो आटा"))
        assertEquals("sugar 1 kg", ShopQuery.forSearch("मुझे एक किलो चीनी चाहिए"))
        assertTrue(ShopQuery.forSearch("1.5 लीटर दूध मंगाओ").contains("1.5 l"))
    }

    @Test fun hindiUnknownDropsCommandWordsOnly() {
        val r = ShopQuery.forSearch("ज़ीरो शुगर ड्रिंक 1.5 लीटर सर्च करो")
        assertTrue(r, r.contains("1.5"))
        assertFalse(r, r.contains("सर्च करो"))
        assertEquals("कोई अनजानी चीज़", ShopQuery.forSearch("कोई अनजानी चीज़"))
    }

    @Test fun clickStopsAtFirstClickableParent() {
        val f = listOf(File("src/main/java/com/dk/assistant/agent/android/AccessibilityScreenDriver.kt"),
            File("app/src/main/java/com/dk/assistant/agent/android/AccessibilityScreenDriver.kt")).first { it.exists() }
        val s = f.readText()
        assertTrue(s.contains("while (parentNode != null && !parentNode.isClickable && guard++ < 6) parentNode = parentNode.parent"))
        assertTrue(s.contains("b.right > b.left && b.bottom > b.top"))
    }
}
