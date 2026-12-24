package com.dk.assistant

import com.dk.assistant.kavach.KavachRules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 24 दिसंबर 2026 (मालिक): "कवच किसी भी ऐप को अनइंस्टॉल नहीं करने दे रहा - सिर्फ़ DK अनइंस्टॉल न हो, बाकी हर ऐप हो सके."
 * जड़: "Uninstall" दबाते ही पूरी स्क्रीन पढ़ी जाती थी; होम स्क्रीन / ऐप-सूची पर DK AI का आइकन हमेशा दिखता = हर ऐप रुकता.
 */
class KavachOtherUninstallDec24Test {
    private fun src(p: String): String =
        listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map { File(it) }.first { it.exists() }.readText()

    private val dk = "DK AI"
    private val launchers = listOf("com.google.android.apps.nexuslauncher", "com.oppo.launcher", "com.android.launcher", "com.sec.android.app.launcher", "com.miui.home.launcher")

    @Test fun otherAppPopupOnLauncherAllowed() {
        for (p in launchers) {
            assertFalse(p, KavachRules.blockClick(p, "Uninstall", listOf("App info", "Uninstall", "Widgets"), dk))
            assertFalse(p, KavachRules.blockClick(p, "Uninstall", listOf("Uninstall “Ludo King”?", "Cancel", "Uninstall"), dk))
            assertFalse(p, KavachRules.blockClick(p, "अनइंस्टॉल", listOf("ऐप की जानकारी", "अनइंस्टॉल"), dk))
        }
    }

    @Test fun dkDialogOnLauncherStillBlocked() {
        for (p in launchers) {
            assertTrue(p, KavachRules.blockClick(p, "Uninstall", listOf("Uninstall “DK AI”?", "Cancel", "Uninstall"), dk))
            assertTrue(p, KavachRules.blockClick(p, "Uninstall", listOf("Uninstall \"DK AI\"?", "Uninstall"), dk))
            assertTrue(p, KavachRules.blockClick(p, "अनइंस्टॉल", listOf("DK AI अनइंस्टॉल करें?", "अनइंस्टॉल"), dk))
        }
    }

    @Test fun otherAppUninstallDialogAllowed() {
        for (inst in KavachRules.INSTALLERS) {
            assertFalse(inst, KavachRules.blockInstaller(inst, listOf("Ludo King", "Do you want to uninstall this app?", "Cancel", "OK"), dk))
            assertFalse(inst, KavachRules.blockInstaller(inst, listOf("Uninstall Ludo King?", "OK"), dk))
            assertTrue(inst, KavachRules.blockInstaller(inst, listOf("DK AI", "Do you want to uninstall this app?", "Cancel", "OK"), dk))
            assertTrue(inst, KavachRules.blockInstaller(inst, listOf("Uninstall “DK AI”?", "OK"), dk))
        }
    }

    @Test fun appListWithDkInsideNotDanger() {
        // ऐप-सूची / अनइंस्टॉल-ऐप्स वाला पन्ना: DK AI भी सूची में, पर यह DK का पन्ना नहीं
        assertFalse(KavachRules.dkDanger(listOf("Apps", "Uninstall apps", "DK AI", "Ludo King", "WhatsApp"), dk))
        assertFalse(KavachRules.dkDanger(listOf("App management", "Disable apps", "DK AI", "Chrome"), dk))
        // DK का अपना पन्ना = अब भी रोक
        assertTrue(KavachRules.dkDanger(listOf("App info", "DK AI", "Open", "Uninstall", "Force stop"), dk))
        assertTrue(KavachRules.dkDanger(listOf("DK AI", "Force stop"), dk))
        assertTrue(KavachRules.dkDanger(listOf("Use DK AI"), dk))
    }

    @Test fun clickReadsOnlyNearbyBox() {
        assertTrue(KavachRules.small(List(KavachRules.NEAR_MAX) { "x$it" }))
        assertFalse(KavachRules.small(List(KavachRules.NEAR_MAX + 1) { "x$it" }))
        val k = src("kavach/Kavach.kt")
        assertTrue(k.contains("near(e.source)"))
        assertFalse(k.contains("(svc.rootInActiveWindow ?: e.source)?.let { collect(it, screen, 0) }"))
        assertTrue(k.contains("d.setUninstallBlocked(cn, c.packageName, on)"))
    }
}
