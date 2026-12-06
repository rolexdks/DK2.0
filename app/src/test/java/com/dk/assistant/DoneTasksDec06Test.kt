package com.dk.assistant

import com.dk.assistant.agent.master.DoneRules
import com.dk.assistant.agent.master.DoneRules.Kind
import com.dk.assistant.agent.master.DoneRules.Ref
import com.dk.assistant.agent.social.WaVoiceRules
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 6 दिसंबर 2026 (मालिक): काम की सूची + "दिखाओ" पर वही काम दोबारा, WhatsApp वॉइस मैसेज, चैट बिना पूछे, एजेंट की याददाश्त.
 */
class DoneTasksDec06Test {
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()
    private fun a(vararg p: Pair<String, String>) = JSONObject().apply { p.forEach { put(it.first, it.second) } }

    private fun add(l: List<DoneRules.Task>, said: String, action: JSONObject, pkg: String = ""): List<DoneRules.Task> =
        DoneRules.fromAction(DoneRules.nextSeq(l), said, action, pkg, 1000L + l.size)?.let { DoneRules.push(l, it) } ?: l

    // ---- जाँच 1: YouTube सर्च -> होम -> "जो काम बोला था दिखाओ" = वही सर्च दोबारा ----
    @Test fun test1_youtubeSearch_home_showAgain() {
        var l = emptyList<DoneRules.Task>()
        l = add(l, "YouTube खोलो और पवन सिंह का गाना सर्च करो", a("type" to "youtube_search", "query" to "पवन सिंह का गाना"), "com.google.android.youtube")
        l = add(l, "होम स्क्रीन पर आओ", a("type" to "home"))            // होम = सूची में नहीं
        assertEquals(1, l.size)
        val ref = DoneRules.ref("जो काम बोला था दिखाओ", l)
        assertEquals(Ref.Latest, ref)
        val t = DoneRules.pick(l, ref!!)!!
        val act = DoneRules.replayAction(t)!!
        assertEquals("youtube_search", act.optString("type"))
        assertEquals("पवन सिंह का गाना", act.optString("query"))
        // सूची खाली न हो तो "कुछ नहीं खुला" कभी नहीं
        assertTrue(DoneRules.contextBlock(l).contains("Never say 'no page / nothing is open'"))
        assertTrue(DoneRules.listReply(emptyList()).startsWith("TASK_HISTORY_EMPTY"))
        assertFalse(DoneRules.listReply(l).startsWith("TASK_HISTORY_EMPTY"))
    }

    // ---- जाँच 2: 5 काम -> "मैंने क्या-क्या बोला?" -> पूरी सूची -> "तीसरा वाला दिखाओ" ----
    @Test fun test2_fiveTasks_list_third() {
        var l = emptyList<DoneRules.Task>()
        l = add(l, "पवन सिंह का गाना YouTube पर सर्च करो", a("type" to "youtube_search", "query" to "पवन सिंह का गाना"))
        l = add(l, "रितेश को कॉल करो", a("type" to "call_contact", "name" to "रितेश"))
        l = add(l, "Flipkart पर शर्ट सर्च करो", a("type" to "shop_search", "app" to "flipkart", "query" to "शर्ट"))
        l = DoneRules.push(l, DoneRules.Task(DoneRules.nextSeq(l), "राहुल को WhatsApp पर मैसेज भेजो कल मिलते हैं", "com.whatsapp", "WhatsApp", Kind.MESSAGE, contact = "राहुल", text = "कल मिलते हैं", at = 5))
        l = add(l, "Chrome खोलो", a("type" to "open_app", "name" to "chrome"))
        assertEquals(5, l.size)
        assertTrue(DoneRules.isListAsk("मैंने क्या-क्या बोला?"))
        assertTrue(DoneRules.isListAsk("मैंने क्या क्या काम बोले"))
        val sp = DoneRules.spoken(l)
        assertTrue(sp, sp.startsWith("आपने ये बोला था: 1) पवन सिंह का गाना YouTube पर सर्च, 2) रितेश को कॉल, 3) शर्ट flipkart पर सर्च, 4) WhatsApp पर राहुल को मैसेज"))
        assertTrue(sp.contains("5) chrome खोला"))
        // सूची बोली -> "तीसरा वाला दिखाओ" = तीसरा काम (Flipkart शर्ट), वही सर्च
        val r = DoneRules.ref("तीसरा वाला दिखाओ", l, afterList = true)
        assertEquals(Ref.Num(3), r)
        val t = DoneRules.pick(l, r!!)!!
        assertEquals("shop_search", DoneRules.replayAction(t)!!.optString("type"))
        assertEquals(Ref.Num(3), DoneRules.refOf("3"))
        // कॉल दोबारा कभी नहीं - सिर्फ़ कॉल लिस्ट; मैसेज = चैट खुलेगी (action नहीं)
        assertEquals("call_log", DoneRules.replayAction(DoneRules.pick(l, Ref.Num(2))!!)!!.optString("type"))
        assertNull(DoneRules.replayAction(DoneRules.pick(l, Ref.Num(4))!!))
        // "वो YouTube वाला दिखाओ" = YouTube वाला काम
        assertEquals(Ref.App("youtube"), DoneRules.ref("वो YouTube वाला दिखाओ", l))
        assertEquals(Kind.SEARCH, DoneRules.pick(l, Ref.App("youtube"))!!.kind)
        assertEquals("youtube_search", DoneRules.replayAction(DoneRules.pick(l, Ref.App("youtube"))!!)!!.optString("type"))
        // "पहला वाला दिखाओ" (सूची बोली थी) = पहला
        assertEquals(Ref.Num(1), DoneRules.ref("पहला वाला दिखाओ", l, afterList = true))
        // "क्या भेजा था दिखाओ" = आख़िरी मैसेज वाली चैट
        assertEquals(Ref.LastMessage, DoneRules.ref("क्या भेजा था दिखाओ", l))
        assertEquals("राहुल", DoneRules.pick(l, Ref.LastMessage)!!.contact)
    }

