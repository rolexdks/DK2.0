package com.dk.assistant

/**
 * 9 दिसंबर 2026 (मालिक): "Moto G Neo का प्राइस Amazon पर और Flipkart पर भी सर्च करके बताओ, दोनों कंपेयर करो" -
 * कोई भी चीज़, कितनी भी दुकानें.
 *
 * - ऐप वाला रास्ता (आम): एक बार में एक ही ऐप - Amazon खोलो, खोजो, स्क्रीन पर दिखा असली दाम पढ़ो, होम; फिर Flipkart...
 *   हर दुकान कतार का एक काम ([TaskQueue.Item], domain = "price:<दुकान>"), आख़िर में [compareLine].
 * - वेबसाइट / बैकएंड वाला रास्ता ("वेबसाइट से देखो", "बैकएंड से", "बिना ऐप खोले"): कोई ऐप नहीं खुलता -
 *   इंटरनेट खोज (Tavily -> Exa -> Gemini) से हर दुकान का दाम, फिर वही तुलना.
 *
 * दाम कभी अंदाज़े से नहीं: जो पढ़ा / मिला वही; न मिले तो साफ़ "दाम नहीं पढ़ पाई".
 * Android import नहीं -> JVM test ([PriceCompareTest]).
 */
object PriceCompare {

    data class Shop(val key: String, val label: String, val words: List<String>, val site: String)

    enum class Mode { APP, WEB }

    data class Ask(val product: String, val query: String, val shops: List<Shop>, val mode: Mode)

    /** domain वाला निशान: "price:amazon" (ऐप) / "priceweb:amazon" (वेबसाइट) */
    const val APP_DOMAIN = "price:"
    const val WEB_DOMAIN = "priceweb:"

    val SHOPS = listOf(
        Shop("amazon", "Amazon", listOf("amazon", "amezon", "अमेज़न", "अमेजन", "अमेज़ॉन", "अमेजॉन", "एमेज़ॉन", "एमेजॉन", "ऐमज़ॉन", "ऐमेजॉन", "अमाज़ोन", "अमाजोन"), "amazon.in"),
        Shop("flipkart", "Flipkart", listOf("flipkart", "flip kart", "फ्लिपकार्ट", "फ़्लिपकार्ट", "फ्लिपकाट", "फ्लिप कार्ट", "फिलिपकार्ट"), "flipkart.com"),
        Shop("meesho", "Meesho", listOf("meesho", "misho", "मीशो", "मिशो", "मीसो"), "meesho.com"),
        Shop("myntra", "Myntra", listOf("myntra", "मिंत्रा", "मिन्त्रा", "मंत्रा"), "myntra.com"),
        Shop("ajio", "Ajio", listOf("ajio", "अजियो", "एजियो", "अजीओ"), "ajio.com"),
        Shop("croma", "Croma", listOf("croma", "क्रोमा"), "croma.com"),
        Shop("reliance", "Reliance Digital", listOf("reliance digital", "रिलायंस डिजिटल"), "reliancedigital.in"),
        Shop("jiomart", "JioMart", listOf("jiomart", "jio mart", "जियोमार्ट", "जियो मार्ट"), "jiomart.com"),
        Shop("tatacliq", "Tata CLiQ", listOf("tata cliq", "tatacliq", "टाटा क्लिक"), "tatacliq.com"),
        Shop("vijaysales", "Vijay Sales", listOf("vijay sales", "विजय सेल्स"), "vijaysales.com"),
        Shop("snapdeal", "Snapdeal", listOf("snapdeal", "स्नैपडील"), "snapdeal.com"),
        Shop("nykaa", "Nykaa", listOf("nykaa", "नायका", "नाइका"), "nykaa.com"),
        Shop("blinkit", "Blinkit", listOf("blinkit", "ब्लिंकिट", "ब्लिंक इट"), "blinkit.com"),
        Shop("zepto", "Zepto", listOf("zepto", "ज़ेप्टो", "जेप्टो"), "zeptonow.com"),
        Shop("bigbasket", "BigBasket", listOf("bigbasket", "big basket", "बिगबास्केट", "बिग बास्केट"), "bigbasket.com"),
    )

