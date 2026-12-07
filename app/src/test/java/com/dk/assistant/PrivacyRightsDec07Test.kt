package com.dk.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 7 दिसंबर 2026 (मालिक, निजता): उम्र की पुष्टि, "मेरा डेटा" देखो / मिटाओ, निजता पेज नया */
class PrivacyRightsDec07Test {
    private fun src(n: String) = listOf("src/main/java/com/dk/assistant/$n", "app/src/main/java/com/dk/assistant/$n")
        .map { File(it) }.first { it.exists() }.readText()
    private fun doc(n: String) = listOf(File("docs/$n"), File("../docs/$n")).first { it.exists() }.readText()

    @Test fun ageGateStates() {
        assertTrue(AgeGate.needsAsk(null)); assertTrue(AgeGate.needsAsk("")); assertTrue(AgeGate.needsAsk("junk"))
        assertFalse(AgeGate.needsAsk(AgeGate.ADULT)); assertFalse(AgeGate.needsAsk(AgeGate.MINOR_OK))
        assertTrue(AgeGate.isMinor(AgeGate.MINOR_OK)); assertFalse(AgeGate.isMinor(AgeGate.ADULT)); assertFalse(AgeGate.isMinor(""))
    }

    @Test fun ageGateWired() {
        assertTrue(src("MainActivity.kt").contains("AgeGate.ensure(this)"))
        assertTrue(src("RomanticPersona.kt").contains("consented(c) && !AgeGate.minor(c)"))
        assertTrue(src("SettingsVoice.kt").contains("if (AgeGate.minor(this))"))
        val g = src("AgeGate.kt")
        assertTrue(g.contains("setCancelable(false)") && g.contains("finishAffinity()") && g.contains("RomanticPersona.disable(c, minor = true)"))
    }

    @Test fun myDataButtons() {
        val s = src("SettingsMyData.kt")
        for (k in listOf("BackendApi.myData(", "BackendApi.deleteMe(", "BackendSession.signOut(", "clearApplicationUserData()")) assertTrue(k, s.contains(k))
        assertTrue(src("SettingsSystem.kt").contains("myDataCard()"))
        val api = src("backend/BackendApi.kt")
        assertTrue(api.contains("\"/me/data\"") && api.contains("\"/me/delete\"") && api.contains("put(\"confirm\", \"DELETE\")"))
        assertTrue(SettingsSearch.ENTRIES.any { it.section == "about" && it.card == "मेरा डेटा" })
    }

    @Test fun privacyPageUpdated() {
        val all = PrivacyText.PAGE.flatMap { it.lines }.joinToString("\n")
        for (k in listOf("Mistral", "OpenRouter", "Cloudflare", "सर्वर से मेरा डेटा मिटाएँ", "18 साल", "अपने डाले पते")) assertTrue(k, all.contains(k))
        val d = doc("PRIVACY.md")
        for (k in listOf("Mistral", "/me/delete", "## उम्र", "TERMS.md", "BREACH_PLAN.md")) assertTrue(k, d.contains(k))
        assertTrue(doc("TERMS.md").isNotBlank()); assertTrue(doc("BREACH_PLAN.md").contains("72"))
    }
}
