package com.dk.assistant

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 15 दिसंबर 2026: एक साथ 4-5 काम - योजनाकार, जाँचकर्ता, 3 कोशिश (हर बार अलग तरीका), सूची कभी बीच में नहीं रुकती, ⏳ / ✅ / ❌ */
class TaskChainDec15Test {
    private fun src(name: String) = listOf(File("src/main/java/com/dk/assistant/$name"), File("app/src/main/java/com/dk/assistant/$name")).first { it.exists() }.readText()

    private val four = "सुबह 6 बजे का अलार्म लगाओ, फिर राहुल को व्हाट्सऐप पर मैसेज भेजो कि मैं लेट आऊँगा, फिर नासिक का रास्ता दिखाओ, फिर अरिजीत का गाना चलाओ"

    @Test fun plannerGivesNumberTypeInfoAndSuccess() {
        val items = TaskQueue.plan(TaskQueue.split(four))
        val p = TaskChain.plan(items)
        assertEquals(4, p.size)
        assertEquals(listOf(1, 2, 3, 4), p.map { it.n })
        assertEquals("alarm", p[0].type)
        assertEquals("6:00", p[0].info["time"])
        assertEquals("अलार्म घड़ी की सूची में दिखे", p[0].success)
        val wa = p.first { it.type == "whatsapp" }
        assertTrue(wa.info["name"].orEmpty().contains("राहुल"))
        assertEquals("चैट में मैसेज भेजा गया दिखे", wa.success)
        assertEquals("Maps में रास्ता खुला हो", p.first { it.type == "maps" }.success)
        assertEquals("गाना बज रहा हो", p.last().success)
        assertEquals("youtube", p.last().type)   // गाना आख़िर में
        assertTrue(TaskChain.looksMulti(four))
        assertFalse(TaskChain.looksMulti("टॉर्च जलाओ"))
    }

    @Test fun alarmTimes() {
        assertEquals(6 to 0, TaskChain.alarmTime("सुबह 6 बजे का अलार्म"))
        assertEquals(19 to 30, TaskChain.alarmTime("शाम 7:30 बजे अलार्म लगाओ"))
        assertNull(TaskChain.alarmTime("अलार्म लगाओ"))
    }

    @Test fun aiPlanParsedAndNeverFewerThanPhone() {
        val ai = TaskChain.parseAi("```json\n[{\"n\":1,\"type\":\"alarm\",\"text\":\"6 बजे का अलार्म लगाओ\"},{\"n\":2,\"type\":\"maps\",\"text\":\"नासिक का रास्ता दिखाओ\"},{\"n\":3,\"type\":\"youtube\",\"text\":\"अरिजीत का गाना चलाओ\"}]\n```")
        assertEquals(3, ai!!.size)
        val local = TaskQueue.split("6 बजे का अलार्म लगाओ नासिक का रास्ता दिखाओ अरिजीत का गाना चलाओ")
        val out = TaskChain.choose(local, ai)
        assertEquals(listOf("alarm", "maps", "youtube"), out.map { it.domain })
        // AI ने कम काम दिए / गड़बड़ = फ़ोन वाला बँटवारा
        val four = TaskQueue.split(this.four)
        assertEquals(four, TaskChain.choose(four, listOf("अलार्म", "गाना")))
        assertNull(TaskChain.parseAi("माफ़ कीजिए"))
        assertEquals(four, TaskChain.choose(four, null))
    }

