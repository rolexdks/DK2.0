package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2 दिसंबर 2026: फ़ीचर हटाने का असर code से */
class RemovalImpactDec2Test {
    private val ws = mapOf(
        "app/src/main/java/a/MainActivity.kt" to "class MainActivity {\n  fun go() { FlashLight.on(); setContentView(R.layout.flash_panel) }\n}",
        "app/src/main/AndroidManifest.xml" to "<activity android:name=\".FlashLightActivity\"/>",
        "app/src/main/res/values/strings.xml" to "<string name=\"flash_title\">Flash</string>",
        "app/src/test/java/a/FlashLightTest.kt" to "class FlashLightTest { val x = FlashLight }",
        "app/src/main/res/layout/main.xml" to "<include layout=\"@layout/flash_panel\"/>")

    @Test fun findsEveryPlaceByKind() {
        val hits = RemovalImpact.find(ws, RemovalImpact.terms("FlashLight फ़ीचर हटा दो और flash_title भी"))
        val kinds = hits.map { it.where }.toSet()
        assertTrue(kinds.containsAll(setOf(RemovalImpact.Where.CODE, RemovalImpact.Where.STRINGS, RemovalImpact.Where.TESTS)))
        // FlashLightActivity अलग नाम है - "FlashLight" शब्द-सीमा से नहीं मिलता
        assertTrue(hits.none { it.where == RemovalImpact.Where.MANIFEST })
        assertTrue(RemovalImpact.report(hits).contains("tests (1)"))
        assertEquals(listOf("FlashLight", "flash_title"), RemovalImpact.terms("FlashLight फ़ीचर हटा दो और flash_title भी"))
    }

    @Test fun deletedFileStillUsed() {
        val gone = mapOf("app/src/main/res/layout/flash_panel.xml" to "<LinearLayout/>", "app/src/main/java/a/FlashLight.kt" to "object FlashLight { fun on() {} }")
        val d = RemovalImpact.dangling(gone, ws)
        assertTrue(d.any { it.contains("R.layout.flash_panel") && it.contains("MainActivity.kt:2") })
        assertTrue(d.any { it.contains("@layout/flash_panel") && it.contains("main.xml") })
        assertTrue(d.any { it.contains("\"FlashLight\"") })
        assertTrue(RemovalImpact.dangling(mapOf("x/Unused.kt" to "class Unused"), ws).isEmpty())
    }
}
