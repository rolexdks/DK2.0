package com.dk.assistant.agentic

/**
 * 1 जनवरी 2027 (issue #811, मालिक): Blinkit में "Monster Ultra Zero Sugar Drink is availa..." पर 7 बार वही टैप - स्क्रीन नहीं बदली,
 * फिर भी AI वही दोहराता रहा. जड़: [com.dk.assistant.auto.AutoSafety.Stuck] में "वही कदम" की सीमा Int.MAX_VALUE, और टैप "सफल" लौटता है
 * (असफल गिनती नहीं बढ़ती). अब: वही चीज़ पर वही टैप, स्क्रीन जस की तस = [MAX] बार के बाद रोको, AI को दूसरा तरीका बताओ. pure - JVM test.
 */
class RepeatTap {
    private var lastKey = ""
    private var lastScreen = 0
    private var n = 0

    /** true = यह टैप रोको (वही चीज़, वही स्क्रीन, [MAX] बार हो चुका). [key] खाली = गिनती नहीं */
    fun block(key: String, screenHash: Int): Boolean {
        if (key.isBlank()) { reset(); return false }
        n = if (key == lastKey && screenHash == lastScreen) n + 1 else 1
        lastKey = key; lastScreen = screenHash
        return n > MAX
    }

    fun reset() { lastKey = ""; lastScreen = 0; n = 0 }

    companion object {
        const val MAX = 2
        private val TAPS = setOf("click", "tap", "long_click", "click_text")

        /** pure: टैप की पहचान (किस्म + उस चीज़ का लिखा, नहीं तो x,y लगभग). टैप नहीं = "" */
        fun key(type: String, label: String, x: Double, y: Double): String {
            if (type !in TAPS) return ""
            val l = label.trim().lowercase().take(60)
            return if (l.isNotBlank()) "$type|$l" else if (!x.isNaN() && !y.isNaN()) "$type|${(x / 40).toInt()},${(y / 40).toInt()}" else ""
        }

        fun blocked(label: String): String =
            "ERROR REPEAT_TAP: \"${label.take(40)}\" पर ${MAX} बार टैप हो चुका, स्क्रीन नहीं बदली - यही टैप फिर नहीं. " +
                "इस चीज़ का ADD / + बटन दबाओ, या back करके खोज-बॉक्स से दोबारा ढूँढो, या मालिक को सच बताओ."
    }
}
