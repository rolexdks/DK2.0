package com.dk.assistant

import com.dk.assistant.kavach.KavachRules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 22 दिसंबर 2026 (मालिक): कवच चालू हो तो DK की Accessibility बंद न हो सके - हिंदी फ़ोन, Samsung, स्विच दबाना */
class KavachA11yLockDec22Test {
    private fun src(name: String) = listOf(File("src/main/java/com/dk/assistant/$name"), File("app/src/main/java/com/dk/assistant/$name"))
        .first { it.exists() }.readText()

    @Test fun hindiAccessibilityPageIsBlocked() {
        assertTrue(KavachRules.dkDanger(listOf("DK AI", "DK AI का इस्तेमाल करें", "DK AI शॉर्टकट"), "DK AI"))
        assertTrue(KavachRules.dkDanger(listOf("DK AI का इस्तेमाल करें"), "DK AI"))
        assertTrue(KavachRules.dkDanger(listOf("DK AI शॉर्टकट"), "DK AI"))
    }

    @Test fun turnOffDialogIsBlockedInAnyWording() {
        assertTrue(KavachRules.dkDanger(listOf("DK AI को बंद करें?", "रद्द करें", "बंद करें"), "DK AI"))
        assertTrue(KavachRules.dkDanger(listOf("Turn off DK AI?", "Cancel", "Turn off"), "DK AI"))
        assertTrue(KavachRules.dkDanger(listOf("Stop DK AI?", "Cancel", "Stop"), "DK AI"))
        assertTrue(KavachRules.dkDanger(listOf("Disable DK AI?"), "DK AI"))
    }

    @Test fun switchClickTextIsDanger() {
        assertTrue(KavachRules.dkDanger(listOf("Use DK AI"), "DK AI"))
        assertFalse(KavachRules.dkDanger(listOf("DK AI"), "DK AI"))
    }

    @Test fun otherAppsAndPagesStayFree() {
        assertFalse(KavachRules.dkDanger(listOf("TalkBack", "TalkBack का इस्तेमाल करें", "बंद करें"), "DK AI"))
        assertFalse(KavachRules.dkDanger(listOf("Wi-Fi", "Bluetooth", "बंद"), "DK AI"))
        assertFalse(KavachRules.dkDanger(listOf("DK AI", "DK AI आपकी आवाज़ से फ़ोन कंट्रोल करता है: स्क्रीन पढ़ना, क्लिक, टाइप, स्क्रॉल और ऐप खोलना।"), "DK AI"))
    }

    @Test fun samsungAccessibilityAppIsWatched() {
        assertTrue(KavachRules.settingsPkg("com.samsung.accessibility"))
        assertTrue(KavachRules.settingsPkg("com.android.settings"))
        assertTrue(KavachRules.settingsPkg("com.vivo.settings"))
        assertFalse(KavachRules.settingsPkg("com.whatsapp"))
    }

    @Test fun kavachUsesSettingsPkgAndBlocksSwitchClick() {
        val k = src("kavach/Kavach.kt")
        assertTrue(k.contains("val set = KavachRules.settingsPkg(pkg)"))
        assertTrue(k.contains("KavachRules.settingsPkg(pkg) && l != null && KavachRules.dkDanger(listOf(l), label)"))
    }
}
