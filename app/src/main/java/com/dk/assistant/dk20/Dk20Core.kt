package com.dk.assistant.dk20

/**
 * 22 दिसंबर 2026 (मालिक: "सेटिंग में अलग से DK 2.0 का टॉगल - Version 2.0-M spec की सारी चीज़ें उसी के अंदर,
 * दिमाग़ पुराने DK वाला ही; टॉगल चालू करते ही स्क्रीन पर सिखाए कि क्या किस काम का है और कैसे चलता है").
 *
 * यह pure हिस्सा (JUnit में जाँचा जाता है): spec के 12 मॉड्यूल + DK Eye + दिनचर्या, हर एक का
 * "क्या करता है / कैसे चलाएँ / बोलकर आज़माएँ", और फ़ोन की असली हालत ([Facts]) से सच्चा स्टेटस (spec §26 -
 * कुछ भी "तैयार" तभी जब सच में चलता हो; जो नहीं बना वो साफ़ "अभी नहीं बना").
 *
 * DK 2.0 सिर्फ़ यह hub + सिखाने वाला टूर + DK Eye है - [com.dk.assistant.AgentRunner] / BrainManager (दिमाग़) नहीं बदलते.
 */
object Dk20Core {

    /** spec §26 वाले स्टेटस (सीधी हिंदी में) */
    enum class St(val mark: String, val label: String) {
        READY("✓", "चालू और तैयार"),
        SETUP("!", "बना है - सेट करना बाकी"),
        PARTIAL("◐", "थोड़ा बना है (प्रोटोटाइप)"),
        LATER("○", "अभी नहीं बना - आगे बनेगा"),
    }

    /** DK Eye की हालतें (spec §18) */
    enum class Eye { DORMANT, STANDARD, LISTENING, ADVANCED, FOCUS, SUCCESS, WARNING }

    /** [open] = कहाँ ले जाएँ: "section:<id>" (Settings का हिस्सा), "act:<नाम>", "a11y", "overlay" */
    data class Module(
        val id: String, val name: String, val short: String, val what: String,
        val how: List<String>, val say: List<String>, val open: String, val eye: Eye,
    )

    /** फ़ोन की असली हालत (Android वाला हिस्सा [Dk20.facts] भरता है) */
    data class Facts(
        val key: Boolean = false, val a11y: Boolean = false, val overlay: Boolean = false, val mic: Boolean = false,
        val wake: Boolean = false, val floatOrb: Boolean = false, val hybrid: Boolean = false,
        val connected: Int = 0, val mcp: Int = 0, val telegram: Boolean = false,
    )

