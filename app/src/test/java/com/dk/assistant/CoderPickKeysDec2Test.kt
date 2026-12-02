package com.dk.assistant

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * 2 दिसंबर 2026 (मालिक): "जेमिनी में पाँच API key डाली हैं तो पाँचों विकल्प आएँ; एक key की limit खत्म = उसी कंपनी की
 * अगली key; जो key/मॉडल अभी चल रहा है वही बटन पर दिखे (Key 3, Key 5…)".
 */
class CoderPickKeysDec2Test {
    private fun src(path: String) = listOf(File("src/main/java/com/dk/assistant/$path"), File("app/src/main/java/com/dk/assistant/$path"))
        .first { it.exists() }.readText()

    private val raw = listOf("AIza-one-1111", "", "AIza-three-3333", "AIza-four-4444", "AIza-five-5555")

    @Test fun onlyFilledKeysAreOptionsAndDuplicatesOnce() {
        assertEquals(listOf(1, 3, 4, 5), CoderPick.keyNumbers(raw))
        assertEquals(listOf(1, 2), CoderPick.keyNumbers(listOf("a", "b", "a", "", " ")))
        assertEquals(5, CoderPick.GEMINI_SLOTS.size)
    }

    @Test fun chosenKeyFirstThenTheRestOfSameCompany() {
        assertEquals(listOf(4, 1, 3, 5), CoderPick.keyOrder(4, listOf(1, 3, 4, 5)))
        assertEquals(listOf(1, 3, 4, 5), CoderPick.keyOrder(2, listOf(1, 3, 4, 5)))   // हटाई key = पहली मौजूद से
        assertEquals("AIza-three-3333", CoderPick.keyAt(raw, 3))
        assertEquals(5, CoderPick.numberOf(raw, "AIza-five-5555"))
        assertEquals(0, CoderPick.numberOf(raw, "koi-aur"))
    }

    @Test fun labelsShowKeyNumber() {
        assertEquals("Google Gemini · Key 3 (…3333)", CoderPick.keyLabel("gemini", 3, "AIza-three-3333"))
        assertEquals("Gemini K5", CoderPick.shortWithKey("gemini", 5, 4))
        assertEquals("Gemini", CoderPick.shortWithKey("gemini", 1, 1))   // एक ही key = पहले जैसा
        val t = CoderPick.keySwitchText("gemini", 1, 3, "gemini-3.8-flash")
        assertTrue(t, t.contains("Key 1") && t.contains("Key 3") && t.contains("जारी"))
    }

    @Test fun wiredIntoChainAndScreen() {
        val pick = src("CoderPick.kt")
        assertTrue(pick.contains("CoderAi.onUse = { k, m -> used(c.applicationContext, id, k, m) }"))
        assertTrue(pick.contains(".pinCompany(pl.models).keyFirst()"))
        assertTrue(pick.contains("CoderAi.onSwitch = null; CoderAi.onUse = null"))
        val ai = src("CoderAi.kt")
        assertTrue(ai.contains("onUse?.invoke(ai.keyForChain(), only ?: ai.lastModel.ifBlank { ai.model })"))
        assertTrue(ai.contains("it.provider.isGemini && !it.keyFirst"))
        val scr = src("CodingActivity.kt")
        assertTrue(scr.contains("CoderPick.changed = { if (!isFinishing && !isDestroyed) refreshPickButtons() }"))
        assertTrue(scr.contains("CoderPick.buttonText(this, id)"))
        assertTrue(scr.contains("CoderPick.keyLabel(id, n, CoderPick.keyAt(raw, n))"))
    }
}
