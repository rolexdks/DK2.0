package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File

/**
 * 2 दिसंबर 2026 (मालिक: "कोडिंग एजेंट चलते समय DK ऐप बार-बार क्रैश होकर तुरंत दोबारा खुलता है - जड़ से ठीक करो").
 * जड़ और सुधार की जाँच: भारी काम main thread से हटा, memory सीमित, crash पर अपने-आप दोबारा नहीं, foreground service,
 * और काम का लाइव दृश्य (CoderLive).
 */
class CoderCrashRootDec2Test {
    private fun src(rel: String): String = listOf(File("src/main/java/com/dk/assistant/$rel"), File("app/src/main/java/com/dk/assistant/$rel"))
        .first { it.exists() }.readText()
    private fun res(rel: String): String = listOf(File("src/main/$rel"), File("app/src/main/$rel")).first { it.exists() }.readText()

    private fun u() = SevenPlus.Understanding(Seven.Kind.BUG, "बटन ठीक", "Settings का बटन", "spec",
        listOf("crash नहीं"), listOf("Voice पेज"), emptyList(), listOf("SettingsActivity.kt"), "", listOf("एक लाइन"), listOf("1. पढ़ो"), "")

    @Before fun reset() { CoderLive.clear(); CodeLive.clear() }

    // ------------------------------------------------------------ जड़ 1: पूरी टीम main thread पर
    @Test fun teamRunsOffMainThread_andScopeHasHandler() {
        val r = src("SevenRunner.kt")
        assertTrue(r.contains("withContext(Dispatchers.Default) { run work@{"))
        assertTrue(r.contains("catch (e: OutOfMemoryError)"))
        val a = src("CodingActivity.kt")
        assertTrue(a.contains("CoroutineScope(Dispatchers.Main + SupervisorJob() + guard)"))
        assertTrue(a.contains("CoroutineExceptionHandler"))
    }

    // ------------------------------------------------------------ जड़ 2: हर कदम पर पूरे रिपो की बड़ी जोड़ी String
    @Test fun symbolsCheck_noGiantJoinedString() {
        val s = src("SevenSymbols.kt")
        assertFalse(s.contains("others.values.joinToString(\"\\n\")"))
        val c = SevenSymbols.Corpus(listOf("val a = foo(1)", "class B"))
        assertTrue(c.has(Regex("\\bfoo\\s*\\(")))
        assertFalse(c.has(Regex("\\bbar\\b")))
        // stripCached = strip जैसा ही नतीजा (बड़ी फ़ाइल पर भी)
        val big = "val x = 1 // टिप्पणी\n".repeat(100) + "val s = \"string\"\n"
        assertEquals(SevenSymbols.strip(big), SevenSymbols.stripCached(big))
        assertEquals(SevenSymbols.strip(big), SevenSymbols.stripCached(big))
        SevenSymbols.clearCache()
        // Proven.blocks: String और Corpus वाला रास्ता एक जैसा
        val p = SevenSymbols.Proven(types = setOf("Foo"))
        assertEquals(p.blocks("Foo", "zap", "x.zap()"), p.blocks("Foo", "zap", SevenSymbols.Corpus(listOf("x.zap()"))))
        assertEquals(p.blocks("Foo", "nope", "x.zap()"), p.blocks("Foo", "nope", SevenSymbols.Corpus(listOf("x.zap()"))))
    }

    // ------------------------------------------------------------ जड़ 3: zip की हर entry पूरी memory में
    @Test fun snapshotReadsAreBounded_andSkipBinary() {
        val text = "hello\nworld".toByteArray()
        val r = GitHub.readText(ByteArrayInputStream(text), 100)
        assertEquals("hello\nworld", String(r.bytes!!)); assertEquals(text.size.toLong(), r.size)
        val big = GitHub.readText(ByteArrayInputStream(ByteArray(5000) { 'a'.code.toByte() }), 1000)
        assertNull(big.bytes); assertEquals(5000L, big.size)
        val bin = GitHub.readText(ByteArrayInputStream(byteArrayOf(1, 2, 0, 3)), 100)
        assertNull(bin.bytes)
        val snap = src("GitHub.kt").substringAfter("fun snapshot(").substringBefore("\n    fun ")
        assertTrue(snap.contains("readText(zin, SNAP_FILE_MAX)") && !snap.contains("zin.readBytes()"))
    }

