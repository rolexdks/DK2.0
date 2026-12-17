package com.dk.assistant.biz

/**
 * 17 दिसंबर 2026 (मालिक का MASTER PROMPT, Module 5): छोटे बिज़नेस का हिसाब - सिर्फ़ फ़ैसले (Android नहीं) = JVM test.
 * सब मुफ़्त, फ़ोन के अंदर (SQLite) - कोई सर्वर / paid telephony नहीं.
 */
object BizRules {
    data class Payment(val customer: String, val amount: Long, val udhaar: Boolean)
    data class QueueItem(val name: String, val phone: String)

    /** हर ग्राहक का बाकी उधार (उधार - जमा), सिर्फ़ > 0 वाले, बड़ा पहले */
    fun udhaarBalance(pays: List<Payment>): List<Pair<String, Long>> =
        pays.groupBy { it.customer.trim().lowercase() }.map { (_, l) ->
            l.first().customer.trim() to l.sumOf { if (it.udhaar) it.amount else -it.amount }
        }.filter { it.second > 0 }.sortedByDescending { it.second }

    /** नंबर साफ़: + और अंक; 10 अंक = भारत (+91 नहीं जोड़ते - डायलर खुद समझता है) */
    fun cleanPhone(s: String): String? {
        val t = s.trim().let { if (it.startsWith("+")) "+" + it.drop(1).filter(Char::isDigit) else it.filter(Char::isDigit) }
        return t.takeIf { it.count(Char::isDigit) in 6..15 }
    }

    /** WhatsApp के लिए देश-कोड वाला नंबर (10 अंक = 91 जोड़ो) */
    fun waNumber(s: String): String? {
        val d = cleanPhone(s)?.filter(Char::isDigit) ?: return null
        return when { d.length == 10 -> "91$d"; d.length == 11 && d.startsWith("0") -> "91" + d.drop(1); else -> d }
    }

    private val PHONE_HEAD = Regex("(?i)phone|mobile|mob|number|contact|नंबर|मोबाइल|फ़ोन|फोन")
    private val NAME_HEAD = Regex("(?i)name|customer|client|नाम|ग्राहक")

    /**
     * Excel / CSV की पंक्तियाँ -> कॉल कतार. पहली पंक्ति header हो (Name / Mobile) तो उससे कॉलम; नहीं तो जिस कॉलम में नंबर दिखे.
     * दोहराए नंबर एक बार. ज़्यादा से ज़्यादा [max].
     */
    fun queueFrom(rows: List<List<String>>, max: Int = 500): List<QueueItem> {
        if (rows.isEmpty()) return emptyList()
        val head = rows.first()
        var pc = head.indexOfFirst { PHONE_HEAD.containsMatchIn(it) }
        var nc = head.indexOfFirst { NAME_HEAD.containsMatchIn(it) && !PHONE_HEAD.containsMatchIn(it) }
        val hasHead = pc >= 0
        val data = if (hasHead) rows.drop(1) else rows
        if (pc < 0) pc = (0 until (data.maxOfOrNull { it.size } ?: 0)).maxByOrNull { c -> data.count { cleanPhone(it.getOrElse(c) { "" }) != null } } ?: 0
        if (nc < 0) nc = (0 until (data.maxOfOrNull { it.size } ?: 0)).firstOrNull { c -> c != pc && data.any { r -> r.getOrElse(c) { "" }.any(Char::isLetter) } } ?: -1
        val seen = HashSet<String>()
        return data.mapNotNull { r ->
            val p = cleanPhone(r.getOrElse(pc) { "" }) ?: return@mapNotNull null
            if (!seen.add(p.filter(Char::isDigit).takeLast(10))) return@mapNotNull null
            QueueItem(r.getOrElse(nc) { "" }.trim().ifBlank { p }, p)
        }.take(max)
    }

    /** "HH:mm" -> आज/कल का समय (ms); गलत = null */
    fun atTime(now: Long, hhmm: String, tz: java.util.TimeZone = java.util.TimeZone.getDefault()): Long? {
        val m = Regex("^(\\d{1,2}):(\\d{2})$").find(hhmm.trim()) ?: return null
        val h = m.groupValues[1].toInt(); val mi = m.groupValues[2].toInt()
        if (h > 23 || mi > 59) return null
        val cal = java.util.Calendar.getInstance(tz).apply { timeInMillis = now; set(java.util.Calendar.HOUR_OF_DAY, h); set(java.util.Calendar.MINUTE, mi); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
        if (cal.timeInMillis <= now) cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    fun rupees(v: Long): String {
        val s = kotlin.math.abs(v).toString()
        val out = if (s.length <= 3) s else {
            val last3 = s.takeLast(3); var rest = s.dropLast(3); val parts = ArrayList<String>()
            while (rest.length > 2) { parts.add(0, rest.takeLast(2)); rest = rest.dropLast(2) }
            if (rest.isNotEmpty()) parts.add(0, rest)
            parts.joinToString(",") + "," + last3
        }
        return (if (v < 0) "-₹" else "₹") + out
    }

    fun followUpText(name: String, owner: String): String =
        "नमस्ते ${name.ifBlank { "जी" }}, $owner की तरफ़ से याद दिला रहे हैं। कोई सवाल हो तो इसी नंबर पर बताइए। धन्यवाद 🙏"

    fun summary(callsIn: Int, callsOut: Int, leads: Int, customers: Int, orders: Int, udhaarTotal: Long, received: Long): String =
        "कॉल: आए $callsIn • गए $callsOut\nलीड: $leads • ग्राहक: $customers • ऑर्डर/बुकिंग: $orders\n" +
            "मिला: ${rupees(received)} • बाकी उधार: ${rupees(udhaarTotal)}"
}
