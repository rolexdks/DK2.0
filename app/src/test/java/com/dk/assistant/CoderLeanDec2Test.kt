package com.dk.assistant

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

/** 2 दिसंबर 2026 (मालिक: "सोलो एजेंट मास्टर प्रॉम्प्ट"): कम API खर्च के पक्के औज़ार - कोई AI नहीं */
class CoderLeanDec2Test {

    // ---- LogSlice: fail पर सिर्फ़ गलती ±20 लाइनें
    @Test fun logSliceKeepsErrorAndTwentyLinesAround() {
        val lines = (1..3000).map { "> Task :app:step$it UP-TO-DATE" }.toMutableList()
        lines[1500] = "e: file:///w/app/src/main/java/com/dk/assistant/Foo.kt:12:5 Unresolved reference: bar"
        val out = LogSlice.around(lines.joinToString("\n"))
        assertTrue(out.contains("Unresolved reference: bar"))
        assertTrue(out.contains("step1481"))       // 20 ऊपर
        assertTrue(out.contains("step1521"))       // 20 नीचे
        assertFalse(out.contains("step1479"))
        assertTrue(out.length < 5_000)
    }

    @Test fun logSliceMergesNearbyErrorsAndCapsSize() {
        val lines = (1..5000).map { "info line $it" }.toMutableList()
        lines[100] = "error: one"; lines[110] = "error: two"; lines[4000] = "FAILED test X"
        val out = LogSlice.around(lines.joinToString("\n"))
        assertEquals(1, Regex("\n…\n").findAll(out).count())   // 100+110 एक टुकड़ा, 4000 दूसरा
        assertTrue(out.contains("FAILED test X"))
        val huge = (1..20_000).joinToString("\n") { "error: same $it" }
        assertTrue(LogSlice.around(huge).length <= LogSlice.MAX_CHARS + 60)
    }

    @Test fun logSliceSmallLogUnchangedAndNoErrorGivesTail() {
        assertEquals("short log", LogSlice.around("short log"))
        val noErr = (1..5000).joinToString("\n") { "plain $it" }
        val out = LogSlice.around(noErr)
        assertTrue(out.endsWith("plain 5000"))
        assertFalse(out.contains("plain 4900\n") && out.contains("plain 1\n"))
    }

    // ---- FileDigest: 2000 path की जगह फ़ोल्डर का छोटा नक्शा
    @Test fun fileDigestIsMuchSmallerButKeepsFolders() {
        val paths = (1..1500).map { "app/src/main/java/com/dk/assistant/File$it.kt" } + (1..300).map { "app/src/main/res/layout/l$it.xml" } + "README.md"
        val d = FileDigest.of(paths)
        assertTrue(d.contains("app/src/main/java/com/dk/ (1500 .kt)") || d.contains("1500 .kt"))
        assertTrue(d.contains("300 .xml"))
        assertTrue(d.contains("README.md"))
        assertTrue(d.length * 10 < paths.sumOf { it.length })
        val few = listOf("a.kt", "b/c.kt")
        assertEquals("a.kt\nb/c.kt", FileDigest.of(few))
    }

    // ---- AnswerCache: एक जैसा सवाल = सेव जवाब
    @Test fun answerCacheSameQuestionDifferentPunctuation() {
        val k1 = AnswerCache.key("gh", "10:5", "यह फ़ंक्शन क्या करता है?")
        val k2 = AnswerCache.key("gh", "10:5", "  यह  फ़ंक्शन क्या करता है ")
        assertEquals(k1, k2)
        assertNotEquals(k1, AnswerCache.key("gh", "11:5", "यह फ़ंक्शन क्या करता है?"))
        val all = AnswerCache.Core.add(emptyList(), AnswerCache.Entry(k1, "जवाब", 1_000), 1_000)
        assertEquals("जवाब", AnswerCache.Core.find(all, k2, 2_000))
        assertNull(AnswerCache.Core.find(all, k2, 1_000 + AnswerCache.TTL_MS))
        assertEquals(all, AnswerCache.Core.parse(AnswerCache.Core.json(all)))
        assertTrue(AnswerCache.Core.parse("टूटा").isEmpty())
    }

    @Test fun answerCacheFileRoundTripAndLimit() {
        val dir = Files.createTempDirectory("ac").toFile()
        AnswerCache.dir = dir
        try {
            AnswerCache.put("k", "a1", 10)
            assertEquals("a1", AnswerCache.get("k", 20))
            repeat(AnswerCache.MAX + 5) { AnswerCache.put("k$it", "v$it", 30) }
            assertNull(AnswerCache.get("k", 40))               // पुराना निकल गया (सीमा)
            assertEquals("v44", AnswerCache.get("k44", 40))
        } finally { AnswerCache.dir = null; dir.deleteRecursively() }
    }

    // ---- TaskSplit: कई काम एक संदेश में
    @Test fun taskSplitFindsNumberedTasksAndStatuses() {
        val t = "ये काम करो:\n1. लॉगिन बटन ठीक करो\n2) सेटिंग में डार्क मोड जोड़ो\n3. रिपोर्ट स्क्रीन तेज़ करो"
        val l = TaskSplit.split(t)
        assertEquals(3, l.size)
        assertTrue(l.all { it.status == TaskSplit.NOT_STARTED })
        assertTrue(TaskSplit.forAi(l).contains("T2. सेटिंग में डार्क मोड जोड़ो"))
        val done = TaskSplit.fromSummary(TaskSplit.mark(l, TaskSplit.RUNNING), "T1: done\nT2: not done - file missing\nT3: done", ok = true)
        assertEquals(listOf(TaskSplit.DONE, TaskSplit.FAILED, TaskSplit.DONE), done.map { it.status })
        assertTrue(TaskSplit.fromSummary(l, "", ok = false).all { it.status == TaskSplit.FAILED })
        assertTrue(TaskSplit.hindi(done).contains("— फेल"))
        assertTrue(TaskSplit.json(done).contains("\"no\":2"))
    }

    @Test fun singleTaskIsNotSplit() {
        assertTrue(TaskSplit.split("लॉगिन बटन ठीक करो").isEmpty())
        assertTrue(TaskSplit.split("1. सिर्फ़ एक काम है यहाँ").isEmpty())
        assertEquals("", TaskSplit.forAi(emptyList()))
    }

    // ---- Clock: टोकन + बचत रिपोर्ट में
    @Test fun clockReportsTokensAndSavings() {
        val c = CoderSpeed.Clock { 0L }
        c.sent(4_000); c.saved("छोटा log", 40_000); c.saved("सेव जवाब")
        val r = c.report()
        assertTrue(r, r.contains("≈ 1000 टोकन"))
        assertTrue(r, r.contains("≈ 10000 टोकन बचाए"))
        assertTrue(r, r.contains("1 AI कॉल बचीं"))
        assertTrue(CoderSpeed.Clock { 0L }.report().let { !it.contains("📊") })
    }

    // ---- तार जुड़े हैं (source जाँच)
    @Test fun wiredIntoSoloTeam() {
        val src = java.io.File("src/main/java/com/dk/assistant/SevenTeam.kt").readText()
        assertTrue(src.contains("Solo.failOrder(soloFixes, errs, lean(t.log)"))
        assertFalse(src.contains("t.log.take(maxOf(20_000, big / 6))"))
        assertTrue(src.contains("if (solo) { clock.briefSkipped(); return memory.short(max) }"))
        assertTrue(src.contains("AnswerCache.get(askKey)"))
        assertTrue(src.contains("TaskSplit.forAi(taskList)"))
    }
}
