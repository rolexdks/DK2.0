package com.dk.assistant.dkai

import com.dk.assistant.AiException
import com.dk.assistant.AiRouter
import com.dk.assistant.DkSelf
import com.dk.assistant.backend.BackendException
import com.dk.assistant.backend.BackendWire
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 29 नवंबर 2026 (मालिक): DK सर्वर के हर API का हर मॉडल चैट के मॉडल पिकर में हर प्लान में (Basic, Premium, Boss / All-rounder,
 * बिना लाइसेंस की भी); चैट सबके लिए असीमित, सीमा सिर्फ़ आवाज़ (10 मिनट) पर; नाम "DK AI ..."; One AI के paid सिर्फ़ Premium / Boss
 * में "(Paid)" के साथ; DK को अपने सारे मॉडल पता हों (सबसे तेज़ = सच में सबसे तेज़, सबसे ताकतवर, नए मॉडल आने वाले हैं).
 */
class AllModelsChatTest {
    @After fun reset() {
        AiRouter.readyOverride = null; AiRouter.freeOverride = null; AiRouter.oneAiOverride = null
        AiRouter.chatUnlimitedOverride = null; DkSelf.models = { "" }
    }

    private val main = listOf(File("src/main/java/com/dk/assistant"), File("app/src/main/java/com/dk/assistant")).first { it.exists() }
    private fun src(n: String) = File(main, n).readText()
    private fun repo(n: String) = listOf(File("../$n"), File(n)).first { it.exists() }.readText()

    private val list = listOf(
        "groq-llama-8b" to "llama-3.1-8b-instant", "groq-llama-70b" to "llama-3.3-70b-versatile",
        "gemini" to "gemini-3.8-flash", "cloudflare-llama" to "@cf/meta/llama-3.2-3b-instruct",
        "oneai" to "z-ai-glm-5.3:free", "oneai" to "claude-opus-5-5", "openai" to "gpt-6-astra",
    )
    private val paid = setOf("oneai" to "claude-opus-5-5", "openai" to "gpt-6-astra")

    @Test fun freePlansSeeAllFreeModelsWithoutPaid() {
        val g = DkAiModels.groupOf(list, paid, paidOk = false)!!
        assertEquals(5, g.entries.size)
        assertTrue(g.entries.none { it.paid || it.title.contains("Paid") })
        for (e in g.entries) {
            assertTrue(e.title, e.title.startsWith("DK AI "))
            for (b in listOf("llama", "gemini", "glm", "claude", "gpt", "groq", "cloudflare")) assertFalse("${e.title} में $b", e.title.lowercase().contains(b))
        }
        // चरण वाले नाम भी साफ़ (कंपनी नहीं) और अलग
        assertEquals(g.entries.size, g.entries.map { it.title.lowercase() }.toSet().size)
    }

    @Test fun premiumAndBossSeePaidLabelled() {
        val g = DkAiModels.groupOf(list, paid, paidOk = true)!!
        assertEquals(list.size, g.entries.size)
        val p = g.entries.filter { it.paid }
        assertEquals(2, p.size)
        assertTrue(p.all { it.title.endsWith(DkAiModels.PAID_TAG) && it.title.startsWith("DK AI ") })
        assertTrue(g.entries.filter { !it.paid }.none { it.title.contains("Paid") })
        // असली id अंदर
        assertTrue(g.entries.any { DkAiNames.decode(it.model) == ("oneai" to "claude-opus-5-5") })
    }

    @Test fun serverListWithPaidAndSpeed() {
        val body = """{"ok":true,"server_ai":true,"chat":true,"models":[{"provider":"groq-llama-8b","model":"llama-3.1-8b-instant","ms":210},
            {"provider":"oneai","model":"claude-opus-5-5","paid":true},{"provider":"gemini","model":"gemini-3.8-flash","ms":null},
            {"provider":"","model":"x"},{"provider":"oneai","model":"claude-opus-5-5","paid":true}]}"""
        val full = BackendWire.serverModelsFull(body)
        assertEquals(3, full.size)
        assertEquals(BackendWire.ServerModel("groq-llama-8b", "llama-3.1-8b-instant", false, 210), full[0])
        assertTrue(full[1].paid); assertNull(full[1].ms); assertNull(full[2].ms)
        assertEquals(full.map { it.provider to it.model }, BackendWire.serverModels(body))
        assertTrue(BackendWire.serverModelsFull("""{"server_ai":false,"models":[{"provider":"a","model":"b"}]}""").isEmpty())
        assertTrue(BackendWire.serverModelsFull("गड़बड़").isEmpty())
    }

