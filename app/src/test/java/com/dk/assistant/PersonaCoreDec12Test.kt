package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 12 दिसंबर 2026 (मालिक, MULTI-PERSONA CORE): DK / JARVIS / ULTRON / VENOM - एक बोले, याद सबकी एक. 13 दिसंबर 2026: + FRIDAY, नई लाइनें / रंग ([AgentRegistry]) */
class PersonaCoreDec12Test {
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    @Test fun enumMatchesOwnerSpec() {
        assertEquals(0xFF2979FF, PersonaType.DK.themeColor)   // 13 दिसंबर 2026: Electric Blue
        assertEquals("Aoede", PersonaType.DK.voiceId)
        assertEquals("JARVIS ONLINE", PersonaType.JARVIS.transitionTagline)
        assertEquals("Charon", PersonaType.JARVIS.voiceId)
        assertEquals(0.9f, PersonaType.ULTRON.pitch, 0.001f)
        assertEquals(1.08f, PersonaType.ULTRON.speechRate, 0.001f)
        assertEquals("SYSTEM OVERRIDE: ULTRON", PersonaType.ULTRON.transitionTagline)
        assertEquals(0xFF6A1B9A, PersonaType.VENOM.themeColor)
        assertEquals("BONDED: VENOM", PersonaType.VENOM.transitionTagline)
        assertEquals(PersonaType.VENOM, PersonaType.fromTag("venom"))
        assertEquals(PersonaType.ULTRON, PersonaType.fromTag(" ULTRON "))
        assertEquals(PersonaType.FRIDAY, PersonaType.fromTag("friday"))   // 13 दिसंबर 2026: FRIDAY अपना किरदार
        assertNull(PersonaType.fromTag("hamdard"))
    }

    @Test fun switchTagParsedAndStripped() {
        val p = PersonaSwitchParser.parse("हम्फ़। ठीक है, जाओ उसके पास...\n[[SWITCH:DK]]")
        assertEquals(PersonaType.DK, p.switchTarget)
        assertEquals("हम्फ़। ठीक है, जाओ उसके पास...", p.cleanText)
        assertEquals(PersonaType.ULTRON, PersonaSwitchParser.parse("ok [[switch:ultron]]").switchTarget)
        val none = PersonaSwitchParser.parse("बस ऐसे ही बात")
        assertNull(none.switchTarget); assertEquals("बस ऐसे ही बात", none.cleanText)
        assertTrue(PersonaSwitchParser.hasTag("[[SWITCH:FRIDAY]]"))
        assertFalse(PersonaSwitchParser.hasTag("[[SWITCH:HAMDARD]]"))
        // चलते जवाब में अधूरा टैग भी न दिखे
        assertEquals("जी सर।", PersonaSwitchParser.streamSafe("जी सर। [[SWI"))
        assertEquals("जी सर।", PersonaSwitchParser.streamSafe("जी सर। [[SWITCH:VENOM]]"))
    }

    @Test fun callByVoice() {
        assertEquals(PersonaType.ULTRON, PersonaCore.parseCall("अल्ट्रॉन को बुलाओ"))
        assertEquals(PersonaType.ULTRON, PersonaCore.parseCall("जार्विस, अल्ट्रॉन को बुलाओ"))
        assertEquals(PersonaType.VENOM, PersonaCore.parseCall("वेनम को लाओ"))
        assertEquals(PersonaType.VENOM, PersonaCore.parseCall("switch to venom"))
        assertEquals(PersonaType.ULTRON, PersonaCore.parseCall("ultron ko bulao"))
        assertNull(PersonaCore.parseCall("अल्ट्रॉन को मत बुलाओ"))
        assertNull(PersonaCore.parseCall("अल्ट्रॉन कौन है और क्या करता है"))
        assertNull(PersonaCore.parseCall("जार्विस को बुलाओ"))   // JARVIS / DK = पुराना JarvisMode.parse
        assertEquals(PersonaType.VENOM, PersonaCore.switchFor("वेनम को बुलाओ", PersonaType.DK))
        assertNull(PersonaCore.switchFor("वेनम को बुलाओ", PersonaType.VENOM))
        // "मोड" वाली बात - पुराना AssistantPersona
        assertEquals(AssistantPersona.Cmd.On(AssistantPersona.A.ULTRON), AssistantPersona.parse("अल्ट्रॉन मोड ऑन करो"))
        assertEquals(AssistantPersona.Cmd.On(AssistantPersona.A.VENOM), AssistantPersona.parse("venom mode on"))
    }

