package com.dk.assistant.agentic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 31 दिसंबर 2026 (मालिक): "डिटेल में समझाओ" = सच में लंबा जवाब; सामान्य सवाल = पहले जैसा छोटा */
class DetailAskTest {
    @Test fun detects() {
        assertTrue(DetailAsk.asked("इसे एकदम डिटेल में समझाओ"))
        assertTrue(DetailAsk.asked("विस्तार से बताओ आधार सुधार कैसे होता है"))
        assertTrue(DetailAsk.asked("अच्छे से समझाओ"))
        assertTrue(DetailAsk.asked("explain step by step"))
        assertFalse(DetailAsk.asked("आज मौसम कैसा है"))
        assertFalse(DetailAsk.asked(""))
    }

    @Test fun liveResultLongOnlyWhenAsked() {
        val big = "क".repeat(8000)
        assertTrue(com.dk.assistant.LiveDeep.result(big, true).contains("2-4 sentences"))
        val d = com.dk.assistant.LiveDeep.result(big, true, detail = true)
        assertTrue(d.contains("DETAIL") && !d.contains("2-4 sentences") && d.length > 7000)
    }
}
