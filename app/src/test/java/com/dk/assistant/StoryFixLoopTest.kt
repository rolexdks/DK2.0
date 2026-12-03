package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3 दिसंबर 2026, 3:42 (मालिक): पहली जाँच = हर गलती ✗; दोबारा लिखो = ठीक हुई पर उसी जगह ✓; भाग-दर-भाग; आख़िर में पूरी कहानी */
class StoryFixLoopTest {
    private val R = StoryRecheck

    @Test fun firstCheckListsEveryProblem() {
        val probs = listOf(
            StoryAudit.Problem(2, "बीच", "मोहन अचानक गायब हो गया", "अंत नहीं दिखा"),
            StoryAudit.Problem(0, "", "सीख भाषण जैसी है", ""),
        )
        val found = listOf(StoryRecheck.Finding("भाग 3: नरेशन के ढेर: 4", true, 3), StoryRecheck.Finding("कुल शब्द: 900", false, 0))
        val items = R.items(probs, found)
        assertEquals(3, items.size)                                   // जानकारी वाली बात गलती नहीं
        assertTrue(items[0].line().startsWith("✗ भाग 2: (बीच) मोहन अचानक गायब"))
        assertTrue(items[0].line().contains("क्यों: अंत नहीं दिखा"))
        assertTrue(items[1].line().startsWith("✗ पूरी कहानी: "))
        assertTrue(items[2].code)
        assertEquals(StoryRecheck.Light.RED, R.lightOf(items))
        assertTrue(R.board(items).contains("✗ बाकी: 3"))
        assertTrue(R.brief(items).startsWith("✓ 0 ठीक · ✗ 3 बाकी"))
        assertEquals(StoryRecheck.Light.GREEN, R.lightOf(emptyList()))
    }

    @Test fun fixedTurnsToTickInSamePlace() {
        val items = listOf(
            StoryRecheck.Item(1, "(शुरू) हुक कमज़ोर है"),
            StoryRecheck.Item(2, "(बीच) मोहन अचानक गायब हो गया"),
            StoryRecheck.Item(2, "भाग 2: नरेशन के ढेर: 4", code = true),
            StoryRecheck.Item(0, "सीख भाषण जैसी है"),
        )
        // भाग 2 सुधरा और जाँचा: AI ने कहा मोहन वाली ठीक; code का नाप साफ़; एक नई गलती मिली
        val fresh = listOf(StoryRecheck.Item(2, "(अंत) दरवाज़े वाली बात अधूरी"))
        val m = R.merge(items, fresh, listOf("भाग 2: (बीच) मोहन अचानक गायब हो गया" to true), setOf(2))
        assertFalse(m[0].fixed)                       // भाग 1 जाँचा ही नहीं - वैसा ही
        assertTrue(m[1].fixed); assertTrue(m[1].line().startsWith("✓ भाग 2"))
        assertTrue(m[2].fixed)                        // code वाली गलती अब नहीं मिली
        assertFalse(m[3].fixed)                       // पूरी कहानी वाली भाग की जाँच से नहीं हटती
        assertEquals(5, m.size); assertFalse(m[4].fixed)    // नई गलती नीचे ✗
        // AI ने कहा "अभी भी नहीं" = ✗ ही
        val n = R.merge(items, emptyList(), listOf("भाग 1: (शुरू) हुक कमज़ोर है" to false), setOf(1))
        assertFalse(n[0].fixed)
        // वही गलती दोबारा = दो बार नहीं जुड़ती
        val d = R.merge(items, listOf(StoryRecheck.Item(1, "(शुरू) हुक कमज़ोर है")), emptyList(), setOf(1))
        assertEquals(4, d.size); assertFalse(d[0].fixed)
    }

    @Test fun partByPartThenWhole() {
        val items = listOf(StoryRecheck.Item(3, "c"), StoryRecheck.Item(1, "a1"), StoryRecheck.Item(1, "a2"), StoryRecheck.Item(0, "w"), StoryRecheck.Item(2, "b", fixed = true))
        assertEquals(1, R.nextPart(items, 4))
        assertEquals(listOf("a1", "a2"), R.forPart(items, 1, 4).map { it.text })   // पहले भाग की अपनी
        val onlyWhole = listOf(StoryRecheck.Item(1, "a", fixed = true), StoryRecheck.Item(0, "w"))
        assertEquals(4, R.nextPart(onlyWhole, 4))                                   // पूरी कहानी वाली = आख़िरी भाग
        assertEquals(listOf("w"), R.forPart(onlyWhole, 4, 4).map { it.text })
        assertEquals(0, R.nextPart(listOf(StoryRecheck.Item(1, "a", fixed = true)), 4))
        assertEquals(5, R.FIX_ROUNDS_MIN); assertEquals(6, R.fixRounds(6))
        assertEquals(3, R.MAX_ROUNDS)
    }

    @Test fun loopAndInstantTapWired() {
        val dir = listOf("src/main/java/com/dk/assistant", "app/src/main/java/com/dk/assistant").map { File(it) }.first { it.exists() }
        val a = File(dir, "StoryAudit.kt").readText()
        assertTrue(a.contains("val busy get() = running != null"))
        assertFalse(a.contains("val busy get() = job?.isActive == true"))
        assertTrue(a.contains("private suspend fun fixLoop(ai: StoryAi, which: Int)"))
        assertTrue(a.contains("audit(ai, k - 1, mine.map"))            // सुधरे भाग की पूरी जाँच
        assertTrue(a.contains("audit(ai, -1, list.map"))               // आख़िर में पूरी कहानी
        val r = File(dir, "StoryRecheck.kt").readText()
        assertTrue(r.contains("Really FIX each problem at its place"))
        assertTrue(StoryRetention.RULES.contains("PLAN FIRST"))
        assertTrue(File(dir, "StoryEngine.kt").readText().contains("the EXACT first line of the story, really powerful"))
    }
}
