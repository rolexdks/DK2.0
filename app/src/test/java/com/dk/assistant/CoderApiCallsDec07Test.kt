package com.dk.assistant

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * 7 दिसंबर 2026 (मालिक): "एक फ़ाइल के लिए GitHub कॉल 2 बार से ज़्यादा नहीं, एक जैसी विफलता 3 बार = रुको, 'फ़ाइल नहीं है'
 * (null) भी याद, main की तुलना फ़ोन की copy से, polling = एक बदलती लाइन".
 */
class CoderApiCallsDec07Test {
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    @Test fun budget_twoCallsPerFile_thenStops() {
        val b = CoderGhBudget()
        var calls = 0
        assertNull(b.read("r@main:a.kt") { calls++; throw GitHub.Err(404, "Not Found") })   // 404 = नहीं है, गलती नहीं
        assertEquals("x", b.read("r@main:a.kt") { calls++; "x" })
        try { b.read("r@main:a.kt") { calls++; "y" }; fail("तीसरा कॉल नहीं होना चाहिए") } catch (e: GitHub.Err) {
            assertEquals(CoderGhBudget.LIMIT_CODE, e.code)
            assertTrue(e.message!!.contains("a.kt") && e.message!!.contains("2 बार"))
        }
        assertEquals(2, calls)
        assertEquals(2, b.used("r@main:a.kt"))
        assertTrue(b.allow("r@main:b.kt"))   // दूसरी फ़ाइल की अपनी गिनती
        b.clear(); assertEquals(0, b.used("r@main:a.kt"))
    }

    @Test fun budget_sameFailureThreeTimes_stopsWithReason() {
        val b = CoderGhBudget()
        for (p in listOf("a.kt", "b.kt")) try { b.read("r@main:$p") { throw GitHub.Err(403, "Resource not accessible by integration") } } catch (e: GitHub.Err) {
            assertEquals(403, e.code); assertFalse(e.message!!.contains("रुक गया"))
        }
        try { b.read("r@main:c.kt") { throw GitHub.Err(403, "Resource not accessible by integration") }; fail() } catch (e: GitHub.Err) {
            assertTrue(e.message!!, e.message!!.contains("3 बार") && e.message!!.contains("रुक गया") && e.message!!.contains("कारण"))
        }
        assertTrue(b.stopped(CoderGhBudget.sig(403, "Resource not accessible by integration")))
        // फ़ाइल का नाम / अंक अलग, गलती वही = एक ही पहचान
        assertEquals(CoderGhBudget.sig(500, "x for app/A.kt at 1234"), CoderGhBudget.sig(500, "x for app/B.kt at 99"))
    }

    @Test fun nullCached_andBudgetWired() {
        val t = src("CodingAgentTools.kt")
        assertTrue(t.contains("else if (original.containsKey(path)) original[path]"))
        assertTrue(t.contains("else fromRepo(path).also { original[path] = it }"))
        assertFalse(t.contains("original.getOrPut(path) { fromRepo(path) }"))
        assertTrue(t.contains("return ghBudget.read(\"\$repo@\$branch:\$path\") { gh.read(repo, path, branch) }"))
        assertTrue(t.contains("need = need.filter { ghBudget.allow(\"\$repo@\$branch:\$it\") }"))
        // सूची न मिली = हमेशा के लिए "नहीं" नहीं, पर 2 कोशिश से ज़्यादा नहीं
        assertTrue(t.contains("if (treeTries >= CoderGhBudget.PER_PATH) return null"))
        assertTrue(t.contains("if (t == null) { treeKey = \"\$k#fail\"; treeSet = null; return null }"))
        val a = src("CodingAgent.kt")
        assertTrue(a.contains("treeTries = 0; ghBudget.clear(); baseSnap = null"))
    }

