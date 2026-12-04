package com.dk.assistant

import com.dk.assistant.agent.core.AppAgent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 4 दिसंबर 2026 (मालिक का फ़ोन-लॉग 19:46-19:47): वही वाक्य जिन पर DK गलत चला.
 * नाम सिर्फ़ उदाहरण - नियम किसी ऐप / चीज़ के नाम पर नहीं टिके (नकली नाम से भी वही नतीजा).
 */
class OwnerLogDec4Test {
    private val wake = listOf("dk", "डीके")
    private fun src(p: String) = File("src/main/java/com/dk/assistant/$p").let { if (it.exists()) it else File("app/" + it.path) }.readText()

    @Test fun appWorkIsNeverWebSearch() {
        // 19:46:34: यह वाक्य Tavily वेब-खोज बन गया था
        for (s in listOf(
            "Blinkit open karna aur wahan jaake diet coke search karke cart mein add kar dena",
            "Zyxapp open karke wahan par foo bar search karo",
            "ज़ायक्स ऐप खोलकर वहाँ फू बार सर्च करो",
            "Qwerty par jaake moong dal search karke cart mein daal do",
        )) assertTrue(s, LocalRouter.phoneWork(s))
        // असली वेब-सवाल पहले जैसे
        for (s in listOf("आज का सोने का भाव सर्च करो", "is the bank open today", "मौसम के बारे में पता करो")) assertFalse(s, LocalRouter.phoneWork(s))
        assertTrue(src("AgentRunner.kt").contains("if (LocalRouter.phoneWork(t)) return false"))
    }

    @Test fun fillerNotInSearch() {
        // 19:47:12: खोज में "wahan diet coke" गया था
        val q = LocalRouter.split("Blinkit open karke wahan par diet coke search karo", wake).local?.action?.optString("query").orEmpty()
        assertEquals("diet coke", q)
    }

    @Test fun currentAppUsedAndNoNeedlessQuestion() {
        // 19:47:22: "Diet Coke ko cart mein add karo" पर AI ने दूसरा ऐप चुना + सवाल पूछकर रुका
        val ai = AppAgent.Intent(app = "OtherShop", goal = "add", query = "Foo Cola", steps = emptyList(), risky = emptyList(), ask = "कौन सा पैक?")
        val g = "Foo Cola ko cart mein add karo"
        val s = AppAgent.settle(ai, g, "ShopNow", LocalRouter.namesApp(g))
        assertEquals("ShopNow", s.app); assertEquals("", s.ask)
        // ऐप का नाम खुद लिया = वही ऐप
        val g2 = "OtherShop par Foo Cola cart mein add karo"
        assertEquals("OtherShop", AppAgent.settle(ai, g2, "ShopNow", LocalRouter.namesApp(g2)).app)
        // चीज़ ही पता नहीं = सवाल रहे
        assertNotEquals("", AppAgent.settle(ai.copy(query = ""), "kuch add karo", "ShopNow", false).ask)
        assertTrue(AppAgent.intentPrompt(g, "ShopNow").contains("APP OPEN ON SCREEN NOW: ShopNow"))
    }

    @Test fun screenNeverAskedForOwnTask() {
        for (s in listOf("देखकर बताओ", "जरा मुझे दिखाओ तुमने कहाँ पे add किया", "Foo ko cart mein add karo", "check karo kya likha hai"))
            assertTrue(s, PrivacyGate.explicitOk(PrivacyGate.Kind.SCREEN, s))
        for (s in listOf("स्क्रीन मत देखो", "मेरी स्क्रीन देखना बंद करो", "don't look at my screen"))
            assertFalse(s, PrivacyGate.explicitOk(PrivacyGate.Kind.SCREEN, s))
        // गैलरी = पहले की तरह हमेशा पूछो
        assertFalse(PrivacyGate.explicitOk(PrivacyGate.Kind.GALLERY, "गैलरी की फोटो देखो"))
        assertTrue(PrivacyGate.RULE.contains("कभी मत पूछो"))
        assertTrue(src("tools/ToolAgent.kt").contains("PrivacyGate.screenRefused(goal)"))
    }

    @Test fun shopTasksUseProofLoopAndShowPageKnowsApp() {
        val s = src("AgentRunner.kt")
        assertTrue(s.contains("!shopGoal && !inApp && com.dk.assistant.tools.ToolAgent.enabled(svc)"))
        assertTrue(s.contains("ShowPage.app(svc, screen.packageName)"))
        assertFalse("स्क्रीन बंद है वाला टोकना नहीं", s.contains("DKState.reply(\"स्क्रीन देखना बंद है।"))
    }

    @Test fun languageNeverSwitchesWithoutYes() {
        assertTrue(LangLock.locked(Lang.AUTO))
        assertTrue(Lang.rule(Lang.AUTO).contains("LANGUAGE LOCK"))
    }
}
