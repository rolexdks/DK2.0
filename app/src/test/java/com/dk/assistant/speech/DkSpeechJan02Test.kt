package com.dk.assistant.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 2 जनवरी 2027 (मालिक: "Sherpa-ONNX हटाकर tinyasr"): DK आवाज़ के नियम - models.json का version नियम, events,
 * भाषा, और हर माइक का DkSpeech से जुड़ना.
 */
class DkSpeechJan02Test {
    private fun src(p: String) = listOf("src/main/$p", "app/src/main/$p").map(::File).first { it.exists() }.readText()
    private fun kt(p: String) = src("java/com/dk/assistant/$p")

    // असली models.json का हिस्सा (2 जनवरी 2027) + एक नकली भविष्य वाली entry
    private val json = """[
      { "languages": ["tinylid"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/tinylid.bin.gz", "version": 10 },
      { "languages": ["silero-vad"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/silero_vad.onnx.gz", "version": 10 },
      { "languages": ["en", "ru", "uk"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/en-ru-uk.tzf.gz", "version": 10 },
      { "languages": ["hi", "hi-Deva", "mr", "mr-Deva", "ur"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/hi-mr-ur.tzf.gz", "version": 10 },
      { "languages": ["hi"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/hi-v11.tzf.gz", "version": 11 },
      { "languages": ["en"], "model": "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/en-fa.tzf.gz", "version": 10 }
    ]"""

    @Test fun versionRule_highestNotAboveLibrary_firstWinsOnTie() {
        val all = TinyCatalog.parse(json)
        val v10 = TinyCatalog.resolve(all, 10)
        assertEquals("hi-mr-ur.tzf", v10["hi"]!!.fileName)            // v11 अनदेखा
        assertEquals("en-ru-uk.tzf", v10["en"]!!.fileName)            // बराबर version = पहली
        assertEquals("silero_vad.onnx", v10["silero-vad"]!!.fileName)
        val v11 = TinyCatalog.resolve(all, 11)
        assertEquals("hi-v11.tzf", v11["hi"]!!.fileName)
        assertEquals("hi-mr-ur.tzf", v11["mr"]!!.fileName)            // कोड के हिसाब से, फ़ाइल के नहीं
        assertTrue(TinyCatalog.resolve(all, 9).isEmpty())
    }

    @Test fun onlyNeededFiles_languagePlusVad() {
        val best = TinyCatalog.resolve(TinyCatalog.parse(json), 10)
        assertEquals(listOf("hi-mr-ur.tzf", "silero_vad.onnx"), TinyCatalog.needed(best, DkSpeechLang.HI).map { it.fileName })
        assertEquals(listOf("hi-mr-ur.tzf", "silero_vad.onnx"), TinyCatalog.needed(best, DkSpeechLang.UR).map { it.fileName })
        assertEquals(listOf("en-ru-uk.tzf", "silero_vad.onnx"), TinyCatalog.needed(best, DkSpeechLang.EN).map { it.fileName })
        assertFalse(TinyCatalog.needed(best, DkSpeechLang.MR).any { it.fileName.startsWith("tinylid") })
    }

    @Test fun codesMatchIgnoringCaseAndUnderscore() {
        assertEquals("sr-latn", TinyCatalog.norm("sr_Latn"))
        assertTrue(TinyCatalog.Entry(listOf("hi-Deva"), "https://x/a.tzf.gz", 10).has("HI_deva"))
    }

    @Test fun languages_fourOnly_defaultHindi_cycle() {
        assertEquals(listOf("hi", "en", "mr", "ur"), DkSpeechLang.entries.map { it.code })
        assertEquals(DkSpeechLang.HI, DkSpeechLang.DEFAULT)
        assertEquals(DkSpeechLang.HI, DkSpeechLang.of("??"))
        assertEquals(DkSpeechLang.EN, DkSpeechLang.HI.next())
        assertEquals(DkSpeechLang.HI, DkSpeechLang.UR.next())
        assertEquals("हिंदी + English", DkSpeechLang.HI.title)
    }

    @Test fun events_commitPartialEou_andJoin() {
        val raw = """[{"type":"commit","words":[{"text":"कल","start":0.1,"end":0.3},{"text":"office","start":0.3,"end":0.6},{"text":",","join":true}]},
            {"type":"partial","open":[{"text":"में"}],"tail":[{"text":"meeting"}]},{"type":"eou","at":3.1,"p":0.93}]"""
        val ev = TinyEvents.parse(raw)
        assertEquals(TinyEvents.Ev.Commit("कल office,"), ev[0])
        assertEquals(TinyEvents.Ev.Partial("में meeting"), ev[1])
        assertEquals(0.93f, (ev[2] as TinyEvents.Ev.Eou).p, 0.001f)
        assertTrue(TinyEvents.parse("not json").isEmpty())
        assertEquals("a b", TinyEvents.join("a ", " b"))
        assertEquals("मेरा फ़ोन नंबर 9876543210 है.",
            TinyEvents.fileText("""[{"text":"मेरा फ़ोन नंबर","start":0,"end":1},{"text":" 9876543210 है.","start":1,"end":2}]"""))
    }

