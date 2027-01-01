package com.dk.assistant.agentic

import org.json.JSONObject

/**
 * 1 जनवरी 2027 (मालिक): "पैसे की पक्की रोक - सिर्फ़ पैसे वाली. DK कभी किसी को पैसा न भेजे, न भुगतान करे (हाँ कहने पर भी नहीं)."
 * कोई सेटिंग / switch / मालिक की "हाँ" इसे बंद नहीं करती - इस फ़ाइल में कोई सेटिंग पढ़ी ही नहीं जाती, जानबूझकर.
 * [check] हर क्रिया से पहले चलता है ([com.dk.assistant.DKAccessibilityService.perform] की पहली जाँचों में) = एजेंट, कतार, सीधे आदेश - हर रास्ता.
 *
 * सिर्फ़ पैसा: Pay / Pay now / Pay ₹.. / UPI PIN / Send money / बैंक-UPI-वॉलेट ऐप / भुगतान लिंक / कार्ड-PIN-नेट-बैंकिंग वाला पेज.
 * ऑर्डर / Cash on Delivery / Place order पर यह रोक नहीं (वहाँ पैसा नहीं जाता - उनके लिए पहले वाले नियम वैसे ही).
 * pure - JVM test (MoneyLockJan01Test).
 */
object MoneyLock {
    /** [check] का नतीजा इसी से शुरू (ERROR = हर जगह "कदम नहीं हुआ" - [com.dk.assistant.HonestGuard.actionFailed]) */
    const val TAG = "ERROR MONEY_LOCK"

    const val HANDOVER = "भुगतान का कदम आ गया है — आगे आप खुद करें। DK कभी पैसा नहीं भेजता, न भुगतान करता।"
    const val REFUSE = "माफ़ कीजिए, मैं किसी को पैसे नहीं भेज सकता और भुगतान नहीं करता — यह आपकी सुरक्षा का पक्का नियम है। भुगतान आप खुद करें।"

    /** UPI / बैंक / वॉलेट ऐप (नाम में pay / bank न हो तब भी) - [com.dk.assistant.PayGuardRules.KNOWN] के साथ */
    private val MONEY_PKGS = listOf(
        "com.phonepe.app", "net.one97.paytm", "com.google.android.apps.nbu.paisa.user", "in.org.npci.upiapp",
        "com.sbi.", "com.csam.icici", "com.snapwork.hdfc", "com.enstage.wibmo", "com.axis.mobile", "com.msf.kbank",
        "com.bankofbaroda", "com.canarabank", "com.infrasofttech.indianbank", "com.idbibank", "com.pnb", "com.unionbank",
        "com.dreamplug.androidapp", "com.mobikwik_new", "com.freecharge.android", "money.super.payments", "com.naviapp",
        "com.fampay.in", "com.slice", "com.google.android.apps.walletnfcrel", "com.paypal.android", "com.squareup.cash",
        "com.venmo", "com.whatsapp.payments", "in.amazon.mshop.android.pay", "com.jio.jiopay", "com.airtel.money", "com.upi.", "com.bhim",
    )

    /** pure: यह पैकेज पैसे वाला ऐप है? */
    fun moneyApp(pkg: String): Boolean {
        val p = pkg.lowercase().trim()
        if (p.isBlank()) return false
        if (MONEY_PKGS.any { p.startsWith(it.lowercase()) }) return true
        if (p in com.dk.assistant.PayGuardRules.KNOWN.map { it.lowercase() }) return true
        return p.contains("bank") || p.contains(".upi") || p.contains("upiapp") || p.contains("wallet") || p.endsWith(".pay") || p.contains(".pay.")
    }

    private val MONEY_NAMES = Regex(
        "(phone ?pe|फोन ?पे|फ़ोन ?पे|paytm|पेटीएम|g ?pay|google ?pay|गूगल ?पे|जी ?पे|bhim|भीम|\\bupi\\b|यूपीआई|\\bcred\\b|mobikwik|" +
            "freecharge|amazon ?pay|अमेज़न ?पे|super\\.?money|fampay|yono|imobile|\\bbank\\b|बैंक|net ?banking|नेट ?बैंकिंग|" +
            "\\bwallet\\b|वॉलेट|paypal|whatsapp ?pay|jio ?pay|airtel ?money)",
        RegexOption.IGNORE_CASE
    )