    // ------------------------------------------------------------ जड़ 4: कोड पैनल की memory
    @Test fun codeLive_samePathKeptOnce_andTotalCharsCapped() {
        repeat(30) { CodeLive.put(CodeLive.WHO_CODER, "app/A.kt", "x".repeat(1000)) }
        assertEquals(1, CodeLive.count { true })
        val w = CodeLive.put(CodeLive.WHO_CODER, "app/B.kt", "y")
        assertEquals("y", CodeLive.byId(w.id)?.text)
        assertEquals(w.id, CodeLive.lastOf(CodeLive.WHO_CODER, "/app/B.kt")?.id)
        val chunk = "z".repeat(CodeLive.MAX_CHARS)
        repeat(CodeLive.MAX_ITEMS) { CodeLive.put(CodeLive.WHO_CODER, "big$it.kt", chunk, chunk) }
        val total = CodeLive.files { true }.sumOf { it.text.length.toLong() + (it.old?.length ?: 0) }
        assertTrue("total=$total", total <= CodeLive.MAX_TOTAL_CHARS + 2L * (CodeLive.MAX_CHARS + 200))
    }

    // ------------------------------------------------------------ जड़ 5: crash → खुलते ही वही काम → फिर crash
    @Test fun crashPausesCheckpoint_soNoAutoResumeLoop() {
        val run = CoderHistory.Checkpoint("t1", "काम", u(), "run", tries = 0)
        assertEquals("auto", CoderHistory.Logic.onReopen(run, busy = false))          // Android ने चुपचाप मारा = पहले जैसा
        val after = CoderHistory.Logic.afterCrash(run, OutOfMemoryError("Failed to allocate"))
        assertNotNull(after)
        assertEquals("pause", after!!.stage)
        assertTrue(after.last.startsWith("ऐप क्रैश: OutOfMemoryError"))
        assertEquals("ask", CoderHistory.Logic.onReopen(after, busy = false))         // अपने-आप नहीं, बटन से
        assertNull(CoderHistory.Logic.afterCrash(run.copy(stage = "pending"), RuntimeException("x")))
        assertNull(CoderHistory.Logic.afterCrash(null, RuntimeException("x")))
        val app = src("DKApp.kt")
        assertTrue(app.contains("CoderHistory.onCrash(this, e)"))
        assertTrue(app.indexOf("CoderHistory.onCrash(this, e)") < app.indexOf("prev?.uncaughtException(t, e)"))
    }

    // ------------------------------------------------------------ लंबे काम के लिए foreground service
    @Test fun foregroundServiceForCoding() {
        val m = res("AndroidManifest.xml")
        assertTrue(m.contains("android.permission.FOREGROUND_SERVICE_DATA_SYNC"))
        assertTrue(m.contains("android:name=\".CoderWorkService\"") && m.contains("android:foregroundServiceType=\"dataSync\""))
        val s = src("CoderWorkService.kt")
        assertTrue(s.contains("PARTIAL_WAKE_LOCK") && s.contains("acquire(WAKE_MS)") && s.contains("setReferenceCounted(false)"))
        assertTrue(s.contains("START_NOT_STICKY"))
        val a = src("CodingActivity.kt")
        assertTrue(a.contains("CoderWorkService.start(c.applicationContext, task)") && a.contains("CoderWorkService.stop(it)"))
    }

    // ------------------------------------------------------------ लाइव दृश्य का model
    @Test fun live_stepsToolsFilesThink() {
        CoderLive.step("पहले से")                                     // काम शुरू नहीं = कुछ नहीं
        assertTrue(CoderLive.view().all.isEmpty())
        CoderLive.begin()
        CoderLive.step("रिपॉज़िटरी क्लोन कर रहा हूँ…")
        CoderLive.step("रिपॉज़िटरी क्लोन कर रहा हूँ…")                 // वही लाइन दोबारा नहीं
        val t = CoderLive.toolStart("listWorkflowRuns", "GET /repos/a/b/actions/runs")
        assertEquals(CoderLive.State.RUNNING, CoderLive.view().running.single().state)
        CoderLive.toolEnd(t, true)
        assertEquals(CoderLive.State.DONE, CoderLive.view().all.first { it.id == t }.state)
        val w = CodeLive.put(CodeLive.WHO_CODER, "app/X.kt", "fun x() = 1")    // CodeLive से अपने-आप "फ़ाइल बदली"
        val f = CoderLive.view().files.single()
        assertEquals(CoderLive.HOW_WRITE, f.title); assertEquals("app/X.kt", f.detail); assertEquals(w.id, f.ref)
        assertEquals("फ़ाइल बदली: X.kt", CoderLive.label(f))
        CoderLive.thinkStart(); assertTrue(CoderLive.view().thinking)
        CoderLive.thinkText("क".repeat(CoderLive.MAX_THINK + 500))
        assertEquals(CoderLive.MAX_THINK, CoderLive.view().think.length)
        CoderLive.thinkEnd(); assertFalse(CoderLive.view().thinking)
        val t2 = CoderLive.toolStart("createPullRequest")
        CoderLive.end()
        val v = CoderLive.view()
        assertFalse(v.active)
        assertEquals(CoderLive.State.DONE, v.all.first { it.id == t2 }.state)        // खत्म = चलती लाइन "पूरा हुआ"
        assertEquals(0L, CoderLive.toolStart("x"))                                    // काम नहीं = कोई लाइन नहीं
    }

