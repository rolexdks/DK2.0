package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 7 दिसंबर 2026 (मालिक): हर API वाली जगह "कस्टम API" (कोई भी कंपनी) + उसका fallback */
class CustomApiDec07Test {

    private fun src(name: String): String {
        var d: File? = File("").absoluteFile
        while (d != null) {
            listOf(File(d, "src/main/java/com/dk/assistant/$name"), File(d, "app/src/main/java/com/dk/assistant/$name"))
                .firstOrNull { it.exists() }?.let { return it.readText() }
            d = d.parentFile
        }
        error("$name नहीं मिला")
    }

    private fun prefs(vararg kv: Pair<String, String>): (String) -> String { val m = kv.toMap(); return { m[it].orEmpty() } }

    private class Fake(override val label: String, val reply: () -> String, val parts: List<String> = emptyList()) : AiClient {
        var calls = 0
        override fun complete(system: String, history: List<Turn>, prompt: String, imageB64: String?): String { calls++; return reply() }
        override fun stream(system: String, history: List<Turn>, prompt: String, onDelta: (String) -> Unit): String {
            calls++; parts.forEach(onDelta); return reply()
        }
    }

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

    @Test fun setupNeedsBaseAndModel() {
        val s = CustomApi.ALL
        assertNull(CustomApi.setup(s, prefs(CustomApi.basePref(s) to "https://a.com/v1")))
        assertNull(CustomApi.setup(s, prefs(CustomApi.modelPref(s) to "m1")))
        val ok = CustomApi.setup(s, prefs(CustomApi.basePref(s) to "a.com/v1", CustomApi.modelPref(s) to " m1 ", CustomApi.keyPref(s) to "k"))
        assertNotNull(ok); assertEquals("https://a.com/v1", ok!!.base); assertEquals("m1", ok.model); assertEquals("k", ok.key)
        assertEquals(CustomApi.TITLE, CustomApi.label(ok))
        assertEquals("", CustomApi.problem("", ""))
        assertTrue(CustomApi.problem("ftp://x", "m").isNotEmpty())
        assertTrue(CustomApi.problem("https://x.com/v1", "").isNotEmpty())
    }

    @Test fun pickOrderOwnThenAllThenOthers() {
        fun slot(s: String, m: String) = arrayOf(CustomApi.basePref(s) to "https://$s.com/v1", CustomApi.modelPref(s) to m)
        val all = prefs(*slot(CustomApi.ALL, "all"), *slot(ApiScopes.CODER, "coder"))
        assertEquals("coder", CustomApi.pick(AiRouter.Task.CODER, all)!!.model)
        assertEquals("all", CustomApi.pick(AiRouter.Task.COMPUTER, all)!!.model)
        assertEquals("all", CustomApi.pick(AiRouter.Task.LIVE, all)!!.model)
        assertEquals("all", CustomApi.pick(AiRouter.Task.CHAT, all)!!.model)
        val onlyPc = prefs(*slot(ApiScopes.PC, "pc"))
        assertEquals("pc", CustomApi.pick(AiRouter.Task.CHAT, onlyPc)!!.model)
        assertNull(CustomApi.pick(AiRouter.Task.CHAT, prefs()))
        assertTrue(CustomApi.any(onlyPc)); assertFalse(CustomApi.any(prefs()))
    }

    @Test fun keyIsSecretAndProvidersUnchanged() {
        for (s in CustomApi.SLOTS) {
            assertTrue(CustomApi.keyPref(s).startsWith("key_"))
            assertTrue(SecretNames.isSecret(CustomApi.keyPref(s)))
        }
        assertEquals(listOf("gemini", "groq", "openrouter", "zai", "nvidia"), Providers.all.map { it.id })
    }

