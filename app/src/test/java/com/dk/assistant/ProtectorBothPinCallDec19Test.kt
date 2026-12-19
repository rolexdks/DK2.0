package com.dk.assistant

import com.dk.assistant.rakshak.ProtectorRules
import com.dk.assistant.rakshak.ProtectorRules.Cmd
import com.dk.assistant.rakshak.RakshakRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 19 दिसंबर 2026 (मालिक, सुधार 2): किसी भी अनजान नंबर से कोड = उसी नंबर पर SMS + WhatsApp; लॉक + काली स्क्रीन पर बस पिन का
 * खाना; कॉल सिर्फ़ उठाना/बात, कॉल की स्क्रीन से हटे = फिर काली; HELP भेजने वाले नंबर से पिन बिना "STOP DK" = बंद.
 */
class ProtectorBothPinCallDec19Test {
    private fun src(p: String): String =
        listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map { File(it) }.first { it.exists() }.readText()

    @Test fun stopWithoutPin_onlyFromHelpSender() {
        val none = ProtectorRules.parse("STOP DK")
        assertEquals(Cmd.None, none)
        assertEquals(Cmd.Stop(""), ProtectorRules.stopFromHelper(none, "STOP DK", ProtectorRules.DEFAULT_STOP, true))
        assertEquals(Cmd.Stop(""), ProtectorRules.stopFromHelper(none, " stop-dk! ", ProtectorRules.DEFAULT_STOP, true))
        // दूसरा नंबर (HELP नहीं भेजा) = कुछ नहीं
        assertEquals(Cmd.None, ProtectorRules.stopFromHelper(none, "STOP DK", ProtectorRules.DEFAULT_STOP, false))
        // आम बातचीत नहीं गिनती
        assertEquals(Cmd.None, ProtectorRules.stopFromHelper(none, "stop dk kaise karte hai", ProtectorRules.DEFAULT_STOP, true))
        // पिन वाला STOP पहले जैसा, हर नंबर से
        assertEquals(Cmd.Stop("1234"), ProtectorRules.stopFromHelper(ProtectorRules.parse("STOP DK 1234"), "STOP DK 1234", ProtectorRules.DEFAULT_STOP, false))
        assertTrue(ProtectorRules.helperStop(Cmd.Stop("")))
        assertFalse(ProtectorRules.helperStop(Cmd.Stop("1234")) || ProtectorRules.helperStop(Cmd.Help("")))
    }

    @Test fun anyUnknownSender_alwaysGetsReply() {
        val trusted = listOf("9000000001", "9000000002", "9000000003", "9000000004", "9000000005")
        var l = ProtectorRules.withTrusted(ProtectorRules.withSender(emptyList(), "9876500000", trusted), trusted, "")
        // नया अनजान नंबर - 5 भरोसेमंद नंबर होने पर भी जुड़ता है (पहले सूची भरी = कोई जवाब नहीं)
        l = ProtectorRules.withSender(l, "+91 98111 22222", trusted)
        assertTrue(l.any { RakshakRules.same(it, "9811122222") })
        assertTrue(trusted.all { t -> l.any { RakshakRules.same(it, t) } })
        // वही नंबर दोबारा = दोहराव नहीं
        assertEquals(l.size, ProtectorRules.withSender(l, "09811122222", trusted).size)
        // अनजान भेजने वालों की सीमा अब भी (बिल / spam)
        var m = emptyList<String>()
        (1..RakshakRules.MAX_SENDERS + 3).forEach { m = ProtectorRules.withSender(m, "98765000%02d".format(it), trusted) }
        assertEquals(RakshakRules.MAX_SENDERS, m.size)
        // अपना सिम नंबर भरोसेमंद में हो तो नहीं जुड़ता
        assertFalse(ProtectorRules.withTrusted(emptyList(), listOf("9000000001"), "+919000000001").isNotEmpty())
    }