    @Test fun mapsOldModes() {
        assertEquals(PersonaType.JARVIS, PersonaCore.of(true, AssistantPersona.A.VENOM))
        assertEquals(PersonaType.ULTRON, PersonaCore.of(false, AssistantPersona.A.ULTRON))
        assertEquals(PersonaType.VENOM, PersonaCore.of(false, AssistantPersona.A.VENOM))
        assertEquals(PersonaType.DK, PersonaCore.of(false, AssistantPersona.A.HAMDARD))
        assertEquals(PersonaType.FRIDAY, PersonaCore.of(false, AssistantPersona.A.FRIDAY))
        assertEquals(PersonaType.DK, PersonaCore.of(false, null))
        assertTrue(AssistantPersona.A.ULTRON.male)
    }

    @Test fun exitAndEntryLines() {
        assertEquals("ठीक है बॉस, अल्ट्रॉन को लाइन पर ला रही हूँ। मैं बैकग्राउंड में हूँ।", PersonaCore.exitLine(PersonaType.DK, PersonaType.ULTRON))
        assertTrue(PersonaCore.exitLine(PersonaType.JARVIS, PersonaType.VENOM).contains("कंट्रोल वेनम को सौंप रहा हूँ") )
        assertTrue(PersonaCore.exitLine(PersonaType.ULTRON, PersonaType.DK).startsWith("हट साला, बोर कर दिया"))
        assertTrue(PersonaCore.exitLine(PersonaType.VENOM, PersonaType.JARVIS).startsWith("हम्म... ठीक है, जा रहे हैं"))
        assertTrue(PersonaCore.entryLine(PersonaType.JARVIS, PersonaType.ULTRON).contains("जार्विस आपकी सेवा में है"))
        assertTrue(PersonaCore.entryLine(PersonaType.ULTRON, PersonaType.DK).startsWith("अबे फिर से मेरी ज़रूरत पड़ गई?"))
        assertTrue(PersonaCore.entryLine(PersonaType.VENOM, PersonaType.DK).startsWith("हम वेनम हैं..."))
        assertTrue(PersonaCore.entryLine(PersonaType.FRIDAY, PersonaType.JARVIS).startsWith("फ्राइडे ऑनलाइन है बॉस"))
        assertTrue(PersonaCore.entryLine(PersonaType.DK, PersonaType.VENOM).startsWith("मैं वापस आ गई बॉस"))
        // VENOM कभी "मैं" नहीं
        for (to in PersonaType.values()) assertFalse(PersonaCore.exitLine(PersonaType.VENOM, to).contains("मैं"))
        for (from in PersonaType.values()) assertFalse(PersonaCore.entryLine(PersonaType.VENOM, from).contains("मैं"))
        val q = PersonaCore.quick(PersonaType.VENOM, PersonaType.JARVIS)
        assertEquals(PersonaCore.TYPE, q.action.getString("type"))
        assertEquals("VENOM", q.action.getString("to")); assertEquals("JARVIS", q.action.getString("from"))
        assertEquals(PersonaCore.exitLine(PersonaType.JARVIS, PersonaType.VENOM), q.ack)
        val n = PersonaCore.exitNote(PersonaType.DK, PersonaType.ULTRON)
        assertTrue(n.contains("Do NOT speak as ULTRON"))
    }

    @Test fun sharedMemoryRoundTripAndEntry() {
        val h = PersonaCore.Handoff(PersonaType.JARVIS, PersonaType.ULTRON, "कोड में null आ रहा है सर", "ये बग नहीं जा रहा, अल्ट्रॉन को बुलाओ", 123L)
        assertEquals(h, PersonaCore.decode(PersonaCore.encode(h)))
        assertNull(PersonaCore.decode("")); assertNull(PersonaCore.decode("{bad"))
        val note = PersonaCore.entryNote(h)
        assertTrue(note.contains("You are now ULTRON") && note.contains("कोड में null") && note.contains("अल्ट्रॉन को बुलाओ"))
        assertTrue(note.contains(PersonaCore.entryLine(PersonaType.ULTRON, PersonaType.JARVIS)))
        PersonaCore.armEntry(note, 1_000)
        assertEquals(note, PersonaCore.takeEntry(2_000))
        assertNull(PersonaCore.takeEntry(3_000))                      // सिर्फ़ एक बार
        PersonaCore.armEntry(note, 10_000)
        assertNull(PersonaCore.takeEntry(10_000 + PersonaCore.ENTRY_MS + 1))   // पुरानी = नहीं
    }