    @Test fun fallsBackOnErrorButNotAfterText() {
        val bad = Fake("c", { throw AiException(401, "bad key") })
        val next = Fake("n", { "from next" })
        assertEquals("from next", CustomThenNext(bad) { next }.complete("", emptyList(), "hi", null))
        val good = Fake("c", { "mine" })
        assertEquals("mine", CustomThenNext(good) { next }.complete("", emptyList(), "hi", null))
        // खाली जवाब = अगला
        assertEquals("from next", CustomThenNext(Fake("c", { "" })) { next }.complete("", emptyList(), "hi", null))
        // आगे कोई नहीं = अपनी गलती
        try { CustomThenNext(bad) { null }.complete("", emptyList(), "hi", null); error("throw होना था") } catch (e: AiException) { assertEquals(401, e.code) }
        // stream: कुछ बोल दिया तो दोबारा नहीं
        val half = Fake("c", { throw AiException(500, "cut") }, listOf("आधा"))
        val n2 = Fake("n", { "x" })
        try { CustomThenNext(half) { n2 }.stream("", emptyList(), "hi") { }; error("throw होना था") } catch (e: AiException) { assertEquals(500, e.code) }
        assertEquals(0, n2.calls)
        // stream: कुछ नहीं बोला = अगला
        assertEquals("x", CustomThenNext(bad) { n2 }.stream("", emptyList(), "hi") { })
    }

    @Test fun wiredEverywhere() {
        assertTrue(src("AiRouter.kt").contains("CustomApi.client(c, task)"))
        assertTrue(src("CoderAi.kt").contains("AiRouter.customReady()"))
        val brain = src("SettingsBrain.kt")
        for (s in listOf("ApiScopes.LIVE", "ApiScopes.CHAT", "scope")) assertTrue(s, brain.contains("customApiCard($s)"))
        // 7 दिसंबर 2026 (मालिक): ऑल-राउंडर वाली कस्टम API अलग कार्ड नहीं - "एक key से सब" के अंदर, One AI के नीचे
        assertFalse(brain.contains("customApiCard(CustomApi.ALL)"))
        val menu = brain.substringAfter("fun SettingsActivity.secBrainMenu()").substringBefore("toolAgentCard()")
        val oneAiAt = menu.lastIndexOf("oneAiAllCard(box)")
        val customAt = menu.indexOf("customApiFields(box, CustomApi.ALL)")
        assertTrue("कस्टम API एक-key कार्ड में One AI के नीचे", oneAiAt in 0 until customAt)
        assertTrue("एक-key बंद वाले हिस्से (return@card) के बाद", menu.indexOf("return@card") in 0 until customAt)
        val search = SettingsSearch.ENTRIES.filter { it.card.startsWith("कस्टम API") }.map { it.section }.toSet()
        assertEquals(setOf("brain_live", "brain_chat", "brain_coder", "brain_pc"), search)
        assertTrue(SettingsSearch.ENTRIES.first { it.section == "brain" && it.card == "एक key से सब (ऑल-राउंडर)" }.words.contains("custom api"))
    }

    @Test fun oneKeyModeUsesAllRounderCustom() {
        fun slot(s: String, m: String) = arrayOf(CustomApi.basePref(s) to "https://$s.com/v1", CustomApi.modelPref(s) to m)
        val all = prefs(*slot(CustomApi.ALL, "all"), *slot(ApiScopes.CODER, "coder"))
        // एक-key चालू = सारे काम ऑल-राउंडर वाली कस्टम API पर
        for (t in listOf(AiRouter.Task.CODER, AiRouter.Task.CHAT, AiRouter.Task.LIVE, AiRouter.Task.COMPUTER))
            assertEquals("all", CustomApi.pick(t, all, true)!!.model)
        assertNull(CustomApi.pick(AiRouter.Task.CHAT, prefs(*slot(ApiScopes.CODER, "coder")), true))
        // एक-key बंद = ऑल-राउंडर वाली नहीं, सिर्फ़ हिस्सों वाली
        assertEquals("coder", CustomApi.pick(AiRouter.Task.CODER, all, false)!!.model)
        assertEquals("coder", CustomApi.pick(AiRouter.Task.CHAT, all, false)!!.model)
        assertNull(CustomApi.pick(AiRouter.Task.CHAT, prefs(*slot(CustomApi.ALL, "all")), false))
    }
}
