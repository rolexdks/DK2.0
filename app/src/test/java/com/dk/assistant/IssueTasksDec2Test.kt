package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

/** 2 दिसंबर 2026: काम-सूची GitHub Issue में, वहीं से आगे */
class IssueTasksDec2Test {
    private val list = TaskSplit.split("1. login screen बनाओ\n2. dark mode जोड़ो\n3. settings में भाषा चुनना")

    @Test fun bodyRoundTrip() {
        val k = IssueTasks.key(list)
        assertEquals(k, IssueTasks.key(TaskSplit.split("1. Login screen बनाओ!\n2. dark  mode जोड़ो\n3. settings में भाषा चुनना")))
        val done = list.mapIndexed { i, it -> if (i == 1) it.copy(status = TaskSplit.DONE) else it }
        val body = IssueTasks.body(done, k, "https://x/pr/1")
        assertTrue(IssueTasks.isOurs(body, k))
        assertEquals(setOf(2), IssueTasks.done(body))
        // user ने खुद ✔ लगाया
        assertEquals(setOf(1, 2), IssueTasks.done(body.replace("- [ ] T1.", "- [X] T1.")))
    }

    @Test fun aiGetsOnlyLeftTasks() {
        val l = IssueTasks.apply(list, setOf(1, 3))
        val ai = IssueTasks.forAi(l)
        assertTrue(ai.contains("T2. dark mode"))
        assertFalse(ai.contains("T1. login"))
        assertTrue(ai.contains("ALREADY DONE") && ai.contains("T1, T3"))
        assertEquals(TaskSplit.forAi(list), IssueTasks.forAi(list))
        assertTrue(IssueTasks.title(list).startsWith("DK काम: login"))
    }
}
