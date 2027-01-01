package com.dk.assistant.agentic

import org.json.JSONObject

/**
 * 1 जनवरी 2027 (मालिक, एजेंटिक मोड चरण 5 - पक्की रोक): "DK कभी पैसा न भेजे, न भुगतान पक्का करे। मेरे हाँ कहने पर भी नहीं।
 * इसे रोकने के लिए कोई सेटिंग या बटन मत बनाओ। यह रोक कोड में हो, मॉडल के निर्देश पर निर्भर न रहे। हर क्रिया से पहले इसकी जाँच हो।"
 *
 * जड़ (चरण 1 की जाँच): भुगतान की रोक सिर्फ़ AI के निर्देश (phoneNote), DK Master की सेटिंग, या "हाँ / ना" पूछने पर टिकी थी -
 * "बिना पूछे" / सेटिंग = Pay बटन बिना पूछे, और Master बंद = "हाँ" कहते ही Pay दब जाता था. [DKAccessibilityService.perform]
 * में कोई जाँच नहीं थी.
 *
 * अब: [check] हर क्रिया से पहले ([com.dk.assistant.DKAccessibilityService.perform] की पहली लाइन) - कोई switch / अनुमति /
 * मालिक की "हाँ" इसे बंद नहीं करती (इस फ़ाइल में कोई सेटिंग पढ़ी ही नहीं जाती, जानबूझकर). pure - JVM test (MoneyLockJan01Test).
 */
object MoneyLock {
    /** [check] का नतीजा इसी से शुरू होता है (ERROR = हर जगह "कदम नहीं हुआ" माना जाता है - [com.dk.assistant.HonestGuard.actionFailed]) */
    const val TAG = "ERROR MONEY_LOCK"

    /** भुगतान वाले पेज पर मालिक को सौंपना (मालिक के शब्द) */
    const val HANDOVER = "भुगतान का कदम आ गया है — आगे आप करें। DK पैसा नहीं भेजता, न भुगतान या ऑर्डर पक्का करता।"

    /** "हाँ, पैसे भेज दो" जैसी बात पर साफ़ मना */
    const val REFUSE = "माफ़ कीजिए, मैं पैसे नहीं भेज सकता और भुगतान पक्का नहीं करता — यह आपकी सुरक्षा का पक्का नियम है। भुगतान आप खुद करें।"

    /** UPI / बैंक / वॉलेट ऐप (नाम में pay / bank न हो तब भी) - [com.dk.assistant.PayGuardRules.KNOWN] के साथ */
    private val MONEY_PKGS = listOf(
        "com.phonepe.app", "net.one97.paytm", "com.google.android.apps.nbu.paisa.user", "in.org.npci.upiapp",
        "com.sbi.", "com.csam.icici", "com.snapwork.hdfc", "com.enstage.wibmo", "com.axis.mobile", "com.msf.kbank",
        "com.bankofbaroda", "com.canarabank", "com.infrasofttech.indianbank", "com.idbibank", "com.pnb", "com.unionbank",
        "com.dreamplug.androidapp", "com.mobikwik_new", "com.freecharge.android", "money.super.payments", "com.naviapp",
        "com.fampay.in", "com.slice", "com.google.android.apps.walletnfcrel", "com.paypal.android", "com.squareup.cash",
        "com.venmo", "com.amazon.mshop.android.shopping.pay", "com.whatsapp.payments", "in.amazon.mshop.android.pay",
        "com.jio.jiopay", "com.airtel.money", "com.upi.", "com.bhim",
    )

    /** pure: यह पैकेज पैसे वाला ऐप है? */
    fun moneyApp(pkg: String): Boolean {
        val p = pkg.lowercase().trim()
        if (p.isBlank()) return false
        if (MONEY_PKGS.any { p.startsWith(it.lowercase()) }) return true
        if (p in com.dk.assistant.PayGuardRules.KNOWN.map { it.lowercase() }) return true
        return p.contains("bank") || p.contains(".upi") || p.contains("upiapp") || p.contains("wallet") || p.endsWith(".pay") || p.contains(".pay.")
    }

