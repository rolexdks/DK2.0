package com.dk.assistant.callscreen

import com.dk.assistant.callscreen.CallScreenCore.Kind
import com.dk.assistant.plus.FeatureFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 19 दिसंबर 2026 (मालिक): डीके कॉलर आईडी / कॉल स्क्रीनिंग */
class CallScreenCoreTest {
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    @Test fun flag_offByDefault() {
        assertEquals("plus_call_screen", FeatureFlags.CALL_SCREEN)
        assertTrue(FeatureFlags.CALL_SCREEN in FeatureFlags.READY)
        assertTrue(FeatureFlags.ALL.any { it.key == FeatureFlags.CALL_SCREEN })
    }

    @Test fun pickTiming() {
        assertTrue("अनजान नंबर 5 सेकंड के अंदर", CallScreenCore.pickDelayMs(false, 30) < 5_000L)
        // सेव कॉन्टैक्ट: घंटी कटने से 5-10 सेकंड पहले
        for (r in CallScreenCore.RING_SECS) {
            val before = r * 1000L - CallScreenCore.pickDelayMs(true, r)
            assertTrue("$r सेकंड घंटी", before in 5_000L..10_000L)
        }
        assertEquals(22_000L, CallScreenCore.savedPickMs(30))
    }

    @Test fun greeting_usesSettingsName_notFixed() {
        assertEquals("हैलो, मैं राहुल सर का डिजिटल असिस्टेंट हूँ। कृपया बताएं मैं आपकी क्या मदद कर सकता हूँ?", CallScreenCore.greeting("राहुल"))
        assertEquals("हैलो, मैं धीरज सर का डिजिटल असिस्टेंट हूँ। कृपया बताएं मैं आपकी क्या मदद कर सकता हूँ?", CallScreenCore.greeting("जी धीरज"))
        assertTrue(CallScreenCore.greeting("Amit sir").contains("Amit सर"))
        assertFalse("सर दो बार नहीं", CallScreenCore.greeting("धीरज सर").contains("सर सर"))
        assertFalse("नाम खाली = तय नाम नहीं", CallScreenCore.greeting("").contains("धीरज"))
        assertEquals("कृपया रुकिए, मैं आपको राहुल सर से कनेक्ट कर रहा हूँ।", CallScreenCore.connectLine("राहुल"))
        assertTrue(CallScreenCore.busyLine("राहुल").startsWith("राहुल सर अभी व्यस्त हैं"))
        // कोड में कहीं भी तय नाम नहीं
        val all = src("callscreen/CallScreenCore.kt") + src("DKAccessibilityCallScreen.kt") + src("callscreen/CallScreen.kt")
        assertFalse(all.contains("धीरज सर का"))
        assertTrue(src("DKAccessibilityCallScreen.kt").contains("Prefs.userName(this)"))
    }

    @Test fun talkCommand() {
        assertTrue(CallScreenCore.isTalkCommand("डीके, कॉल उठाकर बात करो"))
        assertTrue(CallScreenCore.isTalkCommand("DK call utha kar baat karo"))
        assertTrue(CallScreenCore.isTalkCommand("तुम बात कर लो"))
        assertFalse(CallScreenCore.isTalkCommand("कॉल उठा लो"))
        assertFalse(CallScreenCore.isTalkCommand("काट दो"))
        assertTrue(CallScreenCore.talkPrefix("डीके कॉल उठाकर"))
        assertFalse(CallScreenCore.talkPrefix("डीके कॉल उठा लो"))
    }

    @Test fun classify() {
        assertEquals(Kind.DELIVERY, CallScreenCore.classify("सर आपका Amazon का पार्सल है, गेट पर खड़ा हूँ"))
        assertEquals(Kind.DELIVERY, CallScreenCore.classify("Swiggy से खाना लेकर आया हूँ, लोकेशन बताइए"))
        assertEquals(Kind.URGENT, CallScreenCore.classify("मैं उनका भाई बोल रहा हूँ, पापा हॉस्पिटल में हैं"))
        assertEquals(Kind.URGENT, CallScreenCore.classify("बहुत ज़रूरी बात है, तुरंत बात करवाइए"))
        assertEquals(Kind.SPAM, CallScreenCore.classify("सर आपके लिए प्री अप्रूव्ड लोन का ऑफर है"))
        assertEquals("स्पैम का 'ज़रूरी' = स्पैम", Kind.SPAM, CallScreenCore.classify("बहुत ज़रूरी क्रेडिट कार्ड ऑफर है"))
        assertEquals(Kind.SPAM, CallScreenCore.classify("बैंक से बोल रहा हूँ, अपना OTP बताइए"))
        assertEquals(Kind.NORMAL, CallScreenCore.classify("मैं रमेश बोल रहा हूँ, कल की मीटिंग के बारे में"))
        assertEquals(Kind.UNCLEAR, CallScreenCore.classify(""))
        assertTrue(CallScreenCore.connects(Kind.DELIVERY) && CallScreenCore.connects(Kind.URGENT))
        assertFalse(CallScreenCore.connects(Kind.NORMAL) || CallScreenCore.connects(Kind.SPAM))
        assertTrue(CallScreenCore.asksSecret("अपना OTP बताइए"))
        assertFalse(CallScreenCore.asksSecret("मैं रमेश हूँ"))
    }

    @Test fun messages_roundTrip_andNote() {
        val m = CallScreenCore.Msg(1L, "98765 43210", "", false, Kind.NORMAL, "मैं रमेश", "शाम को कॉल करना", false, "अनजान नंबर")
        val back = CallScreenCore.decode(CallScreenCore.encode(listOf(m)))
        assertEquals(listOf(m), back)
        assertTrue(CallScreenCore.ownerNote(m).contains("शाम को कॉल करना"))
        assertTrue(CallScreenCore.ownerNote(m.copy(kind = Kind.SPAM)).contains("स्पैम"))
        var list = emptyList<CallScreenCore.Msg>()
        repeat(CallScreenCore.MAX_SAVED + 5) { list = CallScreenCore.add(list, m.copy(at = it.toLong())) }
        assertEquals(CallScreenCore.MAX_SAVED, list.size)
        assertEquals(emptyList<CallScreenCore.Msg>(), CallScreenCore.decode("टूटा"))
    }

    @Test fun wiring_offMeansOld() {
        val calls = src("DKAccessibilityCalls.kt")
        val fn = calls.substringAfter("suspend fun DKAccessibilityService.onIncomingCall(")
        assertTrue("पहली जाँच कॉलर आईडी", fn.indexOf("if (ask == null && screenOnRing()) return") in 0 until fn.indexOf("val liveMic"))
        val scr = src("DKAccessibilityCallScreen.kt")
        assertTrue(scr.contains("if (!CallScreen.on(this) || CallScreen.active) return false"))
        assertTrue("कॉन्टैक्ट इजाज़त नहीं = अपने-आप नहीं उठाना", scr.contains("if (!CallScreen.canTell(this))"))
        assertTrue("जोड़ने पर कॉल नहीं कटती", scr.substringAfter("CallScreenCore.connects(kind) -> {").substringBefore("said.isBlank()").contains("endCall()").not())
        assertTrue(src("CallEar.kt").contains("CallScreen.talkAsked(svc, text)"))
        assertTrue(src("GeminiLiveCaption.kt").contains("svc.startScreening(\"Live\")"))
        assertTrue(src("SettingsSearch.kt").contains("\"डीके कॉलर आईडी (कॉल स्क्रीनिंग)\""))
    }
}
