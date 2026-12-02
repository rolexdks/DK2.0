package com.dk.assistant

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 2 दिसंबर 2026: छोटे साफ़ काम पर AI कॉल की बचत */
class CallSaverDec2Test {
    private val files = listOf("app/src/main/java/a/Main.kt", "README.md")

    @Test fun fastSpecOnlyWhenFullAndReal() {
        val ok = JSONObject("""{"understood":"बटन का रंग नीला","spec":"Make button blue in Main.kt","area":["app/src/main/java/a/Main.kt - button"]}""")
        assertTrue(CallSaver.fastSpec(ok, files))
        assertFalse(CallSaver.fastSpec(JSONObject(ok.toString()).put("area", org.json.JSONArray().put("app/X.kt - guess")), files))
        assertFalse(CallSaver.fastSpec(JSONObject(ok.toString()).put("questions", org.json.JSONArray().put("कौन सा?")), files))
        assertFalse(CallSaver.fastSpec(JSONObject("""{"kind":"feature","brief":"x"}"""), files))
        assertFalse(CallSaver.fastSpec(null, files))
    }

    @Test fun qaQuickOnlySmallClean() {
        val small = listOf(Triple("a.kt", "val a = 1\n", "val a = 2\n"))
        assertTrue(CallSaver.qaQuick(small, emptyList(), listOf("एक")))
        assertFalse(CallSaver.qaQuick(small, listOf("TODO छोड़ा"), listOf("एक")))
        assertFalse(CallSaver.qaQuick(listOf(Triple("a.kt", "x", null)), emptyList(), emptyList()))
    }

    @Test fun mapCachedByContent() {
        val dir = File(System.getProperty("java.io.tmpdir"), "dkmap" + System.nanoTime()).apply { mkdirs() }
        val ws = mapOf("a.kt" to "class A")
        var built = 0
        assertEquals("M", CallSaver.map(ws, 100, dir) { built++; "M" })
        assertEquals("M", CallSaver.map(ws, 100, dir) { built++; "N" })
        assertEquals(1, built)
        assertNotEquals(CallSaver.mapKey(ws, 100), CallSaver.mapKey(mapOf("a.kt" to "class B"), 100))
        assertEquals("N", CallSaver.map(mapOf("a.kt" to "class B"), 100, dir) { built++; "N" })
        dir.deleteRecursively()
    }
}
