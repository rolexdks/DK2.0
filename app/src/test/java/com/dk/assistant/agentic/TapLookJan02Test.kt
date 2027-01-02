package com.dk.assistant.agentic

import com.dk.assistant.LocalRouter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 2 जनवरी 2027 (मालिक): "X पर टैप करो" = "नहीं दिख रहा" नहीं, स्क्रीनशॉट देखकर टैप; पूरा लॉगिन स्टेप बाय स्टेप */
class TapLookJan02Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    @Test fun notInTreeGoesToAgent() {
        val r = TapLook.notInTree("Login with Google")
        assertFalse(LocalRouter.final(r))          // आख़िरी नहीं = एजेंट संभाले
        assertNull(LocalRouter.userText(r))        // मालिक को "नहीं दिखा" नहीं बोला जाता
        assertTrue(r.startsWith("ERROR"))
    }

    @Test fun tapWantsShot() {
        assertTrue(TapLook.wants("Login with Google पर टैप करो"))
        assertTrue(TapLook.wants("tap on continue"))
        assertTrue(TapLook.wants("वो नीला बटन दबा दो"))
        assertFalse(TapLook.wants("आज मौसम कैसा है"))
    }

    @Test fun loginNoteUsesEmail() {
        val n = TapLook.note("Chrome में ST Pro खोलो और Google से लॉगिन करो rolex.dk@gmail.com से")
        assertTrue(n.contains("rolex.dk@gmail.com"))
        assertTrue(n.contains("LOGIN RULE"))
        assertTrue(TapLook.note("Continue पर टैप करो").contains("TAP RULE"))
        assertTrue(TapLook.note("मौसम बताओ").isEmpty())
    }

    @Test fun wiring() {
        assertTrue(src("OfflineExec.kt").contains("TapLook.notInTree(text)"))
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("var wantShot = com.dk.assistant.agentic.TapLook.wants(goal)"))
        assertTrue(r.contains("TapLook.note(goal0)"))
        assertTrue(src("GeminiLiveSetup.kt").contains("never say you cannot see it"))
    }
}