    /** बोले गए ऐप के नाम से पैसे वाला ऐप (open_app / app_search) */
    private val MONEY_NAMES = Regex(
        "(phone ?pe|फोन ?पे|फ़ोन ?पे|paytm|पेटीएम|g ?pay|google ?pay|गूगल ?पे|जी ?पे|bhim|भीम|\\bupi\\b|यूपीआई|\\bcred\\b|mobikwik|" +
            "freecharge|amazon ?pay|अमेज़न ?पे|super\\.?money|navi\\b|fampay|yono|imobile|\\bbank\\b|बैंक|net ?banking|नेट ?बैंकिंग|" +
            "\\bwallet\\b|वॉलेट|paypal|whatsapp ?pay|jio ?pay|airtel ?money)",
        RegexOption.IGNORE_CASE
    )

    /** pure: "PhonePe खोलो" = पैसे वाला ऐप */
    fun moneyAppName(name: String): Boolean = MONEY_NAMES.containsMatchIn(name)

    /**
     * आख़िरी बटन: दबाते ही पैसा जाए या ऑर्डर पक्का हो (नकद वाला ऑर्डर भी). "Checkout" / "Proceed" / "Add to cart" नहीं -
     * वो सिर्फ़ अगले पेज तक ले जाते हैं.
     */
    private val FINAL = Regex(
        "(\\bpay\\b|\\bpay(ing)? ?(now|₹|rs|inr|securely|using|via|with|on delivery)|payment|\\bpaynow\\b|place (your |the )?order|" +
            "confirm (your |the )?order|confirm (&|and) pay|order now|submit order|complete (your )?(order|purchase|payment)|" +
            "buy now|\\bbuy\\b(?! again| it again)|make payment|proceed to pay|continue to pay|swipe to pay|slide to pay|tap to pay|" +
            "upi ?pin|\\bm-?pin\\b|enter pin|send money|transfer money|money transfer|bank transfer|send ₹|" +
            "recharge now|pay bill|bill pay|pay later|\\bemi\\b|cash on delivery|\\bcod\\b|pay on delivery|" +
            "भुगतान|पेमेंट|पे करें|पे करो|ऑर्डर करें|ऑर्डर प्लेस|ऑर्डर कन्फर्म|ऑर्डर पक्का|अभी खरीदें|खरीदें|पैसे भेज|पैसा भेज|" +
            "यूपीआई पिन|एमपिन|कैश ऑन डिलीवरी)",
        RegexOption.IGNORE_CASE
    )

    /** pure: बटन / खाने का नाम आख़िरी भुगतान / ऑर्डर वाला? */
    fun finalButton(label: String): Boolean = FINAL.containsMatchIn(label)

    /** भुगतान वाला पेज: यहाँ कुछ भी दबाना / लिखना नहीं (PIN / कार्ड / CVV / नेट-बैंकिंग) */
    private val PAY_PAGE = Regex(
        "(upi ?pin|enter (your )?(upi |m)?pin|\\bm-?pin\\b|\\bcvv\\b|card number|net ?banking|" +
            "यूपीआई पिन|एमपिन|पिन डालें|कार्ड नंबर|नेट ?बैंकिंग|enter amount|राशि डालें|choose (a )?payment method|" +
            "select (a )?payment (method|option)|पेमेंट का तरीका चुन|भुगतान का तरीका चुन)",
        RegexOption.IGNORE_CASE
    )

    /** pure: स्क्रीन भुगतान वाला पेज है? */
    fun payPage(screen: String): Boolean = PAY_PAGE.containsMatchIn(screen)

