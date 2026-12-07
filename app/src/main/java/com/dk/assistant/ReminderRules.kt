package com.dk.assistant

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 7 दिसंबर 2026 (मालिक: "मेरा बर्थडे इस तारीख को है, विश करना" / "जो बोलूँ, उस टाइम पर याद दिला देना -
 * DK ऑन रहे या न रहे"). पहले रिमाइंडर सिर्फ़ DK कंप्यूटर (AI + इंटरनेट + प्रीमियम) से थे, सिर्फ़ आज/कल का
 * घंटा-मिनट, न तारीख़, न हर साल - और समय पर बोलते नहीं थे.
 *
 * अब फ़ोन का अपना रिमाइंडर: SQLite ([ReminderDb]) + AlarmManager ([Reminders]) - समय पर notification + DK की आवाज़,
 * बिना AI के. यह फ़ाइल सिर्फ़ pure नियम (समय निकालना, अगली बार, बोलने की लाइन) -> JVM test: ReminderNotebookDec07Test
 */
object ReminderRules {
    enum class Rep(val code: String, val hi: String) {
        ONCE("once", ""), DAILY("daily", "रोज़"), WEEKLY("weekly", "हर हफ़्ते"), MONTHLY("monthly", "हर महीने"), YEARLY("yearly", "हर साल");

        companion object {
            fun of(s: String?): Rep {
                val t = s.orEmpty().trim().lowercase(Locale.ROOT)
                values().firstOrNull { it.code == t }?.let { return it }
                return when {
                    t.contains("साल") || t.contains("year") || t.contains("annual") || t.contains("birthday") -> YEARLY
                    t.contains("रोज") || t.contains("रोज़") || t.contains("day") || t.contains("दिन") -> DAILY
                    t.contains("हफ्त") || t.contains("हफ़्त") || t.contains("week") -> WEEKLY
                    t.contains("महीन") || t.contains("month") -> MONTHLY
                    else -> ONCE
                }
            }
        }
    }

    /** REMIND = याद दिलाना; BIRTHDAY = मालिक का अपना जन्मदिन (DK बधाई दे) */
    enum class Kind(val code: String) {
        REMIND("remind"), BIRTHDAY("birthday");

        companion object {
            fun of(s: String?): Kind {
                val t = s.orEmpty().trim().lowercase(Locale.ROOT)
                return if (t == "birthday" || t == "my_birthday" || t.contains("जन्मदिन") || t.contains("बर्थडे")) BIRTHDAY else REMIND
            }
        }
    }

    data class Rem(
        val id: Long, val text: String, val at: Long, val rep: Rep, val kind: Kind, val created: Long,
        val done: Boolean = false, val fired: Long = 0L, val greeted: Int = 0,
        /** बजते समय DK बंद था = DK चालू होते ही एक बार पूछना है "काम हुआ?" */
        val ask: Boolean = false,
    )

    /** तारीख़ दी, समय नहीं = सुबह इतने बजे */
    const val DEFAULT_HOUR = 9
    /** फ़ोन बंद था और समय निकल गया - इतने दिन तक देर से भी बोलो */
    const val LATE_MAX = 7L * 24 * 3_600_000L
    const val LATE_DELAY = 60_000L
    const val MAX_LIST = 15
    const val NEED_TIME = "कब याद दिलाऊँ? तारीख़ या समय बताइए (जैसे \"कल सुबह 9 बजे\" या \"15 मार्च\")।"
    const val PAST = "यह समय तो निकल चुका है - आगे का समय बताइए।"
    const val NONE = "अभी कोई रिमाइंडर सेव नहीं है।"

    private val MONTHS: List<Pair<Int, List<String>>> = listOf(
        1 to listOf("jan", "जनवरी"), 2 to listOf("feb", "फ़रवरी", "फरवरी"), 3 to listOf("mar", "मार्च"), 4 to listOf("apr", "अप्रैल", "अप्रेल"),
        5 to listOf("may", "मई"), 6 to listOf("jun", "जून"), 7 to listOf("jul", "जुलाई"), 8 to listOf("aug", "अगस्त"),
        9 to listOf("sep", "सितंबर", "सितम्बर"), 10 to listOf("oct", "अक्टूबर", "अक्तूबर"), 11 to listOf("nov", "नवंबर", "नवम्बर"), 12 to listOf("dec", "दिसंबर", "दिसम्बर"),
    )

    /** हिंदी अंक (१२) -> 12 */
    fun digits(s: String): String = buildString { for (ch in s) append(if (ch in '०'..'९') '0' + (ch - '०') else ch) }

    /** साल / महीना / दिन (साल न दिया = 0) */
    data class Ymd(val y: Int, val m: Int, val d: Int)

    /** "2027-03-15", "15-03-2027", "15/3", "15 मार्च", "आज", "कल", "परसों" -> तारीख़; समझ न आए = null */
    fun dateOf(raw: String?, now: Long): Ymd? {
        val s = digits(raw.orEmpty()).trim().lowercase(Locale.ROOT)
        if (s.isBlank()) return null
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        fun plus(n: Int): Ymd { cal.add(Calendar.DAY_OF_MONTH, n); return Ymd(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH)) }
        when {
            s.contains("परसों") || s.contains("day after") -> return plus(2)
            s == "कल" || s.startsWith("कल ") || s.contains("tomorrow") -> return plus(1)
            s == "आज" || s.startsWith("आज ") || s.contains("today") -> return plus(0)
        }
        Regex("""(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})""").find(s)?.let { m -> return ok(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }
        Regex("""(\d{1,2})[-/.](\d{1,2})(?:[-/.](\d{2,4}))?""").find(s)?.let { m ->
            val y = m.groupValues[3].takeIf { it.isNotBlank() }?.toInt()?.let { if (it < 100) 2000 + it else it } ?: 0
            return ok(y, m.groupValues[2].toInt(), m.groupValues[1].toInt())
        }
        val month = MONTHS.firstOrNull { (_, names) -> names.any { s.contains(it) } }?.first ?: return null
        val nums = Regex("""\d+""").findAll(s).map { it.value.toInt() }.toList()
        val d = nums.firstOrNull { it in 1..31 } ?: return null
        val y = nums.firstOrNull { it >= 1900 } ?: 0
        return ok(y, month, d)
    }

    private fun ok(y: Int, m: Int, d: Int): Ymd? = if (m in 1..12 && d in 1..31 && (y == 0 || y in 1900..2200)) Ymd(y, m, d) else null

    /** "21:30", "9", "9:15 pm", "शाम 6 बजे", "सुबह 7" -> घंटा/मिनट; null = समय नहीं दिया */
    fun timeOf(raw: String?): Pair<Int, Int>? {
        val s = digits(raw.orEmpty()).trim().lowercase(Locale.ROOT)
        if (s.isBlank()) return null
        val m = Regex("""(\d{1,2})(?:\s*[:.]\s*(\d{2}))?""").find(s) ?: return null
        var h = m.groupValues[1].toInt()
        val mi = m.groupValues[2].takeIf { it.isNotBlank() }?.toInt() ?: 0
        if (h > 23 || mi > 59) return null
        val pm = s.contains("pm") || s.contains("शाम") || s.contains("रात") || s.contains("दोपहर")
        val am = s.contains("am") || s.contains("सुबह") || s.contains("सवेरे")
        if (pm && h in 1..11 && !(s.contains("रात") && h <= 3)) h += 12
        if (am && h == 12) h = 0
        return h to mi
    }

    data class When(val at: Long?, val err: String? = null)

    /**
     * अगला समय. minutes = "10 मिनट बाद"; सिर्फ़ समय = आज (निकल गया तो कल); तारीख़ बिना समय = सुबह [DEFAULT_HOUR] बजे
     * (आज ही की तारीख़ और 9 बज चुके = एक मिनट में); तारीख़ बिना साल / हर साल = अगली आने वाली वही तारीख़.
     */
    fun whenOf(now: Long, date: String?, time: String?, minutes: Int?, rep: Rep): When {
        if (minutes != null && minutes > 0) return When(now + minutes * 60_000L)
        val d = dateOf(date, now)
        val t = timeOf(time) ?: if (d == null) timeOf(date) else null
        if (d == null && t == null) return When(null, NEED_TIME)
        val cal = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        if (d != null) {
            if (d.y > 0) cal.set(Calendar.YEAR, d.y)
            cal.set(Calendar.DAY_OF_MONTH, 1); cal.set(Calendar.MONTH, d.m - 1)
            cal.set(Calendar.DAY_OF_MONTH, minOf(d.d, cal.getActualMaximum(Calendar.DAY_OF_MONTH)))
        }
        cal.set(Calendar.HOUR_OF_DAY, t?.first ?: DEFAULT_HOUR); cal.set(Calendar.MINUTE, t?.second ?: 0)
        var at = cal.timeInMillis
        if (at > now) return When(at)
        // आज की ही तारीख़ (समय नहीं बताया / निकल गया) = अभी एक मिनट में (जन्मदिन आज ही है तो आज ही बधाई)
        if (d != null && dayKey(at) == dayKey(now) && t == null) return When(now + LATE_DELAY)
        if (rep != Rep.ONCE) return When(next(at, rep, now))
        if (d == null) { cal.add(Calendar.DAY_OF_MONTH, 1); return When(cal.timeInMillis) }
        if (d.y == 0) { cal.add(Calendar.YEAR, 1); at = cal.timeInMillis; return When(at) }
        return When(null, PAST)
    }

    /** दोहराने वाले की अगली बार ([now] के बाद); ONCE = null */
    fun next(at: Long, rep: Rep, now: Long): Long? {
        if (rep == Rep.ONCE) return null
        val cal = Calendar.getInstance().apply { timeInMillis = at }
        val day = cal.get(Calendar.DAY_OF_MONTH)
        var guard = 0
        while (cal.timeInMillis <= now && guard++ < 5000) {
            when (rep) {
                Rep.DAILY -> cal.add(Calendar.DAY_OF_MONTH, 1)
                Rep.WEEKLY -> cal.add(Calendar.WEEK_OF_YEAR, 1)
                Rep.MONTHLY -> { cal.set(Calendar.DAY_OF_MONTH, 1); cal.add(Calendar.MONTH, 1); cal.set(Calendar.DAY_OF_MONTH, minOf(day, cal.getActualMaximum(Calendar.DAY_OF_MONTH))) }
                Rep.YEARLY -> { cal.set(Calendar.DAY_OF_MONTH, 1); cal.add(Calendar.YEAR, 1); cal.set(Calendar.DAY_OF_MONTH, minOf(day, cal.getActualMaximum(Calendar.DAY_OF_MONTH))) }
                Rep.ONCE -> return null
            }
        }
        return cal.timeInMillis
    }

    fun dayKey(ms: Long): Int = Calendar.getInstance().apply { timeInMillis = ms }.let { it.get(Calendar.YEAR) * 10_000 + (it.get(Calendar.MONTH) + 1) * 100 + it.get(Calendar.DAY_OF_MONTH) }

    fun whenText(at: Long): String = SimpleDateFormat("d MMMM yyyy, h:mm a", Locale("hi", "IN")).format(Date(at))

    /** फ़ोन restart / ऐप खुलने पर: कब बजाना है (निकल गया पर [LATE_MAX] के अंदर = एक मिनट में देर से); null = छोड़ दो */
    data class Arm(val at: Long, val late: Boolean)

    fun armFor(r: Rem, now: Long): Arm? {
        if (r.done) return null
        if (r.at > now) return Arm(r.at, false)
        if (now - r.at <= LATE_MAX) return Arm(now + LATE_DELAY, true)
        return next(r.at, r.rep, now)?.let { Arm(it, false) }
    }

    /** बजने के बाद: अगली बार का समय (दोहराने वाला) या null (एक बार वाला = पूरा) */
    fun afterFire(r: Rem, now: Long): Long? = next(r.at, r.rep, maxOf(now, r.at))

    /** समय पर बोलने / notification की लाइन */
    fun sayText(r: Rem, owner: String, late: Boolean): String {
        val who = owner.trim().takeIf { it.isNotBlank() }?.let { " $it जी" }.orEmpty()
        val lateLine = if (late) " (फ़ोन बंद था, इसलिए थोड़ी देर से बता रहा हूँ)" else ""
        val extra = r.text.trim()
        return if (r.kind == Kind.BIRTHDAY) {
            val wish = "जन्मदिन बहुत-बहुत मुबारक हो$who! भगवान आपको ख़ूब ख़ुशियाँ, अच्छी सेहत और कामयाबी दे।"
            if (extra.isBlank() || isGeneric(extra)) "$wish$lateLine" else "$wish $extra$lateLine"
        } else "${who.trim().ifBlank { "सर" }}, आपको याद दिलाना था: ${extra.ifBlank { "आपका रिमाइंडर" }}$lateLine"
    }

    private fun isGeneric(t: String): Boolean {
        val s = t.lowercase(Locale.ROOT)
        return listOf("birthday", "बर्थडे", "जन्मदिन", "विश", "wish").any { s.contains(it) } && s.length < 40
    }

    fun repText(r: Rep): String = if (r == Rep.ONCE) "" else " (${r.hi})"

    fun setText(r: Rem): String {
        val what = if (r.kind == Kind.BIRTHDAY) "आपके जन्मदिन की बधाई" else "\"${r.text.take(80)}\""
        return "रिमाइंडर सेव हो गया: ${whenText(r.at)}${repText(r.rep)} पर $what - उस समय notification आएगा और DK बोलकर बताएगा, " +
            "DK लाइव बंद हो या फ़ोन restart हो तब भी (ऐप को Force stop न करें)।"
    }

    fun listText(list: List<Rem>): String {
        val open = list.filter { !it.done }.sortedBy { it.at }
        if (open.isEmpty()) return NONE
        return "आपके ${open.size} रिमाइंडर:\n" + open.take(MAX_LIST).mapIndexed { i, r ->
            val what = if (r.kind == Kind.BIRTHDAY) "आपका जन्मदिन (बधाई)" else r.text.take(70)
            "${i + 1}) ${whenText(r.at)}${repText(r.rep)} - $what"
        }.joinToString("\n")
    }

    /** "2" (सूची का नंबर) या शब्द ("दवा", "जन्मदिन") -> कौन से रिमाइंडर */
    fun match(list: List<Rem>, q: String): List<Rem> {
        val open = list.filter { !it.done }.sortedBy { it.at }
        val s = digits(q).trim().lowercase(Locale.ROOT)
        if (s.isBlank()) return emptyList()
        s.toIntOrNull()?.let { n -> return open.getOrNull(n - 1)?.let { listOf(it) } ?: emptyList() }
        if (s.contains("सब") || s == "all") return open
        val bday = s.contains("जन्मदिन") || s.contains("बर्थडे") || s.contains("birthday")
        return open.filter { r -> (bday && r.kind == Kind.BIRTHDAY) || r.text.lowercase(Locale.ROOT).contains(s) ||
            s.split(' ').filter { it.length > 2 }.let { w -> w.isNotEmpty() && w.all { r.text.lowercase(Locale.ROOT).contains(it) } } }
    }

    // ------------------------------------------------------------------ 7 दिसंबर 2026 (शाम): कौन बोले + बाद में पूछना

    /**
     * मालिक: "DK ऑन रहे तो DK ही बोले, ऑफ़लाइन TTS नहीं; DK ऑन नहीं था तो ऑफ़लाइन आवाज़ बताए, और 1-2 घंटे बाद भी
     * DK ऑन हो तो एक बार पूछ ले कि वो काम किया या नहीं".
     * LIVE = DK लाइव बात कर रहा है; DK_VOICE = DK सेवा चालू -> DK की अपनी आवाज़; OFFLINE = DK बंद -> ऑफ़लाइन आवाज़.
     */
    enum class Voice { LIVE, DK_VOICE, OFFLINE }

    fun voice(dkOn: Boolean, liveTalking: Boolean): Voice = when {
        dkOn && liveTalking -> Voice.LIVE
        dkOn -> Voice.DK_VOICE
        else -> Voice.OFFLINE
    }

    /** बजने के बाद इतनी देर के अंदर DK चालू हो तो पूछो; उससे पुराना = छोड़ दो */
    const val ASK_WINDOW = 24L * 3_600_000L

    /** DK बंद था तब बजा (याद दिलाने वाला; जन्मदिन नहीं) = बाद में पूछना है */
    fun askLater(r: Rem, dkOn: Boolean): Boolean = !dkOn && r.kind == Kind.REMIND

    fun needsAsk(r: Rem, now: Long): Boolean = r.ask && r.kind == Kind.REMIND && r.fired > 0 && now - r.fired in 0..ASK_WINDOW

    /** "सर, जब DK बंद था, तब मुझे आपको याद दिलाना था: 4:00 pm पर "दवा खानी है"। क्या आपने वो काम कर लिया?" */
    fun askText(list: List<Rem>, owner: String): String {
        val who = owner.trim().takeIf { it.isNotBlank() }?.let { "$it जी" } ?: "सर"
        val fmt = SimpleDateFormat("h:mm a", Locale("hi", "IN"))
        val items = list.joinToString("; ") { "${fmt.format(Date(it.fired))} पर \"${it.text.take(80)}\"" }
        return "$who, जब DK बंद था, तब मुझे आपको याद दिलाना था: $items। " +
            (if (list.size == 1) "क्या आपने वो काम कर लिया?" else "क्या आपने ये काम कर लिए?") +
            " न किया हो तो बोलिए, मैं फिर से याद दिला दूँगा।"
    }

    /**
     * DK खुला (मालिक ने "ऑन" किया): आज जन्मदिन है और आज अभी तक खोलने पर बधाई नहीं दी = हाँ.
     * आज की तारीख़ = रिमाइंडर आज का है, या आज बज चुका (हर साल वाला अगले साल पर चला गया).
     */
    fun greetToday(r: Rem, now: Long): Boolean {
        if (r.kind != Kind.BIRTHDAY || r.done) return false
        val today = dayKey(now)
        if (r.greeted == today) return false
        return dayKey(r.at) == today || (r.fired > 0 && dayKey(r.fired) == today)
    }
}
