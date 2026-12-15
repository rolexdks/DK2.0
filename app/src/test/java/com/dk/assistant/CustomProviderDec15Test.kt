package com.dk.assistant

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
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
 * 15 दिसंबर 2026 (मालिक): कस्टम प्रोवाइडर - मॉडल अपने-आप + टिक, Free / Paid / Unknown, Test, सफल Test = ताला,
 * पुरानी "कस्टम API" इसी में, DK Computer में मॉडल चुनना, इमेज बनाने वाला मॉडल पहले (न हो = पुराना DK सर्वर).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CustomProviderDec15Test {
    private val c: Context get() = ApplicationProvider.getApplicationContext()
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun src(name: String): String {
        var d: File? = File("").absoluteFile
        while (d != null) {
            listOf(File(d, "src/main/$name"), File(d, "app/src/main/$name")).firstOrNull { it.exists() }?.let { return it.readText() }
            d = d.parentFile
        }
        error("नहीं मिली: $name")
    }

    private fun row(id: String, price: String = "", gen: Boolean = false) = CustomProvider.ModelRow(id, price = price, gen = gen)

    // ------------------------------------------------------------------ Free / Paid / Unknown

    @Test fun freePaidUnknownFromApi() {
        val body = """{"data":[
            {"id":"a/free-one","pricing":{"prompt":"0","completion":"0"}},
            {"id":"b/paid-one","pricing":{"prompt":"0.000002","completion":"0.000004"}},
            {"id":"c/x:free","pricing":{"prompt":"0.1","completion":"0.1"}},
            {"id":"d/no-price"},
            {"id":"e/half","pricing":{"prompt":"0"}},
            {"id":"f/auto","pricing":{"prompt":"-1","completion":"-1"}},
            {"id":"g/num","pricing":{"prompt":0,"completion":0.5}}
        ]}"""
        val m = CustomProvider.parseModels(body).associate { it.id to it.price }
        assertEquals(CustomProvider.FREE, m["a/free-one"])
        assertEquals(CustomProvider.PAID, m["b/paid-one"])
        assertEquals("मॉडल ID में :free = Free", CustomProvider.FREE, m["c/x:free"])
        assertEquals("", m["d/no-price"])
        assertEquals("", m["e/half"])
        assertEquals("", m["f/auto"])
        assertEquals(CustomProvider.PAID, m["g/num"])
        assertEquals("Free", CustomProvider.badge(row("x", CustomProvider.FREE)))
        assertEquals("Paid", CustomProvider.badge(row("x", CustomProvider.PAID)))
        assertEquals("Unknown", CustomProvider.badge(row("x")))
        assertTrue(CustomProvider.badgeColor(row("x", CustomProvider.FREE)) != CustomProvider.badgeColor(row("x", CustomProvider.PAID)))
    }

    @Test fun filterAllFreePaid() {
        val list = listOf(row("f", CustomProvider.FREE), row("p", CustomProvider.PAID), row("u"))
        assertEquals(3, CustomProvider.filtered(list, CustomProvider.Filter.ALL).size)
        assertEquals(listOf("f"), CustomProvider.filtered(list, CustomProvider.Filter.FREE).map { it.id })
        assertEquals(listOf("p"), CustomProvider.filtered(list, CustomProvider.Filter.PAID).map { it.id })
        assertEquals(listOf("All", "Free", "Paid"), CustomProvider.Filter.values().map { it.title })
    }

    // ------------------------------------------------------------------ टिक / Select All / Clear

    @Test fun tickSelectAllClearKeepManual() {
        val manual = CustomProvider.ModelRow("my-own", reasoning = true)
        val fetched = listOf(row("a", CustomProvider.FREE), row("b", CustomProvider.PAID), row("c"))
        var sel = listOf(manual)
        sel = CustomProvider.tick(sel, fetched[0], true)
        assertEquals(listOf("my-own", "a"), sel.map { it.id })
        sel = CustomProvider.tick(sel, fetched[0], false)
        assertEquals(listOf("my-own"), sel.map { it.id })
        sel = CustomProvider.selectAll(sel, fetched)
        assertEquals(listOf("my-own", "a", "b", "c"), sel.map { it.id })
        // Clear सिर्फ़ दिख रहे (फ़िल्टर वाले) लाए गए मॉडल पर - खुद जोड़ा वैसा ही
        sel = CustomProvider.clear(sel, CustomProvider.filtered(fetched, CustomProvider.Filter.PAID))
        assertEquals(listOf("my-own", "a", "c"), sel.map { it.id })
        sel = CustomProvider.clear(sel, fetched)
        assertEquals(listOf(manual), sel)
        // पहले से चुने पर ताज़ा Free / Paid, मालिक का रीज़निंग निशान वैसा ही
        val info = CustomProvider.withInfo(listOf(CustomProvider.ModelRow("a", reasoning = true)), fetched)
        assertEquals(CustomProvider.FREE, info.single().price); assertTrue(info.single().reasoning)
    }

    @Test fun lockAndNewFieldsRoundTripAndOldJsonStillReads() {
        val d = CustomProvider.Draft("p1", "P", base = "https://x.io/v1", models = listOf(row("m", CustomProvider.PAID, gen = true)), locked = true)
        assertEquals(d, CustomProvider.decode(CustomProvider.encode(d)))
        // पुराना JSON (बिना p / g / lk) = Unknown, इमेज नहीं, ताला नहीं
        val old = CustomProvider.decode("""{"pid":"p1","name":"P","api":"openai_compatible","base":"https://x.io","models":[{"id":"m","r":true}]}""")!!
        assertEquals(CustomProvider.ModelRow("m", reasoning = true), old.models.single())
        assertFalse(old.locked)
        assertFalse(CustomProvider.encode(d).contains("sk-"))
    }

    // ------------------------------------------------------------------ अपने-आप मॉडल + Test

    @Test fun autoFetchOnlyWhenReadyAndSigHidesKey() {
        val oa = CustomProvider.ApiType.OPENAI
        assertFalse(CustomProvider.autoFetchReady("", "sk-1", oa))
        assertFalse(CustomProvider.autoFetchReady("https://x.io/v1", "", oa))
        assertTrue(CustomProvider.autoFetchReady("https://x.io/v1", "", CustomProvider.ApiType.LOCAL))
        assertTrue(CustomProvider.autoFetchReady("https://x.io/v1", "sk-1", oa))
        assertFalse("छुपी key (•) से नहीं", CustomProvider.autoFetchReady("https://x.io/v1", "sk-••••", oa))
        val sig = CustomProvider.fetchSig("https://x.io/v1", oa, "sk-secret-123")
        assertFalse(sig.contains("sk-secret-123"))
        assertEquals(sig, CustomProvider.fetchSig("https://x.io/v1/", oa, " sk-secret-123 "))
        assertTrue(sig != CustomProvider.fetchSig("https://x.io/v1", oa, "sk-other"))
    }

    @Test fun testResultClear() {
        assertTrue(CustomProvider.testText(CustomProvider.Fetched(listOf(row("a"), row("b")), "")).startsWith("✅ API चल रहा है"))
        assertTrue(CustomProvider.testText(CustomProvider.Fetched(listOf(row("a"), row("b")), "")).contains("2 मॉडल"))
        assertTrue(CustomProvider.testText(CustomProvider.Fetched(emptyList(), "कोई मॉडल नहीं", ok = true)).startsWith("✅"))
        assertTrue(CustomProvider.testError(401).contains("गलत API key"))
        assertTrue(CustomProvider.testError(403).contains("गलत API key"))
        assertTrue(CustomProvider.testError(404).contains("गलत URL"))
        assertTrue(CustomProvider.testError(0).contains("नेटवर्क एरर"))
        val bad = CustomProvider.Fetched(emptyList(), CustomProvider.testError(401))
        assertFalse(bad.ok)
        assertTrue(CustomProvider.testText(bad).startsWith("❌") && CustomProvider.testText(bad).contains("401"))
        // नेटवर्क के बिना ही: खाली URL / छुपी key
        assertFalse(CustomProvider.fetch("", CustomProvider.ApiType.OPENAI, "sk", emptyList()).ok)
        assertFalse(CustomProvider.fetch("https://x.io/v1", CustomProvider.ApiType.OPENAI, "sk-••", emptyList()).ok)
    }

    @Test fun savedProviderWithKeyOpensLocked() {
        CustomProvider.clearDraft(c, "lk-prov")
        val d = CustomProvider.Draft("lk-prov", "L", base = "https://x.io/v1", models = listOf(row("m")))
        assertEquals("", CustomProvider.save(c, d, "sk-live", null))
        val vm = CustomProviderVm(app, null).apply { start("lk-prov") }
        assertTrue("सेव key = ताले में", vm.draft.locked)
        assertEquals("sk-live", vm.key)
        vm.lock(false)
        assertFalse(CustomProviderVm(app, null).apply { start("lk-prov") }.draft.locked)   // ड्राफ़्ट में खुला याद
        CustomProvider.clearDraft(c, "lk-prov")
        CustomProvider.delete(c, "lk-prov")
        // key नहीं = ताला नहीं
        CustomProvider.clearDraft(c, CustomProvider.NEW)
        val n = CustomProviderVm(app, null).apply { start(null) }
        n.lock(true)
        assertFalse(CustomProviderVm(app, null).apply { start(null) }.draft.locked)
        CustomProvider.clearDraft(c, CustomProvider.NEW)
    }

    // ------------------------------------------------------------------ इमेज बनाने वाले मॉडल

    @Test fun imageModelsDetectedAndFreeFirst() {
        val body = """{"data":[
            {"id":"google/gemini-2.5-flash-image-preview","architecture":{"output_modalities":["image","text"]}},
            {"id":"dall-e-3"},{"id":"gpt-image-1"},{"id":"black-forest-labs/flux-schnell"},
            {"id":"gpt-4o-mini","architecture":{"modality":"text+image->text"}},
            {"id":"x/maker","architecture":{"modality":"text->image"}},
            {"id":"text-embedding-3-small"}
        ]}"""
        val m = CustomProvider.parseModels(body).associate { it.id to it.gen }
        assertTrue(m["google/gemini-2.5-flash-image-preview"]!!)
        assertTrue(m["dall-e-3"]!!); assertTrue(m["gpt-image-1"]!!); assertTrue(m["black-forest-labs/flux-schnell"]!!)
        assertTrue(m["x/maker"]!!)
        assertFalse("तस्वीर समझता है, बनाता नहीं", m["gpt-4o-mini"]!!)
        assertFalse(m["text-embedding-3-small"]!!)

        val list = listOf(
            CustomProvider.Draft("a", "A", base = "https://a.io/v1", models = listOf(row("paid-img", CustomProvider.PAID, true), row("chat"))),
            CustomProvider.Draft("b", "B", base = "https://b.io/v1", models = listOf(row("free-img", CustomProvider.FREE, true), row("u-img", gen = true))))
        val s = CustomProvider.imageSetups(list) { "k-$it" }
        assertEquals(listOf("free-img", "u-img", "paid-img"), s.map { it.setup.model })
        assertEquals("k-b", s.first().setup.key)
        assertTrue(CustomProvider.imageSetups(listOf(list[0].copy(models = listOf(row("chat"))))) { "" }.isEmpty())
    }

    @Test fun imageRequestAndReply() {
        val a = JSONObject(CustomProvider.imagesBody("dall-e-3", "a cat"))
        assertEquals("dall-e-3", a.getString("model")); assertEquals("a cat", a.getString("prompt")); assertEquals("b64_json", a.getString("response_format"))
        assertFalse(JSONObject(CustomProvider.imagesBody("gpt-image-1", "x")).has("response_format"))
        assertTrue(JSONObject(CustomProvider.chatImageBody("g/img", "x")).getJSONArray("modalities").toString().contains("image"))
        assertEquals("QUJD" to null, CustomProvider.parseImage("""{"data":[{"b64_json":"QUJD"}]}"""))
        assertEquals(null to "https://cdn.x/i.png", CustomProvider.parseImage("""{"data":[{"url":"https://cdn.x/i.png"}]}"""))
        assertEquals("QUJD" to null, CustomProvider.parseImage(
            """{"choices":[{"message":{"content":"ok","images":[{"type":"image_url","image_url":{"url":"data:image/png;base64,QUJD"}}]}}]}"""))
        assertNull(CustomProvider.parseImage("""{"choices":[{"message":{"content":"sorry"}}]}"""))
        assertNull(CustomProvider.parseImage("<html>"))
        val img = CustomProvider.ImageSetup(CustomApi.Setup("i", "n", "https://openrouter.ai/api/v1", "k", "google/gemini-2.5-flash-image-preview"),
            CustomProvider.ApiType.OPENROUTER, "", emptyList())
        assertTrue(CustomProvider.chatFirst(img))
        assertFalse(CustomProvider.chatFirst(img.copy(setup = img.setup.copy(model = "dall-e-3"), api = CustomProvider.ApiType.OPENAI)))
        // कोई इमेज मॉडल नहीं = null (तब पुराना DK सर्वर)
        assertNull(CustomProvider.makeImage(c, "a cat"))
        assertFalse(CustomProvider.imageReady(c))
    }

    // ------------------------------------------------------------------ पुरानी कस्टम API → कस्टम प्रोवाइडर

    @Test fun oldCustomApisGroupIntoProviders() {
        val old = listOf(
            CustomApi.Meta("c1", "Mistral", "https://api.mistral.ai/v1/", "mistral-small"),
            CustomApi.Meta("c2", "Mistral", "https://api.mistral.ai/v1", "mistral-large"),
            CustomApi.Meta("c3", "", "https://openrouter.ai/api/v1", "a/b:free"))
        val keys = mapOf("c1" to "k-m", "c2" to "k-m", "c3" to "k-or")
        val out = CustomProvider.fromOldApis(old, { keys[it].orEmpty() }, setOf("mistral"))
        assertEquals(2, out.size)
        val (m, mk) = out[0]
        assertEquals("mistral-2", m.pid); assertEquals("Mistral", m.name); assertEquals("k-m", mk)
        assertEquals(listOf("mistral-small", "mistral-large"), m.models.map { it.id })
        assertEquals(CustomProvider.ApiType.OPENAI.id, m.api)
        assertEquals("", CustomProvider.problem(m, emptySet()))
        val (o, ok) = out[1]
        assertEquals(CustomProvider.ApiType.OPENROUTER.id, o.api); assertEquals("k-or", ok); assertEquals("openrouter-ai", o.pid)
        assertTrue(CustomProvider.validId(o.pid))
        assertEquals(CustomProvider.ApiType.GEMINI, CustomProvider.typeFor("https://generativelanguage.googleapis.com/v1beta/openai"))
        assertEquals(CustomProvider.ApiType.ANTHROPIC, CustomProvider.typeFor("https://api.anthropic.com/v1"))
    }

    @Test fun savedOldApisMoveOnceWithKey() {
        Prefs.edit(c) {
            putString(CustomApi.LIST_PREF, CustomApi.encode(listOf(CustomApi.Meta("c1", "Groq Mine", "https://api.groq.com/openai/v1", "llama-x"))))
            putString(CustomApi.keyPref("c1"), "gsk-old")
            putBoolean("custom_api_list_v2_done", true)
        }
        assertTrue(CustomApi.load(c).isEmpty())
        val p = CustomProvider.load(c).single()
        assertEquals("groq-mine", p.pid); assertEquals(listOf("llama-x"), p.models.map { it.id })
        assertEquals("gsk-old", Prefs.raw(c, CustomProvider.keyPref(p.pid)))
        assertEquals("", Prefs.raw(c, CustomApi.keyPref("c1")))
        // सब पिकर में अब भी वही मॉडल + key
        assertTrue(CustomApi.setups(c).any { it.model == "llama-x" && it.key == "gsk-old" })
        // दोबारा नहीं
        CustomApi.load(c); assertEquals(1, CustomProvider.load(c).size)
        CustomProvider.delete(c, p.pid)
    }

    // ------------------------------------------------------------------ जुड़ाव (source)

    @Test fun wiring() {
        val ui = src("java/com/dk/assistant/CustomProviderActivity.kt")
        listOf("\"Test\"", "\"🔒\"", "Select All (सब चुनें)", "Clear (सब हटाएँ)", "CustomProvider.Filter.values()", "CustomProvider.tick(",
            "BiometricPrompt", "DEVICE_CREDENTIAL", "createConfirmDeviceCredentialIntent", "Guard.secure(this)", "CustomProvider.MASK",
            "vm.lock(true)", "autoFetch(", "CustomProvider.autoFetchReady", "इमेज बनाने वाला", "\"दिखाओ\"")
            .forEach { assertTrue(it, ui.contains(it)) }
        // ताला रहते "दिखाओ" नहीं चलता, लिखी key ड्राफ़्ट में नहीं जाती
        assertTrue(ui.contains("if (d().locked) { toast("))
        assertTrue(ui.contains("if (!quiet && !d().locked) { vm.updateKey(it)") || ui.contains("if (!quiet && !d().locked) { vm.updateKey(v)"))
        // एक ही कस्टम प्रोवाइडर: पुराना कस्टम API बॉक्स हटा
        val menu = src("java/com/dk/assistant/SettingsBrain.kt")
        assertFalse(menu.contains("customApiSection()"))
        assertTrue(menu.contains("customProviderSection()"))
        assertFalse(src("java/com/dk/assistant/SettingsCustomApi.kt").contains("fun SettingsActivity.customApiSection"))
        assertEquals(0, SettingsSearch.ENTRIES.count { it.card.startsWith("कस्टम API") })
        assertTrue(SettingsSearch.ENTRIES.single { it.card == "कस्टम प्रोवाइडर" }.toString().contains("custom api"))
        assertTrue(src("java/com/dk/assistant/CustomApi.kt").contains("CustomProvider.fromOldApis("))
        // DK Computer में मॉडल चुनना (DK Chat वाली सूची, कस्टम सबसे ऊपर)
        val pc = src("java/com/dk/assistant/ComputerActivity.kt")
        assertTrue(pc.contains("pickModel()") && pc.contains("CustomApi.group(CustomApi.setups(c, ApiScopes.PC))") && pc.contains("DkaiPick.choose("))
        // इमेज: कस्टम प्रोवाइडर पहले, फिर पुराना DK सर्वर
        val flux = src("java/com/dk/assistant/FluxImage.kt")
        assertTrue(flux.indexOf("customImage(c, prompt, words)") in 0 until flux.indexOf("if (!BackendConfig.ready())"))
        assertFalse(src("java/com/dk/assistant/CustomProvider.kt").contains("DKLog.d(\"\$key") || src("java/com/dk/assistant/CustomProvider.kt").contains("setup.key}"))
    }
}
