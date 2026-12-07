package com.dk.assistant

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 7 दिसंबर 2026 (शाम, मालिक): "DK ऑन रहे तो DK ही बोले, ऑफ़लाइन TTS नहीं; DK ऑन नहीं था तो 1-2 घंटे बाद
 * भी ऑन हो तो एक बार पूछ ले कि वो काम किया या नहीं".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ReminderDkVoiceDec07Test {
    private val c: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun setUp() { ReminderDb.closeForTest() }

    private fun src(path: String): String =
        listOf("src/main/$path", "app/src/main/$path").map { File(it) }.first { it.exists() }.readText()

    @Test fun dkOnMeansDkVoiceNotOffline() {
        assertEquals(ReminderRules.Voice.LIVE, ReminderRules.voice(dkOn = true, liveTalking = true))
        assertEquals(ReminderRules.Voice.DK_VOICE, ReminderRules.voice(dkOn = true, liveTalking = false))
        assertEquals(ReminderRules.Voice.OFFLINE, ReminderRules.voice(dkOn = false, liveTalking = false))
        assertEquals(ReminderRules.Voice.OFFLINE, ReminderRules.voice(dkOn = false, liveTalking = true))
    }

    @Test fun firedWhileDkOffAsksOnceWhenDkComesOn() {
        val t = System.currentTimeMillis()
        Reminders.add(c, "दवा खानी है", "", "", 5, "", "", now = t)
        val r = ReminderDb.all(c).single()
        assertNotNull(Reminders.fire(c, r.id, false, now = r.at, speak = false, dkOn = false))
        assertTrue("DK बंद था = बाद में पूछना", ReminderDb.get(c, r.id)!!.ask)
        assertNull("DK अभी भी बंद = रुको", Reminders.askPending(c, now = r.at + 3_600_000L, speak = false, dkOn = false))
        assertTrue(ReminderDb.get(c, r.id)!!.ask)
        val q = Reminders.askPending(c, now = r.at + 2 * 3_600_000L, speak = false, dkOn = true)
        assertTrue(q, q!!.contains("दवा खानी है") && q.contains("क्या आपने वो काम कर लिया?"))
        assertFalse(ReminderDb.get(c, r.id)!!.ask)
        assertNull("सिर्फ़ एक बार", Reminders.askPending(c, now = r.at + 3 * 3_600_000L, speak = false, dkOn = true))
    }

    @Test fun firedWhileDkOnDoesNotAskLater() {
        val t = System.currentTimeMillis()
        Reminders.add(c, "दूध लाना", "", "", 5, "", "", now = t)
        val r = ReminderDb.all(c).single()
        Reminders.fire(c, r.id, false, now = r.at, speak = false, dkOn = true)
        assertFalse(ReminderDb.get(c, r.id)!!.ask)
        assertNull(Reminders.askPending(c, now = r.at + 3_600_000L, speak = false, dkOn = true))
    }

    @Test fun tooOldIsDroppedNotAsked() {
        val r = ReminderRules.Rem(1, "x", 0L, ReminderRules.Rep.ONCE, ReminderRules.Kind.REMIND, 0L, fired = 1_000L, ask = true)
        assertTrue(ReminderRules.needsAsk(r, 1_000L + ReminderRules.ASK_WINDOW))
        assertFalse(ReminderRules.needsAsk(r, 2_000L + ReminderRules.ASK_WINDOW))
        assertFalse("जन्मदिन पर काम नहीं पूछते", ReminderRules.askLater(r.copy(kind = ReminderRules.Kind.BIRTHDAY), dkOn = false))
        assertTrue(ReminderRules.askLater(r, dkOn = false))
        assertFalse(ReminderRules.askLater(r, dkOn = true))
        assertTrue(ReminderRules.askText(listOf(r, r), "").contains("ये काम कर लिए"))
    }

    @Test fun oldVersion1DbKeepsRemindersAfterUpdate() {
        ReminderDb.closeForTest()
        val f = c.getDatabasePath("dk_reminders.db"); f.parentFile?.mkdirs(); f.delete()
        SQLiteDatabase.openOrCreateDatabase(f, null).use { d ->
            d.execSQL("CREATE TABLE reminders(id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, at INTEGER NOT NULL, rep TEXT NOT NULL, " +
                "kind TEXT NOT NULL, created INTEGER NOT NULL, done INTEGER NOT NULL DEFAULT 0, fired INTEGER NOT NULL DEFAULT 0, greeted INTEGER NOT NULL DEFAULT 0)")
            d.execSQL("INSERT INTO reminders(text, at, rep, kind, created) VALUES('पुराना', 5, 'once', 'remind', 1)")
            d.version = 1
        }
        val r = ReminderDb.all(c).single()
        assertEquals("पुराना", r.text); assertFalse(r.ask)
    }

    @Test fun wiredIntoServiceAndAppOpen() {
        assertTrue(src("java/com/dk/assistant/DKAccessibilityService.kt").contains("Reminders.askPendingSoon(this)"))
        assertTrue(src("java/com/dk/assistant/MainActivity.kt").contains("Reminders.askPending(ctx)"))
        val rem = src("java/com/dk/assistant/Reminders.kt")
        assertTrue(rem.contains("svc.speaker.speak(line)") && rem.contains("OfflineVoice.say"))
    }
}