    @Test fun callOnlyAnswerAndTalk_thenBlackAgain() {
        val own = "com.dk.assistant"
        assertFalse(ProtectorRules.coverDuringCall(1, "com.android.launcher3", own))         // घंटी = उठाने दो
        assertFalse(ProtectorRules.coverDuringCall(2, "com.google.android.dialer", own))
        assertFalse(ProtectorRules.coverDuringCall(2, "com.samsung.android.incallui", own))
        assertFalse(ProtectorRules.coverDuringCall(2, "com.android.incallui", own))
        assertFalse(ProtectorRules.coverDuringCall(2, own, own))
        assertTrue(ProtectorRules.coverDuringCall(2, "com.android.launcher3", own))          // कॉल से हटकर होम = काली
        assertTrue(ProtectorRules.coverDuringCall(2, "com.whatsapp", own))
        assertTrue(ProtectorRules.coverDuringCall(2, "com.android.systemui", own))
        assertTrue(ProtectorRules.callEnded(true, false))
        assertFalse(ProtectorRules.callEnded(false, false) || ProtectorRules.callEnded(true, true))
    }

    @Test fun everyUpdate_smsAndWhatsApp() {
        listOf(1, 2, 5).forEach { n -> listOf(true, false, null).forEach { sms -> assertTrue(RakshakRules.waOpen(n, sms, false, true, true, true, true)) } }
        assertFalse(RakshakRules.waOpen(3, true, true, true, true, true, true))       // notification से जा चुका = दोबारा नहीं
        assertFalse(RakshakRules.waOpen(3, true, false, false, true, true, true))     // इंटरनेट नहीं
    }

    @Test fun premiumPinBox_threeWrongThenTenThenTwentyMinutes() {
        var s = ProtectorRules.ScreenLock()
        val t0 = 1_000_000L
        s = ProtectorRules.screenWrong(s, t0); s = ProtectorRules.screenWrong(s, t0)
        assertFalse(ProtectorRules.screenLocked(s, t0)); assertEquals(2, s.wrong)
        s = ProtectorRules.screenWrong(s, t0)                                             // तीसरी बार = 10 मिनट
        assertTrue(ProtectorRules.screenLocked(s, t0 + 9 * 60_000L))
        assertFalse(ProtectorRules.screenLocked(s, t0 + 10 * 60_000L))
        assertEquals("10:00", ProtectorRules.screenLeft(s, t0))
        assertEquals(s, ProtectorRules.screenWrong(s, t0 + 1_000L))                        // रोक के बीच गिनती नहीं बढ़ती
        val t1 = t0 + 11 * 60_000L
        repeat(3) { s = ProtectorRules.screenWrong(s, t1) }                                 // फिर 3 बार = 20 मिनट
        assertTrue(ProtectorRules.screenLocked(s, t1 + 19 * 60_000L))
        assertFalse(ProtectorRules.screenLocked(s, t1 + 20 * 60_000L))
        // खाने: पिन की लंबाई जितने, पता नहीं = 4
        assertEquals(4, ProtectorRules.cells(0)); assertEquals(6, ProtectorRules.cells(6)); assertEquals(4, ProtectorRules.cells(4))
        assertTrue(ProtectorRules.judgeNow(4, 4)); assertFalse(ProtectorRules.judgeNow(3, 4))
        assertFalse(ProtectorRules.judgeNow(4, 0)); assertTrue(ProtectorRules.judgeNow(RakshakRules.PIN_MAX, 0))
    }

    @Test fun premiumPinBox_wired() {
        val a = src("rakshak/RakshakActivity.kt")
        assertTrue(a.contains("\"सीक्रेट पिन\"") && a.contains("ProtectorRules.cells(pinLen)"))
        assertTrue(a.contains("Rakshak.screenWrong(this@RakshakActivity)") && a.contains("ProtectorRules.screenLocked(lk, now)"))
        // खोलें का बटन शुरू में छिपा, सही पिन पर ही दिखे
        assertTrue(a.contains("open.visibility = android.view.View.VISIBLE") && a.contains("if (ok) {"))
        val r = src("rakshak/Rakshak.kt")
        assertTrue(r.contains("putString(K_PIN_LEN, pin.length.toString())") && r.contains("putString(K_SCREEN_LOCK, \"\")"))
    }