    private val PRICE = Regex("(प्राइस|प्राईस|प्राइज़|प्राइज|दाम|कीमत|क़ीमत|मूल्य|रेट|price|prize|rate|\\bcost\\b|कितने\\s*(का|की|के|में)|कितना\\s*रुपय|kitne\\s*(ka|ki|ke|me|mein)|\\bdaam\\b|keemat|kimat)", RegexOption.IGNORE_CASE)
    private val COMPARE = Regex("(कंपेयर|कम्पेयर|कंपेर|कम्पेर|तुलना|compare|दोनों|दोनो|सस्ता|सस्ती|सस्ते|महंगा|महँगा|अंतर|फर्क|फ़र्क|डिफरेंट|डिफ़रेंट|डिफरेंस|difference|किस\\s*(पे|पर|में)\\s*(कितना|कितने|सस्ता|कम)|kis\\s*pe|both|sasta)", RegexOption.IGNORE_CASE)
    /** सिर्फ़ "तुलना करो" (दुकान बोले बिना) = Amazon + Flipkart */
    private val COMPARE_STRONG = Regex("(कंपेयर|कम्पेयर|कंपेर|तुलना|compare)", RegexOption.IGNORE_CASE)
    private val WEB = Regex("(वेबसाइट|वेब\\s*साइट|website|web\\s*site|बैक\\s*एंड|बैकएंड|back\\s*-?\\s*end|बिना\\s*ऐप|ऐप\\s*(मत|बिना|खोले\\s*बिना)|without\\s*(the\\s*)?app|इंटरनेट\\s*(से|पर|पे)|internet\\s*(se|pe|par)|online\\s*search|ऑनलाइन\\s*सर्च|ट्रेवली|टैवली|tavily|एक्सा|\\bexa\\b|\\bapi\\b|एपीआई)", RegexOption.IGNORE_CASE)
    private val APP_SAID = Regex("((ऐप|एप|app)\\s*(पे|पर|में|मे|खोल|ओपन|open)|ऐप्स|apps|जाके\\s*देख|जा\\s*के\\s*देख|खोल\\s*के\\s*देख|खोलकर\\s*देख)", RegexOption.IGNORE_CASE)

    fun shopsIn(text: String): List<Shop> {
        val t = text.lowercase()
        return SHOPS.mapNotNull { s -> s.words.mapNotNull { w -> t.indexOf(w).takeIf { it >= 0 } }.minOrNull()?.let { s to it } }
            .sortedBy { it.second }.map { it.first }
    }

    /** दाम की बात है? (दुकान ≥2, या "कंपेयर" के साथ दुकान) - नहीं तो null (पुराना रास्ता वैसा ही) */
    fun parse(text: String): Ask? {
        val t = text.trim()
        if (t.length < 6 || !PRICE.containsMatchIn(t)) return null
        var shops = shopsIn(t)
        when {
            shops.size >= 2 -> {}
            shops.size == 1 && COMPARE_STRONG.containsMatchIn(t) -> shops = (shops + SHOPS.first { it.key != shops[0].key && it.key in setOf("amazon", "flipkart") })
            shops.isEmpty() && COMPARE_STRONG.containsMatchIn(t) -> shops = SHOPS.filter { it.key == "amazon" || it.key == "flipkart" }
            else -> return null
        }
        val product = product(t)
        if (product.length < 2) return null
        val mode = if (WEB.containsMatchIn(t) && !APP_SAID.containsMatchIn(t)) Mode.WEB else Mode.APP
        return Ask(product, english(product), shops.distinctBy { it.key }.take(5), mode)
    }

    private val STOP = setOf(
        "डीके", "dk", "डी", "के", "का", "की", "को", "मुझे", "मेरे", "मेरा", "हमें", "ज़रा", "जरा", "प्लीज़", "प्लीज", "please", "ये", "यह", "वो", "वह", "एक",
        "बताओ", "बता", "बताना", "बताइए", "दो", "देना", "सर्च", "search", "करके", "करो", "कर", "करना", "करें", "पे", "पर", "में", "मे", "से", "भी", "और", "and",
        "दोनों", "दोनो", "both", "किस", "कितना", "कितने", "कितनी", "है", "हैं", "तो", "फिर", "ऐप", "एप", "app", "apps", "ऐप्स", "वेबसाइट", "website", "खोलो", "खोल",
        "खोलकर", "जाके", "जा", "देखो", "देख", "देखकर", "चेक", "check", "on", "in", "at", "of", "the", "for", "price", "prize", "प्राइस", "प्राईस", "दाम", "कीमत",
        "क़ीमत", "रेट", "rate", "कंपेयर", "कम्पेयर", "compare", "तुलना", "अंतर", "फर्क", "फ़र्क", "डिफरेंट", "डिफरेंस", "difference", "सस्ता", "महंगा", "महँगा",
        "बैकएंड", "बैक", "एंड", "backend", "इंटरनेट", "internet", "बिना", "अभी", "आज", "वाला", "वाली", "tell", "me", "what", "is", "उसका", "इसका", "अलग"
    )

