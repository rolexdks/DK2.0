package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 16 दिसंबर 2026 (मालिक): "लॉग पूरा साफ़ करता हूँ, फिर भी पुराना दिखता है" */
class AllLogsClearDec16Test {
    private fun src(f: String) = File("src/main/java/com/dk/assistant/$f").readText()

    private val raw = "1000\t14:05:37.663 पुरानी लाइन\n2000\t14:06:00.000 यह भी पुरानी\n5000\t16:57:00.000 साफ़ करने के बाद\n"

    @Test fun fileTail_hidesLinesBeforeClear() {
        val t = AllLogs.fileTail(raw, since = 3000)
        assertEquals("16:57:00.000 साफ़ करने के बाद", t)
        assertFalse(t.contains("पुरानी"))
    }

    @Test fun fileTail_neverCleared_showsAll() {
        assertEquals("14:05:37.663 पुरानी लाइन\n14:06:00.000 यह भी पुरानी\n16:57:00.000 साफ़ करने के बाद", AllLogs.fileTail(raw))
        assertEquals("", AllLogs.fileTail("1000\tx\n", since = 9_000))
    }

    @Test fun afterClear_rules() {
        assertTrue(AllLogs.afterClear(null, 0))
        assertFalse("बिना समय वाली पुरानी लाइन साफ़ के बाद नहीं", AllLogs.afterClear(null, 10))
        assertTrue(AllLogs.afterClear(10, 10))
        assertFalse(AllLogs.afterClear(9, 10))
        assertEquals(1000L, AllLogs.lineMs("1000\tx"))
        assertEquals(null, AllLogs.lineMs("बिना समय"))
    }

    @Test fun wiring_clearButtonHidesFileAndAndroidRecord() {
        val s = src("SettingsSystem.kt")
        assertTrue(s.contains("putLong(AllLogs.P_CLEARED_AT, System.currentTimeMillis())"))
        assertTrue(s.contains("AllLogs.fileTail(file, since = since)"))
        val crash = src("CrashInfo.kt")
        assertTrue(crash.contains("AllLogs.P_CLEARED_AT") && crash.contains("AllLogs.afterClear(it.timestamp, since)"))
    }
}
