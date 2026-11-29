package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 29 नवंबर 2026 (मालिक): "निजता GitHub पर नहीं खुलनी चाहिए - सेटिंग → अबाउट → प्राइवेसी के अंदर ही सब हो" */
class PrivacyInAppNov29Test {
    private fun src(n: String) = listOf("src/main/java/com/dk/assistant/$n", "app/src/main/java/com/dk/assistant/$n")
        .map { java.io.File(it) }.first { it.exists() }.readText()

    @Test fun fullPageIsInApp() {
        val parts = PrivacyText.PAGE
        assertEquals(5, parts.size)
        assertEquals("आपका डेटा आपका है", parts[0].title)
        val all = parts.flatMap { it.lines }.joinToString("\n")
        for (k in listOf("Keystore", "VoiceVault", "Notifications", "open-meteo", "GitHub", "crash", "Firebase", "uninstall",
                "DK सर्वर आपकी बातचीत सेव नहीं करता", "SHA-256", "भूल जाओ"))
            assertTrue(k, all.contains(k))
        assertTrue(parts.all { it.lines.isNotEmpty() })
    }

    @Test fun noGithubOpen() {
        val sys = src("SettingsSystem.kt")
        assertFalse(sys.contains("PrivacyText.URL"))
        assertFalse(src("PrivacyText.kt").contains("blob/main/docs/PRIVACY.md"))
        assertTrue(sys.contains("putExtra(\"section\", \"privacy\")"))
        assertTrue(sys.contains("internal fun SettingsActivity.secPrivacyPage()"))
        assertTrue(src("SettingsActivity.kt").contains("\"privacy\" -> { title.text = \"निजता (Privacy)\"; secPrivacyPage() }"))
    }
}
