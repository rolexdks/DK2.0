package com.dk.assistant

import com.dk.assistant.agent.social.WaVoiceRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 14 दिसंबर 2026 (मालिक): "अल्ट्रॉन से बात कर रहा हूँ और WhatsApp पे मैसेज भेजने बोलूँ तो 'नमस्ते मैं DK' नहीं -
 * 'नमस्ते मैं अल्ट्रॉन हूँ'; वॉइस हो या टेक्स्ट, जिसका जो अंदाज़; जो एजेंट रहेगा वही अपना नाम लेकर; DK जैसा वैसा सबके लिए."
 */
class WaAgentIntroDec14Test {
    private fun src(p: String) = listOf(File(p), File("app/$p")).first { it.exists() }.readText()

    @Test fun dkVoiceStaysExactlyTheSame() {
        for (h in listOf(9, 14, 19)) for (g in listOf("", "english")) {
            assertEquals(WaVoiceRules.greetScript("धीरज कुमार", "मैं शाम को आऊँगा", h, g),
                WaVoiceRules.agentScript(PersonaType.DK, "धीरज कुमार", "मैं शाम को आऊँगा", h, g))
        }
    }

    @Test fun ultronSaysHisOwnNameNotDk() {
        val s = WaVoiceRules.agentScript(PersonaType.ULTRON, "धीरज कुमार", "उनको बोलो कि कल छुट्टी है", 19)
        assertEquals("नमस्ते, मैं अल्ट्रॉन हूँ, धीरज का दोस्त। सीधा सुन, उसने बोला है कि कल छुट्टी है। समझ गया ना?", s)
        assertFalse(s.contains("DK"))
        // बाहर वाले को जाता है - तेवर हाँ, गाली नहीं
        for (bad in listOf("साले", "चूतिये", "गांड", "भोंक")) assertFalse(s.contains(bad))
    }

    @Test fun everyAgentStartsWithItsOwnNameAndStyle() {
        for (p in PersonaType.values()) {
            val s = WaVoiceRules.agentScript(p, "धीरज कुमार", "मैं शाम को आऊँगा", 10)
            assertTrue("$p: $s", s.startsWith("नमस्ते"))
            val name = if (p == PersonaType.DK) "DK" else p.hindi
            assertTrue("$p अपना नाम: $s", s.contains(name))
            assertTrue(s.contains("मैं शाम को आऊँगा"))
            for (o in PersonaType.values()) if (o != p) assertFalse("$p में दूसरे का नाम $o: $s", s.contains(if (o == PersonaType.DK) "DK" else o.hindi))
        }
        assertTrue(WaVoiceRules.agentScript(PersonaType.VENOM, "धीरज कुमार", "आ जाना", 10).contains("हम वेनम हैं"))
        assertTrue(WaVoiceRules.agentScript(PersonaType.FRIDAY, "धीरज कुमार", "आ जाना", 10).contains("धीरज सर की असिस्टेंट"))
        assertTrue(WaVoiceRules.agentScript(PersonaType.JARVIS, "धीरज कुमार", "आ जाना", 10).contains("धीरज सर का असिस्टेंट"))
        // English greeting वाला नियम सबके लिए वही
        assertTrue(WaVoiceRules.agentScript(PersonaType.ULTRON, "धीरज कुमार", "I will come at 7", 9).startsWith("Good morning, मैं अल्ट्रॉन हूँ"))
    }

    @Test fun eachAgentHasItsOwnVoiceStyle() {
        val styles = PersonaType.values().map { WaVoiceRules.voiceStyle(it) }
        assertEquals(styles.size, styles.toSet().size)
        assertTrue(WaVoiceRules.voiceStyle(PersonaType.ULTRON).contains(AgentRegistry.ULTRON_STYLE))
        assertTrue(WaVoiceRules.voiceStyle(PersonaType.VENOM).contains(AgentRegistry.VENOM_STYLE))
    }

    @Test fun textMessageStartsWithAgentIntro() {
        assertEquals("Namaste, main ULTRON hoon, Dhiraj ka dost. Seedha sun, usne bola hai: kal chhutti hai",
            WaVoiceRules.withIntro(PersonaType.ULTRON, "Dhiraj Kumar", "kal chhutti hai"))
        assertTrue(WaVoiceRules.withIntro(PersonaType.VENOM, "Dhiraj", "aa jana").startsWith("Hmm... hum VENOM hain"))
        assertTrue(WaVoiceRules.withIntro(PersonaType.JARVIS, "Dhiraj", "aa jana").startsWith("Namaskar, main JARVIS hoon, Dhiraj sir"))
        assertTrue(WaVoiceRules.withIntro(PersonaType.FRIDAY, "Dhiraj", "aa jana").startsWith("Namaste, main FRIDAY hoon"))
        // DK = पहले जैसा, कोई परिचय नहीं
        assertEquals("kal chhutti hai", WaVoiceRules.withIntro(PersonaType.DK, "Dhiraj", "kal chhutti hai"))
        // दो बार नहीं / खाली नाम = वैसा ही
        val once = WaVoiceRules.withIntro(PersonaType.ULTRON, "Dhiraj", "kal chhutti hai")
        assertEquals(once, WaVoiceRules.withIntro(PersonaType.ULTRON, "Dhiraj", once))
        assertEquals("hi", WaVoiceRules.withIntro(PersonaType.ULTRON, "", "hi"))
    }

    @Test fun wiringUsesActiveAgentForVoiceAndText() {
        val v = src("src/main/java/com/dk/assistant/WaVoiceNote.kt")
        assertTrue(v.contains("val p = PersonaCore.active(svc)"))
        assertTrue(v.contains("WaVoiceRules.agentScript(p, owner, msg, hour, args.optString(\"greet\"))"))
        assertTrue(v.contains("agentVoice(svc, p), WaVoiceRules.voiceStyle(p)"))
        assertTrue(v.contains("PersonaType.JARVIS -> JarvisMode.voice(c)"))
        val t = src("src/main/java/com/dk/assistant/GeminiLiveTools.kt")
        val i = t.indexOf("waHinglish(args)\n                            agentIntro(args)")
        assertTrue("टेक्स्ट: Hinglish के बाद किरदार का परिचय", i > 0)
        assertTrue(t.contains("WaVoiceRules.withIntro(p, WaVoiceNote.ownerName(svc), msg)"))
    }
}
