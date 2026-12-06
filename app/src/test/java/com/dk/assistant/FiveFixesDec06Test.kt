package com.dk.assistant

import com.dk.assistant.agent.master.DoneRules
import com.dk.assistant.agent.master.DoneRules.Kind
import com.dk.assistant.agent.master.DoneRules.Ref
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 6 दिसंबर 2026 (मालिक के 5 सुधार): टूटा सर्च-शब्द, अटका जवाब, "पिछला काम", 1011 वाला मॉडल, ऐप-खोज पर web_search.
 */
class FiveFixesDec06Test {
    private val wake = listOf("डीके", "दीके", "डी के", "dk", "d k")
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    // ---- (क) सर्च शब्द सिर्फ़ "पवन सिंह" ----
    @Test fun k_youtubeSearch_onlyRealWords() {
        val a = LocalRouter.route("YouTube पर पवन सिंह सर्च करो", wake)!!.action
        assertEquals("youtube_search", a.optString("type"))
        assertEquals("पवन सिंह", a.optString("query"))
        assertEquals("पवन सिंह", SearchWords.clean("मैंने बोला वहाँ जाकर पवन सिंह सर्च करो"))
        assertEquals("पवन सिंह", SearchWords.clean("और जाकर पवन सिंह क"))
        assertEquals("पवन सिंह और खेसारी", SearchWords.clean("पवन सिंह और खेसारी"))   // बीच का "और" नाम का हिस्सा
    }

    @Test fun k_gluedOpen_isFixed() {
        assertTrue(HearFix.fix("यूट्यूबॉलो और वहाँ जाकर पवन सिंह सर्च करो").startsWith("यूट्यूब खोलो"))
        val s = LocalRouter.split("यूट्यूबॉलो और वहाँ जाकर पवन सिंह सर्च करो", wake)
        val q = s.local
        assertNotNull(q)
        run {
            val all = listOf(q!!.action) + (0 until (q.action.optJSONArray("steps")?.length() ?: 0)).map { q.action.getJSONArray("steps").getJSONObject(it) }
            val found = all.filter { it.optString("type") in SearchWords.SEARCH_TYPES }
            assertTrue(q.action.toString(), found.isNotEmpty())
            found.forEach { assertEquals("पवन सिंह", it.optString("query")) }
        }
    }

    @Test fun k_brokenText_goesToGemini() {
        assertTrue(SearchWords.bad("ॉलो पवन"))
        assertTrue(SearchWords.bad("क"))
        assertTrue(SearchWords.bad(""))
        assertFalse(SearchWords.bad("पवन सिंह"))
        assertFalse(SearchWords.fixAction(JSONObject().put("type", "youtube_search").put("query", "मैंने बोला ॉलो और जाकर")))
        // टूटा वाक्य = सीधा YouTube सर्च नहीं (null = Gemini समझेगा)
        val r = LocalRouter.route("मैंने बोला ॉलो और जाकर पवन सिंह क", wake)
        assertTrue(r == null || r.action.optString("type") !in SearchWords.SEARCH_TYPES || r.action.optString("query") == "पवन सिंह")
        // "बोलना खत्म" पर पक्का text आने तक रुकना
        assertTrue(SearchWords.settled("पवन सिंह सर्च करो", "पवन सिंह सर्च करो"))
        assertFalse(SearchWords.settled("पवन सिंह क", ""))
        val t = src("GeminiLiveTurnEnd.kt")
        assertTrue(t.contains("SearchWords.settled(cur(), capFinal)") && t.contains("SearchWords.FINAL_WAIT_MS"))
        assertTrue(src("LocalRouter.kt").contains("if (SearchWords.guard(sp.local)) sp else Split(null, raw)"))
    }

