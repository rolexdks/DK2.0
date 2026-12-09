package com.dk.assistant.connect

/**
 * 9 दिसंबर 2026 (मालिक): "DK को कनेक्टर जोड़ने की पूरी गाइड पता हो - यूज़र पूछे 'कनेक्टर नहीं जुड़ रहा' या 'यह चेतावनी आ रही है'
 * तो DK आसान हिंदी में कदम-दर-कदम बताए".
 *  - [GUIDE]: पूरी गाइड - DK लाइव में `dk_features` tool के जवाब में ([com.dk.assistant.LiveConnect.features]),
 *    लिखी चैट में तभी जब सवाल कनेक्टर जोड़ने / Google की चेतावनी / एरर के बारे में हो ([forQuestion], [com.dk.assistant.DkSelf.forQuestion] से).
 *  - हर prompt में कुछ नहीं जोड़ा (Live के छोटे निर्देश पहले से हद के पास हैं).
 * Android import नहीं -> JVM test.
 */
object ConnectorHelp {
    const val GUIDE = "CONNECTOR HELP (Gmail, Google Drive, YouTube, Calendar, Contacts, Tasks, Sheets/Docs - connecting and fixing; answer from this):\n" +
        "HOW TO ANSWER: always very simple Hindi, short numbered steps (1, 2, 3). First match the exact warning / error the user tells " +
        "or reads out, and give only the fix for that. Never ask him for his password or a code.\n" +
        "कनेक्टर कहाँ: Settings → कनेक्टर → सूची में Gmail / Drive / YouTube वग़ैरह पर + दबाओ (या उसे खोलकर \"खाता जोड़ो\").\n" +
        "1. \"Google hasn't verified this app\" (Google ने इस ऐप की जाँच नहीं की): इसका मतलब ऐप ख़राब नहीं है - बस Google की जाँच अभी बाकी है. " +
        "DKAI आपका अपना भरोसेमंद ऐप है, इसलिए आगे बढ़ सकते हैं.\n" +
        "2. आगे कैसे बढ़ें: (1) उसी स्क्रीन पर \"Advanced\" दबाओ (या नीचे लाल डिब्बे में देखो). (2) \"Go to DKAI (unsafe)\" पर टैप करो. " +
        "(3) जो अनुमतियाँ चाहिए उन पर टिक लगाओ (जैसे \"View your YouTube account\"). (4) Continue / Allow दबाओ.\n" +
        "3. अलग-अलग ईमेल से जोड़ना: कनेक्टर पर टैप करते ही खाता चुनने की स्क्रीन आती है (फ़ोन के सारे Google खाते). " +
        "दूसरा ईमेल चाहिए तो वहाँ \"Add another account\" / \"खाता जोड़ें\" से जोड़कर उसे चुनो. हर कनेक्टर अलग ईमेल से जुड़ सकता है " +
        "(जैसे Drive एक ईमेल से, YouTube दूसरे से, Gmail तीसरे से). कनेक्टर की स्क्रीन पर लिखा रहता है कि वह किस ईमेल से जुड़ा है.\n" +
        "4. अकाउंट बदलना: Settings → कनेक्टर → वह कनेक्टर खोलो → \"अकाउंट बदलो\" दबाकर नया खाता चुनो. या \"डिस्कनेक्ट\" करके फिर से + दबाकर जोड़ो. " +
        "एक कनेक्टर बदलने / हटाने से बाकी कनेक्टर पर असर नहीं पड़ता.\n" +
        "5. आम गड़बड़ियाँ और हल:\n" +
        "- \"Access blocked\" आए: ऐप के डेवलपर से अपना ईमेल अनुमति-सूची (test users) में जुड़वाओ, या दूसरा ईमेल आज़माओ.\n" +
        "- जुड़ने के बाद डेटा न दिखे: पक्का करो कि सारी ज़रूरी अनुमतियों पर टिक लगा था. नहीं लगा था तो डिस्कनेक्ट करके दोबारा जोड़ो और सब पर टिक लगाओ. " +
        "फिर कनेक्टर की स्क्रीन पर \"जाँचो\" दबाकर देख लो.\n" +
        "- कुछ दिन बाद लॉगिन बंद हो जाए: कनेक्टर दोबारा जोड़ो (\"अकाउंट बदलो\" से वही ईमेल फिर चुन लो).\n" +
        "- \"unsafe\" वाला लिंक न दिखे: स्क्रीन को नीचे स्क्रॉल करो, या पहले \"Advanced\" दबाओ.\n" +
        "- खाता चुनने की स्क्रीन में दूसरा ईमेल न दिखे: वहीं \"Add another account\" से जोड़ो (या फ़ोन की Settings → Accounts में Google खाता जोड़ो).\n" +
        "6. सुरक्षा की सलाह (हर बार छोटी-सी लाइन में दो): सिर्फ़ वही अनुमतियाँ चुनो जो काम के लिए चाहिए, और जब ज़रूरत न रहे तो " +
        "कनेक्टर डिस्कनेक्ट कर दो (पूरी तरह हटाना: myaccount.google.com/permissions)."

    /** अपने-आप में कनेक्टर / Google की OAuth स्क्रीन वाले शब्द */
    private val ASK = listOf(
        "कनेक्टर", "connector",
        "hasn't verified", "has not verified", "not verified", "unverified", "जाँच नहीं की", "जांच नहीं की", "वेरिफाई नहीं",
        "unsafe", "अनसेफ", "go to dkai", "access blocked", "एक्सेस ब्लॉक", "additional access", "wants access", "wants additional",
        "add another account",
    )
    /** Google की सेवा + जोड़ने / अनुमति / एरर वाला शब्द साथ हों तभी (Wi-Fi "कनेक्ट करो" या "मेल पढ़ो" जैसे काम पर नहीं) */
    private val SERVICE = listOf("gmail", "जीमेल", "drive", "ड्राइव", "youtube", "यूट्यूब", "google", "गूगल", "calendar", "कैलेंडर",
        "contacts", "sheets", "docs")
    private val TROUBLE = listOf("कनेक्ट", "connect", "जुड़", "जोड़", "जुड", "जोड", "लॉगिन", "login", "sign in", "अनुमति", "permission",
        "इजाज़त", "इजाजत", "चेतावनी", "warning", "एरर", "error", "दिक्कत", "problem", "प्रॉब्लम", "ब्लॉक", "blocked", "advanced", "एडवांस",
        "अकाउंट", "account", "ईमेल", "email", "खाता", "खाते")

    /** सवाल कनेक्टर जोड़ने / Google की स्क्रीन / चेतावनी / एरर के बारे में है? (सिर्फ़ "मेरे मेल पढ़ो" जैसा काम = नहीं) */
    fun asks(q: String): Boolean {
        val t = q.lowercase()
        if (t.isBlank()) return false
        if (ASK.any { t.contains(it) }) return true
        return SERVICE.any { t.contains(it) } && TROUBLE.any { t.contains(it) }
    }

    /** लिखी चैट के prompt में जोड़ने को: कनेक्टर की मदद का सवाल = पूरी गाइड, वरना कुछ नहीं */
    fun forQuestion(q: String): String = if (asks(q)) "\n" + GUIDE else ""
}
