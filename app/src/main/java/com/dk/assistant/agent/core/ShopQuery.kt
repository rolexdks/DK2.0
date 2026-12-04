package com.dk.assistant.agent.core

/**
 * 4 दिसंबर 2026 (मालिक: Universal Android Agent - "पूरी बात Search Box में मत डालो, सिर्फ़ चीज़ + मात्रा, अंग्रेज़ी में"):
 * "मुझे एक किलो चीनी चाहिए" -> "sugar 1 kg". जड़: shop_search / ऐप में खोज में बोली हुई हिंदी बात जैसी की तैसी जाती थी
 * ("एक किलो चीनी") - Zepto / Blinkit / Amazon अंग्रेज़ी नाम पर सबसे सही नतीजे देते हैं.
 * अंग्रेज़ी में बोली बात = वैसी ही (पहले जैसा). सूची में न मिली चीज़ = पुराना शब्द ही (अंदाज़े से कुछ और नहीं).
 * pure Kotlin - JVM test ([ShopQueryTest]).
 */
object ShopQuery {
    /** हिंदी / बोलचाल के शब्द -> अंग्रेज़ी नाम (लंबे शब्द पहले जाँचे जाते हैं, "चाय पत्ती" > "चाय") */
    private val ITEMS: List<Pair<List<String>, String>> = listOf(
        listOf("चीनी", "शक्कर", "शुगर", "cheeni", "chini", "shakkar") to "sugar",
        listOf("गुड़", "गुड") to "jaggery",
        listOf("नमक", "namak") to "salt",
        listOf("आटा", "गेहूं का आटा", "गेहूँ का आटा", "atta") to "atta",
        listOf("मैदा", "maida") to "maida",
        listOf("बेसन", "besan") to "besan",
        listOf("सूजी", "रवा", "suji", "sooji") to "sooji",
        listOf("चावल", "chawal") to "rice",
        listOf("पोहा", "poha") to "poha",
        listOf("तूर दाल", "अरहर दाल", "अरहर") to "toor dal",
        listOf("मूंग दाल", "मूँग दाल") to "moong dal",
        listOf("चना दाल") to "chana dal",
        listOf("मसूर दाल", "मसूर") to "masoor dal",
        listOf("दाल", "dal", "daal") to "dal",
        listOf("राजमा", "rajma") to "rajma",
        listOf("काबुली चना", "छोले") to "kabuli chana",
        listOf("सरसों का तेल", "सरसों तेल") to "mustard oil",
        listOf("सूरजमुखी तेल") to "sunflower oil",
        listOf("तेल", "tel") to "cooking oil",
        listOf("देसी घी", "घी", "ghee") to "ghee",
        listOf("मक्खन", "बटर", "makhan") to "butter",
        listOf("दूध", "doodh") to "milk",
        listOf("दही", "dahi") to "curd",
        listOf("पनीर", "paneer") to "paneer",
        listOf("छाछ", "मट्ठा") to "buttermilk",
        listOf("अंडे", "अंडा", "ande", "anda") to "eggs",
        listOf("ब्रेड", "डबल रोटी", "bread") to "bread",
        listOf("चाय पत्ती", "चायपत्ती", "चाय", "chai patti") to "tea",
        listOf("कॉफ़ी", "कॉफी", "coffee") to "coffee",
        listOf("बिस्कुट", "biscuit") to "biscuits",
        listOf("नमकीन", "namkeen") to "namkeen",
        listOf("चिप्स", "chips") to "chips",
        listOf("मैगी", "नूडल्स", "maggi") to "maggi noodles",
        listOf("हल्दी", "haldi") to "turmeric powder",
        listOf("लाल मिर्च", "मिर्च पाउडर") to "red chilli powder",
        listOf("धनिया पाउडर") to "coriander powder",
        listOf("जीरा", "jeera") to "jeera",
        listOf("गरम मसाला") to "garam masala",
        listOf("प्याज़", "प्याज", "कांदा", "pyaz", "pyaj") to "onion",
        listOf("आलू", "aloo") to "potato",
        listOf("टमाटर", "tamatar") to "tomato",
        listOf("हरी मिर्च") to "green chilli",
        listOf("अदरक", "adrak") to "ginger",
        listOf("लहसुन", "lahsun") to "garlic",
        listOf("धनिया", "dhaniya") to "coriander leaves",
        listOf("नींबू", "निंबू", "nimbu") to "lemon",
        listOf("खीरा", "kheera") to "cucumber",
        listOf("गाजर", "gajar") to "carrot",
        listOf("पालक", "palak") to "spinach",
        listOf("केले", "केला", "kela") to "banana",
        listOf("सेब", "seb") to "apple",
        listOf("आम", "aam") to "mango",
        listOf("अंगूर", "angoor") to "grapes",
        listOf("संतरा", "संतरे") to "orange",
        listOf("पानी की बोतल", "पानी") to "water bottle",
        listOf("कोल्ड ड्रिंक", "cold drink") to "cold drink",
        listOf("नहाने का साबुन", "साबुन", "sabun") to "bath soap",
        listOf("कपड़े धोने का पाउडर", "सर्फ", "डिटर्जेंट") to "detergent powder",
        listOf("बर्तन साबुन", "बर्तन धोने का") to "dishwash",
        listOf("शैम्पू", "शैंपू", "shampoo") to "shampoo",
        listOf("टूथपेस्ट", "मंजन", "toothpaste") to "toothpaste",
        listOf("टूथब्रश", "ब्रश") to "toothbrush",
        listOf("सैनिटरी पैड", "पैड") to "sanitary pads",
        listOf("डायपर", "diaper") to "diapers",
        listOf("अगरबत्ती", "agarbatti") to "agarbatti",
        listOf("माचिस", "machis") to "matchbox",
    )

