package com.dk.assistant.agent.shop

import com.dk.assistant.agent.core.ShopQuery
import org.json.JSONObject

/**
 * 19 दिसंबर 2026 (मालिक: शॉपिंग / ग्रोसरी / फूड एजेंट):
 * 1. बोली बात से श्रेणी (शॉपिंग / ग्रोसरी / फूड डिलीवरी) 2. फ़ोन के ऐप में से चुनना (एक से ज़्यादा = पूछो)
 * 3. ऐप में सामान खोजना + फ़िल्टर (साइज़ / ब्रांड / वेज-नॉनवेज / दाम) 4. Vision से सबसे ऊपर वाला नतीजा (नाम, दाम, तस्वीर)
 * 5. "हाँ" के बाद ही Add to Cart + हिंदी में पुष्टि. भुगतान / चेकआउट कभी नहीं.
 * pure Kotlin - JVM test ([com.dk.assistant.shop.ShopCoreTest]).
 */
object ShopCore {
    enum class Category(val hindi: String) { SHOPPING("शॉपिंग"), GROCERY("ग्रोसरी"), FOOD("फूड डिलीवरी") }

    /** [id] = AppLauncher.shopSearch का नाम (deep link वहीं से) */
    data class App(val id: String, val name: String, val category: Category, val pkgs: List<String>, val words: List<String>)

    val APPS: List<App> = listOf(
        App("blinkit", "Blinkit", Category.GROCERY, listOf("com.grofers.customerapp"), listOf("blinkit", "ब्लिंकिट", "ब्लिंकइट", "ब्लिंकेट", "blinket")),
        App("zepto", "Zepto", Category.GROCERY, listOf("com.zeptoconsumerapp"), listOf("zepto", "ज़ेप्टो", "जेप्टो")),
        App("instamart", "Swiggy Instamart", Category.GROCERY, listOf("in.swiggy.android"), listOf("instamart", "इंस्टामार्ट")),
        App("bigbasket", "BigBasket", Category.GROCERY, listOf("com.bigbasket.mobileapp"), listOf("bigbasket", "big basket", "बिग बास्केट", "बिगबास्केट")),
        App("jiomart", "JioMart", Category.GROCERY, listOf("com.jpl.jiomart"), listOf("jiomart", "jio mart", "जियो मार्ट", "जियोमार्ट")),
        App("swiggy", "Swiggy", Category.FOOD, listOf("in.swiggy.android"), listOf("swiggy", "स्विगी")),
        App("zomato", "Zomato", Category.FOOD, listOf("com.application.zomato"), listOf("zomato", "ज़ोमैटो", "जोमैटो", "ज़ोमाटो")),
        App("amazon", "Amazon", Category.SHOPPING, listOf("in.amazon.mShop.android.shopping", "com.amazon.mShop.android.shopping"), listOf("amazon", "अमेज़न", "अमेज़ॉन", "अमेजन", "अमेजॉन")),
        App("flipkart", "Flipkart", Category.SHOPPING, listOf("com.flipkart.android"), listOf("flipkart", "फ्लिपकार्ट", "फ़्लिपकार्ट")),
        App("myntra", "Myntra", Category.SHOPPING, listOf("com.myntra.android"), listOf("myntra", "मिंत्रा", "मिन्त्रा")),
        App("meesho", "Meesho", Category.SHOPPING, listOf("com.meesho.supply"), listOf("meesho", "मीशो")),
        App("ajio", "Ajio", Category.SHOPPING, listOf("com.ril.ajio"), listOf("ajio", "अजियो", "एजियो")),
    )

