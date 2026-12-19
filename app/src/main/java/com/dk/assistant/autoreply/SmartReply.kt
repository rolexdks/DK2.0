package com.dk.assistant.autoreply

/**
 * 18 दिसंबर 2026 (मालिक: "पहले मैसेज को पूरी तरह समझे, फिर जवाब; हिंदी में नहीं - जिस भाषा में सामने वाला लिख रहा है उसी में;
 * पूरी चैट देखे - पहले क्या बात हुई, यूज़र उससे किस तरह बात करता है - ताकि लगे यूज़र खुद जवाब दे रहा है"):
 *  - [lang]: सामने वाले के आख़िरी मैसेज की भाषा + लिपि (देवनागरी हिंदी / Roman Hindi / English / उर्दू / बांग्ला / …).
 *  - [ownerWith]: मालिक ने इसी व्यक्ति को जो लिखा (DK के भेजे नहीं) - उसी का ढंग, आप/तुम/तू, लंबाई.
 *  - [merge]: notification में सिर्फ़ आख़िरी कुछ मैसेज होते हैं - फ़ोन में रखी उस चैट की पुरानी बातें जोड़कर पूरी चैट.
 *  - [UNDERSTAND] + [reply]: AI पहले एक लाइन में समझे (INTENT), फिर जवाब (REPLY) - भेजा सिर्फ़ REPLY जाता है.
 *
 * Android import नहीं -> JVM test.
 */
object SmartReply {
    enum class Lang(val label: String) {
        HINDI_DEVANAGARI("Hindi written in Devanagari script (हिंदी)"),
        ROMAN_HINDI("Hinglish - Hindi written in Roman/English letters (e.g. 'haan bhai kal milte hain')"),
        ENGLISH("English"),
        URDU("Urdu in Urdu/Arabic script (اردو)"),
        BENGALI("Bengali script (বাংলা)"),
        GURMUKHI("Punjabi in Gurmukhi script (ਪੰਜਾਬੀ)"),
        GUJARATI("Gujarati script (ગુજરાતી)"),
        TAMIL("Tamil script (தமிழ்)"),
        TELUGU("Telugu script (తెలుగు)"),
        KANNADA("Kannada script (ಕನ್ನಡ)"),
        MALAYALAM("Malayalam script (മലയാളം)"),
        ORIYA("Odia script (ଓଡ଼ିଆ)"),
        OTHER_LATIN("the same Latin-script language they wrote in"),
        OTHER("the same language and script they wrote in"),
        UNKNOWN("");
    }

    /** Roman में लिखी हिंदी/उर्दू के आम शब्द (English में लगभग कभी नहीं) */
    private val HINGLISH = setOf(
        "hai", "h", "hain", "hu", "hoon", "hun", "ho", "tha", "thi", "the", "kya", "kyu", "kyun", "kyon", "nahi", "nahin", "nhi", "na", "haan", "han", "ha",
        "bhai", "bhaiya", "yaar", "yar", "kal", "aaj", "abhi", "kab", "kaha", "kahan", "kaise", "kaisa", "kaisi", "kitna", "kitne", "kuch", "sab", "bahut", "bohot",
        "mai", "main", "mein", "me", "mujhe", "mera", "meri", "mere", "tum", "tu", "tera", "teri", "tumhara", "aap", "aapka", "aapko", "apna", "hum", "humko",
        "kar", "karo", "karna", "kara", "kiya", "raha", "rahi", "rahe", "gaya", "gayi", "jao", "jana", "aana", "aao", "aaya", "bolo", "bol", "bata", "batao", "dekh", "dekho",
        "acha", "accha", "achha", "theek", "thik", "chal", "chalo", "matlab", "wala", "wali", "ji", "bhi", "toh", "to", "ki", "ka", "ke", "ko", "se", "par", "pe", "aur",
        "kyaa", "kaun", "kon", "kidhar", "idhar", "udhar", "jaldi", "baad", "pehle", "khana", "ghar", "paisa", "paise", "sahi", "mast", "badhiya", "kab", "lekin", "agar",
    )
    private val ENGLISH = setOf(
        "the", "is", "are", "am", "was", "were", "you", "your", "i", "we", "they", "what", "when", "where", "why", "how", "will", "would", "can", "could",
        "please", "thanks", "thank", "yes", "no", "not", "and", "but", "with", "for", "this", "that", "have", "has", "do", "does", "did", "okay", "sure",
        "meeting", "tomorrow", "today", "call", "send", "going", "coming", "done", "let", "know", "it", "of", "in", "on", "at", "my", "me", "be",
    )