    @Test fun baseCompare_usesPhoneCopyOfMain() {
        val a = src("CodingAgent.kt")
        assertTrue(a.contains("(branch == baseBranch || (freshFromBase && !pushedToBranch))) { baseSnap = s"))
        assertTrue(a.contains("val loc = baseLocal(path)"))
        assertTrue(a.contains("if (loc.first) loc.second else baseFetchApi(path)"))
        assertTrue(a.contains("if (need.any { !baseLocal(it).first }) baseList()"))
        assertEquals(2, Regex("keepBase\\(\\)\\n").findAll(a).count())   // run() + teamLoad()
        assertTrue(a.contains("branch = name; pushedToBranch = false; freshFromBase = true"))
    }

    @Test fun commit_isAlreadyOneForManyFiles() {
        // पहले से ठीक: सारी फ़ाइलें एक tree + एक commit + ref अपडेट (हर फ़ाइल का अलग PUT नहीं)
        val gh = src("GitHub.kt")
        assertTrue(gh.contains("/git/trees") && gh.contains("/git/commits") && gh.contains("/git/refs/heads/"))
        assertFalse(gh.contains("\"PUT\", \"/repos/\$repo/contents/"))
    }

    @Test fun waitText_oneChangingLine() {
        assertEquals("☁ Sandbox के नतीजे का इंतज़ार… (5 बार देखा, 0:40)", Sandbox.waitText(Sandbox.WAIT_RESULT, 5, 40_000))
        assertEquals("☁ Codespace sandbox चालू होने का इंतज़ार… (1 बार देखा, 2:05)", Sandbox.waitText(Sandbox.WAIT_START, 1, 125_000))
        CoderLive.begin()
        CoderLive.waitLine("sandbox", "a (1)")
        CoderLive.waitLine("sandbox", "a (2)")
        CoderLive.waitLine("sandbox", "a (3)")
        val steps = CoderLive.view().all.filter { it.kind == CoderLive.Kind.STEP }
        assertEquals(1, steps.size)
        assertEquals("a (3)", steps.single().title)
        CoderLive.end()
    }

    @Test fun sandboxPolling_quiet_andSingleWaitLine() = runBlocking {
        val sha = "32632ffc4a68d8164294bc403a63babaabd7a66b"
        val api = CoderSandboxTest.FakeApi(ArrayDeque(listOf("Shutdown", "Starting", "Available")), 6, "DK-RESULT OK\nsecs=9")
        val lines = mutableListOf<String>()
        var t = 0L
        val box = CoderSandbox(api, "u/DK2.0", { t }, { t += it }, wait = { lines += it })
        val steps = mutableListOf<String>()
        assertEquals(true, box.check(sha) { steps += it }?.ok)
        assertTrue(lines.any { it.startsWith(Sandbox.WAIT_START) })
        assertTrue(lines.any { it.startsWith(Sandbox.WAIT_RESULT) && it.contains("6 बार देखा") })
        // onStep (नई लाइनें) में इंतज़ार की लाइन नहीं
        assertFalse(steps.any { it.contains("इंतज़ार…") })
        val s = src("CoderSandbox.kt")
        assertTrue(s.contains("GitHub.quietly { api.call(\"GET\", \"/user/codespaces/\$name\", null) }"))
        assertTrue(s.contains("GitHub.quietly { api.call(\"GET\", \"/repos/\$repo/contents/\${Sandbox.FILE}"))
        assertTrue(src("GitHub.kt").contains("if (!CoderLive.active || quiet.get() == true) return runRetry(b)"))
        assertTrue(src("SevenRunner.kt").contains("wait = { CoderLive.waitLine(\"sandbox\", it) }"))
    }

    @Test fun quietly_restoresFlag() {
        assertEquals(5, GitHub.quietly { assertEquals(true, GitHub.quiet.get()); 5 })
        assertTrue(GitHub.quiet.get() != true)
    }

    @Test fun codespaceNames_correct() {
        assertEquals("getCodespace", GhName.of("GET", "/user/codespaces/cs1"))
        assertEquals("startCodespace", GhName.of("POST", "/user/codespaces/cs1/start"))
        assertEquals("stopCodespace", GhName.of("POST", "/user/codespaces/cs1/stop"))
        assertEquals("listCodespaces", GhName.of("GET", "/repos/u/r/codespaces"))
    }
}