    private val FOOD = Regex(
        "(?i)खाना|भोजन|पिज़्ज़ा|पिज्जा|pizza|पिज्ज़ा|पिज़्जा|बर्गर|burger|बिरयानी|biryani|थाली|thali|डोसा|dosa|मोमो|momo|नूडल|noodle|चाउमीन|chowmein|" +
            "पनीर टिक्का|बटर चिकन|butter chicken|चिकन|chicken|मटन|kebab|कबाब|शवरमा|shawarma|रोल(?=\\s|$)|sandwich|सैंडविच|फ्राइज़|fries|" +
            "आइसक्रीम|ice ?cream|केक|cake|छोले भटूरे|पाव भाजी|pav bhaji|food|फूड|रेस्टोरेंट|restaurant|dinner|lunch|डिनर|लंच|नाश्ता"
    )
    private val GROCERY = Regex("(?i)ग्रोसरी|ग्रॉसरी|grocery|राशन|किराना|kirana|सब्ज़ी|सब्जी|sabzi|फल(?=\\s|$)|fruits?|vegetables?")
    private val SHOPPING = Regex(
        "(?i)कपड़े|कपड़ा|शर्ट|shirt|टी-?शर्ट|t-?shirt|जींस|jeans|पैंट|pant|कुर्ता|kurta|साड़ी|saree|जूते|जूता|shoes?|sneakers?|चप्पल|slippers?|sandals?|" +
            "मोबाइल|mobile|phone\\b|फ़ोन(?=\\s|$)|smartphone|लैपटॉप|laptop|हेडफ़ोन|हेडफोन|headphones?|earbuds?|earphones?|घड़ी|watch|बैग|bag|" +
            "चार्जर|charger|टीवी|\\btv\\b|फ्रिज|fridge|शॉपिंग|shopping|jacket|जैकेट|हुडी|hoodie|dress|ड्रेस|perfume|परफ्यूम"
    )
    private val BUY = Regex(
        "(?i)मँगा|मंगा|मंगवा|मँगवा|खरीद|ख़रीद|ऑर्डर|आर्डर|कार्ट|चाहिए|डिलीवर|order|buy|cart|deliver|purchase|kharid|mangwa|chahiye"
    )
    /** यह शॉपिंग नहीं: सवाल / जानकारी ("ऑर्डर कहाँ पहुँचा", "पिज़्ज़ा कैसे बनाते हैं") */
    private val NOT_SHOP = Regex("(?i)कहाँ पहुँच|कहां पहुंच|ट्रैक|track|status|रद्द|cancel|refund|रिफंड|कैसे बना|recipe|रेसिपी|कैसे बनाते|कितने बजे|क्या है")

    /** बोली बात में ऐप का नाम? pure */
    fun namedApp(text: String): App? {
        val low = text.lowercase()
        // "swiggy instamart" = Instamart (Swiggy से पहले जाँचो)
        return APPS.firstOrNull { a -> a.id == "instamart" && a.words.any { low.contains(it) } }
            ?: APPS.firstOrNull { a -> a.words.any { low.contains(it) } }
    }

    /** श्रेणी: ऐप का नाम > खाने की चीज़ > राशन की चीज़ > बाकी सामान. pure */
    fun category(text: String): Category? {
        namedApp(text)?.let { return it.category }
        if (FOOD.containsMatchIn(text)) return Category.FOOD
        if (GROCERY.containsMatchIn(text)) return Category.GROCERY
        if (SHOPPING.containsMatchIn(text)) return Category.SHOPPING
        // ShopQuery की सूची वाली राशन की चीज़ (दूध, चीनी, आटा ...)
        return if (ShopQuery.items(text).isNotEmpty()) Category.GROCERY else null
    }

    /** यह बात "मँगाओ / ऑर्डर करो / कार्ट में डालो" वाला एक सामान है? (कई चीज़ों की सूची = पुराना एजेंट) pure */
    fun wants(text: String): Boolean {
        if (text.isBlank() || NOT_SHOP.containsMatchIn(text) || !BUY.containsMatchIn(text)) return false
        if (category(text) == null) return false
        if (ShopQuery.items(text).size >= 2 && LIST_JOIN.containsMatchIn(" $text ")) return false
        return ShopQuery.shoppingList(text).size < 2
    }

    private val LIST_JOIN = Regex("(?i),| और | aur | and | तथा ")

    /** उस श्रेणी के ऐप जो फ़ोन में हैं ([installed] = package खुल सकता है?) pure */
    fun installedApps(cat: Category, installed: (String) -> Boolean): List<App> =
        APPS.filter { it.category == cat && it.pkgs.any(installed) }

    data class Choice(val app: App?, val ask: Boolean, val missing: App?)

