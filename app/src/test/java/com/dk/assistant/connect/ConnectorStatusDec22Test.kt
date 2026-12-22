package com.dk.assistant.connect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 22 दिसंबर 2026: कनेक्टर का असली हाल + चैट में जोड़ने का कार्ड + जुड़ने के बाद क्या-क्या कर सकता है */
class ConnectorStatusDec22Test {
    private fun src(name: String) = listOf(File("src/main/java/com/dk/assistant/$name"), File("app/src/main/java/com/dk/assistant/$name"))
        .first { it.exists() }.readText()

    @Test fun statusLineTellsTruthBothWays() {
        val l = ConnectorStatus.line(listOf(
            ConnectorStatus.St("gmail", "Gmail", true, "a@gmail.com"),
            ConnectorStatus.St("drive", "Google Drive", false)))
        assertTrue(l.contains("CONNECTED = gmail (Gmail, a@gmail.com)"))
        assertTrue(l.contains("NOT CONNECTED = drive (Google Drive)"))
        val none = ConnectorStatus.line(listOf(ConnectorStatus.St("gmail", "Gmail", false)))
        assertTrue(none.contains("CONNECTED = none"))
        assertTrue(none.contains("NOT CONNECTED = gmail"))
    }

    @Test fun rulesSayNoGuessAndCard() {
        val r = ConnectorStatus.rules("X")
        assertTrue(r.contains("never guess"))
        assertTrue(r.contains("चैट में भेज रहा हूँ"))
    }

    @Test fun allConnectableListedExceptPhoneAgent() {
        val ids = ConnectorStatus.defs().map { it.id }
        assertTrue(ids.containsAll(listOf("gmail", "drive", "calendar", "contacts", "tasks", "sheets_docs", "youtube", "github", "fb_page", "instagram")))
        assertFalse("fb_personal" in ids)
    }

    @Test fun hindiNamesResolve() {
        assertEquals("gmail", ConnectorStatus.resolve("जीमेल"))
        assertEquals("drive", ConnectorStatus.resolve("गूगल ड्राइव"))
        assertEquals("calendar", ConnectorStatus.resolve("Calendar"))
        assertEquals("youtube", ConnectorStatus.resolve("यूट्यूब"))
    }

    @Test fun decideCardOnlyWhenNotConnected() {
        val (send, msg) = ConnectorStatus.decide("gmail", Catalog.GMAIL, false)
        assertTrue(send); assertTrue(msg.startsWith("CARD SENT") && msg.contains("NOT connected yet"))
        val (send2, msg2) = ConnectorStatus.decide("gmail", Catalog.GMAIL, true, "a@gmail.com")
        assertFalse(send2); assertTrue(msg2.startsWith("ALREADY CONNECTED") && msg2.contains("a@gmail.com"))
        assertFalse(ConnectorStatus.decide("xyz", null, false).first)
        assertFalse(ConnectorStatus.decide("fb_personal", Catalog.FB_PERSONAL, false).first)
    }

    @Test fun abilitiesAfterConnect() {
        val t = ConnectorStatus.doneText(Catalog.GMAIL, "a@gmail.com")
        assertTrue(t.contains("Gmail जुड़ गया (a@gmail.com)"))
        assertTrue(t.contains(Catalog.GMAIL.sub))
        assertTrue(t.contains("send"))
    }

    @Test fun cardMarkerRoundTrip() {
        assertEquals("gmail", ConnectCard.parse(ConnectCard.text("gmail")))
        assertNull(ConnectCard.parse("[DK_CONNECT]nothing"))
        assertNull(ConnectCard.parse("Gmail"))
    }

    @Test fun askedCardFromReply() {
        assertEquals("gmail", ConnectorStatus.askedCard("{\"say\":\"ok\",\"actions\":[{\"type\":\"connect\",\"connector\":\"gmail\"}]}"))
        assertNull(ConnectorStatus.askedCard("{\"type\":\"connector\",\"connector\":\"gmail\"}"))
    }

    @Test fun wired() {
        assertTrue(src("connect/ConnectorAgent.kt").contains("statusBlock(c) +"))
        assertTrue(src("GeminiLiveSetup.kt").contains("ConnectorStatus.liveDeclaration()"))
        assertTrue(ConnectorStatus.LIVE_DESC.length < 60)
        assertTrue(src("GeminiLiveTools.kt").contains("ConnectorStatus.LIVE_TOOL -> withContext(Dispatchers.IO) { com.dk.assistant.connect.ConnectorStatus.liveRun(svc, args) }"))
        assertTrue(src("DKAccessibilityService.kt").contains("ConnectorStatus.TYPE -> com.dk.assistant.connect.ConnectorStatus.offer(this"))
        assertTrue(src("ChatActivity.kt").contains("ConnectCard.parse(m.text)"))
        assertTrue(src("dkai/DkaiScreen.kt").contains("ConnectCard.parse(m.text)"))
        assertTrue(src("ChatActivity.kt").contains("ConnectorStatus.askedCard(full)"))
        val act = src("connect/ConnectorsActivity.kt")
        assertTrue(act.contains("startFromChat(intent?.getStringExtra(EXTRA_CONNECT))"))
        assertTrue(act.contains("ConnectorStatus.announce(this, d, email)"))
        // Live setup की 8000 token सीमा: dk_agent router के पीछे, उसकी एक लाइन में तीनों काम दिखें
        val line = com.dk.assistant.LiveToolSlim.line(ConnectorStatus.liveDeclaration())
        assertTrue(line, line.contains("want=status") && line.contains("connect") && !line.endsWith("…"))
    }
}
