package com.dk.assistant.autoreply

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 18 दिसंबर 2026 (मालिक): ऑटो रिप्लाई - इमरजेंसी पर माफ़ी + "मैं DK, असिस्टेंट हूँ, उन्हें कॉल कीजिए"; बाकी असली इंसान जैसी बात, बिज़ी का बहाना नहीं */
class EmergencyHumanDec18Test {
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    @Test fun detect_realEmergencies_anyLanguage() {
        assertTrue(Emergency.detect("Main hospital me hoon, mujhe paise ki bahut zarurat hai, bahut urgent hai"))
        assertTrue(Emergency.detect("मैं अस्पताल में हूँ, पैसे चाहिए"))
        assertTrue(Emergency.detect("Papa ka accident ho gaya"))
        assertTrue(Emergency.detect("I'm in the ICU please help"))
        assertTrue(Emergency.detect("bahut urgent hai paise chahiye abhi"))
        assertTrue(Emergency.detect("जल्दी मदद करो"))
        assertTrue(Emergency.detect("ਮੈਂ ਹਸਪਤਾਲ ਵਿੱਚ ਹਾਂ"))
        assertTrue(Emergency.detect(listOf("bhai", "ambulance bulao")))
    }

    @Test fun detect_normalTalkIsNotEmergency() {
        assertFalse(Emergency.detect("Bhai 500 paise bhej do"))            // पैसे वाली आम बात - पहले जैसा मालिक से पूछना
        assertFalse(Emergency.detect("OTP batao jaldi"))
        assertFalse(Emergency.detect("kya kar rahe ho jaan? miss you"))
        assertFalse(Emergency.detect("haha tu toh pagal hai 😂"))
        assertFalse(Emergency.detect("kal movie chalein?"))
        assertFalse(Emergency.detect("are you serious hai kya"))
        assertFalse(Emergency.detect("bhai ye gaana fire hai"))
        assertFalse(Emergency.detect(""))
    }

    @Test fun marker_ok_fallback() {
        assertTrue(Emergency.marked("EMERGENCY") && Emergency.marked(" **emergency** ") && !Emergency.marked("emergency hai kya?"))
        assertTrue(Emergency.ok("Sorry, main DK hoon, Dhiraj ka assistant. Woh abhi nahi hain, please unhe ek baar call kar lijiye."))
        assertFalse(Emergency.ok("Haan bhai bolo"))
        assertFalse(Emergency.ok("Sorry, main abhi baat nahi kar sakta, baad me message karna"))   // DK + कॉल नहीं
        val hi = Emergency.fallback(SmartReply.Lang.HINDI_DEVANAGARI, "Dhiraj")
        assertTrue(hi.startsWith("माफ़") && hi.contains("DK") && hi.contains("Dhiraj") && hi.contains("कॉल") && hi.contains("असिस्टेंट"))
        val en = Emergency.fallback(SmartReply.Lang.ENGLISH, "Dhiraj")
        assertTrue(en.contains("sorry") && en.contains("DK") && en.contains("Dhiraj's assistant") && en.contains("call"))
        val rh = Emergency.fallback(SmartReply.Lang.ROMAN_HINDI, "")
        assertTrue(rh.contains("DK") && rh.contains("call") && rh.startsWith("Sorry"))
        listOf(hi, en, rh, Emergency.fallback(SmartReply.Lang.URDU, "Dhiraj")).forEach { assertTrue(Emergency.ok(it)) }
        assertTrue(Emergency.again(0, 5) && !Emergency.again(1_000, 1_000 + Emergency.GAP_MS - 1))
        val sys = Emergency.system("Dhiraj", SmartReply.langRule(SmartReply.Lang.ROMAN_HINDI))
        assertTrue(sys.contains("sorry") && sys.contains("DK, Dhiraj's assistant") && sys.contains("call Dhiraj") && sys.contains("Hinglish"))
    }

    @Test fun human_noBusyExcuse_mirrorMood() {
        assertFalse(AutoReplyCore.BASE_SYSTEM.contains("Abhi thoda busy hoon"))
        assertTrue(AutoReplyCore.BASE_SYSTEM.contains("never say you are busy"))
        assertFalse(com.dk.assistant.agent.social.WaScreen.SYSTEM.contains("Abhi thoda busy hoon"))
        val r = SmartReply.rules(listOf("kya kar rahi ho jaan"), emptyList())
        assertTrue(r.contains(SmartReply.HUMAN))
        assertTrue(SmartReply.HUMAN.contains("joke back") && SmartReply.HUMAN.contains("romantic") && SmartReply.HUMAN.contains("Never say you are busy"))
        assertTrue(SmartReply.UNDERSTAND.contains("REPLY: ${Emergency.MARK}") && SmartReply.UNDERSTAND.contains("INTENT:"))
        assertEquals(Emergency.MARK, SmartReply.reply("INTENT: in hospital, needs money\nREPLY: EMERGENCY"))
    }

    @Test fun wired_inAutoReplyAndWaChat() {
        val a = src("autoreply/AutoReply.kt")
        assertTrue(a.contains("Emergency.detect(") && a.contains("Emergency.marked(said)") && a.contains("emergencyReply(c, k, app)"))
        assertTrue(a.contains("Emergency.fallback(lang, owner)") && a.contains("DKNotifListener.reply(c, snap.key, text)"))
        val s = src("autoreply/SmartReply.kt")
        assertTrue(s.contains("Emergency.system(owner, langRule(lang(their)))"))
        SmartReply.owner = "Dhiraj"
        val w = SmartReply.waSystem("BASE", listOf(com.dk.assistant.agent.social.WaScreen.Msg("Bhai main hospital me hoon jaldi call kar", false)))
        assertTrue(w.contains("EMERGENCY") && w.contains("Dhiraj"))
        val n = SmartReply.waSystem("BASE", listOf(com.dk.assistant.agent.social.WaScreen.Msg("kal milte hain", false)))
        assertFalse(n.contains("EMERGENCY. The other person"))
    }
}
