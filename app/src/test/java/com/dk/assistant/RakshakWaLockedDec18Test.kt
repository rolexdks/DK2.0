package com.dk.assistant

import com.dk.assistant.rakshak.RakshakRules
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 18 दिसंबर 2026 (मालिक): रक्षक - WhatsApp पर HELP, SMS न जाए तो WhatsApp, लॉक हो तो खोलकर भेजो और फिर लॉक, बीच में पॉपअप नहीं */
class RakshakWaLockedDec18Test {
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    @Test fun waSender_fromJidTitleGroup() {
        assertEquals("919876543210", RakshakRules.waSender("Ramesh", null, "919876543210@s.whatsapp.net"))
        assertEquals("919876543210", RakshakRules.waSender("Ramesh", "0|com.whatsapp|1|919876543210@s.whatsapp.net|10109"))
        assertEquals("919876543210", RakshakRules.waSender("+91 98765 43210"))
        assertEquals("", RakshakRules.waSender("Ramesh"))
        assertEquals("", RakshakRules.waSender("+91 98765 43210", "1203630@g.us"))      // ग्रुप नहीं
        assertEquals("wa:Ramesh", RakshakRules.waId("", " Ramesh "))
        assertEquals("919876543210", RakshakRules.waId("919876543210", "Ramesh"))
        assertTrue(RakshakRules.waOnly("wa:Ramesh") && !RakshakRules.waOnly("9876543210"))
        assertTrue(RakshakRules.isWa("com.whatsapp") && RakshakRules.isWa("com.whatsapp.w4b") && !RakshakRules.isWa("com.google.android.apps.messaging"))
    }

    @Test fun senders_waOnlyNotDuplicated() {
        var l = RakshakRules.addSender(emptyList(), "wa:Ramesh")
        l = RakshakRules.addSender(l, "wa:ramesh")
        assertEquals(1, l.size)
        assertTrue(RakshakRules.sameId("wa:Ramesh", "WA:RAMESH") && RakshakRules.sameId("+919876543210", "9876543210"))
        assertFalse(RakshakRules.sameId("wa:Ramesh", "9876543210"))
    }

    @Test fun waOpen_whenSmsFailsOrFirst() {
        // पहली बार: SMS गया हो तब भी WhatsApp (मालिक: "WhatsApp पर लोकेशन चले जाना चाहिए")
        assertTrue(RakshakRules.waOpen(0, true, false, true, true, true, true))
        // अपडेट: 19 दिसंबर 2026 (मालिक ने बदला) - हर अपडेट SMS + WhatsApp दोनों; SMS गया हो तब भी WhatsApp
        assertTrue(RakshakRules.waOpen(2, true, false, true, true, true, true))
        assertTrue(RakshakRules.waOpen(2, false, false, true, true, true, true))
        assertTrue(RakshakRules.waOpen(2, null, false, true, true, true, true))
        // notification से जा चुका / इंटरनेट नहीं / नंबर नहीं = नहीं
        assertFalse(RakshakRules.waOpen(0, false, true, true, true, true, true))
        assertFalse(RakshakRules.waOpen(0, false, false, false, true, true, true))
        assertFalse(RakshakRules.waOpen(0, false, false, true, true, true, false))
    }

    @Test fun unlockPlan_andOpenWindow() {
        assertEquals(RakshakRules.Unlock.OPEN, RakshakRules.unlockPlan(false, true, false))
        assertEquals(RakshakRules.Unlock.SELF, RakshakRules.unlockPlan(true, false, false))   // swipe ताला
        assertEquals(RakshakRules.Unlock.SELF, RakshakRules.unlockPlan(true, true, true))     // PIN सेव
        assertEquals(RakshakRules.Unlock.WAIT, RakshakRules.unlockPlan(true, true, false))
        assertTrue(RakshakRules.OPEN_MAX_MS in 5_000L..20_000L)
        assertTrue(RakshakRules.allowedWhileOpen("com.whatsapp", "com.dk.assistant"))
        assertTrue(RakshakRules.allowedWhileOpen("com.android.systemui", "com.dk.assistant"))
        assertFalse(RakshakRules.allowedWhileOpen("com.android.settings", "com.dk.assistant"))
        assertFalse(RakshakRules.allowedWhileOpen("com.google.android.youtube", "com.dk.assistant"))
    }

    @Test fun wired_noPopupWhileSending_relock_smsResult() {
        val r = src("rakshak/Rakshak.kt")
        val w = src("rakshak/RakshakWa.kt")
        val a = src("rakshak/RakshakActivity.kt")
        // WhatsApp पहले सिर्फ़ खुले फ़ोन पर था - अब नहीं
        assertFalse(r.contains("&& !locked(c)) whatsapp("))
        assertTrue(r.contains("DKNotifListener.reply(c, k, msg)") && r.contains("RakshakWa.smsSent(") && r.contains("RakshakWa.send("))
        // भेजते समय: लाल स्क्रीन, स्क्रीन-बंद receiver, पावर-मेनू वाला BACK - तीनों चुप
        assertTrue(a.contains("Rakshak.sending) return"))
        assertTrue(r.contains("if (active && !sending) RakshakActivity.show(c)"))
        assertTrue(r.contains("if (!active || sending ||"))
        assertTrue(w.contains("Rakshak.sending = true") && w.contains("Rakshak.sending = false"))
        assertTrue(w.contains("GLOBAL_ACTION_LOCK_SCREEN") && w.contains("RakshakActivity.closeAll()"))
        assertTrue(w.contains("sendMultipartTextMessage(to, null, parts, sent, null)"))
        assertTrue(w.contains("ACTION_USER_PRESENT"))
        assertTrue(src("DKNotifListener.kt").contains("rakshak.Rakshak.onWhatsApp("))
    }
}
