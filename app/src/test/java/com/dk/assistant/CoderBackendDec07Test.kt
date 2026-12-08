package com.dk.assistant

import com.dk.assistant.backend.BackendWire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 7 दिसंबर 2026 (मालिक): कोडिंग एजेंट की "कंपनी चुनें" सूची में DK backend की API ("Coarena · DK Backend" ...),
 * सिर्फ़ Boss के लिए, सिर्फ़ free tier वाले मॉडल (सर्वर की सूची से - वहाँ बदले तो यहाँ भी).
 */
class CoderBackendDec07Test {
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    private val list = listOf(
        "dk" to "@cf/google/gemma-4-26b-a4b-it",
        "gemini" to "gemini-3.8-flash",
        "coarena" to "gpt-6-luna", "coarena" to "gemini-3-8-flash", "coarena" to "deepseek-v4-1-flash-1017",
        "groq-llama-8b" to "llama-3.1-8b-instant",
        "anthropic" to "claude-opus-5-5",
        "openai" to "gpt-6-astra",
    )
    private val paid = setOf("anthropic" to "claude-opus-5-5", "openai" to "gpt-6-astra")

    @Test fun label_and_id() {
        val id = CoderBackend.idOf("coarena")
        assertEquals("dkb:coarena", id)
        assertTrue(CoderBackend.isId(id))
        assertFalse(CoderBackend.isId("coarena"))
        assertFalse(CoderBackend.isId("dkb:"))
        assertEquals("Coarena · DK Backend", CoderBackend.label(id))
        assertEquals("Coarena · DK Backend", CoderPick.label(id))
        assertEquals("Google Gemini · DK Backend", CoderPick.label("dkb:gemini"))
        assertEquals("Coarena·DK", CoderPick.short(id))
        // पुरानी सूची (8 दिसंबर 2026: हटाई कंपनी के बिना)
        assertEquals(listOf("gemini", "groq", "openrouter", "zai", "nvidia"), CoderPick.COMPANIES)
        assertFalse(CoderPick.ALL_COMPANIES.any { CoderBackend.isId(it) })
    }

    @Test fun onlyChainCompanies_onlyFreeModels() {
        val chain = listOf("gemini", "coarena", "anthropic", "openai")
        assertEquals(listOf("dkb:gemini", "dkb:coarena"), CoderBackend.companiesOf(list, paid, chain))
        assertEquals(listOf("gpt-6-luna", "gemini-3-8-flash", "deepseek-v4-1-flash-1017"), CoderBackend.modelsOf("dkb:coarena", list, paid))
        assertTrue(CoderBackend.modelsOf("dkb:anthropic", list, paid).isEmpty())
        // पुराना सर्वर (chain_ids नहीं) = जानी-पहचानी कड़ियाँ; DK LLM / चैट वाले चरण नहीं
        val old = CoderBackend.companiesOf(list, paid, emptyList())
        assertTrue("dkb:coarena" in old && "dkb:gemini" in old)
        assertFalse("dkb:dk" in old || "dkb:groq-llama-8b" in old)
    }

    @Test fun freeListChanges_followServer() {
        val now = listOf("coarena" to "gemini-3-8-flash", "coarena" to "nova-2-lite")
        assertEquals(listOf("gemini-3-8-flash", "nova-2-lite"), CoderBackend.modelsOf("dkb:coarena", now, emptySet()))
    }

    @Test fun chainIds_parse() {
        assertEquals(listOf("gemini", "coarena"), BackendWire.chainIds("""{"models":[],"chain_ids":["gemini","coarena","gemini",""]}"""))
        assertTrue(BackendWire.chainIds("""{"models":[]}""").isEmpty())
        assertTrue(BackendWire.chainIds("not json").isEmpty())
    }

    @Test fun bossOnly_pinned_noKey() {
        val b = src("CoderBackend.kt")
        assertTrue(b.contains("fun allowed(c: Context): Boolean = AiRouter.backendReady() && DkAiModels.paidAllowed(c)"))
        assertTrue(b.contains("BackendAiClient(c.applicationContext, AiRouter.Task.CODER, providerOf(id), model, pinned = true)"))
        assertTrue(src("AiRouter.kt").contains("if (pinned && !first.isNullOrBlank()) put(\"chain\", org.json.JSONArray().put(first))"))
        val p = src("CoderPick.kt")
        assertTrue(p.contains("id in ALL_COMPANIES || (CoderBackend.isId(id) && CoderBackend.allowed(c))"))
        assertTrue(p.contains("if (CoderBackend.isId(id)) return backendChain(c, id, sink)"))
        assertTrue(src("CoderAi.kt").contains("if (CoderBackend.isId(provider.id)) return CoderBackend.chat("))
        assertTrue(src("CodingActivity.kt").contains("val backend = CoderBackend.companies(this)"))
        assertTrue(src("dkai/DkAiModels.kt").contains("putString(PREF_CHAIN, chainIds.joinToString(\"\\n\"))"))
    }
}
