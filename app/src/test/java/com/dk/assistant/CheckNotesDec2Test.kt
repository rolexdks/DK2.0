package com.dk.assistant

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2 दिसंबर 2026: GitHub Checks annotations */
class CheckNotesDec2Test {
    @Test fun keepsOnlyRealFileLines() {
        val a = JSONArray("""[
          {"path":"app/src/main/java/A.kt","start_line":12,"annotation_level":"failure","message":"Unresolved reference: foo\nmore"},
          {"path":".github","start_line":1,"annotation_level":"failure","message":"Process completed with exit code 1."},
          {"path":"b.js","start_line":3,"annotation_level":"notice","message":"info"},
          {"path":"c.py","start_line":7,"annotation_level":"warning","message":"unused import"}]""")
        assertEquals(listOf("app/src/main/java/A.kt:12: [failure] Unresolved reference: foo", "c.py:7: [warning] unused import"), CheckNotes.format(a))
        assertEquals("log", CheckNotes.prefix(emptyList(), "log"))
        assertTrue(CheckNotes.prefix(listOf("x:1: [failure] y"), "log").startsWith(CheckNotes.HEADER))
    }
}
