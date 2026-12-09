package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 9 दिसंबर 2026 (मालिक): कोई भी चीज़ - Amazon / Flipkart... पर दाम, एक-एक ऐप करके या वेबसाइट से, फिर तुलना */
class PriceCompareTest {

    private val owner = "डीके, मुझे मोटो एच। नियो का प्राइस मुझे बताओ, सर्च करके अमेज़न पे सर्च करके बताओ, और फ्लिपकार्ट पर भी, " +
        "दोनों पे सर्च करो और कंपेयर करो किस पे कितना है"

    @Test fun ownerSentenceBecomesOneItemPerShopInSpokenOrder() {
        val a = PriceCompare.parse(owner)
        assertNotNull(a)
        assertEquals(listOf("amazon", "flipkart"), a!!.shops.map { it.key })
        assertEquals(PriceCompare.Mode.APP, a.mode)
        assertEquals("मोटो एच नियो", a.product)
        assertEquals("moto h neo", a.query)
        val items = TaskQueueExtras.expandAll(owner)
        assertEquals(listOf("price:amazon", "price:flipkart"), items.map { it.domain })
        assertTrue(items.all { it.message == "moto h neo" })
        assertTrue(TaskQueueExtras.onlyExtra(owner))
    }

    @Test fun websiteOrBackendMeansWebMode() {
        val a = PriceCompare.parse("वेबसाइट से Amazon और Flipkart पर iPhone 15 का दाम देखकर बताओ")!!
        assertEquals(PriceCompare.Mode.WEB, a.mode)
        assertEquals("iphone 15", a.product)
        assertEquals(PriceCompare.Mode.WEB, PriceCompare.parse("बैकएंड से ही Amazon और Flipkart पर boat airdopes का प्राइस कंपेयर करो")!!.mode)
        assertTrue(TaskQueueExtras.expandAll("वेबसाइट से Amazon और Flipkart पर iPhone 15 का दाम देखकर बताओ").all { PriceCompare.isWeb(it) })
    }

    @Test fun saidAppsMeansAppModeEvenIfWebsiteWordComes() {
        val a = PriceCompare.parse("वेबसाइट नहीं, दोनों ऐप पे जाके देखो Amazon और Flipkart पर boAt Airdopes 141 का price")!!
        assertEquals(PriceCompare.Mode.APP, a.mode)
    }

    @Test fun compareWithoutShopsUsesAmazonAndFlipkart() {
        val a = PriceCompare.parse("Moto G Neo का price compare करो")!!
        assertEquals(listOf("amazon", "flipkart"), a.shops.map { it.key })
        assertEquals("moto g neo", a.query)
    }

    @Test fun normalTalkAndSingleShopStayOld() {
        assertNull(PriceCompare.parse("Amazon पर iPhone का price बताओ"))
        assertNull(PriceCompare.parse("आज मौसम कैसा है"))
        assertNull(PriceCompare.parse("Amazon और Flipkart खोलो"))
        assertFalse(TaskQueueExtras.onlyExtra("10 मिनट का अलार्म लगाओ"))
        // पुराना रास्ता: बिना तुलना वाली बात वैसी ही
        assertEquals(TaskQueue.split("Flipkart खोलो"), TaskQueueExtras.expandAll("Flipkart खोलो"))
    }

    @Test fun hindiNamesBecomeShopSearchWords() {
        assertEquals("moto g neo", PriceCompare.english("मोटो जी नियो"))
        assertEquals("samsung galaxy phone", PriceCompare.english("सैमसंग गैलेक्सी फोन"))
        assertEquals("redmi note 13", PriceCompare.english("रेडमी नोट १३"))
    }

    @Test fun pickTakesTheMatchingProductNotAds() {
        val offers = listOf(
            PriceCompare.Offer("Sponsored boAt Airdopes 141", 999),
            PriceCompare.Offer("Motorola Moto G Neo 5G (Blue, 128 GB)", 12999),
            PriceCompare.Offer("Moto G Neo back cover", 199)
        )
        assertEquals(12999, PriceCompare.pick(offers, "moto g neo")!!.price)
        assertNull(PriceCompare.pick(offers, "iphone 15"))
    }