    /**
     * ऐप चुनना: नाम लिया और फ़ोन में है = वही; एक ही ऐप = वही; कई = पूछो ([Choice.ask]);
     * नाम लिया पर फ़ोन में नहीं = [Choice.missing] (बताकर बाकी में से). pure
     */
    fun choose(text: String, cat: Category, phone: List<App>): Choice {
        val named = namedApp(text)
        if (named != null && phone.any { it.id == named.id }) return Choice(named, false, null)
        val missing = named?.takeIf { n -> phone.none { it.id == n.id } }
        return when (phone.size) {
            0 -> Choice(null, false, missing)
            1 -> Choice(phone[0], false, missing)
            else -> Choice(null, true, missing)
        }
    }

    private val ORD = listOf(
        listOf("पहला", "पहले", "पहली", "first", "1", "एक", "pehla", "pahla"),
        listOf("दूसरा", "दूसरे", "दूसरी", "second", "2", "दो", "doosra", "dusra"),
        listOf("तीसरा", "तीसरे", "तीसरी", "third", "3", "तीन", "teesra"),
    )

    /** "Zepto में" / "दूसरा वाला" -> वह ऐप; समझ न आए = null. pure */
    fun pickAnswer(answer: String, options: List<App>): App? {
        if (answer.isBlank()) return null
        val low = answer.lowercase()
        options.firstOrNull { a -> a.words.any { low.contains(it) } }?.let { return it }
        val w = low.split(Regex("[^\\p{L}\\p{M}0-9]+")).filter { it.isNotEmpty() }
        ORD.forEachIndexed { i, ws -> if (i < options.size && w.any { it in ws }) return options[i] }
        return null
    }

    fun askLine(cat: Category, options: List<App>): String =
        "आपके फ़ोन में ${cat.hindi} के लिए " + options.joinToString(", ") { it.name } + " हैं। किसमें ऑर्डर करूँ?"

    // ------------------------------------------------------------------ खोज + फ़िल्टर

    data class Filters(val size: String? = null, val brand: String? = null, val veg: Boolean? = null, val maxPrice: Int? = null) {
        val empty: Boolean get() = size == null && brand == null && veg == null && maxPrice == null

        /** एजेंट के लिए अंग्रेज़ी निर्देश */
        fun forAgent(): String = listOfNotNull(
            size?.let { "size $it" }, brand?.let { "brand $it" },
            veg?.let { if (it) "Veg only / pure veg" else "Non-veg" }, maxPrice?.let { "price under ₹$it" }
        ).joinToString(", ")

        fun hindi(): String = listOfNotNull(
            size?.let { "साइज़ $it" }, brand?.let { "ब्रांड $it" },
            veg?.let { if (it) "सिर्फ़ वेज" else "नॉन-वेज" }, maxPrice?.let { "₹$it से कम" }
        ).joinToString(", ")
    }

    private val SIZE = Regex("(?i)(?:size|साइज़|साइज|साईज)\\s*(?:का|की|के|है|-|:)?\\s*(\\d{1,2}(?:\\.\\d)?|xxl|xl|xs|s|m|l)\\b")
    private val SIZE_NUM = Regex("(?i)(?<!\\d)(\\d{1,2})\\s*(?:नंबर|number|no\\.)")
    private val BRAND = Regex("(?i)(?:brand|ब्रांड)\\s*(?:का|की|के|है|:)?\\s*([\\p{L}0-9]{2,20})")
    private val BRAND_AFTER = Regex("(?i)([\\p{L}0-9]{2,20})\\s+(?:brand|ब्रांड)")
    private val KNOWN_BRANDS = listOf(
        "nike", "adidas", "puma", "reebok", "bata", "campus", "skechers", "levis", "levi's", "allen solly", "peter england",
        "samsung", "apple", "iphone", "oneplus", "redmi", "xiaomi", "realme", "vivo", "oppo", "boat", "sony", "jbl", "noise", "hp", "dell", "lenovo",
        "amul", "aashirvaad", "tata", "fortune", "mother dairy", "nestle", "maggi", "britannia", "parle", "haldiram", "dabur", "patanjali", "saffola",
        "dominos", "domino's", "pizza hut", "kfc", "mcdonald's", "mcdonalds", "burger king", "subway", "haldiram's", "behrouz",
        "नाइकी", "एडिडास", "प्यूमा", "सैमसंग", "एप्पल", "अमूल", "आशीर्वाद", "टाटा", "पतंजलि", "डोमिनोज़", "डोमिनोज"
    )
    private val NONVEG = Regex("(?i)non[- ]?veg|नॉन[- ]?वेज|नान[- ]?वेज|मांसाहारी")
    private val VEG = Regex("(?i)(?<![\\p{L}\\p{M}])(?:pure veg|veg|वेज)(?![\\p{L}\\p{M}])|शाकाहारी|बिना प्याज")
    private val PRICE = Regex(
        "(?i)(?:under|below|less than|within|upto|up to|अंदर|नीचे)\\s*(?:₹|rs\\.?|inr)?\\s*(\\d{2,6})|" +
            "(?:₹|rs\\.?\\s*)?(\\d{2,6})\\s*(?:रुपये|रुपए|रुपय|rs|₹)?\\s*(?:से कम|से नीचे|के अंदर|तक|के नीचे|के भीतर|से ज़्यादा नहीं|से ज्यादा नहीं)"
    )