    /** बोली बात से चीज़ का नाम ("डीके, मुझे मोटो एच। नियो का प्राइस बताओ ..." -> "मोटो एच नियो") */
    fun product(text: String): String {
        val t = text.replace(Regex("[।|]"), " ").replace(Regex("\\s+"), " ").trim()
        // "X का / की / के प्राइस|दाम|कीमत" - सबसे भरोसे वाला
        Regex("(.+?)\\s+(?:का|की|के|ka|ki|ke)\\s+(?:प्राइस|प्राईस|प्राइज़|दाम|कीमत|क़ीमत|रेट|price|rate|daam|keemat)", RegexOption.IGNORE_CASE).find(t)
            ?.groupValues?.get(1)?.let { clean(it) }?.takeIf { it.length >= 2 }?.let { return it }
        Regex("(?:price|rate|cost)\\s+of\\s+(.+?)(?:\\s+(?:on|in|at|from)\\s|$)", RegexOption.IGNORE_CASE).find(t)
            ?.groupValues?.get(1)?.let { clean(it) }?.takeIf { it.length >= 2 }?.let { return it }
        return clean(t)
    }

    private fun clean(s: String): String {
        var x = " " + s.lowercase() + " "
        for (sh in SHOPS) for (w in sh.words.sortedByDescending { it.length }) x = x.replace(w, " ")
        val words = x.split(Regex("[\\s,.!?;:\"'()]+")).filter { it.isNotBlank() }
        // आगे-पीछे के भराव वाले शब्द हटाओ; बीच के (नाम का हिस्सा) रहने दो
        var a = 0; var b = words.size
        while (a < b && words[a] in STOP) a++
        while (b > a && words[b - 1] in STOP) b--
        return words.subList(a, b).joinToString(" ").trim()
    }

    /** दुकान वाले ऐप अंग्रेज़ी में अच्छा ढूँढते हैं: "मोटो जी नियो" -> "moto g neo" (न पहचाना शब्द वैसा ही) */
    private val EN = mapOf(
        "मोटो" to "moto", "मोटोरोला" to "motorola", "सैमसंग" to "samsung", "सामसंग" to "samsung", "गैलेक्सी" to "galaxy", "रेडमी" to "redmi",
        "शाओमी" to "xiaomi", "श्याओमी" to "xiaomi", "वीवो" to "vivo", "विवो" to "vivo", "ओप्पो" to "oppo", "रियलमी" to "realme", "वनप्लस" to "oneplus",
        "आईफोन" to "iphone", "आईफ़ोन" to "iphone", "आइफोन" to "iphone", "एप्पल" to "apple", "ऐपल" to "apple", "पोको" to "poco", "नथिंग" to "nothing",
        "गूगल" to "google", "पिक्सल" to "pixel", "पिक्सेल" to "pixel", "नोकिया" to "nokia", "लावा" to "lava", "इनफिनिक्स" to "infinix", "टेक्नो" to "tecno",
        "आईकू" to "iqoo", "बोट" to "boat", "नॉइज़" to "noise", "नॉइस" to "noise", "सोनी" to "sony", "एलजी" to "lg", "लेनोवो" to "lenovo", "डेल" to "dell",
        "एचपी" to "hp", "आसुस" to "asus", "एसर" to "acer", "जेबीएल" to "jbl",
        "फोन" to "phone", "फ़ोन" to "phone", "मोबाइल" to "mobile", "नियो" to "neo", "प्रो" to "pro", "मैक्स" to "max", "प्लस" to "plus", "अल्ट्रा" to "ultra",
        "लाइट" to "lite", "मिनी" to "mini", "एज" to "edge", "नोट" to "note", "फोल्ड" to "fold", "फ्लिप" to "flip", "जीबी" to "gb", "रैम" to "ram",
        "टीवी" to "tv", "लैपटॉप" to "laptop", "फ्रिज" to "fridge", "वॉच" to "watch", "घड़ी" to "watch", "ईयरबड्स" to "earbuds", "ईयरबड" to "earbuds",
        "हेडफोन" to "headphones", "चार्जर" to "charger", "स्पीकर" to "speaker", "कूलर" to "cooler", "पंखा" to "fan", "मिक्सर" to "mixer",
        "ए" to "a", "बी" to "b", "सी" to "c", "डी" to "d", "ई" to "e", "एफ" to "f", "जी" to "g", "एच" to "h", "आई" to "i", "जे" to "j", "के" to "k", "एल" to "l",
        "एम" to "m", "एन" to "n", "ओ" to "o", "पी" to "p", "क्यू" to "q", "आर" to "r", "एस" to "s", "टी" to "t", "यू" to "u", "वी" to "v",
        "डब्ल्यू" to "w", "एक्स" to "x", "वाई" to "y", "जेड" to "z", "ज़ेड" to "z"
    )

