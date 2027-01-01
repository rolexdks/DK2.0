package com.dk.assistant.agentic

/**
 * 1 जनवरी 2027 (मालिक: "ब्लिंकिट खोलो, रेड बुल ऐड करो - हो गया. उसी टाइम बोला डाइट कोक सर्च करके ऐड करो - नहीं कर पाया /
 * 'हो गया' बोला पर किया नहीं"). उसी खुले ऐप में अगला सामान: ऐप बंद-चालू नहीं, होम नहीं; उसी पेज का खोज-बॉक्स,
 * न दिखे तो ऐप के अंदर ही पीछे (BACK) जाकर खोज-बॉक्स. pure - JVM test (SameAppJan01Test).
 */
object SameApp {
    /** खोज-बॉक्स ढूँढने के लिए ऐप के अंदर ज़्यादा से ज़्यादा इतनी बार पीछे */
    const val BACK_MAX = 3

    /** ये क्रियाएँ ऐप छोड़ देती हैं / बंद करती हैं */
    private val LEAVE = setOf("home", "close_app", "recents", "close_all_apps", "kill_app", "force_stop")

    /** pure: उसी ऐप में काम चलते यह क्रिया ऐप छोड़ेगी? */
    fun leaves(type: String): Boolean = type.trim().lowercase() in LEAVE

    /** pure: रोकी गई क्रिया का नतीजा (AI को - वह दोबारा न करे) */
    fun blocked(type: String, pkg: String): String =
        "ERROR SAME_APP: \"$type\" रोका - ऐप ($pkg) पहले से खुला है, उसे बंद / छोड़ना नहीं. इसी ऐप में रहो: पेज पर खोज-बॉक्स दबाओ, " +
            "न दिखे तो \"back\" (ऐप के अंदर पीछे) करके खोज-बॉक्स ढूँढो, फिर नया सामान लिखो."

    /** AI के लिए नोट (ऐप पहले से खुला) */
    fun note(pkg: String): String =
        "\nSTAY IN THIS APP ($pkg is already open): never press home, never close or reopen the app, never open recents. " +
            "If this page has no search box (e.g. a product page), press \"back\" (inside the app, up to $BACK_MAX times) until the search box shows, " +
            "then tap it, clear old text, type only the new item, tap ADD on the right product and check the cart count went up. " +
            "Say done only after you see it in the cart."

    private val FIX = Regex("(?i)(नहीं|नही|मत |\\bcancel\\b|रहने दो|हटा|remove|\\bnot\\b|\\bstop\\b|रुको)")

    /**
     * pure: पिछला काम (कार्ट / खरीद) अभी चल रहा है और नई बात भी सामान जोड़ने की = पिछला पूरा होने दो (काटो मत),
     * भले "भी" न बोला हो ("एक डाइट कोक सर्च करके ऐड कर दो"). "नहीं / मत / हटाओ" = सुधार, तब पुराना नियम (काटो).
     */
    fun moreItem(prevCart: Boolean, newCart: Boolean, cmd: String): Boolean = prevCart && newCart && !FIX.containsMatchIn(cmd)
}