    @Test fun wiredIn() {
        val r = src("rakshak/Rakshak.kt")
        assertTrue(r.contains("ProtectorRules.stopFromHelper(it, body, stopWord(app), isHelper(app, from))"))
        assertTrue(r.contains("ProtectorRules.helperStop(cmd)") && r.contains("addHelper(app, from)"))
        assertTrue(r.contains("ProtectorRules.withSender(senders(app), from, trusted(app))"))
        assertTrue(r.contains("contactNumber(app, title)"))
        assertTrue(r.contains("guardCall(c)") && r.contains("ProtectorRules.callEnded(wasInCall, false)"))
        assertTrue(r.contains("RakshakActivity.show(c, overCall = true)") && r.contains("RakshakActivity.show(svc, overCall = true)"))
        val a = src("rakshak/RakshakActivity.kt")
        assertTrue(a.contains("black.addView(pinBox"))                                     // पिन का खाना हमेशा दिखे
        assertTrue(a.contains("if (!overCall && Rakshak.inCall(c)) return"))
    }
}

/** 19 दिसंबर 2026 (मालिक, सुधार 4): होम / बैक / notification से काली स्क्रीन न हटे; ग़लत पिन = फिर लॉक; सिर्फ़ 5 मिनट बजे */
class ProtectorHardLockRing5Dec19Test {
    private fun src(p: String): String =
        listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map { File(it) }.first { it.exists() }.readText()

    @Test fun ringsFiveMinutesPerHelp() {
        val t = 5_000_000L
        val until = ProtectorRules.ringUntil(t)
        assertEquals(5 * 60_000L, ProtectorRules.RING_MS)
        assertTrue(ProtectorRules.ringing(t + 4 * 60_000L, until))
        assertFalse(ProtectorRules.ringing(t + 5 * 60_000L, until))
        // फिर HELP = फिर 5 मिनट
        val again = ProtectorRules.ringUntil(t + 30 * 60_000L)
        assertTrue(ProtectorRules.ringing(t + 33 * 60_000L, again))
        assertFalse(ProtectorRules.ringing(1L, 0L))
    }

    @Test fun ownKeypad() {
        assertEquals(12, ProtectorRules.KEYS.size)
        assertEquals("12", ProtectorRules.press("1", "2", 4))
        assertEquals("1234", ProtectorRules.press("1234", "5", 4))           // ज़्यादा नहीं
        assertEquals("12", ProtectorRules.press("123", ProtectorRules.KEY_DEL, 4))
        assertEquals("", ProtectorRules.press("", ProtectorRules.KEY_DEL, 4))
        assertEquals("1", ProtectorRules.press("1", "", 4))
    }

    @Test fun wiredIn() {
        val o = src("rakshak/RakshakOverlay.kt")
        assertTrue(o.contains("TYPE_ACCESSIBILITY_OVERLAY") && o.contains("KeyEvent.KEYCODE_BACK") && o.contains("KeyEvent.KEYCODE_APP_SWITCH"))
        assertTrue(o.contains("Rakshak.lockNow(app)") && o.contains("Rakshak.screenWrong(app)") && o.contains("Rakshak.stop(app, typed)"))
        assertFalse(o.contains("FLAG_KEEP_SCREEN_ON"))                        // स्क्रीन आम लॉक की तरह बंद हो सके
        val a = src("rakshak/RakshakActivity.kt")
        assertTrue(a.contains("if (RakshakOverlay.show(c)) { closeAll(); return }"))
        val r = src("rakshak/Rakshak.kt")
        assertTrue(r.contains("ringUntil = ProtectorRules.ringUntil(System.currentTimeMillis())"))
        assertTrue(r.contains("ProtectorRules.ringing(System.currentTimeMillis(), ringUntil)") && r.contains("quiet(st)"))
        assertTrue(r.contains("RakshakOverlay.close()") && r.contains("RakshakOverlay.hideForCall()") && r.contains("RakshakOverlay.passThrough(v)"))
    }
}