    fun english(product: String): String = product.split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString(" ") { w ->
        EN[w] ?: w.map { c -> if (c in '०'..'९') '0' + (c - '०') else c }.joinToString("")
    }.trim()

    // ---------------- कतार के काम ----------------

    /** हर दुकान एक काम (बोले गए क्रम में) - message = खोजने का शब्द */
    fun items(a: Ask): List<TaskQueue.Item> = a.shops.map { s ->
        if (a.mode == Mode.APP) TaskQueue.Item("${s.label} ऐप में \"${a.product}\" का दाम देखो", APP_DOMAIN + s.key, message = a.query)
        else TaskQueue.Item("${s.label} की वेबसाइट से \"${a.product}\" का दाम देखो", WEB_DOMAIN + s.key, message = a.query)
    }

    /** कतार में आई बात: दाम की तुलना = हर दुकान अलग काम; नहीं तो वही काम */
    fun expand(item: TaskQueue.Item): List<TaskQueue.Item> {
        if (item.kind != TaskQueue.Kind.NORMAL || isShopItem(item)) return listOf(item)
        val a = parse(item.text) ?: return listOf(item)
        return items(a)
    }

    fun isShopItem(item: TaskQueue.Item) = item.domain.startsWith(APP_DOMAIN) || item.domain.startsWith(WEB_DOMAIN)

    fun shopOf(item: TaskQueue.Item): Shop? {
        val k = when {
            item.domain.startsWith(APP_DOMAIN) -> item.domain.removePrefix(APP_DOMAIN)
            item.domain.startsWith(WEB_DOMAIN) -> item.domain.removePrefix(WEB_DOMAIN)
            else -> return null
        }
        return SHOPS.firstOrNull { it.key == k }
    }

    fun isWeb(item: TaskQueue.Item) = item.domain.startsWith(WEB_DOMAIN)

    // ---------------- स्क्रीन / खोज से दाम ----------------

    data class Offer(val title: String, val price: Int)

    private val GENERIC = setOf("phone", "mobile", "smartphone", "5g", "4g", "gb", "ram", "new", "the", "with", "and", "for")

