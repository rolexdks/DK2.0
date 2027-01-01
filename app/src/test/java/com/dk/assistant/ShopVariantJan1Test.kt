package com.dk.assistant

import com.dk.assistant.agent.core.ShopCards
import com.dk.assistant.agent.core.VariantSheet
import com.dk.assistant.agent.hybrid.AgentCursor
import com.dk.assistant.agentic.AgenticCore
import com.dk.assistant.agentic.SelfLook
import com.dk.assistant.agentic.TapCursor
import com.dk.assistant.voicereport.VoiceReportCore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1 जनवरी 2027: Blinkit साइज़-खिड़की, Flipkart प्रोडक्ट पहले, खुद screenshot, हर कदम बोलना, Skydive cursor, issue #780 */
class ShopVariantJan1Test {
    private fun card(name: String, qty: String, price: Int, t: Int, add: Int? = t, stepper: Boolean = false) =
        ShopCards.Card(name, qty, price, null, add, stepper, false, 0, t, 1000, t + 100)

    private val tapped = card("Red Bull Energy Drink", "250 ml", 125, 900)
    private val results = listOf(tapped, card("XTCY Mango Sugar Free", "250 ml", 99, 1200))
    private val sheet = listOf(
        card("Red Bull Energy Drink", "250 ml", 125, 1500),
        card("Red Bull Energy Drink", "3 x 250 ml", 370, 1650),
        card("Red Bull Energy Drink", "6 x 250 ml", 720, 1800),
    )

    @Test fun sheetIsSeen() {
        val rows = VariantSheet.rows(tapped, results, results + sheet)
        assertEquals(3, rows.size)
        // सामान्य नतीजे (नई पंक्तियाँ नहीं) = खिड़की नहीं
        assertTrue(VariantSheet.rows(tapped, results, results).isEmpty())
        // एक ही साइज़ = खिड़की नहीं
        assertTrue(VariantSheet.rows(tapped, results, results + sheet.take(1)).isEmpty())
    }

    @Test fun picksWhatOwnerSaid() {
        val rows = VariantSheet.rows(tapped, results, results + sheet)
        assertEquals("250 ml", VariantSheet.choose(rows, "रेड बुल सिंगल एक ही पीस ऐड करना")!!.qty)
        assertEquals("3 x 250 ml", VariantSheet.choose(rows, "red bull ट्रिपल वाला कार्ट में डालो")!!.qty)
        assertEquals("6 x 250 ml", VariantSheet.choose(rows, "रेड बुल 6 पैक ऐड करो")!!.qty)
        assertEquals("250 ml", VariantSheet.choose(rows, "ब्लिंकिट से रेड बुल मँगाओ")!!.qty)   // कुछ न बोला = सिंगल
        assertEquals(1, VariantSheet.wantPack("सिंगल"))
        assertEquals(6, VariantSheet.wantPack("छह पीस वाला"))
        assertNull(VariantSheet.wantPack("रेड बुल"))
        assertEquals(3, VariantSheet.packOf(card("x", "Pack of 3", 1, 0)))
    }

    @Test fun addedOnlyWithProof() {
        val row = sheet[0]
        assertFalse(VariantSheet.added(row, sheet, 0, 0))
        assertTrue(VariantSheet.added(row, listOf(row.copy(stepper = true, addId = null)) + sheet.drop(1), 0, 0))
        assertTrue(VariantSheet.added(row, sheet, 0, 1))
    }

    @Test fun runnerUsesSheetAndSpeaksEveryStep() {
        val src = File("src/main/java/com/dk/assistant/AgentRunner.kt").readText()
        assertTrue(src.contains("sheetAdd(goal, addCard, scan, cartBefore, results)"))
        assertTrue(src.contains("private suspend fun sheetAdd("))
        // हर मोड में कदम-बोल (एजेंटिक चालू न हो तब भी)
        assertFalse(src.contains("if (agOn && !silent) sayQuick(line) else if (agOn) stepSink"))
        assertTrue(src.contains("SelfLook.gaveUp(resp)"))
        val q = com.dk.assistant.agent.core.ShopQuery.agentRule("flipkart se phone cover cart me add karo")
        assertTrue(q.contains("First TAP THAT PRODUCT") && q.contains("'Minutes'") && q.contains("size / pack sheet"))
    }

