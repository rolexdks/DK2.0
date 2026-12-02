package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2 दिसंबर 2026: प्रोजेक्ट की पहचान + तय commands + बिना AI की जाँच */
class ProjectKindDec2Test {
    @Test fun detectsKinds() {
        assertEquals(ProjectKind.Kind.ANDROID, ProjectKind.detect(listOf("settings.gradle.kts", "app/src/main/AndroidManifest.xml")))
        assertEquals(ProjectKind.Kind.GRADLE, ProjectKind.detect(listOf("build.gradle", "src/main/java/A.java")))
        assertEquals(ProjectKind.Kind.NODE, ProjectKind.detect(listOf("package.json", "index.js")))
        assertEquals(ProjectKind.Kind.PYTHON, ProjectKind.detect(listOf("requirements.txt", "app.py")))
        assertEquals(ProjectKind.Kind.FLUTTER, ProjectKind.detect(listOf("pubspec.yaml", "lib/main.dart")))
        assertEquals(ProjectKind.Kind.WEB, ProjectKind.detect(listOf("index.html", "style.css")))
        assertEquals(ProjectKind.Kind.UNKNOWN, ProjectKind.detect(listOf("README.md")))
    }

    @Test fun commandsAreAllAllowlisted() {
        val node = ProjectKind.commands(ProjectKind.Kind.NODE, listOf("package.json", "package-lock.json"), setOf("test", "build"))
        assertEquals(listOf("npm ci", "npm test", "npm run build"), node)
        val py = ProjectKind.commands(ProjectKind.Kind.PYTHON, listOf("requirements.txt", "tests/test_a.py"))
        assertEquals(listOf("pip install -r requirements.txt", "python -m compileall -q .", "python -m pytest -q"), py)
        ProjectKind.Kind.values().forEach { k -> ProjectKind.commands(k, listOf("package.json", "requirements.txt"), setOf("test", "lint", "build")).forEach { assertTrue(it, ProjectKind.allowed(it)) } }
        assertFalse(ProjectKind.allowed("rm -rf /"))
        assertEquals(setOf("test"), ProjectKind.scripts("""{"scripts":{"test":"node --test","x":""}}"""))
    }

    @Test fun staticCheckFindsMissingLocalFiles() {
        val html = "<html><head><link href=\"css/a.css\"><script src=\"app.js\"></script><script src=\"https://x.com/y.js\"></script></head></html>"
        val bad = ProjectKind.staticCheck(mapOf("index.html" to html), listOf("css/a.css"))
        assertEquals(1, bad.size)
        assertTrue(bad[0].contains("app.js"))
        assertTrue(ProjectKind.staticCheck(mapOf("index.html" to html, "app.js" to "1"), listOf("css/a.css")).isEmpty())
        assertTrue(ProjectKind.staticCheck(mapOf("x/index.html" to "<html><img src=\"../logo.png\">"), listOf("logo.png")).single().contains("</html>"))
        assertEquals("a/c", ProjectKind.norm("a/./b/../c"))
        assertTrue(ProjectKind.staticCheck(mapOf("package.json" to "{oops"), emptyList()).single().contains("package.json"))
    }
}
