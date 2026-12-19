package com.dk.assistant.shop

import com.dk.assistant.agent.shop.ShopCore
import com.dk.assistant.agent.shop.ShopCore.Category
import com.dk.assistant.plus.FeatureFlags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 19 दिसंबर 2026: शॉपिंग / ग्रोसरी / फूड एजेंट (श्रेणी, ऐप चुनना, खोज + फ़िल्टर, Vision नतीजा, हाँ पर ही कार्ट) */
class ShopCoreTest {
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()
    private fun app(id: String) = ShopCore.APPS.first { it.id == id }

    @Test fun category() {
        assertEquals(Category.GROCERY, ShopCore.category("Zepto से एक किलो चीनी मँगाओ"))
        assertEquals(Category.GROCERY, ShopCore.category("एक किलो चीनी मँगाओ"))
        assertEquals(Category.FOOD, ShopCore.category("वेज पिज़्ज़ा ऑर्डर करो"))
        assertEquals(Category.FOOD, ShopCore.category("Zomato से बिरयानी मंगवाओ"))
        assertEquals(Category.SHOPPING, ShopCore.category("9 नंबर के Nike के जूते चाहिए"))
        assertEquals(Category.SHOPPING, ShopCore.category("Flipkart पर फ़ोन कवर ऑर्डर करो"))
        assertNull(ShopCore.category("आज मौसम कैसा है"))
    }

    @Test fun wants() {
        assertTrue(ShopCore.wants("Zepto से एक किलो चीनी मँगाओ"))
        assertTrue(ShopCore.wants("वेज पिज़्ज़ा ऑर्डर करो"))
        assertTrue(ShopCore.wants("order nike shoes size 9"))
        assertFalse(ShopCore.wants("मेरा ऑर्डर कहाँ पहुँचा"))
        assertFalse(ShopCore.wants("पिज़्ज़ा कैसे बनाते हैं"))
        assertFalse(ShopCore.wants("आज मौसम कैसा है"))
        assertFalse(ShopCore.wants("Zepto खोलो"))
        assertFalse("कई चीज़ों की सूची = पुराना एजेंट", ShopCore.wants("दूध, ब्रेड और अंडे मँगाओ"))
    }

    @Test fun namedApps() {
        assertEquals("instamart", ShopCore.namedApp("Swiggy Instamart से दूध मँगाओ")?.id)
        assertEquals("swiggy", ShopCore.namedApp("स्विगी से बिरयानी")?.id)
        assertEquals("blinkit", ShopCore.namedApp("ब्लिंकिट से दूध")?.id)
        assertNull(ShopCore.namedApp("दूध मँगाओ"))
    }

    @Test fun chooseAndAsk() {
        val phone = listOf(app("blinkit"), app("zepto"))
        val c = ShopCore.choose("एक किलो चीनी मँगाओ", Category.GROCERY, phone)
        assertTrue("दो ऐप = पूछो", c.ask); assertNull(c.app)
        assertTrue(ShopCore.askLine(Category.GROCERY, phone).contains("Blinkit") && ShopCore.askLine(Category.GROCERY, phone).contains("Zepto"))
        assertEquals("zepto", ShopCore.choose("Zepto से चीनी मँगाओ", Category.GROCERY, phone).app?.id)
        val one = ShopCore.choose("चीनी मँगाओ", Category.GROCERY, listOf(app("blinkit")))
        assertFalse(one.ask); assertEquals("blinkit", one.app?.id)
        val miss = ShopCore.choose("Zepto से चीनी मँगाओ", Category.GROCERY, listOf(app("blinkit")))
        assertEquals("zepto", miss.missing?.id); assertEquals("blinkit", miss.app?.id)
        assertNull(ShopCore.choose("चीनी मँगाओ", Category.GROCERY, emptyList()).app)
        val installed = setOf("com.grofers.customerapp", "in.swiggy.android")
        assertEquals(listOf("blinkit", "instamart"), ShopCore.installedApps(Category.GROCERY) { it in installed }.map { it.id })
    }

    @Test fun pickAnswer() {
        val opts = listOf(app("blinkit"), app("zepto"))
        assertEquals("zepto", ShopCore.pickAnswer("ज़ेप्टो में", opts)?.id)
        assertEquals("blinkit", ShopCore.pickAnswer("blinkit", opts)?.id)
        assertEquals("zepto", ShopCore.pickAnswer("दूसरा वाला", opts)?.id)
        assertEquals("blinkit", ShopCore.pickAnswer("पहला", opts)?.id)
        assertNull(ShopCore.pickAnswer("पता नहीं", opts))
        assertNull(ShopCore.pickAnswer("", opts))
    }

    @Test fun filters() {
        val f = ShopCore.filters("9 नंबर के Nike के जूते चाहिए 3000 रुपये से कम")
        assertEquals("9", f.size); assertEquals("Nike", f.brand); assertEquals(3000, f.maxPrice)
        assertEquals("M", ShopCore.filters("size M की टी-शर्ट").size)
        assertEquals(500, ShopCore.filters("under 500 earphones").maxPrice)
        assertEquals(true, ShopCore.filters("वेज पिज़्ज़ा ऑर्डर करो").veg)
        assertEquals(false, ShopCore.filters("नॉन वेज बिरयानी मंगवाओ").veg)
        assertNull(ShopCore.filters("एक किलो चीनी").veg)
        assertTrue(ShopCore.filters("एक किलो चीनी मँगाओ").empty)
        assertTrue(f.forAgent().contains("size 9") && f.forAgent().contains("Nike") && f.forAgent().contains("3000"))
    }

