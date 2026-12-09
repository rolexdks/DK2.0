package com.dk.assistant.connect

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * 9 दिसंबर 2026 (मालिक: "कैलेंडर में 16 तारीख को बर्थडे डाला, फिर भी DK बोलता है कुछ नहीं है"):
 * जड़: खोज सिर्फ़ primary कैलेंडर में, ज़्यादा से ज़्यादा 60 दिन (आम तौर पर 7), किसी तारीख से खोज नहीं, टाइमज़ोन नहीं.
 * अब: सारे कैलेंडर (Birthdays / साझा भी), अगले 365 दिन, बोली तारीख = सिर्फ़ उसी दिन (Asia/Kolkata),
 * पूरे दिन वाले (start.date) भी, singleEvents=true (दोहराने वाले भी). शुद्ध हिस्सा - JVM test [GCalTest].
 */
object GCal {
    const val TZ = "Asia/Kolkata"
    val ZONE: ZoneId = ZoneId.of(TZ)
    const val DEFAULT_DAYS = 365
    const val MAX_DAYS = 400
    const val MAX_CALENDARS = 25

    data class Cal(val id: String, val name: String)
    data class Ev(val start: String, val allDay: Boolean, val title: String, val id: String, val cal: Cal, val location: String)

    private val MONTHS = mapOf(
        "jan" to 1, "january" to 1, "जनवरी" to 1, "feb" to 2, "february" to 2, "फरवरी" to 2, "फ़रवरी" to 2,
        "mar" to 3, "march" to 3, "मार्च" to 3, "apr" to 4, "april" to 4, "अप्रैल" to 4, "may" to 5, "मई" to 5,
        "jun" to 6, "june" to 6, "जून" to 6, "jul" to 7, "july" to 7, "जुलाई" to 7, "aug" to 8, "august" to 8, "अगस्त" to 8,
        "sep" to 9, "sept" to 9, "september" to 9, "सितंबर" to 9, "सितम्बर" to 9, "oct" to 10, "october" to 10, "अक्टूबर" to 10,
        "nov" to 11, "november" to 11, "नवंबर" to 11, "नवम्बर" to 11, "dec" to 12, "december" to 12, "दिसंबर" to 12, "दिसम्बर" to 12)

