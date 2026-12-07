package com.dk.assistant

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 7 दिसंबर 2026 (मालिक: "कोडिंग एजेंट - काम की याददाश्त फ़ोन में"):
 * ऐप बंद करके खोलो → "आगे करो" = वही काम, वही चरण; दो अधूरे = सूची; merge = रिकॉर्ड हटे; 30 दिन पुराना = हटे, उससे पहले सूचना.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CoderTaskMemoryDec07Test {
    private val c: Context get() = ApplicationProvider.getApplicationContext()
    private val R = CoderTaskRules
    private var now = 1_800_000_000_000L

    private fun u() = SevenPlus.Understanding(Seven.Kind.BUG, "बटन ठीक", "Settings का बटन दबाने पर crash", "spec",
        listOf("crash नहीं"), listOf("Voice पेज"), emptyList(), listOf("SettingsActivity.kt"), "", listOf("एक लाइन"), listOf("1. पढ़ो"), "")

    @Before fun setUp() {
        CoderTasks.clock = { now }
        CoderTaskDb.closeForTest()   // हर test का Robolectric ऐप अलग फ़ोल्डर - पिछले test का खुला DB नहीं
        CoderTaskDb.all(c).forEach { CoderTaskDb.delete(c, it.id) }
        CoderTasks.clearActive(c)
    }

    @After fun tearDown() { CoderTasks.clock = { System.currentTimeMillis() } }

    @Test fun continuePhrases_includingFirSeKaro() {
        listOf("आगे करो", "जारी रखो", "फिर से करो", "🎤 continue", "वहीं से शुरू करो", "आगे बढ़ो।", "रुका हुआ काम पूरा करो", "जो काम रुका था उसे आगे बढ़ाओ")
            .forEach { assertTrue(it, R.isContinue(it)) }
        assertFalse(R.isContinue("Settings में नया बटन जोड़ो"))
        assertFalse(R.isContinue("आगे बढ़ो और फिर पूरा नया पेज बनाओ जिसमें बहुत कुछ हो"))
        // पुराना रास्ता भी वही नियम
        assertTrue(CoderHistory.Logic.isContinue("फिर से करो"))
        assertTrue(R.isNewTask("नया काम: login पेज बनाओ"))
        assertEquals(true, R.linkAnswer("उसी में जोड़ो"))
        assertEquals(false, R.linkAnswer("नया काम"))
        assertNull(R.linkAnswer("पता नहीं"))
    }

    @Test fun restart_sameTaskSameStep_fromPhoneDb() {
        val ins = "Settings का बटन दबाने पर crash ठीक करो — पूरा शब्दशः निर्देश"
        val r = CoderTasks.create(c, ins)
        val team = TeamProgress(phase = TeamProgress.BRANCH, steps = listOf(Seven.Step("A.kt", "edit", "x", "", emptyList(), ""),
            Seven.Step("B.kt", "edit", "y", "", emptyList(), "")), stepsDone = 1).json()
        val k = CoderHistory.Checkpoint("t1", ins, u(), "run", branch = "feature/dk-fix-btn", staged = mapOf("A.kt" to "code"), team = team, rec = r.id)
        CoderTasks.onCheckpoint(c, k)
        // ऐप बंद (DB बंद) → फिर खुली
        CoderTaskDb.closeForTest()
        now += 60_000
        CoderTasks.fixAfterRestart(c)
        val back = CoderTaskDb.get(c, r.id)!!
        assertEquals(ins, back.instruction)
        assertEquals(CoderTaskRules.St.PAUSE, back.status)
        assertEquals(2, back.done)
        assertTrue(back.step, back.step.contains("प्लान के 2 में से 1"))
        assertEquals("feature/dk-fix-btn", back.branch)
        assertEquals(listOf("A.kt"), back.files)
        assertTrue(back.stopWhy, back.stopWhy.contains("ऐप बंद"))
        // चौकी भी बची: उसी चरण से
        val ck = CoderHistory.Logic.ck(back.ck)!!
        assertEquals(r.id, ck.rec)
        assertEquals("feature/dk-fix-btn", ck.branch)
        assertEquals(1, TeamProgress.parse(ck.team)!!.stepsDone)
        val n = R.decide(CoderTaskDb.all(c))
        assertTrue(n is CoderTaskRules.Next.One)
        val sum = R.summary(back)
        assertTrue(sum.contains("Settings का बटन") && sum.contains("2/6") && sum.contains("शुरू से नहीं"))
    }

    @Test fun twoUnfinished_listAndPick() {
        val a = CoderTasks.create(c, "पहला काम: login ठीक करो")
        now += 1000
        val b = CoderTasks.create(c, "दूसरा काम: dark mode जोड़ो")
        CoderTasks.stopped(c, "कोड बदलना", "AI की API सीमा खत्म हुई", "429 quota exceeded")
        val all = CoderTaskDb.all(c)
        val n = R.decide(all)
        assertTrue(n is CoderTaskRules.Next.Many)
        val list = (n as CoderTaskRules.Next.Many).list
        assertEquals(listOf(b.id, a.id), list.map { it.id })
        val text = R.listText(list)
        assertTrue(text.contains("1.") && text.contains("2.") && text.contains("login"))
        assertEquals(a.id, R.pick(list, "2")?.id)
        assertEquals(b.id, R.pick(list, "पहला वाला")?.id)
        val err = CoderTaskDb.get(c, b.id)!!
        assertEquals(CoderTaskRules.St.ERROR, err.status)
        assertTrue(err.error.contains("429"))
        assertTrue(err.stopWhy.contains("कोड बदलना") && err.stopWhy.contains("API सीमा"))
    }

    @Test fun noTaskText_onlyWhenNothingUnfinished() {
        assertTrue(R.decide(emptyList()) is CoderTaskRules.Next.None)
        CoderTasks.create(c, "कुछ करो")
        CoderTasks.finished(c)
        assertTrue(R.decide(CoderTaskDb.all(c)) is CoderTaskRules.Next.None)   // पूरा = अधूरा नहीं
        CoderTasks.create(c, "अधूरा काम")
        assertFalse(R.decide(CoderTaskDb.all(c)) is CoderTaskRules.Next.None)
    }

    @Test fun prMerged_deletesRecord_cancelDeletes() {
        val r = CoderTasks.create(c, "PR वाला काम")
        CoderTasks.prReady(c, 777, "https://github.com/x/y/pull/777")
        assertEquals(CoderTaskRules.St.PR_READY, CoderTaskDb.get(c, r.id)!!.status)
        assertTrue(R.decide(CoderTaskDb.all(c)) is CoderTaskRules.Next.One)   // मंज़ूरी का इंतज़ार = अधूरा
        CoderTasks.onMerged(c, "", 777)
        assertNull(CoderTaskDb.get(c, r.id))
        assertEquals("", CoderTasks.activeId(c))
        val r2 = CoderTasks.create(c, "रद्द होने वाला")
        CoderTasks.cancel(c)
        assertNull(CoderTaskDb.get(c, r2.id))
    }

    @Test fun thirtyDays_delete_andWarnBefore() {
        val old = CoderTasks.create(c, "बहुत पुराना काम")
        CoderTasks.stopped(c, "कोड बदलना", "रुका", "")
        now += 28 * R.DAY
        val s1 = R.sweep(CoderTaskDb.all(c), now)
        assertTrue(s1.delete.isEmpty())
        assertEquals(listOf(old.id), s1.warn.map { it.id })
        assertTrue(R.warnText(s1.warn[0], now).contains("2 दिन"))
        // एक बार बताया = दोबारा नहीं
        CoderTaskDb.put(c, CoderTaskDb.get(c, old.id)!!.copy(warned = now))
        assertTrue(R.sweep(CoderTaskDb.all(c), now).warn.isEmpty())
        now += 3 * R.DAY
        CoderTasks.sweep(c, force = true)
        assertNull(CoderTaskDb.get(c, old.id))
        // पूरा हुआ भी 30 दिन बाद
        val done = R.finished(R.create("d1", "x", now), now)
        assertEquals(listOf("d1"), R.sweep(listOf(done), now + 30 * R.DAY).delete)
    }

    @Test fun conversationKept_andSentToAi() {
        var r = R.create("z", "बटन ठीक करो", now)
        r = R.addLine(r, "d", "मैंने समझा: बटन", now)
        r = R.addLine(r, "u", "हाँ", now)
        r = R.addLine(r, "s", "क".repeat(5000), now)
        val back = R.rec(R.metaJson(r), R.chatJson(r.chat), r.ck)!!
        assertEquals(4, back.chat.size)
        assertTrue(back.chat[3].text.length <= R.MAX_STEP_LINE)
        val note = R.chatNote(back)
        assertTrue(note.contains("USER: बटन ठीक करो") && note.contains("AGENT: मैंने समझा") && note.contains("USER: हाँ"))
    }

    @Test fun liveStatus_neverSaysNothingWhenPhoneHasUnfinished() {
        TaskStatus.clear()
        TaskStatus.saved = { "" }
        assertTrue(TaskStatus.summary().contains("nothing is running"))
        val r = R.stopped(R.create("q", "login ठीक करो", now), "कोड बदलना", "ऐप बंद", "", "", now)
        TaskStatus.saved = { R.liveFacts(listOf(r)) }
        val s = TaskStatus.summary()
        assertTrue(s, s.contains("login ठीक करो") && s.contains("NOT finished") && s.contains("Do NOT say nothing is running"))
        TaskStatus.saved = { "" }
    }

    @Test fun pendingApproval_recordedAsPausedWaitingYes() {
        val r = CoderTasks.create(c, "नया फ़ीचर")
        CoderTasks.onCheckpoint(c, CoderHistory.Checkpoint("t", "नया फ़ीचर", u(), "pending", rec = r.id))
        val back = CoderTaskDb.get(c, r.id)!!
        assertEquals(CoderTaskRules.St.PAUSE, back.status)
        assertTrue(back.stopWhy.contains("मंज़ूरी"))
        assertEquals("pending", CoderHistory.Logic.ck(back.ck)!!.stage)
        assertNotNull(R.decide(CoderTaskDb.all(c)) as? CoderTaskRules.Next.One)
    }
}