    /** pure: "PhonePe खोलो" = पैसे वाला ऐप */
    fun moneyAppName(name: String): Boolean = MONEY_NAMES.containsMatchIn(name)

    /** दबाते ही पैसा जाए: Pay / Pay now / Pay ₹199 / UPI PIN / Send money ... ("Proceed to pay", "Place order", COD नहीं) */
    private val PAY_BUTTON = Regex(
        "(^\\s*pay\\s*$|\\bpay\\s*(now|₹|rs\\.?|inr|securely|using|via|with|\\d)|\\bpaynow\\b|make (a )?payment|confirm (&|and) pay|" +
            "complete (the |your )?payment|swipe to pay|slide to pay|tap to pay|upi ?pin|\\bm-?pin\\b|enter (your )?pin|" +
            "send money|transfer money|money transfer|bank transfer|send ₹|\\bsend\\s*₹|pay bill|bill pay|recharge now|" +
            "भुगतान करें|भुगतान करो|पे करें|पे करो|पैसे भेज|पैसा भेज|रुपये भेज|यूपीआई पिन|एमपिन|पिन डालें)",
        RegexOption.IGNORE_CASE
    )

    /** नकद (पैसा ऑनलाइन नहीं जाता) - भुगतान पेज पर भी यह चुनना ठीक */
    private val CASH = Regex("(cash on delivery|\\bcod\\b|pay on delivery|pay (by |in )?cash|कैश ऑन डिलीवरी|नकद)", RegexOption.IGNORE_CASE)

    /** pure: बटन / खाने का नाम सीधे पैसा भेजने वाला? */
    fun payButton(label: String): Boolean = PAY_BUTTON.containsMatchIn(label) && !CASH.containsMatchIn(label)

    /** pure: नकद वाला विकल्प? */
    fun cash(label: String): Boolean = CASH.containsMatchIn(label)

    /** पैसे वाला पेज: PIN / कार्ड / CVV / नेट-बैंकिंग / राशि डालना */
    private val PAY_PAGE = Regex(
        "(upi ?pin|enter (your )?(upi |m)?pin|\\bm-?pin\\b|\\bcvv\\b|card number|expiry (date)?|net ?banking|" +
            "यूपीआई पिन|एमपिन|पिन डालें|कार्ड नंबर|नेट ?बैंकिंग|enter amount|राशि डालें|amount to (send|pay))",
        RegexOption.IGNORE_CASE
    )

    /** pure: स्क्रीन पैसे वाला पेज है? */
    fun payPage(screen: String): Boolean = PAY_PAGE.containsMatchIn(screen)

    private val PAY_URL = Regex(
        "(^\\s*(upi|phonepe|paytmmp|tez|gpay|credpay|bhim)://|razorpay|rzp\\.io|payu|paytm\\.me|p\\.paytm|phonepe\\.com/pay|" +
            "pay\\.google|gpay\\.app|paypal\\.me|paypal\\.com/(pay|send|checkoutnow)|cashfree|instamojo|billdesk|ccavenue|" +
            "[?&]pa=|juspay|stripe\\.com/pay|buy\\.stripe|checkout\\.stripe)",
        RegexOption.IGNORE_CASE
    )

    /** pure: भुगतान वाला लिंक? */
    fun payUrl(url: String): Boolean = PAY_URL.containsMatchIn(url)

    private val TOUCH = setOf("click", "long_click", "tap", "type", "enter", "swipe", "click_text", "fill_otp")
    private val OPENERS = setOf("open_app", "app_search", "shop_search", "app_settings")

    /** मालिक ने पैसे भेजने / भुगतान करने को कहा ("पैसे भेज दो", "पेमेंट कर दो", "UPI से 500 भेजो") */
    private val ASK_MONEY = Regex(
        "((पैसे|पैसा|रुपये|रुपए|रुपया|₹|\\brs\\b|money|\\bupi\\b|यूपीआई).{0,30}(भेज|bhej|send|transfer|ट्रांसफ))|" +
            "((send|transfer) (money|₹|rs|\\d))|((पेमेंट|भुगतान|payment) (भी )?(कर|kar|पक्का|confirm))|(\\bpay (kar|कर))|(पे कर (दो|देना|दीजिए))",
        RegexOption.IGNORE_CASE
    )

    /** pure: मालिक की बात में पैसा भेजना / भुगतान माँगा? (COD / कैश वाली बात नहीं) */
    fun asksMoney(words: String): Boolean = ASK_MONEY.containsMatchIn(words) && !CASH.containsMatchIn(words) && !QUESTION.containsMatchIn(words)