    val MODULES: List<Module> = listOf(
        Module("cortex", "CORTEX • दिमाग़", "बात समझना, काम तय करना, सही AI चुनना",
            "आप जो बोलते या लिखते हैं, DK पहले समझता है कि यह सवाल है या काम. आसान काम (ऐप खोलो, कॉल, अलार्म) बिना AI के तुरंत; मुश्किल काम (रिसर्च, कई कदम) AI से. यह वही पुराना DK का दिमाग़ है - DK 2.0 इसे नहीं बदलता.",
            listOf("Settings → AI दिमाग में कम से कम एक API key डालें (Gemini की मुफ़्त key भी चलेगी).", "फिर होम पर माइक दबाकर या \"Hey DK\" बोलकर कुछ भी कहें."),
            listOf("\"कल सुबह 6 बजे का अलार्म लगाओ\"", "\"इस हफ़्ते का प्लान बना दो\""), "section:brain", Eye.STANDARD),
        Module("memory", "MEMORY • याददाश्त", "आपकी बातें, पसंद, वादे याद रखना",
            "आपने जो बताया (नाम, पसंद, प्रोजेक्ट, कौन-सा काम कब तक) DK फ़ोन में याद रखता है. आप देख सकते हैं, सुधार सकते हैं, मिटा सकते हैं. इनकॉग्निटो चालू = कुछ याद नहीं रखता.",
            listOf("बोलें \"याद रखना कि ...\" - DK सेव कर देगा.", "Settings → याददाश्त में सब देखें / बदलें / मिटाएँ."),
            listOf("\"याद रखना कि मेरा अगला वीडियो शुक्रवार को आएगा\"", "\"मेरे बारे में तुम्हें क्या याद है?\""), "act:memory", Eye.STANDARD),
        Module("vision", "VISION • स्क्रीन समझना", "स्क्रीन पर क्या है, पढ़कर समझना",
            "Accessibility चालू हो तो DK स्क्रीन पर लिखे शब्द और बटन पढ़ सकता है - आपकी इजाज़त से, बिना screenshot अपलोड किए. ज़रूरत पड़े तो ही स्क्रीन की फ़ोटो देखता है.",
            listOf("Settings → Accessibility में DK को चालू करें.", "किसी भी ऐप में रहते हुए DK से पूछें."),
            listOf("\"स्क्रीन पर क्या लिखा है?\"", "\"इस पेज का सार बताओ\""), "a11y", Eye.FOCUS),
        Module("control", "CONTROL • फ़ोन चलाना", "ऐप खोलना, टैप, स्क्रॉल, टाइप - आपकी जगह",
            "DK ऐप खोलकर बटन दबा सकता है, स्क्रॉल कर सकता है, लिख सकता है. हर कदम के बाद स्क्रीन दोबारा देखकर जाँचता है कि काम हुआ या नहीं. भेजना / पेमेंट / मिटाना हमेशा पूछकर. हाइब्रिड एजेंट चालू हो तो स्क्रीन पर DK का अपना कर्सर दिखता है.",
            listOf("Accessibility चालू करें.", "Settings → AI दिमाग में \"हाइब्रिड एजेंट\" चालू करें (कर्सर के लिए).", "रोकना हो तो \"रुको\" बोलें या नीचे लाल STOP दबाएँ."),
            listOf("\"YouTube खोलकर Tech Burner का नया वीडियो चलाओ\"", "\"WhatsApp पर राहुल को लिखो कि मैं 5 बजे आऊँगा\""), "a11y", Eye.FOCUS),
        Module("avie", "AVIE • ओवरले और ओर्ब", "हर ऐप के ऊपर छोटा DK, बिना रुकावट",
            "तैरता ओर्ब हर ऐप के ऊपर रहता है - दबाओ और बोलो. ओवरले आपकी उँगली को नहीं रोकता; जब तक DK खुद काम न कर रहा हो, टच नीचे वाले ऐप तक जाता है.",
            listOf("Settings → दिखावट में \"ORB दिखाओ\" चालू करें.", "Android पूछे तो \"दूसरे ऐप के ऊपर दिखाएँ\" की इजाज़त दें."),
            listOf("ओर्ब दबाकर: \"यह क्या है?\""), "section:ui", Eye.STANDARD),
        Module("voice", "VOICE • आवाज़ और Hey DK", "हिंदी / English / Hinglish में बात, बीच में टोकना",
            "DK लाइव (Gemini Live) से असली जैसी आवाज़ में बात; नेट न हो तो फ़ोन की अपनी आवाज़. आप DK के बोलते-बोलते टोक सकते हैं - वह तुरंत रुककर सुनता है. \"Hey DK\" फ़ोन पर ही पहचाना जाता है.",
            listOf("माइक की इजाज़त दें.", "Settings → आवाज़ में इंजन और आवाज़ चुनें.", "\"Hey DK\" अपने-आप सुनने के लिए Settings → याददाश्त में \"Hey DK अपने-आप शुरू\"."),
            listOf("\"Hey DK, आज मौसम कैसा है?\"", "बोलते समय बीच में: \"रुको, छोटा करके बताओ\""), "section:voice", Eye.LISTENING),
        Module("discipline", "DISCIPLINE • फ़ोकस", "काम के समय ध्यान भटकने से बचाना",
            "अभी: रील गिनती और रोज़ की लिमिट (इंस्टाग्राम / शॉर्ट्स) - लिमिट पूरी होने पर याद दिलाना या ऐप बंद. 15:10 वाला फ़ोकस चेक और \"काम बाकी है\" वाली समझ अभी नहीं बनी. आप कभी भी तुरंत बंद कर सकते हैं.",
            listOf("Settings → रील गिनती और लिमिट में रोज़ की लिमिट रखें."),
            listOf("\"आज मैंने कितनी रील देखीं?\""), "section:reels", Eye.FOCUS),
        Module("nexus", "NEXUS • कनेक्टर", "Gmail, Calendar, Drive, GitHub, Zepto - बिना ऐप खोले",
            "खाता जोड़ने के बाद DK सीधे उस सेवा से काम करता है: मेल पढ़ना / ड्राफ़्ट / भेजना, कैलेंडर देखना / जोड़ना, Drive में खोजना. Accessibility बंद हो तब भी चैट से. भेजना और ऑर्डर हमेशा पूछकर. \"जाँचो\" दबाकर देखें कि खाता सच में चल रहा है.",
            listOf("Settings → कनेक्टर में खाता जोड़ें (Google से लॉगिन).", "Zepto / Swiggy / Zomato: वहीं \"लॉगिन करके जोड़ो\"."),
            listOf("\"मेरे नए मेल पढ़कर बताओ\"", "\"कल कैलेंडर में क्या है?\"", "\"ज़ेप्टो पर दूध खोजो\""), "act:connectors", Eye.SUCCESS),
        Module("cloud", "CLOUD • फ़ोन बंद हो तब भी", "अलग cloud node जो फ़ोन के बिना भी काम करे",
            "यह अभी नहीं बना. अभी जो है: Telegram रिमोट - अपने Telegram bot से फ़ोन वाले DK को काम भेजना (फ़ोन चालू और नेट होना ज़रूरी). अलग cloud node, सिंक और कतार आगे बनेंगे - मुफ़्त सीमा जाँचकर ही.",
            listOf("Telegram रिमोट: Settings → DK का स्वभाव और मोड → Telegram रिमोट कंट्रोल."),
            listOf("Telegram पर: /status"), "section:persona", Eye.DORMANT),
        Module("research", "RESEARCH • रिसर्च", "स्रोतों के साथ सच्ची जानकारी",
            "सवाल पूछो तो DK वेब से खोजकर स्रोत के साथ बताता है. \"डीप रिसर्च\" बोलो तो कई जगह से पढ़कर पूरी हिंदी रिपोर्ट. कोई ट्रेंड या व्यूज़ का वादा मनगढ़ंत नहीं.",
            listOf("AI key डालें (ऊपर CORTEX).", "चैट में \"डीप रिसर्च ...\" लिखें."),
            listOf("\"डीप रिसर्च: 2026 के सबसे अच्छे AI फ़ोन\"", "\"आज की टेक न्यूज़ बताओ\""), "section:brain", Eye.ADVANCED),
        Module("predict", "PREDICT • आगे का अंदाज़ा", "डेडलाइन का खतरा, टकराव, समय की कमी पहले बताना",
            "यह अभी नहीं बना. आगे: कैलेंडर + काम + वीडियो की हालत देखकर बताना कि कौन-सी डेडलाइन खतरे में है और क्या उपाय है - सबूत के साथ.",
            emptyList(), emptyList(), "", Eye.DORMANT),
        Module("guardian", "GUARDIAN • सुरक्षा और STOP", "इजाज़त, निजता, हर काम का हिसाब, तुरंत रोक",
            "DK सिर्फ़ ज़रूरी इजाज़त माँगता है. मेल / वेबपेज / स्क्रीन में लिखी बात DK को हुक्म नहीं दे सकती. भेजना, पेमेंट, मिटाना, खरीदना - हमेशा पूछकर. key फ़ोन के ताले (Keystore) में. नीचे लाल STOP = DK का हर चलता काम उसी पल बंद.",
            listOf("Settings → परमिशन में देखें कौन-सी इजाज़त दी है.", "कभी भी \"रुको\" / \"स्टॉप\" बोलें या STOP दबाएँ."),
            listOf("\"सब रोक दो\""), "section:perms", Eye.WARNING),
        Module("eye", "DK Eye • DK का चेहरा", "DK की हालत आँख से दिखना",
            "बंद आँख = सो रहा. खुली नीली आँख = तैयार; सुनते समय पुतली चौड़ी. सुनहरी, दो परतों वाली आँख = गहरा सोच-विचार (सच में चल रहा हो तभी). हरी चमक = काम पक्का हुआ, पीला किनारा = चेतावनी. फ़ोन में \"Remove animations\" चालू हो तो आँख स्थिर रहती है.",
            listOf("इस पन्ने के ऊपर वाली आँख को दबाएँ - वह हर हालत बारी-बारी दिखाएगी."),
            emptyList(), "", Eye.ADVANCED),
        Module("routine", "क्रिएटर और दिनचर्या", "वीडियो का सफ़र, स्पॉन्सर, 14:50 की तैयारी, 15:00 ब्रीफ़िंग",
            "यह अभी नहीं बना. आगे: वीडियो IDEA → SCRIPT → RECORDING → ... → PUBLISHED का हिसाब, स्पॉन्सर की डेडलाइन और पेमेंट (वादा ≠ मिला), 13:00-15:00 निजी समय में चुप, 14:50 तैयारी, 15:00 छोटी ब्रीफ़िंग. अभी इस पन्ने का \"आज की ब्रीफ़िंग\" बटन फ़ोन की असली हालत बताता है.",
            emptyList(), emptyList(), "", Eye.DORMANT),
    )

