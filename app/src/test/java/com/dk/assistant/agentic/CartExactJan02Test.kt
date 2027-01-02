package com.dk.assistant.agentic

import com.dk.assistant.agent.core.NameMatch
import com.dk.assistant.agent.core.ShopCards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 2 जनवरी 2027 (मालिक): "प्रोडक्ट सही खुलता है, पर सुझाव में आए किसी और प्रोडक्ट का ऐड टू कार्ट दबा देता है और बोलता है ऐड हो गया -
 * देखकर ऐड करे, फिर जाँचे वही प्रोडक्ट जुड़ा" + "फिर से ऐड करो बोलूँ तो बोलती है आप ऐड कर लो".
 */
class CartExactJan02Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    private val nodes = ArrayList<ShopCards.Node>()
    private fun n(parent: Int, text: String, l: Int, t: Int, r: Int, b: Int, click: Boolean = false): Int {
        val id = nodes.size; nodes += ShopCards.Node(id, parent, text, l, t, r, b, click, false); return id
    }

    /** Parle-G का पेज: ऊपर नाम / दाम, बीच में "Similar products" के दो पतले कार्ड (हर एक पर ADD), नीचे चिपकी "Add to cart" पट्टी */
    private fun page(withMain: Boolean): List<ShopCards.Node> {
        nodes.clear()
        val root = n(-1, "", 0, 0, 1080, 2400)
        n(root, "Parle-G Glucose Biscuits 800 g", 20, 300, 1060, 380)
        n(root, "₹90", 20, 400, 200, 450)
        n(root, "Similar products", 20, 1100, 600, 1160)
        val s1 = n(root, "", 20, 1200, 520, 1800, click = true)
        n(s1, "Parle Hide & Seek 200 g", 40, 1500, 500, 1560); n(s1, "₹40", 40, 1600, 140, 1650); n(s1, "ADD", 300, 1700, 480, 1760, true)
        val s2 = n(root, "", 560, 1200, 1060, 1800, click = true)
        n(s2, "Sunfeast Marie Light 250 g", 580, 1500, 1040, 1560); n(s2, "₹35", 580, 1600, 680, 1650); n(s2, "Add to cart", 840, 1700, 1040, 1760, true)
        if (withMain) {
            val bar = n(root, "", 0, 2200, 1080, 2400)
            n(bar, "₹90", 20, 2260, 200, 2320); n(bar, "Add to cart", 560, 2220, 1060, 2380, true)
        }
        return nodes.toList()
    }

    @Test fun pageButtonSkipsSuggestions() {
        val withMain = page(true)
        val main = ShopCards.pageAddButton(withMain, 2400, 1080)
        assertEquals("Add to cart", main?.text); assertEquals(2220, main?.t)
        // मुख्य बटन न दिखे = सुझाव वाला ADD कभी नहीं (पहले "Sunfeast ... Add to cart" चुन लेता था)
        assertEquals(null, ShopCards.pageAddButton(page(false), 2400, 1080))
        // चौड़ाई न दी तब भी "Similar products" के नीचे वाला नहीं
        assertEquals(null, ShopCards.pageAddButton(page(false), 2400))
        assertNotNull(ShopCards.pageAddButton(page(true), 2400))
    }

    @Test fun pageAddedOnlyAtMainButton() {
        val after = page(true).map { if (it.t == 2220) it.copy(text = "Go to cart") else it }
        assertTrue(ShopCards.pageAdded(after, 560, 2220, 1060, 2380))
        val stepper = page(true).filterNot { it.t == 2220 } + listOf(ShopCards.Node(90, 0, "−", 560, 2220, 700, 2380), ShopCards.Node(91, 0, "1", 760, 2220, 860, 2380))
        assertTrue(ShopCards.pageAdded(stepper, 560, 2220, 1060, 2380))
        // सुझाव वाले कार्ड पर "− 1 +" आया, मुख्य बटन वैसा ही = यह प्रोडक्ट नहीं जुड़ा
        val wrong = page(true).map { if (it.text == "ADD") it.copy(text = "−") else it }
        assertFalse(ShopCards.pageAdded(wrong, 560, 2220, 1060, 2380))
    }

    @Test fun strictNameInCart() {
        assertTrue(CartPage.hasItem("Your cart Parle-G Glucose Biscuits 800 g ₹90", "parle g"))
        assertFalse("सुझाव वाला Hide & Seek 'parle g' नहीं", CartPage.hasItem("Your cart Parle Hide & Seek 200 g ₹40", "parle g"))
        assertFalse("500 g का g नहीं गिनता", CartPage.hasItem("Your cart Parle Hide & Seek 500 g", "parle g"))
        assertFalse("सुझाव वाले हिस्से में दिखा = कार्ट में नहीं", CartPage.hasItem("Your cart Sunfeast Marie ₹35 You may also like Parle-G Glucose ₹90", "parle g"))
        assertTrue(CartPage.hasItem("Your cart Red Bull Energy Drink 250 ml ₹125", "red bull energy drink"))
        assertFalse(CartPage.hasItem("Your cart Diet Coke 300 ml", "red bull"))
        assertTrue(NameMatch.fits("Coca-Cola Diet Coke 300 ml", "diet coke"))
        assertFalse(NameMatch.fits("Coke Zero 300 ml", "diet coke"))
    }

    @Test fun wrongItemStricter() {
        val c = ShopCards.Card("Parle Hide & Seek 200 g", "200 g", 40, null, 5, false, false, 0, 0, 500, 600)
        assertTrue(ShopCards.wrongItem(c, "parle g"))
        assertFalse(ShopCards.wrongItem(c.copy(name = "Parle-G Glucose Biscuits"), "parle g"))
        assertTrue(ShopCards.wrongItem(c.copy(name = "Coke Zero"), "diet coke"))
        assertFalse(ShopCards.wrongItem(c.copy(name = "Coca-Cola Diet Coke"), "diet coke"))
        assertFalse("हिंदी-अंग्रेज़ी = मत रोको", ShopCards.wrongItem(c, "पारले जी"))
    }

    @Test fun againUsesLastItem() {
        assertTrue(SameApp.again("फिर से ऐड करो"))
        assertTrue(SameApp.again("दोबारा कार्ट में डाल दो"))
        assertTrue(SameApp.again("तुम ऐड करो"))
        assertTrue(SameApp.again("add it again"))
        assertFalse("नाम बोला = नया सामान", SameApp.again("फिर से पारले जी ऐड करो"))
        assertFalse(SameApp.again("फिर से सर्च करो"))
        assertFalse(SameApp.again("इसे मत ऐड करो"))
        assertTrue(SameApp.againGoal("parle g").startsWith("parle g सर्च करके"))
        assertTrue(SameApp.SELF_ADD.contains("आप ऐड कर लो"))
    }

    @Test fun handOffCaught() {
        assertTrue(SelfLook.cantSee("मैंने सर्च कर दिया है, स्क्रीन पर दिख रहा है, आप ऐड कर लीजिए"))
        assertTrue(SelfLook.cantSee("प्रोडक्ट खुला है, आप इसे कार्ट में ऐड कर लो"))
        assertTrue(SelfLook.cantSee("It is on the screen, you can add it"))
        assertFalse(SelfLook.cantSee("Parle-G कार्ट में जुड़ गया।"))
    }

    @Test fun wired() {
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("svc.pageAddedAt(rc)") && r.contains("cartPageSee(card.name)"))
        assertTrue(r.contains("SameApp.again(goal)") && r.contains("saveCartItem(") && r.contains("SameApp.SELF_ADD"))
        assertTrue(r.contains("return Pair(seen != false, null)"))
        assertTrue(src("DKAccessibilityShop.kt").contains("resources.displayMetrics.widthPixels"))
        assertTrue(src("agentic/CartPage.kt").contains("NameMatch.cutSuggestions(screen)"))
    }
}