    @Test fun verifierUsesRealPhoneState() {
        val alarm = TaskQueue.Item("सुबह 6 बजे का अलार्म लगाओ", "alarm")
        assertEquals(TaskChain.Verdict.OK, TaskChain.judge(alarm, TaskChain.Facts(alarmAfter = 5, alarmHM = 6 to 0)).verdict)
        assertEquals(TaskChain.Verdict.FAIL, TaskChain.judge(alarm, TaskChain.Facts()).verdict)
        val song = TaskQueue.Item("अरिजीत का गाना चलाओ", "youtube")
        assertEquals(TaskChain.Verdict.OK, TaskChain.judge(song, TaskChain.Facts(music = true)).verdict)
        assertEquals(TaskChain.Verdict.FAIL, TaskChain.judge(song, TaskChain.Facts(music = false)).verdict)
        val nav = TaskQueue.Item("नासिक का रास्ता दिखाओ", "maps")
        assertEquals(TaskChain.Verdict.OK, TaskChain.judge(nav, TaskChain.Facts(pkg = "com.google.android.apps.maps", screen = "45 मिनट (32 km) शुरू करें")).verdict)
        assertEquals(TaskChain.Verdict.FAIL, TaskChain.judge(nav, TaskChain.Facts(pkg = "com.android.chrome")).verdict)
        assertEquals("लॉक स्क्रीन = झूठा 'नहीं' नहीं", TaskChain.Verdict.UNKNOWN, TaskChain.judge(nav, TaskChain.Facts(pkg = "com.android.systemui")).verdict)
        val wa = TaskQueue.Item("राहुल को मैसेज भेजो कि मैं लेट आऊँगा", "whatsapp", TaskQueue.Kind.WHATSAPP_SEND, "राहुल", "मैं लेट आऊँगा")
        assertEquals(TaskChain.Verdict.OK, TaskChain.judge(wa, TaskChain.Facts(pkg = "com.whatsapp", screen = "राहुल\nमैं लेट आऊँगा 10:02 ✓✓")).verdict)
        // जाँच में नहीं दिखा = FAILED (झूठा "हो गया" नहीं); दिखा = DONE सबूत के साथ
        assertTrue(TaskChain.apply("DONE: alarm set.", true, TaskChain.Check(TaskChain.Verdict.FAIL, "घड़ी में कोई अलार्म नहीं दिखा")).startsWith("FAILED"))
        assertFalse(TaskQueue.outcome(TaskChain.apply("DONE: x", true, TaskChain.Check(TaskChain.Verdict.FAIL, "नहीं दिखा"))).ok)
        assertTrue(TaskQueue.outcome(TaskChain.apply("FINISHED the steps", false, TaskChain.Check(TaskChain.Verdict.OK, "फ़ोन में गाना बज रहा है"))).ok)
        assertEquals("पता न चले = पुराना नतीजा", "DONE: x", TaskChain.apply("DONE: x", true, TaskChain.Check(TaskChain.Verdict.UNKNOWN)))
    }

    @Test fun retryRules() {
        val nav = TaskQueue.Item("नासिक का रास्ता दिखाओ", "maps")
        assertTrue(TaskChain.retryable(nav, "जाँच में नहीं दिखा", "FAILED: x", 1))
        assertTrue(TaskChain.retryable(nav, "", "FAILED: x", 2))
        assertFalse("3 से ज़्यादा नहीं", TaskChain.retryable(nav, "", "FAILED: x", 3))
        assertFalse(TaskChain.retryable(nav, "आपने मना किया", "FAILED", 1))
        assertFalse(TaskChain.retryable(nav, "ऐप फ़ोन में नहीं मिला", "FAILED", 1))
        val wa = TaskQueue.Item("राहुल को मैसेज भेजो कि हाय", "whatsapp", TaskQueue.Kind.WHATSAPP_SEND, "राहुल", "हाय")
        assertFalse("मैसेज शायद जा चुका = दोबारा नहीं भेजना", TaskChain.retryable(wa, "समय पर पूरा नहीं हुआ", "FAILED: timeout", 1))
        assertEquals(TaskChain.Method.DIRECT, TaskChain.method(1))
        assertEquals(TaskChain.Method.TAP, TaskChain.method(2))
        assertEquals(TaskChain.Method.SEARCH, TaskChain.method(3))
        assertTrue(TaskChain.retryNote(nav, 2, "x").contains("TAPPING ON THE SCREEN"))
        assertTrue(TaskChain.retryNote(nav, 3, "x").contains("SEARCHING"))
        assertTrue(TaskChain.retryNote(nav, 2, "x").contains("ALREADY done"))
    }

