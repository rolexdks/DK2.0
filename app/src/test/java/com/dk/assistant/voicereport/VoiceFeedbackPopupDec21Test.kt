package com.dk.assistant.voicereport

import com.dk.assistant.voicereport.VoiceReportCore.Ask
import com.dk.assistant.voicereport.VoiceReportCore.Offer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 21 दिसंबर 2026 (मालिक): Live कटते ही ऐप में पॉप-अप + चैट कार्ड "फ़ीडबैक भेजें"; ऐप बाहर = notification में सीधा "भेजें" */
class VoiceFeedbackPopupDec21Test {
    private fun src(p: String) = listOf(File("src/main/$p"), File("app/src/main/$p")).first { it.exists() }.readText()
    private fun kt(p: String) = src("java/com/dk/assistant/$p")

    @Test fun autoPickedFromFound() {
        val slow = VoiceReportCore.Problem("slow", "जवाब देर से", "x", "high")
        val drop = VoiceReportCore.Problem("drop", "कटा", "x", "high")
        val picked = VoiceReportCore.autoPicked(listOf(slow, drop))
        assertTrue(picked.containsAll(listOf(VoiceReportCore.CHOICES[1], VoiceReportCore.CHOICES[2])))
        assertTrue(picked.all { it in VoiceReportCore.CHOICES })
    }

    @Test fun offerEveryTalkButNotSpamWhenNoTalk() {
        assertTrue(VoiceReportCore.offerOk(Ask.QUIET, 3, lastAt = 1_000, now = 2_000))          // बात हुई = हर बार
        assertTrue(VoiceReportCore.offerOk(Ask.PROBLEM, 1, lastAt = 1_000, now = 2_000))
        assertFalse(VoiceReportCore.offerOk(Ask.NONE, 0, 0, 2_000))
        assertFalse(VoiceReportCore.offerOk(Ask.PROBLEM, 0, lastAt = 1_000, now = 2_000))       // सिर्फ़ जुड़ नहीं पाया, अभी-अभी बताया
    }

    @Test fun cardLifetime() {
        assertTrue(VoiceReportCore.cardShown(Offer.OPEN, 0, 0, VoiceReportCore.CARD_MS - 1))
        assertFalse(VoiceReportCore.cardShown(Offer.OPEN, 0, 0, VoiceReportCore.CARD_MS + 1))
        assertTrue(VoiceReportCore.cardShown(Offer.SENT, 0, 10, 10 + VoiceReportCore.SENT_SHOW_MS - 1))
        assertFalse(VoiceReportCore.cardShown(Offer.SENT, 0, 10, 10 + VoiceReportCore.SENT_SHOW_MS + 1))
        assertFalse(VoiceReportCore.cardShown(Offer.DISMISSED, 0, 0, 1))
        assertTrue(VoiceReportCore.cardShown(Offer.SENDING, 0, 0, Long.MAX_VALUE))
        assertEquals("फ़ीडबैक भेज दिया ✓ (GitHub issue #12) - शुक्रिया", VoiceReportCore.sentLine(12))
        assertTrue(VoiceReportCore.failLine(null).contains("फिर से"))
    }

    @Test fun wiring() {
        val vr = kt("voicereport/VoiceReport.kt")
        assertTrue(vr.contains("VoiceReportPopup.show(a, s, found)"))
        assertTrue(vr.contains("if (!shown) notify(app, s, found, problem)"))
        assertTrue(vr.contains("VoiceReportReceiver.pending(c, VoiceReportReceiver.SEND)"))
        assertTrue(vr.contains("VoiceReportReceiver.pending(c, VoiceReportReceiver.DISMISS)"))
        assertFalse(vr.contains("api.github.com"))
        val pop = kt("voicereport/VoiceReportPopup.kt")
        assertTrue(pop.contains("setPositiveButton(\"फ़ीडबैक भेजें\")")); assertTrue(pop.contains("setNegativeButton(\"✕ हटाओ\")"))
        assertTrue(src("AndroidManifest.xml").contains(".voicereport.VoiceReportReceiver"))
        assertTrue(kt("DKApp.kt").contains("registerActivityLifecycleCallbacks(com.dk.assistant.voicereport.VoiceReport.tracker)"))
        assertTrue(kt("ChatActivity.kt").contains("VoiceReportCard.sync(this, list, vrCard)"))
        assertTrue(kt("dkai/DkaiScreen.kt").contains("VoiceReportCard.sync(activity, chatList, vrCard)"))
        assertTrue(kt("voicereport/VoiceReportActivity.kt").contains("VoiceReport.markSent(n)"))
    }
}