    @Test fun live_isBounded() {
        CoderLive.begin()
        repeat(CoderLive.MAX_EVENTS + 50) { CoderLive.step("कदम $it") }
        assertEquals(CoderLive.MAX_EVENTS, CoderLive.view().all.size)
        assertEquals("कदम ${CoderLive.MAX_EVENTS + 49}", CoderLive.view().current?.title)
    }

    @Test fun ghNames() {
        assertEquals("listWorkflowRuns", GhName.of("GET", "/repos/a/b/actions/runs?head_sha=1"))
        assertEquals("getWorkflowRun", GhName.of("GET", "/repos/a/b/actions/runs/5"))
        assertEquals("listJobsForWorkflowRun", GhName.of("GET", "/repos/a/b/actions/runs/5/jobs"))
        assertEquals("downloadJobLogs", GhName.of("GET", "/repos/a/b/actions/jobs/9/logs"))
        assertEquals("createPullRequest", GhName.of("POST", "/repos/a/b/pulls"))
        assertEquals("listPullRequests", GhName.of("GET", "/repos/a/b/pulls"))
        assertEquals("mergePullRequest", GhName.of("PUT", "/repos/a/b/pulls/3/merge"))
        assertEquals("createOrUpdateFile", GhName.of("PUT", "/repos/a/b/contents/x/y.kt"))
        assertEquals("getContent", GhName.of("GET", "/repos/a/b/contents/x/y.kt"))
        assertEquals("createTree", GhName.of("POST", "/repos/a/b/git/trees"))
        assertEquals("updateRef", GhName.of("PATCH", "/repos/a/b/git/refs/heads/main"))
        assertEquals("downloadZipball", GhName.of("GET", "/repos/a/b/zipball/main"))
        assertEquals("getRepo", GhName.of("GET", "/repos/a/b"))
        assertEquals("compareCommits", GhName.of("GET", "/repos/a/b/compare/main...x"))
        assertEquals("listReposForUser", GhName.of("GET", "/user/repos?per_page=100"))
    }

    @Test fun toolLabels() {
        val run = CoderLive.Event(1, CoderLive.Kind.TOOL, "listWorkflowRuns", state = CoderLive.State.RUNNING)
        assertEquals("GitHub… listWorkflowRuns", CoderLive.label(run))
        run.state = CoderLive.State.DONE
        assertTrue(CoderLive.label(run).endsWith("पूरा हुआ"))
    }

    // ------------------------------------------------------------ स्क्रीन: पैनल अपने-आप नहीं, चमक, कंप्यूटर एनीमेशन
    @Test fun screenRules() {
        val a = src("CodingActivity.kt")
        assertTrue(a.contains("codePanel.showWrite(e.ref, e.detail)"))
        assertTrue(a.contains("forceStyle = TypingStyles.COMPUTER"))
        assertTrue(a.contains("shotBtn(\"ज़ूम\")") && a.contains("shotBtn(\"डाउनलोड\")"))
        assertTrue(a.contains("!BuildConfig.DEBUG"))                                   // डेमो सिर्फ़ debug में
        val p = src("CodeLivePanel.kt")
        assertTrue(p.contains("\"डाउनलोड\"") && p.contains("\"लिंक\"") && p.contains("\"रिफ़्रेश\"") && p.contains("\"बंद\"") && p.contains("\"कॉपी\""))
        assertTrue(p.contains("Gravity.BOTTOM") && p.contains("Gravity.END"))
        // CodeLive की हर लिखाई पर पैनल अपने-आप नहीं खुलता (onWrite में open/slideIn नहीं)
        val onWrite = p.substringAfter("private fun onWrite(").substringBefore("\n    }\n")
        assertFalse(onWrite.contains("open()") || onWrite.contains("slideIn()"))
        val g = src("CoderLiveView.kt")
        assertTrue(g.contains("ValueAnimator.INFINITE") && g.contains("ValueAnimator.REVERSE") && g.contains("LinearGradient"))
        assertTrue(LiveGlow.COLOR ushr 24 in 1..0x30)                                  // बहुत हल्की रोशनी
        assertEquals(120, CoderLiveView.THINK_DP)
    }
}
