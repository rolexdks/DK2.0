package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 9 दिसंबर 2026 (मालिक): "चुप रहो" = आवाज़ तुरंत बंद, कोई जवाब नहीं, फिर वेक वर्ड */
class HushCmdDec9Test {
    private val wake = listOf("डीके", "दीके", "डी के", "dk", "d k")

    @Test fun hindiHushWords() {
        for (t in listOf("चुप", "चुप रहो", "चुप हो जाओ", "DK चुप रहो", "डीके चुप हो जाओ।", "अरे यार चुप करो", "बस चुप",
            "एकदम चुप", "चुप रहिए", "खामोश", "बोलना बंद करो", "मत बोलो", "अब चुप", "चुप बैठो")) assertTrue(t, HushCmd.match(t, wake))
    }

    @Test fun hinglishEnglishUrdu() {
        for (t in listOf("chup", "chup raho", "dk chup ho jao", "shut up", "DK shut up", "be quiet", "please be quiet", "stop talking",
            "mat bolo", "bolna band karo", "چپ", "چپ رہو", "خاموش")) assertTrue(t, HushCmd.match(t, wake))
    }

    @Test fun oppositeMeaningIsNotHush() {
        for (t in listOf("चुप मत रहो", "मत चुप होना", "चुप नहीं रहना", "chup mat raho", "don't be quiet", "dont stop talking")) {
            assertFalse(t, HushCmd.match(t, wake))
        }
    }

    @Test fun sideTalkModeStaysOld() {
        // पुराना फ़ीचर: "थोड़ी देर चुप रहो" = सुनती रहो (जवाब सिर्फ़ नाम पर) - यह परत Live बंद न करे
        for (t in listOf("थोड़ी देर चुप रहो", "चुपचाप सुनो", "चुप होकर सुनो")) assertFalse(t, HushCmd.match(t, wake))
        assertEquals(true, SideTalk.parse("थोड़ी देर चुप रहो"))
    }

    @Test fun otherPeopleAndLongSentencesNot() {
        for (t in listOf("बच्चे को चुप कराओ", "उसे चुप करवाओ", "वह चुप क्यों है बताओ", "चुपके से मैसेज भेज दो",
            "मेरा दोस्त कल बहुत देर तक चुप बैठा रहा था और कुछ नहीं बोला", "बस का टाइम बताओ", "मौसम बताओ")) {
            assertFalse(t, HushCmd.match(t, wake))
        }
    }

    @Test fun stopWordsStayWithOldBargeIn() {
        // "रुको" / "stop" = पुराना रास्ता (DK रुककर सुनता है, Live बंद नहीं)
        for (t in listOf("रुको", "stop", "रुक जाओ", "बंद करो")) assertFalse(t, HushCmd.match(t, wake))
        assertTrue(LiveStop.isStop("चुप रहो"))
    }

    @Test fun customWakeWordIsFiller() {
        assertTrue(HushCmd.match("जार्विस चुप रहो", listOf("जार्विस")))
        assertFalse(HushCmd.match("जार्विस चुप रहो", wake))
    }

    @Test fun ownEchoIsNotACommand() {
        assertFalse(HushCmd.act("चुप रहो", wake, dkNear = true, echo = true))
        assertTrue(HushCmd.act("चुप रहो", wake, dkNear = true, echo = false))
        assertTrue(HushCmd.act("चुप रहो", wake, dkNear = false, echo = false))
    }

    @Test fun onceAcrossCaptionAndLiveText() {
        assertTrue(HushCmd.fresh(0L, 10_000L))
        assertFalse(HushCmd.fresh(10_000L, 11_000L))
        assertTrue(HushCmd.fresh(10_000L, 10_000L + HushCmd.ONCE_MS))
    }

    @Test fun noReplyWhenLiveCloses() {
        // बोलकर "माइक बंद" = "ठीक है बॉस।"; चुप कराया = कुछ नहीं
        assertNull(MicOffSay.line(HushCmd.why("चुप रहो")))
        assertEquals(MicOffSay.SAY, MicOffSay.line("user ने कहा: माइक बंद करो"))
    }

    @Test fun wiredIntoEveryInputAndQuietStop() {
        val dir = File("src/main/java/com/dk/assistant").let { if (it.exists()) it else File("app/src/main/java/com/dk/assistant") }
        val cap = File(dir, "GeminiLiveCaption.kt").readText()
        val srv = File(dir, "GeminiLiveServer.kt").readText()
        val hush = File(dir, "GeminiLiveHush.kt").readText()
        val agent = File(dir, "AgentRunner.kt").readText()
        assertTrue(cap.contains("if (hushCheck(t,"))
        assertTrue(srv.contains("hushCheck(u, \"Live का लिखा\")"))
        assertTrue(srv.contains("\"Live का अधूरा लिखा\""))
        assertTrue(hush.contains("flushPlayback()"))
        assertTrue(hush.contains("svc.speaker.stop()"))
        assertTrue(hush.contains("muteTurn = true"))
        assertTrue(hush.contains("stopLive(HushCmd.why(t), quiet = true)"))
        val i = agent.indexOf("HushCmd.match(goal")
        assertTrue(i > 0 && i < agent.indexOf("DKState.reply(\"ठीक है।\")"))
    }
}
