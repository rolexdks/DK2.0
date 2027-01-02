package com.dk.assistant.agent.core

/**
 * 4 दिसंबर 2026 (मालिक: "स्क्रीन पर ₹50 था, DK ने ₹5 बताया" / "कार्ट में कुछ नहीं जुड़ा"):
 * जड़ - दाम पूरी स्क्रीन के सपाट पाठ से AI खुद जोड़ता था (कार्ड का पता नहीं, ₹ और अंक अलग नोड में हों तो गड़बड़,
 * कटा हुआ पुराना दाम भी वही). अब: UI tree से एक-एक कार्ड (एक ही parent) - नाम, मात्रा, असली दाम, कटा दाम, उसी कार्ड का ADD.
 * कोई ऐप / चीज़ / दाम का नाम यहाँ नहीं - सिर्फ़ आम UI शब्द (ADD, ₹, g/kg/ml...). pure (JVM test).
 */
object ShopCards {
    /** UI tree का एक नोड ([parent] = सूची में parent का index, -1 = जड़) */
    data class Node(
        val id: Int, val parent: Int, val text: String,
        val l: Int, val t: Int, val r: Int, val b: Int,
        val clickable: Boolean = false, val strike: Boolean = false,
    ) {
        val cx get() = (l + r) / 2
        val cy get() = (t + b) / 2
    }

    data class Card(
        val name: String, val qty: String, val price: Int?, val oldPrice: Int?,
        val addId: Int?, val stepper: Boolean, val suspicious: Boolean,
        val l: Int, val t: Int, val r: Int, val b: Int,
    )

    private val ADD_L = setOf("add", "add +", "+ add", "add to cart", "add to bag", "add to basket", "जोड़ें", "जोड़े", "ऐड", "ऐड करें", "कार्ट में जोड़ें")
    private val MINUS = setOf("-", "−", "–", "remove", "decrease", "decrease quantity", "घटाएँ", "घटाएं")
    private val PLUS = setOf("+", "add one more", "increase", "increase quantity", "बढ़ाएँ", "बढ़ाएं")
    private val RUPEE_ONLY = Regex("^(?:₹|rs\\.?|inr)$", RegexOption.IGNORE_CASE)
    private val DIGITS = Regex("^\\d[\\d,]*(?:\\.\\d{1,2})?$")
    private val PRICE = Regex("(?:₹|\\brs\\.?\\s?|\\binr\\s?)\\s?(\\d[\\d,]*)(?:\\.\\d{1,2})?", RegexOption.IGNORE_CASE)
    private val SAVE = Regex("(?i)\\boff\\b|\\bsave\\b|saved|बचत|छूट|discount|cashback")
    private val MRP = Regex("(?i)\\bmrp\\b")
    private val QTY = Regex("(?i)(?:^|\\s)(\\d+(?:\\.\\d+)?\\s?(?:g|gm|gms|grams?|kg|kgs|mg|ml|l|ltr|litres?|liters?|pcs?|pieces?|pack|packs|units?|ग्राम|किलो|लीटर|मिली)\\b(?:\\s?x\\s?\\d+)?|\\d+\\s?x\\s?\\d+(?:\\.\\d+)?\\s?(?:g|ml|l|kg)?\\b)")
    private val NOT_NAME = Regex("(?i)\\bmins?\\b|minutes?|delivery|sponsored|\\bad\\b|\\boff\\b|rating|reviews?|★|bestseller|सबसे ज़्यादा|out of stock|notify")

    private fun norm(s: String) = s.trim().lowercase().trim('.', ':', '!')
    private fun amount(s: String): Int? = s.replace(",", "").substringBefore('.').toIntOrNull()

    fun isAdd(n: Node) = isAddLabel(n.text)

