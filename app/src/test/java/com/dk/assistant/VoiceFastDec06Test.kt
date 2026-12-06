package com.dk.assistant

import com.dk.assistant.voice.engine.ExprTags
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 6 दिसंबर 2026 (मालिक): काम "रनिंग" दिखकर नहीं होता, टैग के नाम बोलना, काम से पहले ऑफ़लाइन TTS, "सर्च करो और बताओ" धीमा,
 * WhatsApp वॉइस मैसेज पर पूछना, Live जुड़ा हो तभी Live नोटिफ़िकेशन बोले.
 */
class VoiceFastDec06Test {
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    // ---- काम तुरंत: पक्के caption का इंतज़ार सिर्फ़ खोज पर, "अटका" retry फ़ोन के काम के बीच नहीं ----
    @Test fun fastPath_notBlockedForAppWork() {
        assertFalse(SearchWords.holdForFinal(JSONObject().put("type", "open_app").put("app", "YouTube")))
        assertFalse(SearchWords.holdForFinal(JSONObject().put("type", "close_app")))
        assertFalse(SearchWords.holdForFinal(JSONObject().put("type", "home")))
        assertTrue(SearchWords.holdForFinal(JSONObject().put("type", "youtube_search").put("query", "पवन सिंह")))
        val steps = JSONObject().put("type", "steps").put("steps", JSONArray().put(JSONObject().put("type", "open_app")).put(JSONObject().put("type", "youtube_search")))
        assertTrue(SearchWords.holdForFinal(steps))
        val t = src("GeminiLiveTurnEnd.kt")
        assertTrue(t.contains("val capLive = captionOn()") && t.contains("SearchWords.holdForFinal(q.action)"))
        assertFalse(t.contains("if (unsettled && LiveFast.settleMs(q.action.optString(\"type\")) > 0)"))
    }

    @Test fun stallRetry_neverDuringPhoneWork() {
        val now = 100_000L
        assertTrue(StallRetry.busy(true, false, false, 0L, now))
        assertTrue(StallRetry.busy(false, true, false, 0L, now))
        assertTrue(StallRetry.busy(false, false, true, 0L, now))
        assertTrue(StallRetry.busy(false, false, false, now - 5_000L, now))
        assertFalse(StallRetry.busy(false, false, false, now - StallRetry.BUSY_MS, now))
        assertFalse(StallRetry.busy(false, false, false, 0L, now))
        val t = src("GeminiLiveTurnEnd.kt")
        assertTrue(t.contains("if (phoneBusy(now)) return false"))
    }

    // ---- टैग के नाम कभी न बोले जाएँ ----
    @Test fun spokenTagNames_dropped() {
        assertEquals("नमस्ते सर, कैसे हैं?", ExprTags.dropSpoken("नमस्ते सर, शॉर्ट पॉज़ कैसे हैं?"))
        assertEquals("ठीक है। सुनिए", ExprTags.dropSpoken("ठीक है। लॉन्ग पॉज़ ब्रीथ सुनिए"))
        assertEquals("हाँ जी", ExprTags.dropSpoken("[friendly] हाँ जी"))
        assertEquals("अच्छा बताइए", ExprTags.dropSpoken("अच्छा (softly) बताइए"))
        assertEquals("ok then", ExprTags.dropSpoken("ok short pause then"))
        // दूसरे निशान वैसे ही
        assertEquals("आज [1] का मौसम <3", ExprTags.dropSpoken("आज [1] का मौसम <3"))
        assertEquals("[खुश] हाँ", ExprTags.dropSpoken("[खुश] हाँ"))
        assertEquals("नमस्ते सर, कैसे हैं?", ExprTags.strip("नमस्ते सर, <short pause> शॉर्ट पॉज़ कैसे हैं?"))
        assertTrue(src("voice/engine/SpeechPipeline.kt").contains("ExprTags.dropSpoken(it)"))
    }

