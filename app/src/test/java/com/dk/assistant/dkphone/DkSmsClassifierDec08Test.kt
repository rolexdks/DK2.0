package com.dk.assistant.dkphone

import com.dk.assistant.dkphone.SmsClassifier.Cat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** SMS श्रेणी (फ़ोन पर, बिना इंटरनेट) + कहाँ जाए (इनबॉक्स / ब्लॉक) */
class DkSmsClassifierDec08Test {
    private fun c(s: String, b: String, saved: Boolean = false) = SmsClassifier.classify(s, b, saved)

    @Test fun bankVerified() {
        val r = c("AX-HDFCBK", "Rs 500.00 debited from a/c XX1234 on 08-12-26. Avl Bal Rs 10,000")
        assertEquals(Cat.BANK, r.cat); assertTrue(r.verified)
        assertEquals(Cat.BANK, c("JD-SBIINB-S", "Your A/c credited with INR 2,000").cat)
        assertEquals("HDFCBK", SmsClassifier.senderId("VM-HDFCBK-T"))
    }

    @Test fun otpWithCode() {
        val r = c("AD-ICICIB", "123456 is your OTP for txn of Rs 999. Do not share it with anyone.")
        assertEquals(Cat.OTP, r.cat); assertEquals("123456", r.otp)
        assertEquals("4821", c("VK-SWIGGY", "Your Swiggy verification code is 4821").otp)
        assertEquals("778899", c("+919876543210", "आपका ओटीपी 778899 है").otp)
    }

    @Test fun fakeBankWithLinkIsSpam() {
        assertEquals(Cat.SPAM, c("AX-HDFCBK", "Your account will be blocked. Update KYC at http://bit.ly/abc").cat)
        assertEquals(Cat.SPAM, c("+919999999999", "आपका खाता बंद हो जाएगा, KYC अभी अपडेट करें").cat)
        assertEquals(Cat.SPAM, c("VM-LOTTRY", "बधाई हो! आपने इनाम जीता है 25 लाख, claim now").cat)
        assertEquals(Cat.SPAM, c("+918888888888", "Download http://1.2.3.4/app.apk").cat)
        assertEquals(Cat.SPAM, c("+917777777777", "Parcel pending visit www.indiapost-track.xyz").cat)
    }

    @Test fun promoAndPersonal() {
        assertEquals(Cat.PROMO, c("VM-MYNTRA-P", "Flat 60% off").cat)
        assertEquals(Cat.PROMO, c("JM-JIOINF", "Recharge now with 2GB/day data pack offer").cat)
        assertEquals(Cat.PERSONAL, c("+919812345678", "भाई शाम को मिलते हैं").cat)
    }

    private fun route(cat: Cat, saved: Boolean = false, blocked: Boolean = false, auto: Boolean = true, hide: Boolean = false, unk: Boolean = false, s: String = "+919000000000") =
        SmsRules.route(SmsRules.Input(cat, saved, blocked, auto, hide, unk, s))

    @Test fun routing() {
        assertEquals(SmsRules.Box.BLOCKED, route(Cat.SPAM).box)
        assertEquals(false, route(Cat.SPAM).notify)
        assertEquals(SmsRules.Box.INBOX, route(Cat.SPAM, auto = false).box)
        // OTP / बैंक कभी अपने-आप ब्लॉक नहीं
        assertEquals(SmsRules.Box.INBOX, route(Cat.OTP).box)
        assertEquals(SmsRules.Box.INBOX, route(Cat.BANK, hide = true, unk = true).box)
        // ...पर नंबर खुद ब्लॉक किया हो तो हाँ
        assertEquals(SmsRules.Box.BLOCKED, route(Cat.OTP, blocked = true).box)
        assertEquals(SmsRules.Box.INBOX, route(Cat.PERSONAL, blocked = true, s = "112").box)
        assertEquals(SmsRules.Box.PROMO_HIDDEN, route(Cat.PROMO, hide = true).box)
        assertEquals(SmsRules.Box.UNKNOWN, route(Cat.PERSONAL, unk = true).box)
        assertEquals(SmsRules.Box.INBOX, route(Cat.PERSONAL, saved = true, unk = true).box)
    }
}