    /** pure: एक text की लिपि-गिनती से भाषा */
    fun langOf(text: String): Lang {
        val t = text.trim()
        if (t.isEmpty()) return Lang.UNKNOWN
        val count = HashMap<Character.UnicodeBlock, Int>()
        var latin = 0
        var letters = 0
        t.forEach { ch ->
            if (!Character.isLetter(ch)) return@forEach
            letters++
            if (ch.code < 0x250) { latin++; return@forEach }
            val b = Character.UnicodeBlock.of(ch) ?: return@forEach
            count[b] = (count[b] ?: 0) + 1
        }
        if (letters == 0) return Lang.UNKNOWN
        val top = count.maxByOrNull { it.value }
        if (top != null && top.value >= latin) return when (top.key) {
            Character.UnicodeBlock.DEVANAGARI -> Lang.HINDI_DEVANAGARI
            Character.UnicodeBlock.ARABIC, Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A, Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B -> Lang.URDU
            Character.UnicodeBlock.BENGALI -> Lang.BENGALI
            Character.UnicodeBlock.GURMUKHI -> Lang.GURMUKHI
            Character.UnicodeBlock.GUJARATI -> Lang.GUJARATI
            Character.UnicodeBlock.TAMIL -> Lang.TAMIL
            Character.UnicodeBlock.TELUGU -> Lang.TELUGU
            Character.UnicodeBlock.KANNADA -> Lang.KANNADA
            Character.UnicodeBlock.MALAYALAM -> Lang.MALAYALAM
            Character.UnicodeBlock.ORIYA -> Lang.ORIYA
            else -> Lang.OTHER
        }
        val words = t.lowercase().split(Regex("[^a-z']+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return Lang.UNKNOWN
        val hi = words.count { it in HINGLISH && it !in ENGLISH }
        val en = words.count { it in ENGLISH && it !in HINGLISH }
        return when {
            hi > 0 && hi >= en -> Lang.ROMAN_HINDI
            en > 0 -> Lang.ENGLISH
            words.size <= 2 -> Lang.UNKNOWN        // "ok", "hmm" - तय नहीं
            else -> Lang.OTHER_LATIN
        }
    }

    /** pure: सामने वाले के सबसे नए मैसेज से भाषा (वह न बताए - "ok" - तो उससे पहले वाले से) */
    fun lang(theirNewestLast: List<String>): Lang {
        theirNewestLast.asReversed().forEach { val l = langOf(it); if (l != Lang.UNKNOWN) return l }
        return Lang.UNKNOWN
    }

    /** pure: AI का भाषा-नियम (पुराने "Hinglish में लिखो" को इस बातचीत के लिए बदल देता है) */
    fun langRule(l: Lang): String = if (l == Lang.UNKNOWN)
        "LANGUAGE: reply in the same language and script the other person has been using in this chat."
    else "LANGUAGE (most important, overrides any earlier language instruction): the other person wrote in ${l.label}. " +
        "Reply in exactly that same language and the same script - mirror them. Do not switch to Hindi/Devanagari or to English unless they did. " +
        "Keep the owner's tone, length and word habits, but in their language."

    /** pure: मालिक ने इसी व्यक्ति को जो लिखा (DK के भेजे छोड़कर) - सबसे नए आख़िर में */
    fun ownerWith(history: List<AutoReplyCore.In>, dkSent: Collection<String>, max: Int = 10): List<String> {
        val dk = dkSent.map { it.trim().lowercase() }.toHashSet()
        return history.filter { it.mine && it.text.isNotBlank() && it.text.trim().lowercase() !in dk && !AutoReplyCore.unsafe(it.text) }
            .map { it.text.trim().replace(Regex("\\s+"), " ").take(200) }.distinct().takeLast(max)
    }

    /** pure: इस व्यक्ति से मालिक का रिश्ता/ढंग (आप/तुम/तू, औसत लंबाई, emoji) - एक छोटा इशारा */
    fun toneOf(mine: List<String>): String {
        if (mine.isEmpty()) return ""
        val all = " " + mine.joinToString(" ").lowercase() + " "
        val address = when {
            Regex("\\s(aap|aapko|aapka|आप|आपको|आपका|ji|जी)\\s").containsMatchIn(all) -> "respectfully (aap / ji)"
            Regex("\\s(tu|tera|teri|तू|तेरा|तेरी)\\s").containsMatchIn(all) -> "very casually (tu)"
            Regex("\\s(tum|tumhara|tumko|तुम|तुम्हारा)\\s").containsMatchIn(all) -> "casually (tum)"
            else -> ""
        }
        val avg = mine.sumOf { it.length } / mine.size
        val len = if (avg <= 25) "very short texts" else if (avg <= 70) "short texts" else "a few sentences"
        val emoji = if (mine.any { m -> m.any { Character.getType(it) == Character.SURROGATE.toInt() || Character.getType(it) == Character.OTHER_SYMBOL.toInt() } }) "uses emojis sometimes" else "no emojis"
        return "With this person the owner writes " + listOf(address, len, emoji).filter { it.isNotEmpty() }.joinToString(", ") + "."
    }

    /** AI को पहले समझने और फिर जवाब देने का ढाँचा */
    const val UNDERSTAND = "\n\nFirst understand the chat: what exactly did they say or ask in their new message(s) (especially the newest one), " +
        "what kind of answer they expect, what was already discussed, " +
        "and how the owner usually talks with them. Then answer in this exact format (two lines, nothing else):\n" +
        "INTENT: <one short line, in English, what they mean/want, and their mood: casual / joking / romantic / friendly / respectful / EMERGENCY>\n" +
        "REPLY: <the single message to send, or ${AutoReplyCore.NO_REPLY}>\n" +
        // 18 दिसंबर 2026 (मालिक): सच्ची इमरजेंसी (अस्पताल, हादसा, इमरजेंसी में पैसे...) = बात न खींचो - DK खुद माफ़ी वाला जवाब भेजता है ([Emergency])
        "If their new message is a real emergency (someone in hospital / hurt / accident / in danger, or urgently needs money or help for an emergency), " +
        "do NOT keep chatting as the owner - output exactly REPLY: ${Emergency.MARK}. Normal, joking or loving talk is never an emergency."

    /**
     * 18 दिसंबर 2026 (मालिक: "असली इंसान की तरह बात करे - सामने वाले को न लगे कि कोई और / कंप्यूटर लिख रहा है; मज़ाक में मज़ाक,
     * प्यार वाली बात (गर्लफ्रेंड / पत्नी) में प्यार से, दोस्त से दोस्त की तरह; पुरानी चैट हो तो पूरी देखकर, नई हो तो आम इंसान की तरह; बिज़ी का बहाना नहीं")
     */
    const val HUMAN = "HOW TO TALK (most important after the language rule): you ARE the owner texting - they must never feel a different person, " +
        "an assistant or a computer is typing. First read what they actually said / asked, then answer that smartly and to the point, like a real person. " +
        "Mirror their mood and relationship: if they joke or tease, joke back playfully; if it is loving / romantic talk (girlfriend, wife, partner), " +
        "reply warmly and affectionately in the same sweet way; with friends - easy friendly banter; with elders or formal people - respectful. " +
        "If there is earlier chat, follow exactly how the owner and this person talk to each other; if it is a new person, talk like a normal friendly person would. " +
        "Never say you are busy, never give an excuse like 'baad mein baat karta hoon', never sound like customer support or a bot " +
        "(no 'How can I help you', 'Sure!', 'I understand your concern', no over-polite formal lines, no long paragraphs). " +
        "Short, natural, casual chat text with the owner's own words and habits."

    /**
     * 19 दिसंबर 2026 (मालिक: "उधर से क्या पूछ रहा है उसी हिसाब से जवाब - कुछ भी नहीं. 'क्या कर रहे हो' = 'कुछ नहीं, बस फ़ोन चला रहा हूँ',
     * 'खाना खाया' = 'हाँ खा लिया' - जैसे आम इंसान बात करता है")
     */
    const val EVERYDAY = "ANSWER THE ACTUAL QUESTION: the reply must directly answer exactly what their newest message asks or says - " +
        "someone reading only their message and your reply must see that it fits. Never send a random, generic or unrelated line. " +
        "Everyday personal questions get a normal, simple human answer like a real person would give (you may assume ordinary everyday things): " +
        "'kya kar rahe ho?' -> 'Kuch nahi yaar, bas phone chala raha hoon. Tum batao?'; 'khana khaya?' -> 'Haan kha liya, tumne khaya?'; " +
        "'kaise ho?' -> 'Main badhiya, tum kaise ho?'; 'so gaye kya?' -> 'Nahi abhi jag raha hoon'; 'kya bana hai aaj?' -> answer simply; " +
        "'hi / hello' -> 'Haan bolo' style greeting back. If they ask a yes/no question, start with the yes/no answer. " +
        "If they tell you something (news, a plan, a feeling), react to THAT exact thing naturally. Do not answer an older message instead of the newest one."

    /** pure: AI बिल्कुल न चले तो रोज़ की आम बात का सादा जवाब (उनकी भाषा में). पहचान न हो = null */
    fun everyday(text: String, l: Lang): String? {
        val t = " " + text.lowercase().replace(Regex("[?!.,]+"), " ").replace(Regex("\\s+"), " ").trim() + " "
        val dev = l == Lang.HINDI_DEVANAGARI
        val en = l == Lang.ENGLISH
        fun has(vararg w: String) = w.any { t.contains(it) }
        return when {
            has("kya kar rahe", "kya kr rhe", "kya kar rhe", "kya kr rahe", "kya karte ho abhi", "kya chal raha", "क्या कर रहे", "क्या कर रहा", "what are you doing", "wyd", "what's up", "whats up", "sup ") ->
                if (dev) "कुछ ख़ास नहीं, बस फ़ोन चला रहा हूँ। तुम बताओ?" else if (en) "Nothing much, just on my phone. You?" else "Kuch nahi yaar, bas phone chala raha hoon. Tum batao?"
            has("khana khaya", "khana kha liya", "khaana khaya", "khana hua", "khana ho gaya", "kuch khaya", "खाना खाया", "खाना खा लिया", "खाना हुआ", "had lunch", "had dinner", "have you eaten", "had food") ->
                if (dev) "हाँ, खा लिया। तुमने खाया?" else if (en) "Yes, I've eaten. Did you?" else "Haan kha liya. Tumne khaya?"
            has("kaise ho", "kaisa hai bhai", "kaise hain aap", "kese ho", "kaisi ho", "kya haal", "कैसे हो", "कैसा है", "क्या हाल", "how are you", "how r u", "how are u") ->
                if (dev) "मैं बढ़िया हूँ, तुम कैसे हो?" else if (en) "I'm good, how are you?" else "Main badhiya hoon, tum kaise ho?"
            has("so gaye", "so gya", "so gaya", "soye ho", "sone gaye", "सो गए", "सो गया", "are you sleeping", "you asleep") ->
                if (dev) "नहीं, अभी जाग रहा हूँ।" else if (en) "No, I'm still awake." else "Nahi, abhi jag raha hoon."
            has(" hi ", " hii ", " hello ", " helo ", " hey ", " namaste ", " namaskar ", " नमस्ते ", " हेलो ", " हाय ") ->
                if (dev) "हाँ, बोलो।" else if (en) "Hey, tell me." else "Haan, bolo."
            else -> null
        }
    }

    /** pure: सिस्टम नियम में जोड़ने वाला हिस्सा - भाषा + इस व्यक्ति से मालिक का ढंग */
    fun rules(theirTexts: List<String>, ownerWithThem: List<String>): String {
        val b = StringBuilder(langRule(lang(theirTexts))).append("\n").append(HUMAN).append("\n").append(EVERYDAY)
        val tone = toneOf(ownerWithThem)
        if (tone.isNotEmpty()) b.append("\n").append(tone)
        if (ownerWithThem.isNotEmpty()) b.append("\nReal messages the owner sent to THIS person (copy this way of talking - style only, never resend one of these as the reply; follow the language rule above):\n")
            .append(ownerWithThem.joinToString("\n") { "- " + it.take(160) })
        return b.toString()
    }

    /** pure: AI के "INTENT/REPLY" जवाब से सिर्फ़ भेजने वाला हिस्सा (ढाँचा न माना हो तो पूरा text, INTENT लाइन हटाकर) */
    fun reply(raw: String?): String? {
        val t = raw?.trim() ?: return null
        if (t.isEmpty()) return null
        val m = Regex("(?is)(?:^|\\n)\\s*\\**\\s*REPLY\\s*\\**\\s*[:：]\\s*\\**\\s*(.+)$").find(t)
        if (m != null) return m.groupValues[1].trim()
        return t.lines().filterNot { Regex("^\\s*\\**\\s*INTENT\\s*\\**\\s*[:：]", RegexOption.IGNORE_CASE).containsMatchIn(it) }.joinToString("\n").trim().ifEmpty { null }
    }

    /** pure: फ़ोन में रखी चैट + notification के नए मैसेज = पूरी चैट (दोहराव नहीं, पुराने पहले), आख़िरी [max] */
    fun merge(stored: List<AutoReplyCore.In>, fresh: List<AutoReplyCore.In>, max: Int = MAX_HISTORY): List<AutoReplyCore.In> {
        val seen = HashSet<String>()
        val out = ArrayList<AutoReplyCore.In>()
        fun key(m: AutoReplyCore.In) = if (m.at > 0) AutoReplyCore.fp(m) else (if (m.mine) "me|" else "them|") + m.text.trim().lowercase()
        (stored + fresh).forEach { m -> if (m.text.isNotBlank() && seen.add(key(m))) out += m }
        val timed = out.all { it.at > 0 }
        val list = if (timed) out.sortedBy { it.at } else out
        return list.takeLast(max)
    }

    /** pure: WhatsApp अपने-आप बात ([com.dk.assistant.agent.android.WaAutoChat]) - पुराना नियम + सामने वाले की भाषा + मालिक का ढंग */
    fun waSystem(base: String, msgs: List<com.dk.assistant.agent.social.WaScreen.Msg>): String {
        val their = msgs.filter { !it.mine }.map { it.text }.takeLast(4)
        val r = base + "\n" + rules(their, msgs.filter { it.mine }.map { it.text }.takeLast(10))
        // 18 दिसंबर 2026: इमरजेंसी = बात न खींचो, माफ़ी + "मैं DK, <मालिक> का असिस्टेंट... उन्हें कॉल कीजिए"
        return if (Emergency.detect(their.takeLast(2))) r + "\n" + Emergency.system(owner, langRule(lang(their))) else r
    }

    /** मालिक का नाम (Settings) - [AutoReply] हर notification पर ताज़ा करता है */
    @Volatile var owner: String = ""

    const val MAX_HISTORY = 40
    /** AI को कितनी पुरानी बातें दिखानी (पूरी चैट, पर बहुत लंबी नहीं) */
    const val PROMPT_MAX = 30
}