    @Test fun statusKnowsChatUnlimited() {
        assertTrue(BackendWire.status("""{"level":"free","server_ai":false,"chat_unlimited":true}""").chatUnlimited)
        assertFalse(BackendWire.status("""{"level":"free","chat_unlimited":false}""").chatUnlimited)
        assertTrue("पुराना सर्वर (field नहीं) = असीमित मानो", BackendWire.status("""{"level":"free"}""").chatUnlimited)
    }

    @Test fun freeUserChatGoesToServer() {
        AiRouter.readyOverride = true; AiRouter.oneAiOverride = false
        AiRouter.freeOverride = true
        assertFalse(AiRouter.serverAiOk())
        assertFalse("आवाज़ / Live वाला पुराना रास्ता वैसा", AiRouter.fallback(AiException(429, "limit")))
        assertTrue(AiRouter.serverChatOk())
        assertTrue(AiRouter.chatFallback(AiException(429, "limit")))
        assertTrue(AiRouter.chatFallback(null))
        assertFalse(AiRouter.chatFallback(kotlinx.coroutines.CancellationException("x")))
        assertFalse(AiRouter.chatFallback(BackendException(403, BackendWire.LICENSE_REQUIRED, "x", "y")))
        AiRouter.chatUnlimitedOverride = false
        assertFalse("सर्वर कहे असीमित नहीं = पुराना नियम", AiRouter.chatFallback(AiException(429, "limit")))
        AiRouter.readyOverride = false; AiRouter.chatUnlimitedOverride = true
        assertFalse("सर्वर ही नहीं", AiRouter.chatFallback(null))
    }

    @Test fun dkKnowsItsModels() {
        val ms = mapOf(("groq-llama-8b" to "llama-3.1-8b-instant") to 180, ("gemini" to "gemini-3.8-flash") to 900)
        val t = DkAiModels.infoOf(list, paid, paidOk = false, ms = ms)
        val rows = DkAiNames.rank(list.filter { it !in paid })
        assertTrue(t.contains("Most powerful (biggest) DK AI model: ${rows.first().label}"))
        val fast = rows.first { it.provider == "groq-llama-8b" }.label
        assertTrue(t, t.contains("Fastest DK AI model: $fast (measured: first word in about 180 ms)"))
        assertTrue(t.contains("Many more new DK AI models are coming soon"))
        assertTrue(t.contains("UNLIMITED for everyone") && t.contains("10 minutes"))
        // 29 नवंबर 2026 (मालिक): Paid सिर्फ़ Boss के लिए (Premium भी नहीं)
        assertTrue(t.contains("ONLY for DK's owner (Boss"))
        assertFalse(t.contains("only in Premium and Boss"))
        assertTrue(t.contains("answer truthfully about them"))
        assertTrue(t.contains(DkaiUltra.NAME))
        // 29 नवंबर 2026 (मालिक): "DK को पता सब होना चाहिए - कौन-कौन Paid है और कौन नॉर्मल" = हर प्लान में Paid के नाम भी
        // (सिर्फ़ जानकारी - picker में Boss के सिवा नहीं, [freePlansSeeAllFreeModelsWithoutPaid])
        val all = DkAiNames.rank(list)
        for (r in all) assertTrue(r.label, t.contains(r.label))
        for (r in all.filter { (it.provider to it.model) in paid }) assertTrue(r.label, t.contains(r.label + DkAiModels.PAID_TAG + " - Paid, Boss only"))
        assertTrue(t.contains("The current user is NOT Boss"))
        assertTrue(t.contains("Totals: 7 DK AI models = 5 free (normal) + 2 Paid (Boss only)"))
        assertTrue("A to Z", t.contains("ALL DK AI models A to Z"))
        val az = t.substringAfter("ALL DK AI models A to Z (name - category): ").substringBefore(".\n").split("; ").map { it.substringBefore(" - ") }
        assertEquals(all.size, az.size)
        assertEquals(az.sortedBy { it.lowercase() }, az)
        assertTrue("3-4 पर मत रुको", t.contains("do not stop at 3 or 4"))
        assertTrue(t.contains("By category") && t.contains("Paid (Boss only): "))
        for (r in rows) assertTrue(r.label, t.contains(r.label))
        // असली ids / कंपनियाँ नहीं
        for (b in listOf("llama-3.1", "gemini-3.8", "claude-opus", "gpt-6")) assertFalse(b, t.contains(b))

        val boss = DkAiModels.infoOf(list, paid, paidOk = true, ms = ms)
        assertTrue(boss.contains(DkAiModels.PAID_TAG))
        assertTrue(boss.contains("The current user IS Boss"))
        assertTrue("paid सबसे तेज़ में नहीं गिना", boss.contains("Fastest DK AI model: $fast"))

        // कुछ नापा नहीं = सबसे हल्का; सूची खाली = सच्चा जवाब, नाम नहीं गढ़ना
        val light = DkAiModels.fastest(rows, emptyMap())!!
        assertEquals(rows.last(), light.first); assertNull(light.second)
        val none = DkAiModels.infoOf(emptyList(), emptySet(), false, emptyMap())
        assertTrue(none.contains("has not loaded yet") && none.contains("coming soon"))
        assertNotNull(DkAiModels.fastest(rows, ms))
    }

