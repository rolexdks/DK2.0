package com.dk.assistant

import com.dk.assistant.kavach.KavachRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 19 दिसंबर 2026 (मालिक): DK कवच = ऊर्जा कवच (गंदी सर्च / साइट) + ऐप किला (इंस्टॉल / अनइंस्टॉल रोक) + कवच कोड */
class KavachDec19Test {
    private fun src(p: String): String =
        listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map { File(it) }.first { it.exists() }.readText()

    @Test fun names() {
        assertEquals("DK ऊर्जा कवच", KavachRules.URJA)
        assertEquals("DK ऐप किला", KavachRules.KILA)
        assertTrue(KavachRules.URJA_WARN.contains("नहीं करने दूँगा") && KavachRules.URJA_WARN.contains("ऊर्जा"))
        assertTrue(KavachRules.KILA_WARN.contains("इजाज़त") && KavachRules.KILA_WARN.contains("इंस्टॉल"))
        assertTrue(KavachRules.SELF_WARN.contains("अनइंस्टॉल"))
    }

    @Test fun dirtySearchesBlocked() {
        for (t in listOf("pornhub", "free porn", "P O R N", "p0rn", "x-videos", "xnxx.com", "https://www.xvideos.com/abc", "sex video",
            "desi mms", "bf video", "blue film", "सेक्स वीडियो", "चुदाई", "nude girls", "hot bhabhi", "onlyfans leak", "18+ video")) {
            assertTrue(t, KavachRules.dirty(t))
        }
    }

    @Test fun earlyWhileTyping() {
        for (t in listOf("xvid", "xnx", "xxx", "porn", "brazz", "henta", "पोर्")) assertTrue(t, KavachRules.dirty(t, typing = true))
        // आम शुरुआत नहीं रुकती
        for (t in listOf("se", "po", "por", "xv", "xvi", "sea", "port", "पोर", "सेक्"))
            assertFalse(t, KavachRules.dirty(t, typing = true))
    }

    @Test fun normalSearchesAllowed() {
        for (t in listOf("weather nashik", "search", "portal login", "Essex county", "chutney recipe", "photo video editor", "bf meaning",
            "hot coffee", "Louis XVI", "sector 5", "पोरबंदर", "सेक्टर 12", "blue whale", "https://www.google.com/search?q=cricket score",
            "adult education", "sexton", "", null)) {
            assertFalse(t.toString(), KavachRules.dirty(t))
        }
    }

    @Test fun installUninstall() {
        assertFalse(KavachRules.blockClick("com.android.vending", "Install"))   // 24 दिसंबर 2026: इंस्टॉल अब नहीं रुकता
        // 21 दिसंबर 2026 (मालिक): अनइंस्टॉल सिर्फ़ DK का रुके - बाकी ऐप का चले
        assertFalse(KavachRules.blockClick("com.android.vending", "Uninstall", listOf("Instagram", "Uninstall", "Open"), "DK AI"))
        assertTrue(KavachRules.blockClick("com.android.vending", "Uninstall", listOf("DK AI", "Uninstall", "Open"), "DK AI"))
        assertFalse(KavachRules.blockClick("com.android.settings", "अनइंस्टॉल करें", listOf("App info", "WhatsApp"), "DK AI"))
        assertTrue(KavachRules.blockClick("com.android.settings", "अनइंस्टॉल करें", listOf("App info", "DK AI"), "DK AI"))
        assertFalse(KavachRules.blockClick("com.sec.android.app.launcher", "Uninstall", listOf("Ludo"), "DK AI"))
        assertTrue(KavachRules.blockClick("com.sec.android.app.launcher", "Uninstall", listOf("DK AI"), "DK AI"))
        assertFalse(KavachRules.blockClick("com.android.vending", "Update"))
        assertFalse(KavachRules.blockClick("com.android.vending", "Open"))
        assertFalse(KavachRules.blockClick("com.whatsapp", "Install"))
        // इंस्टॉलर का खाना
        assertFalse(KavachRules.blockInstaller("com.google.android.packageinstaller", listOf("Instagram", "Do you want to uninstall this app?"), "DK AI"))
        assertFalse(KavachRules.blockInstaller("com.google.android.packageinstaller", listOf("Ludo", "Do you want to install this app?"), "DK AI"))
        assertTrue(KavachRules.blockInstaller("com.google.android.packageinstaller", listOf("DK AI", "Do you want to uninstall this app?"), "DK AI"))
        // DK का अपना अपडेट चले
        assertFalse(KavachRules.blockInstaller("com.google.android.packageinstaller", listOf("DK AI", "Do you want to update this app?"), "DK AI"))
        assertFalse(KavachRules.blockInstaller("com.whatsapp", listOf("uninstall"), "DK AI"))
    }