    // 1 जनवरी 2027 (मालिक का लॉग, Instamart: "\"add button\" दबाना", कार्ड का नाम "remove one quantity 500 g"): Instamart / कई ऐप
    // बटन का नाम पूरे शब्दों में रखते हैं ("add button", "remove one quantity", "add one more quantity") - पहले सिर्फ़ "ADD" / "−" / "+"
    // पहचान में थे = कार्ड पर − 1 + नहीं दिखा, ADD टैप भी नहीं गिना, नाम की जगह "remove one quantity" = "पुष्टि नहीं मिली"
    private val ADD_WORDS = Regex("^(?:\\+\\s*)?(?:add|ऐड)(?: to (?:cart|bag|basket))?(?: item| product)?(?: button| btn)?(?:\\s*\\+)?$")
    private val MINUS_R = Regex("^(?:remove|decrease|reduce|minus)(?: one| 1)?(?: more)?(?: quantity| qty| item| unit)?(?: by one| by 1)?(?: button)?$")
    private val PLUS_R = Regex("^(?:add|increase|plus)(?: one| 1)(?: more)?(?: quantity| qty| item| unit)?(?: by one| by 1)?(?: button)?$|^increase(?: quantity| qty)?(?: by one| by 1)?(?: button)?$")
    /** ADD बटन का नाम? ("ADD", "add button", "Add to cart", "+ ADD") pure */
    fun isAddLabel(t: String): Boolean = norm(t).let { it in ADD_L || ADD_WORDS.matches(it) }
    /** "−" वाला बटन ("-", "remove one quantity", "decrease quantity") pure */
    fun isMinus(t: String): Boolean = norm(t).let { it in MINUS || MINUS_R.matches(it) }
    /** "+" वाला बटन ("+", "add one more quantity", "increase quantity by one") pure */
    fun isPlus(t: String): Boolean = norm(t).let { it in PLUS || PLUS_R.matches(it) }
    private fun stepLabel(t: String) = isAddLabel(t) || isMinus(t) || isPlus(t)

    /** नोड का पूरा ancestor रास्ता (खुद से जड़ तक) */
    private fun chain(byId: Map<Int, Node>, id: Int): List<Int> {
        val out = ArrayList<Int>(); var c: Int? = id; var k = 0
        while (c != null && c >= 0 && k < 60) { out += c; c = byId[c]?.parent; k++ }
        return out
    }

    private fun subtree(nodes: List<Node>, root: Int): List<Node> {
        val kids = nodes.groupBy { it.parent }; val byId = nodes.associateBy { it.id }
        val out = ArrayList<Node>(); val st = ArrayDeque<Int>(); st.add(root)
        while (st.isNotEmpty() && out.size < 400) { val i = st.removeLast(); byId[i]?.let { out += it }; kids[i]?.forEach { st.add(it.id) } }
        return out
    }

    private fun priceLike(n: Node) = PRICE.containsMatchIn(n.text) || RUPEE_ONLY.matches(n.text.trim())

    /** कार्ड के नोड से: (असली दाम, कटा दाम, जोड़ना पड़ा?) - ₹ और अंक अलग नोड में हों तो जोड़ो; "₹10 OFF" जैसी बचत गिनती नहीं */
    private fun prices(members: List<Node>): Triple<Int?, Int?, Boolean> {
        val ms = members.filter { it.text.isNotBlank() }.sortedWith(compareBy({ it.t }, { it.l }))
        data class P(val v: Int, val strike: Boolean, val mrp: Boolean)
        val ps = ArrayList<P>(); var joined = false
        fun sameRow(a: Node, b: Node) = kotlin.math.abs(a.cy - b.cy) <= maxOf(12, (a.b - a.t) / 2 + 6)
        fun neighbourSave(i: Int) = listOfNotNull(ms.getOrNull(i - 1), ms.getOrNull(i + 1)).any { o -> sameRow(o, ms[i]) && SAVE.containsMatchIn(o.text) && !PRICE.containsMatchIn(o.text) && !DIGITS.matches(o.text.trim()) }
        var i = 0
        while (i < ms.size) {
            val n = ms[i]; val tx = n.text.trim()
            if (RUPEE_ONLY.matches(tx)) {
                val nx = ms.getOrNull(i + 1)
                if (nx != null && DIGITS.matches(nx.text.trim()) && sameRow(n, nx)) {
                    var digits = nx.text.trim(); var j = i + 2
                    while (j < ms.size && DIGITS.matches(ms[j].text.trim()) && sameRow(nx, ms[j]) && ms[j].l - ms[j - 1].r in -2..8) { digits += ms[j].text.trim(); j++ }
                    amount(digits)?.let { if (!SAVE.containsMatchIn(ms.getOrNull(j)?.takeIf { sameRow(it, n) }?.text.orEmpty())) ps += P(it, n.strike || nx.strike, MRP.containsMatchIn(ms.getOrNull(i - 1)?.text.orEmpty())) }
                    joined = true; i = j; continue
                }
            }
            if (!SAVE.containsMatchIn(tx) && !neighbourSave(i)) PRICE.findAll(tx).forEach { m ->
                var d = m.groupValues[1]
                // "₹5" + अगला नोड "0" (एक ही पंक्ति, सटा हुआ) = ₹50
                val nx = ms.getOrNull(i + 1)
                if (m.range.last == tx.lastIndex && nx != null && DIGITS.matches(nx.text.trim()) && sameRow(n, nx) && nx.l - n.r in -2..8) { d += nx.text.trim(); joined = true; i++ }
                amount(d)?.let { ps += P(it, n.strike, MRP.containsMatchIn(tx)) }
            }
            i++
        }
        if (ps.isEmpty()) return Triple(null, null, joined)
        val real = ps.filter { !it.strike && !it.mrp }
        val sell = (real.ifEmpty { ps }).minOf { it.v }
        val old = ps.filter { it.v != sell }.maxOfOrNull { it.v }?.takeIf { it > sell }
        return Triple(sell, old, joined)
    }