    /** स्क्रीन पर पढ़े नतीजों में से वह जो खोजी गई चीज़ से सबसे ज़्यादा मिलता है (ऊपर वाला पहले). कोई मेल नहीं = null */
    fun pick(offers: List<Offer>, query: String): Offer? {
        val toks = query.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() && it !in GENERIC }
        if (toks.isEmpty()) return offers.firstOrNull()
        var best: Offer? = null; var bestScore = 0
        for (o in offers) {
            val tl = " " + o.title.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ") + " "
            val sc = toks.count { tk -> if (tk.length <= 2) tl.contains(" $tk ") else tl.contains(tk) }
            if (sc > bestScore) { best = o; bestScore = sc }
        }
        // आधे से कम शब्द मिले = शायद दूसरी चीज़ (विज्ञापन) - भरोसा नहीं
        return best?.takeIf { bestScore * 2 >= toks.size }
    }

    private val RUPEE = Regex("(?:₹|\\brs\\.?\\s?|\\binr\\s?|रु\\.?\\s?)\\s?(\\d[\\d,]{1,9})(?:\\.\\d{1,2})?|(\\d[\\d,]{2,9})\\s?(?:रुपये|रुपए|rupees)", RegexOption.IGNORE_CASE)

    /** किसी भी लिखावट में पहला ₹ दाम ("₹12,999", "Rs. 12999", "12,999 रुपये") */
    fun priceIn(text: String): Int? = RUPEE.findAll(text).mapNotNull { m ->
        m.groupValues[1].ifBlank { m.groupValues[2] }.replace(",", "").toIntOrNull()?.takeIf { it in 10..10_000_000 }
    }.firstOrNull()

    /** खोज के जवाब में उस दुकान वाली पंक्ति / वाक्य का दाम; न मिले तो पूरे जवाब का पहला दाम */
    fun priceFor(text: String, shop: Shop): Int? {
        val parts = text.split(Regex("(?<=[.!?।])\\s+|\\n+")).filter { it.isNotBlank() }
        parts.firstOrNull { p -> val l = p.lowercase(); shop.words.any { l.contains(it) } && priceIn(p) != null }?.let { return priceIn(it) }
        // दूसरी दुकान का नाम वाली पंक्ति का दाम नहीं लेना
        val others = SHOPS.filter { it.key != shop.key }
        return parts.firstOrNull { p -> val l = p.lowercase(); priceIn(p) != null && others.none { o -> o.words.any { l.contains(it) } } }?.let { priceIn(it) }
    }

    fun rupee(p: Int): String = "₹" + indian(p)

    /** भारतीय ढंग: 1,23,456 */
    fun indian(p: Int): String {
        val s = p.toString()
        if (s.length <= 3) return s
        val last3 = s.takeLast(3)
        val rest = s.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
        return "$rest,$last3"
    }

    /** एक दुकान का नतीजा (कतार के सार में यही, हिंदी में - [TaskQueue.detailOf] इसे रखता है) */
    fun doneLine(title: String, price: Int, web: Boolean): String =
        "DONE: ${title.trim().take(70)} का दाम ${rupee(price)} है" + (if (web) " (इंटरनेट खोज से)" else " (ऐप में पढ़ा)") + "।"

    fun missLine(web: Boolean): String =
        "FAILED: दाम नहीं पढ़ पाई" + (if (web) ", इंटरनेट खोज में नहीं मिला" else "") + " Tell the user honestly."

    /**
     * आख़िरी तुलना: "Amazon पर ₹12,999, Flipkart पर ₹12,499 - Flipkart पर ₹500 सस्ता है।"
     * दो से कम दाम मिले = तुलना नहीं (सिर्फ़ जो मिला वह सार में पहले से है). बराबर = "दोनों पर बराबर".
     */
    fun compareLine(results: List<TaskQueue.Result>): String? {
        val got = results.filter { isShopItem(it.item) }.mapNotNull { r ->
            val s = shopOf(r.item) ?: return@mapNotNull null
            s to (if (r.ok) priceIn(r.detail) else null)
        }
        if (got.size < 2) return null
        val priced = got.filter { it.second != null }.map { it.first to it.second!! }
        val missing = got.filter { it.second == null }.map { it.first.label }
        val sb = StringBuilder("दाम की तुलना: ")
        if (priced.size < 2) {
            sb.append(priced.joinToString(", ") { "${it.first.label} पर ${rupee(it.second)}" })
            if (missing.isNotEmpty()) {
                if (priced.isNotEmpty()) sb.append("; ")
                sb.append(missing.joinToString(", ") + " पर दाम नहीं मिल पाया")
            }
            sb.append(", इसलिए पूरी तुलना नहीं हो पाई।")
            return sb.toString()
        }
        sb.append(priced.joinToString(", ") { "${it.first.label} पर ${rupee(it.second)}" })
        val low = priced.minByOrNull { it.second }!!
        val high = priced.maxByOrNull { it.second }!!
        if (low.second == high.second) sb.append(" - सब पर दाम बराबर है")
        else sb.append(" - ${low.first.label} पर सबसे सस्ता है, ${high.first.label} से ${rupee(high.second - low.second)} कम")
        if (missing.isNotEmpty()) sb.append("; ${missing.joinToString(", ")} पर दाम नहीं मिल पाया")
        sb.append("।")
        return sb.toString()
    }

    /** इंटरनेट खोज वाला सवाल (एक दुकान) */
    fun webQuery(shop: Shop, query: String): String = "$query price on ${shop.label} India (${shop.site}) today in rupees"

    /** एजेंट (ऐप में दाम सीधे न पढ़ पाए तो) के लिए */
    fun agentNote(shop: Shop, query: String): String =
        "PRICE CHECK TASK (one shop of a price comparison): ${shop.label} app should show search results for \"$query\". " +
            "If they are not on screen, search \"$query\" in ${shop.label}. Read the name and the selling price (₹) of the FIRST result that really is \"$query\" " +
            "(skip Sponsored / ads and other products). Do not open more than one product, never add to cart, never buy. " +
            "Final reply in Hindi exactly like: \"${shop.label} पर <product name> का दाम ₹<price> है\". If no price is visible, say \"${shop.label} पर दाम नहीं दिखा\" - never guess a price."
}
