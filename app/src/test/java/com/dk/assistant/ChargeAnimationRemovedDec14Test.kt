package com.dk.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 14 दिसंबर 2026 (मालिक: "DK चार्जिंग एनिमेशन को पूरी तरह से हटा दो"):
 * चार्जिंग एनिमेशन का कोई हिस्सा (स्क्रीन, receiver, सेटिंग, खोज, आइकन) ऐप में वापस न आए.
 */
class ChargeAnimationRemovedDec14Test {
    private fun src(p: String) = listOf(File(p), File("app/$p")).first { it.exists() }

    @Test fun noChargeClasses() {
        for (n in listOf("ChargeActivity", "ChargeWatch", "ChargePrefs", "ChargeSceneView", "ChargeThemes")) {
            val found = runCatching { Class.forName("com.dk.assistant.charge.$n") }.isSuccess
            assertFalse("$n अभी भी है", found)
        }
        assertFalse(File(src("src/main/java/com/dk/assistant"), "charge").exists())
    }

    @Test fun noChargeInManifestOrSettings() {
        assertFalse(src("src/main/AndroidManifest.xml").readText().contains("ChargeActivity"))
        val dir = src("src/main/java/com/dk/assistant")
        for (f in listOf("SettingsActivity.kt", "SettingsSearch.kt", "SettingsWidgets.kt")) {
            val t = File(dir, f).readText()
            assertFalse("$f में चार्जिंग एनिमेशन", t.contains("चार्जिंग एनिमेशन") || t.contains("\"charge\""))
        }
        assertFalse(File(src("src/main/res/drawable"), "ic_s_charge.xml").exists())
    }

    @Test fun oldPhoneDataCleaned() {
        val t = File(src("src/main/java/com/dk/assistant"), "DKApp.kt").readText()
        assertTrue(t.contains("deleteSharedPreferences(\"dk_charge\")"))
        assertTrue(t.contains("deleteNotificationChannel(\"dk_charge\")"))
    }
}