    private fun nameOf(members: List<Node>): String = members.asSequence()
        .map { it.text.trim() }
        .filter { t -> t.length in 3..140 && t.count { it.isLetter() } >= 3 && !PRICE.containsMatchIn(t) && !RUPEE_ONLY.matches(t) && !stepLabel(t) &&
            !NOT_NAME.containsMatchIn(t) && QTY.find(t)?.value?.trim()?.length != t.length }
        .maxByOrNull { it.length }.orEmpty()

    private fun qtyOf(members: List<Node>, name: String): String =
        members.firstNotNullOfOrNull { n -> n.text.trim().takeIf { it != name }?.let { QTY.find(it)?.groups?.get(1)?.value?.trim() } }
            ?: QTY.find(name)?.groups?.get(1)?.value?.trim().orEmpty()

    private fun hasStepper(members: List<Node>) =
        members.any { isMinus(it.text) } && (members.any { isPlus(it.text) } || members.any { MINUS_R.matches(norm(it.text)) && norm(it.text).contains(' ') })

    /**
     * स्क्रीन के कार्ड. कार्ड = ADD (या "− 1 +") बटन से ऊपर का सबसे छोटा parent जिसमें दाम हो;
     * ऐसा parent किसी दूसरे ADD को भी घेरे = बटन के ऊपर वाली उसी कतार के नोड (अगले कार्ड के नहीं).
     * बिना ADD वाली सूची = दाम वाले नोड का सबसे पास का clickable parent.
     */
    fun cards(nodes: List<Node>, max: Int = 12): List<Card> {
        if (nodes.isEmpty()) return emptyList()
        val byId = nodes.associateBy { it.id }
        val anchors = nodes.filter { isAdd(it) || isPlus(it.text) || (MINUS_R.matches(norm(it.text)) && norm(it.text).contains(' ')) }
        val out = ArrayList<Card>(); val usedRoots = HashSet<Int>()
        fun build(members: List<Node>, addId: Int?, box: Node) {
            val (sell, old, joined) = prices(members)
            val name = nameOf(members)
            if (sell == null && name.isBlank()) return
            val stepper = hasStepper(members)
            val sus = sell == null || joined || sell < 10 || name.isBlank()
            out += Card(name.take(90), qtyOf(members, name), sell, old, addId, stepper, sus, box.l, box.t, box.r, box.b)
        }
        for (a in anchors) {
            val up = chain(byId, a.id).drop(1)
            val root = up.firstOrNull { r -> subtree(nodes, r).any { it.id != a.id && priceLike(it) } } ?: continue
            val sub = subtree(nodes, root)
            val others = sub.filter { it.id != a.id && (isAdd(it) || isPlus(it.text)) &&
                (kotlin.math.abs(it.cy - a.cy) > 10 || kotlin.math.abs(it.cx - a.cx) > 40) }
            if (others.isEmpty() && !usedRoots.add(root)) continue
            val members = if (others.isEmpty()) sub else sub.filter { n ->
                // उसी कतार/कॉलम के नोड जो इस बटन के सबसे पास हैं
                val d = kotlin.math.abs(n.cx - a.cx) + kotlin.math.abs(n.cy - a.cy) / 2
                others.none { o -> kotlin.math.abs(n.cx - o.cx) + kotlin.math.abs(n.cy - o.cy) / 2 < d } && n.cy <= a.b + 40 && a.cy - n.cy < 900
            }
            val box = byId[root] ?: a
            build(members, if (isAdd(a)) a.id else null, box)
            if (out.size >= max) break
        }
        if (out.isEmpty()) {
            for (p in nodes.filter { PRICE.containsMatchIn(it.text) }) {
                val root = chain(byId, p.id).drop(1).firstOrNull { byId[it]?.clickable == true } ?: continue
                if (!usedRoots.add(root)) continue
                build(subtree(nodes, root), null, byId[root] ?: p)
                if (out.size >= max) break
            }
        }
        return out.distinctBy { Triple(it.name, it.price, it.t / 40) }.sortedWith(compareBy({ it.t }, { it.l }))
    }

