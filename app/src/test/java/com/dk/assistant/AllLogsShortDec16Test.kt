package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 16 दिसंबर 2026 (मालिक): रोज़ वाली लाइनें नहीं, सिर्फ़ असली गलतियाँ; एक जैसी एक बार; चैट की अक्षर-सीमा में */
class AllLogsShortDec16Test {
    private fun src(f: String) = File("src/main/java/com/dk/assistant/$f").readText()

    @Test fun onlyProblemLines() {
        assertTrue(AllLogs.isProblem("14:39:01.000 Coder: AI नेटवर्क दिक्कत (UnknownHostException) - अपने-आप दोबारा (2/3)"))
        assertTrue(AllLogs.isProblem("15:28:00.000 UI अनुवाद (web) अधूरा: timeout"))
        assertTrue(AllLogs.isProblem("14:05:40.000 Live: generativelanguage.googleapis.com तक connection नहीं खुला"))
        assertFalse(AllLogs.isProblem("14:05:37.663 Live: आवाज़ का रास्ता: फ़ोन का माइक + speaker"))
        assertFalse(AllLogs.isProblem("14:05:38.045 Live: जुड़ रहा हूँ: [gemini-3.1-flash-live-preview • key #1]"))
        assertFalse(AllLogs.isProblem("Quiet: कोई गलती नहीं"))
    }

    @Test fun repeatsCollapsedWithCount() {
        val log = (0 until 30).joinToString("\n") { "14:%02d:29.100 Coder: Groq -> नेटवर्क दिक्कत (UnknownHostException), अगला API".format(it) } +
            "\n15:00:00.000 Live: स्पीकर (+6 dB) तैयार\n15:01:00.000 UI अनुवाद (web) अधूरा: timeout"
        val p = AllLogs.problems(log)
        val lines = p.lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("×30 बार, पहली 14:00:29") && lines[0].startsWith("14:29:29"))
        assertTrue(lines[1].endsWith("अधूरा: timeout"))
        assertFalse(p.contains("स्पीकर"))
    }

    @Test fun normalExitsHidden() {
        val t = "16 Dec 16:54:17 — वजह 16 • stop com.dk.assistant due to installPackageLI\n" +
            "16 Dec 15:00:00 — ऐप अटका (ANR) - Android ने रोका\n16 Dec 14:00:00 — आपने खुद बंद किया"
        assertEquals("16 Dec 15:00:00 — ऐप अटका (ANR) - Android ने रोका", AllLogs.realExits(t))
    }

    @Test fun shortStaysSmallAndSaysAllOk() {
        assertTrue(AllLogs.joinShort("DK version: 1", listOf("x" to "", "y" to " ")).contains("✓ कोई गलती नहीं मिली"))
        val big = (1..5000).joinToString("\n") { "12:00:00.000 गलती नंबर-$it अलग ${"x".repeat(it % 7)}" }
        assertTrue(AllLogs.joinShort("", listOf("g" to big)).length <= AllLogs.SHORT_MAX + 100)
    }

    @Test fun wiring() {
        val s = src("SettingsSystem.kt")
        assertTrue(s.contains("button(\"गलतियाँ कॉपी करें\")"))
        assertTrue(s.contains("button(\"सब कॉपी करें\")"))
        assertTrue(s.contains("fun SettingsActivity.allProblemsText()"))
        assertTrue(s.contains("Inspector.listText(this, since)"))
        assertTrue(s.contains("AllLogs.realExits(CrashInfo.recent(this))"))
        assertTrue(src("inspector/Inspector.kt").contains("it.lastSeen >= since"))
    }
}
