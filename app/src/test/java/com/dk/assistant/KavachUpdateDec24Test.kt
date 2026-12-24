package com.dk.assistant

import com.dk.assistant.kavach.KavachRules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 24 दिसंबर 2026 (मालिक): "DK कवच DK का अपडेट भी नहीं करने देता - उसे सही करो. सिर्फ़ Accessibility बंद न करने दे
 * और DK को अनइंस्टॉल न करने दे."
 * जड़: (1) इंस्टॉलर के "Install" बटन (कई फ़ोन पर अपडेट का बटन यही) दबाते ही रोक, (2) "Update DK AI?" जैसा डिब्बा - DK का नाम
 * पूरी पंक्ति न होने से रोक, (3) Device Owner पर "no_install_apps" - Android इससे हर अपडेट भी रोकता है.
 */
class KavachUpdateDec24Test {
    private fun src(p: String): String =
        listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map { File(it) }.first { it.exists() }.readText()

    private val dk = "DK AI"

    @Test fun dkUpdateNeverBlocked() {
        for (inst in KavachRules.INSTALLERS) {
            assertFalse(inst, KavachRules.blockInstaller(inst, listOf("DK AI", "Do you want to update this app?", "Cancel", "Update"), dk))
            assertFalse(inst, KavachRules.blockInstaller(inst, listOf("Update DK AI?", "Cancel", "Update"), dk))
            assertFalse(inst, KavachRules.blockInstaller(inst, listOf("DK AI", "Do you want to install an update to this existing application?", "Install"), dk))
            assertFalse(inst, KavachRules.blockInstaller(inst, listOf("DK AI", "क्या आप इस ऐप को अपडेट करना चाहते हैं?", "अपडेट करें"), dk))
            assertFalse(inst, KavachRules.blockInstaller(inst, listOf("DK AI", "Installing…"), dk))
            assertFalse(inst, KavachRules.blockInstaller(inst, listOf("DK AI", "App installed.", "Done", "Open"), dk))
            assertFalse(inst, KavachRules.blockClick(inst, "Install", listOf("DK AI", "Install"), dk))
            assertFalse(inst, KavachRules.blockClick(inst, "Update", listOf("DK AI", "Update"), dk))
            assertFalse(inst, KavachRules.blockClick(inst, "इंस्टॉल करें", listOf("DK AI"), dk))
        }
    }

    @Test fun otherInstallsAndUpdatesAllowed() {
        assertFalse(KavachRules.blockClick("com.android.vending", "Install"))
        assertFalse(KavachRules.blockClick("com.android.vending", "Update"))
        assertFalse(KavachRules.blockInstaller("com.google.android.packageinstaller", listOf("Ludo", "Do you want to install this app?"), dk))
        assertFalse(KavachRules.blockInstaller("com.google.android.packageinstaller", listOf("WhatsApp", "Do you want to update this app?"), dk))
    }

    @Test fun dkUninstallStillBlocked() {
        val inst = "com.google.android.packageinstaller"
        assertTrue(KavachRules.blockInstaller(inst, listOf("DK AI", "Do you want to uninstall this app?"), dk))
        assertTrue(KavachRules.blockInstaller(inst, listOf("Uninstall DK AI?", "OK"), dk))
        assertTrue(KavachRules.blockInstaller("com.miui.packageinstaller", listOf("DK AI", "अनइंस्टॉल करें?"), dk))
        assertTrue(KavachRules.blockClick("com.android.settings", "Uninstall", listOf("App info", "DK AI", "Uninstall"), dk))
        assertTrue(KavachRules.blockClick("com.sec.android.app.launcher", "Uninstall", listOf("DK AI"), dk))
        assertFalse(KavachRules.blockInstaller(inst, listOf("Ludo", "Do you want to uninstall this app?"), dk))
    }

    @Test fun dkAccessibilityOffStillBlocked() {
        assertTrue(KavachRules.dkDanger(listOf("Use DK AI"), dk))
        assertTrue(KavachRules.dkDanger(listOf("Turn off DK AI?"), dk))
        assertTrue(KavachRules.dkDanger(listOf("DK AI को बंद करें?"), dk))
    }

    @Test fun deviceOwnerDoesNotBlockInstallOrUpdate() {
        assertFalse(KavachRules.OWNER_RULES.contains("no_install_apps"))
        assertFalse(KavachRules.OWNER_RULES.contains("no_install_unknown_sources"))
        assertTrue(KavachRules.OWNER_RULES.contains("no_safe_boot"))
        assertTrue(KavachRules.OWNER_OLD_RULES.containsAll(listOf("no_install_apps", "no_install_unknown_sources")))
        val k = src("kavach/Kavach.kt")
        assertTrue(k.contains("d.setUninstallBlocked(cn, c.packageName, on)"))
        assertFalse(k.contains("KavachRules.KILA_WARN)"))
    }
}
