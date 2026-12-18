package com.dk.assistant

import com.dk.assistant.autoreply.AutoReplyCore
import com.dk.assistant.autoreply.SmartReply
import com.dk.assistant.rakshak.RakshakRules
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 18 दिसंबर 2026 (मालिक): DK रक्षक (Find My DK) + auto-reply उसी भाषा में + Live "बात खत्म" का धैर्य / लाइव टेस्ट / धीमे नेट की लाइन */
class RakshakSmartLiveDec18Test {
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()
    private fun manifest() = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }.readText()

    // ---------------- DK रक्षक ----------------
    @Test fun rakshak_triggerOnlyOnHelp() {
        assertTrue(RakshakRules.isTrigger("HELP"))
        assertTrue(RakshakRules.isTrigger("help!"))
        assertTrue(RakshakRules.isTrigger("हेल्प"))
        assertTrue(RakshakRules.isTrigger("मदद"))
        assertFalse(RakshakRules.isTrigger("please help me with homework"))
        assertFalse(RakshakRules.isTrigger("hello"))
        assertFalse(RakshakRules.isTrigger(""))
        // कोड-शब्द
        assertTrue(RakshakRules.isTrigger("help tiger", "tiger"))
        assertTrue(RakshakRules.isTrigger("Tiger HELP", "tiger"))
        assertFalse(RakshakRules.isTrigger("help", "tiger"))
        assertFalse(RakshakRules.isTrigger("help lion", "tiger"))
        assertEquals("HELP", RakshakRules.triggerText(""))
        assertEquals("HELP tiger", RakshakRules.triggerText(" Tiger "))
    }

    @Test fun rakshak_numbersPinIntervals() {
        assertTrue(RakshakRules.same("+91 98765 43210", "09876543210"))
        assertFalse(RakshakRules.same("", ""))
        assertEquals("919876543210", RakshakRules.waNumber("9876543210"))
        assertEquals("919876543210", RakshakRules.waNumber("09876543210"))
        assertTrue(RakshakRules.simOk("98765 43210"))
        assertFalse(RakshakRules.simOk("12345"))
        assertTrue(RakshakRules.replyable("+919876543210"))
        assertFalse(RakshakRules.replyable("AX-HDFCBK"))
        assertFalse(RakshakRules.replyable("56767"))
        assertTrue(RakshakRules.pinOk("1234") && RakshakRules.pinOk("12345678"))
        assertFalse(RakshakRules.pinOk("123") || RakshakRules.pinOk("123456789") || RakshakRules.pinOk("12a4"))
        assertEquals(listOf(2, 3, 5, 10), RakshakRules.INTERVALS)
        assertEquals(5, RakshakRules.interval(7))
        assertEquals(2, RakshakRules.interval(2))
        assertEquals(1_000L + 3 * 60_000L, RakshakRules.nextAt(1_000L, 3))
        assertTrue(RakshakRules.replyNow(0, 5))
        assertFalse(RakshakRules.replyNow(1_000, 1_000 + RakshakRules.SAME_SENDER_GAP_MS - 1))
    }

    @Test fun rakshak_messageSendersMissing() {
        val m = RakshakRules.message(21.1, 77.0, 8f, true, 54, "18 Dec, 10:00 AM", 0)
        assertTrue(m.contains("https://maps.google.com/?q=21.100000,77.000000"))
        assertTrue(m.contains("GPS") && m.contains("54%"))
        assertTrue(RakshakRules.message(null, null, -1f, false, -1, "", 2).contains("#2"))
        var l = RakshakRules.addSender(emptyList(), "+919876543210")
        l = RakshakRules.addSender(l, "9876543210")
        assertEquals(1, l.size)
        repeat(10) { l = RakshakRules.addSender(l, "98765432${10 + it}") }
        assertEquals(RakshakRules.MAX_SENDERS, l.size)
        assertTrue(RakshakRules.say("Dk").contains("Dk") && RakshakRules.say("").contains("आपका नहीं"))
        assertTrue(RakshakRules.missing(true, true, true, true, true).isEmpty())
        assertEquals(5, RakshakRules.missing(false, false, false, false, false).size)
        assertTrue(RakshakRules.whatsapp(true, true, true))
        assertFalse(RakshakRules.whatsapp(false, true, true))
    }

    @Test fun rakshak_wiredSafely() {
        val m = manifest()
        assertTrue(m.contains("android.permission.RECEIVE_SMS"))
        assertTrue(m.contains(".rakshak.RakshakSmsReceiver") && m.contains("android.permission.BROADCAST_SMS"))
        assertTrue(m.contains(".rakshak.RakshakActivity") && m.contains(".rakshak.RakshakBoot"))
        val a = src("rakshak/RakshakActivity.kt")
        assertTrue(a.contains("UiFit.tablet") && a.contains("KEYCODE_VOLUME_DOWN") && a.contains("Rakshak.stop("))
        val r = src("rakshak/Rakshak.kt")
        assertTrue(r.contains("AppLockRules.seal") && r.contains("AppLockRules.check"))   // PIN सादा नहीं
        assertTrue(r.contains("USAGE_ALARM"))
        assertTrue(src("DKAccessibilityService.kt").contains("rakshak.Rakshak.onEvent(this, event)"))
        assertTrue(src("SettingsActivity.kt").contains("secRakshak()"))
        assertTrue(src("voice/HeyDk.kt").contains("RakshakRules.say"))
    }

    // ---------------- Auto-reply: उसी भाषा में, पूरी चैट, पहले समझो ----------------
    @Test fun smart_detectsLanguageAndScript() {
        assertEquals(SmartReply.Lang.HINDI_DEVANAGARI, SmartReply.langOf("कल मिलते हैं क्या?"))
        assertEquals(SmartReply.Lang.ROMAN_HINDI, SmartReply.langOf("bhai kal kab milna hai"))
        assertEquals(SmartReply.Lang.ENGLISH, SmartReply.langOf("Are you coming to the meeting tomorrow?"))
        assertEquals(SmartReply.Lang.URDU, SmartReply.langOf("آپ کیسے ہیں"))
        assertEquals(SmartReply.Lang.BENGALI, SmartReply.langOf("তুমি কেমন আছো"))
        assertEquals(SmartReply.Lang.TAMIL, SmartReply.langOf("எப்படி இருக்கிறீர்கள்"))
        assertEquals(SmartReply.Lang.UNKNOWN, SmartReply.langOf("👍"))
        // "ok" से भाषा तय नहीं - उससे पहले वाला
        assertEquals(SmartReply.Lang.ENGLISH, SmartReply.lang(listOf("Can you send the file today?", "ok")))
        val rule = SmartReply.langRule(SmartReply.Lang.ENGLISH)
        assertTrue(rule.contains("overrides any earlier language instruction") && rule.contains("English"))
    }

    @Test fun smart_ownerStyleWithThisPerson() {
        val h = listOf(
            AutoReplyCore.In("Papa", "Beta kab aaoge?", 1, false),
            AutoReplyCore.In("", "Ji papa, aap chinta mat kijiye", 2, true),
            AutoReplyCore.In("", "DK wala jawab", 3, true),
        )
        val mine = SmartReply.ownerWith(h, listOf("DK wala jawab"))
        assertEquals(listOf("Ji papa, aap chinta mat kijiye"), mine)
        assertTrue(SmartReply.toneOf(mine).contains("respectfully"))
        val r = SmartReply.rules(listOf("Beta kab aaoge?"), mine)
        assertTrue(r.contains("Hinglish") && r.contains("THIS person") && r.contains("Ji papa"))
    }

    @Test fun smart_understandThenReply() {
        assertEquals("Haan kal 5 baje", SmartReply.reply("INTENT: asks time\nREPLY: Haan kal 5 baje"))
        assertEquals("Sure, sending now", SmartReply.reply("**INTENT:** wants file\n**REPLY:** Sure, sending now"))
        assertEquals("Theek hai", SmartReply.reply("Theek hai"))
        assertEquals(AutoReplyCore.NO_REPLY, SmartReply.reply("INTENT: just thanks\nREPLY: NO_REPLY"))
        assertNull(AutoReplyCore.clean(SmartReply.reply("INTENT: ok\nREPLY: NO_REPLY")))
        assertNull(SmartReply.reply("  "))
        assertTrue(SmartReply.UNDERSTAND.contains("INTENT:") && SmartReply.UNDERSTAND.contains("REPLY:"))
    }

    @Test fun smart_mergesFullChatHistory() {
        val old = (1..45).map { AutoReplyCore.In("A", "purana $it", it.toLong(), it % 2 == 0) }
        val fresh = listOf(AutoReplyCore.In("A", "purana 45", 45, false), AutoReplyCore.In("A", "naya", 46, false))
        val m = SmartReply.merge(old, fresh)
        assertEquals(SmartReply.MAX_HISTORY, m.size)
        assertEquals("naya", m.last().text)
        assertEquals(1, m.count { it.text == "purana 45" })
        val a = src("autoreply/AutoReply.kt")
        assertTrue(a.contains("SmartReply.merge(history(c, k), now2)") && a.contains("SmartReply.UNDERSTAND"))
        assertTrue(src("agent/android/WaAutoChat.kt").contains("SmartReply.waSystem(WaScreen.SYSTEM, msgs)"))
    }

    // ---------------- Live: बोलना खत्म का धैर्य, धीमे नेट की लाइन, लाइव टेस्ट ----------------
    @Test fun live_patienceTunable_defaultSame() {
        assertEquals(LiveListen.PATIENCE_MS, LiveEndTune.DEFAULT_MS)
        assertEquals(0, LiveEndTune.generalDelta(LiveEndTune.DEFAULT_MS))       // default = पहले जैसा
        assertTrue(LiveEndTune.completeDelta(LiveEndTune.DEFAULT_MS) < 0)        // साफ़ पूरा वाक्य = जल्दी
        assertEquals(LiveEndTune.MIN_MS, LiveEndTune.clamp(0))
        assertEquals(LiveEndTune.MAX_MS, LiveEndTune.clamp(5_000))
        assertEquals(400, LiveEndTune.clamp(410))
        assertTrue(LiveEndTune.forComplete(600) < LiveEndTune.forGeneral(600))
        assertTrue(LiveEndTune.label(350).contains("सुझाया"))
        val mic = src("GeminiLiveMic.kt")
        assertTrue(mic.contains("LiveEndTune.generalDelta()") && mic.contains("LiveEndTune.completeDelta()"))
    }

    @Test fun live_slowNetLine() {
        assertTrue(NetSlowAck.due(true, true, false, false, false, false, false))
        assertFalse(NetSlowAck.due(true, true, true, false, false, false, false))     // जवाब आ गया
        assertFalse(NetSlowAck.due(true, false, false, false, false, false, false))   // नई बात
        assertFalse(NetSlowAck.due(true, true, false, true, false, false, false))     // कुछ बज रहा
        assertFalse(NetSlowAck.due(true, true, false, false, true, false, false))     // tool (SlowAck बोलेगा)
        assertFalse(NetSlowAck.due(false, true, false, false, false, false, false))   // बंद
        assertEquals(NetSlowAck.LINE_M, NetSlowAck.line(1, false))
        assertTrue(NetSlowAck.line(2, true).contains("इंटरनेट"))
        assertTrue(NetSlowAck.SECOND_MS > NetSlowAck.FIRST_MS)
        assertTrue(src("voice/HeyDk.kt").contains("NetSlowAck.ALL_LINES"))
        assertTrue(src("GeminiLiveTurnEnd.kt").contains("watchNetSlow(eosAt)"))
        assertTrue(src("GeminiLiveNetSlow.kt").contains("HeyDk.sameVoicePcm(svc, line, speakerId())"))
    }

    @Test fun live_probeShowsTimes() {
        LiveTurnProbe.clear()
        assertTrue(LiveTurnProbe.text(0).contains("अभी कोई बात नहीं"))
        LiveTurnProbe.ended(1_000, 1_400)
        assertTrue(LiveTurnProbe.text(2_000).contains("400 ms") && LiveTurnProbe.text(2_000).contains("इंतज़ार"))
        LiveTurnProbe.played(2_100, 2_200)
        val t = LiveTurnProbe.text(3_000)
        assertTrue(t.contains("700 ms") && t.contains("100 ms") && t.contains("1200 ms"))
        assertEquals(1_200L, LiveTurnProbe.average())
        LiveTurnProbe.clear()
        assertTrue(src("SettingsVoice.kt").contains("secLiveTurn()"))
    }
}
