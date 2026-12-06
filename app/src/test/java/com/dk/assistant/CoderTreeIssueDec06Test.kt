package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 6 दिसंबर 2026 (मालिक): (1) Coder में फ़ाइल-जाँच Git Trees API (एक बार, कैश) से, हर फ़ाइल पर getContent नहीं; पढ़ना एक साथ.
 * (2) काम-सूची GitHub Issue की जगह फ़ोन के SQLite में; Issue सिर्फ़ स्विच (default बंद) से, सब पूरा = अपने-आप बंद.
 */
class CoderTreeIssueDec06Test {
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    @Test fun treeCache_onceAndExistsCheckFromIt() {
        val gh = src("GitHub.kt")
        assertTrue(gh.contains("fun treeFull(repo: String, branch: String): Pair<List<Entry>, Boolean>"))
        assertTrue(gh.contains("?recursive=1"))
        assertTrue(gh.contains("o.optBoolean(\"truncated\", false)"))
        val t = src("CodingAgentTools.kt")
        assertTrue(t.contains("knownPaths()?.let { if (path !in it) { CoderLive.countLocal(); return null } }"))
        assertTrue(t.contains("if (treeKey == k) return treeSet"))
        assertTrue(t.contains("prefetch(ps)"))
        assertTrue(t.contains("async { p to runCatching { gh.read(repo, p, branch) } }"))
        val a = src("CodingAgent.kt")
        assertTrue(a.contains("treeSet = null; treeKey = \"\""))
        assertTrue(a.contains("treeSet = treeSet?.toMutableSet()?.apply"))
        assertTrue(src("CodingAgentPrompt.kt").contains("want.map { p -> async {"))
    }

    @Test fun taskList_localFirst_issueOnlyBySwitch() {
        val db = src("TaskListDb.kt")
        assertTrue(db.contains("SQLiteOpenHelper") && db.contains("CONFLICT_REPLACE"))
        val p = src("Prefs.kt")
        assertTrue(p.contains("getBoolean(CODER_ISSUE_TASKS, false)"))
        val r = src("SevenRunner.kt")
        assertTrue(r.contains("TaskListDb.save(it, a.repo, key, title, body, close)"))
        assertTrue(r.contains("TaskListDb.load(it, a.repo, key)"))
        assertTrue(r.contains("if (!issueOn()) return@withContext \"\""))
        assertTrue(r.contains("if (!issueOn()) return@withContext local"))
        assertTrue(r.contains("Git(a, task, c), full = true"))
        val team = src("SevenTeam.kt")
        assertTrue(team.contains("close = all)"))
        // पुराने Issue कभी नहीं मिटते - कोई delete कॉल नहीं
        assertFalse(src("GitHub.kt").contains("/issues/\$number\", \"DELETE"))
        assertTrue(src("SettingsCoder.kt").contains("\"काम-सूची GitHub Issue में दिखाओ\""))
        assertEquals("coder_issue", DkSettings.find("github issue")?.id)
    }

    @Test fun issueBody_doneSurvivesLocalCopy() {
        val list = listOf(TaskSplit.Item(1, "login", TaskSplit.DONE), TaskSplit.Item(2, "logout", TaskSplit.NOT_STARTED))
        val key = IssueTasks.key(list)
        val body = IssueTasks.body(list, key)
        // फ़ोन वाली + GitHub वाली को जोड़कर पढ़ें तो दोनों के ✔
        val gh = IssueTasks.body(listOf(TaskSplit.Item(1, "login", TaskSplit.NOT_STARTED), TaskSplit.Item(2, "logout", TaskSplit.DONE)), key)
        assertEquals(setOf(1), IssueTasks.done(body))
        assertEquals(setOf(1, 2), IssueTasks.done(body + "\n" + gh))
    }
}
