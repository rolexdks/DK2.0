package com.dk.assistant.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 21 दिसंबर 2026 (मालिक): DK पावर सेवर - ज़्यादा खाने वाली ऊपर, खपत दिखे, चालू = सिर्फ़ भारी बंद, बंद = वही वापस */
class PowerSaverDec21Test {
    private fun src(p: String) = listOf(File("src/main/$p"), File("app/src/main/$p")).first { it.exists() }.readText()
    private val H = 3_600_000L
    private val wake = PowerSaverCore.Item("wake", "Hey DK", 30.0, "")
    private val island = PowerSaverCore.Item("island", "आइलैंड", 3.0, "")
    private val orb = PowerSaverCore.Item("orb", "ORB", 3.0, "")
    private val notif = PowerSaverCore.Item("notif", "नोटिफ़िकेशन", 1.0, "")

    @Test fun mostHungryOnTop() {
        val rows = listOf(PowerSaverCore.Row(island, 5 * H, true), PowerSaverCore.Row(wake, 2 * H, true), PowerSaverCore.Row(notif, 0, true))
        val r = PowerSaverCore.rank(rows)
        assertEquals(listOf("wake", "island", "notif"), r.map { it.item.key })
        assertEquals(60.0, r[0].mAh, 0.001)
        assertEquals(15.0, r[1].mAh, 0.001)
    }

    @Test fun onlyHeavyStopLightStay() {
        val rows = listOf(PowerSaverCore.Row(wake, 3 * H, true), PowerSaverCore.Row(island, 2 * H, true),
            PowerSaverCore.Row(orb, H / 2, true), PowerSaverCore.Row(notif, 4 * H, true))
        val heavy = PowerSaverCore.heavy(rows).map { it.item.key }
        assertEquals(listOf("wake"), heavy)                 // 90 mAh में से 90/105; बाकी हल्की चालू
        // बंद सेवा भारी नहीं गिनी जाती (बंद करने को कुछ नहीं)
        assertTrue(PowerSaverCore.heavy(listOf(PowerSaverCore.Row(wake, 3 * H, false))).isEmpty())
        // अभी हिसाब नहीं (नई शुरुआत) = mA से: माइक भारी, पट्टी हल्की
        assertEquals(listOf("wake"), PowerSaverCore.heavy(listOf(PowerSaverCore.Row(wake, 0, true), PowerSaverCore.Row(island, 0, true))).map { it.item.key })
    }

    @Test fun bigShareIsHeavyEvenIfLowMa() {
        val rows = listOf(PowerSaverCore.Row(island, 10 * H, true), PowerSaverCore.Row(notif, H, true))
        assertEquals(listOf("island"), PowerSaverCore.heavy(rows).map { it.item.key })
    }

    @Test fun timeAddsOnlyForRunningAndGapCapped() {
        assertEquals(0L, PowerSaverCore.gap(0L, 1000L))
        assertEquals(0L, PowerSaverCore.gap(5000L, 1000L))
        assertEquals(PowerSaverCore.MAX_GAP_MS, PowerSaverCore.gap(1L, 10 * H))
        val m = PowerSaverCore.add(mapOf("wake" to 10L, "orb" to 5L), setOf("wake"), 100L)
        assertEquals(110L, m["wake"]); assertEquals(5L, m["orb"])
    }

    @Test fun batteryPercentAndCapacity() {
        assertEquals(5000, PowerSaverCore.capacity(2_500_000L, 50))
        assertEquals(PowerSaverCore.DEFAULT_CAPACITY_MAH, PowerSaverCore.capacity(0L, 50))
        assertEquals(1.0, PowerSaverCore.pct(50.0, 5000), 0.001)
        val line = PowerSaverCore.line(1, PowerSaverCore.Row(wake, 2 * H, true), 5000)
        assertTrue(line, line.contains("60 mAh") && line.contains("1.2%") && line.contains("2.0 घंटे") && line.contains("चालू"))
    }

    @Test fun confirmShowsListFirstAndRestoreOnlyWhatSaverStopped() {
        val t = PowerSaverCore.confirmText(listOf(PowerSaverCore.Row(wake, H, true)), 5000)
        assertTrue(t.contains("Hey DK") && t.contains("हल्की सेवाएँ चालू"))
        assertTrue(PowerSaverCore.confirmText(emptyList(), 5000).contains("कुछ बंद नहीं"))
        assertEquals(setOf("wake"), PowerSaverCore.restore(setOf("wake", "island"), setOf("island")))
    }

    @Test fun wiredAndSecurityNeverStopped() {
        val ps = src("java/com/dk/assistant/power/PowerSaver.kt")
        val list = ps.substring(ps.indexOf("val ALL"), ps.indexOf("private const val SP"))
        for (s in listOf("Kavach", "AppLock", "Rakshak", "IronLock", "PayGuard")) assertFalse(s, list.contains(s))
        val ui = src("java/com/dk/assistant/SettingsPower.kt")
        assertTrue(ui.indexOf("confirmText") in 0 until ui.indexOf("PowerSaver.turnOn"))   // पहले सूची, हाँ पर ही चालू
        assertTrue(src("java/com/dk/assistant/A11yWatch.kt").contains("PowerSaver.tick"))
        assertTrue(src("java/com/dk/assistant/SettingsActivity.kt").contains("\"power\" -> { title.text = \"DK पावर सेवर\"; secPower() }"))
    }
}
