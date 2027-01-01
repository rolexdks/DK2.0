package com.dk.assistant.agent

import com.dk.assistant.agent.core.ShopQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 4 दिसंबर 2026 मालिक (Universal Android Agent): "पूरी बात Search Box में मत डालो -
 * 'मुझे एक किलो चीनी चाहिए' = 'Sugar 1 kg'", "गलत product cart में मत डालो", "एक साथ कई blind clicks नहीं".
 */
class ShopQueryTest {
    @Test fun hindiBecomesShortEnglishQuery() {
        assertEquals("sugar 1 kg", ShopQuery.forSearch("मुझे एक किलो चीनी चाहिए"))
        assertEquals("atta 500 g", ShopQuery.forSearch("आधा किलो आटा"))
        assertEquals("milk 2 l", ShopQuery.forSearch("दो लीटर दूध"))
        assertEquals("rice 5 kg", ShopQuery.forSearch("5 किलो चावल मंगाओ"))
        assertEquals("tea 250 g", ShopQuery.forSearch("250 ग्राम चाय पत्ती"))
        assertEquals("eggs 1 dozen", ShopQuery.forSearch("एक दर्जन अंडे"))
        assertEquals("potato", ShopQuery.forSearch("आलू चाहिए"))
    }

    @Test fun englishAndUnknownStaySame() {
        assertEquals("black t-shirt under 500", ShopQuery.forSearch("black t-shirt under 500"))
        assertEquals("Sugar 1 kg", ShopQuery.forSearch("Sugar 1 kg"))
        // सूची में नहीं = अंदाज़े से कुछ और नहीं
        assertEquals("कोई अनजानी चीज़", ShopQuery.forSearch("कोई अनजानी चीज़"))
    }

    @Test fun wholeWordsOnly() {
        assertNull(ShopQuery.item("यह काम करवा दो"))      // "करवा" में "रवा" (sooji) नहीं
        assertNull(ShopQuery.qty("गाना लगाओ"))             // अकेला "l" / "g" बिना अंक नहीं
        assertEquals("1 kg", ShopQuery.qty("किलो चीनी"))
    }

    @Test fun retriesWithNameThenHindi() {
        assertEquals(listOf("sugar", "चीनी"), ShopQuery.retries("एक किलो चीनी"))
        assertTrue(ShopQuery.retries("नमस्ते").isEmpty())
        val rule = ShopQuery.agentRule("मुझे एक किलो चीनी चाहिए")
        assertTrue(rule.contains("SHOP SEARCH RULE") && rule.contains("\"sugar 1 kg\""))
        assertTrue(rule.contains("never the user's whole sentence") && rule.contains("do NOT add anything else"))
        assertTrue(rule.contains("only in Hindi"))
    }

    @Test fun shopGoalAndApps() {
        assertTrue(ShopQuery.shopGoal("ज़ेप्टो से एक किलो चीनी मँगाओ"))
        assertTrue(ShopQuery.shopGoal("blinkit pe doodh order karo"))
        assertFalse(ShopQuery.shopGoal("चीनी कितनी मीठी होती है"))
        assertTrue(ShopQuery.shopApp("com.zeptoconsumerapp"))
        assertTrue(ShopQuery.shopApp("in.swiggy.android"))
        assertFalse(ShopQuery.shopApp("com.whatsapp"))
        assertFalse(ShopQuery.shopApp("com.google.android.youtube"))
        assertTrue(ShopQuery.movesScreen("click") && ShopQuery.movesScreen("tap"))
        assertFalse(ShopQuery.movesScreen("type"))   // लिखना + Enter एक साथ चलें
    }

    @Test fun cartNeedsRealChange() {
        // कार्ट में पहले से सामान: "View cart" पहले भी था = जुड़ा नहीं (पुरानी गलती)
        val before = "[1] Sugar 1 kg\n[2] ADD\n[9] 2 items\n[10] ₹120\n[11] View cart"
        assertFalse(ShopQuery.cartAdded(before, before))
        // Add के बाद गिनती बढ़ी (Zepto / Blinkit का नीचे वाला बार)
        assertTrue(ShopQuery.cartAdded(before, "[1] Sugar 1 kg\n[2] -\n[3] 1\n[4] +\n[9] 3 items\n[10] ₹165\n[11] View cart"))
        // पहली बार "View cart" आया
        assertTrue(ShopQuery.cartAdded("[1] Sugar 1 kg\n[2] ADD", "[1] Sugar 1 kg\n[5] 1 item | ₹45\n[6] View cart"))
        // साफ़ संदेश
        assertTrue(ShopQuery.cartAdded("[1] Add to cart", "[3] Added to cart\n[4] GO TO CART"))
        // खोज के नतीजों की गिनती कार्ट नहीं
        assertFalse(ShopQuery.cartAdded("[1] Search", "[1] Showing 24 items\n[2] ₹45\n[3] ADD"))
        assertFalse(ShopQuery.cartAdded("[1] Add to cart\n[2] Buy now", "[1] Add to cart\n[2] Buy now"))
    }

    @Test fun hooksInSource() {
        val launcher = src("AppLauncher.kt")
        assertTrue(launcher.contains("val q = com.dk.assistant.agent.core.ShopQuery.forSearch(q0)"))
        val screen = src("DKAccessibilityScreen.kt")
        assertTrue(screen.contains("ShopQuery.shopApp(pkg)") && screen.contains("ShopQuery.forSearch(q0)"))
        val runner = src("AgentRunner.kt")
        assertTrue(runner.contains("ShopQuery.agentRule(goal)"))
        assertTrue(runner.contains("ShopQuery.cartGrew(addTapCount, base, svc.readScreen().text)"))
        assertTrue(runner.contains("if (shopGoal && moved)") && runner.contains("ShopQuery.SKIP_NOTE"))
        assertTrue(runner.contains("CART RULE"))   // पुराना नियम बना रहे
    }

    private fun src(p: String) = File("src/main/java/com/dk/assistant/$p").readText()
}