    /** "9 नंबर के Nike के जूते 3000 से कम" -> size 9, brand Nike, ₹3000. pure */
    fun filters(text: String): Filters {
        val low = text.lowercase()
        val size = SIZE.find(text)?.groupValues?.get(1)?.uppercase() ?: SIZE_NUM.find(text)?.groupValues?.get(1)
        val known = KNOWN_BRANDS.filter { low.contains(it) }.maxByOrNull { it.length }
        val brand = known ?: (BRAND.find(text) ?: BRAND_AFTER.find(text))?.groupValues?.get(1)
            ?.takeIf { b -> b.lowercase() !in setOf("का", "की", "के", "कोई", "any", "acha", "अच्छा", "अच्छी", "बढ़िया", "best") }
        val veg = when {
            NONVEG.containsMatchIn(text) -> false
            VEG.containsMatchIn(text) -> true
            else -> null
        }
        val price = PRICE.find(text)?.let { m -> (m.groupValues[1].ifBlank { m.groupValues[2] }).toIntOrNull() }
        return Filters(size, brand?.let { b -> b.split(' ').joinToString(" ") { w -> w.replaceFirstChar { c -> c.uppercaseChar() } } }, veg, price)
    }

    /** Search box में न जाने वाले शब्द (टोकन से - हिंदी पर regex का \\b काम नहीं करता) */
    private val DROP = setOf(
        "please", "plz", "order", "buy", "cart", "add", "to", "deliver", "delivery", "from", "on", "in", "app", "me", "i", "want", "need", "search",
        "karo", "kar", "do", "mangwao", "mangao", "chahiye", "under", "below", "less", "than", "within", "upto", "up", "size", "brand", "rs", "inr",
        "pure", "veg", "non", "nonveg", "only", "a", "an", "the", "for", "my", "some", "number", "no",
        "मुझे", "मेरे", "मेरा", "मेरी", "लिए", "मँगाओ", "मंगाओ", "मंगवाओ", "मँगवाओ", "मंगवा", "मँगवा", "मंगा", "मँगा", "मंगवाना", "मँगवाना", "मंगवा", "दो", "दे", "देना", "दीजिए",
        "खरीदो", "ख़रीदो", "खरीदना", "खरीद", "ख़रीद", "ऑर्डर", "आर्डर", "करो", "करना", "कर", "करें", "करके", "चाहिए", "कार्ट", "में", "से", "पर", "को", "का", "की", "के",
        "अच्छा", "अच्छी", "अच्छे", "बढ़िया", "कोई", "ऐप", "एप", "डालो", "डाल", "जोड़ो", "डिलीवर", "घर", "रुपये", "रुपए", "कम", "अंदर", "नीचे", "तक", "भीतर",
        "साइज़", "साइज", "नंबर", "ब्रांड", "शाकाहारी", "मांसाहारी", "नॉन", "नान", "वेज", "सिर्फ़", "सिर्फ", "वाला", "वाली", "वाले", "ज़रा", "जरा", "प्लीज़", "प्लीज", "एक", "थोड़ा", "जी", "भाई"
    )