    /** मात्रा: अंक / हिंदी संख्या + इकाई */
    private val NUM = mapOf(
        "आधा" to "0.5", "आधी" to "0.5", "डेढ़" to "1.5", "ढाई" to "2.5", "सवा" to "1.25",
        "एक" to "1", "दो" to "2", "तीन" to "3", "चार" to "4", "पांच" to "5", "पाँच" to "5", "छह" to "6", "छः" to "6",
        "सात" to "7", "आठ" to "8", "नौ" to "9", "दस" to "10", "बारह" to "12", "बीस" to "20", "पचास" to "50", "सौ" to "100",
        "पाव" to "0.25",
    )
    private val UNIT = listOf(
        listOf("किलोग्राम", "किलो", "kilo", "kg") to "kg",
        listOf("ग्राम", "gram", "gm", "g") to "g",
        listOf("लीटर", "litre", "liter", "ltr", "l") to "l",
        listOf("मिलीलीटर", "मिली", "ml") to "ml",
        listOf("दर्जन", "dozen") to "dozen",
        listOf("पैकेट", "पैकेट्स", "packet", "pack") to "pack",
        listOf("पीस", "piece", "pcs") to "pcs",
    )

    private val DEVANAGARI = Regex("[\\u0900-\\u097F]")

    private fun norm(text: String) = " " + text.lowercase().replace(Regex("[,।!?]"), " ").replace(Regex("\\s+"), " ").trim() + " "

    /** बात में कौन-सी चीज़ (पूरे शब्द से - "करवा" में "रवा" नहीं), अंग्रेज़ी नाम; न मिले = कपड़े वगैरह ([ShopAsk.item]) या null */
    fun item(text: String): String? {
        val t = norm(text)
        return ITEMS.flatMap { (ws, en) -> ws.map { it to en } }.sortedByDescending { it.first.length }
            .firstOrNull { (w, _) -> t.contains(" $w ") }?.second ?: ShopAsk.item(text)
    }

    /** हिंदी बात से चीज़ का अंग्रेज़ी नाम + मात्रा ("sugar 1 kg"). कोई जानी-पहचानी चीज़ नहीं = null */
    fun english(text: String): String? {
        val name = item(text) ?: return null
        return listOfNotNull(name, qty(text)).joinToString(" ")
    }

