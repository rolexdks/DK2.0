package com.dk.assistant.dkphone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** DK फ़ोन (8 दिसंबर 2026) - शुद्ध नियम: इमरजेंसी, कॉल-ब्लॉक, आवाज़ के आदेश, रिकॉर्डिंग */
class DkPhoneRulesDec08Test {
    @Test fun emergencyNeverBlocked() {
        for (n in listOf("112", "100", "108", "101", "102", "1091", "1098", "1930", "+91 112", "911"))
            assertTrue(n, PhoneRules.isEmergency(n))
        assertFalse(PhoneRules.isEmergency("9876543210"))
        assertFalse(PhoneRules.isEmergency(""))
        val all = CallBlockRules.Input("112", saved = false, inBlockList = true, spamMarked = true, blockUnknown = true, blockSpam = true, blockAllButSaved = true)
        assertEquals(CallBlockRules.Reason.NONE, CallBlockRules.decide(all))
    }

    private fun inp(n: String?, saved: Boolean = false, list: Boolean = false, spam: Boolean = false, unk: Boolean = false, bs: Boolean = false, allb: Boolean = false) =
        CallBlockRules.Input(n, saved, list, spam, unk, bs, allb)

    @Test fun blockOrder() {
        assertEquals(CallBlockRules.Reason.LIST, CallBlockRules.decide(inp("9876543210", saved = true, list = true)))
        assertEquals(CallBlockRules.Reason.NONE, CallBlockRules.decide(inp("9876543210", saved = true, unk = true, allb = true, bs = true)))
        assertEquals(CallBlockRules.Reason.ALL, CallBlockRules.decide(inp("9876543210", allb = true)))
        assertEquals(CallBlockRules.Reason.SPAM, CallBlockRules.decide(inp("1401234567", bs = true)))
        assertEquals(CallBlockRules.Reason.SPAM, CallBlockRules.decide(inp("9000000000", spam = true, bs = true)))
        assertEquals(CallBlockRules.Reason.UNKNOWN, CallBlockRules.decide(inp("9000000000", unk = true)))
        assertEquals(CallBlockRules.Reason.UNKNOWN, CallBlockRules.decide(inp(null, unk = true))) // छुपा नंबर
        assertEquals(CallBlockRules.Reason.NONE, CallBlockRules.decide(inp("9000000000")))
    }

    @Test fun keysAndText() {
        assertEquals("9876543210", PhoneRules.key("+91 98765-43210"))
        assertTrue(PhoneRules.samePhone("09876543210", "+919876543210"))
        assertEquals("RS", PhoneRules.initials("Rahul Sharma"))
        assertEquals("10", PhoneRules.initials(null, "9876543210"))
        assertEquals("0:05", PhoneRules.duration(5)); assertEquals("12:34", PhoneRules.duration(754)); assertEquals("1:02:03", PhoneRules.duration(3723))
        assertTrue(PhoneRules.isTelemarketing("+91 1401234567"))
        assertTrue(PhoneRules.matches("726", "Ram", "1")) // T9
        assertTrue(PhoneRules.matches("ram", "Ram Kumar", "1"))
        assertTrue(PhoneRules.matches("4321", "x", "98765 54321"))
    }

    @Test fun voiceCommands() {
        assertEquals(PhoneVoiceCmd.Cmd.ANSWER, PhoneVoiceCmd.parse("उठाओ"))
        assertEquals(PhoneVoiceCmd.Cmd.END, PhoneVoiceCmd.parse("काटो"))
        assertEquals(PhoneVoiceCmd.Cmd.SPEAKER_ON, PhoneVoiceCmd.parse("स्पीकर चालू करो"))
        assertEquals(PhoneVoiceCmd.Cmd.SPEAKER_OFF, PhoneVoiceCmd.parse("स्पीकर बंद करो"))
        assertEquals(PhoneVoiceCmd.Cmd.RECORD_START, PhoneVoiceCmd.parse("रिकॉर्ड शुरू करो"))
        assertEquals(PhoneVoiceCmd.Cmd.RECORD_STOP, PhoneVoiceCmd.parse("रिकॉर्डिंग बंद करो"))
        assertEquals(PhoneVoiceCmd.Cmd.MUTE, PhoneVoiceCmd.parse("म्यूट करो"))
        assertEquals(PhoneVoiceCmd.Cmd.UNMUTE, PhoneVoiceCmd.parse("unmute"))
        assertEquals(PhoneVoiceCmd.Cmd.HOLD, PhoneVoiceCmd.parse("होल्ड करो"))
        assertNull(PhoneVoiceCmd.parse("आज मौसम कैसा है"))
    }

    @Test fun recording() {
        assertEquals(listOf(RecordRules.Src.VOICE_CALL, RecordRules.Src.VOICE_COMMUNICATION, RecordRules.Src.MIC), RecordRules.ORDER)
        assertEquals(RecordRules.Src.MIC, RecordRules.next(RecordRules.Src.VOICE_COMMUNICATION))
        assertNull(RecordRules.next(RecordRules.Src.MIC))
        assertFalse(RecordRules.capturesOtherSide(RecordRules.Src.MIC, false))
        assertTrue(RecordRules.note(RecordRules.Src.MIC, false).contains("सामने वाले की आवाज़ नहीं"))
        assertTrue(RecordRules.fileName("राहुल शर्मा", "20261208_101010").let { it.startsWith("call_") && it.endsWith(".m4a") && !it.contains(" ") })
        assertEquals("मीटिंग.m4a", RecordRules.safeRename("मीटिंग"))
        assertEquals("a_b.m4a", RecordRules.safeRename("a/b"))
        assertNull(RecordRules.safeRename("  "))
    }
}
