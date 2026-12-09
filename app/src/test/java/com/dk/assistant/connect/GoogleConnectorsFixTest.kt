package com.dk.assistant.connect

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import okhttp3.Request
import okio.Buffer
import org.json.JSONObject
import org.junit.After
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
import java.net.URLDecoder
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * 9 दिसंबर 2026 (मालिक: "कनेक्टर connected दिखते हैं पर काम नहीं करते - 16 को बर्थडे डाला फिर भी 'कुछ नहीं'; ड्राफ़्ट बनता है
 * पर मेल नहीं जाता; टोकन अपने आप नया; सब एक एजेंट से; टूल का कार्ड"). नकली Google (असली API जैसे जवाब) पर पूरा काम.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class GoogleConnectorsFixTest {
    private val c: Context get() = ApplicationProvider.getApplicationContext()
    private val calls = mutableListOf<String>()

    private fun body(r: Request): String = r.body?.let { b -> Buffer().also { b.writeTo(it) }.readUtf8() }.orEmpty()
    private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

    @Before fun on() {
        for (d in Catalog.GOOGLE) { ConnectorStore.setOn(c, d.id, true); ConnectorStore.markScopes(c, d.id) }
        ConnectorRunner.fakeTokens = ArrayDeque(List(20) { "tok$it" })
    }

    @After fun off() {
        ConnectorRunner.fakeHttp = null; ConnectorRunner.fakeTokens = null
        for (d in Catalog.GOOGLE) ConnectorStore.setOn(c, d.id, false)
    }

    // ---------------------------------------------------------------- 1. "16 दिसंबर को क्या है?"
    @Test fun birthdayOn16DecemberFoundInBirthdaysCalendar() {
        ConnectorRunner.fakeHttp = { r ->
            val u = dec(r.url.toString()); calls += "${r.method} $u"
            when {
                "/users/me/calendarList" in u -> 200 to """{"items":[{"id":"me@gmail.com","summary":"me@gmail.com","primary":true},
                    {"id":"addressbook#contacts@group.v.calendar.google.com","summary":"Birthdays"},{"id":"family@group.calendar.google.com","summary":"परिवार (साझा)"}]}"""
                "/calendars/addressbook#contacts@group.v.calendar.google.com/events" in u ->
                    200 to """{"items":[{"id":"bday1","status":"confirmed","summary":"मेरा बर्थडे","start":{"date":"2026-12-16"},"end":{"date":"2026-12-17"}}]}"""
                "/calendars/me@gmail.com/events" in u -> 200 to """{"items":[{"id":"m1","summary":"मीटिंग","start":{"dateTime":"2026-12-16T11:00:00+05:30"}},
                    {"id":"x","status":"cancelled","summary":"रद्द","start":{"dateTime":"2026-12-16T12:00:00+05:30"}}]}"""
                else -> 200 to """{"items":[]}"""
            }
        }
        val out = ConnectorRunner.run(c, "calendar", "list", """{"date":"16 December"}""", false, card = false)
        assertTrue(out, out.contains("मेरा बर्थडे") && out.contains("(पूरा दिन)") && out.contains("calendar=Birthdays"))
        assertTrue(out, out.contains("मीटिंग")); assertFalse(out.contains("रद्द"))
        assertTrue(out, out.contains("3 calendars"))
        val ev = calls.filter { "/events" in it }
        assertEquals("तीनों कैलेंडर खोजे", 3, ev.size)
        val y = GCal.dayOf("16 December", LocalDate.now(GCal.ZONE))!!.year
        for (e in ev) {
            assertTrue(e, e.contains("singleEvents=true") && e.contains("timeZone=Asia/Kolkata"))
            assertTrue(e, e.contains("timeMin=$y-12-16T00:00:00+05:30") && e.contains("timeMax=$y-12-17T00:00:00+05:30"))
        }
        // पूरे दिन वाला पहले (दिन की शुरुआत), फिर 11 बजे वाला
        assertTrue(out.indexOf("मेरा बर्थडे") < out.indexOf("मीटिंग"))
    }

    @Test fun calendarDefaultIsNext365Days() {
        ConnectorRunner.fakeHttp = { r -> calls += dec(r.url.toString()); if ("calendarList" in r.url.toString()) 200 to "{}" else 200 to """{"items":[]}""" }
        val out = ConnectorRunner.run(c, "calendar", "events", "{}", false, card = false)
        assertTrue(out, out.startsWith("Searched 1 calendars (primary)") && out.contains("No events found"))
        val u = calls.first { "/events" in it }
        val from = ZonedDateTime.parse(Regex("timeMin=([^&]+)").find(u)!!.groupValues[1])
        val to = ZonedDateTime.parse(Regex("timeMax=([^&]+)").find(u)!!.groupValues[1])
        assertEquals(365L, java.time.Duration.between(from, to).toDays())
    }

    // ---------------------------------------------------------------- 2. खुद को टेस्ट मेल: ड्राफ़्ट -> पूछो -> भेजो -> message id
    @Test fun draftThenAskThenReallySendWithMessageId() {
        ConnectorStore.setGoogle(c, "gmail", "boss@gmail.com", null)
        ConnectorStore.markScopes(c, "gmail")
        var sentRaw = ""
        ConnectorRunner.fakeHttp = { r ->
            val u = r.url.toString(); calls += "${r.method} $u"
            when {
                u.endsWith("/drafts") && r.method == "POST" -> { sentRaw = JSONObject(body(r)).getJSONObject("message").getString("raw"); 200 to """{"id":"r-draft-77","message":{"id":"m0"}}""" }
                u.endsWith("/drafts/send") -> { assertEquals("r-draft-77", JSONObject(body(r)).getString("id")); 200 to """{"id":"18c0ffee","threadId":"18c0ffee","labelIds":["SENT"]}""" }
                else -> 404 to """{"error":{"code":404,"message":"not found","status":"NOT_FOUND"}}"""
            }
        }
        val d = ConnectorRunner.run(c, "gmail", "draft", """{"to":"खुद","subject":"DK टेस्ट","body":"नमस्ते"}""", false, card = false)
        assertTrue(d, d.contains("draft_id=r-draft-77") && d.contains("NOT SENT") && d.contains("send_draft") && d.contains("to=boss@gmail.com"))
        val raw = String(java.util.Base64.getUrlDecoder().decode(sentRaw))
        assertTrue(raw, raw.contains("To: boss@gmail.com"))
        // बिना "हाँ" = नहीं भेजा, पूछो
        val ask = ConnectorRunner.run(c, "gmail", "send_draft", """{"draft_id":"r-draft-77"}""", false, card = false)
        assertTrue(ask, ask.startsWith("NEEDS USER CHOICE")); assertFalse(calls.any { "/drafts/send" in it })
        // "हाँ" के बाद सच में भेजा + Google का message id
        val sent = ConnectorRunner.run(c, "gmail", "send_draft", """{"draft_id":"r-draft-77"}""", true, card = false)
        assertTrue(sent, sent.startsWith("SENT") && sent.contains("message_id=18c0ffee") && sent.contains("labels=SENT"))
        assertTrue(ToolCard.ok(sent))
    }

    @Test fun directSendShowsMessageIdAndFailsLoudlyWithoutId() {
        ConnectorRunner.fakeHttp = { r -> calls += r.url.toString(); 200 to """{"id":"abc123","threadId":"t1","labelIds":["SENT"]}""" }
        val s = ConnectorRunner.run(c, "gmail", "send_email", """{"to":"a@b.com","subject":"s","body":"b"}""", true, card = false)
        assertTrue(s, s.contains("SENT to a@b.com") && s.contains("message_id=abc123"))
        assertTrue(calls.single().endsWith("/messages/send"))
        assertTrue(GmailSend.sent("a@b.com", JSONObject("{}")).startsWith("FAILED"))
    }

    // ---------------------------------------------------------------- 3. टेस्ट टास्क: जोड़ो -> पूरा -> हटाओ
    @Test fun taskAddCompleteDelete() {
        ConnectorRunner.fakeHttp = { r ->
            val u = r.url.toString(); calls += "${r.method} $u"
            when {
                r.method == "POST" -> 200 to """{"id":"TASKID_0123456789AB","title":"DK टेस्ट टास्क"}"""
                r.method == "PATCH" -> { assertEquals("completed", JSONObject(body(r)).getString("status")); 200 to """{"id":"TASKID_0123456789AB","status":"completed"}""" }
                r.method == "DELETE" -> 204 to ""
                else -> 200 to """{"items":[{"id":"TASKID_0123456789AB","title":"DK टेस्ट टास्क","status":"completed"}]}"""
            }
        }
        val a = ConnectorRunner.run(c, "tasks", "add_task", """{"title":"DK टेस्ट टास्क"}""", false, card = false)
        assertTrue(a, a.contains("id=TASKID_0123456789AB"))
        val d = ConnectorRunner.run(c, "tasks", "complete", """{"task_id":"TASKID_0123456789AB"}""", false, card = false)
        assertTrue(d, d.contains("Marked done") && d.contains("status=completed"))
        assertTrue(ConnectorRunner.run(c, "tasks", "delete", """{"title":"DK टेस्ट टास्क"}""", false, card = false).startsWith("NEEDS USER CHOICE"))
        val x = ConnectorRunner.run(c, "tasks", "delete", """{"title":"DK टेस्ट टास्क"}""", true, card = false)
        assertTrue(x, x.contains("Task deleted (id=TASKID_0123456789AB)"))
        assertTrue(calls.any { it.startsWith("GET") && "showCompleted=true" in it })
        assertTrue(calls.any { it.startsWith("DELETE") && it.endsWith("/tasks/TASKID_0123456789AB") })
    }

    // ---------------------------------------------------------------- 4. 401 = नया token, वही काम दोबारा
    @Test fun expiredTokenRefreshesAndRetries() {
        val auth = mutableListOf<String>()
        ConnectorRunner.fakeHttp = { r ->
            auth += r.header("Authorization").orEmpty()
            if (auth.size == 1) 401 to """{"error":{"code":401,"message":"Request had invalid authentication credentials.","status":"UNAUTHENTICATED"}}"""
            else 200 to """{"items":[{"id":"T1","title":"दूध"}]}"""
        }
        val out = ConnectorRunner.run(c, "tasks", "list", "{}", false, card = false)
        assertTrue(out, out.contains("दूध"))
        assertEquals(listOf("Bearer tok0", "Bearer tok1"), auth)
    }

    // ---------------------------------------------------------------- 5. Google की असली गलती छिपती नहीं
    @Test fun realGoogleErrorShown() {
        ConnectorRunner.fakeHttp = { _ -> 403 to """{"error":{"code":403,"message":"Gmail API has not been used in project 123 before or it is disabled.","status":"PERMISSION_DENIED",
            "details":[{"@type":"type.googleapis.com/google.rpc.ErrorInfo","reason":"SERVICE_DISABLED"}]}}""" }
        val out = ConnectorRunner.run(c, "gmail", "search", "{}", false, card = false)
        assertTrue(out, out.contains("[Google: HTTP 403 PERMISSION_DENIED - Gmail API has not been used"))
        assertTrue(ToolCard.failed(out))
    }

    @Test fun noPermissionAskLoginAgain() {
        ConnectorRunner.fakeTokens = ArrayDeque()          // Play services: "Allow" स्क्रीन चाहिए
        val out = ConnectorRunner.run(c, "gmail", "search", "{}", false, card = false)
        assertTrue(out, out.startsWith("FAILED") && out.contains("दोबारा लॉगिन"))
    }

    // ---------------------------------------------------------------- 6. नई इजाज़तें = एक बार दोबारा लॉगिन
    @Test fun newScopesNeedReloginOnce() {
        val sp = c.getSharedPreferences("dk_connect", Context.MODE_PRIVATE)
        sp.edit().putString(GKeys.scopes("gmail"), GKeys.scopeSig(listOf("https://www.googleapis.com/auth/gmail.modify"))).apply()
        assertTrue(ConnectorStore.needsRelogin(c, "gmail"))
        ConnectorStore.markScopes(c, "gmail")
        assertFalse(ConnectorStore.needsRelogin(c, "gmail"))
        assertEquals(GKeys.scopeSig(listOf("b", "a")), GKeys.scopeSig(listOf("a", "b")))
    }

    // ---------------------------------------------------------------- 7. सब एक एजेंट से + कार्ड
    @Test fun textAgentKnowsConnectorsAndRunsThem() {
        val p = ConnectorAgent.prompt(c)
        assertTrue(p.contains("{\"type\":\"connector\""))
        for (id in listOf("gmail:", "calendar:", "tasks:", "drive:", "sheets_docs:", "contacts:")) assertTrue(id, p.contains(id))
        assertTrue(p.contains("send_draft") && p.contains("Asia/Kolkata"))
        for (d in Catalog.GOOGLE) ConnectorStore.setOn(c, d.id, false)
        assertFalse(ConnectorAgent.prompt(c).contains("gmail:"))
        val acc = src("DKAccessibilityService.kt")
        assertTrue(acc.contains("com.dk.assistant.connect.ConnectorAgent.TYPE -> withContext(Dispatchers.IO)"))
        assertTrue(acc.contains("com.dk.assistant.connect.ConnectorRunner.run(this@DKAccessibilityService"))
        assertTrue(src("BrainManager.kt").contains("BASE_PROMPT + com.dk.assistant.connect.ConnectorAgent.prompt(ctx)"))
        assertTrue(src("dkai/DkaiScreen.kt").contains("com.dk.assistant.connect.ToolCard.parse(m.text)"))
        assertTrue(src("ChatActivity.kt").contains("com.dk.assistant.connect.ToolCard.parse(m.text)"))
        assertTrue(src("connect/ConnectorRunner.kt").contains("ToolCard.post("))
    }

    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    // ---------------------------------------------------------------- शुद्ध हिस्से
    @Test fun daysUnderstood() {
        val t = LocalDate.of(2026, 12, 9)
        assertEquals(LocalDate.of(2026, 12, 16), GCal.dayOf("16 दिसंबर", t))
        assertEquals(LocalDate.of(2026, 12, 16), GCal.dayOf("16 December", t))
        assertEquals(LocalDate.of(2026, 12, 16), GCal.dayOf("december 16", t))
        assertEquals(LocalDate.of(2026, 12, 16), GCal.dayOf("2026-12-16", t))
        assertEquals(LocalDate.of(2026, 12, 16), GCal.dayOf("16/12/2026", t))
        assertEquals(LocalDate.of(2026, 12, 16), GCal.dayOf("16 तारीख", t))
        assertEquals(LocalDate.of(2027, 1, 5), GCal.dayOf("5 jan", t))            // बीत चुका = अगले साल
        assertEquals(LocalDate.of(2026, 12, 10), GCal.dayOf("कल", t))
        assertEquals(t, GCal.dayOf("today", t))
        assertNull(GCal.dayOf("कोई दिन", t)); assertNull(GCal.dayOf("", t))
    }

    @Test fun allDayAndCalendars() {
        val cals = GCal.calendars(JSONObject("""{"items":[{"id":"b","summary":"Birthdays"},{"id":"p","summary":"Me","primary":true},{"id":"x","deleted":true}]}"""))
        assertEquals(listOf("p", "b"), cals.map { it.id })
        assertEquals(listOf("primary"), GCal.calendars(null).map { it.id })
        val e = GCal.events(JSONObject("""{"items":[{"id":"1","summary":"B","start":{"date":"2026-12-16"}}]}"""), cals[1]).single()
        assertTrue(e.allDay); assertTrue(GCal.line(e).startsWith("2026-12-16 (पूरा दिन) | B | calendar=Birthdays"))
        val w = GCal.window(null, 9999, ZonedDateTime.parse("2026-12-09T10:00:00Z"))
        assertTrue(w.first.startsWith("2026-12-09T15:30:00+05:30"))
        assertNotNull(w.second)
    }

    @Test fun scopesAndTools() {
        for (s in listOf("gmail.readonly", "gmail.compose", "gmail.send", "gmail.modify"))
            assertTrue(s, Catalog.GMAIL.scopes.contains("https://www.googleapis.com/auth/$s"))
        assertTrue(Catalog.CALENDAR.scopes.contains("https://www.googleapis.com/auth/calendar"))
        assertTrue(Catalog.TASKS.scopes.contains("https://www.googleapis.com/auth/tasks"))
        assertTrue(Catalog.DRIVE.scopes.contains("https://www.googleapis.com/auth/drive"))
        assertTrue(Catalog.SHEETS_DOCS.scopes.containsAll(listOf("https://www.googleapis.com/auth/spreadsheets", "https://www.googleapis.com/auth/documents")))
        assertTrue(Catalog.CONTACTS.scopes.contains("https://www.googleapis.com/auth/contacts.readonly"))
        assertTrue(Catalog.GMAIL.tools.first { it.name == "send_draft" }.risky)
        assertTrue(Catalog.TASKS.tools.first { it.name == "delete" }.risky)
        assertEquals("send_draft", Actions.normalize("gmail", Catalog.GMAIL.tools, "draft_send"))
        assertEquals("list", Actions.normalize("calendar", Catalog.CALENDAR.tools, "list_events"))
    }

    @Test fun cardAndLogText() {
        val k = ToolCard.parse(ToolCard.text("gmail", "send", "SENT to a@b.com. Gmail message_id=1"))!!
        assertEquals("gmail.send", k.tool); assertTrue(k.ok); assertEquals("टूल: gmail.send  •  पास", ToolCard.title(k))
        assertEquals("फ़ेल", ToolCard.title(ToolCard.parse(ToolCard.text("x", "y", "FAILED: z"))!!).substringAfterLast("•  "))
        assertTrue(ToolCard.parse(ToolCard.text("x", "y", "NEEDS USER CHOICE - ..."))!!.ask)
        assertNull(ToolCard.parse("आम जवाब"))
        assertFalse(GLog.url("https://x?a=1&access_token=SECRET").contains("SECRET"))
        assertFalse(GLog.body("Authorization: Bearer ya29.SECRET").contains("SECRET"))
    }
}
