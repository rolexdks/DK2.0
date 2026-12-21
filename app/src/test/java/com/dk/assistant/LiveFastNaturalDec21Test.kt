package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 21 दिसंबर 2026 (मालिक): प्रीमियम लाइसेंस वाले फ़ोन में (1) आम सवाल पर भी Thinking + देरी, (2) एक ही बात दोबारा,
 * (3) बोली ज़्यादा नेचुरल / देहाती / हमदर्द. यहाँ तीनों की pure जाँच + जुड़ाव.
 */
class LiveFastNaturalDec21Test {
    private fun src(name: String) = listOf(File("src/main/java/com/dk/assistant/$name"), File("app/src/main/java/com/dk/assistant/$name"))
        .first { it.exists() }.readText()

    @Test fun normalQuestions_noDeepThink() {
        for (q in listOf("आज खाने में क्या बनाऊँ", "मुझे एक छोटी सी कहानी सुनाओ ना", "दिल्ली से आगरा कितनी दूर है", "ये गाना किसने गाया है",
                "अंतरिक्ष के बारे में बताओ", "नासिक का सबसे प्रसिद्ध मंदिर कौन सा है", "तुम क्या कर रही हो अभी", "ये क्यों हुआ",
                "मेरा मन आज बहुत उदास है क्या करूँ", "what is the capital of india"))
            assertTrue(q, LiveTextBrain.casual(q))
    }

    @Test fun reallyHard_stillDeepThink() {
        for (q in listOf("245 * 37 कितना होगा", "iPhone और Samsung में क्या अंतर है", "मेरे लिए 3 महीने का पढ़ाई का प्लान बनाओ",
                "write code for binary search in kotlin", "बारिश क्यों होती है और बादल कैसे बनते हैं पूरा समझाओ मुझे",
                "ये पहेली हल करो", "step by step solve this equation"))
            assertFalse(q, LiveTextBrain.casual(q))
        assertTrue(LiveTextBrain.hard("compare these two phones"))
        assertFalse(LiveTextBrain.hard("planet earth ke baare mein batao"))
        assertTrue(src("GeminiLiveSetup.kt").contains("Default = no deep_think."))
    }

    @Test fun shownMode_speakingRightAfterUser_thinkingOnlyForRealWork() {
        val t0 = 1_000_000L
        // बात खत्म, कोई काम नहीं = तुरंत Speaking; देर तक कुछ न आए = Listening
        assertEquals(Mode.SPEAKING, LiveShownMode.shown(Mode.THINKING, live = true, working = false, since = t0, now = t0 + 50))
        assertEquals(Mode.LISTENING, LiveShownMode.shown(Mode.THINKING, true, false, t0, t0 + LiveShownMode.SPEAK_AHEAD_MS + 1))
        // छोटा काम = Thinking नहीं झलकता; लंबा काम = असली Thinking
        assertEquals(Mode.SPEAKING, LiveShownMode.shown(Mode.THINKING, true, true, t0, t0 + 300))
        assertEquals(Mode.THINKING, LiveShownMode.shown(Mode.THINKING, true, true, t0, t0 + LiveShownMode.WORK_SHOW_MS + 1))
        // Live के बाहर / दूसरी हालत = जैसा था
        assertEquals(Mode.THINKING, LiveShownMode.shown(Mode.THINKING, false, false, t0, t0))
        for (m in listOf(Mode.LISTENING, Mode.SPEAKING, Mode.WORKING, Mode.IDLE)) assertEquals(m, LiveShownMode.shown(m, true, false, t0, t0))
        assertTrue(src("DKState.kt").contains("LiveShownMode.shown(mode, live"))
    }

    @Test fun keyLine_onlyFreeUsers_oncePerDay() {
        val now = 10L * 24 * 60 * 60_000
        assertTrue(LiveDkServer.askKeyDue(true, "free", 0L, now))
        assertTrue(LiveDkServer.askKeyDue(true, "", 0L, now))
        // लाइसेंस वाले (प्रीमियम / बेसिक) से key कभी नहीं माँगते
        assertFalse(LiveDkServer.askKeyDue(true, "premium", 0L, now))
        assertFalse(LiveDkServer.askKeyDue(true, "basic", 0L, now))
        // अपनी key हो = नहीं; आज पूछ चुके = दोबारा जुड़ने पर फिर नहीं (यही दोहराव था)
        assertFalse(LiveDkServer.askKeyDue(false, "free", 0L, now))
        assertFalse(LiveDkServer.askKeyDue(true, "free", now - 60_000, now))
        assertTrue(LiveDkServer.askKeyDue(true, "free", now - LiveDkServer.ASK_KEY_GAP_MS, now))
        assertTrue(src("GeminiLive.kt").contains("LiveDkServer.takeAskKey(svc, true)"))
        assertEquals("premium", com.dk.assistant.backend.BackendWire.liveTicket(
            "{\"token\":\"t\",\"ws_url\":\"wss://generativelanguage.googleapis.com/ws/x\",\"expires_at\":5,\"level\":\"premium\"}").level)
    }

    @Test fun sameSentenceInOneReply_spokenOnce() {
        assertEquals(LiveRepeat.sentenceKey("अरे, आज मौसम बहुत अच्छा है।"), LiveRepeat.sentenceKey("अरे आज मौसम बहुत अच्छा है"))
        assertEquals("", LiveRepeat.sentenceKey("हाँ जी, अच्छा।"))       // छोटे टुकड़े कभी नहीं रुकते
        val p = src("voice/engine/SpeechPipeline.kt")
        assertTrue(p.contains("LiveRepeat.sentenceKey(text)") && p.contains("turnSaid.clear()"))
    }

    @Test fun desiBoli_noBookishWords() {
        assertEquals("ज़रा मेरी मदद करो, ये दिक्कत अभी ठीक करनी है", DehatiBoli.plain("कृपया मेरी सहायता करो, ये समस्या वर्तमान में ठीक करनी है"))
        assertEquals("अगर टाइम हो तो शुक्रिया बोल देना", DehatiBoli.plain("यदि टाइम हो तो धन्यवाद बोल देना"))
        // पूरे शब्द ही बदलते हैं; उत्तर प्रदेश (दिशा) और लंबे शब्द नहीं छूते
        assertEquals("उत्तर प्रदेश में चिंताजनक हालत", DehatiBoli.plain("उत्तर प्रदेश में चिंताजनक हालत"))
        assertTrue(DehatiBoli.RULE.contains("ZERO bookish") && DehatiBoli.RULE.contains("Say each thing ONCE"))
        assertTrue(DehatiBoli.RULE.contains("smile") && DehatiBoli.RULE.contains("sad") && DehatiBoli.RULE.contains("breath"))
        assertTrue(src("GeminiLiveSetup.kt").contains("DehatiBoli.note(svc)"))
        assertTrue(src("voice/engine/SpeechPipeline.kt").contains("DehatiBoli.plain(it)"))
    }
}