    @Test fun query() {
        assertTrue(ShopCore.query("Zepto से एक किलो चीनी मँगाओ").contains("sugar"))
        val q = ShopCore.query("9 नंबर के Nike के जूते चाहिए 3000 रुपये से कम")
        assertTrue(q, q.startsWith("Nike"))
        assertFalse(q, q.contains("3000") || q.contains("चाहिए") || q.contains("नंबर"))
        val p = ShopCore.query("Zomato से वेज पिज़्ज़ा ऑर्डर करो")
        assertTrue(p, p.contains("पिज़्ज़ा") || p.lowercase().contains("pizza"))
        assertFalse(p, p.lowercase().contains("zomato") || p.contains("ऑर्डर"))
    }

    @Test fun searchGoalNeverAdds() {
        val g = ShopCore.searchGoal(app("zepto"), "sugar 1 kg", ShopCore.Filters(brand = "Tata"))
        assertTrue(g.contains("\"sugar 1 kg\"") && g.contains("brand Tata") && g.contains("do NOT tap Add") && g.contains("never checkout or pay"))
        assertTrue(ShopCore.CART_BUTTON.containsMatchIn("Add to cart"))
        assertTrue(ShopCore.CART_BUTTON.containsMatchIn("ADD"))
        assertTrue(ShopCore.CART_BUTTON.containsMatchIn("Place order"))
        assertFalse(ShopCore.CART_BUTTON.containsMatchIn("Search"))
    }

    @Test fun visionResult() {
        val r = ShopCore.parseResult("```json\n{\"found\":true,\"name\":\"Tata Salt 1 kg\",\"price\":\"₹28\",\"image\":\"सफ़ेद-नीला पैकेट\",\"add_x\":870,\"add_y\":420}\n```")
        assertNotNull(r); r!!
        assertTrue(r.found && r.hasAdd); assertEquals("Tata Salt 1 kg", r.name); assertEquals("₹28", r.price)
        val line = ShopCore.offerLine(r)
        assertTrue(line.contains("Tata Salt 1 kg") && line.contains("₹28") && line.contains("सफ़ेद-नीला पैकेट"))
        assertTrue(line.endsWith("क्या यह सही है, कार्ट में जोड़ूँ?"))
        assertFalse(ShopCore.parseResult("{\"found\":false,\"name\":\"\"}")!!.found)
        assertNull(ShopCore.parseResult("माफ़ करें")); assertNull(ShopCore.parseResult(null))
        assertTrue(ShopCore.resultPrompt("sugar", ShopCore.Filters(), "", true).contains("0..1000"))
    }

    @Test fun coordinatesAndAddButton() {
        assertEquals(540 to 1200, ShopCore.scalePoint(500, 500, 1080, 2400))
        assertEquals(939 to 1008, ShopCore.scalePoint(870, 420, 1080, 2400))
        assertNull(ShopCore.scalePoint(1001, 10, 1080, 2400)); assertNull(ShopCore.scalePoint(-1, 10, 1080, 2400))
        assertTrue(ShopCore.isAddLabel("ADD")); assertTrue(ShopCore.isAddLabel("Add to cart")); assertTrue(ShopCore.isAddLabel("+ Add"))
        assertFalse(ShopCore.isAddLabel("Added to cart")); assertFalse(ShopCore.isAddLabel("Pay ₹200")); assertFalse(ShopCore.isAddLabel(""))
        assertTrue(ShopCore.addedLine("चीनी").contains("कार्ट में जोड़ दिया"))
    }

    @Test fun wiring() {
        val runner = src("AgentRunner.kt")
        val a = runner.indexOf("if (runLayered(goal, note)) return"); val b = runner.indexOf("if (runShopAgent(goal, note)) return")
        assertTrue("शॉपिंग एजेंट परतों वाली कतार के बाद", a in 0 until b)
        assertTrue(runner.contains("ShopAgent.enabled(svc)"))
        val agent = src("agent/shop/ShopAgent.kt")
        assertTrue("हाँ पर ही कार्ट", agent.contains("ConfirmGate.isYes(ans)") && agent.indexOf("ConfirmGate.isYes(ans)") < agent.indexOf("tapAdd(r, sw, sh)"))
        assertTrue("खोज के दौरान Add नहीं", agent.contains("stopAt = ShopCore.CART_BUTTON"))
        val h = src("agent/hybrid/HybridAgent.kt")
        assertTrue(h.contains("private val stopAt: Regex? = null"))
        assertTrue("trailing lambda वाला पुराना call चले", h.indexOf("private val stopAt") < h.indexOf("private val say: suspend (String) -> Unit"))
        assertNotNull(FeatureFlags.ALL.firstOrNull { it.key == FeatureFlags.SHOP_AGENT })
        assertEquals("plus_shop_agent", FeatureFlags.SHOP_AGENT)
        assertTrue(src("SettingsBrain.kt").contains("shopAgentCard()"))
    }
}
