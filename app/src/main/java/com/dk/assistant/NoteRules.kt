package com.dk.assistant

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * 7 दिसंबर 2026 (मालिक: "DK के अंदर नोटबुक हो - हिसाब बोलता जाऊँ, नोट करते जाओ, आख़िर में कितना हुआ बताओ;
 * सामान की लिस्ट; इतने बजे / इस तारीख़ को क्या बोला था खोजो; दिखाओ / WhatsApp पर भेजो").
 * Pure नियम: रकम निकालना, कुल जोड़ (AI नहीं - पक्का गणित), खोज, दिखाने / भेजने का लिखा. DB = [NoteDb], काम = [Notebook].
 */
object NoteRules {
    data class Note(val id: Long, val book: String, val text: String, val amount: Double?, val at: Long)

    const val DEFAULT_BOOK = "नोटबुक"
    const val HISAB = "हिसाब"
    const val SHOPPING = "सामान की लिस्ट"
    const val MAX_SHOW = 40

    /** मालिक के शब्द -> किताब का नाम ("हिसाब", "सामान की लिस्ट", या उसका दिया नाम) */
    fun book(raw: String?): String {
        val s = raw.orEmpty().trim()
        val l = s.lowercase(Locale.ROOT)
        return when {
            s.isBlank() || l == "notebook" || l == "notes" || s == "नोट" || s == "नोट्स" -> DEFAULT_BOOK
            l.contains("hisab") || l.contains("hisaab") || s.contains("हिसाब") || l == "accounts" || l == "account" -> HISAB
            l.contains("shopping") || l.contains("grocery") || s.contains("सामान") || s.contains("राशन") -> SHOPPING
            else -> s.take(40)
        }
    }

    /**
     * लाइन से रकम: "चावल 250 रुपये" -> 250, "₹1,250.50" -> 1250.5, "दूध 2 लीटर 60" -> 60 (रुपये के पास वाली,
     * नहीं तो आख़िरी संख्या). "घटाओ / माइनस / वापस मिले" = घटाना (minus). कोई संख्या नहीं = null.
     */
    fun amountIn(text: String, moneyOnly: Boolean = false): Double? {
        val s = ReminderRules.digits(text).replace(Regex("""(?<=\d),(?=\d)"""), "")
        val nums = Regex("""-?\d+(?:\.\d+)?""").findAll(s).toList()
        if (nums.isEmpty()) return null
        val money = Regex("""(?:₹|rs\.?|inr)\s*(-?\d+(?:\.\d+)?)|(-?\d+(?:\.\d+)?)\s*(?:₹|रुपये|रुपए|रुपया|रूपए|रूपये|rs|rupees?|/-)""", RegexOption.IGNORE_CASE).find(s)
        if (money == null && moneyOnly) return null
        val v = (money?.let { m -> (m.groupValues[1].ifBlank { m.groupValues[2] }) } ?: nums.last().value).toDoubleOrNull() ?: return null
        return if (minus(text) && v > 0) -v else v
    }

    /** हिसाब में हर संख्या रकम; बाकी (सामान की लिस्ट: "आटा 10 किलो") में सिर्फ़ रुपये / ₹ वाली */
    fun amountFor(book: String, text: String): Double? = amountIn(text, moneyOnly = book != HISAB)

    fun minus(text: String): Boolean {
        val l = text.lowercase(Locale.ROOT)
        return listOf("घटा", "माइनस", "minus", "वापस मिल", "कम कर", "subtract").any { l.contains(it) }
    }

    /** Indian तरीके से: 125000 -> "1,25,000"; दशमलव हो तो दो अंक */
    fun money(v: Double): String {
        val neg = v < 0
        val a = abs(v)
        val whole = a.toLong()
        val paise = ((a - whole) * 100).roundToLong()
        val digits = whole.toString()
        val grouped = if (digits.length <= 3) digits else {
            val head = digits.dropLast(3); val tail = digits.takeLast(3)
            head.reversed().chunked(2).joinToString(",").reversed() + "," + tail
        }
        val p = if (paise > 0) "." + paise.toString().padStart(2, '0') else ""
        return (if (neg) "-" else "") + grouped + p
    }

    data class Total(val sum: Double, val withAmount: Int, val all: Int)

    fun total(notes: List<Note>): Total = Total(notes.mapNotNull { it.amount }.sum(), notes.count { it.amount != null }, notes.size)

    fun totalText(book: String, notes: List<Note>): String {
        if (notes.isEmpty()) return "\"$book\" में अभी कुछ नोट नहीं है।"
        val t = total(notes)
        if (t.withAmount == 0) return "\"$book\" में ${t.all} चीज़ें नोट हैं, पर किसी में रकम नहीं है।"
        return "\"$book\" का कुल हिसाब: ${money(t.sum)} रुपये (${t.withAmount} एंट्री जोड़कर)।"
    }

    fun time(at: Long): String = SimpleDateFormat("d MMM, h:mm a", Locale("hi", "IN")).format(Date(at))

    fun line(i: Int, n: Note, withTime: Boolean): String =
        "${i + 1}) ${n.text}" + (if (withTime) "  [${time(n.at)}]" else "")

    /** दिखाने / सुनाने का लिखा (आख़िर में कुल, अगर रकम हो) */
    fun listText(book: String, notes: List<Note>, withTime: Boolean = false): String {
        if (notes.isEmpty()) return "\"$book\" में अभी कुछ नोट नहीं है।"
        val shown = notes.takeLast(MAX_SHOW)
        val more = if (notes.size > shown.size) "(पहले की ${notes.size - shown.size} एंट्री और हैं)\n" else ""
        val t = total(notes)
        val sum = if (t.withAmount > 0) "\nकुल: ${money(t.sum)} रुपये" else ""
        return "$book (${notes.size}):\n$more" + shown.mapIndexed { i, n -> line(i + notes.size - shown.size, n, withTime) }.joinToString("\n") + sum
    }

    /** WhatsApp / शेयर के लिए साफ़ लिखा */
    fun shareText(book: String, notes: List<Note>): String = "DK नोटबुक - " + listText(book, notes, withTime = false)

    /**
     * खोज: शब्द (query) और/या तारीख़ (date: "आज", "कल", "2026-12-07") और/या घंटा (hour 0-23, "शाम 5 बजे").
     * "कल" खोज में = बीता हुआ कल (आगे वाला नहीं).
     */
    fun find(notes: List<Note>, query: String?, date: String?, hour: Int?, now: Long): List<Note> {
        val q = query.orEmpty().trim().lowercase(Locale.ROOT)
        val day = date?.trim()?.takeIf { it.isNotBlank() }?.let { pastDay(it, now) }
        return notes.filter { n ->
            (q.isBlank() || n.text.lowercase(Locale.ROOT).contains(q) || n.book.lowercase(Locale.ROOT).contains(q) ||
                q.split(' ').filter { it.length > 2 }.let { w -> w.isNotEmpty() && w.all { n.text.lowercase(Locale.ROOT).contains(it) } }) &&
                (day == null || ReminderRules.dayKey(n.at) == day) &&
                (hour == null || java.util.Calendar.getInstance().apply { timeInMillis = n.at }.get(java.util.Calendar.HOUR_OF_DAY) == hour)
        }
    }

    /** खोज वाली तारीख़ -> dayKey ("कल" = बीता कल; साल नहीं दिया = इस साल, आगे की हो तो पिछले साल) */
    fun pastDay(date: String, now: Long): Int? {
        val s = date.trim()
        if (s == "कल" || s.lowercase(Locale.ROOT).contains("yesterday")) return ReminderRules.dayKey(now - 24L * 3_600_000L)
        if (s.contains("परसों")) return ReminderRules.dayKey(now - 48L * 3_600_000L)
        val d = ReminderRules.dateOf(s, now) ?: return null
        val nowCal = java.util.Calendar.getInstance().apply { timeInMillis = now }
        var y = if (d.y > 0) d.y else nowCal.get(java.util.Calendar.YEAR)
        if (d.y == 0 && y * 10_000 + d.m * 100 + d.d > ReminderRules.dayKey(now)) y -= 1
        return y * 10_000 + d.m * 100 + d.d
    }

    fun findText(hits: List<Note>): String {
        if (hits.isEmpty()) return "ऐसा कुछ नोट में नहीं मिला।"
        return "मिला (${hits.size}):\n" + hits.takeLast(MAX_SHOW).mapIndexed { i, n -> "${i + 1}) [${n.book}] ${n.text}  (${time(n.at)})" }.joinToString("\n")
    }

    fun addedText(book: String, n: Note, count: Int): String =
        "नोट किया (\"$book\" में $count)" + (n.amount?.let { " - रकम ${money(it)}" } ?: "") + "।"
}
