package com.dk.assistant

import com.dk.assistant.agent.social.WaVoiceRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 7 दिसंबर 2026: वॉइस मैसेज "नमस्ते, मैं DK हूँ, धीरज सर का असिस्टेंट। ..." */
class WaVoiceGreetDec07Test {
    @Test fun hindiGreetFirstNameSir() {
        assertEquals("नमस्ते, मैं DK हूँ, धीरज सर का असिस्टेंट। उन्होंने कहा है कि मैं शाम को आऊँगा।",
            WaVoiceRules.greetScript("धीरज कुमार", "मैं शाम को आऊँगा", 19))
    }

    @Test fun englishGreetByTime() {
        assertEquals("Good morning, मैं DK हूँ, धीरज सर का असिस्टेंट। उन्होंने कहा है कि कल छुट्टी है।",
            WaVoiceRules.greetScript("धीरज कुमार", "उनको बोलो कि कल छुट्टी है।", 9, "english"))
        assertEquals("Good afternoon", WaVoiceRules.greeting(14, true))
        assertEquals("Good evening", WaVoiceRules.greeting(20, true))
        assertEquals("Good evening", WaVoiceRules.greeting(1, true))
        assertEquals("नमस्ते", WaVoiceRules.greeting(9, false))
    }

    @Test fun autoEnglishWhenMessageEnglish() {
        assertTrue(WaVoiceRules.english("", "I will come at 5 pm"))
        assertEquals(false, WaVoiceRules.english("", "मैं 5 बजे आऊँगा"))
        assertEquals(false, WaVoiceRules.english("hindi", "I will come"))
    }

    @Test fun sirNameDropsTitles() {
        assertEquals("धीरज सर", WaVoiceRules.sirName("श्री धीरज कुमार"))
        assertEquals("Dhiraj सर", WaVoiceRules.sirName("Mr. Dhiraj Kumar"))
        assertEquals("रोहित सर", WaVoiceRules.sirName("रोहित"))
    }

    @Test fun sendUsesGreetScript() {
        val src = listOf(File("src/main/java/com/dk/assistant/WaVoiceNote.kt"), File("app/src/main/java/com/dk/assistant/WaVoiceNote.kt")).first { it.exists() }.readText()
        assertTrue(src.contains("WaVoiceRules.greetScript(owner, msg, hour, args.optString(\"greet\"))"))
        assertTrue(src.contains("WaVoiceRules.NAME_MISSING"))
    }
}
