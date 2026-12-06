package com.dk.assistant

import com.dk.assistant.ironlock.IronCommands
import com.dk.assistant.ironlock.IronRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 6 दिसंबर 2026 (मालिक): DK आयरन लॉक - नियम, घड़ी की जाँच, आवाज़, जोड़ */
class IronLockTest {
    private val m = IronRules.MIN

    @Test fun voice_fullSentence() {
        val a = IronCommands.ask("डीके, आयरन लॉक ऑन करो, 20 मिनट टाइमर, 2 घंटे लॉक")
        assertNotNull(a); a!!
        assertTrue(a.on); assertEquals(20, a.timerMin); assertEquals(120, a.lockMin)
    }

    @Test fun voice_variants() {
        IronCommands.ask("आयरन लॉक चालू करो 15 मिनट बाद 1 घंटे के लिए")!!.let { assertEquals(15, it.timerMin); assertEquals(60, it.lockMin) }
        IronCommands.ask("iron lock on, timer 10 min, lock 30 min")!!.let { assertEquals(10, it.timerMin); assertEquals(30, it.lockMin) }
        IronCommands.ask("आयरन लॉक लगाओ डेढ़ घंटे")!!.let { assertEquals(90, it.lockMin); assertEquals(0, it.timerMin) }
        IronCommands.ask("आयरन लॉक ऑन करो")!!.let { assertTrue(it.on); assertEquals(0, it.timerMin); assertEquals(0, it.lockMin) }
        assertFalse(IronCommands.ask("आयरन लॉक बंद करो")!!.on)
        assertNull(IronCommands.ask("फोन लॉक करो"))
        assertNull(IronCommands.ask("आयरन मैन का गाना चलाओ"))
    }

    @Test fun voice_beforePhoneLock_inQuickCommands() {
        val q = QuickCommands.parse("आयरन लॉक ऑन करो, 20 मिनट टाइमर, 2 घंटे लॉक", listOf("डीके"))
        assertEquals(IronCommands.TYPE, q?.action?.optString("type"))
        assertEquals("lock", QuickCommands.parse("फोन लॉक करो", listOf("डीके"))?.action?.optString("type"))
    }

    @Test fun deadline_sameBoot_ignoresClockChange() {
        val d = IronRules.Deadline.start(60 * m, wall = 1_000_000L, elapsed = 5_000L, boot = 7)
        // 10 मिनट असल में बीते, पर घड़ी 5 घंटे आगे कर दी
        val left = IronRules.left(d, wall = 1_000_000L + 5 * IronRules.HOUR, elapsed = 5_000L + 10 * m, boot = 7, autoTime = false)
        assertEquals(50 * m, left)
        assertTrue(IronRules.tampered(d, 1_000_000L + 5 * IronRules.HOUR, 5_000L + 10 * m, 7))
    }

    @Test fun deadline_afterRestart_countsOffTime() {
        var d = IronRules.Deadline.start(60 * m, wall = 1_000_000L, elapsed = 5_000L, boot = 7)
        d = IronRules.tick(d, 50 * m, 1_000_000L + 10 * m)
        // 20 मिनट फ़ोन बंद रहा, फिर चालू (नया boot)
        assertEquals(30 * m, IronRules.left(d, 1_000_000L + 30 * m, 1_000L, 8, autoTime = true))
        // घड़ी पीछे की = आख़िरी सेव बचा समय, जल्दी नहीं खुलता
        assertEquals(50 * m, IronRules.left(d, 900_000L, 1_000L, 8, autoTime = true))
        // ऑटो-टाइम बंद = आख़िरी सेव बचा समय
        assertEquals(50 * m, IronRules.left(d, 1_000_000L + 59 * m, 1_000L, 8, autoTime = false))
        // कभी कुल समय से ज़्यादा नहीं (फ़ोन हमेशा के लिए नहीं फँसता)
        assertTrue(IronRules.left(d, 0L, 1_000L, 8, autoTime = true) <= 60 * m)
        assertEquals(d, IronRules.Deadline.parse(d.str()))
        assertNull(IronRules.Deadline.parse("टूटा"))
    }