    @Test fun dkSelfProtected() {
        assertTrue(KavachRules.dkDanger(listOf("App info", "DK AI", "Open", "Uninstall", "Force stop"), "DK AI"))
        assertTrue(KavachRules.dkDanger(listOf("DK AI", "Use DK AI", "DK AI shortcut"), "DK AI"))
        assertTrue(KavachRules.dkDanger(listOf("Stop DK AI?", "Cancel", "Stop"), "DK AI"))
        assertTrue(KavachRules.dkDanger(listOf("DK AI", "Deactivate this device admin app"), "DK AI"))
        assertFalse(KavachRules.dkDanger(listOf("App info", "WhatsApp", "Uninstall", "Force stop"), "DK AI"))
        assertFalse(KavachRules.dkDanger(listOf("Wi-Fi", "Bluetooth"), "DK AI"))
    }

    @Test fun code() {
        assertTrue(KavachRules.codeOk("4821"))
        assertTrue(KavachRules.codeOk("48213397"))
        assertFalse(KavachRules.codeOk("482"))
        assertFalse(KavachRules.codeOk("482133971"))
        assertFalse(KavachRules.codeOk("48a1"))
    }

    @Test fun wiredIn() {
        val a = src("DKAccessibilityService.kt")
        val k = a.indexOf("kavach.Kavach.onEvent(this, event)")
        assertTrue(k > 0 && k < a.indexOf("UiPulse.onEvent(event.eventType)"))     // UiPulse से पहले - CONTENT_CHANGED ज़रूर मिले
        assertTrue(a.contains("kavach.Kavach.refreshEvents(this)"))
        val kv = src("kavach/Kavach.kt")
        assertTrue(kv.contains("GLOBAL_ACTION_HOME") && kv.contains("TYPE_ACCESSIBILITY_OVERLAY") && kv.contains("TYPE_VIEW_TEXT_CHANGED"))
        assertTrue(kv.contains("if (!check(c, code)) return false"))                  // बंद सिर्फ़ कोड से
        assertTrue(kv.contains("KavachRules.OWNER_OLD_RULES") && kv.contains("setUninstallBlocked"))   // 21 दिसंबर: हर ऐप का अनइंस्टॉल-रोक हटा, सिर्फ़ DK
        assertTrue(SecretNames.isSecret(com.dk.assistant.kavach.Kavach.K_CODE))     // कोड ताले में
        val s = src("SettingsKavach.kt")
        assertTrue(s.contains("BiometricPrompt") && s.contains("DEVICE_CREDENTIAL") && s.contains("Kavach.codeAfterPhoneLock"))
        assertTrue(src("SettingsActivity.kt").contains("\"kavach\" -> { title.text = \"DK कवच\"; secKavach() }"))
        assertEquals("DK कवच", SettingsSearch.SECTIONS["kavach"])
    }

    @Test fun oneToggleOnByDefaultCode1234() {
        val kv = src("kavach/Kavach.kt")
        assertTrue(kv.contains("fun enabled(c: Context) = Prefs.bool(c, K_ON, true)"))   // बाय डिफ़ॉल्ट चालू
        assertTrue(kv.contains("fun urja(c: Context) = enabled(c)") && kv.contains("fun kila(c: Context) = enabled(c)"))   // एक टॉगल = दोनों
        assertEquals("1234", com.dk.assistant.kavach.Kavach.DEFAULT_CODE)
        assertTrue(src("SettingsKavach.kt").contains("Kavach.DEFAULT_CODE") && src("SettingsKavach.kt").contains("\"कोड बदलें\""))
    }

    @Test fun viralMmsAndMoreWordsBlocked() {
        for (t in listOf("priya viral mms", "mms leak video", "M.M.S video", "एमएमएस वायरल", "college girl mms", "https://site.com/viral-mms-123",
            "call girl nashik", "ullu web series", "suhagrat video", "undress ai", "kand video", "leaked video", "नंगा वीडियो", "xxnx", "missav", "कॉल गर्ल")) {
            assertTrue(t, KavachRules.dirty(t)); assertTrue(t, KavachRules.dirtyPage(t))
        }
        for (t in listOf("mms settings jio", "send mms", "jerome powell", "menu video", "screenshot video", "plan b for exam", "girls video song",
            "Private video", "escort car", "twitter video download", "night video camera", "x ray video")) {
            assertFalse(t, KavachRules.dirty(t)); assertFalse(t, KavachRules.dirtyPage(t))
        }
        assertFalse(KavachRules.dirtyPage("sex ratio india news"))                    // पन्ने की ख़बर नहीं रुकती
        assertTrue(KavachRules.browser("com.google.android.googlequicksearchbox") && KavachRules.browser("mark.via.gp"))
        assertTrue("org.telegram.messenger" in KavachRules.VIDEO_APPS)
        assertTrue(src("kavach/Kavach.kt").contains("KavachRules.dirtyPage(it)"))
    }
}
