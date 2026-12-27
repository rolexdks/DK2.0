package com.dk.assistant.apk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 27 दिसंबर 2026 (मालिक: GitHub Actions से APK, गलती पर 3 बार तक सुधार, PackageInstaller से install) */
class AppApkKitTest {
    @Test fun namesAreSafe() {
        assertEquals("app-game-g1-abc", AppApkKit.branch("game-G1_abc"))
        assertEquals("com.dk.made.a1game", AppApkKit.pkg("1-game"))
        assertEquals("com.dk.made.todoapp", AppApkKit.pkg("todo-app"))
        assertTrue(AppApkKit.pkg("साँप").matches(Regex("com\\.dk\\.made\\.[a-z][a-z0-9]*")))
    }

    @Test fun webProjectOfflineGame() {
        val f = AppApkKit.webProject("मेरा <खेल>", "game-x", mapOf("index.html" to "<html></html>"), internet = false, now = 600_000L)
        val man = f.getValue("app/src/main/AndroidManifest.xml")
        assertFalse("खेल = इंटरनेट की इजाज़त नहीं", man.contains("INTERNET"))
        assertTrue(man.contains("&lt;खेल&gt;"))
        assertFalse("फ़ोन की कोई दूसरी इजाज़त नहीं", man.contains("READ_") || man.contains("CAMERA") || man.contains("LOCATION"))
        assertEquals("<html></html>", f["app/src/main/assets/index.html"])
        val java = f.getValue("app/src/main/java/com/dk/made/gamex/MainActivity.java")
        assertTrue(java.contains("setAllowContentAccess(false)"))
        assertTrue(java.contains("\"DKHost\""))
        assertTrue(f.getValue("app/build.gradle").contains("applicationId 'com.dk.made.gamex'"))
        assertTrue(f.getValue("app/build.gradle").contains("versionCode 10"))
        assertTrue(f.containsKey(AppApkKit.WORKFLOW))
        assertTrue(AppApkKit.webProject("a", "b", emptyMap(), internet = true, now = 1L).getValue("app/src/main/AndroidManifest.xml").contains("INTERNET"))
    }

    @Test fun workflowBuildsAndUploads() {
        val w = AppApkKit.workflow(":app:assembleRelease", signed = true)
        assertTrue(w.startsWith("name: DK APK"))
        assertTrue(w.contains("branches: ['app-**']"))
        assertTrue(w.contains("gradle :app:assembleRelease"))
        assertTrue(w.contains("name: ${AppApkKit.ARTIFACT}"))
        assertTrue("GitHub का $ सही", w.contains("\${{ github.token }}"))
        assertFalse(w.contains("@@"))
        assertTrue("key branch push = दोबारा build नहीं", w.contains("[skip ci]"))
        assertFalse(AppApkKit.workflow("assembleDebug", signed = false).contains("keytool"))
    }

    @Test fun nativeProjectNeedsSettings() {
        assertNull(AppApkKit.nativeProject(mapOf("android/app/a.kt" to "x"), 1L))
        val n = AppApkKit.nativeProject(mapOf("android/settings.gradle.kts" to "s", "android/app/build.gradle.kts" to "b", "preview/index.html" to "p"), 1L)
        assertNotNull(n)
        assertEquals("s", n!!["settings.gradle.kts"])
        assertFalse(n.containsKey("preview/index.html"))
        assertTrue(n.getValue(AppApkKit.WORKFLOW).contains("assembleDebug"))
    }

    @Test fun fixRulesAndPrompt() {
        val known = setOf("app/build.gradle", "settings.gradle")
        assertTrue(AppApkKit.allowedFix("app/build.gradle", known))
        assertTrue(AppApkKit.allowedFix("app/src/main/java/x/A.kt", known))
        assertFalse("workflow कभी नहीं", AppApkKit.allowedFix(AppApkKit.WORKFLOW, known))
        assertFalse(AppApkKit.allowedFix(".github/workflows/x.yml", known))
        assertFalse(AppApkKit.allowedFix("../x.gradle", known))
        assertFalse(AppApkKit.allowedFix("dk.jks", known))
        assertFalse(AppApkKit.allowedFix("random.txt", known))
        val p = AppApkKit.fixPrompt("e: MainActivity.java:3 error", mapOf("app/src/main/java/MainActivity.java" to "code", AppApkKit.WORKFLOW to "wf"), 2)
        assertTrue(p.contains("round 2 of 3"))
        assertTrue(p.contains("code"))
        assertFalse(p.contains("--- " + AppApkKit.WORKFLOW))
        assertEquals(3, AppApkKit.MAX_FIXES)
        assertEquals("a.apk", AppApkKit.pickApk(listOf("x.txt", "a.apk")))
        assertNull(AppApkKit.pickApk(listOf("x.txt")))
    }

    @Test fun runnerUsesUserConfirmedInstall() {
        val s = File("src/main/java/com/dk/assistant/apk/AppApk.kt").readText()
        assertTrue(s.contains("PackageInstaller.SessionParams"))
        assertFalse("user की हाँ के बिना install नहीं", s.contains("USER_ACTION_NOT_REQUIRED"))
        assertTrue(s.contains("InstallReceiver"))
        assertTrue(s.contains("AppApkKit.MAX_FIXES"))
        assertTrue(s.contains("failureLog"))
        assertTrue(s.contains("GitHub.fromPrefs"))
        val secret = File("src/main/java/com/dk/assistant/SecretPrefs.kt").readText()
        assertTrue("GitHub token ताले में", secret.contains("\"gh_token\""))
        val studio = File("src/main/java/com/dk/assistant/studio/StudioActivity.kt").readText()
        assertTrue(studio.contains("📲 APK"))
        assertTrue(studio.contains("StudioPlan.text("))
    }
}