    @Test fun modelQuestionsGetTheList() {
        DkSelf.models = { "DK AI MODELS: x" }
        for (q in listOf("तुम्हारा सबसे तेज़ मॉडल कौन सा है?", "DK AI के कितने models हैं", "which AI is the most powerful", "ChatGPT कैसा है")) {
            assertTrue(q, DkSelf.forQuestion(q).contains("DK AI MODELS: x"))
        }
        assertEquals("", DkSelf.forQuestion("आज मौसम कैसा है"))
        assertTrue(DkSelf.full().endsWith("DK AI MODELS: x"))
        DkSelf.models = { throw IllegalStateException("x") }
        assertEquals("", DkSelf.forQuestion("तुम्हारा मॉडल"))
    }

    @Test fun wiring() {
        assertTrue(src("DKApp.kt").contains("DkSelf.models = { com.dk.assistant.dkai.DkAiModels.info(this) }"))
        assertTrue(src("dkai/DkAiModels.kt").contains("fun show(c: Context): Boolean = AiRouter.backendReady()"))
        val bm = src("BrainManager.kt")
        assertTrue(bm.contains("(if (fromLive) AiRouter.serverAiOk() else AiRouter.serverChatOk())"))
        assertTrue(bm.contains("if (!AiRouter.chatFallback(null)) return null"))
        assertTrue(src("AiRouter.kt").contains("if (task == Task.CHAT) return OneAiThenServer(one) { server.takeIf { backendReady() && serverChatOk() } }"))
        assertTrue(src("backend/BackendApi.kt").contains("Plan.noteChatUnlimited(c, it.chatUnlimited)"))
        assertTrue(src("SettingsLicense.kt").contains("लिखकर चैट: असीमित"))
        assertTrue(src("GeminiLiveSetup.kt").contains("all its DK AI models (fastest, most powerful, Paid ones)"))
        val cfg = repo("backend/src/config.js")
        assertTrue(cfg.contains("export const FREE_CHAT_UNLIMITED = true;"))
        assertTrue("आवाज़ की सीमा वैसी", cfg.contains("export const FREE_VOICE_SECONDS = 600;"))
    }

    // 29 नवंबर 2026 (मालिक): "पेड वाला सिर्फ़ मैं (Boss) यूज़ कर सकता हूँ, बाकी किसी में शो नहीं; पर DK को A-Z सब पता हो"
    @Test fun paidOnlyForBossButNamesKnown() {
        val body = """{"server_ai":true,"models":[{"provider":"gemini","model":"gemini-3.8-flash"}],""" +
            """"paid_names":[{"provider":"oneai","model":"claude-opus-5-5","paid":true},{"provider":"openai","model":"gpt-6-astra"},{"provider":"","model":"x"}]}"""
        val full = BackendWire.serverModelsFull(body)
        assertEquals(3, full.size)
        assertTrue(full.filter { it.provider != "gemini" }.all { it.paid })
        val g = DkAiModels.groupOf(full.map { it.provider to it.model }, full.filter { it.paid }.map { it.provider to it.model }.toSet(), paidOk = false)!!
        assertEquals("picker में सिर्फ़ मुफ़्त", 1, g.entries.size)
        val m = src("dkai/DkAiModels.kt")
        assertTrue("सिर्फ़ Boss", m.contains("fun paidAllowed(c: Context): Boolean = com.dk.assistant.backend.BackendSession.owner(c)"))
        assertTrue("पहले चुना Paid = Auto", m.contains("?.takeIf { paidAllowed(c) || it !in paidSet(c) }"))
        assertTrue(src("backend/BackendWire.kt").contains("o?.optString(\"need\") == \"owner\""))
        assertTrue("ऐप खुलते ही सूची", src("DKApp.kt").contains("com.dk.assistant.dkai.DkAiModels.refresh(this)"))
        val idx = repo("backend/src/index.js")
        assertTrue(idx.contains("const boss = lv.level === \"owner\";") && idx.contains("paid_names"))
        assertTrue(repo("backend/src/ai.js").contains("const base = boss ? all : all.filter((c) => !PAID_PROVIDERS.includes(c.id));"))
    }
}
