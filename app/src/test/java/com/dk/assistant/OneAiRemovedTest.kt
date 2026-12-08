package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 8 दिसंबर 2026 (मालिक): "एक key वाली" पुरानी AI कंपनी ऐप से पूरी हटी - सेटिंग, provider/मॉडल सूची, base URL, keys.
 * पुराना सेव चुनाव = अपने-आप दूसरे चालू provider पर ([RemovedProviders]).
 */
class OneAiRemovedTest {
    private val main = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }

    @Test fun noTraceInAppSources() {
        assertFalse(File(main, "com/dk/assistant/OneAi.kt").exists())
        val bad = Regex("oneai|one ai|oneapikey|oneaiapikey", RegexOption.IGNORE_CASE)
        val hits = main.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name != "RemovedProviders.kt" }
            .filter { bad.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(emptyList<String>(), hits)
        assertFalse("oneai" in CoderPick.ALL_COMPANIES)
        assertFalse(Providers.all.any { it.id == "oneai" })
    }

    @Test fun oldChoiceMovesToWorkingProvider() {
        assertEquals("groq", RemovedProviders.coderTarget("oneai", CoderPick.ALL_COMPANIES) { it == "groq" || it == "zai" })
        assertEquals(CoderPick.CUSTOM, RemovedProviders.coderTarget(" oneai ", CoderPick.ALL_COMPANIES) { it == CoderPick.CUSTOM })
        assertEquals(CoderPick.NONE, RemovedProviders.coderTarget("oneai", CoderPick.ALL_COMPANIES) { false })
        assertNull("दूसरी कंपनी चुनी = कुछ नहीं बदलता", RemovedProviders.coderTarget("gemini", CoderPick.ALL_COMPANIES) { true })
        val old = RemovedProviders.oldPrefs()
        assertTrue("one_key_oneai" in old && "key_oneai" in old && "coder_key_oneai" in old && "models_oneai" in old)
        assertTrue(old.none { it == "key_gemini" || it.contains("custom_api") })
        val app = listOf(File(main, "com/dk/assistant/DKApp.kt")).first().readText()
        assertTrue(app.contains("RemovedProviders.run(this)"))
    }
}