    /** "एक किलो" -> "1 kg", "500 ग्राम" -> "500 g", "आधा किलो" -> "500 g", "2 लीटर" -> "2 l". न हो = null */
    fun qty(text: String): String? {
        val t = " " + text.lowercase().replace(Regex("\\s+"), " ").trim() + " "
        val unitWords = UNIT.flatMap { (ws, u) -> ws.map { it to u } }.sortedByDescending { it.first.length }
        for ((w, u) in unitWords) {
            // अकेला "g" / "l" = सिर्फ़ अंक के साथ ("500 g"); बाकी इकाई बिना अंक = 1 ("किलो चीनी" = 1 kg)
            val num = "(\\d+(?:\\.\\d+)?|${NUM.keys.joinToString("|")})"
            val m = Regex("(?:^|\\s)" + (if (w.length == 1) num else "$num?") + "\\s*" + Regex.escape(w) + "(?=\\s)").find(t) ?: continue
            val raw = m.groupValues[1]
            val n = (if (raw.isBlank()) "1" else NUM[raw] ?: raw).toDoubleOrNull() ?: continue
            return when {
                u == "kg" && n < 1 -> "${(n * 1000).toInt()} g"
                u == "l" && n < 1 -> "${(n * 1000).toInt()} ml"
                else -> (if (n % 1.0 == 0.0) n.toInt().toString() else n.toString()) + " " + u
            }
        }
        return null
    }

    /**
     * खोज-बॉक्स में जाने वाला शब्द: हिंदी बात = अंग्रेज़ी नाम + मात्रा; अंग्रेज़ी / सूची में नहीं = वैसी ही (पहले जैसा).
     */
    fun forSearch(q: String): String {
        val s = q.trim()
        // 4 दिसंबर 2026 (जाँच): अंग्रेज़ी खोज वैसी ही - "Open Secret", "Buy 1 Get 1", "Lay's", "1.5 kg" न बिगड़ें
        if (!DEVANAGARI.containsMatchIn(s)) return s
        // हिंदी: नाम + मात्रा पूरी बात से (दशमलव सही: "1.5 लीटर" = 1.5 l); न पहचानी चीज़ = आदेश-शब्द हटाकर, "1.5" बचाकर
        english(s)?.let { return it }
        val keep = "\u0000"
        return AppAgent.cleanQuery(s.replace(Regex("(?<=\\d)\\.(?=\\d)"), keep)).replace(keep, ".").ifBlank { s }
    }

    /** पहली खोज में सही चीज़ न मिले तो अगली कोशिशें: सिर्फ़ नाम (मात्रा बिना), फिर उसका हिंदी शब्द. pure */
    fun retries(userWords: String): List<String> {
        val name = item(userWords) ?: return emptyList()
        val first = english(userWords)
        val hi = ITEMS.firstOrNull { it.second == name }?.first?.firstOrNull()
        return listOfNotNull(name.takeIf { it != first }, hi).distinct()
    }

    private val SHOP_PKG = listOf("zepto", "blinkit", "grofers", "swiggy", "instamart", "zomato", "bigbasket", "jiomart", "dmart", "amazon",
        "flipkart", "meesho", "myntra", "ajio", "nykaa", "tatacliq", "snapdeal", "kpnfresh", "licious", "countrydelight", "milkbasket")

    /** यह ऐप खरीदारी / खाने का है? (वहीं हिंदी चीज़ अंग्रेज़ी में खोजी जाए; WhatsApp / YouTube में नाम वैसे ही) pure */
    fun shopApp(pkgOrName: String): Boolean = pkgOrName.lowercase().let { p -> SHOP_PKG.any { p.contains(it) } }

    private val CART_COUNT = Regex("(\\d+)\\s*(?:items?|आइटम)", RegexOption.IGNORE_CASE)
    private val STRONG = listOf("added to cart", "added to bag", "added to basket", "added to your cart", "added to your bag", "item added",
        "items added", "कार्ट में जोड़", "कार्ट में जुड़", "कार्ट में डाल दिया", "बैग में जोड़")
    private val WEAK = listOf("go to cart", "go to bag", "view cart", "view bag", "view basket", "remove from cart", "proceed to cart")

    private val CART_LINE = Regex("cart|bag|basket|कार्ट|₹|rs\\.?\\s*\\d", RegexOption.IGNORE_CASE)

    private val NOT_CART = Regex("showing|results?|products|found|नतीजे", RegexOption.IGNORE_CASE)