    @Test fun queueRetriesThreeTimesThenMovesOn() = runBlocking {
        val tries = mutableListOf<String>()
        val q = TaskRunQueue(
            runOne = { tries += "1:${it.domain}"; if (it.domain == "maps") "FAILED: not opened" else "DONE: ok" },
            prepare = { _, _, _ -> }, ask = { null },
            retry = { item, n, _ -> tries += "$n:${item.domain}"; if (item.domain == "maps") "FAILED: not opened" else "DONE: ok" }
        )
        q.add(listOf(TaskQueue.Item("6 बजे का अलार्म लगाओ", "alarm"), TaskQueue.Item("नासिक का रास्ता दिखाओ", "maps"), TaskQueue.Item("गाना चलाओ", "youtube")))
        q.runAll()
        assertEquals(listOf("1:alarm", "1:maps", "2:maps", "3:maps", "1:youtube"), tries)
        assertEquals(listOf(true, false, true), q.results.map { it.ok })   // नासिक असफल, फिर भी गाना चला - सूची नहीं रुकी
        // दूसरी कोशिश में हो गया = सफल
        var n = 0
        val q2 = TaskRunQueue(runOne = { "FAILED: x" }, prepare = { _, _, _ -> }, ask = { null }, retry = { _, _, _ -> n++; "DONE: ok" })
        q2.add(listOf(TaskQueue.Item("नासिक का रास्ता दिखाओ", "maps")))
        q2.runAll()
        assertEquals(1, n); assertTrue(q2.results.single().ok)
        // पुराना तरीका (retry नहीं दिया) = एक ही कोशिश
        val q3 = TaskRunQueue(runOne = { "FAILED: x" }, prepare = { _, _, _ -> }, ask = { null })
        q3.add(listOf(TaskQueue.Item("नासिक का रास्ता दिखाओ", "maps")))
        q3.runAll()
        assertFalse(q3.results.single().ok)
    }

    @Test fun marksAndFinalQuestion() {
        val l = TaskChain.listLines(listOf("अलार्म", "मैसेज", "रास्ता", "गाना"), listOf(true, false), stopped = false, attempt = 2)
        assertEquals("✅ 1. अलार्म", l[0])
        assertEquals("❌ 2. मैसेज", l[1])
        assertEquals("⏳ 3. रास्ता  (कोशिश 2/3)", l[2])
        assertEquals("○ 4. गाना", l[3])
        assertEquals("⏳", TaskPadCore.emoji(TaskPadCore.State.RUNNING))
        assertEquals("✅", TaskPadCore.emoji(TaskPadCore.State.DONE))
        assertEquals("❌", TaskPadCore.emoji(TaskPadCore.State.FAILED))
        val rows = TaskPadCore.queueRows("q", listOf("अलार्म", "रास्ता"), listOf(true, false), "", false, listOf("", "Maps सामने नहीं खुला"))
        assertEquals("Maps सामने नहीं खुला", rows[1].status)
        val ok = TaskQueue.Result(TaskQueue.Item("अलार्म", "alarm"), true)
        val bad = TaskQueue.Result(TaskQueue.Item("रास्ता", "maps"), false, "Maps सामने नहीं खुला")
        assertNull(TaskChain.askAgain(listOf(ok)))
        assertNotNull(TaskChain.askAgain(listOf(ok, bad)))
        assertTrue(TaskChain.againNote("x", "दोबारा करूँ?").contains(TaskChain.AGAIN_YES))
        assertTrue(TaskChain.isYes("हाँ कर दो"))
        assertFalse(TaskChain.isYes("नहीं"))
    }

    @Test fun stateSaveResumesAfterCrash() {
        val now = 1_000_000_000L
        val s = QueueSave.encode(listOf(TaskQueue.Item("नासिक का रास्ता दिखाओ", "maps")), now,
            listOf(TaskQueue.Result(TaskQueue.Item("अलार्म", "alarm"), true)), tries = 0)
        assertEquals(listOf("नासिक का रास्ता दिखाओ"), QueueSave.decode(s, now))
        assertEquals(listOf("नासिक का रास्ता दिखाओ") to 1, QueueSave.autoLeft(s, now + 60_000))
        assertNull("10 मिनट से पुरानी = अपने-आप नहीं (पहले जैसा पूछना)", QueueSave.autoLeft(s, now + QueueSave.AUTO_MS + 1))
        assertNull("बार-बार क्रैश = रुक जाए", QueueSave.autoLeft(QueueSave.encode(listOf(TaskQueue.Item("x", "other")), now, tries = QueueSave.AUTO_TRIES), now))
    }

    @Test fun wiring() {
        val g = src("GeminiLiveQueue.kt")
        assertTrue(g.contains("retry = { item, n, why -> chainOne(item, n, why) }"))
        assertTrue(g.contains("TaskVerify.check(svc, item, snap)"))
        assertTrue(g.contains("planItems(src, queueExpand(src))"))
        assertTrue(g.contains("WorkKeep.begin(svc)"))
        assertTrue(src("DKAccessibilityService.kt").contains("QueueSave.autoResume("))
        assertTrue(src("dkai/DkaiScreen.kt").contains("chainBox(chain)"))
        assertTrue(src("TaskPad.kt").contains("TaskPadCore.badgeLine("))
    }
}