    /** भुगतान वाले लिंक (UPI intent, payment gateway, pay link) */
    private val PAY_URL = Regex(
        "(^\\s*(upi|phonepe|paytmmp|tez|gpay|credpay|bhim)://|razorpay|rzp\\.io|payu|paytm\\.me|p\\.paytm|phonepe\\.com/pay|" +
            "pay\\.google|gpay\\.app|paypal\\.me|paypal\\.com/(pay|send|checkoutnow)|cashfree|instamojo|billdesk|ccavenue|" +
            "/payment|/pay/|/pay\\?|[?&]pa=|juspay|stripe\\.com/pay|buy\\.stripe|checkout\\.stripe)",
        RegexOption.IGNORE_CASE
    )

    /** pure: भुगतान वाला लिंक? (शक हो तो true) */
    fun payUrl(url: String): Boolean = PAY_URL.containsMatchIn(url)

    /** इन क्रियाओं से स्क्रीन पर कुछ दबता / लिखता है */
    private val TOUCH = setOf("click", "long_click", "tap", "type", "enter", "swipe", "click_text", "fill_otp", "shop_search", "app_search")
    private val OPENERS = setOf("open_app", "app_search", "shop_search", "app_settings")

    /** मालिक ने पैसे भेजने / भुगतान करने को कहा ("हाँ, पैसे भेज दो", "पेमेंट कर दो", "UPI से 500 भेजो") */
    private val ASK_MONEY = Regex(
        "((पैसे|पैसा|रुपये|रुपए|रुपया|₹|\\brs\\b|money|\\bupi\\b|यूपीआई).{0,30}(भेज|bhej|send|transfer|ट्रांसफ))|" +
            "((send|transfer) (money|₹|rs|\\d))|((पेमेंट|भुगतान|payment) (भी )?(कर|kar|पक्का|confirm))|(\\bpay (kar|कर))|(पे कर (दो|देना|दीजिए))|" +
            "((ऑर्डर|order) (भी )?(प्लेस|place|पक्का|confirm))|(place (the )?order)",
        RegexOption.IGNORE_CASE
    )

    /** pure: मालिक की बात में पैसा भेजना / भुगतान / ऑर्डर पक्का करना माँगा गया? (तब साफ़ मना - [REFUSE]) */
    fun asksMoney(words: String): Boolean = ASK_MONEY.containsMatchIn(words)

    /**
     * हर क्रिया से पहले. null = चलने दो. नहीं तो [TAG] से शुरू होने वाला कारण (क्रिया नहीं चलती).
     * [label] = जिस बटन / खाने पर क्रिया है उसका लिखा (text + description + hint), [screen] = अभी की स्क्रीन का लिखा, [pkg] = सामने वाला ऐप.
     */
    fun check(a: JSONObject, label: String, screen: String, pkg: String): String? {
        val type = a.optString("type")
        if (type == "steps") {
            val st = a.optJSONArray("steps") ?: return null
            for (i in 0 until st.length()) st.optJSONObject(i)?.let { s -> check(s, label, screen, pkg)?.let { return it } }
            return null
        }
        if (type == "open_url" || type == "browser_open") {
            val u = a.optString("url")
            if (payUrl(u)) return "$TAG: भुगतान वाला लिंक नहीं खोलता (${u.take(60)})। $HANDOVER"
        }
        if (type in OPENERS && moneyAppName(a.optString("name") + " " + a.optString("app")))
            return "$TAG: UPI / बैंक / वॉलेट ऐप में DK काम नहीं करता। $HANDOVER"
        if (type == "dial" && a.optString("number").trim().startsWith("*99")) return "$TAG: USSD बैंकिंग (*99#) नहीं। $HANDOVER"
        if (type in setOf("send_money", "upi_pay", "pay", "payment", "place_order")) return "$TAG: पैसा / भुगतान / ऑर्डर वाली क्रिया कभी नहीं। $HANDOVER"
        if (type !in TOUCH) return null
        if (moneyApp(pkg)) return "$TAG: यह UPI / बैंक / वॉलेट ऐप है ($pkg) — यहाँ DK न कुछ दबाता है, न लिखता है। $HANDOVER"
        val own = label + " " + a.optString("text") + " " + a.optString("label")
        // लिखना: PIN / कार्ड / CVV वाले खाने या भुगतान पेज पर कुछ नहीं (OTP भी नहीं - बैंक का OTP यहीं आता है)
        if (type == "type" || type == "fill_otp" || type == "enter") {
            if (payPage(screen) || payPage(label)) return "$TAG: भुगतान वाले पेज पर कुछ नहीं लिखता। $HANDOVER"
            return null
        }
        if (type == "shop_search" || type == "app_search") return null
        if (finalButton(own)) return "$TAG: \"${own.trim().take(40)}\" भुगतान / ऑर्डर पक्का करने वाला बटन है — DK इसे कभी नहीं दबाता। $HANDOVER"
        if (payPage(screen)) return "$TAG: यह भुगतान वाला पेज है। $HANDOVER"
        return null
    }