    private fun toks(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.length >= 2 }

    /** खोज-शब्द से मेल का अंक (नाम के शब्द कितने मिले) */
    fun score(c: Card, want: String): Int {
        val w = toks(want); if (w.isEmpty()) return 0
        val g = toks(c.name + " " + c.qty)
        return w.count { x -> g.any { it == x || (x.length >= 4 && it.startsWith(x)) } }
    }

    /** बोला गया ब्रांड / नाम वाला कार्ड, नहीं तो सबसे अच्छा मेल, नहीं तो पहला दाम वाला */
    fun pick(cards: List<Card>, want: String): Card? {
        val ok = cards.filter { it.price != null && (it.addId != null || it.stepper) }.ifEmpty { cards.filter { it.price != null } }
        val best = ok.maxByOrNull { score(it, want) }
        return if (best != null && score(best, want) > 0) best else ok.firstOrNull()
    }

    fun rupee(p: Int): String = "₹" + String.format(java.util.Locale.US, "%,d", p)

    private fun line(c: Card) = buildString {
        append(c.name.ifBlank { "(नाम नहीं पढ़ पाई)" })
        if (c.qty.isNotBlank() && !c.name.contains(c.qty, true)) append(" ").append(c.qty)
        append(" — ").append(c.price?.let { rupee(it) } ?: "दाम नहीं पढ़ पाई")
    }

    /** मालिक को: ऊपर के 3-5 नतीजे (स्क्रीन से पढ़े) */
    fun top(cards: List<Card>, n: Int = 5): String =
        if (cards.isEmpty()) "" else "स्क्रीन पर ऊपर के नतीजे: " + cards.take(n).mapIndexed { i, c -> "${i + 1}) ${line(c)}" }.joinToString("; ") + "।"

    /** स्क्रीन वाले AI के लिए कार्ड की सूची (element id = [idOf]) */
    fun note(cards: List<Card>, idOf: (Int) -> Int?): String {
        if (cards.isEmpty()) return ""
        return "\nSHOP CARDS (DK read these from the app's UI tree; one card = one product; use ONLY these names and prices, never guess a price): " +
            cards.take(8).mapIndexed { i, c ->
                val add = c.addId?.let(idOf)?.let { " | ADD id=[$it]" } ?: if (c.stepper) " | already in cart (- n +)" else ""
                "${i + 1}) \"${c.name.take(60)}\"" + (if (c.qty.isNotBlank()) " | ${c.qty}" else "") +
                    " | " + (c.price?.let { rupee(it) } ?: "price ?") + (c.oldPrice?.let { " (old/struck ${rupee(it)})" } ?: "") +
                    add + if (c.suspicious) " (CHECK on screenshot)" else ""
            }.joinToString("; ") +
            ". Pick the card the user named (brand / name / size) or else the best match / first one; tap THAT card's ADD id " +
            "(or open the product first and tap ADD on its page; if a size sheet opens, ADD the size the user asked, default single). " +
            "When telling the user prices, read them from this list only."
    }

    /** उसी कार्ड का नया रूप (नाम मिले, नहीं तो वही जगह) */
    fun same(c: Card, after: List<Card>): Card? =
        after.firstOrNull { it.name.isNotBlank() && it.name.equals(c.name, true) }
            ?: after.firstOrNull { kotlin.math.abs(it.t - c.t) < 40 && kotlin.math.abs(it.l - c.l) < 40 }

    /** सबूत: उसी कार्ड पर "− 1 +" आ गया, या कार्ट की गिनती बढ़ी */
    fun added(before: Card, after: List<Card>, cartBefore: Int, cartAfter: Int): Boolean {
        val now = same(before, after)
        return (now != null && now.stepper && !before.stepper) || cartAfter > cartBefore
    }

    fun addedLine(c: Card): String = "${c.name.ifBlank { "चीज़" }}${c.price?.let { " ${rupee(it)}" } ?: ""} में कार्ट में जुड़ गया।"

