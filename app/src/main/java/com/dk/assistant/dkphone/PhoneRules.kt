package com.dk.assistant.dkphone

/**
 * DK फ़ोन - शुद्ध नियम (8 दिसंबर 2026, मालिक)। Android के बिना चलते हैं, इसलिए JVM test में जाँचे जाते हैं।
 * DK फ़ोन किसी दूसरी सेवा पर निर्भर नहीं है - सिर्फ़ Telecom / SMS / Role के आधिकारिक API.
 */
object PhoneRules {
    /** इमरजेंसी नंबर - इन्हें कभी ब्लॉक नहीं किया जाता (कॉल हो या SMS) */
    val EMERGENCY = setOf(
        "112", "100", "101", "102", "108", "1091", "1098", "181", "1930", "1070", "1078",
        "14567", "911", "999", "110", "119", "118", "1033", "139", "1073",
    )

    fun digits(n: String?): String = (n ?: "").filter { it.isDigit() }

    /** तुलना के लिए चाबी: आख़िरी 10 अंक (+91 / 0 हटे), छोटे नंबर जस-के-तस */
    fun key(n: String?): String {
        val d = digits(n)
        return if (d.length > 10) d.takeLast(10) else d
    }

    fun isEmergency(n: String?): Boolean {
        val d = digits(n)
        if (d.isEmpty()) return false
        return d in EMERGENCY || (d.startsWith("91") && d.removePrefix("91") in EMERGENCY && d.length <= 7)
    }

    /** भारत में 140-सीरीज़ = टेलीमार्केटिंग */
    fun isTelemarketing(n: String?): Boolean {
        val k = key(n)
        return k.length == 10 && k.startsWith("140")
    }

    fun samePhone(a: String?, b: String?): Boolean {
        val x = key(a); val y = key(b)
        return x.isNotEmpty() && x == y
    }

    /** नाम के पहले अक्षर (गोल फ़ोटो न हो तब) */
    fun initials(name: String?, number: String? = null): String {
        val parts = (name ?: "").trim().split(Regex("\\s+")).filter { it.isNotEmpty() && it[0].isLetter() }
        if (parts.isEmpty()) {
            val d = digits(number)
            return if (d.isEmpty()) "#" else d.takeLast(2)
        }
        val a = parts[0].first().toString()
        val b = if (parts.size > 1) parts.last().first().toString() else ""
        return (a + b).uppercase()
    }

    /** 0:05, 12:34, 1:02:03 */
    fun duration(sec: Long): String {
        val s = if (sec < 0) 0 else sec
        val h = s / 3600; val m = (s % 3600) / 60; val r = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%d:%02d".format(m, r)
    }

    /** कॉल-लॉग की अवधि (छोटा रूप): 45s, 3m 05s, 1h 02m */
    fun shortDuration(sec: Long): String {
        if (sec <= 0) return ""
        val h = sec / 3600; val m = (sec % 3600) / 60; val r = sec % 60
        return when {
            h > 0 -> "${h}h %02dm".format(m)
            m > 0 -> "${m}m %02ds".format(r)
            else -> "${r}s"
        }
    }

    /** डायलर की-पैड से T9 मिलान (2=abc...) */
    private val T9 = mapOf(
        'a' to '2', 'b' to '2', 'c' to '2', 'd' to '3', 'e' to '3', 'f' to '3', 'g' to '4', 'h' to '4', 'i' to '4',
        'j' to '5', 'k' to '5', 'l' to '5', 'm' to '6', 'n' to '6', 'o' to '6', 'p' to '7', 'q' to '7', 'r' to '7',
        's' to '7', 't' to '8', 'u' to '8', 'v' to '8', 'w' to '9', 'x' to '9', 'y' to '9', 'z' to '9',
    )

    fun t9(name: String): String = name.lowercase().mapNotNull { T9[it] ?: if (it.isDigit()) it else null }.joinToString("")

    /** खोज: नाम का हिस्सा, नंबर का हिस्सा, या की-पैड अंकों से T9 */
    fun matches(query: String, name: String?, number: String?): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        val nm = name ?: ""
        if (nm.contains(q, ignoreCase = true)) return true
        val qd = digits(q)
        if (qd.isNotEmpty() && qd.length == q.replace(" ", "").replace("+", "").length) {
            if (digits(number).contains(qd)) return true
            if (qd.length >= 2 && t9(nm).contains(qd)) return true
        }
        return false
    }
}
