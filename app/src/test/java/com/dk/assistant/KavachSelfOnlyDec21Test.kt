package com.dk.assistant

import com.dk.assistant.kavach.KavachRules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 21 दिसंबर 2026 (मालिक): "DK कवच कोई भी ऐप अनइंस्टॉल नहीं होने देता - यह सिर्फ़ DK के लिए हो, बाकी ऐप अनइंस्टॉल हो सकें.
 * PIN (कवच कोड) वाला विकल्प रहे, Accessibility वाली DK की हिफ़ाज़त जैसी है वैसी रहे."
 */
class KavachSelfOnlyDec21Test {
    private fun src(p: String): String =
        listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map { File(it) }.first { it.exists() }.readText()

    private val inst = "com.google.android.packageinstaller"

    @Test fun otherAppsCanBeUninstalled() {
        for (app in listOf("Instagram", "WhatsApp", "Ludo King", "Free Fire")) {
            assertFalse(app, KavachRules.blockInstaller(inst, listOf(app, "Do you want to uninstall this app?", "Cancel", "OK"), "DK AI"))
            assertFalse(app, KavachRules.blockInstaller("com.miui.packageinstaller", listOf("$app", "अनइंस्टॉल करें?", "रद्द करें", "ठीक"), "DK AI"))
            assertFalse(app, KavachRules.blockClick("com.android.vending", "Uninstall", listOf(app, "Uninstall", "Open"), "DK AI"))
            assertFalse(app, KavachRules.blockClick("com.android.settings", "Uninstall", listOf("App info", app, "Force stop", "Uninstall"), "DK AI"))
        }
    }

    @Test fun dkCannotBeUninstalled() {
        assertTrue(KavachRules.blockInstaller(inst, listOf("DK AI", "Do you want to uninstall this app?"), "DK AI"))
        assertTrue(KavachRules.blockInstaller(inst, listOf("Uninstall DK AI?", "OK"), "DK AI"))
        assertTrue(KavachRules.blockClick("com.android.vending", "Uninstall", listOf("DK AI", "Uninstall", "Open"), "DK AI"))
        assertTrue(KavachRules.blockClick("com.sec.android.app.launcher", "Uninstall", listOf("DK AI"), "DK AI"))
        // DK के पन्ने पर Accessibility / बंद / डेटा मिटाने वाली हिफ़ाज़त वैसी ही
        assertTrue(KavachRules.dkDanger(listOf("App info", "DK AI", "Uninstall", "Force stop"), "DK AI"))
        assertTrue(KavachRules.dkDanger(listOf("DK AI", "Use DK AI", "DK AI shortcut"), "DK AI"))
        assertFalse(KavachRules.dkDanger(listOf("App info", "WhatsApp", "Uninstall", "Force stop"), "DK AI"))
    }

    @Test fun installAllowed_dkUpdateStillAllowed() {   // 24 दिसंबर 2026: इंस्टॉल अब नहीं रुकता
        assertFalse(KavachRules.blockClick("com.android.vending", "Install"))
        assertFalse(KavachRules.blockInstaller(inst, listOf("Ludo", "Do you want to install this app?"), "DK AI"))
        assertFalse(KavachRules.blockInstaller(inst, listOf("DK AI", "Do you want to update this app?"), "DK AI"))
    }

    @Test fun deviceOwner_noLongerBlocksEveryUninstall() {
        assertFalse(KavachRules.OWNER_RULES.contains("no_uninstall_apps"))
        assertFalse(KavachRules.OWNER_RULES.contains("no_control_apps"))
        assertTrue(KavachRules.OWNER_OLD_RULES.containsAll(listOf("no_uninstall_apps", "no_control_apps")))
        val k = src("kavach/Kavach.kt")
        assertTrue(k.contains("for (r in KavachRules.OWNER_OLD_RULES) try { d.clearUserRestriction(cn, r) }"))
        assertTrue(k.contains("d.setUninstallBlocked(cn, c.packageName, on)"))
        assertFalse(k.contains("DISALLOW_UNINSTALL_APPS"))
    }

    @Test fun pinOptionKept() {
        assertTrue(src("SettingsKavach.kt").contains("कवच कोड"))
        assertTrue(src("kavach/Kavach.kt").contains("fun off(c: Context, code: String): Boolean"))
    }
}