    private val SAID_PRICE = Regex("(?:₹|rs\\.?\\s?)\\s?(\\d[\\d,]*)|(\\d[\\d,]*)\\s?(?:रुपये|रुपए|रुपया|rupees?)", RegexOption.IGNORE_CASE)

    /** AI की बात में जो दाम है, वह कार्ड / स्क्रीन पर सच में है? न हो = उसकी जगह स्क्रीन से पढ़े नतीजे */
    fun honestTalk(say: String, cards: List<Card>, screen: String): String {
        val said = SAID_PRICE.findAll(say).mapNotNull { m -> amount(m.groupValues[1].ifBlank { m.groupValues[2] }) }.toList()
        if (said.isEmpty()) return say
        val real = cards.flatMap { listOfNotNull(it.price, it.oldPrice) }.toSet() +
            PRICE.findAll(screen).mapNotNull { amount(it.groupValues[1]) }.toSet()
        if (said.all { it in real }) return say
        return top(cards).ifBlank { "स्क्रीन पर दाम पक्का नहीं पढ़ पाई, इसलिए दाम नहीं बता रही।" }
    }

    // ------------------------------------------------------------------ 1 जनवरी 2027: प्रोडक्ट का पेज
    // मालिक: "सर्च के बाद प्रोडक्ट स्क्रीन पर आए तो पहले उस पर टैप करे, पेज खुलने के बाद Add to cart वाला बटन ढूँढे और दबाए.
    // सूची वाला ADD एक बार में न चले तो दूसरी बार सीधे प्रोडक्ट पर टैप, अंदर Add to cart"

    private val PAGE_ADD_STRONG = Regex("(?i)^(?:\\+\\s*)?(?:add to (?:cart|bag|basket|trolley)|add item|कार्ट में (?:जोड़ें|जोड़े|डालें)|बैग में (?:जोड़ें|डालें))(?:\\s.*)?")
    private val PAGE_ADD_NOT = Regex("(?i)go to|view|remove|added|wishlist|विशलिस्ट|हटाएँ|हटाएं|देखें")

    /** प्रोडक्ट के पेज का कार्ट बटन? 2 = "Add to cart / Add to bag", 1 = सिर्फ़ "ADD", 0 = नहीं. pure */
    fun pageAddRank(text: String): Int {
        val t = norm(text).replace(Regex("\\s+"), " ")
        if (t.isEmpty() || t.length > 40 || PAGE_ADD_NOT.containsMatchIn(t)) return 0
        if (PAGE_ADD_STRONG.matches(t)) return 2
        return if (t in ADD_L || ADD_WORDS.matches(t)) 1 else 0
    }

    /**
     * पेज के नोड में से कार्ट बटन: पहले "Add to cart" वाला, फिर चौड़ा, फिर नीचे वाला (पेज का मुख्य बटन). [sh] = स्क्रीन की ऊँचाई.
     * 2 जनवरी 2027 (मालिक: "सुझाव में आए किसी और प्रोडक्ट का ऐड टू कार्ट दबा देता है"): [sw] = स्क्रीन की चौड़ाई (0 = न जाँचो).
     * "Similar products / You may also like" वाले शीर्षक के नीचे का बटन और पतले (दूसरे प्रोडक्ट वाले) कार्ड का ADD = नहीं;
     * नीचे चिपकी चौड़ी पट्टी (पेज का अपना बटन) हमेशा ठीक. pure
     */
    fun pageAddButton(nodes: List<Node>, sh: Int, sw: Int = 0): Node? {
        val cands = nodes.filter { pageAddRank(it.text) > 0 && it.r > it.l && it.b > it.t && it.t >= 0 && (sh <= 0 || it.b <= sh + 4) }
        if (cands.isEmpty()) return null
        fun sticky(n: Node) = sh > 0 && n.b >= sh * 0.8 && (if (sw > 0) (n.r - n.l) >= sw * 0.4 else (n.r - n.l) >= 300)
        val headTop = nodes.filter { NameMatch.suggestHeader(it.text) }.minOfOrNull { it.b }
        val cardOf = if (sw > 0) cards(nodes, 40).filter { it.addId != null }.associateBy { it.addId!! } else emptyMap()
        return cands.filter { n ->
            if (sticky(n)) return@filter true
            if (headTop != null && n.t >= headTop) return@filter false
            val c = cardOf[n.id]
            !(c != null && (c.r - c.l) < sw * 0.7)
        }.maxWithOrNull(compareBy<Node>({ pageAddRank(it.text) }, { (it.r - it.l) / 40 }, { it.b }))
    }