    @Test fun puzzle_offForLongLocks() {
        assertTrue(IronRules.puzzleAllowed(true, 60))
        assertTrue(IronRules.puzzleAllowed(true, 120))
        assertFalse(IronRules.puzzleAllowed(true, 240))
        assertFalse(IronRules.puzzleAllowed(false, 30))
    }

    @Test fun emergency_resetsAtMidnight_notByClockTrick() {
        assertTrue(IronRules.newDay(20261206, 20261207, autoTime = true, sinceMs = 60_000L))
        assertFalse(IronRules.newDay(20261206, 20261206, autoTime = true, sinceMs = 60_000L))
        assertFalse(IronRules.newDay(20261206, 20261207, autoTime = false, sinceMs = 60_000L))
        assertTrue(IronRules.newDay(20261206, 20261207, autoTime = false, sinceMs = 5 * IronRules.HOUR))
        assertEquals("इमरजेंसी: 5/5", IronRules.badge(5, 5))
        assertEquals(5, IronRules.EMG_COUNT_DEFAULT); assertEquals(10, IronRules.EMG_MIN_DEFAULT)
    }

    @Test fun pin_blocksAfterFive_forThirtyMin() {
        assertFalse(IronRules.pinBlocked(4)); assertTrue(IronRules.pinBlocked(5))
        assertEquals(30 * m, IronRules.PIN_BLOCK_MS)
    }

    @Test fun onlyCallsAndAlarms_whileLocked() {
        assertTrue(IronRules.actionAllowed("answer_call")); assertTrue(IronRules.actionAllowed("open_dialer"))
        assertFalse(IronRules.actionAllowed("open_app")); assertFalse(IronRules.actionAllowed("steps"))
        assertTrue(IronRules.allowedFg("com.google.android.dialer", null))
        assertTrue(IronRules.allowedFg("com.google.android.deskclock", null))
        assertFalse(IronRules.allowedFg("com.whatsapp", null))
        assertTrue(IronRules.DENY_SAY.startsWith("ERROR_DENIED:"))
    }

    @Test fun labels() {
        assertEquals("01:59:07", IronRules.clock(IronRules.HOUR + 59 * m + 7_000L))
        assertEquals("2 घंटे", IronRules.durLabel(120)); assertEquals("1 घंटा 30 मिनट", IronRules.durLabel(90))
    }

    @Test fun wiring() {
        val root = File("src/main").takeIf { it.exists() } ?: File("app/src/main")
        val man = File(root, "AndroidManifest.xml").readText()
        listOf(".ironlock.IronService", ".ironlock.IronBoot", ".ironlock.IronAdmin", ".ironlock.IronLockActivity", ".ironlock.IronAdbActivity",
            "BIND_DEVICE_ADMIN").forEach { assertTrue(it, man.contains(it)) }
        // पुराने नियम: SYSTEM_ALERT_WINDOW / SPECIAL_USE नहीं -> परत Accessibility overlay से
        assertFalse(man.contains("SYSTEM_ALERT_WINDOW") || man.contains("FOREGROUND_SERVICE_SPECIAL_USE"))
        val ov = File(root, "java/com/dk/assistant/ironlock/IronOverlay.kt").readText()
        assertTrue(ov.contains("TYPE_ACCESSIBILITY_OVERLAY") && !ov.contains("canDrawOverlays"))
        val acc = File(root, "java/com/dk/assistant/DKAccessibilityService.kt").readText()
        assertTrue(acc.contains("ironlock.IronLock.deny(this, a.optString(\"type\"))"))
        assertTrue(acc.contains("ironlock.IronLock.onEvent(this, event)"))
        assertTrue(File(root, "java/com/dk/assistant/SettingsActivity.kt").readText().contains("\"ironlock\" -> { title.text = \"DK आयरन लॉक\"; secIronLock() }"))
    }
}
