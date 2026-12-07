package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 7 दिसंबर 2026 (मालिक): हर भाषा समझे, "आप" लाइन हिंदी में, जवाब हिंदी में (बदलने से पहले पूछे), पूरा सुने, तेज़ बैकग्राउंड-साफ़ */
class LiveHindiListenDec07Test {
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    @Test fun hindiRule_understandsAll_repliesHindi_asksBeforeSwitch() {
        val r = Lang.sys("x", Lang.HINDI)
        assertTrue(r.contains("pure, simple Hindi"))
        assertTrue(r.contains("Bhojpuri") && r.contains("Awadhi") && r.contains("Purvi"))
        assertTrue(r.contains("always REPLY in Hindi"))
        assertTrue(r.contains("क्या मैं <भाषा> में बोलूँ?"))
    }

    @Test fun englishAsk_firstTime_asksNotSwitches() {
        val st = LangLock.State()
        assertTrue(LangLock.askedEnglish("इंग्लिश में बोलो"))
        assertTrue(LangLock.askedEnglish("english me baat karo"))
        assertFalse(LangLock.askedEnglish("YouTube खोलो"))
        // DK ने बिना पूछे इंग्लिश में जवाब दिया = पहली बार में ही पूछने वाला नोट
        val n = LangLock.turn(st, Lang.HINDI, "इंग्लिश में बोलो", "Sure, I will speak in English from now on.")
        assertNotNull(n)
        assertTrue(n!!.contains("क्या आप इंग्लिश में बात करना चाहते हैं?"))
        assertEquals("english", st.askedFor)
        // हाँ = अब इंग्लिश ठीक
        assertNull(LangLock.turn(st, Lang.HINDI, "हाँ", "Okay, how can I help you today?"))
        assertEquals("english", st.approved)
    }

    @Test fun englishReply_withoutAsk_goesBackToHindi() {
        val st = LangLock.State()
        val n = LangLock.turn(st, Lang.HINDI, "आज मौसम कैसा है", "The weather today is sunny and pleasant.")
        assertNotNull(n)
        assertTrue(n!!.contains("Hindi only") || n.contains("in Hindi"))
        // ऐप नाम वाला हिंदी जवाब = ठीक
        assertNull(LangLock.turn(LangLock.State(), Lang.HINDI, "यूट्यूब खोलो", "ठीक है, YouTube खोल दिया।"))
        // Hinglish सेटिंग पर इंग्लिश जवाब पहले जैसा (कोई नोट नहीं)
        assertNull(LangLock.turn(LangLock.State(), Lang.HINGLISH, "what is the time", "It is five o'clock in the evening."))
    }

    @Test fun dkAsksBolun_isRecognised() {
        val st = LangLock.State()
        LangLock.turn(st, Lang.HINDI, "भोजपुरी में बोलो", "क्या मैं भोजपुरी में बोलूँ?")
        assertEquals("bhojpuri", st.askedFor)
    }

    @Test fun youLine_hindiOnlyWhenNeeded() {
        assertTrue(HindiLine.need("open youtube and play songs"))
        assertTrue(HindiLine.need("background apps hata do"))
        assertFalse(HindiLine.need("यूट्यूब खोलो"))
        assertFalse(HindiLine.need("YouTube खोलो और गाना चलाओ"))
        assertEquals("यूट्यूब खोलो", HindiLine.clean("\"यूट्यूब खोलो\"", "open youtube"))
        assertNull(HindiLine.clean("Open YouTube", "open youtube"))
        val t = src("GeminiLiveTurn.kt")
        assertTrue(t.contains("hindiShow(u)") && t.contains("BrainManager(svc).quickText(HindiLine.SYS, u)") && t.contains("DKState.fixLastUser(line)"))
        assertTrue(src("GeminiLiveCaption.kt").contains("DKState.fixLastUser(t); hindiShow(t)"))
    }

    @Test fun listen_moreFully_andUnderstandsDialects() {
        assertTrue(LiveListen.PATIENCE_MS in 300..400)
        assertTrue(LiveListen.RULE.contains("Bhojpuri") && LiveListen.RULE.contains("clear English sentence"))
        assertTrue(LiveListen.RULE.contains("शायद आपने कहा") && LiveListen.RULE.contains("do NOT act"))
        assertTrue(src("GeminiLiveSetup.kt").contains("write what he clearly meant in simple Hindi"))
    }

    @Test fun slowAck_earlier_fastTasksSilent() {
        assertTrue(SlowAck.DELAY_MS <= 1_000L)
        assertTrue(SlowAck.WORK_DELAY_MS in 1_500L..3_000L)
        assertTrue(SlowAck.WORK_DELAY_MS > SlowAck.DELAY_MS)
    }

    @Test fun background_fast() {
        assertEquals(0L, LiveFast.settleMs("close_all_apps"))
        assertTrue(AppClose.clearAll("background apps hata do"))
        val s = src("DKAccessibilityScreen.kt")
        assertTrue(s.contains("clearAllById()") && s.contains("findAccessibilityNodeInfosByViewId"))
        assertTrue(s.contains("ERROR_CLEAR:"))
    }
}