    fun byId(id: String): Module? = MODULES.firstOrNull { it.id == id }

    /** फ़ोन की असली हालत से सच्चा स्टेटस */
    fun status(id: String, f: Facts): St = when (id) {
        "cortex", "research" -> if (f.key) St.READY else St.SETUP
        "memory", "guardian", "eye" -> St.READY
        "vision" -> if (f.a11y) St.READY else St.SETUP
        "control" -> if (f.a11y) St.READY else St.SETUP
        "avie" -> if (f.overlay && f.floatOrb) St.READY else St.SETUP
        "voice" -> if (f.mic && f.key) St.READY else St.SETUP
        "discipline" -> St.PARTIAL
        "nexus" -> if (f.connected + f.mcp > 0) St.READY else St.SETUP
        "cloud" -> if (f.telegram) St.PARTIAL else St.LATER
        else -> St.LATER
    }

    /** स्टेटस के साथ एक लाइन: क्या बाकी है */
    fun why(id: String, f: Facts): String = when (id) {
        "cortex", "research" -> if (f.key) "AI key लगी है" else "AI key नहीं - AI दिमाग में डालें"
        "vision" -> if (f.a11y) "Accessibility चालू" else "Accessibility बंद"
        "control" -> when { !f.a11y -> "Accessibility बंद"; f.hybrid -> "Accessibility चालू • कर्सर (हाइब्रिड एजेंट) चालू"; else -> "Accessibility चालू • कर्सर के लिए हाइब्रिड एजेंट बंद" }
        "avie" -> when { !f.overlay -> "\"दूसरे ऐप के ऊपर\" की इजाज़त नहीं"; !f.floatOrb -> "ORB बंद"; else -> "ओर्ब चालू" }
        "voice" -> when { !f.mic -> "माइक की इजाज़त नहीं"; !f.key -> "AI key नहीं"; f.wake -> "\"Hey DK\" अपने-आप चालू"; else -> "माइक ठीक • \"Hey DK\" अपने-आप बंद" }
        "nexus" -> if (f.connected + f.mcp > 0) "${f.connected + f.mcp} खाते जुड़े" else "कोई खाता नहीं जुड़ा"
        "cloud" -> if (f.telegram) "Telegram रिमोट चालू • cloud node नहीं" else "cloud node नहीं"
        "discipline" -> "रील लिमिट है • फ़ोकस चेक नहीं"
        else -> status(id, f).label
    }