    /**
     * बोली / लिखी तारीख -> दिन. "2026-12-16", "16-12-2026", "16/12", "16 December", "16 दिसंबर", "आज", "कल" (आने वाला), "परसों".
     * सिर्फ़ दिन-महीना और वह बीत चुका = अगले साल का. समझ न आए = null.
     */
    fun dayOf(raw: String, today: LocalDate): LocalDate? {
        val s = raw.trim().lowercase().replace(Regex("\\s+"), " ")
        if (s.isEmpty()) return null
        when (s) {
            "today", "आज" -> return today
            "tomorrow", "कल", "kal" -> return today.plusDays(1)
            "day after tomorrow", "परसों", "parso", "parson" -> return today.plusDays(2)
        }
        try { return LocalDate.parse(s.take(10)) } catch (_: Exception) { /* आगे दूसरे रूप */ }
        Regex("^(\\d{1,2})[-/.](\\d{1,2})(?:[-/.](\\d{2,4}))?$").find(s)?.let { m ->
            val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
            val y = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it }
            return build(d, mo, y, today)
        }
        Regex("^(\\d{1,2})\\s*(?:st|nd|rd|th|तारीख|tarikh)?\\s*([a-z\\u0900-\\u097F]+)\\s*,?\\s*(\\d{4})?$").find(s)?.let { m ->
            MONTHS[m.groupValues[2]]?.let { mo -> return build(m.groupValues[1].toInt(), mo, m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt(), today) }
        }
        Regex("^([a-z]+)\\s+(\\d{1,2})(?:st|nd|rd|th)?\\s*,?\\s*(\\d{4})?$").find(s)?.let { m ->
            MONTHS[m.groupValues[1]]?.let { mo -> return build(m.groupValues[2].toInt(), mo, m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt(), today) }
        }
        // सिर्फ़ "16" / "16 तारीख" = इसी महीने की (बीत गई = अगले महीने की)
        Regex("^(\\d{1,2})\\s*(?:तारीख|tarikh|th|st|nd|rd)?$").find(s)?.let { m ->
            val d = m.groupValues[1].toInt()
            val here = runCatching { today.withDayOfMonth(d) }.getOrNull()
            return if (here != null && !here.isBefore(today)) here else runCatching { today.plusMonths(1).withDayOfMonth(d) }.getOrNull()
        }
        return null
    }

    private fun build(d: Int, mo: Int, y: Int?, today: LocalDate): LocalDate? = runCatching {
        if (y != null) LocalDate.of(y, mo, d)
        else LocalDate.of(today.year, mo, d).let { if (it.isBefore(today)) it.plusYears(1) else it }
    }.getOrNull()

    /** खोज की समय-सीमा (RFC3339, +05:30): तारीख दी = वही पूरा दिन, नहीं तो अभी से [days] दिन (कम से कम 1, ज़्यादा [MAX_DAYS]) */
    fun window(date: LocalDate?, days: Int, now: ZonedDateTime): Pair<String, String> {
        val f = DateTimeFormatter.ISO_OFFSET_DATE_TIME
        if (date != null) {
            val a = date.atStartOfDay(ZONE)
            return a.format(f) to a.plusDays(1).format(f)
        }
        val n = now.withZoneSameInstant(ZONE).withNano(0)
        return n.format(f) to n.plusDays(days.coerceIn(1, MAX_DAYS).toLong()).format(f)
    }

    /** calendarList का जवाब -> कैलेंडर (primary पहले). खाली / टूटा = सिर्फ़ primary */
    fun calendars(list: JSONObject?): List<Cal> {
        val a = list?.optJSONArray("items") ?: JSONArray()
        val out = (0 until a.length()).mapNotNull { a.optJSONObject(it) }
            .filter { !it.optBoolean("deleted", false) && it.optString("id").isNotBlank() }
            .sortedByDescending { it.optBoolean("primary", false) }
            .map { Cal(it.optString("id"), it.optString("summaryOverride").ifBlank { it.optString("summary") }.ifBlank { it.optString("id") }) }
        return out.ifEmpty { listOf(Cal("primary", "primary")) }.take(MAX_CALENDARS)
    }

    /** events.list का जवाब -> कार्यक्रम; पूरे दिन वाले (start.date, dateTime नहीं) भी, रद्द नहीं */
    fun events(o: JSONObject?, cal: Cal): List<Ev> {
        val a = o?.optJSONArray("items") ?: JSONArray()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { it.optString("status") != "cancelled" }.mapNotNull { e ->
            val s = e.optJSONObject("start") ?: return@mapNotNull null
            val dt = s.optString("dateTime"); val d = s.optString("date")
            val start = dt.ifBlank { d }.ifBlank { return@mapNotNull null }
            Ev(start, dt.isBlank(), e.optString("summary").ifBlank { "(बिना नाम)" }, e.optString("id"), cal, e.optString("location"))
        }
    }

    /** छाँटने की चाबी: पूरा दिन = उस दिन की शुरुआत (+05:30) */
    fun sortKey(e: Ev): String = if (e.allDay) e.start.take(10) + "T00:00:00+05:30" else e.start

    fun line(e: Ev): String {
        val time = if (e.allDay) e.start.take(10) + " (पूरा दिन)" else e.start.take(16).replace('T', ' ')
        return "$time | ${e.title} | calendar=${e.cal.name} | id=${e.id} | calendar_id=${e.cal.id}" +
            (if (e.location.isNotBlank()) " | ${e.location}" else "")
    }

    /** पूरा नतीजा: क्या खोजा (कितने कैलेंडर, कब से कब) + कार्यक्रम. कुछ नहीं = साफ़ बताओ कि कहाँ-कहाँ देखा */
    fun summary(evs: List<Ev>, cals: List<Cal>, from: String, to: String, date: LocalDate?, failed: List<String> = emptyList()): String {
        val where = "${cals.size} calendars (" + cals.joinToString { it.name }.take(300) + ")"
        val span = if (date != null) "on $date" else "from ${from.take(10)} to ${to.take(10)}"
        val head = "Searched $where $span, timezone $TZ."
        val fail = if (failed.isEmpty()) "" else "\nCould not read: " + failed.joinToString("; ").take(600)
        if (evs.isEmpty()) return "$head\nNo events found $span.$fail"
        val sorted = evs.sortedBy { sortKey(it) }
        return "$head\n" + sorted.take(60).joinToString("\n") { line(it) } +
            (if (sorted.size > 60) "\n(+${sorted.size - 60} more)" else "") + fail
    }
}
