package com.dk.assistant

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 18 दिसंबर 2026 (issue #702): Guard अलार्म बंद होने के बाद कैमरे का देर से आया जवाब = RejectedExecutionException crash */
class Issue702GuardCamCrashTest {
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    @Test fun guardAlarm_neverExecutesOnShutDownPool() {
        val g = src("GuardAlarmActivity.kt")
        assertTrue(g.contains("private fun runWork(task: () -> Unit): Boolean"))
        assertTrue(g.contains("if (work.isShutdown) return false"))
        assertTrue(g.contains("catch (e: java.util.concurrent.RejectedExecutionException)"))
        // सीधा work.execute सिर्फ़ runWork के अंदर
        assertTrue(Regex("work\\.execute").findAll(g).count() == 1)
        assertTrue(g.contains("if (!ok) { full?.recycle(); snapping = false }"))
        assertTrue(g.contains("if (!queued) { copy.recycle(); busy = false }"))
    }

    @Test fun guardAlarm_poolRejectsAfterShutdown_isHandled() {
        // जड़ का सबूत: बंद pool पर execute फेंकता है - इसलिए पहले isShutdown / catch
        val pool = java.util.concurrent.Executors.newSingleThreadExecutor()
        pool.shutdown()
        var threw = false
        try { pool.execute { } } catch (e: java.util.concurrent.RejectedExecutionException) { threw = true }
        assertTrue(threw)
    }

    @Test fun faceCam_callbackErrorsDoNotCrash() {
        val f = src("FaceCam.kt")
        assertTrue(f.contains("override fun onError(e: ImageCaptureException) { safeDone(done, null) }"))
        assertTrue(f.contains("DKLog.caught(\"FaceCam.snap\", ex)"))
    }

    @Test fun liveNet_evictNotOnMainThread() {
        val l = src("LiveNet.kt")
        assertTrue(l.contains("private fun evictOffMain()"))
        assertTrue(l.contains("\"dk-live-evict\""))
        assertFalse(l.contains("        try { warmHttp.connectionPool.evictAll() } catch (e: Exception) { Quiet.note(e) }\n    }"))
    }
}