    @Test fun looksBeforeGivingUp() {
        assertTrue(SelfLook.cantSee("boss, मुझे स्क्रीन पर Red Bull नहीं दिख रहा"))
        assertTrue(SelfLook.cantSee("आप एक बार टैप कर देंगे?"))
        assertTrue(SelfLook.cantSee("बताइए कहाँ टैप करना है?"))
        assertTrue(SelfLook.cantSee("I can't find the button"))
        assertFalse(SelfLook.cantSee("Red Bull कार्ट में जुड़ गया।"))
        val ask = JSONObject().put("say", "").put("actions", JSONArray().put(JSONObject().put("type", "ask").put("question", "कहाँ टैप करूँ?")))
        assertTrue(SelfLook.gaveUp(ask))
        assertTrue(SelfLook.line(true).contains("स्क्रीनशॉट"))
    }

    @Test fun cleanNames() {
        assertEquals("Send", AgenticCore.cleanLabel("View (Send)"))
        assertEquals("", AgenticCore.cleanLabel("ViewGroup (4)"))
        assertEquals("Add to cart", AgenticCore.cleanLabel("Add to cart {clickable}"))
        val d = com.dk.assistant.auto.AutoSafety.describe(JSONObject().put("type", "tap").put("x", 1).put("y", 1), "")
        assertTrue(d.contains("दबाना"))
    }

    @Test fun skyCursor() {
        assertEquals("\"Add to cart\" पर टैप", TapCursor.pillText("click", "Add to cart"))
        assertEquals("लिख रहे", TapCursor.pillText("type", "Password"))
        assertEquals("स्क्रॉल", TapCursor.pillText("swipe", ""))
        val near = AgentCursor.travelMs(20.0, 350); val far = AgentCursor.travelMs(1500.0, 350)
        assertTrue(near in 175..350 && far > near && far <= 770)
        val v = File("src/main/java/com/dk/assistant/agent/hybrid/SkyCursorView.kt").readText()
        assertTrue(v.contains("fun pulse()") && v.contains("BlurMaskFilter") && v.contains("fun label("))
        assertTrue(File("src/main/java/com/dk/assistant/agent/hybrid/AgentCursor.kt").readText().contains("FLAG_NOT_TOUCHABLE"))
    }

    @Test fun issue780NoReplyTrustsLiveCounter() {
        var now = 1_000L
        val r = VoiceReportCore.Recorder { now }
        r.begin()
        now += 3_000; r.turn("ब्लिंकिट ओपेन करो रेड बुल सर्च करो", "")
        now += 3_000; r.turn("उसे कार्ड में अड कर दो", "ठीक है, Blinkit खोलकर Red Bull सर्च कर रही हूँ")
        now += 3_000; r.turn("नहीं", "")
        now += 3_000; r.turn("home screen par aao", "आ गई")
        now += 1_000
        val s = r.end("stop", false, mapOf("noReplyTurns" to 0L), VoiceReportCore.Net("WiFi", "FAST", 30000, true), "stats")!!
        assertTrue(VoiceReportCore.problems(s).none { it.key == "noreply" })
        val s2 = r.let { VoiceReportCore.problems(s.copy(counters = emptyMap())) }
        assertTrue(s2.none { it.key == "noreply" })   // अगली बारी में जवाब आया / "नहीं" के बाद नई बात
    }

    @Test fun visionHasDeadline() {
        assertTrue(com.dk.assistant.ScreenLook.ALL_MS <= 25_000 && com.dk.assistant.ScreenLook.ONE_MS < com.dk.assistant.ScreenLook.ALL_MS)
    }
}
