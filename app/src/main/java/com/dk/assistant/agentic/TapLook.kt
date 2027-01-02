package com.dk.assistant.agentic

/**
 * 2 जनवरी 2027 (मालिक: "ब्राउज़र में या कहीं भी बोलूँ 'Login with Google पर टैप करो' - तो बोलता है मुझे नहीं दिख रहा.
 * उसी टाइम स्क्रीनशॉट लेकर खुद देखे कि बटन कहाँ है और तुरंत टैप करे. पूरा काम एक बार में बोलूँ (Chrome, ST Pro, Login with Google,
 * यह ईमेल) तो स्टेप बाय स्टेप देखकर कर दे").
 * जड़: "X पर टैप करो" = [com.dk.assistant.OfflineExec] का सीधा रास्ता - सिर्फ़ accessibility के लिखे text में ढूँढता; वेबसाइट / Chrome
 * में बटन अक्सर वहाँ नहीं = "स्क्रीन पर X नहीं दिखा" (STEP_FAILED, आख़िरी). अब: वहाँ न मिले = [NOT_IN_TREE] (आख़िरी नहीं) -> एजेंट,
 * जो पहले ही कदम पर screenshot देखकर x,y पर टैप करता है. pure - JVM test.
 */
object TapLook {
    const val NOT_IN_TREE = "ERROR_TAP_LOOK:"

    private val TAP = Regex("(?i)(टैप|\\btap\\b|क्लिक|click|दबा|प्रेस|\\bpress\\b)")
    private val LOGIN = Regex("(?i)(लॉगिन|लॉग इन|login|log in|sign in|साइन इन)")
    private val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

    /** मालिक ने किसी चीज़ पर टैप / क्लिक / दबाने को कहा = पहले ही कदम पर screenshot */
    fun wants(goal: String): Boolean = TAP.containsMatchIn(goal)

    fun notInTree(text: String): String =
        "$NOT_IN_TREE \"$text\" is not in the screen text list - look at a SCREENSHOT, find it and tap it by x,y"

    /** एजेंट के लिए नोट (टैप / लॉगिन वाले काम पर) */
    fun note(goal: String): String {
        val sb = StringBuilder()
        if (wants(goal)) sb.append("\nTAP RULE: the owner asked to tap something. DK takes a SCREENSHOT - find that button / link / text in the picture ")
            .append("yourself and tap it by x,y at once. Never say you cannot see it or ask him where it is; scroll and look again if needed.")
        if (LOGIN.containsMatchIn(goal)) {
            val mail = EMAIL.find(goal)?.value
            sb.append("\nLOGIN RULE: do the login step by step, checking the screen after each step (app/site open -> login button -> ")
                .append("'Continue/Sign in with Google' -> account). ")
            sb.append(if (mail != null) "In Google's account chooser tap exactly the account \"$mail\"; if it is not listed, tap 'Use another account' and type it."
                else "In Google's account chooser tap the account the owner named; if he named none, ask him which email.")
            sb.append(" Never type or say a password the owner did not give.")
        }
        return sb.toString()
    }
}
