package com.dk.assistant

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar

/**
 * 7 दिसंबर 2026 (मालिक: "बर्थडे पर विश करना; उस टाइम पर याद दिला देना - DK ऑन रहे या न रहे;
 * नोटबुक - हिसाब बोलता जाऊँ, लास्ट में कितना हुआ बताओ, सामान की लिस्ट, खोजो, दिखाओ, WhatsApp पर भेजो").
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ReminderNotebookDec07Test {
    private val c: Context get() = ApplicationProvider.getApplicationContext()

    private fun ms(y: Int, m: Int, d: Int, h: Int = 0, mi: Int = 0): Long =
        Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, mi, 0) }.timeInMillis

    /** आज = 7 दिसंबर 2026, 3:37 PM */
    private val now = ms(2026, 12, 7, 15, 37)

    @Before fun setUp() {
        ReminderDb.closeForTest()
        NoteDb.closeForTest()
    }

    private fun src(path: String): String =
        listOf("src/main/$path", "app/src/main/$path").map { File(it) }.first { it.exists() }.readText()

    // ------------------------------------------------------------------ तारीख़ / समय समझना

    @Test fun datesInManyForms() {
        assertEquals(ReminderRules.Ymd(2027, 3, 15), ReminderRules.dateOf("2027-03-15", now))
        assertEquals(ReminderRules.Ymd(0, 3, 15), ReminderRules.dateOf("15-03", now))
        assertEquals(ReminderRules.Ymd(2027, 3, 15), ReminderRules.dateOf("15/3/2027", now))
        assertEquals(ReminderRules.Ymd(0, 3, 15), ReminderRules.dateOf("15 मार्च", now))
        assertEquals(ReminderRules.Ymd(0, 3, 15), ReminderRules.dateOf("१५ मार्च", now))
        assertEquals(ReminderRules.Ymd(2026, 12, 8), ReminderRules.dateOf("कल", now))
        assertEquals(ReminderRules.Ymd(2026, 12, 9), ReminderRules.dateOf("परसों", now))
        assertEquals(ReminderRules.Ymd(2026, 12, 7), ReminderRules.dateOf("आज", now))
        assertNull(ReminderRules.dateOf("", now))
        assertNull(ReminderRules.dateOf("32-13", now))
    }

    @Test fun timesInManyForms() {
        assertEquals(18 to 30, ReminderRules.timeOf("18:30"))
        assertEquals(18 to 0, ReminderRules.timeOf("शाम 6 बजे"))
        assertEquals(7 to 0, ReminderRules.timeOf("सुबह 7"))
        assertEquals(21 to 15, ReminderRules.timeOf("9:15 pm"))
        assertEquals(2 to 0, ReminderRules.timeOf("रात 2 बजे"))
        assertNull(ReminderRules.timeOf(""))
        assertNull(ReminderRules.timeOf("25:00"))
    }

    @Test fun whenOfPicksTheNextRealMoment() {
        val once = ReminderRules.Rep.ONCE
        assertEquals(ms(2026, 12, 7, 18, 0), ReminderRules.whenOf(now, "", "18:00", null, once).at)
        assertEquals("निकल गया समय = कल", ms(2026, 12, 8, 9, 0), ReminderRules.whenOf(now, "", "09:00", null, once).at)
        assertEquals("तारीख़ बिना समय = सुबह 9", ms(2026, 12, 20, 9, 0), ReminderRules.whenOf(now, "2026-12-20", "", null, once).at)
        assertEquals(now + 10 * 60_000L, ReminderRules.whenOf(now, "", "", 10, once).at)
        assertEquals(ReminderRules.NEED_TIME, ReminderRules.whenOf(now, "", "", null, once).err)
        assertEquals(ReminderRules.PAST, ReminderRules.whenOf(now, "2025-01-01", "10:00", null, once).err)
        // जन्मदिन 15 मार्च (हर साल) - इस साल निकल चुका = अगले साल
        assertEquals(ms(2027, 3, 15, 9, 0), ReminderRules.whenOf(now, "2026-03-15", "", null, ReminderRules.Rep.YEARLY).at)
        assertEquals(ms(2027, 3, 15, 9, 0), ReminderRules.whenOf(now, "15 मार्च", "", null, once).at)
        // आज ही जन्मदिन, 9 बज चुके = अभी एक मिनट में
        assertEquals(now + ReminderRules.LATE_DELAY, ReminderRules.whenOf(now, "2026-12-07", "", null, ReminderRules.Rep.YEARLY).at)
    }

    @Test fun repeatsGoToTheNextTime() {
        assertEquals(ms(2028, 3, 15, 9, 0), ReminderRules.next(ms(2027, 3, 15, 9, 0), ReminderRules.Rep.YEARLY, ms(2027, 3, 15, 9, 0)))
        assertEquals(ms(2026, 12, 8, 8, 0), ReminderRules.next(ms(2026, 12, 7, 8, 0), ReminderRules.Rep.DAILY, now))
        assertEquals(ms(2027, 2, 28, 9, 0), ReminderRules.next(ms(2027, 1, 31, 9, 0), ReminderRules.Rep.MONTHLY, ms(2027, 1, 31, 10, 0)))
        assertNull(ReminderRules.next(now, ReminderRules.Rep.ONCE, now))
        assertEquals(ReminderRules.Rep.YEARLY, ReminderRules.Rep.of("हर साल"))
        assertEquals(ReminderRules.Kind.BIRTHDAY, ReminderRules.Kind.of("birthday"))
    }

    @Test fun phoneWasOffThenLateButNotForgotten() {
        val r = ReminderRules.Rem(1, "दवा", now - 3_600_000L, ReminderRules.Rep.ONCE, ReminderRules.Kind.REMIND, now - 86_400_000L)
        val a = ReminderRules.armFor(r, now)
        assertNotNull(a); assertTrue(a!!.late); assertEquals(now + ReminderRules.LATE_DELAY, a.at)
        assertNull("बहुत पुराना एक-बार वाला = छोड़ो", ReminderRules.armFor(r.copy(at = now - 30L * 86_400_000L), now))
        assertNull(ReminderRules.armFor(r.copy(done = true), now))
        val old = ReminderRules.armFor(r.copy(at = ms(2025, 3, 15, 9, 0), rep = ReminderRules.Rep.YEARLY), now)
        assertEquals(ms(2027, 3, 15, 9, 0), old!!.at); assertFalse(old.late)
        assertTrue(ReminderRules.sayText(r, "", true).contains("देर से"))
    }

    @Test fun birthdayWishLineAndGreetOnce() {
        val b = ReminderRules.Rem(2, "", ms(2026, 12, 7, 9, 0), ReminderRules.Rep.YEARLY, ReminderRules.Kind.BIRTHDAY, now)
        val line = ReminderRules.sayText(b, "राहुल", false)
        assertTrue(line, line.contains("जन्मदिन बहुत-बहुत मुबारक") && line.contains("राहुल"))
        assertTrue(ReminderRules.greetToday(b, now))
        assertFalse(ReminderRules.greetToday(b.copy(greeted = ReminderRules.dayKey(now)), now))
        assertFalse(ReminderRules.greetToday(b.copy(at = ms(2027, 12, 7, 9, 0)), now))
        assertTrue("बज चुका, अगले साल पर गया - आज खोले तो भी", ReminderRules.greetToday(b.copy(at = ms(2027, 12, 7, 9, 0), fired = now - 60_000L), now))
        assertFalse(ReminderRules.greetToday(b.copy(kind = ReminderRules.Kind.REMIND), now))
    }

    // ------------------------------------------------------------------ फ़ोन में सेव + बजना

    @Test fun birthdaySavedSurvivesRestartAndRingsEveryYear() {
        val said = Reminders.liveTool(c, JSONObject().put("action", "set").put("kind", "birthday").put("date", "2027-03-15"))
        assertTrue(said, said.contains("सेव हो गया") && said.contains("हर साल"))
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        assertTrue(Shadows.shadowOf(am).scheduledAlarms.isNotEmpty())
        ReminderDb.closeForTest()   // ऐप बंद / restart जैसा
        val r = ReminderDb.all(c).single()
        assertEquals(ReminderRules.Kind.BIRTHDAY, r.kind); assertEquals(ReminderRules.Rep.YEARLY, r.rep)
        assertTrue(Reminders.list(c).contains("जन्मदिन"))
        val line = Reminders.fire(c, r.id, false, now = r.at + 1_000L, speak = false)
        assertTrue(line!!.contains("मुबारक"))
        val after = ReminderDb.get(c, r.id)!!
        assertFalse(after.done)
        assertEquals(ReminderRules.dayKey(r.at) + 10_000, ReminderRules.dayKey(after.at))   // अगले साल वही तारीख़
        assertEquals(1, Reminders.rearm(c, now = r.at + 2_000L))
    }

    @Test fun onceReminderRingsThenDoneAndCanCancel() {
        val t = System.currentTimeMillis()
        assertTrue(Reminders.add(c, "दवा खानी है", "", "", 5, "", "", now = t).contains("दवा खानी है"))
        val r = ReminderDb.all(c).single()
        assertTrue(Reminders.fire(c, r.id, false, now = r.at, speak = false)!!.contains("याद दिलाना था: दवा खानी है"))
        assertTrue(ReminderDb.get(c, r.id)!!.done)
        assertNull("दोबारा नहीं बजता", Reminders.fire(c, r.id, false, now = r.at + 1, speak = false))
        Reminders.add(c, "दूध लाना", "", "", 30, "", "", now = t)
        assertTrue(Reminders.cancel(c, "दूध").contains("हटा दिया"))
        assertEquals(ReminderRules.NONE, Reminders.list(c))
        assertEquals(ReminderRules.NEED_TIME, Reminders.liveTool(c, JSONObject().put("text", "कुछ")))
    }

    @Test fun greetOnOpenOnlyOncePerDay() {
        val t = System.currentTimeMillis()
        val today = Calendar.getInstance().apply { timeInMillis = t }
        val date = String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", today.get(Calendar.YEAR), today.get(Calendar.MONTH) + 1, today.get(Calendar.DAY_OF_MONTH))
        Reminders.add(c, "", date, "23:59", null, "yearly", "birthday", now = t)
        assertNotNull(Reminders.greetOnOpen(c, now = t, speak = false))
        assertNull(Reminders.greetOnOpen(c, now = t + 1_000L, speak = false))
    }

    // ------------------------------------------------------------------ नोटबुक / हिसाब

    @Test fun amountsAndIndianMoney() {
        assertEquals(250.0, NoteRules.amountIn("चावल 5 किलो 250 रुपये")!!, 0.0)
        assertEquals(1250.5, NoteRules.amountIn("₹1,250.50 बिजली")!!, 0.0)
        assertEquals(60.0, NoteRules.amountIn("दूध 2 लीटर 60")!!, 0.0)
        assertEquals(-100.0, NoteRules.amountIn("100 वापस मिले")!!, 0.0)
        assertNull(NoteRules.amountIn("साबुन लाना"))
        assertNull("सामान की लिस्ट में मात्रा रकम नहीं", NoteRules.amountFor(NoteRules.SHOPPING, "आटा 10 किलो"))
        assertEquals(10.0, NoteRules.amountFor(NoteRules.HISAB, "आटा 10")!!, 0.0)
        assertEquals("1,25,000", NoteRules.money(125000.0))
        assertEquals("999", NoteRules.money(999.0))
        assertEquals("12,34,567.50", NoteRules.money(1234567.5))
        assertEquals(NoteRules.HISAB, NoteRules.book("hisab"))
        assertEquals(NoteRules.SHOPPING, NoteRules.book("सामान"))
        assertEquals(NoteRules.DEFAULT_BOOK, NoteRules.book(""))
    }

    @Test fun dictateHisabThenExactTotalSurvivesRestart() {
        fun add(e: String, amt: Any? = null) = Notebook.liveTool(c, JSONObject().put("action", "add").put("book", "हिसाब").put("entry", e).apply { if (amt != null) put("amount", amt) }, open = false)
        assertTrue(add("चावल 250 रुपये").contains("नोट किया"))
        add("दाल 180")
        add("तेल", 1200.75)
        add("50 वापस मिले")
        NoteDb.closeForTest()
        val total = Notebook.liveTool(c, JSONObject().put("action", "total").put("book", "हिसाब"), open = false)
        assertTrue(total, total.contains("1,580.75"))
        val shown = Notebook.liveTool(c, JSONObject().put("action", "show").put("book", "हिसाब"), open = false)
        assertTrue(shown, shown.contains("चावल 250 रुपये") && shown.contains("कुल: 1,580.75"))
        val send = Notebook.liveTool(c, JSONObject().put("action", "send").put("book", "हिसाब").put("contact", "भाई"), open = false)
        assertTrue(send, send.startsWith("MESSAGE READY") && send.contains("whatsapp_task") && send.contains("1,580.75"))
        assertTrue(Notebook.liveTool(c, JSONObject().put("action", "delete_last").put("book", "हिसाब"), open = false).contains("50 वापस मिले"))
        assertTrue(Notebook.liveTool(c, JSONObject().put("action", "clear").put("book", "हिसाब"), open = false).startsWith("CONFIRM_BY_VOICE"))
        assertEquals(3, NoteDb.book(c, NoteRules.HISAB).size)
    }

    @Test fun shoppingListAndFindByWordsDateHour() {
        val t = System.currentTimeMillis()
        Notebook.add(c, NoteRules.SHOPPING, "साबुन 2", null, now = t)
        Notebook.add(c, NoteRules.SHOPPING, "आटा 10 किलो", null, now = t)
        Notebook.add(c, NoteRules.DEFAULT_BOOK, "राहुल को फ़ोन करना", null, now = t - 2 * 86_400_000L - 3 * 3_600_000L)
        val hits = NoteRules.find(NoteDb.all(c), "आटा", "", null, t)
        assertEquals(1, hits.size)
        assertEquals(2, NoteRules.find(NoteDb.all(c), "", "आज", null, t).size)
        val h = Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.HOUR_OF_DAY)
        assertEquals(2, NoteRules.find(NoteDb.all(c), "", "", h, t).size)
        val f = Notebook.liveTool(c, JSONObject().put("action", "find").put("query", "राहुल"), open = false)
        assertTrue(f, f.contains("राहुल को फ़ोन करना"))
        assertTrue(Notebook.liveTool(c, JSONObject().put("action", "books"), open = false).contains(NoteRules.SHOPPING))
        assertTrue(Notebook.liveTool(c, JSONObject().put("action", "total").put("book", "सामान"), open = false).contains("किसी में रकम नहीं"))
    }

    // ------------------------------------------------------------------ जुड़ाव (Live tools, manifest, boot)

    @Test fun wiredIntoLiveManifestAndBoot() {
        assertTrue("reminder" in LeakedCall.TOOLS && "notebook" in LeakedCall.TOOLS)
        val setup = src("java/com/dk/assistant/GeminiLiveSetup.kt")
        assertTrue(setup.contains("put(\"name\", \"reminder\")") && setup.contains("put(\"name\", \"notebook\")"))
        val tools = src("java/com/dk/assistant/GeminiLiveTools.kt")
        assertTrue(tools.contains("\"reminder\" -> Reminders.liveTool") && tools.contains("\"notebook\" -> Notebook.liveTool"))
        assertTrue(LiveDiet.ROUTED.containsKey("reminder") && LiveDiet.ROUTED.containsKey("notebook"))
        val man = src("AndroidManifest.xml")
        assertTrue(man.contains(".ReminderAlarm") && man.contains(".NotebookActivity"))
        assertTrue(src("java/com/dk/assistant/ComputerJobs.kt").contains("Reminders.rearm"))
        assertTrue(src("java/com/dk/assistant/DKApp.kt").contains("Reminders.install"))
        assertTrue(src("java/com/dk/assistant/MainActivity.kt").contains("Reminders.greetOnOpen"))
    }
}