    // ---- 2) जवाब अटका ----
    @Test fun stall_retry_saysLine() {
        assertEquals("एक सेकंड, फिर देखता हूँ।", StallRetry.line(false))
        assertTrue(StallRetry.ok(100_000L, 0L))
        assertFalse(StallRetry.ok(100_000L, 100_000L - 1_000L))
        val t = src("GeminiLiveTurnEnd.kt")
        assertTrue(t.contains("lastChance(\"Gemini ने सुना पर जवाब शुरू नहीं किया\", sorryOk = false)"))
        assertTrue(t.contains("if (!stallRetry())") && t.contains("sayStallLine()"))
    }

    // ---- (ख) 3 काम -> "पिछला काम करो" = ठीक पहले वाला ----
    private fun task(l: List<DoneRules.Task>, said: String, type: String, q: String, pkg: String, ok: Boolean = true) =
        DoneRules.push(l, DoneRules.fromAction(DoneRules.nextSeq(l), said, JSONObject().put("type", type).put("query", q).put("name", q).put("app", q), pkg, 1000L + l.size, ok)!!)

    private fun three(): List<DoneRules.Task> {
        var l = emptyList<DoneRules.Task>()
        l = task(l, "YouTube पर पवन सिंह सर्च करो", "youtube_search", "पवन सिंह", "com.google.android.youtube")
        l = task(l, "Flipkart पर शर्ट सर्च करो", "shop_search", "शर्ट", "com.flipkart.android")
        l = task(l, "WhatsApp खोलो", "open_app", "WhatsApp", "com.whatsapp")
        return l
    }

    @Test fun kh_previousTask_notCurrentCommand() {
        val l = three()
        assertEquals(Ref.Latest, DoneRules.ref("पिछला काम करो", l))
        assertTrue(DoneRules.isRedoAsk("पिछला काम करो"))
        assertTrue(DoneRules.isRedoAsk("वही फिर से"))
        assertTrue(DoneRules.isRedoAsk("दोबारा करो"))
        // अभी बोली बात (या आइलैंड का कमांड) नहीं - सूची का ठीक पहले वाला सफल काम
        assertEquals("WhatsApp खोलो", DoneRules.previous(l, "पिछला काम करो")!!.said)
        // अभी वाला कमांड ही सूची में आख़िरी लिखा हो तब भी वह नहीं चुना जाता
        assertEquals("Flipkart पर शर्ट सर्च करो", DoneRules.previous(l, "WhatsApp खोलो")!!.said)
        // असफल काम नहीं
        val withFail = task(l, "Instagram खोलो", "open_app", "Instagram", "", ok = false)
        assertEquals("WhatsApp खोलो", DoneRules.previous(withFail, "पिछला काम करो")!!.said)
        assertEquals("WhatsApp खोलो", DoneRules.pick(withFail, Ref.Latest)!!.said)
        // "पिछला काम करो" खुद सूची में नहीं जाता
        assertNull(DoneRules.fromWords(9, "पिछला काम करो", "com.whatsapp", "WhatsApp", 0, appOpen = true))
        // साफ़ "करो" = सीधा; "पिछले काम दे दो" (कई काम) = पहले छोटा सवाल
        assertFalse(DoneRules.ambiguous("पिछला काम करो", l))
        assertTrue(DoneRules.ambiguous("पिछले काम दे दो", l))
        val first = listOf(l.first())
        assertEquals("पिछला काम YouTube पर पवन सिंह सर्च करना था, वही खोलूँ?", DoneRules.askLine(first.last()))
        assertTrue(DoneRules.askNote(l, l.first()).contains("which=1"))
        assertTrue(src("DoneTasks.kt").contains("DoneRules.previous(l, heard.trim())"))
        // आइलैंड (DKState.lastUser) सिर्फ़ तब जब इस turn की बात खाली हो
        assertTrue(src("GeminiLiveTools.kt").contains("turnUser.trim().ifBlank { lastUserLine.trim() }.ifBlank { DKState.lastUser"))
    }