    /** कार्ट बार की गिनती ("1 item | ₹45 View cart"); खोज के "24 items" (बिना ₹ / cart) नहीं गिने जाते. pure */
    fun cartCount(screen: String): Int {
        val ls = screen.lines()
        // बार के हिस्से अलग-अलग पंक्ति में हो सकते हैं ("1 item" / "₹45" / "View cart") - आस-पास की 2 पंक्तियाँ भी देखो
        return ls.indices.filter { i -> (maxOf(0, i - 2)..minOf(ls.lastIndex, i + 2)).any { CART_LINE.containsMatchIn(ls[it]) } }
            .filterNot { i -> NOT_CART.containsMatchIn(ls[i]) }
            .flatMap { i -> CART_COUNT.findAll(ls[i]).mapNotNull { it.groupValues[1].toIntOrNull() }.toList() }.maxOrNull() ?: 0
    }

    /**
     * कार्ट में सच में जुड़ा? पहले ([before]) और बाद ([after]) की स्क्रीन से:
     * - "Added to cart" जैसा साफ़ संदेश, या
     * - "N items" की गिनती बढ़ी / पहली बार दिखी (Zepto / Blinkit में Add बटन "- 1 +" बनता है, नीचे "1 item" बार), या
     * - "View cart" पहले नहीं था, अब आया.
     * जड़ (पुराना): कार्ट में पहले से कुछ हो तो "View cart" हमेशा दिखता था = बिना जुड़े भी "जोड़ दिया". pure
     */
    fun cartAdded(before: String, after: String): Boolean {
        val b = before.lowercase(); val a = after.lowercase()
        if (STRONG.any { a.contains(it) && !b.contains(it) } || STRONG.any { a.contains(it) } && b.isBlank()) return true
        if (cartCount(a) > cartCount(b)) return true
        return WEAK.any { a.contains(it) && !b.contains(it) }
    }

    private val BUY = Regex("मँगा|मंगा|मंगवा|मँगवा|खरीद|ख़रीद|ऑर्डर|आर्डर|कार्ट|order|buy|cart|zepto|blinkit|instamart|bigbasket|jiomart|ज़ेप्टो|जेप्टो|ब्लिंकिट|इंस्टामार्ट", RegexOption.IGNORE_CASE)

    /** खरीदारी का काम? (कोई सामान + मँगाना / खरीदना / ऐप का नाम) pure */
    fun shopGoal(goal: String): Boolean = item(goal) != null && BUY.containsMatchIn(goal)

    private val MOVES = setOf("click", "tap", "tap_text", "click_text", "enter", "scroll", "swipe", "back", "open_app", "long_click", "steps", "app_search", "shop_search")

    /** यह कदम स्क्रीन बदल सकता है? pure */
    fun movesScreen(type: String): Boolean = type.lowercase() in MOVES

    const val SKIP_NOTE = "NOTE: remaining actions skipped - the screen may have changed. Look at the new screen and plan the next single step."

    /** स्क्रीन वाले एजेंट के लिए नियम (कार्ट / खरीदारी वाला काम) - ऐप कोई भी हो */
    fun agentRule(userWords: String): String {
        val q = english(userWords)
        val tries = retries(userWords)
        return "\nSHOP SEARCH RULE (any shopping / grocery app - Zepto, Blinkit, Instamart, BigBasket, Amazon, Flipkart...): " +
            "type ONLY the product + size/weight in short English into the app's search box" +
            (if (q != null) " - here: \"$q\"" else " (e.g. 'मुझे एक किलो चीनी चाहिए' -> 'sugar 1 kg')") +
            ", never the user's whole sentence. If the results do not show that product, search again" +
            (if (tries.isNotEmpty()) " with: " + tries.joinToString(", ") { "\"$it\"" } else " with a simpler name, then the Hindi word") + ". " +
            "Pick the result whose name AND weight/size match (read name, weight, price on screen; use look if unclear). " +
            "Tap Add on THAT product's own card; if there is no Add, open the product and tap Add to cart. " +
            "If the exact product is not available, do NOT add anything else - tell the user. " +
            "Login / location / OTP / CAPTCHA on screen = stop and ask the user. Talk to the user only in Hindi."
    }
}
