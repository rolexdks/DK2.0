package com.dk.assistant

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 7 दिसंबर 2026 (शाम, मालिक): WRITE_SECURE_SETTINGS बिना PC (Shizuku), पॉपअप सिर्फ़ ज़रूरत पर, "बाद में" = 7 दिन.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SecureSetupDec07Test {
    private val c: Context get() = ApplicationProvider.getApplicationContext()
    private val day = 24L * 3_600_000L

    private fun file(p: String): String = listOf(File(p), File("app/$p")).first { it.exists() }.readText()

    @Test fun grantCommand() {
        assertEquals("pm grant com.dk.assistant android.permission.WRITE_SECURE_SETTINGS", SecureGrantRules.grantCmd("com.dk.assistant"))
    }

    @Test fun shizukuStates() {
        assertEquals(SecureGrantRules.Shz.NOT_INSTALLED, SecureGrantRules.shizukuState(false, false, false, false))
        assertEquals(SecureGrantRules.Shz.NOT_RUNNING, SecureGrantRules.shizukuState(true, false, false, false))
        assertEquals(SecureGrantRules.Shz.NO_PERMISSION, SecureGrantRules.shizukuState(true, true, false, false))
        assertEquals(SecureGrantRules.Shz.READY, SecureGrantRules.shizukuState(true, true, false, true))
        assertEquals(SecureGrantRules.Shz.OLD, SecureGrantRules.shizukuState(true, true, true, true))
        SecureGrantRules.Shz.values().forEach { assertTrue(SecureGrantRules.hint(it).isNotBlank()) }
    }

    @Test fun popupRules() {
        val now = 100 * day
        // सब ठीक = कभी नहीं
        assertFalse(SecureGrantRules.shouldPopup(true, true, false, false, false, 0L, now))
        // पहली बार कमी = एक बार
        assertTrue(SecureGrantRules.shouldPopup(false, false, false, false, false, 0L, now))
        // एक बार दिखा, कुछ नहीं हटा = हर बार ऐप खुलने पर नहीं
        assertFalse(SecureGrantRules.shouldPopup(false, false, false, false, true, 0L, now))
        // "बाद में" = 7 दिन नहीं, इजाज़त हटी हो तब भी
        assertFalse(SecureGrantRules.shouldPopup(false, false, true, true, true, now + 1, now))
        // 7 दिन पूरे, अब भी कमी = एक बार फिर
        assertTrue(SecureGrantRules.shouldPopup(false, true, false, true, true, now - 1, now))
        // इजाज़त सच में हटी (पहले थी, अब नहीं)
        assertTrue(SecureGrantRules.shouldPopup(true, false, true, true, true, 0L, now))
        assertTrue(SecureGrantRules.shouldPopup(false, true, true, true, true, 0L, now))
        assertEquals(7 * day, SecureGrantRules.SNOOZE_MS)
    }

    @Test fun popupMemoryOnPhone() {
        val now = 50 * day
        assertTrue("पहली बार", SecureGrant.popupNow(c, now))
        assertFalse("दोबारा खोला = नहीं", SecureGrant.popupNow(c, now + 1))
        SecureGrant.snooze(c, now)
        assertFalse(SecureGrant.popupNow(c, now + 6 * day))
        assertTrue("7 दिन बाद एक बार", SecureGrant.popupNow(c, now + 7 * day + 1))
        assertFalse(SecureGrant.popupNow(c, now + 7 * day + 2))
    }

    @Test fun wiring() {
        val g = file("build.gradle.kts")
        assertTrue(g.contains("dev.rikka.shizuku:api:13.1.5") && g.contains("dev.rikka.shizuku:provider:13.1.5"))
        val m = file("src/main/AndroidManifest.xml")
        assertTrue(m.contains("rikka.shizuku.ShizukuProvider") && m.contains(".SecureSetupActivity"))
        assertTrue(m.contains("android.permission.WRITE_SECURE_SETTINGS"))
        val s = file("src/main/java/com/dk/assistant/Setup.kt")
        assertTrue(s.contains("SecureGrant.popupNow(a)") && s.contains("\"सेटअप शुरू करो\"") && s.contains("SecureGrant.snooze(a)"))
        assertTrue(file("src/main/java/com/dk/assistant/SettingsSystem.kt").contains("एक बार का सेटअप (बिना PC)"))
        assertTrue(file("proguard-rules.pro").contains("rikka.shizuku"))
        assertTrue(SecureSetupActivity.STEPS.contains("बिल्ड नंबर") && SecureSetupActivity.STEPS.contains("वायरलेस डीबगिंग") && SecureSetupActivity.STEPS.contains("6 अंकों"))
    }
}
