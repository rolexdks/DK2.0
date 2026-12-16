package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 16 दिसंबर 2026 (मालिक): पूरे ऐप का सारा लॉग एक ही जगह, एक बटन से पूरा कॉपी */
class AllLogsTest {
    private fun src(f: String) = File("src/main/java/com/dk/assistant/$f").readText()

    @Test fun joinKeepsOrderAndSkipsEmpty() {
        val t = AllLogs.join("DK version: 1", listOf("Gemini Live हाल" to "ok", "खाली" to "  ", AllLogs.DK_LOG to "12:00 सुन रहा हूँ"))
        assertTrue(t.startsWith("===== DK का पूरा लॉग ====="))
        assertTrue(t.indexOf("===== Gemini Live हाल") < t.indexOf("===== ${AllLogs.DK_LOG}"))
        assertFalse(t.contains("===== खाली"))
        assertTrue(t.contains("12:00 सुन रहा हूँ"))
    }

    @Test fun secretsHidden() {
        val t = AllLogs.join("", listOf("x" to "key AIzaSyA1234567890abcdefghijklmnopqrstuv OTP 482913"))
        assertFalse(t.contains("AIzaSyA1234567890abcdefghijklmnopqrstuv"))
    }

    @Test fun longPartsKeepNewestTail() {
        val big = (1..5000).joinToString("\n") { "line $it" }
        val t = AllLogs.join("", listOf("बड़ा" to big))
        assertTrue(t.contains("line 5000"))
        assertFalse(t.contains("line 1\n"))
        assertTrue(t.length <= AllLogs.TOTAL_MAX + 100)
    }

    @Test fun fileTailDropsMillisPrefix() {
        val raw = "1700000000000\t12:00:01.000 पहली\n1700000000001\t12:00:02.000 दूसरी\n"
        assertEquals("12:00:01.000 पहली\n12:00:02.000 दूसरी", AllLogs.fileTail(raw))
        assertEquals("12:00:02.000 दूसरी", AllLogs.fileTail(raw, 1))
    }

    @Test fun oneLogCardHasEverything() {
        val s = src("SettingsSystem.kt")
        for (k in listOf("GeminiLive.stats", "LatencyBoard.text()", "NativeCommands.text()", "SpeedReport.text()", "ModeTrack.text()",
            "ActionLog.text(this, 30)", "AutoLog.read(this)", "Inspector.listText(this)", "DKApp.crashHistory(this)",
            "CrashInfo.recent(this)", "LifeLog.read(this)", "Quiet.summary()", "DKBug.logFile?.read()", "DKLog.all()"))
            assertTrue(k, s.contains(k))
        assertTrue(s.contains("button(\"सब कॉपी करें\")"))
        assertTrue(s.contains("com.dk.assistant.inspector.InspectorCard.build("))   // DK Inspector वहीं
    }

    @Test fun noSeparateLogViewers() {
        val s = src("SettingsSystem.kt")
        for (t in listOf("card(\"गड़बड़ी रिपोर्ट\"", "card(\"ऐप पिछली बार क्यों बंद हुआ", "card(\"ऐप खुलने-बंद होने का क्रम\"",
            "card(\"Gemini Live हाल\"", "card(\"देरी का हिसाब\"", "card(\"स्पीड रिपोर्ट\"", "card(\"Live / Text हिसाब\""))
            assertFalse(t, s.contains(t))
        assertFalse(src("SettingsBrain.kt").contains("आख़िरी काम का लॉग"))
        assertFalse(src("auto/AutoSettingsActivity.kt").contains("AutoLog.read"))
        assertTrue(src("SettingsBrain.kt").contains("putExtra(\"section\", \"debug\")"))
        assertTrue(src("auto/AutoSettingsActivity.kt").contains("putExtra(\"section\", \"debug\")"))
    }
}
