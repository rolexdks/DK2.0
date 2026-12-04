package com.dk.assistant.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** नाम / दाम सब नकली (कोई असली ऐप / चीज़ नहीं) - सिर्फ़ ढाँचा जाँचते हैं */
class ShopCardsTest {
    private class Tree {
        val nodes = ArrayList<ShopCards.Node>()
        fun n(parent: Int, text: String, l: Int, t: Int, r: Int, b: Int, click: Boolean = false, strike: Boolean = false): Int {
            val id = nodes.size; nodes += ShopCards.Node(id, parent, text, l, t, r, b, click, strike); return id
        }
    }

    /** दो कार्ड एक ही कतार (grid) में; दूसरे में ₹ और अंक अलग नोड, कटा हुआ पुराना दाम भी */
    private fun grid(stepperOnFirst: Boolean = false): Tree {
        val t = Tree()
        val root = t.n(-1, "", 0, 0, 1080, 2000)
        val row = t.n(root, "", 0, 400, 1080, 1100)
        val c1 = t.n(row, "", 0, 400, 540, 1100, click = true)
        t.n(c1, "Item Alpha Fizzy Drink", 20, 700, 520, 760)
        t.n(c1, "300 ml", 20, 770, 200, 800)
        t.n(c1, "₹40", 20, 900, 120, 940)
        if (stepperOnFirst) { t.n(c1, "−", 300, 900, 340, 950, true); t.n(c1, "1", 350, 900, 380, 950); t.n(c1, "+", 390, 900, 430, 950, true) }
        else t.n(c1, "ADD", 300, 900, 500, 960, click = true)
        val c2 = t.n(row, "", 540, 400, 1080, 1100, click = true)
        t.n(c2, "Item Beta Cold Coffee Can", 560, 700, 1060, 760)
        t.n(c2, "180 ml", 560, 770, 700, 800)
        t.n(c2, "₹", 560, 900, 580, 940)
        t.n(c2, "50", 582, 900, 620, 940)
        t.n(c2, "₹60", 630, 900, 700, 940, strike = true)
        t.n(c2, "ADD", 840, 900, 1040, 960, click = true)
        // नीचे बचत वाली पट्टी (दाम नहीं)
        t.n(root, "₹10 OFF", 560, 650, 700, 690)
        return t
    }

    @Test fun readsEachCardSeparately() {
        val cs = ShopCards.cards(grid().nodes)
        assertEquals(2, cs.size)
        assertEquals("Item Alpha Fizzy Drink", cs[0].name); assertEquals(40, cs[0].price); assertEquals("300 ml", cs[0].qty)
        assertEquals("Item Beta Cold Coffee Can", cs[1].name)
        assertEquals("₹ और अंक अलग नोड = जोड़कर ₹50 (₹5 नहीं)", 50, cs[1].price)
        assertEquals("कटा हुआ पुराना दाम अलग", 60, cs[1].oldPrice)
        assertTrue(cs[0].addId != null && cs[1].addId != null && cs[0].addId != cs[1].addId)
    }

    @Test fun splitDigitsJoined() {
        val t = Tree(); val r = t.n(-1, "", 0, 0, 1080, 2000); val c = t.n(r, "", 0, 0, 540, 600, true)
        t.n(c, "Item Gamma Snack Pack", 10, 10, 500, 60)
        t.n(c, "₹5", 10, 100, 50, 140); t.n(c, "0", 51, 100, 70, 140)
        t.n(c, "ADD", 300, 100, 500, 150, true)
        val card = ShopCards.cards(t.nodes).single()
        assertEquals(50, card.price)
        assertTrue("जोड़ा हुआ दाम = स्क्रीनशॉट से दोबारा जाँच", card.suspicious)
    }

    @Test fun pickNamedElseFirst() {
        val cs = ShopCards.cards(grid().nodes)
        assertEquals("Item Beta Cold Coffee Can", ShopCards.pick(cs, "beta coffee")?.name)
        assertEquals("Item Alpha Fizzy Drink", ShopCards.pick(cs, "कुछ और")?.name)
    }

    @Test fun cartProofNeedsStepperOrCount() {
        val before = ShopCards.cards(grid().nodes)[0]
        val afterSame = ShopCards.cards(grid().nodes)
        assertFalse(ShopCards.added(before, afterSame, 0, 0))
        val afterStep = ShopCards.cards(grid(stepperOnFirst = true).nodes)
        assertTrue(afterStep[0].stepper)
        assertTrue(ShopCards.added(before, afterStep, 0, 0))
        assertTrue(ShopCards.added(before, afterSame, 1, 2))
        assertEquals("Item Alpha Fizzy Drink ₹40 में कार्ट में जुड़ गया।", ShopCards.addedLine(before))
    }

    @Test fun guessedPriceReplaced() {
        val cs = ShopCards.cards(grid().nodes)
        assertEquals("सही दाम = बात वैसी ही", "यह ₹50 का है", ShopCards.honestTalk("यह ₹50 का है", cs, ""))
        val fixed = ShopCards.honestTalk("यह ₹5 का है", cs, "")
        assertTrue(fixed.startsWith("स्क्रीन पर ऊपर के नतीजे") && fixed.contains("₹50") && !fixed.contains("₹5 "))
        assertEquals("बिना दाम वाली बात = वैसी ही", "खोज रही हूँ", ShopCards.honestTalk("खोज रही हूँ", cs, ""))
    }

    @Test fun noteHasAddIdsAndOldPrice() {
        val cs = ShopCards.cards(grid().nodes)
        val note = ShopCards.note(cs) { it + 100 }
        assertTrue(note.contains("ADD id=[") && note.contains("old/struck ₹60") && note.contains("₹50"))
        assertTrue(ShopCards.top(cs).contains("1) Item Alpha Fizzy Drink 300 ml — ₹40"))
    }

    @Test fun emptyScreen() {
        assertTrue(ShopCards.cards(emptyList()).isEmpty())
        assertNull(ShopCards.pick(emptyList(), "x"))
        assertEquals("", ShopCards.top(emptyList()))
    }
}
