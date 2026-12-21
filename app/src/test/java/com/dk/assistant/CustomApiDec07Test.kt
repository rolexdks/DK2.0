package com.dk.assistant

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 7 दिसंबर 2026 (मालिक): कस्टम API (कोई भी OpenAI-compatible कंपनी) + उसका fallback.
 * 8 दिसंबर 2026: एक ही बॉक्स (नाम / कंपनी, base URL, मॉडल, key) → Test → Save → नीचे कार्ड; 10 तक; क्रम ↑/↓;
 * गलती पर अगली API, लगातार फेल वाली कुछ देर पीछे.
 */
class CustomApiDec07Test {

    @After fun reset() { CustomApi.resetForTest() }

    private fun src(name: String): String {
        var d: File? = File("").absoluteFile
        while (d != null) {
            listOf(File(d, "src/main/java/com/dk/assistant/$name"), File(d, "app/src/main/java/com/dk/assistant/$name"))
                .firstOrNull { it.exists() }?.let { return it.readText() }
            d = d.parentFile
        }
        error("$name नहीं मिला")
    }

    private class Fake(override val label: String, val reply: () -> String, val parts: List<String> = emptyList()) : AiClient {
        var calls = 0
        override fun complete(system: String, history: List<Turn>, prompt: String, imageB64: String?): String { calls++; return reply() }
        override fun stream(system: String, history: List<Turn>, prompt: String, onDelta: (String) -> Unit): String {
            calls++; parts.forEach(onDelta); return reply()
        }
    }

    private fun meta(id: String, model: String = "m-$id") = CustomApi.Meta(id, "नाम $id", "https://$id.example.com/v1", model)
    private fun setup(id: String) = CustomApi.Setup(id, "नाम $id", "https://$id.example.com/v1", "key-$id", "m-$id")

    @Test fun normBaseCleansUrls() {
        assertEquals("", CustomApi.normBase(""))
        assertEquals("", CustomApi.normBase(null))
        assertEquals("https://api.x.com/v1", CustomApi.normBase("api.x.com/v1"))
        assertEquals("https://api.x.com/v1", CustomApi.normBase("https://api.x.com/v1/chat/completions"))
        assertEquals("https://api.x.com/v1", CustomApi.normBase(" https://api.x.com/v1/ "))
        assertEquals("http://192.168.1.5:8080/v1", CustomApi.normBase("http://192.168.1.5:8080/v1"))
        assertEquals("", CustomApi.normBase("ftp://api.x.com"))
        assertEquals("", CustomApi.normBase("https://"))
    }

    @Test fun boxChecksAndCardText() {
        assertTrue(CustomApi.problem("", "m").isNotEmpty())
        assertTrue(CustomApi.problem("ftp://x", "m").isNotEmpty())
        assertTrue(CustomApi.problem("https://x.com/v1", "").isNotEmpty())
        assertEquals("", CustomApi.problem("https://x.com/v1", "m"))
        val m = meta("a")
        assertEquals("नाम a", CustomApi.label(m))
        assertEquals("a.example.com", CustomApi.label(m.copy(name = "")))
        assertTrue(CustomApi.cardSub(m).contains("a.example.com") && CustomApi.cardSub(m).contains("m-a"))
    }

    @Test fun keyIsSecretMaskedAndNeverInListOrToString() {
        assertTrue(CustomApi.keyPref("c1").startsWith("key_"))
        assertTrue(SecretNames.isSecret(CustomApi.keyPref("c1")))
        assertEquals("••••••••", CustomApi.masked("sk-very-secret-123"))
        assertFalse(CustomApi.masked("sk-very-secret-123").contains("123"))
        assertFalse(setup("a").toString().contains("key-a"))
        // सूची (JSON) में key कभी नहीं - सिर्फ़ id, नाम, पता, मॉडल
        val json = CustomApi.encode(listOf(meta("a")))
        assertFalse(json.contains("key"))
        assertEquals(listOf(meta("a")), CustomApi.parse(json))
        assertTrue(CustomApi.parse("गड़बड़").isEmpty())
        assertEquals(listOf("gemini", "groq", "openrouter", "zai", "nvidia"), Providers.all.map { it.id })
    }

    @Test fun maxTenAddRemoveMove() {
        var list = emptyList<CustomApi.Meta>()
        // 21 दिसंबर 2026 (मालिक): 10 की सीमा हटी - जितनी चाहें (backup/dk-custom-api-limit-dec21 में पुराना नियम)
        for (i in 1..12) list = CustomApi.add(list, meta("id$i"))
        assertEquals(12, list.size)
        assertTrue(CustomApi.canAdd(list))
        assertEquals(12, CustomApi.parse(CustomApi.encode(list)).size)
        list = CustomApi.remove(list, "id3")
        assertEquals(11, list.size); assertTrue(CustomApi.canAdd(list)); assertTrue(list.none { it.id == "id3" })
        val three = listOf(meta("a"), meta("b"), meta("c"))
        assertEquals(listOf("b", "a", "c"), CustomApi.move(three, "b", -1).map { it.id })
        assertEquals(listOf("a", "c", "b"), CustomApi.move(three, "b", 1).map { it.id })
        assertEquals(three, CustomApi.move(three, "a", -1))
        assertEquals(three, CustomApi.move(three, "c", 1))
        val id = CustomApi.newId(three, 12345L)
        assertTrue(three.none { it.id == id })
    }

