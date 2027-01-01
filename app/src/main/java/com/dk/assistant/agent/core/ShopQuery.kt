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
        listOf("प्लेट", "plate", "plates") to "plate",
    )

    private val DEVANAGARI = Regex("[\\u0900-\\u097F]")

    private fun norm(text: String) = " " + text.lowercase().replace(Regex("[,।!?]"), " ").replace(Regex("\\s+"), " ").trim() + " "

    /** बात में कौन-सी चीज़ (पूरे शब्द से - "करवा" में "रवा" नहीं), अंग्रेज़ी नाम; न मिले = कपड़े वगैरह ([ShopAsk.item]) या null */
    fun item(text: String): String? {
        val t = norm(text)
        return ITEMS.flatMap { (ws, en) -> ws.map { it to en } }.sortedByDescending { it.first.length }
            .firstOrNull { (w, _) -> t.contains(" $w ") }?.second ?: ShopAsk.item(text)
    }

    /**
     * हिंदी बात से चीज़ का अंग्रेज़ी नाम + मात्रा ("sugar 1 kg"). कोई जानी-पहचानी चीज़ नहीं = null.
     * 16 दिसंबर 2026 (मालिक: "यूज़र ने जो बोला, उसकी काम की हर बात समझे"): पहले कोई भी एक जानी चीज़ मिली तो बाकी शब्द फेंक दिए
     * जाते थे - "पनीर बटर मसाला" -> "paneer", "अमूल दूध" -> "milk" (ब्रांड गया), "आलू प्याज टमाटर" -> "onion" (दो चीज़ें गईं).
     * अब अनुवाद सिर्फ़ तब जब बात में चीज़ + मात्रा (+ रंग / आदेश-शब्द) के सिवा कुछ न बचे और चीज़ एक ही हो; वरना null
     * (तब खोज-शब्द वैसा ही, सिर्फ़ आदेश-शब्द हटाकर - कोई ज़रूरी शब्द नहीं खोता).
     */
    fun english(text: String): String? {
        val name = item(text) ?: return null
        if (items(text).size > 1 || leftover(text).isNotEmpty()) return null
        return listOfNotNull(name, qty(text)).joinToString(" ")
    }

    /** मात्रा / शर्त के शब्द (खोज-शब्द का हिस्सा नहीं, पर AI को पूरा goal दिखता है) */
    private val PRICE = Regex("(?:₹\\s*\\d+|\\d+\\s*(?:रुपये|रुपए|रुपया|रु|rs\\.?|rupees?|₹))(?:\\s*(?:के|से|तक|का|की))*(?:\\s*(?:अंदर|अन्दर|नीचे|कम|तक|बजट|under|below))?|(?:under|below)\\s*\\d+", RegexOption.IGNORE_CASE)
    private val SOFT = setOf("के", "का", "की", "को", "है", "हैं", "हो", "ना", "जी", "भाई", "यार", "जरा", "ज़रा", "थोड़ा", "थोड़ी", "थोड़े", "वाला", "वाली", "वाले",
        "मुझे", "हमें", "चाहिए", "लेना", "लेनी", "लेने", "देना", "दो", "एक", "अच्छा", "अच्छी", "अच्छे", "बढ़िया", "ताज़ा", "ताजा", "ताज़े", "ताजे", "प्लीज़", "प्लीज")

    private val CONDITION = Regex("(?i)सस्त|महँग|महंग|बढ़िया|सबसे अच्छ|best|cheap|rating|रेटिंग|review|रिव्यू|discount|डिस्काउंट|offer|ऑफ़र|ऑफर")

    /** बात में दाम / पसंद की शर्त ("500 रुपये के अंदर", "सबसे सस्ता", "अच्छी रेटिंग वाला")? - तब नतीजे जाँचकर चुनना है. pure */
    fun hasCondition(goal: String): Boolean = PRICE.containsMatchIn(goal) || CONDITION.containsMatchIn(goal)

    /** चीज़ / मात्रा / रंग / आदेश-शब्द हटाकर जो शब्द बचे (ब्रांड, पकवान का नाम...) - ख़ाली = बात पूरी समझी गई. pure */
    fun leftover(text: String): List<String> {
        var t = norm(AppAgent.cleanQuery(PRICE.replace(text, " ")))
        val known = (ITEMS.flatMap { it.first } + ShopAsk.knownWords() + UNIT.flatMap { it.first } + NUM.keys + AppAgent.appWords()).sortedByDescending { it.length }
        for (w in known) t = t.replace(" ${w.lowercase()} ", " ").replace(" ${w.lowercase()} ", " ")
        return t.split(' ').filter { it.isNotBlank() && it !in SOFT && !it.matches(Regex("\\d+(?:\\.\\d+)?")) }
    }

    /**
     * बात में कई सामान ("आलू, प्याज और टमाटर", "दूध और ब्रेड") - हर एक का अंग्रेज़ी नाम, बोले क्रम में. एक ही = 1 आइटम की सूची. pure
     * (शब्द के भीतर का हिस्सा नहीं गिना जाता - पूरे शब्द से)
     */
    fun items(text: String): List<String> {
        val t = norm(text)
        val words = ITEMS.flatMap { (ws, en) -> ws.map { it to en } }.sortedByDescending { it.first.length }
        val hits = ArrayList<Pair<Int, String>>(); var rest = t
        for ((w, en) in words) {
            var i = rest.indexOf(" $w ")
            while (i >= 0) { hits.add(i to en); rest = rest.substring(0, i + 1) + " ".repeat(w.length) + rest.substring(i + 1 + w.length); i = rest.indexOf(" $w ") }
        }
        return hits.sortedBy { it.first }.map { it.second }.distinct()
    }

    /** सामान की सूची साफ़ बोली गई? (3+ चीज़ें, या 2 चीज़ें "और / , / aur" से अलग) - "पनीर बटर मसाला" जैसा पकवान सूची नहीं. pure */
    fun shoppingList(text: String): List<String> {
        val all = items(text)
        if (all.size < 2 || leftover(text).isNotEmpty()) return emptyList()
        return if (all.size >= 3 || Regex("(?i),| और | aur | and | तथा ").containsMatchIn(" ${text.lowercase()} ")) all else emptyList()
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

    /**
     * 1 जनवरी 2027 (मालिक: "एक चीज़ कार्ट में डाली, दूसरी बोली - सर्च किया और बोला ऐड हो गया, पर ऐड नहीं किया"). जड़: ADD से ठीक पहले
     * वाली स्क्रीन पर कार्ट-बार छिपा था (कीबोर्ड / सर्च पेज) = गिनती 0, बाद में पहली चीज़ वाला "1 item | View cart" दिखा = झूठा हाँ.
     * अब [base] = इस ऐप में अब तक देखी कार्ट की गिनती (पिछली बार से भी): बढ़ी तभी हाँ; "View cart" (कमज़ोर) सिर्फ़ तब जब कार्ट पहले ख़ाली था. pure
     */
    fun cartGrew(base: Int, before: String, after: String): Boolean {
        val b = before.lowercase(); val a = after.lowercase()
        if (STRONG.any { a.contains(it) && !b.contains(it) }) return true
        if (cartCount(a) > base) return true
        return base == 0 && WEAK.any { a.contains(it) && !b.contains(it) }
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
            // 1 जनवरी 2027 (मालिक: "पहले प्रोडक्ट पे टैप करे, फिर ऐड टू कार्ड ढूँढे; ऊपर दिख रहा कोई भी Add to cart नहीं; 3 साइज़ आएँ तो सही वाला")
            "First TAP THAT PRODUCT (its name / photo) to open its own page, check name + size there, then find and tap its ADD / Add to cart. " +
            "Never tap an Add / Add to cart that belongs to another product, a banner, an ad or a 'sponsored' row at the top. " +
            "If after ADD a size / pack sheet opens (several rows like single, 3 pack, 6 pack, each with its own ADD), tap ADD on the row the user asked for " +
            "(nothing said = the single / 1 piece row) - the item is NOT in the cart until that row shows '- 1 +' or the cart count grows. " +
            "Flipkart app: it has two parts at the top - 'Flipkart' and 'Minutes'; unless the user said Minutes, tap the 'Flipkart' tab and use ITS search bar. " +
            "If the exact product is not available, do NOT add anything else - tell the user. " +
            shoppingList(userWords).let { l -> if (l.size < 2) "" else "SHOPPING LIST (${l.size} items): ${l.joinToString(", ")} - search and add EACH item separately " +
                "(one search per item, in this order), then tell the user which ones were added and which were not found. " } +
            "Login / location / OTP / CAPTCHA on screen = stop and ask the user. Talk to the user only in Hindi."
    }
}
