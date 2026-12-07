package com.dk.assistant

import android.app.Application
import com.dk.assistant.agent.social.WaVoicePlayRules
import com.dk.assistant.agent.social.WaVoicePlayRules.Note
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * 7 दिसंबर 2026 (मालिक: "DK ने WhatsApp पर वॉइस मैसेज भेजा, फिर 'प्ले करके सुनाओ' बोला - DK ने कुछ नहीं किया").
 * [WaVoicePlayRules] (याद / चुनना / पहचानना), [WaVoiceNote] की सूची (ऐप बंद के बाद भी), और Live की wiring.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WaVoicePlayDec07Test {

    private fun src(rel: String): String = listOf(File("src/main/java/com/dk/assistant/$rel"), File("app/src/main/java/com/dk/assistant/$rel"))
        .first { it.exists() }.readText()

    private fun n(i: Int, who: String) = Note("/data/c/voice_notes/dk_voice_$i.m4a", who, 1_000L + i, "मैं DK हूँ … संदेश $i")

    // ---- 1. पहचानना (intent)
    @Test fun ownerPhrasesArePlayRequests() {
        listOf(
            "जो वॉइस मैसेज भेजा वो प्ले करो", "ठीक है DK, जो वॉइस मैसेज भेजा उसे प्ले करो", "अपनी आवाज़ में भेजा हुआ सुनाओ",
            "ठीक है DK, वॉइस मैसेज चलाओ", "राहुल को जो भेजा वो सुनाओ", "voice message play karo", "play the voice message",
        ).forEach { assertTrue(it, WaVoicePlayRules.wants(it, recent = false)) }
        // छोटे वाक्य - सिर्फ़ ताज़ा भेजे वॉइस मैसेज के बाद
        listOf("प्ले करके सुनाओ", "वो मैसेज सुनाओ", "play it", "सुनाओ वो वाला").forEach {
            assertTrue(it, WaVoicePlayRules.wants(it, recent = true))
            assertFalse(it, WaVoicePlayRules.wants(it, recent = false))
        }
    }

    @Test fun otherThingsAreNotPlayRequests() {
        listOf(
            "राहुल को वॉइस मैसेज भेजो", "वॉइस मैसेज भेज दो कि कल आऊँगा", "गाना प्ले करो", "यूट्यूब पर वीडियो चलाओ", "कहानी सुनाओ",
            "राहुल का मैसेज पढ़कर सुनाओ", "नोटिफिकेशन सुनाओ", "WhatsApp खोलो",
        ).forEach { assertFalse(it, WaVoicePlayRules.wants(it, recent = true)) }
    }

    @Test fun nameFromSentence() {
        assertEquals("राहुल", WaVoicePlayRules.contactIn("राहुल को जो भेजा वो सुनाओ"))
        assertEquals("राहुल", WaVoicePlayRules.contactIn("ठीक है DK, राहुल को जो वॉइस मैसेज भेजा वो प्ले करो"))
        assertEquals("मम्मी", WaVoicePlayRules.contactIn("मम्मी वाला वॉइस मैसेज सुनाओ"))
        assertEquals("", WaVoicePlayRules.contactIn("जो वॉइस मैसेज भेजा वो प्ले करो"))
        assertEquals("", WaVoicePlayRules.contactIn("प्ले करके सुनाओ"))
    }

    // ---- 2. चुनना: दो लोग, नाम से / सबसे आख़िरी
    @Test fun pickByNameOrLatest() {
        val l = listOf(n(1, "राहुल शर्मा"), n(2, "Amit"), n(3, "राहुल शर्मा"), n(4, "Amit"))
        assertEquals(n(4, "Amit"), WaVoicePlayRules.pick(l, ""))
        assertEquals(n(4, "Amit"), WaVoicePlayRules.pick(l, null))
        assertEquals(n(3, "राहुल शर्मा"), WaVoicePlayRules.pick(l, "राहुल"))
        assertEquals(n(3, "राहुल शर्मा"), WaVoicePlayRules.pick(l, "राहुल जी"))
        assertEquals(n(4, "Amit"), WaVoicePlayRules.pick(l, "amit"))
        assertNull(WaVoicePlayRules.pick(l, "सीमा"))
        assertNull(WaVoicePlayRules.pick(emptyList(), ""))
    }

    // ---- 3. कुछ भेजा ही नहीं
    @Test fun noneSentLine() {
        assertEquals("अभी तक मैंने कोई वॉइस मैसेज नहीं भेजा।", WaVoicePlayRules.NONE_SENT)
        assertTrue(WaVoicePlayRules.noneNote("").contains(WaVoicePlayRules.NONE_SENT))
        assertTrue(WaVoicePlayRules.noneNote("सीमा").contains("सीमा को अभी तक मैंने कोई वॉइस मैसेज नहीं भेजा।"))
        val p = WaVoicePlayRules.playingNote(n(1, "राहुल"))
        assertTrue(p.contains("ठीक है, सुनाता हूँ")); assertTrue(p.contains("never ask"))
    }

    // ---- 4. आख़िरी 10 याद, बाकी की फ़ाइल मिटे; सूची वाली फ़ाइल कभी नहीं
    @Test fun keepLastTenAndPrune() {
        var l = emptyList<Note>()
        for (i in 1..12) l = WaVoicePlayRules.push(l, n(i, "X$i"))
        assertEquals(10, l.size); assertEquals(n(3, "X3"), l.first()); assertEquals(n(12, "X12"), l.last())
        val before = l
        val after = WaVoicePlayRules.push(before, n(13, "X13"))
        assertEquals(listOf(n(3, "X3")), WaVoicePlayRules.dropped(before, after))
        val now = 100L * 24 * 3600_000L
        val old = now - 48 * 3600_000L
        val files = listOf("dk_voice_5.m4a" to old, "dk_voice_5.wav" to old, "dk_voice_99.m4a" to old, "dk_voice_98.wav" to now - 60_000L)
        assertEquals(listOf("dk_voice_99.m4a"), WaVoicePlayRules.toDelete(files, l, now))
    }

    // ---- 5. ऐप बंद करके खोलो = सूची बची (SharedPreferences + JSON)
    @Test fun historySurvivesRestart() {
        val c = RuntimeEnvironment.getApplication()
        val d = WaVoiceNote.dir(c).apply { mkdirs() }
        val f1 = File(d, "dk_voice_t1.m4a").apply { writeBytes(ByteArray(2000)) }
        val f2 = File(d, "dk_voice_t2.m4a").apply { writeBytes(ByteArray(2000)) }
        WaVoiceNote.remember(c, Note(f1.absolutePath, "राहुल", 10L, "पहला"))
        WaVoiceNote.remember(c, Note(f2.absolutePath, "अमित", 20L, "दूसरा"))
        // "restart": JSON दोबारा पढ़ो
        val raw = c.getSharedPreferences("dk_prefs", android.content.Context.MODE_PRIVATE).getString("wa_voice_sent_v1", "")
        val back = WaVoicePlayRules.decode(raw)
        assertEquals(listOf("राहुल", "अमित"), back.map { it.contact })
        assertEquals(f1.absolutePath, back[0].path); assertEquals("पहला", back[0].text); assertEquals(10L, back[0].at)
        assertEquals(back, WaVoiceNote.sent(c))
        assertEquals("राहुल", WaVoicePlayRules.pick(WaVoiceNote.sent(c), "राहुल")?.contact)
        assertTrue(f1.isFile && f2.isFile)          // भेजने के बाद फ़ाइल मिटी नहीं
        assertEquals(emptyList<Note>(), WaVoicePlayRules.decode("टूटा हुआ"))
    }

    @Test fun whatsappPlayButton() {
        assertTrue(WaVoicePlayRules.isPlayButton("com.whatsapp:id/control_btn", ""))
        assertTrue(WaVoicePlayRules.isPlayButton("", "Play"))
        assertTrue(WaVoicePlayRules.isPlayButton("", "चलाएँ"))
        assertFalse(WaVoicePlayRules.isPlayButton("", "Pause"))
        assertFalse(WaVoicePlayRules.isPlayButton("com.whatsapp:id/send", "Send"))
        assertTrue(WaVoicePlayRules.holdMs("a".repeat(1300)) <= 90_000L && WaVoicePlayRules.holdMs("") >= 6_000L)
    }

    // ---- 6. Live / फ़ोन में जुड़ा हुआ
    @Test fun wiredIntoLiveAndPhone() {
        assertTrue(WaVoicePlayRules.ACTION in LiveToolSlim.CORE)
        assertTrue(src("GeminiLiveSetup.kt").contains("\"name\", \"play_last_voice_message\""))
        assertTrue(src("GeminiLiveSetup.kt").contains("\"contact_name\""))
        assertTrue(PLAY_VOICE_DESC.contains("never say it is not possible"))
        assertTrue(LiveDiet.core(false, false).contains("play_last_voice_message"))
        assertTrue(LiveDiet.core(false, false).contains("never say it is not possible"))
        assertTrue(LiveDiet.SHORT.containsKey(WaVoicePlayRules.ACTION))
        assertTrue(src("GeminiLiveTools.kt").contains("?: voicePlayIntercept(name, args)"))
        assertTrue(src("GeminiLiveTools.kt").contains("muteMic(on)"))
        val wa = src("WaVoiceNote.kt")
        assertTrue(wa.contains("remember(svc, WaVoicePlayRules.Note(f.absolutePath, contact"))
        assertFalse(wa.contains("24 * 3600_000L }?.forEach { it.delete() }"))     // पुरानी 24 घंटे वाली अंधी सफ़ाई गई
        assertTrue(src("WaVoicePlayer.kt").contains("MediaPlayer()"))
        assertTrue(src("DoneTasks.kt").contains("put(\"file\", it.path)"))
        assertTrue(src("DKAccessibilityService.kt").contains("WaVoicePlayRules.ACTIONS -> WaVoiceNote.playLast"))
        // फ़ोन का तेज़ रास्ता इसे "ऐप खोलो" / गाना नहीं समझे
        assertNull(LocalRouter.route("जो वॉइस मैसेज भेजा वो प्ले करो", listOf("dk", "डीके")))
        assertNull(LocalRouter.route("वॉइस मैसेज चलाओ", listOf("dk", "डीके")))
    }
}
