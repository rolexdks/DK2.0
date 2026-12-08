package com.dk.assistant

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 8 दिसंबर 2026 (मालिक): "DK कॉल उठा लो" किसी भी भाषा / बोली में = फटाक से उठाओ (मतलब हिंदी में समझो);
 * "काट दो" सुना या गलत सुना = कॉल नहीं कटेगी, सिर्फ़ घंटी चुप.
 */
class CallSilenceDec08Test {
    private fun src(n: String): String {
        val f = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }
        return f.readText()
    }
    private fun answer(s: String) = assertEquals("उठाना था: $s", CallReply.ANSWER, CallReply.parse(s))

    @Test fun bhojpuriPurviAwadhiAnswer() {
        listOf("डीके फोन उठा लऽ", "कॉल उठा ल", "फोन उठाव", "उठा लीं", "डीके कॉल उठा लेहू", "उठाय लेओ", "उठाइ लो", "उठालो",
            "dk call utha la", "phone uthav", "uthawa").forEach { answer(it) }
    }

    @Test fun otherLanguagesAnswer() {
        listOf("फोन उचल", "उचला", "phone uchal", "फोन घे", "call ghe", "phone chakk lo", "upado", "ফোন ধরো", "phone dhoro",
            "ਫ਼ੋਨ ਚੁੱਕ ਲੈ", "ફોન ઉપાડો", "போன் எடு", "ఫోన్ ఎత్తు", "فون اٹھا لو", "pick it up", "take the call", "dk answer it").forEach { answer(it) }
    }

    @Test fun meaningInHindi() {
        assertEquals("डीके फोन उठाओ", CallReply.hindi("डीके फोन उठा लऽ"))
        assertEquals("phone उठाओ", CallReply.hindi("phone uchal"))
        assertEquals("मत उठाओ", CallReply.hindi("उचलू नको"))
        assertEquals("काटो", CallReply.hindi("kaat do"))
    }

    @Test fun negativesNeverAnswer() {
        assertEquals(CallReply.REJECT, CallReply.parse("उचलू नको"))
        assertEquals(CallReply.REJECT, CallReply.parse("mat uthao"))
        assertEquals(CallReply.REJECT, CallReply.parse("फोन मत उठाव"))
        assertEquals(CallReply.REJECT, CallReply.parse("don't pick"))
    }

    @Test fun dontCutButPick() {
        assertEquals(CallReply.ANSWER, CallReply.parse("मत काटो, उठा लो"))
        assertEquals(CallReply.ANSWER, CallReply.instant("काटना मत उठा लो", final = true, dkTalking = false))
        assertNull(CallReply.parse("मत काटो"))
        assertNull(CallReply.instant("मत काटो", final = true, dkTalking = false))
    }

    @Test fun partialDialectAnswerIsInstant() {
        assertEquals(CallReply.ANSWER, CallReply.instant("डीके कॉल उठा लऽ", final = false, dkTalking = false))
        assertEquals(CallReply.ANSWER, CallReply.instant("फोन उचल", final = false, dkTalking = false))
        assertEquals(CallReply.ANSWER, CallReply.instant("डीके फोन उठालो", final = false, dkTalking = true))
        // एलान के बीच नाम ज़रूरी (गूँज) - वैसा ही
        assertNull(CallReply.instant("उठा लऽ", final = false, dkTalking = true))
        // DK की अपनी गूँज कभी नहीं
        assertNull(CallReply.parse("उठाऊँ या काट दूँ"))
    }

    @Test fun silenceActionAndNotes() {
        assertTrue(CallReply.SILENCE in CallReply.ACTIONS)
        val n = CallReply.resultNote(CallReply.REJECT, CallReply.SILENCED)
        assertTrue(n.contains("NOT cut") && n.contains(CallReply.SILENCED_SAY))
        assertFalse(n.contains("was rejected"))
        assertTrue(CallReply.liveNote("राम").contains("silence"))
        assertTrue(CallReply.liveNoteAsked("राम").contains("NOT cut"))
    }

    @Test fun voiceRejectWhileRingingOnlySilences() {
        val svc = src("DKAccessibilityService.kt")
        assertTrue(svc.contains("CallReply.REJECT -> if (ringingOnly()) silenceByVoice(\"Live\") else endCall()"))
        assertTrue(svc.contains("\"end_call\" -> if (ringingOnly() && !a.optBoolean(BY_HAND)) silenceByVoice(\"कमांड\") else endCall()"))
        assertTrue(svc.contains("if (ringingOnly()) { silenceByVoice(\"कॉल कमांड\"); return CallReply.SILENCED_SAY }"))
        val calls = src("DKAccessibilityCalls.kt")
        assertTrue(calls.contains("cut -> { silenceAndSay(); false }"))
        assertTrue(calls.contains("has(\"मत उठा\", \"नहीं उठा\", \"ना उठा\") -> { silenceAndSay(); false }"))
        assertFalse(calls.contains("cut -> { hushForCall(); agent.runQuick"))
        val ear = src("CallEar.kt")
        assertTrue(ear.contains("svc.silenceAndSay()"))
        assertFalse(ear.contains("\"type\", \"end_call\""))
        assertTrue(src("CallManager.kt").contains("fun silenceRinger()"))
    }

    // 8 दिसंबर 2026 (मालिक, बाद में): "घंटी थोड़ी चुप" = धीमी, पूरी चुप नहीं; और सिर्फ़ यूज़र की असली बात पर (शोर / गूँज पर नहीं)
    @Test fun ringerQuietsWhenUserSpeaks() {
        val ear = src("CallEar.kt")
        assertTrue(ear.contains("if (!quieted && CallEarRules.duck(text, talking, names)) { quieted = true; svc.calls.quietRinger() }"))
        assertFalse(ear.contains("quietRinger(force = true)"))
        val cap = src("GeminiLiveCaption.kt")
        assertTrue(cap.contains("CallReply.userSpoke(t, Prefs.wakeWords(svc))) svc.calls.quietRinger()"))
        assertFalse(cap.contains("quietRinger(force = true)"))
        val calls = src("DKAccessibilityCalls.kt")
        assertTrue(calls.contains("if (ringingOnly()) calls.quietRinger()"))
        assertFalse(calls.contains("if (ringingOnly()) calls.quietRinger(force = true)"))
    }

    @Test fun answerAfterSilenceNotBlocked() {
        assertTrue(src("GeminiLiveTools.kt").contains("val silencedThenAnswer = d == CallReply.REJECT && a != CallReply.REJECT"))
    }
}