    @Test fun ditherOnlyOnDigitalSilence_andProgressText() {
        val z = FloatArray(1600)
        assertTrue(DkSpeechRules.dither(z, z.size, 3))
        assertTrue(z.any { it != 0f } && z.all { kotlin.math.abs(it) < 0.001f })
        val v = FloatArray(1600) { 0.1f }
        assertFalse(DkSpeechRules.dither(v, v.size, 3))
        assertTrue(v.all { it == 0.1f })
        assertEquals("DK आवाज़ (tinyasr) उतर रहा है: हिंदी + English 50% (16.0 / 32.0 MB)",
            DkSpeechRules.progress("हिंदी + English", 16L shl 20, 32L shl 20))
    }

    @Test fun native_jniNamesMatchKotlin_andPinnedBuild() {
        val c = src("tinyasr/dkasr.c")
        for (f in listOf("version", "lastError", "load", "langs", "start", "push", "finish", "file", "free")) {
            assertTrue(f, c.contains("F($f)(") && kt("speech/TinyNative.kt").contains("external fun $f("))
        }
        assertTrue(c.contains("#define F(n) Java_com_dk_assistant_speech_TinyNative_##n"))
        assertTrue(c.contains("pin_to_big_cores()") && c.contains("tinyasr_set_threads"))
        val g = File(listOf("build.gradle.kts", "app/build.gradle.kts").first { File(it).readText().contains("android {") }).readText()
        assertTrue(g.contains("--features\", \"c-api\", \"--target\", \"aarch64-linux-android"))
        assertTrue(Regex("tinyasrCommit = \"[0-9a-f]{40}\"").containsMatchIn(g))
        assertTrue(g.contains("jniLibs/arm64-v8a/libdkasr.so"))
        assertFalse(g.contains("abiFilters"))   // onnxruntime (wake word, TTS, चेहरा) के 32-bit .so नहीं कटते
        assertTrue(src("tinyasr/include/tinyasr.h").contains("tinyasr_session_new(const tinyasr_models *m, const char *lang"))
    }

    @Test fun everyMicGoesThroughDkSpeech_noGoogleFallback() {
        // चैट / DK Computer / कोडिंग / Studio (स्टोरी) / SevenSymbols = DKComposer; DKAI होम = DkaiScreen - दोनों pick() से
        val pick = kt("SherpaDictation.kt")
        assertTrue(pick.indexOf("if (TinyDictation.usable(c)) TinyDictation(") in 1 until pick.indexOf("else phone(onText, onLevel, onEnd)"))
        val tiny = kt("TinyDictation.kt")
        assertFalse(tiny.contains("InlineDictation") || tiny.contains("SpeechRecognizer"))
        assertTrue(kt("DKChatUi.kt").contains("showNote(msg, canRetry = tiny)"))
        assertTrue(kt("dkai/DkaiScreen.kt").contains("setAction(com.dk.assistant.speech.DkSpeechRules.RETRY) { dictTap() }"))
        // कीबोर्ड 👻
        val ghost = kt("typewriter/TwGhostVoice.kt")
        assertTrue(ghost.indexOf("DkSpeech.usable(c)) { startTiny(); return }") < ghost.indexOf("TwVoice(c, cb, continuous = true).also { it.start(lang.speech) }"))
        assertTrue(kt("dkkb/DkPhotoHost.kt").contains("override fun onGhostLong()"))
        // DK लाइव: नया विकल्प, Gemini Live डिफ़ॉल्ट वैसा ही
        assertTrue(kt("SettingsVoice.kt").contains("Transcriber.LISTEN_TINY to \"DK आवाज़ (tinyasr)"))
        assertTrue(kt("Prefs.kt").contains("getString(\"listen_engine\", \"auto\")"))
        val svc = kt("DKAccessibilityService.kt")
        val i = svc.indexOf("Transcriber.lastWasTiny) {")
        assertTrue(i > 0 && !svc.substring(i, svc.indexOf("return null", i)).contains("googleUntil"))
        assertNotNull(Regex("fun tiny\\(c: Context\\)").find(kt("Transcriber.kt")))
    }
}