    @Test fun liveAudio_getsNoTagRules() {
        val p = "शुरू" + ExprTags.DK_GEMINI + "अंत"
        val l = ExprTags.forLiveAudio(p)
        assertFalse(l.contains("[short pause]") || l.contains("[breath]"))
        assertTrue(l.contains(ExprTags.DK_LIVE.trim()) && l.startsWith("शुरू") && l.endsWith("अंत"))
        val s = ExprTags.forLiveAudio(ExprTags.DK_ST3)
        assertFalse(s.contains("[laugh]") && s.contains("[breath] सिर्फ़"))
        assertTrue(src("GeminiLiveSetup.kt").contains("ExprTags.forLiveAudio(it)"))
    }

    // ---- काम से पहले दूसरी (ऑफ़लाइन) आवाज़ नहीं ----
    @Test fun ack_onlyInSpeakingVoice() {
        val h = src("voice/HeyDk.kt")
        assertTrue(h.contains("fun sameVoicePcm(c: Context, text: String, speakerId: String)"))
        assertTrue(src("GeminiLiveTools.kt").contains("HeyDk.sameVoicePcm(svc, line, speakerId())"))
        assertTrue(src("GeminiLiveTurnEnd.kt").contains("HeyDk.sameVoicePcm(svc, line, speakerId())"))
        assertFalse(src("GeminiLiveTurnEnd.kt").contains("HeyDk.clipPcm(svc, line)"))
    }

    // ---- "सर्च करो और बताओ कौन सा है" = स्क्रीन-रिपोर्ट एजेंट (AI नहीं) ----
    @Test fun screenReport_rules() {
        assertTrue(ScreenReportRules.isTellAsk("बताओ कौन सा है"))
        assertTrue(ScreenReportRules.isTellAsk("मुझे बताओ कौन सा गाना आ रहा है"))
        assertFalse(ScreenReportRules.isTellAsk("पहला वाला चलाओ"))
        assertFalse(ScreenReportRules.isTellAsk("YouTube खोलो"))
        val t = ScreenReportRules.titles(listOf("Search", "Pump Machine Song - 3 minutes, 2 seconds - Go to channel - play video", "1.2M views", "3 days ago",
            "4:12", "Pump Machine Song - 3 minutes", "Pump Machine Remix DJ"), "pump machine")
        assertEquals(listOf("Pump Machine Song", "Pump Machine Remix DJ"), t)
        val n = ScreenReportRules.note("YouTube पर pump machine सर्च", t)
        assertTrue(n.contains("1) Pump Machine Song") && n.contains("2) Pump Machine Remix DJ") && n.contains("Do not call any tool"))
        val q = src("GeminiLiveQueue.kt")
        assertTrue(q.contains("ScreenReportRules.wantsReport(req)) fastReport(pre, req)") && q.contains("ScreenReport.read(svc,"))
    }

    // ---- WhatsApp वॉइस मैसेज बिना पूछे ----
    @Test fun voiceNote_noConfirm() {
        assertTrue(src("WaVoiceNote.kt").contains("Platform.WHATSAPP, ownerAsked = true)"))
        assertTrue(src("agent/android/SocialAgent.kt").contains("(Prefs.waAutoSend(svc) || saidSend)"))
        assertTrue(src("GeminiLiveTools.kt").contains("if (!untrusted && act.trim().lowercase() in com.dk.assistant.agent.social.WaVoiceRules.ACTIONS) return null"))
    }

    // ---- नोटिफ़िकेशन: Live जुड़ा = सिर्फ़ Live; नहीं जुड़ा = ऑफ़लाइन ----
    @Test fun notif_liveOrOffline() {
        assertEquals("DK लाइव चालू - वहीं बताया जाता है", NotifSpeakRules.skipWhy(true, true, false, false, true, false, false, false, false, false))
        assertEquals(null, NotifSpeakRules.skipWhy(true, false, false, false, true, false, false, false, false, false))
        val l = src("DKNotifListener.kt")
        assertTrue(l.contains("if (push && isNew && DKState.live && liveUp)") && l.contains("else if (push && isNew && !liveUp) NotifSpeak.onPosted("))
        val n = src("NotifSpeak.kt")
        assertTrue(n.contains("b(c, NotifSpeakRules.PREF_ON, true)") && n.contains("skipWhy(true, liveUp(), call,"))
    }
}