    @Test fun oldSlotsMigrateWithKeyKept() {
        val old = mapOf(
            "custom_api_coder_base" to "code.example.com/v1", "custom_api_coder_model" to "code-model", "custom_api_coder_name" to "मेरी",
            "custom_api_pc_base" to "https://code.example.com/v1", "custom_api_pc_model" to "CODE-model",       // वही = दोबारा नहीं
            "custom_api_chat_base" to "https://chat.example.com/v1",                                         // मॉडल नहीं = नहीं
        )
        val m = CustomApi.migrate { old[it].orEmpty() }
        assertEquals(listOf(CustomApi.Meta(ApiScopes.CODER, "मेरी", "https://code.example.com/v1", "code-model")), m)
        assertTrue(CustomApi.oldKeys().contains(CustomApi.keyPref(ApiScopes.CODER)))
    }

    @Test fun testButtonReasons() {
        assertTrue(CustomApi.testError(401).contains("गलत API key"))
        assertTrue(CustomApi.testError(404).contains("गलत base URL या मॉडल"))
        assertTrue(CustomApi.testError(429).contains("सीमा पार"))
        assertTrue(CustomApi.testError(0).contains("नेटवर्क"))
        assertTrue(CustomApi.testError(503).contains("503"))
    }

    @Test fun chainSwitchesOnErrorsAndTellsWhy() {
        val told = mutableListOf<String>()
        val replies = mapOf<String, () -> String>(
            "a" to { throw AiException(429, "limit") }, "b" to { throw AiException(401, "bad") }, "c" to { "from c" },
        )
        val chain = CustomChain(listOf(setup("a"), setup("b"), setup("c")), null, { s -> Fake(s.id, replies.getValue(s.id)) }) { told.add(it) }
        assertEquals("from c", chain.complete("", emptyList(), "hi", null))
        assertEquals(1, told.size)
        assertTrue(told[0].contains("नाम b") && told[0].contains("नाम c"))
        // timeout / 5xx भी अगली
        assertTrue(CustomApi.next(java.net.SocketTimeoutException("t")))
        assertTrue(CustomApi.next(AiException(503, "x")))
        assertFalse(CustomApi.next(kotlinx.coroutines.CancellationException("x")))
        assertTrue(CustomApi.why(AiException(429, "x")).contains("429"))
        assertTrue(CustomApi.why(java.net.SocketTimeoutException("t")).contains("timeout"))
    }

    @Test fun repeatedFailuresAreSkippedForAWhile() {
        assertFalse(CustomApi.failed("a"))
        assertTrue(CustomApi.failed("a"))   // FAIL_LIMIT = 2 लगातार
        assertTrue(CustomApi.cooling("a"))
        assertEquals(listOf("b", "c", "a"), CustomApi.runOrder(listOf(setup("a"), setup("b"), setup("c")), null, CustomApi::cooling).map { it.id })
        assertEquals(listOf("c", "a", "b"), CustomApi.runOrder(listOf(setup("a"), setup("b"), setup("c")), "c").map { it.id })
        CustomApi.worked("a")
        assertFalse(CustomApi.cooling("a"))
    }

    @Test fun fallsBackToServerButNotAfterText() {
        val bad = Fake("c", { throw AiException(401, "bad key") })
        val next = Fake("n", { "from next" })
        assertEquals("from next", CustomThenNext(bad) { next }.complete("", emptyList(), "hi", null))
        val good = Fake("c", { "mine" })
        assertEquals("mine", CustomThenNext(good) { next }.complete("", emptyList(), "hi", null))
        assertEquals("from next", CustomThenNext(Fake("c", { "" })) { next }.complete("", emptyList(), "hi", null))
        try { CustomThenNext(bad) { null }.complete("", emptyList(), "hi", null); error("throw होना था") } catch (e: AiException) { assertEquals(401, e.code) }
        val half = Fake("c", { throw AiException(500, "cut") }, listOf("आधा"))
        val n2 = Fake("n", { "x" })
        try { CustomThenNext(half) { n2 }.stream("", emptyList(), "hi") { }; error("throw होना था") } catch (e: AiException) { assertEquals(500, e.code) }
        assertEquals(0, n2.calls)
        assertEquals("x", CustomThenNext(bad) { n2 }.stream("", emptyList(), "hi") { })
    }

    @Test fun wiredEverywhere() {
        assertTrue(src("AiRouter.kt").contains("CustomApi.client(c, task)"))
        assertTrue(src("CoderAi.kt").contains("AiRouter.customReady()"))
        val brain = src("SettingsBrain.kt")
        val menu = brain.substringAfter("fun SettingsActivity.secBrainMenu()").substringBefore("toolAgentCard()")
        // 15 दिसंबर 2026 (मालिक: "अलग कस्टम API हटाओ, सिर्फ़ एक कस्टम प्रोवाइडर"): पुराना बॉक्स हटा, उसकी जगह कस्टम प्रोवाइडर
        // (Test → ताला, Remove पूछकर, key ताले में - CustomProviderDec15Test / CustomProviderDec12Test)
        assertFalse(menu.contains("customApiSection()"))
        assertTrue(menu.contains("customProviderSection()"))
        assertFalse(brain.contains("customApiCard("))
        val ui = src("SettingsCustomApi.kt")
        assertTrue(ui.contains("AlertDialog.Builder"))
        assertTrue(ui.contains("CustomProvider.delete(this, p.pid)"))
        assertFalse("आम सेव में नहीं", ui.contains("keyFields"))
        assertFalse("key log में नहीं", src("CustomApi.kt").contains("DKLog.d(\"\$key") || src("CustomApi.kt").contains("s.key}"))
        assertEquals(1, SettingsSearch.ENTRIES.count { it.card.startsWith("कस्टम प्रोवाइडर") })
    }
}