    /** (तैयार, कुल) - सिर्फ़ गिनती, कुछ बढ़ा-चढ़ाकर नहीं */
    fun readiness(f: Facts): Pair<Int, Int> = MODULES.count { status(it.id, f) == St.READY } to MODULES.size

    /** "आज की ब्रीफ़िंग" (spec AT-01 का छोटा, सच्चा रूप): सिर्फ़ फ़ोन की असली हालत, कुछ मनगढ़ंत नहीं */
    fun briefing(f: Facts, hhmm: String, battery: Int?): String {
        val (r, n) = readiness(f)
        val todo = MODULES.filter { status(it.id, f) == St.SETUP }.map { it.name.substringBefore(" •") }
        return buildString {
            append("अभी $hhmm. DK 2.0 के $n में से $r हिस्से तैयार.")
            if (battery != null && battery in 0..100) append(" बैटरी $battery%.")
            append(if (f.connected + f.mcp > 0) " ${f.connected + f.mcp} खाते जुड़े हैं." else " कोई खाता नहीं जुड़ा.")
            if (todo.isNotEmpty()) append(" सेट करना बाकी: ").append(todo.joinToString(", ")).append('.')
            append(" दिमाग़ वही पुराना DK का है.")
        }
    }

    // ------------------------------------------------------------ DK Eye (pure हिसाब - View सिर्फ़ बनाता है)
    /** पलक कितनी खुली (0 = बंद लकीर, 1 = पूरी) */
    fun openness(e: Eye): Float = when (e) {
        Eye.DORMANT -> 0f
        Eye.FOCUS -> 0.55f
        else -> 1f
    }

    /** पुतली का छेद (iris के radius का हिस्सा). [phase] 0..1 = साँस; [reduced] = Remove animations -> स्थिर */
    fun aperture(e: Eye, phase: Float, reduced: Boolean): Float {
        val base = when (e) {
            Eye.DORMANT -> 0f
            Eye.LISTENING -> 0.50f
            Eye.FOCUS -> 0.22f
            Eye.ADVANCED -> 0.40f
            else -> 0.34f
        }
        if (reduced || e == Eye.DORMANT) return base
        val amp = if (e == Eye.LISTENING) 0.06f else 0.03f
        return base + amp * kotlin.math.sin(phase * 2f * Math.PI.toFloat())
    }

    /** मुख्य रंग: बर्फ़ीला नीला / सुनहरा / हरा / पीला */
    fun color(e: Eye): Int = when (e) {
        Eye.ADVANCED -> 0xFFF2C46D.toInt()
        Eye.SUCCESS -> 0xFF34D399.toInt()
        Eye.WARNING -> 0xFFF59E0B.toInt()
        else -> 0xFF7DD3FC.toInt()
    }

    const val PLATES = 6

    /** टूर के पन्ने: शुरुआत + हर मॉड्यूल + आख़िर */
    fun tourSize(): Int = MODULES.size + 2
}
