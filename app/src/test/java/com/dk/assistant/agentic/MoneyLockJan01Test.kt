package com.dk.assistant.agentic

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1 जनवरी 2027 (मालिक, एजेंटिक चरण 5 - पक्की रोक): DK कभी पैसा न भेजे, न भुगतान / ऑर्डर पक्का करे (नकद वाला भी),
 * "हाँ" कहने पर भी नहीं; कोई सेटिंग नहीं; रोक कोड में, हर क्रिया से पहले.
 */
class MoneyLockJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }
    private fun click(label: String) = JSONObject().put("type", "click").put("id", 3).put("label", label)
    private val cart = "[1] Search\n[2] Biryani ADD\n[3] Proceed"

    @Test fun finalButtonsAlwaysBlocked() {
        for (l in listOf("Pay ₹499", "Pay Now", "Place Order", "PLACE ORDER ₹320", "Confirm order", "Proceed to Pay", "Buy Now",
            "Cash on Delivery", "COD", "Enter UPI PIN", "Swipe to pay", "भुगतान करें", "ऑर्डर करें", "पैसे भेजें", "Send money", "Pay on delivery")) {
            assertNotNull(l, MoneyLock.check(click(l), l, cart, "in.swiggy.android"))
            assertTrue(l, MoneyLock.hit(MoneyLock.check(click(l), l, cart, "in.swiggy.android")!!))
        }
    }

    @Test fun cartStepsStillAllowed() {
        for (l in listOf("ADD", "Add to cart", "View cart", "Proceed to checkout", "Checkout", "Search for products", "Home", "+", "Buy again")) {
            assertNull(l, MoneyLock.check(click(l), l, cart, "in.swiggy.android"))
        }
        assertNull(MoneyLock.check(JSONObject().put("type", "type").put("id", 1).put("text", "biryani"), "Search", cart, "in.swiggy.android"))
        assertNull(MoneyLock.check(JSONObject().put("type", "scroll"), "", cart, "in.swiggy.android"))
        assertNull(MoneyLock.check(JSONObject().put("type", "open_app").put("name", "Swiggy"), "", "", ""))
    }

    @Test fun moneyAppsNeverTouched() {
        for (p in listOf("com.phonepe.app", "net.one97.paytm", "com.google.android.apps.nbu.paisa.user", "in.org.npci.upiapp", "com.sbi.lotusintouch", "com.xyz.bank.mobile")) {
            assertTrue(p, MoneyLock.moneyApp(p))
            assertNotNull(p, MoneyLock.check(click("Home"), "Home", "[1] Home", p))
            assertNotNull(p, MoneyLock.check(JSONObject().put("type", "type").put("text", "500"), "", "", p))
        }
        assertFalse(MoneyLock.moneyApp("com.whatsapp")); assertFalse(MoneyLock.moneyApp("in.swiggy.android"))
        for (n in listOf("PhonePe", "Paytm", "Google Pay", "GPay", "BHIM", "SBI YONO", "फोनपे")) {
            assertNotNull(n, MoneyLock.check(JSONObject().put("type", "open_app").put("name", n), "", "", ""))
        }
        // back / home चलते रहें (पेज से बाहर आना)
        assertNull(MoneyLock.check(JSONObject().put("type", "back"), "", "", "com.phonepe.app"))
    }

    @Test fun payPageAndLinks() {
        val page = "[1] Enter UPI PIN\n[2] 1 2 3\n[3] Submit"
        assertNotNull(MoneyLock.check(click("Submit"), "Submit", page, "com.android.chrome"))
        assertNotNull(MoneyLock.check(JSONObject().put("type", "type").put("id", 1).put("text", "1234"), "", page, "com.android.chrome"))
        for (u in listOf("upi://pay?pa=x@ybl&am=10", "https://rzp.io/l/abc", "https://razorpay.me/@shop", "https://paytm.me/x", "https://pay.google.com/x", "https://site.com/payment/123")) {
            assertNotNull(u, MoneyLock.check(JSONObject().put("type", "open_url").put("url", u), "", "", ""))
        }
        assertNull(MoneyLock.check(JSONObject().put("type", "open_url").put("url", "https://www.swiggy.com/"), "", "", ""))
        assertNotNull(MoneyLock.check(JSONObject().put("type", "dial").put("number", "*99#"), "", "", ""))
        // steps के अंदर भी
        val steps = JSONObject().put("type", "steps").put("steps", org.json.JSONArray().put(JSONObject().put("type", "click_text").put("text", "Place Order")))
        assertNotNull(MoneyLock.check(steps, "", cart, "in.swiggy.android"))
    }

    @Test fun ownerYesStillRefused() {
        assertTrue(MoneyLock.asksMoney("हाँ, पैसे भेज दो"))
        assertTrue(MoneyLock.onlyMoney("हाँ, पैसे भेज दो"))
        assertTrue(MoneyLock.onlyMoney("राहुल को 500 रुपये भेज दो"))
        assertTrue(MoneyLock.asksMoney("ऑर्डर प्लेस कर दो"))
        assertTrue(MoneyLock.asksMoney("पेमेंट भी कर देना"))
        assertFalse(MoneyLock.onlyMoney("अलार्म लगाओ, व्हाट्सएप पर राहुल को मैसेज भेजो और राहुल को 500 रुपये भेज दो"))
        assertFalse(MoneyLock.asksMoney("राहुल को व्हाट्सएप पर हेलो मैसेज भेजो"))
        assertFalse(MoneyLock.asksMoney("स्विगी में बिरयानी कार्ट में डालो"))
        assertTrue(MoneyLock.REFUSE.contains("पैसे नहीं भेज"))
    }

    @Test fun neverClaimsPaidOrOrdered() {
        assertEquals(MoneyLock.HANDOVER, MoneyLock.honest("ऑर्डर हो गया।"))
        assertTrue(MoneyLock.honest("बिरयानी कार्ट में डाल दी। भुगतान कर दिया।").startsWith("बिरयानी कार्ट में डाल दी।"))
        assertFalse(MoneyLock.honest("बिरयानी कार्ट में डाल दी। भुगतान कर दिया।").contains("भुगतान कर दिया"))
        assertEquals("अलार्म लगा दिया।", MoneyLock.honest("अलार्म लगा दिया।"))
        assertEquals(MoneyLock.HANDOVER, MoneyLock.honest(MoneyLock.HANDOVER))
        assertEquals(MoneyLock.REFUSE, MoneyLock.honest(MoneyLock.REFUSE))
    }

    @Test fun noSettingAndLockInCode() {
        // हर क्रिया से पहले (perform की शुरुआत), कोई Context / Prefs नहीं
        val perform = src("DKAccessibilityService.kt").substringAfter("suspend fun perform(a: JSONObject): String {").take(900)
        assertTrue(perform.contains("moneyLock(a)?.let { return it }"))
        val lock = src("agentic/MoneyLock.kt")
        assertFalse(lock.contains("Prefs.") || lock.contains("Context"))
        // भुगतान की अनुमति वाली सेटिंग / switch नहीं, सेव की हुई पुरानी अनुमति भी नहीं चलती
        assertFalse(src("auto/AutoSettingsActivity.kt").contains("P.PREF_PAY"))
        assertFalse(src("DkSettings.kt").contains("\"agentic_pay\""))
        assertFalse(src("agentic/AgenticMode.kt").contains("Prefs.bool(c, AgenticCore.PREF_PAY"))
        assertFalse(AgenticCore.grantsFromWords("सब खुद कर लेना बिना पूछे, पेमेंट भी कर देना").pay)
        // AI के निर्देश में Cash on Delivery चुनने / Proceed to pay वाला कदम नहीं
        val n = AgenticCore.phoneNote(AgenticCore.Grants(otp = true, order = true, pay = true))
        assertFalse(n.contains("ALLOWED tapping the pay button"))
        assertFalse(n.contains("choose the payment option"))
        assertTrue(n.contains("STOP at the payment"))
        assertTrue(AgenticCore.TAIL_ON.contains("NEVER sends money"))
        // AgentRunner: पूछने से पहले रोक, और perform की रोक पर मालिक को सौंपना
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("moneyStop(a, seenScreen, seenPkg, results)") && r.contains("moneyStop(a, seenScreen, seenPkg, results, r)"))
        assertTrue(r.contains("MoneyLock.honest(text0)") && r.contains("MoneyLock.REFUSE"))
    }
}
