package com.dk.assistant.typewriter

/**
 * Hinglish (अंग्रेज़ी अक्षर) -> हिंदी (देवनागरी). "Namaste aap kaise hain?" -> "नमस्ते आप कैसे हैं?"
 *
 * 1) आम शब्दों की सूची ([WORDS]) - सबसे भरोसेमंद.
 * 2) बाकी शब्द: अक्षर-नियम (k=क, kh=ख, aa=ा ...) + हिंदी लिखने के आम नियम:
 *    - बीच का 'a' अपने-आप (karna = करना, आधा अक्षर नहीं); आख़िरी 'a' = ा (kya = क्या, raha = रहा), आख़िरी 'i' = ी (ladki).
 *    - आधा अक्षर सिर्फ़ जहाँ हिंदी में होता है: दोहरा (patta = पत्ता), र / य / व से पहले (prem = प्रेम, kya = क्या),
 *      स / श के बाद त / क / प / म (namaste = नमस्ते), म / न / ल + ह (tumhara = तुम्हारा), शब्द के शुरू / आख़िर में (school, dost).
 *    - न / म के बाद दूसरा व्यंजन = अनुस्वार (hindi = हिंदी, andar = अंदर); ai / e / o + आख़िरी न = ं (hain = हैं).
 * Android import नहीं -> JVM test.
 */
object TwTranslit {
    private class V(val ind: String, val matra: String)

    private val CONS: List<Pair<String, String>> = listOf(
        "cch" to "च्छ", "chh" to "छ", "ksh" to "क्ष",
        "kh" to "ख", "gh" to "घ", "ch" to "च", "jh" to "झ", "th" to "थ", "dh" to "ध", "ph" to "फ", "bh" to "भ", "sh" to "श",
        "k" to "क", "g" to "ग", "c" to "क", "j" to "ज", "t" to "त", "d" to "द", "n" to "न", "p" to "प", "b" to "ब", "m" to "म",
        "y" to "य", "r" to "र", "l" to "ल", "v" to "व", "w" to "व", "s" to "स", "h" to "ह", "f" to "फ़", "z" to "ज़", "q" to "क़", "x" to "क्स",
    )

    private val VOW: List<Pair<String, V>> = listOf(
        "aa" to V("आ", "ा"), "ai" to V("ऐ", "ै"), "au" to V("औ", "ौ"), "ee" to V("ई", "ी"), "ii" to V("ई", "ी"),
        "oo" to V("ऊ", "ू"), "uu" to V("ऊ", "ू"), "ei" to V("ए", "े"),
        "a" to V("अ", ""), "i" to V("इ", "ि"), "u" to V("उ", "ु"), "e" to V("ए", "े"), "o" to V("ओ", "ो"),
    )
    private val AA = V("आ", "ा")
    private val EE = V("ई", "ी")
    private val UU = V("ऊ", "ू")

    /** एक हिस्सा: व्यंजन (roman + देवनागरी) या स्वर */
    private class U(val roman: String, val cons: String?, var vow: V?)

    private fun units(w: String): List<U>? {
        val out = ArrayList<U>()
        var i = 0
        while (i < w.length) {
            val v = VOW.firstOrNull { w.startsWith(it.first, i) }
            if (v != null) { out.add(U(v.first, null, v.second)); i += v.first.length; continue }
            val c = CONS.firstOrNull { w.startsWith(it.first, i) } ?: return null
            out.add(U(c.first, c.second, null)); i += c.first.length
        }
        return out
    }

    private val NASAL_BEFORE_EXCEPT = setOf("y", "r", "l", "v", "w", "h", "n", "m")

    /** दो व्यंजन साथ: आधा अक्षर (्) लगे? */
    private fun halant(a: String, b: String, first: Boolean, last: Boolean): Boolean = when {
        first || last -> true
        a == b -> true
        a == "c" && (b == "ch" || b == "chh") -> true
        b == "r" || b == "y" || b == "v" || b == "w" -> true
        (a == "s" || a == "sh") && b in setOf("t", "k", "p", "m", "th") -> true
        b == "h" && a in setOf("m", "n", "l") -> true
        else -> false
    }

