package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2 दिसंबर 2026: ऑडिट code से */
class CodeAuditDec2Test {
    @Test fun findsRealProblems() {
        val key = "AIza" + "A".repeat(35)
        val ws = mapOf(
            "app/src/main/java/a/Main.kt" to "class MainScreen {\n  val k = \"$key\"\n  // TODO: बाद में\n  fun f() = Helper.x()\n}",
            "app/src/main/java/a/Helper.kt" to "object Helper { fun x() = 1 }",
            "app/src/main/java/a/OldThing.kt" to "class OldThing { fun y() = 2 }",
            "app/src/main/AndroidManifest.xml" to "<activity android:name=\".MainScreen\"/>",
            "app/build.gradle.kts" to "dependencies {\n  implementation(\"androidx.core:core-ktx:1.12.0\")\n}",
            "package.json" to "{\"dependencies\":{\"express\":\"^4\"}}")
        val r = CodeAudit.run(ws, ProjectKind.Kind.ANDROID)
        assertEquals(1, r.secrets)
        assertEquals(1, r.todos)
        assertEquals(1, r.unused)
        assertTrue(r.text.contains("OldThing"))
        assertTrue(r.text.contains("Main.kt:2"))
        assertFalse(r.text.contains(key))   // key खुद रिपोर्ट में नहीं
        assertEquals(listOf("androidx.core:core-ktx:1.12.0", "express@^4"), CodeAudit.deps(ws))
        assertTrue(r.text.contains("कोई test नहीं"))
    }

    @Test fun asksOnlyForAudit() {
        assertTrue(CodeAudit.asks("पूरे रिपो का ऑडिट करो"))
        assertTrue(CodeAudit.asks("audit my repo"))
        assertFalse(CodeAudit.asks("ऑडिट करके सब ठीक करो"))
        assertFalse(CodeAudit.asks("login बटन जोड़ो"))
    }
}