    /**
     * Search box में क्या लिखें: राशन = ShopQuery की अंग्रेज़ी ("sugar 1 kg"); बाकी = ऐप / मँगाने / फ़िल्टर वाले शब्द हटाकर
     * बची चीज़ + ब्रांड ("Nike shoes"). खाली = ShopQuery.forSearch. pure
     */
    fun query(text: String, f: Filters = filters(text), cat: Category? = category(text)): String {
        if (cat == Category.GROCERY && f.brand == null) ShopQuery.english(text)?.let { return it }
        var t = text
        APPS.flatMap { it.words }.sortedByDescending { it.length }.forEach { t = t.replace(it, " ", ignoreCase = true) }
        f.size?.let { s -> t = t.replace(Regex("(?i)(?<![\\p{L}0-9])" + Regex.escape(s) + "(?![\\p{L}0-9])"), " ") }
        f.maxPrice?.let { p -> t = t.replace(p.toString(), " ") }
        f.brand?.let { b -> t = t.replace(b, " ", ignoreCase = true) }
        t = t.replace(Regex("[,।!?.:\"'₹]"), " ").split(Regex("\\s+")).filter { w -> w.isNotBlank() && w.lowercase() !in DROP }.joinToString(" ")
        val item = ShopQuery.forSearch(t).trim().ifBlank { t }
        return listOfNotNull(f.brand, item.ifBlank { null }).joinToString(" ").ifBlank { ShopQuery.forSearch(text) }.take(60)
    }

    /** ये बटन एजेंट खुद नहीं दबाता (खोज के दौरान) - "हाँ" के बाद ही */
    val CART_BUTTON = Regex("(?i)^\\s*\\+?\\s*add\\b|add to (?:cart|bag|basket)|add item|कार्ट में|बैग में|^\\s*जोड़ें\\s*$|buy now|अभी खरीदें|go to cart|view cart|checkout|place order")

    /** खोज का काम (हाइब्रिड एजेंट के लिए): सिर्फ़ खोजो + फ़िल्टर, नतीजे दिखते ही DONE; कार्ट / भुगतान नहीं */
    fun searchGoal(app: App, q: String, f: Filters): String =
        "In the ${app.name} app: open the search box, type exactly \"$q\" and search." +
            (if (f.empty) "" else " Then apply these filters/sort using the app's Filter or Sort options (or choose the matching option chips): ${f.forAgent()}.") +
            " STOP and reply DONE as soon as the search results list is visible. Do NOT open a product, do NOT tap Add / Add to cart / Buy, never checkout or pay." +
            " If a location / login popup appears, close it if possible, else TAKEOVER."

    /** "हाँ" के बाद, पहला तरीका नाकाम रहा तो: उसी चीज़ को कार्ट में */
    fun addGoal(app: App, name: String): String =
        "In the ${app.name} app, on the current search results: add the product \"$name\" to the cart (tap its own ADD / Add to cart button; " +
            "if a size / pack sheet opens, tap ADD on the size the user asked - nothing said = the single / 1 piece row). Reply DONE right after it is in the cart. Never checkout, never pay, never place order."

    data class Result(val found: Boolean, val name: String, val price: String, val image: String, val addX: Int, val addY: Int, val rating: String = "") {
        val hasAdd: Boolean get() = addX in 0..1000 && addY in 0..1000
    }

    /** Vision: सबसे ऊपर का (विज्ञापन नहीं) नतीजा + उसका Add बटन 0..1000 में */
    fun resultPrompt(q: String, f: Filters, screenText: String, withImage: Boolean): String =
        "You are reading a shopping / grocery / food app's SEARCH RESULTS for \"$q\"" + (if (f.empty) "" else " (wanted: ${f.forAgent()})") + ".\n" +
            (if (withImage) "Look at the screenshot. Coordinates are 0..1000 of the image (x from left, y from top).\n" else "Only the screen text below is available (no image).\n") +
            "Pick the TOP real result that matches (skip 'Sponsored'/'Ad' cards when a non-sponsored match is visible; skip banners).\n" +
            "Reply ONLY JSON: {\"found\":true|false,\"name\":\"product / dish name as shown (with weight/size)\",\"price\":\"price as shown e.g. ₹45\"," +
            "\"rating\":\"rating if shown else empty\",\"image\":\"very short Hindi description of the product photo (colour, pack, look); empty if no image\"," +
            "\"add_x\":0..1000,\"add_y\":0..1000}  (add_x/add_y = centre of THAT product's own ADD / Add to cart button; -1 if not visible).\n" +
            "found=false if no matching product is visible.\nScreen text: " + screenText.take(2500)

