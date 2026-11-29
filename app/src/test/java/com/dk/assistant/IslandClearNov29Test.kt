package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 29 नवंबर 2026 (मालिक): "island के notification में 'सब साफ़' वाली जगह क्रॉस का निशान, एक बार टैप = साफ़ होते ही
 * वह क्रॉस सही के निशान में बदल जाए, और एक अलग आवाज़ जैसे सब मिटाते हैं".
 */
class IslandClearNov29Test {
    private fun main(n: String) = listOf(File("src/main/$n"), File("app/src/main/$n")).first { it.exists() }
    private fun src(n: String) = main("java/com/dk/assistant/$n").readText()

    @Test fun crossThenTick() {
        assertTrue(IslandCore.ClearPill.CROSS.label.startsWith("✕"))
        assertTrue(IslandCore.ClearPill.TICK.label.startsWith("✓"))
        assertNotEquals("✕ लाल, ✓ हरा", IslandCore.ClearPill.CROSS.color, IslandCore.ClearPill.TICK.color)
    }

    @Test fun pillStates() {
        assertEquals(IslandCore.ClearPill.CROSS, IslandCore.clearPill(true, 0L, 10_000))
        assertNull("कुछ नहीं = बटन नहीं", IslandCore.clearPill(false, 0L, 10_000))
        // अभी-अभी साफ़ किया = ✓, सूची खाली हो तब भी
        assertEquals(IslandCore.ClearPill.TICK, IslandCore.clearPill(false, 10_000, 10_000 + 500))
        assertEquals(IslandCore.ClearPill.TICK, IslandCore.clearPill(true, 10_000, 10_000 + IslandCore.CLEAR_DONE_MS - 1))
        // थोड़ी देर बाद ✓ चला जाए; नया notification आए तो फिर ✕
        assertNull(IslandCore.clearPill(false, 10_000, 10_000 + IslandCore.CLEAR_DONE_MS))
        assertEquals(IslandCore.ClearPill.CROSS, IslandCore.clearPill(true, 10_000, 10_000 + IslandCore.CLEAR_DONE_MS))
        assertTrue(IslandCore.CLEAR_DONE_MS in 1_000L..3_000L)
    }

    @Test fun wipeSoundIsRealAndOwn() {
        val w = main("res/raw/dk_clear.wav").readBytes()
        assertEquals("RIFF", String(w, 0, 4)); assertEquals("WAVE", String(w, 8, 4))
        assertTrue(w.size in 4_000..44_100)
        assertTrue(src("IslandClearSound.kt").contains("R.raw.dk_clear") && src("IslandClearSound.kt").contains("release()"))
    }

    @Test fun wiredInIsland() {
        val i = src("DKIsland.kt")
        assertTrue(i.contains("IslandCore.clearPill(sn.notifs.isNotEmpty() || sn.locked.isNotEmpty(), clearedAt"))
        // टैप: उसी पल ✓ + आवाज़ + साफ़
        assertTrue(i.contains("v.text = UiLang.s(done.label)") && i.contains("IslandClearSound.play(c)") && i.contains("IslandFeed.clearAll()"))
        assertTrue("पुराना 🧹 बटन नहीं", !i.contains("\"🧹 सब साफ़ करें\""))
        val en = main("assets/ui_en.tsv").readText()
        assertTrue(en.contains(IslandCore.ClearPill.CROSS.label + "\t") && en.contains(IslandCore.ClearPill.TICK.label + "\t"))
    }
}
