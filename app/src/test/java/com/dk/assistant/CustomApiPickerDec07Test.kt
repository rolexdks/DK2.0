package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 7 दिसंबर 2026 (मालिक): कहीं भी (चैट / कोडिंग / कंप्यूटर / ऑल-राउंडर) डाली कस्टम API का मॉडल, मॉडल चुनने की सूचियों में दिखे
 * और चुनने पर उसी से काम हो - कोडिंग एजेंट की कंपनी/मॉडल सूची और चैट की चिप.
 */
class CustomApiPickerDec07Test {
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    private val prefs = mapOf(
        CustomApi.basePref(ApiScopes.CHAT) to "api.chat.com/v1", CustomApi.modelPref(ApiScopes.CHAT) to "chat-model",
        CustomApi.basePref(ApiScopes.CODER) to "https://code.example.com/v1/chat/completions", CustomApi.modelPref(ApiScopes.CODER) to "code-model",
        CustomApi.keyPref(ApiScopes.CODER) to "k1", CustomApi.namePref(ApiScopes.CODER) to "मेरी API",
        CustomApi.basePref(CustomApi.ALL) to "https://all.example.com/v1", CustomApi.modelPref(CustomApi.ALL) to "all-model",
    )
    private val get: (String) -> String = { prefs[it].orEmpty() }

    @Test fun listed_ownScopeFirst_andModeRespected() {
        val coder = CustomApi.listed(ApiScopes.CODER, get, false)
        assertEquals(listOf("code-model", "chat-model"), coder.map { it.model })
        assertEquals("https://code.example.com/v1", coder.first().base)
        // एक-key मोड चालू = सिर्फ़ ऑल-राउंडर वाली
        assertEquals(listOf("all-model"), CustomApi.listed(ApiScopes.CHAT, get, true).map { it.model })
        assertTrue(CustomApi.listed(ApiScopes.CHAT, { "" }, false).isEmpty())
    }

    @Test fun group_and_byModel() {
        val list = CustomApi.listed(ApiScopes.CHAT, get, false)
        val g = CustomApi.group(list)!!
        assertEquals(CustomApi.ID, g.provider)
        assertTrue(g.title.contains("कस्टम API"))
        assertEquals(listOf("chat-model", "code-model"), g.entries.map { it.model })
        assertTrue(g.entries.all { it.provider == CustomApi.ID && !it.paid && !it.supportsVoice })
        assertTrue(g.entries[1].sub.contains("मेरी API") && g.entries[1].sub.contains("code.example.com"))
        assertEquals("k1", CustomApi.byModel(list, " CODE-model ")?.key)
        assertNull(CustomApi.byModel(list, "gone"))
        assertNull(CustomApi.group(emptyList()))
    }

    @Test fun coderPick_customCompany() {
        assertEquals(CoderPick.COMPANIES + CustomApi.ID, CoderPick.ALL_COMPANIES)
        assertEquals("कस्टम API", CoderPick.label(CoderPick.CUSTOM))
        assertEquals("कस्टम", CoderPick.short(CoderPick.CUSTOM))
        val list = CustomApi.listed(ApiScopes.CODER, get, false)
        assertEquals(listOf("chat-model", "code-model"), CoderPick.customOrder(list, "chat-model").map { it.model })
        assertEquals(listOf("code-model", "chat-model"), CoderPick.customOrder(list, "पुराना").map { it.model })
    }

    @Test fun wiredIntoPickersAndRouting() {
        val sm = src("dkai/SelectedModel.kt")
        assertTrue(sm.contains("if (ch.provider == com.dk.assistant.CustomApi.ID) {"))
        assertTrue(sm.contains("Resolved(com.dk.assistant.CustomApi.provider(s), s.key, s.model, s.base, ch)"))
        assertTrue(src("dkai/DkaiSheets.kt").contains("CustomApi.group(com.dk.assistant.CustomApi.setups(c, com.dk.assistant.ApiScopes.CHAT))"))
        val p = src("CoderPick.kt")
        assertTrue(p.contains("CUSTOM -> CustomApi.setups(c, ApiScopes.CODER).map { it.model }"))
        assertTrue(p.contains("if (id == CUSTOM) return customChain(c, sink)"))
        val a = src("CodingActivity.kt")
        assertTrue(a.contains("CoderPick.ALL_COMPANIES.filter { it != CoderPick.CUSTOM || showCustom }"))
        assertTrue(src("dkai/DkaiKit.kt").contains("com.dk.assistant.CustomApi.ID -> com.dk.assistant.CustomApi.TITLE"))
    }
}
