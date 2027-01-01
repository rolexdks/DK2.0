package com.dk.assistant.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1 जनवरी 2027 (मालिक): "सर्च के बाद प्रोडक्ट स्क्रीन पर आए तो पहले उस पर टैप करे, पेज खुलने के बाद Add to cart ढूँढे और दबाए;
 * सूची वाला ADD एक बार में न चले तो दूसरी बार सीधे प्रोडक्ट पर टैप, अंदर Add to cart".
 */
class ProductPageCartJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    private fun n(id: Int, t: String, l: Int, top: Int, r: Int, b: Int) = ShopCards.Node(id, -1, t, l, top, r, b, true)

    @Test fun pageButtonRank() {
        assertEquals(2, ShopCards.pageAddRank("Add to Cart"))
        assertEquals(2, ShopCards.pageAddRank("ADD TO BAG"))
        assertEquals(2, ShopCards.pageAddRank("+ Add to cart"))
        assertEquals(2, ShopCards.pageAddRank("कार्ट में जोड़ें"))
        assertEquals(1, ShopCards.pageAddRank("ADD"))
        assertEquals(0, ShopCards.pageAddRank("Go to Cart"))
        assertEquals(0, ShopCards.pageAddRank("View cart"))
        assertEquals(0, ShopCards.pageAddRank("Added to cart"))
        assertEquals(0, ShopCards.pageAddRank("Buy Now"))
        assertEquals(0, ShopCards.pageAddRank("Add to Wishlist"))
    }

    @Test fun picksMainAddToCart() {
        val nodes = listOf(
            n(0, "ADD", 800, 900, 1000, 980),              // नीचे "और भी" वाले छोटे ADD
            n(1, "Add to Cart", 40, 2200, 540, 2340),       // पेज का मुख्य बटन
            n(2, "Buy Now", 560, 2200, 1040, 2340),
        )
        assertEquals(1, ShopCards.pageAddButton(nodes, 2400)?.id)
        assertNull(ShopCards.pageAddButton(listOf(n(0, "Go to cart", 0, 0, 100, 100)), 2400))
        // स्क्रीन से बाहर वाला नहीं
        assertNull(ShopCards.pageAddButton(listOf(n(0, "Add to cart", 0, 3000, 100, 3100)), 2400))
    }

    @Test fun openPointAwayFromAdd() {
        val c = ShopCards.Card("Red Bull 250 ml", "250 ml", 125, null, 5, false, false, 0, 300, 500, 900)
        val (x, y) = ShopCards.openPoint(c)
        assertEquals(250, x); assertEquals(500, y)
    }

    @Test fun wiring() {
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("if (!ok && sheet == null) ok = openAndAdd(addCard, cartBefore)"))
        assertTrue(r.contains("svc.pageCartButton()"))
        assertTrue(r.contains("ShopCards.OPEN_FLOW"))
        assertTrue(src("DKAccessibilityShop.kt").contains("internal fun DKAccessibilityService.pageCartButton(): Rect?"))
        assertTrue(ShopCards.OPEN_FLOW.contains("tap the product itself"))
    }
}