    // ---- (ग) "मैंने क्या-क्या बोला?" = पूरी सूची क्रम से ----
    @Test fun g_fullListInOrder() {
        var l = three()
        assertTrue(DoneRules.isListAsk("मैंने क्या-क्या बोला?"))
        assertTrue(DoneRules.spoken(l).startsWith("आपने ये बोला था: 1) पवन सिंह YouTube पर सर्च, 2) "))
        assertTrue(DoneRules.spoken(l).contains("3) WhatsApp खोला"))
        for (i in 1..17) l = task(l, "काम $i", "open_app", "App$i", "p$i")
        val sp = DoneRules.spoken(l)
        assertTrue(sp.contains("${DoneRules.KEEP}) App17 खोला"))     // सारे 20, सिर्फ़ 10 नहीं
        // नए सत्र का सार: आख़िरी 10, असली नंबर, "पिछला" = आख़िरी सफल
        val ctx = DoneRules.contextBlock(l)
        assertTrue(ctx.contains("${DoneRules.KEEP}) App17 खोला"))
        assertTrue(ctx.contains("never the text shown in the island"))
        assertTrue(ctx.contains("Never say 'no page / nothing is open'"))
        assertTrue(DoneRules.listReply(emptyList()).startsWith("TASK_HISTORY_EMPTY"))
        // सफल/असफल सेव होकर लौटता है
        val f = task(l, "x", "open_app", "X", "", ok = false)
        assertFalse(DoneRules.decode(DoneRules.encode(f)).last().ok)
        assertTrue(src("DoneTasksDb.kt").contains("SQLiteOpenHelper"))
        assertTrue(DoneTasksDb.KEEP_ROWS >= 20)
        assertTrue(src("DoneTasks.kt").contains("DoneTasksDb.add(c, t)"))
    }

    // ---- (घ) 1011 वाला मॉडल अगली बार पीछे ----
    @Test fun gh_model1011_demoted() {
        val b = LiveStay.Broken1011()
        b.mark("gemini-2.5-flash-native-audio-latest", now = 1_000L, ms = LiveStay.RECENT_1011_MS)
        assertTrue(b.isBroken("gemini-2.5-flash-native-audio-latest", 1_000L + 29 * 60_000L))
        assertFalse(b.isBroken("gemini-2.5-flash-native-audio-latest", 1_000L + 31 * 60_000L))
        // पिछली जीत / सबसे तेज़ होने पर भी टूटा मॉडल पीछे
        val q = listOf("gemini-2.5-flash-native-audio-latest", "gemini-3.1-flash-live-preview", "gemini-live-2.5-flash")
        val o = LiveStay.trustOrder(q, { it }, "") { b.isBroken(it, 2_000L) }
        assertEquals("gemini-3.1-flash-live-preview", o.first())
        assertEquals("gemini-2.5-flash-native-audio-latest", o.last())
        // मालिक का पसंद का मॉडल सबसे पहले
        assertEquals("gemini-live-2.5-flash", LiveStay.trustOrder(q, { it }, "gemini-live-2.5-flash") { b.isBroken(it, 2_000L) }.first())
        // छोटी रोक लंबी रोक को नहीं घटाती
        b.mark("m", now = 0L); b.mark("m", now = 0L, ms = LiveStay.RECENT_1011_MS)
        assertTrue(b.isBroken("m", LiveStay.BROKEN_1011_MS - 1))
        val r = src("GeminiLiveRace.kt")
        assertTrue(r.contains("queue = LiveStay.trustOrder(queue, { it.model }, if (resumeId == null) LiveModelPick.get(svc) else \"\")"))
        assertTrue(src("GeminiLive.kt").contains("markBroken1011(model, LiveStay.RECENT_1011_MS)"))
    }

    // ---- 5) ऐप में खोज = phone_task, web_search नहीं ----
    @Test fun appSearch_notWebSearch() {
        val rule = "किसी ऐप में कुछ खोलना या खोजना हो तो फ़ोन कंट्रोल/ऐप टूल इस्तेमाल करो, web_search नहीं।"
        assertTrue(src("LiveDiet.kt").contains(rule))
        assertTrue(src("LivePromptLite.kt").contains(rule))
        assertTrue(src("GeminiLiveSetup.kt").contains("NOT for opening / searching inside an app"))
        assertNotNull(Kind.SEARCH)
    }
}