    @Test fun teamPromptHasAllFourAndProtocol() {
        val h = PersonaCore.Handoff(PersonaType.DK, PersonaType.VENOM, "आज मूड ठीक नहीं", "हिम्मत चाहिए", 1L)
        val b = PersonaCore.teamBlock(PersonaType.VENOM, h)
        assertTrue(b.contains("ACTIVE_PERSONA = VENOM"))
        assertTrue(b.contains("Dhiraj Kumar Singh"))
        assertTrue(b.contains("[[SWITCH:ULTRON]]") && b.contains("NEVER speak as the new character"))
        assertTrue(b.contains("NEVER \"मैं\""))
        assertTrue(b.contains("SHARED MEMORY: DK spoke before you"))
        assertTrue(b.length < 1_000)   // Live निर्देश की सीमा
        // याद सिर्फ़ उसी के लिए जिसके पास बात आई
        assertFalse(PersonaCore.teamBlock(PersonaType.JARVIS, h).contains("SHARED MEMORY"))
        // DK (कोई बदलाव नहीं) = Live में कुछ नहीं; चैट में छोटा नियम
        assertEquals("", PersonaCore.teamBlock(PersonaType.DK, null))
        assertTrue(PersonaCore.liteBlock().contains("[[SWITCH:ULTRON]]") && PersonaCore.liteBlock().length < 300)
        assertTrue(PersonaCore.teamBlock(PersonaType.DK, PersonaCore.Handoff(PersonaType.VENOM, PersonaType.DK, "", "", 1L)).contains("ACTIVE_PERSONA = DK"))
        assertTrue(AssistantPersona.blockFor(AssistantPersona.A.VENOM, "बॉस").contains("\"हम\" - NEVER \"मैं\""))
        assertTrue(AssistantPersona.blockFor(AssistantPersona.A.ULTRON, "बॉस").contains("your name is ULTRON"))
    }

    @Test fun sfxIsGeneratedNotBundled() {
        for (p in PersonaType.values()) {
            val s = PersonaSfx.samples(p)
            assertTrue(s.size in PersonaSfx.RATE / 2..PersonaSfx.RATE)
            assertTrue(s.any { it.toInt() != 0 })
            assertTrue(kotlin.math.abs(s.first().toInt()) < 2000 && kotlin.math.abs(s.last().toInt()) < 2000)   // क्लिक नहीं
        }
    }

    @Test fun wiredEverywhere() {
        assertTrue(src("LocalRouter.kt").contains("PersonaCore.parseCall(raw)?.let { return Split(PersonaCore.quick(it), null) }"))
        assertTrue(src("LocalRouter.kt").contains("JarvisMode.parse(raw)?.let { return Split(JarvisMode.quick(it), null) }"))
        assertTrue(src("DKState.kt").contains("PersonaSwitchParser.parse(raw0)"))
        assertTrue(src("DKState.kt").contains("PersonaSwitchParser.streamSafe"))
        assertTrue(src("GeminiLiveTurn.kt").contains("PersonaCore.takeEntry"))
        assertTrue(src("GeminiLiveTurn.kt").contains("JarvisMode.takeGreet"))
        assertTrue(src("GeminiLiveCaption.kt").contains("PersonaCore.switchFor(t, PersonaCore.active(svc))"))
        assertTrue(src("DKAccessibilityService.kt").contains("PersonaCore.TYPE ->"))
        assertTrue(src("AssistantPersona.kt").contains("+ PersonaCore.block(c)"))
        assertEquals(2, Regex(Regex.escape("append(PersonaCore.chatLite(ctx))")).findAll(src("BrainManager.kt")).count())
        assertTrue(src("OrbView.kt").contains("drawPersonaFx(c, now)"))
        assertTrue(src("PhoneVoice.kt").contains("pitch0 * pp.pitch"))
        assertNotNull(src("SettingsVoice.kt").let { if (it.contains("PersonaCore.ORB_PREF") && it.contains("PersonaCore.SFX_PREF")) it else null })
    }
}
