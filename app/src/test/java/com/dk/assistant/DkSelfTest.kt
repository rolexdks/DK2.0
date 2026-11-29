package com.dk.assistant

import com.dk.assistant.backend.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 29 नवंबर 2026 (मालिक): DK को अपना नाम, लाइसेंस प्लान और अपनी UI पता हो - लेंस में खुद को पहचाने */
class DkSelfTest {
    private val main = listOf(File("src/main/java/com/dk/assistant"), File("app/src/main/java/com/dk/assistant")).first { it.exists() }
    private fun src(n: String) = File(main, n).readText()
    private fun repo(n: String) = listOf(File("../$n"), File(n)).first { it.exists() }.readText()

    @Test fun ruleIsTinyAndInEveryPrompt() {
        // Live के छोटे निर्देश 29,000 की हद के पास (28,559 पर था) - यह नियम छोटा ही रहे
        assertTrue("SELF नियम ${DkSelf.RULE.length}", DkSelf.RULE.length < 240)
        val r = AssistantBrand.IDENTITY_RULE
        assertTrue(r.contains(DkSelf.RULE))
        assertTrue(r.endsWith(AssistantBrand.PRIVACY_RULE))
        for (w in listOf("DKAI", "DK Chat", "orb", "YOU", "another phone", "dk_features")) assertTrue(w, DkSelf.RULE.contains(w))
    }

    @Test fun nameStory() {
        val n = DkSelf.NAME
        assertTrue(n.contains("DK AI") && n.contains(AssistantBrand.OWNER_NAME) && n.contains("Dheeraj Kumar (D. K.)"))
        for (w in listOf("Gemini", "OpenAI", "Llama", "Groq", "DeepMind")) assertFalse(w, DkSelf.full().contains(w))
    }

    @Test fun plansMatchPlanKt() {
        val p = DkSelf.PLANS
        val free = p.substringAfter("- बिना लाइसेंस की").substringBefore("\n- बेसिक")
        val basic = p.substringAfter("- बेसिक लाइसेंस").substringBefore("\n- प्रीमियम")
        val premium = p.substringAfter("- प्रीमियम लाइसेंस").substringBefore("\n- मालिक")
        assertTrue(free.contains("चैट जितनी चाहें") && free.contains("कोई सीमा नहीं"))   // चैट सबके लिए बिना सीमा
        assertTrue(free.contains("रोज़ 10 मिनट"))
        for (w in Plan.Work.values()) {
            assertTrue("प्रीमियम में: ${w.hi}", premium.contains(w.hi))
            assertTrue("मुफ़्त में 'नहीं' वाली सूची: ${w.hi}", free.contains(w.hi))
            if (w.need == Plan.Level.BASIC) assertTrue("बेसिक में: ${w.hi}", basic.substringBefore("नहीं").contains(w.hi))
            else assertTrue("बेसिक में नहीं: ${w.hi}", basic.substringAfter("डीप रिसर्च").contains(w.hi.substringBefore(' ')))
        }
        assertTrue(premium.contains("अलग-अलग key"))
        assertTrue(p.contains("never invent a price"))
        assertTrue(p.contains("Settings → लाइसेंस की") && p.contains("लाइसेंस की पाएँ"))
        assertTrue("मालिक का ईमेल नहीं", p.contains("मालिक का ईमेल मत बताना"))
    }

    @Test fun plansMatchBackend() {
        val cfg = repo("backend/src/config.js")
        assertTrue("10 मिनट = 600 सेकंड", cfg.contains("FREE_VOICE_SECONDS = 600;"))
        assertTrue(cfg.contains("research: \"basic\"") && cfg.contains("coder: \"premium\"") && cfg.contains("computer: \"premium\""))
    }

    @Test fun lookMatchesRealUi() {
        val l = DkSelf.LOOK
        assertTrue(l.contains(com.dk.assistant.dkai.DkaiKit.BRAND))           // "DKAI"
        assertTrue(l.contains(com.dk.assistant.dkai.DkaiHomeCore.HINT))      // "DK AI से कुछ भी पूछो"
        assertTrue(src("dkai/DkaiScreen.kt").contains("\"DK Chat\""))
        val tabs = src("ui/HomeTabs.kt")
        for (t in listOf("होम", "स्कैन", "माइक", "चैट", "मेमोरी")) { assertTrue(tabs.contains("(\"$t\"")); assertTrue(t, l.contains(t)) }
        for (w in listOf("orb", "sound-wave", "Mic", "Auto", "DKAI Ultra", "another phone", "यह तो मैं ही हूँ", "Never claim to see"))
            assertTrue(w, l.contains(w))
    }

    @Test fun liveToolAndChatGetFullKnowledge() {
        assertTrue(LiveConnect.features(false, emptyList(), false).contains(DkSelf.full()))
        assertTrue(src("GeminiLiveSetup.kt").contains("why it is named DK, every license plan"))
        val b = src("BrainManager.kt")
        assertEquals(3, Regex("""buildChatStreamPrompt\(\) \+ DkSelf\.forQuestion\(prompt\)""").findAll(b).count())
        assertTrue(b.contains("DkSelf.forQuestion(prompt, imageB64 != null)"))
    }

    @Test fun forQuestionOnlyWhenAboutDk() {
        for (q in listOf("तुम्हारा नाम DK क्यों रखा", "premium में क्या मिलता है", "बेसिक लाइसेंस से क्या चलेगा", "बिना license के क्या चलता है",
            "ये क्या है?", "DK ka matlab kya hai".replace("ka matlab", "का मतलब"), "तुम कैसे दिखते हो", "ऑल-राउंडर key क्या है"))
            assertTrue(q, DkSelf.forQuestion(q).contains("LICENSE PLANS"))
        for (q in listOf("आज मौसम कैसा है", "एक गाना सुनाओ", "", "मुझे पानी पीना है")) assertEquals(q, "", DkSelf.forQuestion(q))
        assertTrue("तस्वीर साथ = पहचान के लिए", DkSelf.forQuestion("बताओ", withImage = true).contains("HOW DK LOOKS"))
    }
}