    /** नियम से (सूची में न हो तो). null = अंग्रेज़ी अक्षर के अलावा कुछ (बदलो मत) */
    fun rule(word: String): String? {
        val w = word.lowercase()
        if (w.isEmpty() || w.any { it !in 'a'..'z' }) return null
        val u = units(w) ?: return null
        // आख़िरी स्वर: a -> ा, i -> ी, u -> ू (व्यंजन के बाद या स्वर के बाद)
        val lv = u.last()
        if (lv.cons == null && u.size > 1) {
            lv.vow = when (lv.roman) { "a" -> AA; "i" -> EE; "u" -> UU; else -> lv.vow }
        }
        val sb = StringBuilder()
        var prevVowelEnd = false     // पिछला हिस्सा स्वर था (या व्यंजन + स्वर)
        var i = 0
        while (i < u.size) {
            val x = u[i]
            val xc = x.cons
            if (xc == null) {
                // स्वर अकेला: शुरू में या स्वर के बाद = पूरा अक्षर
                sb.append(x.vow?.ind.orEmpty())
                prevVowelEnd = true
                i++
                continue
            }
            val next = u.getOrNull(i + 1)
            if (next != null && next.cons == null) {
                // व्यंजन + स्वर
                sb.append(xc).append(next.vow?.matra.orEmpty())
                prevVowelEnd = true
                i += 2
                continue
            }
            // व्यंजन के बाद व्यंजन / शब्द का अंत
            if (next == null) {
                // ai / e / o / (लंबे शब्द में) i + आख़िरी न = अनुस्वार
                val pv = u.getOrNull(i - 1)
                if (x.roman == "n" && pv != null && pv.cons == null && i >= 2) {
                    val r = pv.roman
                    if (r == "ai" || r == "e" || r == "ei" || r == "o" || (r == "i" && w.length >= 5)) {
                        if (r == "i") {
                            sb.setLength(sb.length - 1)
                            sb.append("ी")
                        }
                        sb.append("ं")
                        i++
                        continue
                    }
                }
                sb.append(xc)
                i++
                continue
            }
            val first = !prevVowelEnd && i == 0
            if ((x.roman == "n" || x.roman == "m") && prevVowelEnd && next.roman !in NASAL_BEFORE_EXCEPT && next.roman != x.roman) {
                sb.append("ं")
                i++
                continue
            }
            val lastCluster = u.subList(i + 1, u.size).none { it.cons == null }
            sb.append(xc)
            if (halant(x.roman, next.roman, first, lastCluster)) sb.append("्")
            prevVowelEnd = false
            i++
        }
        return sb.toString()
    }

    /** एक शब्द (सूची पहले, फिर नियम). अंग्रेज़ी अक्षर के अलावा = वैसा ही */
    fun word(word: String): String {
        if (word.isEmpty()) return word
        WORDS[word.lowercase()]?.let { return it }
        return rule(word) ?: word
    }

    /** पूरा वाक्य: शब्द बदले, बाकी (?, !, अंक, जगह) वैसे ही */
    fun sentence(t: String): String = Regex("[A-Za-z]+").replace(t) { word(it.value) }

    /** सुझाव-पट्टी के लिए: पहला = सबसे अच्छा, फिर नियम वाला (अलग हो तो) */
    fun options(word: String): List<String> {
        val w = word.lowercase()
        return listOfNotNull(WORDS[w], rule(w)).distinct()
    }

    /**
     * 22 दिसंबर 2026 (मालिक: "हिंदी के सुझाव कभी-कभी एक ही आता है, 3-4 अच्छे से हों"): [options] के अलावा और देवनागरी रूप -
     * (1) इसी रोमन से शुरू होने वाले जाने शब्द ("kar" -> करना / करो), (2) लिखावट के आम दूसरे रूप (a/aa, i/ee, u/oo, e/ai, o/au, n/m).
     * [skip] = पहले से दिख रहे. Android import नहीं -> JVM test.
     */
    fun more(word: String, skip: Collection<String> = emptyList(), n: Int = 4): List<String> {
        val w = word.lowercase()
        if (w.isEmpty() || w.any { it !in 'a'..'z' }) return emptyList()
        val out = LinkedHashSet<String>()
        fun add(d: String?) { if (!d.isNullOrEmpty() && d !in skip && out.size < n) out.add(d) }
        for (k in WORDS.keys.filter { it.length > w.length && it.startsWith(w) }.sortedBy { it.length }) add(WORDS[k])
        for ((a, b) in VARIANTS) {
            val i = w.indexOf(a)
            if (i >= 0) add(rule(w.substring(0, i) + b + w.substring(i + a.length)))
        }
        if (w.length > 1 && w.last() !in "aeiou") add(rule(w + "a"))
        return out.toList()
    }

