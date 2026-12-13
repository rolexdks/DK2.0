package com.dk.assistant

import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 12 दिसंबर 2026 (मालिक: "कस्टम प्रोवाइडर - Kilo Code जैसी"): ID नियम, मॉडल लाओ का जवाब, एक मॉडल = अपने आप,
 * सबके लिए रीज़निंग / इमेज, हेडर, ड्राफ़्ट कभी न मिटे (सिर्फ़ सेव पर), सेव के बाद सब पिकर में.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CustomProviderDec12Test {
    private val c: Context get() = ApplicationProvider.getApplicationContext()
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun src(name: String): String {
        var d: File? = File("").absoluteFile
        while (d != null) {
            listOf(File(d, "src/main/$name"), File(d, "app/src/main/$name"))
                .firstOrNull { it.exists() }?.let { return it.readText() }
            d = d.parentFile
        }
        error("नहीं मिली: $name")
    }

    private fun full() = CustomProvider.Draft("my-prov_1", "My Provider", CustomProvider.ApiType.OPENAI.id, "https://api.myprovider.com/v1/",
        listOf(CustomProvider.ModelRow("m-a", "A", reasoning = true), CustomProvider.ModelRow("m-b", image = true)),
        listOf(CustomProvider.Header("X-Org", "42")))

    @Test fun idRule() {
        assertTrue(CustomProvider.validId("my-prov_1"))
        assertFalse(CustomProvider.validId("My-Prov"))
        assertFalse(CustomProvider.validId("a b"))
        assertFalse(CustomProvider.validId(""))
        assertFalse(CustomProvider.validId("a.b"))
        assertTrue(CustomProvider.ID_HINT.contains("छोटे अक्षर") && CustomProvider.ID_HINT.contains("हाइफ़न") && CustomProvider.ID_HINT.contains("अंडरस्कोर"))
    }

    @Test fun defaultApiIsOpenAiCompatible() {
        assertEquals(CustomProvider.ApiType.OPENAI.id, CustomProvider.Draft().api)
        assertEquals(CustomProvider.ApiType.OPENAI, CustomProvider.ApiType.values().first())
        assertTrue(CustomProvider.ApiType.OPENAI.title.contains("OpenAI Compatible"))
        assertEquals(CustomProvider.ApiType.OPENAI, CustomProvider.ApiType.of("कुछ और"))
    }

    @Test fun encodeDecodeRoundTripWithoutKey() {
        val d = full()
        assertEquals(d, CustomProvider.decode(CustomProvider.encode(d)))
        assertNull(CustomProvider.decode("{टूटा"))
        val list = CustomProvider.decodeList(CustomProvider.encodeList(listOf(d, d.copy(pid = "BAD ID"))))
        assertEquals(listOf("my-prov_1"), list.map { it.pid })
        assertFalse(CustomProvider.encode(d).contains("key"))
    }

    @Test fun problems() {
        assertEquals("", CustomProvider.problem(full(), emptySet()))
        assertTrue(CustomProvider.problem(full().copy(pid = "Bad"), emptySet()).contains("छोटे अक्षर"))
        assertTrue(CustomProvider.problem(full(), setOf("my-prov_1")).contains("पहले से"))
        assertTrue(CustomProvider.problem(full().copy(name = " "), emptySet()).contains("डिस्प्ले नेम"))
        assertTrue(CustomProvider.problem(full().copy(base = ""), emptySet()).contains("बेस URL"))
        assertTrue(CustomProvider.problem(full().copy(models = listOf(CustomProvider.ModelRow(" "))), emptySet()).contains("मॉडल"))
        assertTrue(CustomProvider.problem(full().copy(headers = listOf(CustomProvider.Header("a b", "x"))), emptySet()).contains("हेडर"))
    }

    @Test fun parseOpenAiOpenRouterGeminiLists() {
        val oa = CustomProvider.parseModels("""{"data":[{"id":"gpt-x"},{"id":"gpt-y"},{"id":"gpt-x"}]}""")
        assertEquals(listOf("gpt-x", "gpt-y"), oa.map { it.id })
        val or = CustomProvider.parseModels("""{"data":[{"id":"a/b","name":"A B","architecture":{"input_modalities":["text","image"]},"supported_parameters":["reasoning","tools"]}]}""")
        assertEquals(CustomProvider.ModelRow("a/b", "A B", reasoning = true, image = true), or.single())
        val gm = CustomProvider.parseModels("""{"models":[{"name":"models/gemini-x","displayName":"Gemini X"}]}""")
        assertEquals(CustomProvider.ModelRow("gemini-x", "Gemini X"), gm.single())
        assertEquals(listOf("m1"), CustomProvider.parseModels("""["m1"]""").map { it.id })
        assertTrue(CustomProvider.parseModels("<html>").isEmpty())
        assertEquals("https://x.io/v1/models", CustomProvider.modelsUrl("https://x.io/v1/"))
    }

    @Test fun mergeAndToggleAll() {
        val have = listOf(CustomProvider.ModelRow("a", reasoning = true), CustomProvider.ModelRow("b"))
        val m = CustomProvider.merge(have, listOf(CustomProvider.ModelRow("a"), CustomProvider.ModelRow("c")))
        assertEquals(listOf("a", "b", "c"), m.map { it.id })
        assertTrue(m[0].reasoning)   // पहले से जुड़े का निशान वैसा ही
        val r = CustomProvider.toggleAllReasoning(have)
        assertTrue(r.all { it.reasoning })
        assertTrue(CustomProvider.toggleAllReasoning(r).none { it.reasoning })
        val i = CustomProvider.toggleAllImage(have)
        assertTrue(i.all { it.image })
        assertTrue(CustomProvider.toggleAllImage(i).none { it.image })
    }

    @Test fun authHeadersPerApi() {
        val h = listOf(CustomProvider.Header("X-Org", "42"))
        val oa = CustomProvider.authHeaders(CustomProvider.ApiType.OPENAI, "sk", h)
        assertEquals("Bearer sk", oa["Authorization"]); assertEquals("42", oa["X-Org"])
        assertFalse(CustomProvider.authHeaders(CustomProvider.ApiType.OPENAI, "", emptyList()).containsKey("Authorization"))
        val an = CustomProvider.authHeaders(CustomProvider.ApiType.ANTHROPIC, "sk", emptyList())
        assertEquals("sk", an["x-api-key"]); assertTrue(an.containsKey("anthropic-version"))
    }

    @Test fun setupsEveryModelAndHeadersRemembered() {
        val s = CustomProvider.setupsOf(listOf(full())) { "k-$it" }
        assertEquals(listOf("m-a", "m-b"), s.map { it.model })
        assertTrue(s.all { it.base == "https://api.myprovider.com/v1" && it.key == "k-my-prov_1" && it.name == "My Provider" })
        assertEquals(2, s.map { it.id }.toSet().size)
        CustomProvider.remember(listOf(full()))
        assertEquals(mapOf("X-Org" to "42"), CustomProvider.headersFor("https://api.myprovider.com/v1/"))
        assertTrue(CustomProvider.noImage("https://api.myprovider.com/v1", "m-a"))
        assertFalse(CustomProvider.noImage("https://api.myprovider.com/v1", "m-b"))
        assertFalse(CustomProvider.noImage("https://other.io", "m-a"))
        assertTrue(CustomProvider.capsFor("https://api.myprovider.com/v1", "m-a").contains("रीज़निंग"))
        CustomProvider.remember(emptyList())
    }

    // ------------------------------------------------------------------ ड्राफ़्ट (सबसे ज़रूरी)

    @Test fun draftSurvivesNewViewModelAndBackUntilSave() {
        CustomProvider.clearDraft(c, CustomProvider.NEW)
        val a = CustomProviderVm(app, null).apply { start(null) }
        a.update(full()); a.updateKey("sk-secret")
        // ऐप बंद / स्क्रीन दोबारा = नया ViewModel, खाली saved state - फिर भी सब वापस
        val b = CustomProviderVm(app, null).apply { start(null) }
        assertEquals(full(), b.draft); assertEquals("sk-secret", b.key); assertTrue(b.restored)
        assertTrue(CustomProvider.hasDraft(c, CustomProvider.NEW))
        // गलत भरा = सेव नहीं, ड्राफ़्ट वैसा ही
        b.update(full().copy(pid = "Bad Id"))
        assertTrue(b.save().isNotEmpty())
        assertEquals("Bad Id", CustomProvider.loadDraft(c, CustomProvider.NEW)?.pid)
        // सही = सेव, अब ड्राफ़्ट मिटा, flush दोबारा नहीं लिखता
        b.update(full())
        assertEquals("", b.save())
        b.flush()
        assertFalse(CustomProvider.hasDraft(c, CustomProvider.NEW))
        assertEquals(listOf("my-prov_1"), CustomProvider.load(c).map { it.pid })
        assertEquals("sk-secret", Prefs.raw(c, CustomProvider.keyPref("my-prov_1")))
        // सेव के बाद हर मॉडल सबकी सूची में
        val all = CustomApi.setups(c)
        assertTrue(all.map { it.model }.containsAll(listOf("m-a", "m-b")))
        assertTrue(CustomApi.ready(c))
        CustomProvider.delete(c, "my-prov_1")
        assertTrue(CustomProvider.load(c).isEmpty())
    }

    @Test fun savedStateHandleWinsAfterProcessDeath() {
        CustomProvider.clearDraft(c, CustomProvider.NEW)
        val a = CustomProviderVm(app, null).apply { start(null) }
        a.update(full().copy(name = "हैंडल वाला")); a.updateKey("sk-secret")
        val h = Bundle().also { a.saveTo(it) }
        CustomProvider.clearDraft(c, CustomProvider.NEW)   // मान लो डिस्क वाला न बचा - Bundle से फिर भी
        val b = CustomProviderVm(app, h).apply { start(null) }
        assertEquals("हैंडल वाला", b.draft.name)
        assertFalse("key Bundle में नहीं", h.keySet().any { (h.get(it)?.toString() ?: "").contains("sk-") })
        CustomProvider.clearDraft(c, CustomProvider.NEW)
    }

    @Test fun keysInLockedPrefsOnly() {
        assertTrue(CustomProvider.keyPref("x").startsWith("key_"))
        assertTrue(CustomProvider.draftKeyPref(CustomProvider.NEW).startsWith("key_"))
        val vm = src("java/com/dk/assistant/CustomProviderVm.kt")
        assertFalse(vm.contains("handle[K_KEY]") || vm.contains("handle[\"key\"]"))
    }

    @Test fun screenWiring() {
        val ui = src("java/com/dk/assistant/CustomProviderActivity.kt")
        listOf("कस्टम प्रोवाइडर", "अपना कस्टम API जोड़ें", "प्रोवाइडर ID (पहचान)", "डिस्प्ले नेम (दिखने वाला नाम)", "प्रोवाइडर API (प्रकार)",
            "बेस URL (मूल पता)", "API की (कुंजी)", "मॉडल लाओ", "मॉडल जोड़ें", "मॉडल मिले", "सब चुनें", "सब हटाएँ", "रद्द करें",
            "रीज़निंग (सोचने वाला)", "इमेज (तस्वीर समझने वाला)", "सबके लिए रीज़निंग बदलो", "सबके लिए इमेज बदलो", "हेडर जोड़ें",
            "TYPE_TEXT_VARIATION_PASSWORD", "ic_menu_delete", "res.models.size == 1", "override fun onPause() { vm.flush()", "vm.saveTo(outState)")
            .forEach { assertTrue(it, ui.contains(it)) }
        // क्रम: ID → नाम → API → URL → key
        val order = listOf("label(\"प्रोवाइडर ID (पहचान)\")", "label(\"डिस्प्ले नेम", "label(\"प्रोवाइडर API (प्रकार)\")", "label(\"बेस URL (मूल पता)\")", "label(\"API की (कुंजी)")
            .map { ui.indexOf(it).also { i -> assertTrue(it, i >= 0) } }
        assertEquals(order.sorted(), order)
        assertFalse("पीछे जाने पर ड्राफ़्ट नहीं मिटता", ui.contains("clearDraft"))
        assertTrue(src("AndroidManifest.xml").contains(".CustomProviderActivity"))
        assertTrue(src("java/com/dk/assistant/SettingsBrain.kt").contains("customProviderSection()"))
        assertTrue(src("java/com/dk/assistant/CustomApi.kt").contains("CustomProvider.setups(c)"))
        assertTrue(src("java/com/dk/assistant/AiClients.kt").contains("CustomProvider.applyHeaders(it, baseUrl)"))
        assertTrue(src("java/com/dk/assistant/CoderAi.kt").contains("CustomProvider.applyHeaders(it, base)"))
    }
}
