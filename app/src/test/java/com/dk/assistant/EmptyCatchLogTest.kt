package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 29 नवंबर 2026 (मालिक: "खाली catch blocks में DKLog.d जोड़कर errors को log करो") */
class EmptyCatchLogTest {
    private val dir = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }

    /** कोई भी `catch (x: T) {}` (एक या कई लाइन, कोई भी exception) नहीं बचा - सिर्फ़ जानबूझकर वाले
     *  (नाम ignore… / expected… = detekt का नियम, जैसे AnswerGuard का `expected: Stop`) और Quiet.kt (खुद लॉगर) छूट */
    @Test fun noEmptyCatchLeft() {
        val rx = Regex("""catch\s*\(\s*(\w+)\s*:\s*[\w.<>]+\s*\)\s*\{\s*}""")
        val bad = dir.walk().filter { it.extension == "kt" && it.name != "Quiet.kt" }.flatMap { f ->
            val s = f.readText()
            rx.findAll(s).filterNot { it.groupValues[1].startsWith("ignore") || it.groupValues[1].startsWith("expected") }
                .map { "${f.name}:${s.substring(0, it.range.first).count { c -> c == '\n' } + 1}" }
        }.toList()
        assertTrue("खाली catch मिले: ${bad.take(15)}", bad.isEmpty())
    }

    /** लॉग की मशीन (DKLog / DKBug.Feed / NetFix / LiveAudioDebug / LiveHealth.log) अपने अंदर DKLog.caught
     *  नहीं बुलाती - वरना गलती पर लॉग खुद को बुलाता रहे. वहाँ Quiet.note (कोई I/O / DKLog नहीं) */
    @Test fun loggerChainUsesQuietNotDkLog() {
        val d = File(dir, "com/dk/assistant/DKLog.kt").readText()
        val dBody = d.substringAfter("fun d(msg: String)").substringBefore("fun caught(")
        assertFalse(dBody.contains("DKLog.caught") || dBody.contains(" caught("))
        assertTrue(dBody.contains("Quiet.note(ex)"))
        val bug = File(dir, "com/dk/assistant/DKBug.kt").readText()
        assertFalse(bug.substringAfter("fun report(").contains("DKLog.caught"))
        for (n in listOf("NetFix.kt", "LiveAudioDebug.kt")) {
            assertFalse(n, File(dir, "com/dk/assistant/$n").readText().contains("DKLog.caught"))
        }
    }

    @Test fun caughtIsThrottledPerPlace() {
        DKLog.caughtReset()
        assertTrue(DKLog.caughtDue("A.x", 1_000))
        assertFalse("5 सेकंड में दोबारा नहीं", DKLog.caughtDue("A.x", 1_000 + DKLog.CAUGHT_GAP_MS - 1))
        assertTrue("दूसरी जगह अलग गिनी जाती है", DKLog.caughtDue("B.y", 1_500))
        assertTrue(DKLog.caughtDue("A.x", 1_000 + DKLog.CAUGHT_GAP_MS))
        DKLog.caughtReset()
    }

    @Test fun caughtLogsOneLineCountsAndNeverThrows() {
        DKLog.caughtReset(); Quiet.clear()
        DKLog.caught("Test.one", IllegalStateException("टूटा token=dkSecretValue12345"))
        DKLog.caught("Test.one", IllegalStateException("फिर टूटा"))          // throttle: दूसरी लाइन नहीं
        DKLog.caught("Test.cancel", kotlinx.coroutines.CancellationException("रुका"))  // गलती नहीं
        val lines = DKLog.all().lines().filter { it.contains("catch Test.") }
        assertEquals(lines.toString(), 1, lines.size)
        assertTrue(lines[0], lines[0].contains("catch Test.one: IllegalStateException"))
        assertFalse("key छिपी रहे", lines[0].contains("dkSecretValue12345"))
        assertEquals("दोनों गलतियाँ गिनी गईं, रद्द वाली नहीं", 2, Quiet.total())
        Quiet.clear(); DKLog.caughtReset()
    }
}