    private val VARIANTS = listOf("aa" to "a", "ee" to "i", "oo" to "u", "ai" to "e", "au" to "o", "a" to "aa", "i" to "ee", "u" to "oo", "e" to "ai", "o" to "au", "n" to "m")

    fun known(word: String): Boolean = WORDS.containsKey(word.lowercase())

    /** आम Hinglish शब्द -> हिंदी (रोज़ की बातचीत; एक से ज़्यादा रोमन रूप) */
    val WORDS: Map<String, String> = buildMap {
        fun p(hi: String, vararg ro: String) = ro.forEach { put(it, hi) }
        p("नमस्ते", "namaste", "namaskar", "namastey"); p("नमस्कार", "namaskaar")
        p("आऊँगा", "aaunga", "aunga"); p("आऊँगी", "aaungi", "aungi"); p("जाऊँगा", "jaunga", "jaaunga"); p("जाऊँगी", "jaungi", "jaaungi")
        p("करूँगा", "karunga", "karoonga"); p("करूँगी", "karungi", "karoongi"); p("आएगा", "aayega", "ayega"); p("जाएगा", "jayega", "jaayega")
        p("मैं", "main", "mai"); p("में", "me", "mei", "mein", "men"); p("हैं", "hain", "hein")
        p("है", "hai", "he", "hae"); p("हूँ", "hun", "hoon", "hu", "hoo"); p("हो", "ho"); p("था", "tha"); p("थी", "thi"); p("थे", "the")
        p("नहीं", "nahi", "nahin", "nhi", "nai", "nahee"); p("ना", "na"); p("हाँ", "haan", "han", "ha", "haa"); p("जी", "ji", "jee")
        p("क्या", "kya", "kyaa", "kia"); p("क्यों", "kyon", "kyun", "kyu", "kyo"); p("कैसे", "kaise", "kese", "kaisay"); p("कैसा", "kaisa", "kesa")
        p("कैसी", "kaisi", "kesi"); p("कहाँ", "kahan", "kaha", "kahaan"); p("कब", "kab"); p("कौन", "kaun", "kon"); p("कितना", "kitna"); p("कितने", "kitne")
        p("आप", "aap", "ap"); p("तुम", "tum"); p("तू", "tu"); p("हम", "hum", "ham"); p("वो", "vo", "wo", "woh", "voh"); p("यह", "yah", "yeh"); p("ये", "ye")
        p("मेरा", "mera"); p("मेरी", "meri"); p("मेरे", "mere"); p("तेरा", "tera"); p("तेरी", "teri"); p("तेरे", "tere"); p("आपका", "aapka", "apka")
        p("आपकी", "aapki", "apki"); p("आपके", "aapke", "apke"); p("तुम्हारा", "tumhara"); p("तुम्हारी", "tumhari"); p("तुम्हारे", "tumhare"); p("हमारा", "hamara", "humara")
        p("हमारी", "hamari", "humari"); p("उसका", "uska"); p("उसकी", "uski"); p("उसके", "uske"); p("उनका", "unka"); p("उन्हें", "unhe", "unhen"); p("मुझे", "mujhe", "mujhko")
        p("तुझे", "tujhe"); p("उसे", "use"); p("इसे", "ise"); p("सबको", "sabko"); p("किसी", "kisi"); p("कोई", "koi"); p("कुछ", "kuch", "kuchh"); p("सब", "sab")
        p("और", "aur", "or"); p("भी", "bhi"); p("तो", "to", "toh"); p("पर", "par", "pe"); p("से", "se"); p("को", "ko"); p("का", "ka"); p("की", "ki"); p("के", "ke")
        p("ने", "ne"); p("लिए", "liye", "lie"); p("साथ", "sath", "saath"); p("बाद", "baad", "bad"); p("पहले", "pehle", "pahle"); p("अभी", "abhi"); p("कभी", "kabhi")
        p("सभी", "sabhi"); p("यहाँ", "yahan", "yaha", "yahaan"); p("वहाँ", "wahan", "waha", "vahan"); p("आज", "aaj", "aj"); p("कल", "kal"); p("परसों", "parso", "parson")
        p("अच्छा", "accha", "acha", "achha", "achchha", "acchha"); p("अच्छी", "acchi", "achi", "achhi"); p("अच्छे", "acche", "ache", "achhe"); p("बहुत", "bahut", "bohot", "bht", "bahot")
        p("ठीक", "thik", "theek"); p("बढ़िया", "badhiya", "badiya"); p("बड़ा", "bada"); p("बड़ी", "badi"); p("बड़े", "bade"); p("छोटा", "chhota", "chota"); p("छोटी", "chhoti", "choti")
        p("लड़का", "ladka"); p("लड़की", "ladki"); p("भाई", "bhai"); p("बहन", "behen", "bahan"); p("माँ", "maa", "ma"); p("पापा", "papa"); p("दोस्त", "dost")
        p("प्यार", "pyar", "pyaar"); p("दिल", "dil"); p("जान", "jaan"); p("घर", "ghar"); p("पानी", "pani", "paani"); p("खाना", "khana"); p("काम", "kaam"); p("कम", "kam")
        p("बात", "baat", "bat"); p("बातें", "baatein", "baaten"); p("समय", "samay"); p("टाइम", "time"); p("दिन", "din"); p("रात", "raat", "rat"); p("सुबह", "subah")
        p("शाम", "shaam", "sham"); p("कर", "kar"); p("करो", "karo"); p("करना", "karna"); p("करें", "karein", "karen", "kare"); p("करता", "karta"); p("करती", "karti")
        p("करते", "karte"); p("किया", "kiya"); p("रहा", "raha", "rha"); p("रही", "rahi", "rhi"); p("रहे", "rahe", "rhe"); p("गया", "gaya"); p("गई", "gayi", "gai")
        p("गए", "gaye", "gae"); p("आया", "aaya", "aya"); p("आई", "aayi", "ayi"); p("आओ", "aao", "ao"); p("जाओ", "jao", "jaao"); p("चलो", "chalo"); p("देखो", "dekho")
        p("बोलो", "bolo"); p("सुनो", "suno"); p("बताओ", "batao"); p("बताना", "batana"); p("सकते", "sakte"); p("सकता", "sakta"); p("सकती", "sakti"); p("चाहिए", "chahiye", "chahie")
        p("होगा", "hoga"); p("होगी", "hogi"); p("होंगे", "honge"); p("हुआ", "hua", "huaa"); p("हुई", "hui"); p("जाना", "jana", "jaana"); p("आना", "aana", "ana")
        p("मिलते", "milte"); p("मिलना", "milna"); p("धन्यवाद", "dhanyawad", "dhanyavad", "dhanyavaad"); p("शुक्रिया", "shukriya"); p("माफ़", "maaf", "maf")
        p("कृपया", "kripya", "kripaya"); p("ज़रूर", "zaroor", "jarur", "zarur", "jaroor"); p("शायद", "shayad"); p("सच", "sach"); p("सही", "sahi"); p("गलत", "galat")
        p("खुश", "khush"); p("दुखी", "dukhi"); p("मज़ा", "maza", "mazaa", "maja"); p("नाम", "naam", "nam"); p("पैसा", "paisa", "paise"); p("रुपये", "rupaye", "rupay")
        p("एक", "ek"); p("दो", "do"); p("तीन", "teen"); p("चार", "char", "chaar"); p("पाँच", "paanch", "panch"); p("सौ", "sau"); p("हज़ार", "hazaar", "hazar", "hajar")
        p("जल्दी", "jaldi"); p("धीरे", "dheere", "dhire"); p("फिर", "phir", "fir"); p("क्योंकि", "kyonki", "kyunki", "kyuki"); p("लेकिन", "lekin"); p("अगर", "agar")
        p("मत", "mat"); p("हमेशा", "hamesha"); p("थोड़ा", "thoda"); p("थोड़ी", "thodi"); p("ज़्यादा", "zyada", "jyada", "jada")
        p("सर", "sir"); p("भगवान", "bhagwan"); p("दुनिया", "duniya"); p("देश", "desh"); p("भारत", "bharat"); p("हिंदी", "hindi")
        p("स्कूल", "school"); p("पढ़ाई", "padhai"); p("गाना", "gaana", "gana"); p("फ़ोन", "phone", "fone"); p("मैसेज", "message", "msg"); p("वीडियो", "video")
    }
}
