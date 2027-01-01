package com.dk.assistant.agentic

import com.dk.assistant.agent.core.ShopCards
import com.dk.assistant.caption.CaptionCore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1 जनवरी 2027 (मालिक): "जो सच में हो रहा था वही बोले", "कार्ट में ऐड कर देता है पर बोलता है पुष्टि नहीं मिली",
 * "Blinkit में दूसरा प्रोडक्ट - वेबसाइट से बता देता है", "पॉपअप पहले हटाए", "बॉक्स में एक समय पर एक ही बात", मोटा तीर.
 */
class TruthfulStepsJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }
    private fun card(name: String, stepper: Boolean) = ShopCards.Card(name, "", 100, null, if (stepper) null else 1, stepper, false, 0, 0, 10, 10)

    @Test fun afterSaysOnlyRealResult() {
        assertEquals("Blinkit खुल गया।", AgenticCore.after(JSONObject().put("type", "open_app").put("name", "Blinkit"), "OK"))
        assertEquals("सर्च के नतीजे आ गए।", AgenticCore.after(JSONObject().put("type", "app_search"), "OK"))
        assertNull(AgenticCore.after(JSONObject().put("type", "click"), "OK"))
    }

    @Test fun stepQueueKeepsOrder() {
        val q = WorkFlow.StepQueue(3)
        listOf("a", "a", "b", "c", "d").forEach { q.add(it) }
        assertEquals(3, q.size())
        assertEquals("b", q.next()); assertEquals("c", q.next()); assertEquals("d", q.next()); assertNull(q.next())
    }

    @Test fun liveSaysExactWords() {
        val n = WorkFlow.liveStepNote("Blinkit खोल रहा हूँ।")
        assertTrue(n.contains("Blinkit खोल रहा हूँ।") && n.contains("never say it is finished") && n.contains("no tool call"))
        assertTrue(WorkFlow.AGENTIC_STARTED.contains("ठीक है"))
        assertTrue(AgenticCore.TAIL_ON.contains("web_search") && AgenticCore.TAIL_ON.contains("ठीक है"))
    }

    @Test fun inCartNeedsStepperOnTheRightItem() {
        val cards = listOf(card("Diet Coke 300 ml", true), card("Red Bull Energy Drink 250 ml", false))
        assertEquals("Diet Coke 300 ml", ShopCards.inCart(cards, "Diet Coke")?.name)
        assertNull("ADD अभी भी दिख रहा = कार्ट में नहीं", ShopCards.inCart(cards, "Red Bull"))
        assertNull(ShopCards.inCart(cards, ""))
        assertTrue(ShopCards.isAddTap("click", "ADD"))
        assertFalse(ShopCards.isAddTap("scroll", "ADD"))
    }

    @Test fun shopSearchStaysInsideTheApp() {
        assertEquals("Blinkit ऐप में Red Bull भी ऐड कर दो", AgenticCore.inAppSearch("web_search", "Red Bull भी ऐड कर दो", "Red Bull", "Blinkit"))
        assertEquals("ब्लिंकिट में Red Bull सर्च करो", AgenticCore.inAppSearch("shop_search", "ब्लिंकिट में Red Bull सर्च करो", "Red Bull", null))
        assertNull("कोई दुकान-ऐप नहीं", AgenticCore.inAppSearch("web_search", "आज का मौसम", "weather", null))
        assertNull("तुलना = वेब ठीक", AgenticCore.inAppSearch("web_search", "Blinkit और Zepto पर दाम compare करो", "", null))
        assertNull(AgenticCore.inAppSearch("phone_task", "x", "y", "Blinkit"))
        assertEquals("Blinkit", AgenticCore.shopAppName("com.grofers.customerapp"))
        assertNull(AgenticCore.shopAppName("com.whatsapp"))
    }

    @Test fun popupPickerIsSafe() {
        assertEquals(1, AgenticCore.popupClose(listOf("ADD", "Not now", "Allow")))
        assertEquals(0, AgenticCore.popupClose(listOf("अभी नहीं")))
        assertEquals(-1, AgenticCore.popupClose(listOf("Allow", "Close", "Add to cart", "Cancel")))
    }

    @Test fun captionShowsOnlyNow() {
        val f = CaptionCore.Feed()
        f.user("Blinkit पर Red Bull ऐड करो", 1)
        assertEquals(listOf("Blinkit पर Red Bull ऐड करो"), CaptionCore.focus(f.items).map { it.text })
        f.dk("ठीक है।", 2); f.dk("Blinkit खोल रहा हूँ।", 3)
        assertEquals(listOf("Blinkit खोल रहा हूँ।"), CaptionCore.focus(f.items).map { it.text })
        assertEquals("काम पूरा हो गया। Red Bull ₹125", CaptionCore.cardText(CaptionCore.Result(true, "Red Bull ₹125", 1)))
        assertEquals("Red Bull कार्ट में जुड़ गया।", CaptionCore.cardText(CaptionCore.Result(true, "Red Bull कार्ट में जुड़ गया।", 1)))
    }

    @Test fun wired() {
        val ar = src("AgentRunner.kt")
        assertTrue(ar.contains("narrateStep(a, \"OK\"") && ar.contains("AgenticCore.after(a, r)"))
        assertTrue(ar.contains("ShopCards.inCart(svc.shopScan().cards, want)") && ar.contains("cartProof(") && ar.contains("AgenticCore.popupClose("))
        assertTrue(ar.contains("lean = !agOn"))
        assertTrue(src("agentic/TapCursor.kt").contains("FAST_MS"))
        assertTrue(src("agent/hybrid/SkyCursorView.kt").contains("CornerPathEffect"))
        assertTrue(src("GeminiLiveTools.kt").contains("AgenticCore.inAppSearch(name,"))
        assertTrue(src("caption/LiveCaption.kt").contains("CaptionCore.focus(items)"))
    }
}
