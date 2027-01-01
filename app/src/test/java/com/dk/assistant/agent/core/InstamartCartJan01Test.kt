package com.dk.assistant.agent.core

import com.dk.assistant.agentic.AgenticCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1 जनवरी 2027 (मालिक का DK 3.674 लॉग, Instamart): "add button" दबाया -> "ADD टैप ही नहीं हुआ", कार्ड का नाम "remove one quantity",
 * पहली बार सर्च से पहले ₹8 वाली ग़लत चीज़ जुड़ी; "3 नहीं 5 बार, हर बार बदलकर"; Chrome / लॉगिन पर "मेरे पास कमांड नहीं".
 */
class InstamartCartJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    private val nodes = ArrayList<ShopCards.Node>()
    private fun n(parent: Int, text: String, l: Int, t: Int, r: Int, b: Int, click: Boolean = false): Int {
        val id = nodes.size; nodes += ShopCards.Node(id, parent, text, l, t, r, b, click, false); return id
    }

    private fun card(added: Boolean): List<ShopCards.Node> {
        nodes.clear()
        val root = n(-1, "", 0, 0, 1080, 2000)
        val c = n(root, "", 0, 400, 540, 1100, click = true)
        n(c, "Red Bull Energy Drink", 20, 700, 520, 760)
        n(c, "250 ml", 20, 770, 200, 800)
        n(c, "₹50", 20, 900, 120, 940)
        if (added) {
            n(c, "remove one quantity", 300, 900, 340, 950, true); n(c, "1", 350, 900, 380, 950); n(c, "add one more quantity", 390, 900, 430, 950, true)
        } else n(c, "add button", 300, 900, 500, 960, click = true)
        return nodes.toList()
    }

    @Test fun instamartLabels() {
        assertTrue(ShopCards.isAddLabel("add button") && ShopCards.isAddLabel("ADD") && ShopCards.isAddLabel("Add to cart"))
        assertTrue(ShopCards.isMinus("remove one quantity") && ShopCards.isMinus("−") && ShopCards.isMinus("Decrease quantity"))
        assertTrue(ShopCards.isPlus("add one more quantity") && ShopCards.isPlus("add one quantity") && ShopCards.isPlus("+"))
        assertFalse(ShopCards.isPlus("add button"))
        assertFalse(ShopCards.isAddLabel("Search for products") || ShopCards.isAddLabel("Address"))
        assertTrue(ShopCards.isAddTap("click", "add button"))
    }

    @Test fun cardFoundAndProvedAfterAdd() {
        val before = ShopCards.cards(card(false))
        assertEquals(1, before.size)
        assertNotNull(before[0].addId)
        assertFalse(before[0].stepper)
        assertEquals("Red Bull Energy Drink", before[0].name)
        val after = ShopCards.cards(card(true))
        assertTrue(after.isNotEmpty() && after[0].stepper)
        assertFalse(after[0].name.contains("remove"))
        assertNotNull(ShopCards.inCart(after, "Red Bull"))
        assertNull(ShopCards.inCart(before, "Red Bull"))
    }

    @Test fun wrongItemBlocked() {
        val c = ShopCards.cards(card(false))[0]
        assertFalse(ShopCards.wrongItem(c, "Red Bull 125"))
        assertTrue(ShopCards.wrongItem(c.copy(name = "Tata Salt Iodized"), "Red Bull"))
        assertFalse(ShopCards.wrongItem(c.copy(name = "Tata Salt Iodized"), "रेड बुल"))   // हिंदी-अंग्रेज़ी का फ़र्क = मत रोको
        val src = src("AgentRunner.kt")
        assertTrue(src.contains("wrongAddNote(") && src.contains("scan.cardAround(id)"))
    }

    @Test fun fiveDifferentTries() {
        assertEquals(5, AgenticCore.CART_TRIES)
        val ways = (1..5).map { AgenticCore.cartWay(it, "Red Bull") }
        assertEquals(5, ways.toSet().size)
        assertTrue(ways.all { it.contains("NOT in the cart") && it.contains("Do NOT repeat") })
        assertNull(AgenticCore.otherWay(1))
        assertTrue(AgenticCore.otherWay(2)!!.contains("change the way"))
        assertEquals(5, AgenticCore.limits(false).stuckFails)
    }

    @Test fun chromeLoginNeverRefused() {
        assertTrue(AgenticCore.CAN_DO.contains("login (Google") && AgenticCore.CAN_DO.contains("मुझे नहीं आता"))
        assertTrue(AgenticCore.TAIL_ON.contains(AgenticCore.CAN_DO))
        val diet = src("LiveDiet.kt")
        val lite = src("LivePromptLite.kt")
        assertTrue(diet.contains("Chrome / links / install / login / typing") && !lite.contains("install or open links"))
    }

    @Test fun speakOnlyAfterTheStepReallyHappened() {
        val click = org.json.JSONObject().put("type", "click")
        assertEquals("सर्च बार पर टैप कर दिया।", AgenticCore.past(click, "Search for products", "OK"))
        assertTrue(AgenticCore.past(click, "add button", "OK")!!.startsWith("ADD दबा दिया"))
        assertNull(AgenticCore.past(click, "add button", "ERROR: not found"))
        assertEquals("Instamart खुल गया।", AgenticCore.past(org.json.JSONObject().put("type", "open_app").put("name", "Instamart"), "", "OPENED"))
        val type = org.json.JSONObject().put("type", "type").put("text", "Red Bull")
        assertTrue(AgenticCore.verified(type, "Search", "Search Red Bull"))
        assertFalse(AgenticCore.verified(type, "Search", "Search"))
        assertFalse(AgenticCore.verified(click, "Home Cart", "Home  Cart"))
        assertTrue(AgenticCore.verified(click, "Home", "Red Bull ₹50 ADD"))
        val ar = src("AgentRunner.kt")
        assertTrue(ar.contains("checkedTwice(a, seen, secret)") && ar.contains("afterStep(a, r, seenScreen, results)") && ar.contains("!earlySay"))
        assertTrue(ar.contains("recheck(goal, addCard, scan, cartBefore, results)"))
    }
}
