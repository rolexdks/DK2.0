package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 7 दिसंबर 2026 (मालिक): सेव की हर कस्टम API उन सभी जगहों पर चुनने को जहाँ provider चुना जाता है
 * (चैट की चिप, कोडिंग एजेंट, DK कंप्यूटर, fallback) - और चुनने पर उसी से काम.
 */
class CustomApiPickerDec07Test {
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    private val prefs = mapOf(
        CustomApi.LIST_PREF to CustomApi.encode(listOf(
            CustomApi.Meta("c1", "मेरी API", "https://code.example.com/v1", "code-model"),
            CustomApi.Meta("c2", "", "https://api.chat.com/v1", "chat-model"),
        )),
        CustomApi.keyPref("c1") to "k1",
    )
    private val get: (String) -> String = { prefs[it].orEmpty() }

    @Test fun savedListInOrderWithKeys() {
        val list = CustomApi.setups(get)
        assertEquals(listOf("code-model", "chat-model"), list.map { it.model })
        assertEquals("k1", list.first().key)
        assertEquals("", list[1].key)
        assertTrue(CustomApi.setups { "" }.isEmpty())
    }

    @Test fun group_and_byModel() {
        val list = CustomApi.setups(get)
        val g = CustomApi.group(list)!!
        assertEquals(CustomApi.ID, g.provider)
        assertTrue(g.title.contains("कस्टम API"))
        assertEquals(listOf("code-model", "chat-model"), g.entries.map { it.model })
        assertTrue(g.entries.all { it.provider == CustomApi.ID && !it.paid && !it.supportsVoice })
        assertTrue(g.entries[0].sub.contains("मेरी API") && g.entries[0].sub.contains("code.example.com"))
        assertEquals("k1", CustomApi.byModel(list, " CODE-model ")?.key)
        assertNull(CustomApi.byModel(list, "gone"))
        assertNull(CustomApi.group(emptyList()))
    }

    @Test fun coderPick_customCompany() {
        assertEquals(CoderPick.COMPANIES + CustomApi.ID, CoderPick.ALL_COMPANIES)
        assertEquals("कस्टम API", CoderPick.label(CoderPick.CUSTOM))
        assertEquals("कस्टम", CoderPick.short(CoderPick.CUSTOM))
        val list = CustomApi.setups(get)
        assertEquals(listOf("chat-model", "code-model"), CoderPick.customOrder(list, "chat-model").map { it.model })
        assertEquals(listOf("code-model", "chat-model"), CoderPick.customOrder(list, "पुराना").map { it.model })
    }

    @Test fun wiredIntoPickersAndRouting() {
        val sm = src("dkai/SelectedModel.kt")
        assertTrue(sm.contains("if (ch.provider == com.dk.assistant.CustomApi.ID) {"))
        assertTrue(sm.contains("Resolved(com.dk.assistant.CustomApi.provider(s), s.key, s.model, s.base, ch)"))
        assertTrue(src("dkai/DkaiSheets.kt").contains("CustomApi.group(com.dk.assistant.CustomApi.setups(c, com.dk.assistant.ApiScopes.CHAT))"))
        val p = src("CoderPick.kt")
        // 21 दिसंबर 2026 (मालिक): कस्टम में कंपनी चुनी हो तो सिर्फ़ उसी के मॉडल (न चुनी = सारी, पहले जैसा) - CustomCompanyPickDec21Test
        assertTrue(p.contains("CUSTOM -> CustomApi.ofCompany(CustomApi.setups(c, ApiScopes.CODER), customCompany(c)).map { it.model }"))
        assertTrue(p.contains("if (id == CUSTOM) return customChain(c, chosen, trySink, quiet)"))
        val a = src("CodingActivity.kt")
        assertTrue(a.contains("CoderPick.ALL_COMPANIES.filter { it != CoderPick.CUSTOM || showCustom }"))
        assertTrue(src("dkai/DkaiKit.kt").contains("com.dk.assistant.CustomApi.ID -> com.dk.assistant.CustomApi.TITLE"))
    }
}