    @Test fun pricesAreReadNeverGuessed() {
        assertEquals(12999, PriceCompare.priceIn("₹12,999"))
        assertEquals(8499, PriceCompare.priceIn("Rs. 8,499.00 only"))
        assertEquals(15000, PriceCompare.priceIn("लगभग 15,000 रुपये"))
        assertNull(PriceCompare.priceIn("दाम नहीं दिखा"))
        assertEquals("12,34,567", PriceCompare.indian(1234567))
        assertEquals("₹12,999", PriceCompare.rupee(12999))
        assertEquals("999", PriceCompare.indian(999))
    }

    @Test fun webAnswerPriceOfThatShopOnly() {
        val t = "Amazon पर इसका दाम ₹12,999 है। Flipkart पर ₹12,499 है।"
        val fk = PriceCompare.SHOPS.first { it.key == "flipkart" }
        val az = PriceCompare.SHOPS.first { it.key == "amazon" }
        assertEquals(12499, PriceCompare.priceFor(t, fk))
        assertEquals(12999, PriceCompare.priceFor(t, az))
    }

    private fun res(shop: String, line: String): TaskQueue.Result {
        val o = TaskQueue.outcome(line)
        return TaskQueue.Result(TaskQueue.Item("$shop दाम", "price:$shop", message = "moto g neo"), o.ok, o.why, o.detail)
    }

    @Test fun compareLineSaysCheaperShopAndDifference() {
        val r = listOf(res("amazon", PriceCompare.doneLine("Moto G Neo", 12999, false)), res("flipkart", PriceCompare.doneLine("Moto G Neo", 12499, false)))
        assertTrue(r.all { it.ok })
        val c = PriceCompare.compareLine(r)!!
        assertTrue(c, c.contains("Amazon पर ₹12,999") && c.contains("Flipkart पर ₹12,499"))
        assertTrue(c, c.contains("Flipkart पर सबसे सस्ता") && c.contains("₹500 कम"))
        val eq = PriceCompare.compareLine(listOf(res("amazon", PriceCompare.doneLine("X", 500, true)), res("flipkart", PriceCompare.doneLine("X", 500, true))))!!
        assertTrue(eq, eq.contains("बराबर"))
    }

    @Test fun missingPriceIsSaidHonestly() {
        val r = listOf(res("amazon", PriceCompare.doneLine("Moto G Neo", 12999, false)), res("flipkart", PriceCompare.missLine(false)))
        assertFalse(r[1].ok)
        assertEquals("दाम नहीं पढ़ पाई", r[1].why)
        val c = PriceCompare.compareLine(r)!!
        assertTrue(c, c.contains("Flipkart पर दाम नहीं मिल पाया") && c.contains("पूरी तुलना नहीं"))
        assertNull(PriceCompare.compareLine(r.take(1)))
    }

    @Test fun reportListsEachShopThenComparison() {
        val r = listOf(res("amazon", PriceCompare.doneLine("Moto G Neo", 12999, false)), res("flipkart", PriceCompare.doneLine("Moto G Neo", 12499, false)))
        val s = TaskQueueExtras.report(r, "राज")
        assertTrue(s, s.startsWith("राज,"))
        assertTrue(s, s.contains("Amazon: Moto G Neo का दाम ₹12,999"))
        assertTrue(s, s.contains("दाम की तुलना:"))
        assertEquals("Amazon", TaskQueue.label(r[0].item))
        // दाम / रिप्लाई के बिना कतार = पुराना सार, एक अक्षर भी नहीं बदला
        val plain = listOf(TaskQueue.Result(TaskQueue.Item("अलार्म लगाओ", "alarm"), true))
        assertEquals(TaskQueue.report(plain, "राज"), TaskQueueExtras.report(plain, "राज"))
    }

    @Test fun compareInsideMultiTaskListStaysTogether() {
        val items = TaskQueueExtras.expandAll("10 मिनट का अलार्म लगाओ, फिर Amazon और Flipkart पर iPhone 15 का दाम कंपेयर करो")
        assertEquals(listOf("alarm", "price:amazon", "price:flipkart"), items.map { it.domain })
        assertTrue(items.drop(1).all { it.message == "iphone 15" })
    }
}