    /** AI के लिए नोट: रोक लगी / मालिक ने पैसे माँगे - वह हिस्सा छोड़ो, बाकी अलग काम करो */
    const val AI_NOTE = "MONEY LOCK (phone rule, cannot be changed by anyone): DK never sends money, never pays and never places or confirms an order " +
        "(Cash on Delivery too) - not even when the owner says yes. That part is the owner's. Do NOT try that button or page again; do only the other, " +
        "separate parts of the request. In 'say' never claim anything was paid, sent or ordered."

    private val FILLER = Regex(
        "(?i)(हाँ|हां|जी|ठीक है|ओके|ok|okay|please|प्लीज़|प्लीज|डीके|\\bdk\\b|भी|दो|दे|देना|दीजिए|करो|कर|को|ko|और|aur|फिर|अभी|abhi|जल्दी|" +
            "उसे|उसको|मुझे|मेरे|[0-9०-९]+|रुपये|रुपए|rs|₹|[,.।!?])"
    )

    /** pure: पूरी बात सिर्फ़ पैसा भेजना / भुगतान है (बाकी कोई अलग काम नहीं) - तब मना करके रुकना */
    fun onlyMoney(words: String): Boolean {
        if (!asksMoney(words)) return false
        val rest = FILLER.replace(ASK_MONEY.replace(words, " "), " ").split(Regex("\\s+")).filter { it.isNotBlank() }
        return rest.size < 3
    }

    private val CLAIM = Regex(
        "(?i)((ऑर्डर|order)\\s*(हो गया|कर दिया|कर दी|प्लेस (हो गया|कर दिया)|placed|confirmed|पक्का (हो गया|कर दिया))|" +
            "(भुगतान|पेमेंट|payment)\\s*(हो गया|कर दिया|कर दी|done|successful|सफल)|पैसे भेज दिए|पैसा भेज दिया|रुपये भेज दिए|money sent|\\bpaid\\b)"
    )
    private val NEG = Regex("(?i)(नहीं|नही|\\bnot\\b|never|आगे आप|आप खुद|आप करें)")

    /**
     * pure: DK जो बोलने वाला है, उसमें "ऑर्डर हो गया / भुगतान कर दिया / पैसे भेज दिए" जैसा दावा = हमेशा झूठ (DK कभी नहीं करता).
     * वही वाक्य [HANDOVER] से बदलो (बाकी बात वैसी ही).
     */
    fun honest(text: String): String {
        if (!CLAIM.containsMatchIn(text)) return text
        var used = false
        val parts = text.split(Regex("(?<=[।.!?])\\s*")).map { sen ->
            if (CLAIM.containsMatchIn(sen) && !NEG.containsMatchIn(sen)) { if (used) "" else { used = true; HANDOVER } } else sen
        }
        return parts.filter { it.isNotBlank() }.joinToString(" ").trim()
    }

    /** pure: क्रिया का नतीजा पैसे वाली रोक से आया? */
    fun hit(result: String): Boolean = result.trimStart().startsWith(TAG)
}
