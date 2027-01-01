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

    // issue #808/#811: फ़ोन "ऐड कर दो" को अक्सर "ड कर दो" लिखता है ("कार्ड में ड कर दो")
    /** सामान जोड़ने वाला शब्द ("ऐड कर दो", "डाल दो", "जोड़ दो", "add", "मंगा दो") */
    private val ADD = Regex("(?i)(ऐड|एड कर|(?:^|\\s)ड कर|\\badd\\b|डाल|जोड़|जोड|मंगा|मँगा|मंगवा|मँगवा|\\bdaal|\\bdal do|\\bjod|\\bmanga)")
    private val ASKING = Regex("(?i)(कैसे|kaise|\\bhow\\b|क्यों|\\bwhy\\b|\\?)")

    /**
     * 1 जनवरी 2027 (मालिक: "उसी ऐप में रह के बोला 'एक रेड बुल भी ऐड कर दो' - DK बोला 'सीधे ऐप में डालने का सिस्टम नहीं'"):
     * ऐप / कार्ट का नाम लिए बिना सामान जोड़ने की बात? (जड़: "ऐड" फ़ोन-काम वाले शब्दों में नहीं था = बातचीत वाला AI जवाब देता था). pure
     */
    fun addItem(cmd: String): Boolean = ADD.containsMatchIn(cmd) && !FIX.containsMatchIn(cmd) && !ASKING.containsMatchIn(cmd)

    private val TAIL = Regex("(?i)\\s+(भी|bhi|also|too)$")
    private val LEAD = Regex("(?i)^(एक|1|one|a|an|ek)\\s+")

    /** pure: खुले ऐप के लिए साफ़ कार्ट वाला काम ("रेड बुल सर्च करके उसे भी कार्ट में ऐड कर दो"). [item] = साफ़ खोज-शब्द (खाली = पूरी बात) */
    fun cartGoal(cmd: String, item: String): String {
        val it = TAIL.replace(LEAD.replace(item.trim(), ""), "").trim()
        return if (it.isNotBlank()) "$it सर्च करके उसे भी कार्ट में ऐड कर दो" else "${cmd.trim()} - उसे भी कार्ट में ऐड कर दो"
    }
}