    /** Vision / AI का जवाब -> [Result]; गलत = null. pure */
    fun parseResult(raw: String?): Result? {
        if (raw.isNullOrBlank()) return null
        val s = raw.indexOf('{'); val e = raw.lastIndexOf('}')
        if (s < 0 || e <= s) return null
        return try {
            val o = JSONObject(raw.substring(s, e + 1))
            val name = o.optString("name").trim()
            val found = o.optBoolean("found", name.isNotBlank()) && name.isNotBlank()
            Result(found, name.take(120), o.optString("price").trim().take(30), o.optString("image").trim().take(160),
                o.optInt("add_x", -1), o.optInt("add_y", -1), o.optString("rating").trim().take(20))
        } catch (_: Exception) { null }
    }

    /** 0..1000 -> असली pixels (x * width / 1000) pure */
    fun scalePoint(x: Int, y: Int, w: Int, h: Int): Pair<Int, Int>? {
        if (w <= 0 || h <= 0 || x !in 0..1000 || y !in 0..1000) return null
        return ((x.toLong() * w / 1000).toInt().coerceIn(1, w - 1)) to ((y.toLong() * h / 1000).toInt().coerceIn(1, h - 1))
    }

    /** स्क्रीन पर Add वाला बटन (tree में) - Vision वाले बिंदु के सबसे पास. pure */
    private val ADD_LABEL = Regex("(?i)^\\s*\\+?\\s*add\\s*\\+?\\s*$|add to (?:cart|bag|basket)|^\\s*जोड़ें\\s*$|कार्ट में (?:डालें|जोड़ें)")

    fun isAddLabel(label: String): Boolean = label.isNotBlank() && ADD_LABEL.containsMatchIn(label.trim().take(40))

    // ------------------------------------------------------------------ हिंदी आवाज़
    fun offerLine(r: Result): String =
        "सबसे ऊपर का नतीजा: ${r.name}" + (if (r.price.isNotBlank()) ", दाम ${r.price}" else "") +
            (if (r.rating.isNotBlank()) ", रेटिंग ${r.rating}" else "") + "।" +
            (if (r.image.isNotBlank()) " तस्वीर में: ${r.image}।" else "") + " " + SAY_CONFIRM

    fun searchingLine(app: App, q: String, f: Filters): String =
        "ठीक है, ${app.name} में \"$q\" खोज रहा हूँ" + (if (f.empty) "" else ", फ़िल्टर: ${f.hindi()}") + "।"

    fun addedLine(name: String): String = "हो गया, $name कार्ट में जोड़ दिया है। ऑर्डर और भुगतान आप खुद देखकर करें।"

    fun preferredLine(app: App): String = "पिछली बार की तरह ${app.name} में खोज रहा हूँ।"

    fun missingLine(app: App): String = "${app.name} आपके फ़ोन में नहीं है।"

    fun noAppLine(cat: Category): String = "आपके फ़ोन में ${cat.hindi} का कोई ऐप नहीं मिला। पहले Play Store से ऐप इंस्टॉल कर लीजिए।"

    const val SAY_CONFIRM = "क्या यह सही है, कार्ट में जोड़ूँ?"
    const val SAY_READING = "नतीजे देख रहा हूँ।"
    const val SAY_NO_CHOICE = "कौन-सा ऐप, यह समझ नहीं आया, इसलिए रुक गया। ऐप का नाम लेकर फिर से बोलिए।"
    const val SAY_NOT_FOUND = "नतीजों में यह चीज़ साफ़ नहीं मिली। स्क्रीन पर नतीजे खुले हैं, आप खुद देख लीजिए।"
    const val SAY_NO = "ठीक है, कार्ट में नहीं जोड़ा। नतीजे स्क्रीन पर खुले हैं।"
    const val SAY_NO_ANSWER = "जवाब नहीं मिला, इसलिए कार्ट में नहीं जोड़ा।"
    const val SAY_ADDING = "ठीक है, कार्ट में जोड़ रहा हूँ।"
    const val SAY_NOT_SURE = "कार्ट में जुड़ने की पुष्टि नहीं हो पाई, कृपया स्क्रीन पर कार्ट एक बार देख लीजिए।"
    const val SAY_OPEN_FAIL = "ऐप नहीं खुल पाया।"
    const val SAY_VOICE = "यह काम आवाज़ से हाँ या ना पूछकर होता है। माइक से बोलकर कहिए।"
}
