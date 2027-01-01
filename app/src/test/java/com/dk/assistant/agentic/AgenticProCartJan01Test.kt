package com.dk.assistant.agentic

import com.dk.assistant.AssistantPersona
import com.dk.assistant.DkPersona
import com.dk.assistant.agent.core.AppAgent
import com.dk.assistant.agent.core.ShopQuery
import com.dk.assistant.agent.master.ShopRules
import com.dk.assistant.caption.CaptionCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1 जनवरी 2027 (मालिक): "एक चीज़ कार्ट में डाली, दूसरी बोली - सर्च करके बोला ऐड हो गया, पर ऐड नहीं किया";
 * "एजेंटिक मोड ऑन = अपने-आप प्रोफ़ेशनल, बंद = फिर दोस्ताना"; "बॉक्स में सिर्फ़ काम + मेरी बात".
 */
class AgenticProCartJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    @Test fun secondItemNeedsRealGrowth() {
        val searchPage = "Red Bull\nRed Bull Energy Drink 250 ml\n₹125\nADD"          // कीबोर्ड / सर्च = कार्ट-बार नहीं दिखा
        val after = "Red Bull Energy Drink 250 ml\n₹125\nADD\n1 item\n₹40\nView cart"     // पहली चीज़ (Diet Coke) वाला बार
        assertTrue("पुराना नियम झूठा हाँ देता था", ShopQuery.cartAdded(searchPage, after))
        assertFalse("पहले से 1 चीज़ = 1 item फिर दिखना सबूत नहीं", ShopQuery.cartGrew(1, searchPage, after))
        assertTrue(ShopQuery.cartGrew(1, searchPage, after.replace("1 item", "2 items")))
        assertTrue("ख़ाली कार्ट में पहली चीज़", ShopQuery.cartGrew(0, searchPage, after))
        assertTrue(ShopQuery.cartGrew(3, "x", "Added to cart"))
    }

    @Test fun carMeansCart() {
        assertTrue(ShopRules.cartAsked("Red Bull भी कार में ऐड करो"))
        assertEquals("Red Bull", AppAgent.cleanQuery("Red Bull भी कार में ऐड कर दो"))
    }

    @Test fun agenticIsProfessional() {
        assertEquals(DkPersona.P.PRO, DkPersona.workPick(true, DkPersona.P.GIRLFRIEND))
        assertEquals(DkPersona.P.PRO, DkPersona.workPick(true, DkPersona.P.FRIENDLY))
        assertEquals(DkPersona.P.GIRLFRIEND, DkPersona.workPick(false, DkPersona.P.GIRLFRIEND))
        assertNull(AssistantPersona.workPick(true, AssistantPersona.A.HAMDARD))
        assertEquals(AssistantPersona.A.HAMDARD, AssistantPersona.workPick(false, AssistantPersona.A.HAMDARD))
        assertEquals(AssistantPersona.A.FRIDAY, AssistantPersona.workPick(true, AssistantPersona.A.FRIDAY))
    }

    @Test fun boxShowsOnlyWork() {
        assertFalse(CaptionCore.talkShown(true))
        assertTrue(CaptionCore.talkShown(false))
        assertTrue(src("DKState.kt").contains("CaptionBus.talk(WebCite.strip(t))"))
        val ar = src("AgentRunner.kt")
        assertTrue(ar.contains("CaptionBus.workOnly = true") && ar.contains("CaptionBus.workOnly = false"))
        assertTrue(ar.contains("cartBase(seenScreen, seenPkg)") && ar.contains("ShopQuery.cartGrew(cartBefore, before, after)"))
        // issues #795 / #793: एजेंटिक ऑन/बंद पर चलता Live नहीं टूटता - PRO अंदाज़ अगले connection से ([AgenticLiveNoDropJan01Test])
        assertFalse(src("agentic/AgenticMode.kt").contains("VoiceEngines.liveChanged()"))
    }
}
