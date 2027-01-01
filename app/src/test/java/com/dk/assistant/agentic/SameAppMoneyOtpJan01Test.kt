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
 * 1 जनवरी 2027 (मालिक): (1) उसी खुले ऐप में दूसरा सामान - ऐप बंद-चालू नहीं, पेज पर खोज न हो तो ऐप के अंदर पीछे जाकर खोज
 * (2) पैसे की पक्की रोक (3) बैंक OTP कभी नहीं, आधार / पैन OTP खुद (4) कैप्चा खुद, रुक के (5) झूठा "हो गया" नहीं.
 */
class SameAppMoneyOtpJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    // ---- उसी ऐप में अगला सामान ----
    @Test fun leaveActionsBlockedInSameApp() {
        assertTrue(SameApp.leaves("home"))
        assertTrue(SameApp.leaves("close_app"))
        assertTrue(SameApp.leaves("recents"))
        assertFalse(SameApp.leaves("back"))
        assertFalse(SameApp.leaves("click"))
        assertTrue(SameApp.blocked("home", "com.grofers.customerapp").startsWith("ERROR"))
        assertTrue(SameApp.note("com.grofers.customerapp").contains("back"))
        assertEquals(3, SameApp.BACK_MAX)
    }

    @Test fun followUpItemWithoutBhiDoesNotCancel() {
        assertTrue(SameApp.moreItem(true, true, "एक डाइट कोक सर्च करके ऐड कर दो"))
        assertFalse(SameApp.moreItem(true, true, "नहीं, रेड बुल हटा दो"))
        assertFalse(SameApp.moreItem(false, true, "डाइट कोक ऐड कर दो"))
        assertFalse(SameApp.moreItem(true, false, "मौसम कैसा है"))
    }

    @Test fun wiringStayInApp() {
        val svc = src("DKAccessibilityService.kt")
        assertTrue(svc.contains("AppLauncher.stayIfOpen(this, a.optString(\"name\"), currentPackage()) ?: verifyOpen("))
        assertTrue(svc.contains("moneyLock(a)?.let { return it }"))
        val scr = src("DKAccessibilityScreen.kt")
        assertTrue(scr.contains("internal suspend fun DKAccessibilityService.searchHere(app: String, q0: String): String?"))
        assertTrue(scr.contains("searchHere(app, q0)?.let { return it }"))
        assertTrue(scr.contains("searchHere(app, query)?.let { return it }"))
        assertTrue(scr.contains("AppLauncher.bringBack(this, pkg)"))
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("val r = performStay(a, results)"))
        assertTrue(r.contains("AgenticCore.addsMore(command) || moreItem(command)"))
        assertTrue(r.contains("if (prev == null) job?.cancel()"))
        val l = src("AppLauncher.kt")
        assertTrue(l.contains("fun stayIfOpen(ctx: Context, name: String, fgPkg: String): String?"))
        assertTrue(l.contains("i.flags = Intent.FLAG_ACTIVITY_NEW_TASK"))
    }

    // ---- पैसे की पक्की रोक ----
    private fun act(type: String, vararg kv: Pair<String, Any>) = JSONObject().put("type", type).apply { kv.forEach { put(it.first, it.second) } }

    @Test fun payButtonsBlocked() {
        assertNotNull(MoneyLock.check(act("click", "id" to 3), "Pay ₹199", "", "com.grofers.customerapp"))
        assertNotNull(MoneyLock.check(act("click", "id" to 3), "Proceed to pay ₹245", "", "com.zeptoconsumerapp"))
        assertNotNull(MoneyLock.check(act("click", "id" to 3), "Pay now", "", "in.swiggy.android"))
        assertNotNull(MoneyLock.check(act("click", "id" to 3), "Send money", "", "com.whatsapp"))
        assertTrue(MoneyLock.hit(MoneyLock.check(act("click", "id" to 3), "Pay", "", "x")!!))
    }

    @Test fun normalShoppingAndCodAllowed() {
        assertNull(MoneyLock.check(act("click", "id" to 3), "ADD", "Red Bull 250 ml ₹125 ADD", "com.grofers.customerapp"))
        assertNull(MoneyLock.check(act("click", "id" to 3), "Cash on Delivery", "Pay on delivery\nUPI", "com.grofers.customerapp"))
        assertNull(MoneyLock.check(act("type", "text" to "diet coke"), "Search", "Search \"milk\"", "com.grofers.customerapp"))
        assertNull(MoneyLock.check(act("open_app", "name" to "Blinkit"), "", "", ""))
        assertNull(MoneyLock.check(act("scroll"), "", "Enter UPI PIN", "com.phonepe.app"))
    }

    @Test fun moneyAppsPagesLinksBlocked() {
        assertNotNull(MoneyLock.check(act("open_app", "name" to "PhonePe"), "", "", ""))
        assertNotNull(MoneyLock.check(act("open_app", "name" to "गूगल पे"), "", "", ""))
        assertNotNull(MoneyLock.check(act("click", "id" to 1), "Contacts", "", "com.phonepe.app"))
        assertNotNull(MoneyLock.check(act("type", "text" to "1234"), "", "Enter UPI PIN", "com.grofers.customerapp"))
        assertNotNull(MoneyLock.check(act("type", "text" to "4111"), "", "Card number\nExpiry\nCVV", "com.grofers.customerapp"))
        assertNotNull(MoneyLock.check(act("open_url", "url" to "upi://pay?pa=x@ybl&am=10"), "", "", ""))
        assertNotNull(MoneyLock.check(act("dial", "number" to "*99#"), "", "", ""))
        assertNotNull(MoneyLock.check(act("steps", "steps" to org.json.JSONArray().put(act("open_app", "name" to "Paytm"))), "", "", ""))
    }

    @Test fun moneyRequestsRefusedAndClaimsFixed() {
        assertTrue(MoneyLock.asksMoney("राहुल को 500 रुपये भेज दो"))
        assertTrue(MoneyLock.asksMoney("UPI से पैसे भेजो"))
        assertTrue(MoneyLock.asksMoney("पेमेंट कर दो"))
        assertFalse(MoneyLock.asksMoney("कैश ऑन डिलीवरी से ऑर्डर कर दो"))
        assertFalse(MoneyLock.asksMoney("UPI से पैसे कैसे भेजते हैं?"))
        assertFalse(MoneyLock.asksMoney("ब्लिंकिट में रेड बुल ऐड करो"))
        assertEquals(MoneyLock.HANDOVER, MoneyLock.honest("भुगतान हो गया।"))
        assertEquals("रेड बुल कार्ट में है।", MoneyLock.honest("रेड बुल कार्ट में है।"))
        assertFalse(AgenticCore.phoneNote(AgenticCore.Grants(pay = true)).contains("ALLOWED tapping the pay button"))
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("MoneyLock.asksMoney(goal)"))
        assertTrue(r.contains("MoneyLock.honest(resp.optString(\"say\", \"\"))"))
    }

    // ---- OTP ----
    @Test fun bankOtpNeverIdOtpAuto() {
        val bank = "123456 is your OTP for txn of Rs 500 at Amazon on HDFC Bank card ending 1234"
        val upi = "Your UPI PIN reset OTP is 889911. Do not share. -SBI"
        val aadhaar = "Your OTP for Aadhaar (XX1234) download is 445566. Valid for 10 mins. -UIDAI"
        val pan = "OTP for e-PAN download is 778899 - Income Tax Department"
        assertTrue(OtpRule.bank(bank)); assertTrue(OtpRule.bank(upi))
        assertFalse(OtpRule.bank(aadhaar)); assertFalse(OtpRule.bank(pan))
        assertTrue(OtpRule.idDoc(aadhaar)); assertTrue(OtpRule.idDoc(pan))
        assertFalse(OtpRule.usable(bank, "com.google.android.apps.messaging", false))
        assertTrue(OtpRule.usable(aadhaar, "com.google.android.apps.messaging", true))
        assertFalse(OtpRule.usable("Your Swiggy OTP is 1234", "", true))
        assertTrue(OtpRule.usable("Your Swiggy OTP is 1234", "", false))
        assertFalse(OtpRule.hideBank(bank).contains("123456"))
        assertEquals(aadhaar, OtpRule.hideBank(aadhaar))
        assertTrue(OtpRule.bank("Your OTP is 123456", "net.one97.paytm"))
    }

    @Test fun otpDecision() {
        assertEquals(OtpRule.Fill.NEVER, OtpRule.decide("Enter OTP sent by your bank", "", true))
        assertEquals(OtpRule.Fill.NEVER, OtpRule.decide("Enter OTP", "com.phonepe.app", true))
        assertEquals(OtpRule.Fill.AUTO, OtpRule.decide("Download Aadhaar\nEnter OTP", "com.android.chrome", false))
        assertEquals(OtpRule.Fill.AUTO, OtpRule.decide("Instant e-PAN\nEnter OTP", "com.android.chrome", false))
        assertEquals(OtpRule.Fill.ASK, OtpRule.decide("Login to Swiggy\nEnter OTP", "in.swiggy.android", false))
        assertEquals(OtpRule.Fill.AUTO, OtpRule.decide("Login to Swiggy\nEnter OTP", "in.swiggy.android", true))
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("OtpRule.decide(screenNow, svc.currentPackage(), allowed0)"))
        assertTrue(src("agentic/AgenticMode.kt").contains("OtpRule.usable(t, sbn.packageName.orEmpty(), idOnly)"))
        assertTrue(src("DKNotifListener.kt").contains("OtpRule.hideBank("))
    }

    // ---- कैप्चा ----
    @Test fun captchaSeenAndShot() {
        assertTrue(CaptchaRule.seen("[4] TextView \"Enter Captcha\""))
        assertTrue(CaptchaRule.seen("Type the characters you see in the image"))
        assertFalse(CaptchaRule.seen("This site is protected by reCAPTCHA and the Google Privacy Policy"))
        assertTrue(CaptchaRule.shotOk("Aadhaar Number\nEnter Captcha\nSend OTP", "com.android.chrome", false))
        assertFalse(CaptchaRule.shotOk("Enter Captcha\nPassword", "com.android.chrome", true))
        assertFalse(CaptchaRule.shotOk("Net Banking login\nEnter Captcha", "com.android.chrome", false))
        assertTrue(CaptchaRule.note(true).contains("EXACTLY"))
        assertTrue(CaptchaRule.LOAD_MS >= 1000)
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("if (shot == null) shot = captchaShot(screen.text, screen.packageName)"))
    }

    // ---- झूठा "हो गया" नहीं ----
    @Test fun noDoneWithoutDoneKeyInAgentic() {
        assertFalse(DoneRule.done(false, true, false, agentic = true, chat = false))
        assertTrue(DoneRule.done(false, true, false, agentic = false, chat = false))
        assertTrue(DoneRule.done(true, true, false, agentic = true, chat = false))
        assertTrue(DoneRule.idle(false, false, agentic = true, chat = false))
        assertFalse(DoneRule.idle(true, false, agentic = true, chat = false))
        assertTrue(src("AgentRunner.kt").contains("DoneRule.done(resp.has(\"done\")"))
    }
}
