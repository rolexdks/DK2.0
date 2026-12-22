package com.dk.assistant.dk20

import com.dk.assistant.dk20.Dk20Core.Eye
import com.dk.assistant.dk20.Dk20Core.Facts
import com.dk.assistant.dk20.Dk20Core.St
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 22 दिसंबर 2026: DK 2.0 hub - सच्चा स्टेटस, DK Eye का हिसाब, Settings से जुड़ाव */
class Dk20CoreTest {
    private val none = Facts()
    private val all = Facts(key = true, a11y = true, overlay = true, mic = true, wake = true, floatOrb = true, hybrid = true, connected = 2, mcp = 1, telegram = true)
    private fun src(f: String) = listOf(File("src/main/$f"), File("app/src/main/$f")).first { it.exists() }.readText()

    @Test fun modules_uniqueAndComplete() {
        val ids = Dk20Core.MODULES.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(14, ids.size)
        listOf("cortex", "memory", "vision", "control", "avie", "voice", "discipline", "nexus", "cloud", "research", "predict", "guardian", "eye", "routine")
            .forEach { assertNotNull(it, Dk20Core.byId(it)) }
        Dk20Core.MODULES.forEach { assertTrue(it.id, it.name.isNotBlank() && it.what.isNotBlank()) }
        assertEquals(Dk20Core.MODULES.size + 2, Dk20Core.tourSize())
    }

    @Test fun status_followsRealPhoneState() {
        assertEquals(St.SETUP, Dk20Core.status("cortex", none))
        assertEquals(St.READY, Dk20Core.status("cortex", all))
        assertEquals(St.SETUP, Dk20Core.status("vision", none))
        assertEquals(St.READY, Dk20Core.status("control", all))
        assertEquals(St.SETUP, Dk20Core.status("avie", all.copy(overlay = false)))
        assertEquals(St.SETUP, Dk20Core.status("voice", all.copy(mic = false)))
        assertEquals(St.SETUP, Dk20Core.status("nexus", none))
        assertEquals(St.READY, Dk20Core.status("nexus", none.copy(mcp = 1)))
    }

    @Test fun notBuilt_neverReady() {
        // spec: "Never invent test passes" - जो नहीं बना वह कभी "तैयार" नहीं
        listOf("predict", "routine").forEach { assertEquals(it, St.LATER, Dk20Core.status(it, all)) }
        assertEquals(St.PARTIAL, Dk20Core.status("cloud", all))
        assertEquals(St.LATER, Dk20Core.status("cloud", none))
        assertEquals(St.PARTIAL, Dk20Core.status("discipline", all))
        Dk20Core.MODULES.filter { Dk20Core.status(it.id, all) == St.LATER }.forEach { assertEquals(it.id, "", it.open) }
    }

    @Test fun readiness_andWhy() {
        val (r0, n) = Dk20Core.readiness(none)
        val (r1, _) = Dk20Core.readiness(all)
        assertEquals(14, n)
        assertTrue(r0 < r1 && r1 < n)
        assertTrue(Dk20Core.why("vision", none).contains("बंद"))
        assertTrue(Dk20Core.why("nexus", all).contains("3"))
    }

    @Test fun briefing_onlyRealFacts() {
        val b = Dk20Core.briefing(none, "09:30", 64)
        assertTrue(b.contains("09:30") && b.contains("64%") && b.contains("कोई खाता नहीं"))
        assertTrue(b.contains("पुराना DK"))
        assertFalse(Dk20Core.briefing(all, "09:30", null).contains("%"))
        assertFalse(Dk20Core.briefing(none, "09:30", 140).contains("140"))
    }

    @Test fun eye_math() {
        assertEquals(0f, Dk20Core.openness(Eye.DORMANT), 0f)
        assertTrue(Dk20Core.openness(Eye.FOCUS) < Dk20Core.openness(Eye.STANDARD))
        // सुनते समय पुतली चौड़ी, ध्यान में सिकुड़ी
        assertTrue(Dk20Core.aperture(Eye.LISTENING, 0f, true) > Dk20Core.aperture(Eye.STANDARD, 0f, true))
        assertTrue(Dk20Core.aperture(Eye.FOCUS, 0f, true) < Dk20Core.aperture(Eye.STANDARD, 0f, true))
        // Remove animations = साँस नहीं
        assertEquals(Dk20Core.aperture(Eye.STANDARD, 0.25f, true), Dk20Core.aperture(Eye.STANDARD, 0.75f, true), 0f)
        assertTrue(Dk20Core.aperture(Eye.STANDARD, 0.25f, false) != Dk20Core.aperture(Eye.STANDARD, 0.75f, false))
        assertEquals(6, Dk20Core.PLATES)
        val cs = listOf(Eye.STANDARD, Eye.ADVANCED, Eye.SUCCESS, Eye.WARNING).map { Dk20Core.color(it) }
        assertEquals(4, cs.toSet().size)
    }

    @Test fun wiring_settingsToggleAndManifest() {
        val s = src("java/com/dk/assistant/SettingsActivity.kt")
        assertTrue(s.contains("menuRow(\"dk20\", \"DK 2.0\""))
        assertTrue(s.contains("else if (id == \"dk20\") com.dk.assistant.dk20.Dk20.open(this@SettingsActivity)"))
        assertTrue(src("java/com/dk/assistant/SettingsMenuQuick.kt").contains("\"dk20\" -> com.dk.assistant.dk20.Dk20.on(a)"))
        assertTrue(src("AndroidManifest.xml").contains("android:name=\".dk20.Dk20Activity\""))
        val a = src("java/com/dk/assistant/dk20/Dk20Activity.kt")
        assertTrue("टॉगल चालू = टूर", a.contains("fun toggle(c: Context, v: Boolean) { set(c, v); if (v) open(c, tour = true) }"))
        assertTrue("STOP बटन", a.contains("StopAll.now("))
        assertTrue("reduced motion", src("java/com/dk/assistant/dk20/DkEyeView.kt").contains("areAnimatorsEnabled()"))
    }
}