    private val PAGE_DONE = Regex("(?i)go to (?:cart|bag|basket)|view (?:cart|bag|basket)|added|in (?:your )?cart|कार्ट में है|कार्ट देखें|जुड़ गया|जोड़ दिया")

    /**
     * 2 जनवरी 2027: पेज के मुख्य बटन ([l],[t],[r],[b] = दबाने से पहले की जगह) की जगह अब "− 1 +" / "Go to cart" / "Added" दिखा?
     * = यही प्रोडक्ट जुड़ा (सिर्फ़ कार्ट की गिनती नहीं - वह सुझाव वाले ADD से भी बढ़ती है). pure
     */
    fun pageAdded(nodes: List<Node>, l: Int, t: Int, r: Int, b: Int): Boolean {
        val pad = maxOf(24, (b - t))
        return nodes.any { n ->
            n.cx in (l - 8)..(r + 8) && n.cy in (t - pad)..(b + pad) && n.text.isNotBlank() &&
                (isMinus(n.text) || isPlus(n.text) || PAGE_DONE.containsMatchIn(n.text) || n.text.trim().matches(Regex("\\d{1,2}")))
        }
    }

    /** सूची के कार्ड को खोलने की जगह: कार्ड के ऊपर वाले हिस्से (तस्वीर / नाम) का बीच, ADD बटन से दूर. pure */
    fun openPoint(c: Card): Pair<Int, Int> = Pair((c.l + c.r) / 2, c.t + maxOf(8, (c.b - c.t) / 3))

    /** नोट: सूची का ADD न चले = प्रोडक्ट खोलकर अंदर Add to cart (AI के लिए) */
    const val OPEN_FLOW = "CART FLOW (any shop app, every product): 1) type ONLY the product name in the app's search box and press enter; " +
        "2) when results show, pick the card that matches his words - if it has its own ADD / Add to cart button tap it once; " +
        "3) if that ADD did not work, or the card has no ADD, tap the product itself (its picture or name) to open its page; " +
        "4) on the product page find the 'Add to cart' / 'Add to bag' / 'ADD' button (scroll down if you do not see it) and tap it; " +
        "5) a size / pack sheet = choose what he said (else the first / single one) and tap its ADD; " +
        "6) done only when the screen shows 'Added to cart' / 'Go to cart' / '- 1 +' / the cart count went up."

    /** यह कदम ADD / Add to cart पर टैप है? ([type] = कदम, [label] = जिस चीज़ पर). pure */
    fun isAddTap(type: String, label: String): Boolean =
        type in setOf("click", "tap", "click_text", "tap_text") && pageAddRank(label) > 0

    /**
     * 1 जनवरी 2027: मालिक की चीज़ ([query]) वाला कार्ड अब "− 1 +" दिखा रहा है = कार्ट में है (ADD के बाद सबसे पक्का सबूत). null = नहीं दिखा. pure
     */
    fun inCart(cards: List<Card>, query: String): Card? {
        val words = query.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.length >= 2 }
        if (words.isEmpty()) return null
        return cards.firstOrNull { c ->
            val n = c.name.lowercase()
            c.stepper && words.count { n.contains(it) } * 2 >= words.size
        }
    }

    private val LATIN = Regex("[a-z]{3,}")

    /**
     * 1 जनवरी 2027 (मालिक का लॉग: Red Bull कहा, DK ने सर्च से पहले किसी ₹8 वाली चीज़ का "add button" दबा दिया): ADD वाले कार्ड का
     * नाम मालिक की चीज़ ([want]) से बिल्कुल नहीं मिलता = ग़लत चीज़. सिर्फ़ तब रोको जब दोनों अंग्रेज़ी अक्षरों में हों (हिंदी-अंग्रेज़ी का
     * फ़र्क ग़लती से न रोके). pure
     */
    fun wrongItem(card: Card, want: String): Boolean {
        val w = want.lowercase()
        if (card.name.isBlank() || !LATIN.containsMatchIn(w) || !LATIN.containsMatchIn(card.name.lowercase())) return false
        // 2 जनवरी 2027 (मालिक: "सुझाव वाले दूसरे प्रोडक्ट का ऐड दबा देता है"): ब्रांड / "parle g" जैसा हिस्सा न मिले = भी ग़लत ([NameMatch.clash])
        return score(card, want) == 0 || NameMatch.clash(card.name, want)
    }
}
