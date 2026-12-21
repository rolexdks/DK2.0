package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** एक-दिमाग कोडर की मदद: पढ़ने की माँग और पुराने बड़े नतीजे छोटे करना (पुराने अलग डिबगर/प्लानर वाले tests 21 दिसंबर 2026 को कोड के साथ हटे) */
class SevenDebugTest {

    @Test fun parseRead_pathAndRanges() {
        assertEquals(SevenDebug.ReadReq("src/A.kt"), SevenDebug.parseRead("src/A.kt"))
        assertEquals(SevenDebug.ReadReq("src/A.kt", 120, 260), SevenDebug.parseRead("src/A.kt:120-260"))
        assertEquals(SevenDebug.ReadReq("src/A.kt", 5, 9), SevenDebug.parseRead("./src/A.kt#L5-L9"))
        assertEquals(SevenDebug.ReadReq("src/A.kt", 3, 8), SevenDebug.parseRead("src/A.kt:8-3"))
    }

    @Test fun compact_shortensOldBigResults_keepsTaskAndRecent() {
        val big = "----- BEGIN src/A.kt (900 lines) -----\n" + "x\n".repeat(5000) + "----- END src/A.kt -----"
        val msgs = mutableListOf("user" to "TASK " + "t".repeat(5000), "model" to "{}", "user" to big, "model" to "{}", "user" to big, "model" to "{}", "user" to big)
        SevenDebug.compact(msgs, keepLast = 2)
        assertTrue(msgs[0].second.startsWith("TASK") && msgs[0].second.length > 5000)    // काम कभी छोटा नहीं
        assertTrue(msgs[2].second, msgs[2].second.startsWith("(EARLIER RESULT") && msgs[2].second.contains("src/A.kt (900 lines)"))
        assertEquals(big, msgs[6].second)                                                  // आख़िरी नतीजा पूरा
    }
}