    @Test fun ref_notStolenFromNormalWork() {
        val l = add(emptyList(), "YouTube पर गाना सर्च करो", a("type" to "youtube_search", "query" to "गाना"))
        assertNull(DoneRules.ref("WhatsApp की चैट दिखाओ", l))
        assertNull(DoneRules.ref("पहला वीडियो दिखाओ", l))          // YouTube का पहला नतीजा, सूची नहीं
        assertNull(DoneRules.ref("YouTube खोलो", l))
        assertNull(DoneRules.ref("दोबारा कॉल करो", l))             // नया कॉल, पुराना दिखाना नहीं
        assertNull(DoneRules.ref("मत दिखाओ", l))
        assertEquals(Ref.Latest, DoneRules.ref("फिर से खोलो", l))
        assertEquals(Ref.Latest, DoneRules.ref("वो वाला दिखाओ", l))
    }

    @Test fun keepsLast20_andSurvivesRestart() {
        var l = emptyList<DoneRules.Task>()
        repeat(25) { l = add(l, "ऐप $it खोलो", a("type" to "open_app", "name" to "app$it")) }
        assertEquals(DoneRules.KEEP, l.size)
        assertEquals(25, l.last().seq)
        val back = DoneRules.decode(DoneRules.encode(l))
        assertEquals(l, back)
        assertEquals(10, DoneRules.listing(back).size)
        assertTrue(DoneRules.decode("कचरा").isEmpty())
    }

    @Test fun agentWords_kindAndNavSkipped() {
        assertNull(DoneRules.fromWords(1, "होम पर जाओ", "", "", 0, appOpen = false))
        val t = DoneRules.fromWords(1, "YouTube खोलो और पवन सिंह का गाना सर्च करो", "com.google.android.youtube", "YouTube", 0, appOpen = true)!!
        assertEquals(Kind.SEARCH, t.kind)
        assertEquals("पवन सिंह का गाना", t.query)
        assertEquals("youtube_search", DoneRules.replayAction(t)!!.optString("type"))
        assertEquals(Kind.CALL, DoneRules.fromWords(2, "मम्मी को कॉल लगाओ", "", "", 0, appOpen = false)!!.kind)
    }

