package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 16 दिसंबर 2026 (मालिक का लॉग): इंटरनेट नहीं, फिर भी हर 10 मिनट UI अनुवाद के लिए सारी AI कंपनियाँ 3-3 बार */
class OfflineAiBatteryDec16Test {
    private fun src(name: String) =
        (File("src/main/java/com/dk/assistant/$name").takeIf { it.exists() } ?: File("app/src/main/java/com/dk/assistant/$name")).readText()

    @Test fun allOffline_onlyWhenEveryApiHadNoNetwork() {
        val dns = java.net.UnknownHostException("api.groq.com")
        val wrapped = java.io.IOException("x", java.net.ConnectException("y"))
        assertTrue(CoderAi.allOffline(listOf(dns, wrapped)))
        assertFalse("एक API ने 429 दिया = इंटरनेट है", CoderAi.allOffline(listOf(dns, AiException(429, "limit"))))
        assertFalse("धीमा नेट = इंटरनेट है", CoderAi.allOffline(listOf(java.net.SocketTimeoutException("t"))))
        assertFalse(CoderAi.allOffline(emptyList()))
    }

    @Test fun noNet_isNotRetriedThreeTimes() {
        val s = src("CoderAi.kt")
        val retry = s.indexOf("} catch (e: NoNetException) {")
        assertTrue(retry in 1 until s.indexOf("if (attempt >= Retry.ATTEMPTS"))
        assertTrue(s.contains("if (allOffline(errs.map { it.second })) {"))
        assertTrue(java.io.IOException::class.java.isAssignableFrom(NoNetException::class.java))
    }

    @Test fun uiTranslate_noAiWithoutInternet_andBacksOff() {
        val s = src("UiMt.kt")
        assertTrue(s.indexOf("if (left.isNotEmpty() && !hasNet()) {") in 1 until s.indexOf("got.putAll(ai(lang, left))"))
        assertTrue(s.contains("NET_CAPABILITY_VALIDATED"))
        assertEquals(UiMt.RETRY_MS * 2, UiMt.nextGap(UiMt.RETRY_MS))
        assertEquals(UiMt.MAX_RETRY_MS, UiMt.nextGap(UiMt.MAX_RETRY_MS))
        assertEquals(UiMt.MAX_RETRY_MS, UiMt.nextGap(UiMt.MAX_RETRY_MS / 2 + 1))
    }
}