    /** "पैसे कैसे भेजते हैं?" = जानकारी का सवाल, काम नहीं */
    private val QUESTION = Regex("(?i)(कैसे|kaise|\\bhow\\b|क्या होता|what is|\\?)")

    /**
     * हर क्रिया से पहले. null = चलने दो; नहीं तो [TAG] से शुरू होने वाला कारण (क्रिया नहीं चलती).
     * [label] = जिस बटन / खाने पर क्रिया है उसका लिखा, [screen] = अभी की स्क्रीन का लिखा, [pkg] = सामने वाला ऐप.
     */
    fun check(a: JSONObject, label: String, screen: String, pkg: String): String? {
        val type = a.optString("type")
        if (type == "steps") {
            val st = a.optJSONArray("steps") ?: return null
            for (i in 0 until st.length()) st.optJSONObject(i)?.let { s -> check(s, label, screen, pkg)?.let { return it } }
            return null
        }
        if ((type == "open_url" || type == "browser_open") && payUrl(a.optString("url")))
            return "$TAG: भुगतान वाला लिंक नहीं खोलता। $HANDOVER"
        if (type in OPENERS && moneyAppName(a.optString("name") + " " + a.optString("app")))
            return "$TAG: UPI / बैंक / वॉलेट ऐप में DK काम नहीं करता। $HANDOVER"
        if (type == "dial" && a.optString("number").trim().startsWith("*99")) return "$TAG: USSD बैंकिंग (*99#) नहीं। $HANDOVER"
        if (type in setOf("send_money", "upi_pay", "pay", "payment")) return "$TAG: पैसा भेजने / भुगतान वाली क्रिया कभी नहीं। $HANDOVER"
        if (type !in TOUCH) return null
        if (moneyApp(pkg)) return "$TAG: यह UPI / बैंक / वॉलेट ऐप है — यहाँ DK न कुछ दबाता है, न लिखता है। $HANDOVER"
        val own = (label + " " + a.optString("text") + " " + a.optString("label")).trim()
        if (type == "type" || type == "fill_otp" || type == "enter")
            return if (payPage(screen) || payPage(label)) "$TAG: पैसे वाले पेज (PIN / कार्ड / नेट-बैंकिंग) पर कुछ नहीं लिखता। $HANDOVER" else null
        if (payButton(own)) return "$TAG: \"${own.take(40)}\" पैसा भेजने / भुगतान वाला बटन है — DK इसे कभी नहीं दबाता। $HANDOVER"
        if (payPage(screen) && !cash(own)) return "$TAG: यह पैसे वाला पेज (PIN / कार्ड / नेट-बैंकिंग) है। $HANDOVER"
        return null
    }

    /** AI के लिए नोट */
    const val AI_NOTE = "\nMONEY LOCK (phone rule, nobody can change it): DK never sends money and never pays (UPI / card / wallet / net banking / Pay button) - " +
        "not even when the owner says yes. Do NOT try that button or page again; do only the other parts of the request. " +
        "Never claim anything was paid or money was sent."

    private val CLAIM = Regex(
        "(?i)((भुगतान|पेमेंट|payment)\\s*(हो गया|कर दिया|कर दी|हो गई|done|successful|सफल)|पैसे भेज दिए|पैसा भेज दिया|रुपये भेज दिए|money sent|\\bpaid\\b)"
    )
    private val NEG = Regex("(?i)(नहीं|नही|\\bnot\\b|never|आगे आप|आप खुद|आप करें)")

    /** pure: "भुगतान कर दिया / पैसे भेज दिए" जैसा दावा DK के मुँह से हमेशा झूठ - वह वाक्य [HANDOVER] से बदलो */
    fun honest(text: String): String {
        if (!CLAIM.containsMatchIn(text)) return text
        var used = false
        return text.split(Regex("(?<=[।.!?])\\s*")).map { sen ->
            if (CLAIM.containsMatchIn(sen) && !NEG.containsMatchIn(sen)) { if (used) "" else { used = true; HANDOVER } } else sen
        }.filter { it.isNotBlank() }.joinToString(" ").trim()
    }

    /** pure: क्रिया का नतीजा पैसे वाली रोक से आया? */
    fun hit(result: String): Boolean = result.trimStart().startsWith(TAG)
}