    // ---- जाँच 3: वॉइस मैसेज - "मैं DK हूँ, <असली नाम> का असिस्टेंट। उन्होंने कहा है कि ..." ----
    @Test fun test3_voiceNoteScript() {
        assertEquals("मैं DK हूँ, रोहित का असिस्टेंट। उन्होंने कहा है कि मैं शाम को आऊँगा।", WaVoiceRules.script("रोहित", "मैं शाम को आऊँगा"))
        assertEquals("मैं DK हूँ, रोहित का असिस्टेंट। उन्होंने कहा है कि कल छुट्टी है।", WaVoiceRules.script("रोहित", "उनको बोलो कि कल छुट्टी है।"))
        assertEquals("असली नाम", WaVoiceRules.ownerName(" असली नाम ", "उपनाम"))
        assertEquals("उपनाम", WaVoiceRules.ownerName("", "उपनाम"))
        assertEquals("", WaVoiceRules.ownerName("", " "))
        assertTrue(WaVoiceRules.sentNote("राहुल").contains("'मैसेज भेज दिया।'"))
        assertTrue("send_voice_note" in WaVoiceRules.ACTIONS)
        // नाम कोड में पक्का नहीं - Settings / प्रोफ़ाइल से
        val v = src("WaVoiceNote.kt")
        assertTrue(v.contains("Prefs.realName(c), Prefs.userName(c)"))
        assertTrue(v.contains("WaVoiceRules.NAME_MISSING"))
        assertTrue(v.contains("GeminiTts.synthesizeAny(") && v.contains("synthesizeToFile("))
        assertTrue(v.contains("\"send_file\"") && v.contains("FILE_PREFIX + f.absolutePath"))
        assertTrue(src("agent/android/FileFinder.kt").contains("WaVoiceNote.FILE_PREFIX"))
        assertTrue(src("GeminiLiveSetup.kt").contains(".put(\"send_voice_note\")"))
        assertTrue(src("GeminiLiveTools.kt").contains("in com.dk.assistant.agent.social.WaVoiceRules.ACTIONS -> WaVoiceNote.send(svc, args)"))
    }

    // ---- जाँच 4: "WhatsApp की चैट दिखाओ" / "क्या भेजा था दिखाओ" = बिना सवाल ----
    @Test fun test4_chatShownWithoutAsking() {
        assertTrue(PrivacyGate.explicitOk(PrivacyGate.Kind.CHAT, "WhatsApp की चैट दिखाओ"))
        assertTrue(PrivacyGate.explicitOk(PrivacyGate.Kind.CHAT, "क्या भेजा था दिखाओ"))
        assertTrue(PrivacyGate.explicitOk(PrivacyGate.Kind.CHAT, "राहुल वाला खोलो"))
        assertFalse(PrivacyGate.explicitOk(PrivacyGate.Kind.CHAT, "चैट मत दिखाओ"))
        assertFalse(PrivacyGate.explicitOk(PrivacyGate.Kind.GALLERY, "गैलरी दिखाओ"))   // गैलरी पहले जैसी (एक बार पूछो)
        assertTrue(PrivacyGate.RULE.contains("कभी मत पूछो 'देखूँ या नहीं?'"))
        assertTrue(src("GeminiLiveTools.kt").contains("WaLook.screenChats(svc).takeUnless { it.startsWith(\"FAILED\") } ?: r else r"))
    }

    // ---- याददाश्त: हर connect पर निर्देश में, एजेंट के note में, tool नतीजे के साथ ----
    @Test fun wiring_contextAndRecording() {
        assertTrue(src("GeminiLiveSetup.kt").contains("historyRule() + DoneTasks.contextFor(svc) +"))
        val q = src("GeminiLiveQueue.kt")
        assertTrue(q.contains("DoneTasks.fast(svc, req, q.action, r)"))
        assertTrue(q.contains("DoneTasks.fast(svc, req, pre.action, r)"))
        assertTrue(q.contains("DoneTasks.agent(svc, req)"))
        assertTrue(q.contains("note = (note + DoneTasks.contextFor(svc)).trim()"))
        val t = src("GeminiLiveTools.kt")
        assertTrue(t.contains("?: DoneTasks.liveIntercept(svc, name, args,"))
        assertTrue(t.contains("DoneTasks.afterTool(svc, name, args, result0,"))
        assertTrue(src("ShowPage.kt").contains("DoneTasks.replayLatest(svc) ?: DoneTasks.openApp(svc)"))
        assertNotNull(DoneRules.contextBlock(add(emptyList(), "Chrome खोलो", a("type" to "open_app", "name" to "chrome"))).takeIf { it.contains("1) chrome खोला") })
    }
}
