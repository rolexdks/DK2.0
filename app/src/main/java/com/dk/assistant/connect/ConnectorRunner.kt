package com.dk.assistant.connect

import android.content.Context
import com.dk.assistant.DKLog
import com.dk.assistant.insights.Account
import com.dk.assistant.insights.InsightsApi
import com.dk.assistant.insights.Platform
import com.dk.assistant.insights.PlatformData
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * v3.72: `connector_task` का असली काम - हर कनेक्टर की API कॉल.
 * नतीजा हमेशा छोटा साफ़ text (मॉडल बोलकर बताए). Token कभी log में नहीं.
 * भेजना/मिटाना/शेयर/पोस्ट = [Gate] पहले "हाँ" माँगता है.
 */
object ConnectorRunner {
    private val http = com.dk.assistant.NetFix.builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build()
    private val JSON = "application/json; charset=utf-8".toMediaType()

    class HttpErr(val code: Int, msg: String, val body: String = "") : java.io.IOException(msg)

    /** Live tool यहीं से (background thread) */
    fun run(c: Context, connectorRaw: String, actionRaw: String, argsRaw: Any?, confirmed: Boolean, card: Boolean = true): String {
        val out = runInner(c, connectorRaw, actionRaw, argsRaw, confirmed)
        // 9 दिसंबर 2026 (मालिक: "चलाए गए टूल का नाम और नतीजा स्क्रीन पर कार्ड में दिखे") - Settings की जाँच (probe) पर नहीं
        if (card) try {
            ToolCard.post(Catalog.resolve(connectorRaw), Actions.normalize(Catalog.resolve(connectorRaw),
                Catalog.byId(Catalog.resolve(connectorRaw))?.tools.orEmpty(), actionRaw), out)
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
        return out
    }

    private fun runInner(c: Context, connectorRaw: String, actionRaw: String, argsRaw: Any?, confirmed: Boolean): String {
        val id = Catalog.resolve(connectorRaw)
        val args = Args.parse(argsRaw)
        val mcp = ConnectorStore.mcpServers(c).firstOrNull { it.id == id || it.name.equals(connectorRaw.trim(), true) }
        val def = Catalog.byId(id)
        val tools = mcp?.tools ?: def?.tools
        if (tools == null || (mcp == null && def?.let { d -> d !in ConnectorStore.connected(c) } != false)) {
            val names = ConnectorStore.connected(c).map { it.id } + ConnectorStore.mcpServers(c).map { it.id }
            return "FAILED: connector '$connectorRaw' is not connected. Connected: ${names.joinToString().ifBlank { "none" }}. Tell the user to connect it in सेटिंग्स → कनेक्टर."
        }
        // 9 दिसंबर 2026: मॉडल के अंदाज़े वाले नाम (send_email, list_tasks, create_sheet) = असली action
        val action = if (mcp != null) actionRaw else Actions.normalize(id, tools, actionRaw)
        if (action != actionRaw) DKLog.d("कनेक्टर: action '$actionRaw' -> '$action'")
        when (val v = Gate.check(mcp?.id ?: id, tools, action, args, confirmed)) {
            is Gate.Verdict.Bad -> return v.message
            is Gate.Verdict.Ask -> return v.message
            Gate.Verdict.Go -> {}
        }
        DKLog.d("कनेक्टर: ${mcp?.id ?: id}.$action")
        return try {
            Clip.of(when {
                mcp != null -> McpClient.call(c, mcp, action.trim(), args)
                def!!.kind == Kind.GOOGLE -> google(c, def, action.trim().lowercase(), args)
                def.kind == Kind.META -> meta(c, def.id, action.trim().lowercase(), args)
                def.kind == Kind.GITHUB -> github(c, action.trim().lowercase(), args)
                else -> "This connector works through social_media_task."
            })
        } catch (e: NeedFind) {
            "FAILED: to find a ${e.what} by its NAME, DK needs one new permission. Tell the user: सेटिंग्स → कनेक्टर → Google Sheets / Docs → डिस्कनेक्ट करके फिर खाता जोड़ें (या Google Drive कनेक्टर जोड़ें), या शीट/डॉक का लिंक बोलें / भेजें."
        } catch (e: NeedLogin) {
            DKLog.d("कनेक्टर ${def?.id}.$action: Google ने नई इजाज़त (Allow स्क्रीन) माँगी - दोबारा लॉगिन ज़रूरी")
            "FAILED: Google permission for ${def?.title} is needed again (new permissions were added) - tell the user to open सेटिंग्स → कनेक्टर → ${def?.title} → डिस्कनेक्ट, फिर खाता जोड़ो (एक बार दोबारा लॉगिन)."
        } catch (e: HttpErr) {
            // 9 दिसंबर 2026 (मालिक: "गूगल का असली जवाब और एरर लॉग में छापो, कोई एरर चुपचाप नहीं"): पूरा Google जवाब लॉग में
            DKLog.d("कनेक्टर ${mcp?.id ?: id}.$action HTTP ${e.code} | Google: ${GLog.body(e.body)}")
            if (e.code == 401 && def?.kind == Kind.GOOGLE) ConnectorStore.setGoogleToken(c, def.id, null)   // सहेजा token बेकार = अगली बार नया
            // 9 दिसंबर 2026: API बंद / इजाज़त कम = साफ़ बात (पहले सिर्फ़ अंग्रेज़ी 403)
            val info = if (def?.kind == Kind.GOOGLE) GErr.parse(e.code, e.body) else null
            if (info?.type == GErr.Type.SCOPE && def != null) ConnectorStore.setGoogleToken(c, def.id, null)
            // असली Google गलती भी साथ (स्क्रीन के कार्ड में दिखती है)
            (if (info != null && def != null) GErr.explain(info, def.title)
            else "FAILED (HTTP ${e.code}): ${e.message}") + GLog.raw(e.code, e.body)
        } catch (e: Exception) {
            DKLog.d("कनेक्टर ${mcp?.id ?: id}.$action fail: ${e.javaClass.simpleName}: ${e.message?.take(300)}")
            com.dk.assistant.DKBug.report("connector", e, "कनेक्टर ${mcp?.id ?: id}.$action")
            "FAILED: ${e.message?.take(200) ?: e.javaClass.simpleName}"
        }
    }

    class NeedLogin : Exception("login")
    /** नाम से शीट/डॉक खोजने की इजाज़त (drive.metadata.readonly) अभी नहीं */
    class NeedFind(val what: String) : Exception("find")

    // ================================================================ HTTP
    /** सिर्फ़ JVM tests: नकली Google (URL/method/body -> code, जवाब) - असल ऐप में हमेशा null */
    @Volatile internal var fakeHttp: ((Request) -> Pair<Int, String>)? = null
    /** सिर्फ़ JVM tests: Play services की जगह token (बारी-बारी से) */
    @Volatile internal var fakeTokens: ArrayDeque<String>? = null

    internal fun exec(b: Request.Builder, errParse: (String) -> String? = { null }): String {
        fakeHttp?.let { f ->
            val (code, body) = f(b.header("User-Agent", "DK-Assistant").build())
            if (code !in 200..299) throw HttpErr(code, errParse(body) ?: googleErr(body) ?: body.take(200), body.take(4000))
            return body
        }
        http.newCall(b.header("User-Agent", "DK-Assistant").build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                if (r.code == 401) throw HttpErr(401, errParse(body) ?: "login expired or token invalid", body.take(4000))
                throw HttpErr(r.code, errParse(body) ?: googleErr(body) ?: body.take(200), body.take(4000))
            }
            return body
        }
    }

    private fun googleErr(body: String): String? = try { JSONObject(body).optJSONObject("error")?.optString("message")?.take(250) } catch (_: Exception) { null }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    // ================================================================ Google
    /** YouTube के आम काम पुरानी इजाज़त से ही (Analytics की नई इजाज़त सिर्फ़ रिव्यू में - पहले जुड़े लोगों का काम न टूटे) */
    private fun baseScopes(d: ConnectorDef): List<String> = when (d.id) {
        Catalog.YOUTUBE.id -> listOf(Catalog.YT_READ)
        // 9 दिसंबर 2026: नाम से खोज की नई इजाज़त सिर्फ़ खोज पर ([findToken]) - पहले जुड़े खातों का पढ़ना/लिखना न टूटे
        Catalog.SHEETS_DOCS.id -> d.scopes - Catalog.SD_FIND
        else -> d.scopes
    }

    /**
     * 9 दिसंबर 2026: हर कनेक्टर अपने ही चुने Google खाते से ([ConnectorStore.googleAccount]) - Drive एक ईमेल, YouTube दूसरा.
     * पहले उसी कनेक्टर का सहेजा (50 मिनट से नया) token, नहीं तो Play services से उसी ईमेल का नया token (और सहेजो).
     * पुराने जुड़े कनेक्टर (ईमेल सहेजा नहीं) = पहले जैसा (Play services का पिछला खाता).
     */
    private fun gToken(c: Context, d: ConnectorDef, scopes: List<String> = baseScopes(d)): String {
        // 9 दिसंबर 2026: [scopes] अलग (नाम से शीट खोजने की नई इजाज़त) = सहेजा token नहीं (उसमें वह इजाज़त नहीं), न सहेजो
        val base = scopes == baseScopes(d)
        // 9 दिसंबर 2026: नई इजाज़तें जुड़ीं (जैसे Gmail send) = पुराना सहेजा token नहीं, Play services से (न मिले = दोबारा लॉगिन)
        val full = scopes == d.scopes
        fakeTokens?.let { q -> return q.removeFirstOrNull() ?: throw NeedLogin() }
        val saved = if (base && ConnectorStore.scopesOk(c, d.id)) (ConnectorStore.googleToken(c, d.id) ?: "") else ""
        return saved.ifBlank { null } ?: gTokenFor(c, scopes, d.id).also {
            if (base) ConnectorStore.setGoogleToken(c, d.id, it)
            if (full) ConnectorStore.markScopes(c, d.id)
        }
    }

    private fun gTokenFor(c: Context, scopes: List<String>, id: String): String =
        when (val r = GoogleAuth.tokenBlocking(c, scopes, ConnectorStore.googleAccount(c, id).ifBlank { null })) {
            is GoogleAuth.Res.Token -> r.value
            is GoogleAuth.Res.NeedsUi -> throw NeedLogin()
            is GoogleAuth.Res.Fail -> throw IllegalStateException(r.message)
        }

    /** 9 दिसंबर 2026: हर Google कॉल का असली जवाब (छोटा, token कभी नहीं) DK लॉग में - [GLog] */
    private class G(val token: String) {
        fun req(url: String) = Request.Builder().url(url).header("Authorization", "Bearer $token")
        private fun x(m: String, url: String, b: Request.Builder): String =
            exec(b).also { DKLog.d("Google $m ${GLog.url(url)} -> ${GLog.body(it)}") }
        fun get(url: String) = JSONObject(x("GET", url, req(url)))
        fun getRaw(url: String) = x("GET", url, req(url))
        fun post(url: String, body: JSONObject) = JSONObject(x("POST", url, req(url).post(body.toString().toRequestBody(JSON))).ifBlank { "{}" })
        fun patch(url: String, body: JSONObject) = JSONObject(x("PATCH", url, req(url).patch(body.toString().toRequestBody(JSON))).ifBlank { "{}" })
        fun delete(url: String) { x("DELETE", url, req(url).delete()) }
        fun postBody(url: String, body: RequestBody) = JSONObject(x("POST", url, req(url).post(body)).ifBlank { "{}" })
    }

    /**
     * 9 दिसंबर 2026 (मालिक: "टोकन खत्म होने से पहले या 401 पर अपने आप नया टोकन लो और वही काम दोबारा"):
     * सहेजा token 50 मिनट बाद अपने-आप नया ([GKeys.fresh]). 401 = सहेजा token + Play services का cache साफ़, नया token, वही काम एक बार फिर.
     * (401 = Google ने काम किया ही नहीं, इसलिए दोबारा चलाना सुरक्षित - मेल दो बार नहीं जाता.)
     */
    private fun google(c: Context, d: ConnectorDef, a: String, x: JSONObject): String {
        if (d.id == "youtube" && a == "insights") return insightsText(youtubeInsights(c))
        val first = G(gToken(c, d))
        return try { googleWith(c, d, first, a, x) } catch (e: HttpErr) {
            if (e.code != 401) throw e
            DKLog.d("कनेक्टर ${d.id}.$a: 401 - नया token लेकर दोबारा | Google: ${GLog.body(e.body)}")
            ConnectorStore.setGoogleToken(c, d.id, null)
            if (fakeTokens == null) GoogleAuth.clearCached(c, first.token)
            googleWith(c, d, G(gToken(c, d)), a, x)
        }
    }

    private fun googleWith(c: Context, d: ConnectorDef, g: G, a: String, x: JSONObject): String {
        return when (d.id) {
            "drive" -> drive(g, a, x)
            "calendar" -> calendar(g, a, x)
            "contacts" -> contacts(g, x)
            "gmail" -> gmail(g, a, x.also { mailTo(c, it) }.also { selfTo(c, g, it) })
            "tasks" -> tasks(g, a, x)
            "sheets_docs" -> sheetsDocs(c, d, g, a, x)
            "youtube" -> youtube(g, a, x)
            else -> "unknown"
        }
    }

    private const val DRV = "https://www.googleapis.com/drive/v3"

    private fun drive(g: G, a: String, x: JSONObject): String = when (a) {
        "search" -> {
            val o = g.get("$DRV/files?pageSize=10&orderBy=modifiedTime%20desc&fields=" + enc("files(id,name,mimeType,modifiedTime,webViewLink)") + "&q=" + enc(DriveQ.build(x.optString("query"))))
            val f = o.optJSONArray("files") ?: JSONArray()
            if (f.length() == 0) "No files found." else (0 until f.length()).joinToString("\n") { i ->
                val it = f.getJSONObject(i); "${it.optString("name")} | id=${it.optString("id")} | ${it.optString("mimeType").substringAfterLast('.')} | ${it.optString("modifiedTime").take(10)}"
            }
        }
        "read" -> {
            val id = x.optString("file_id").ifBlank { x.optString("id") }
            val m = g.get("$DRV/files/${enc(id)}?fields=id,name,mimeType,size,webViewLink")
            val mime = m.optString("mimeType")
            val text = DriveQ.exportMime(mime)?.let { g.getRaw("$DRV/files/${enc(id)}/export?mimeType=" + enc(it)) }
                ?: if (DriveQ.isText(mime)) g.getRaw("$DRV/files/${enc(id)}?alt=media") else null
            "${m.optString("name")} ($mime)\n" + (text ?: "Not a text file - link: ${m.optString("webViewLink")}")
        }
        "upload_text" -> {
            val name = x.optString("name").ifBlank { "DK note.txt" }
            val body = MultipartBody.Builder().setType("multipart/related".toMediaType())
                .addPart(JSONObject().put("name", name).put("mimeType", "text/plain").toString().toRequestBody(JSON))
                .addPart(x.optString("text").toRequestBody("text/plain; charset=utf-8".toMediaType())).build()
            val o = g.postBody("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,webViewLink", body)
            "Created ${o.optString("name")} (id=${o.optString("id")}) ${o.optString("webViewLink")}"
        }
        "share" -> {
            val id = x.optString("file_id"); val email = x.optString("email").trim()
            val role = x.optString("role").lowercase().let { if (it == "writer" || it == "editor") "writer" else "reader" }
            val p = if (email.isEmpty()) JSONObject().put("type", "anyone").put("role", "reader") else JSONObject().put("type", "user").put("role", role).put("emailAddress", email)
            g.post("$DRV/files/${enc(id)}/permissions?sendNotificationEmail=${email.isNotEmpty()}", p)
            val link = g.get("$DRV/files/${enc(id)}?fields=webViewLink").optString("webViewLink")
            if (email.isEmpty()) "Shared: anyone with the link can view. $link" else "Shared with $email as $role. $link"
        }
        "trash" -> { g.patch("$DRV/files/${enc(x.optString("file_id"))}", JSONObject().put("trashed", true)); "Moved to trash (can be restored from Drive trash for 30 days)." }
        else -> "unknown action"
    }

    private const val GM = "https://gmail.googleapis.com/gmail/v1/users/me"

    private fun gmail(g: G, a: String, x: JSONObject): String = when (a) {
        "search" -> {
            val max = x.optInt("max", 5).coerceIn(1, 10)
            val ids = g.get("$GM/messages?maxResults=$max&q=" + enc(x.optString("query").ifBlank { "in:inbox" })).optJSONArray("messages") ?: JSONArray()
            if (ids.length() == 0) "No mails found." else (0 until ids.length()).joinToString("\n") { i ->
                val id = ids.getJSONObject(i).optString("id")
                val m = g.get("$GM/messages/$id?format=metadata&metadataHeaders=From&metadataHeaders=Subject&metadataHeaders=Date")
                val p = m.optJSONObject("payload")
                "id=$id | ${Gmail.headerOf(p, "From").take(60)} | ${Gmail.headerOf(p, "Subject").take(90)} | ${Gmail.headerOf(p, "Date").take(22)} | ${m.optString("snippet").take(120)}"
            }
        }
        "read" -> {
            val m = g.get("$GM/messages/${enc(x.optString("id"))}?format=full")
            val p = m.optJSONObject("payload")
            "From: ${Gmail.headerOf(p, "From")}\nSubject: ${Gmail.headerOf(p, "Subject")}\nDate: ${Gmail.headerOf(p, "Date")}\n\n" + Gmail.bodyText(p).take(3000)
        }
        "draft" -> {
            val to = x.optString("to").trim()
            if (to.isNotEmpty() && "@" !in to) "Need a valid email address in 'to' for '$to' (ask the user for it, or use contacts.search)."
            else {
                val o = g.post("$GM/drafts", JSONObject().put("message", JSONObject().put("raw", Gmail.raw(to, x.optString("subject"), x.optString("body")))))
                // 9 दिसंबर 2026 (मालिक: "ड्राफ़्ट बनता है पर मेल भेजा नहीं जाता"): साफ़ लिखो कि अभी गया नहीं + भेजने का अगला कदम
                "Draft saved (draft_id=${o.optString("id")}, to=$to). NOT SENT yet. Ask the user once 'भेज दूँ?'; " +
                    "only after a clear yes call gmail.send_draft with draft_id=${o.optString("id")} and confirmed=true."
            }
        }
        "send" -> {
            val to = x.optString("to").trim()
            if ("@" !in to) "FAILED: need a valid email address in 'to' (use contacts.search to find it)."
            else GmailSend.sent(to, g.post("$GM/messages/send", JSONObject().put("raw", Gmail.raw(to, x.optString("subject"), x.optString("body")))))
        }
        "send_draft" -> {
            val id = x.optString("draft_id").ifBlank { x.optString("id") }.trim()
            if (id.isEmpty()) "FAILED: draft_id missing - first make the draft (gmail.draft) or search drafts."
            else GmailSend.sent("", g.post("$GM/drafts/send", JSONObject().put("id", id)))
        }
        else -> "unknown action"
    }

    private const val CAL = "https://www.googleapis.com/calendar/v3/calendars/primary/events"
    private const val CALS = "https://www.googleapis.com/calendar/v3/calendars"

    /**
     * 9 दिसंबर 2026 (मालिक: बर्थडे 16 तारीख को डाला, DK बोला "कुछ नहीं"): सारे कैलेंडर (calendarList: primary, Birthdays,
     * साझा), तारीख बोली = वही दिन, नहीं तो अगले 365 दिन, singleEvents=true, timeZone=Asia/Kolkata, पूरे दिन वाले भी ([GCal]).
     */
    private fun calendarList(g: G, x: JSONObject): String {
        val today = java.time.LocalDate.now(GCal.ZONE)
        val dateRaw = x.optString("date").ifBlank { x.optString("day") }
        val date = GCal.dayOf(dateRaw, today)
        if (dateRaw.isNotBlank() && date == null) return "FAILED: could not understand the date '$dateRaw' - use 2026-12-16."
        val (from, to) = GCal.window(date, x.optInt("days", GCal.DEFAULT_DAYS), java.time.ZonedDateTime.now(GCal.ZONE))
        val failed = mutableListOf<String>()
        val cals = try { GCal.calendars(g.get("https://www.googleapis.com/calendar/v3/users/me/calendarList?maxResults=250")) } catch (e: HttpErr) {
            failed += "calendar list: HTTP ${e.code} ${e.message}"; GCal.calendars(null)
        }
        val q = x.optString("query").trim()
        val evs = cals.flatMap { cal ->
            try {
                GCal.events(g.get("$CALS/${enc(cal.id)}/events?singleEvents=true&orderBy=startTime&maxResults=250&timeZone=" + enc(GCal.TZ) +
                    "&timeMin=" + enc(from) + "&timeMax=" + enc(to) + (if (q.isNotEmpty()) "&q=" + enc(q) else "")), cal)
            } catch (e: HttpErr) {
                if (e.code == 401) throw e       // 401 = नया token लेकर पूरा काम दोबारा ([google])
                DKLog.d("कैलेंडर ${cal.name}: HTTP ${e.code} | Google: ${GLog.body(e.body)}")
                failed += "${cal.name}: HTTP ${e.code} ${e.message}"; emptyList()
            }
        }
        return GCal.summary(evs, cals, from, to, date, failed)
    }

    private fun calendar(g: G, a: String, x: JSONObject): String {
        return when (a) {
        "list" -> calendarList(g, x)
        "create" -> {
            val tz = java.util.TimeZone.getDefault().id
            val t = GTime.eventTimes(x.optString("start"), x.optString("end"), tz) ?: return "Bad start time - use 2026-10-26T15:00 or 2026-10-26."
            val o = g.post(CAL, JSONObject().put("summary", x.optString("title").ifBlank { "DK event" }).put("description", x.optString("description")).put("start", t.first).put("end", t.second))
            "Event created: ${o.optString("summary")} (id=${o.optString("id")}) ${o.optString("htmlLink")}"
        }
        "delete" -> {
            val cal = x.optString("calendar_id").ifBlank { "primary" }
            g.delete("$CALS/${enc(cal)}/events/${enc(x.optString("event_id"))}"); "Event deleted."
        }
        else -> "unknown action"
        }
    }

    private fun contacts(g: G, x: JSONObject): String {
        val base = "https://people.googleapis.com/v1/people:searchContacts?readMask=names,phoneNumbers,emailAddresses&pageSize=10&query="
        try { g.get(base) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }   // Google की सलाह: पहले खाली खोज (cache गरम)
        val r = g.get(base + enc(x.optString("query"))).optJSONArray("results") ?: JSONArray()
        if (r.length() == 0) return "No contact found."
        return (0 until r.length()).joinToString("\n") { i ->
            val p = r.getJSONObject(i).optJSONObject("person") ?: JSONObject()
            fun first(arr: String, f: String) = p.optJSONArray(arr)?.let { a -> (0 until a.length()).map { a.getJSONObject(it).optString(f) }.filter { it.isNotBlank() }.joinToString(", ") }.orEmpty()
            "${first("names", "displayName")} | ${first("phoneNumbers", "value")} | ${first("emailAddresses", "value")}"
        }
    }

    private const val TL = "https://tasks.googleapis.com/tasks/v1"
    private const val TK = "$TL/lists/@default/tasks"

    /** 9 दिसंबर 2026: list का नाम = उसी सूची के काम (खाली = default) */
    private fun tkUrl(g: G, x: JSONObject): String {
        val name = x.optString("list").trim()
        if (name.isEmpty() || name.equals("default", true) || name == "@default") return TK
        val lists = g.get("$TL/users/@me/lists?maxResults=100")
        val id = TaskLists.pick(lists, name)
            ?: throw IllegalArgumentException("No task list named '$name'. Lists: " + TaskLists.titles(lists).joinToString().ifBlank { "none" })
        return "$TL/lists/${enc(id)}/tasks"
    }

    private fun tasks(g: G, a: String, x: JSONObject): String = when (a) {
        "list" -> {
            val it = g.get("${tkUrl(g, x)}?showCompleted=false&maxResults=50").optJSONArray("items") ?: JSONArray()
            if (it.length() == 0) "No open tasks." else (0 until it.length()).joinToString("\n") { i ->
                val t = it.getJSONObject(i); "${t.optString("title")} | id=${t.optString("id")}" + (t.optString("due").takeIf { d -> d.isNotBlank() }?.let { d -> " | due ${d.take(10)}" } ?: "")
            }
        }
        "lists" -> TaskLists.titles(g.get("$TL/users/@me/lists?maxResults=100")).joinToString("\n").ifBlank { "No task lists." }
        "add" -> {
            val title = x.optString("title").ifBlank { x.optString("task").ifBlank { x.optString("query") } }
            if (title.isBlank()) "FAILED: task title is empty - ask the user what to add."
            else {
                val b = JSONObject().put("title", title).put("notes", x.optString("notes"))
                GTime.taskDue(x.optString("due"))?.let { b.put("due", it) }
                "Task added: $title (id=${g.post(tkUrl(g, x), b).optString("id")})."
            }
        }
        "done" -> {
            val url = tkUrl(g, x)
            val raw = x.optString("task_id").trim()
            val name = x.optString("title").ifBlank { raw }
            val id = if (raw.isNotEmpty() && !raw.contains(' ') && raw.length >= 16) raw
                else TaskLists.taskByTitle(g.get("$url?showCompleted=false&maxResults=100"), name)
            if (id.isNullOrBlank()) "FAILED: no open task matching '$name'. Use tasks.list first."
            else { val o = g.patch("$url/${enc(id)}", JSONObject().put("status", "completed")); "Marked done (id=$id, status=${o.optString("status").ifBlank { "completed" }})." }
        }
        // 9 दिसंबर 2026 (मालिक: "टेस्ट टास्क जोड़ो, पूरा करके हटाओ"): काम हटाना (पूरा हुआ भी) - पहले पूछकर ([Gate])
        "delete" -> {
            val url = tkUrl(g, x)
            val raw = x.optString("task_id").trim()
            val name = x.optString("title").ifBlank { raw }
            val id = if (raw.isNotEmpty() && !raw.contains(' ') && raw.length >= 16) raw
                else TaskLists.taskByTitle(g.get("$url?showCompleted=true&showHidden=true&maxResults=100"), name)
            if (id.isNullOrBlank()) "FAILED: no task matching '$name'. Use tasks.list first."
            else { g.delete("$url/${enc(id)}"); "Task deleted (id=$id)." }
        }
        else -> "unknown action"
    }

    private const val SH = "https://sheets.googleapis.com/v4/spreadsheets"
    private const val DOCS = "https://docs.googleapis.com/v1/documents"

    /**
     * 9 दिसंबर 2026: नाम से शीट/डॉक (Drive में सिर्फ़ नाम). इजाज़त क्रम: इसी कनेक्टर की नई (drive.metadata.readonly) ->
     * जुड़ा Google Drive कनेक्टर -> नहीं = [NeedFind] (user से एक बार फिर जोड़ने / लिंक भेजने को कहो).
     */
    private fun findFiles(c: Context, d: ConnectorDef, name: String, mime: String): JSONArray {
        val token = try { gToken(c, d, d.scopes) } catch (_: NeedLogin) {
            if (Catalog.DRIVE in ConnectorStore.connected(c)) try { gToken(c, Catalog.DRIVE) } catch (_: NeedLogin) { null } else null
        } ?: throw NeedFind(if (mime == GoogleIds.SHEET_MIME) "sheet" else "doc")
        val o = G(token).get("$DRV/files?pageSize=10&orderBy=modifiedTime%20desc&fields=" + enc("files(id,name,modifiedTime,webViewLink)") + "&q=" + enc(GoogleIds.query(name, mime)))
        return o.optJSONArray("files") ?: JSONArray()
    }

    private fun fileList(f: JSONArray, none: String): String = if (f.length() == 0) none else (0 until f.length()).joinToString("\n") { i ->
        val it = f.getJSONObject(i); "${it.optString("name")} | id=${it.optString("id")} | ${it.optString("modifiedTime").take(10)}"
    }

    /** id / लिंक / नाम -> id */
    private fun fileId(c: Context, d: ConnectorDef, raw: String, mime: String): String {
        GoogleIds.extract(raw)?.let { return it }
        val what = if (mime == GoogleIds.SHEET_MIME) "sheet" else "doc"
        if (raw.isBlank()) throw IllegalArgumentException("$what name or link is needed (use ${what}_find to list them)")
        val f = findFiles(c, d, raw, mime)
        if (f.length() == 0) throw IllegalArgumentException("no $what named '$raw' found")
        return f.getJSONObject(0).optString("id")
    }

    private fun sheetsDocs(c: Context, d: ConnectorDef, g: G, a: String, x: JSONObject): String = when (a) {
        "sheet_read" -> {
            val range = x.optString("range").ifBlank { "A1:Z50" }
            val id = fileId(c, d, x.optString("sheet_id").ifBlank { x.optString("name").ifBlank { x.optString("query") } }, GoogleIds.SHEET_MIME)
            val v = g.get("$SH/${enc(id)}/values/${enc(range)}").optJSONArray("values") ?: JSONArray()
            if (v.length() == 0) "Empty." else (0 until v.length()).joinToString("\n") { i -> v.optJSONArray(i)?.let { r -> (0 until r.length()).joinToString(" | ") { r.optString(it) } }.orEmpty() }
        }
        "sheet_append" -> {
            val range = x.optString("range").ifBlank { "A1" }
            val id = fileId(c, d, x.optString("sheet_id").ifBlank { x.optString("name") }, GoogleIds.SHEET_MIME)
            val rows = Args2.rows(x.opt("values") ?: x.opt("row"))
            if (rows.length() == 0) "FAILED: values are empty - ask the user what to add."
            else {
                val o = g.post("$SH/${enc(id)}/values/${enc(range)}:append?valueInputOption=USER_ENTERED", JSONObject().put("values", rows))
                "Added ${rows.length()} row(s) at ${o.optJSONObject("updates")?.optString("updatedRange").orEmpty()}."
            }
        }
        "sheet_create" -> {
            val o = g.post(SH, JSONObject().put("properties", JSONObject().put("title", x.optString("title").ifBlank { x.optString("name").ifBlank { "DK sheet" } })))
            val id = o.optString("spreadsheetId")
            val rows = Args2.rows(x.opt("values"))
            if (id.isNotBlank() && rows.length() > 0) g.post("$SH/${enc(id)}/values/A1:append?valueInputOption=USER_ENTERED", JSONObject().put("values", rows))
            "Sheet created: ${o.optJSONObject("properties")?.optString("title").orEmpty()} (id=$id) " + o.optString("spreadsheetUrl").ifBlank { "https://docs.google.com/spreadsheets/d/$id/edit" }
        }
        "sheet_find" -> fileList(findFiles(c, d, x.optString("query").ifBlank { x.optString("name") }, GoogleIds.SHEET_MIME), "No sheets found.")
        "doc_find" -> fileList(findFiles(c, d, x.optString("query").ifBlank { x.optString("name") }, GoogleIds.DOC_MIME), "No docs found.")
        "doc_create" -> {
            val o = g.post(DOCS, JSONObject().put("title", x.optString("title").ifBlank { "DK document" }))
            val id = o.optString("documentId")
            val text = x.optString("text").ifBlank { x.optString("body") }
            if (text.isNotBlank()) g.post("$DOCS/$id:batchUpdate", JSONObject().put("requests", JSONArray().put(
                JSONObject().put("insertText", JSONObject().put("location", JSONObject().put("index", 1)).put("text", text)))))
            "Doc created (id=$id) https://docs.google.com/document/d/$id/edit"
        }
        "doc_read" -> {
            val id = fileId(c, d, x.optString("doc_id").ifBlank { x.optString("name").ifBlank { x.optString("query") } }, GoogleIds.DOC_MIME)
            val o = g.get("$DOCS/${enc(id)}")
            o.optString("title") + "\n\n" + GDocs.text(o).ifBlank { "(empty)" }
        }
        "doc_append" -> {
            val id = fileId(c, d, x.optString("doc_id").ifBlank { x.optString("name") }, GoogleIds.DOC_MIME)
            val text = x.optString("text").ifBlank { x.optString("body") }
            if (text.isBlank()) "FAILED: text is empty - ask the user what to write."
            else {
                g.post("$DOCS/${enc(id)}:batchUpdate", JSONObject().put("requests", JSONArray().put(
                    JSONObject().put("insertText", JSONObject().put("endOfSegmentLocation", JSONObject()).put("text", "\n" + text)))))
                "Text added to the doc. https://docs.google.com/document/d/$id/edit"
            }
        }
        else -> "unknown action"
    }

    /**
     * 9 दिसंबर 2026: मेल में 'to' = नाम ("रमेश को मेल") -> Google Contacts जुड़ा हो तो वहीं से ईमेल. न मिले = वैसा ही
     * (send साफ़ बताएगा कि ईमेल चाहिए; draft में गलत To: नहीं जाता).
     */
    /** 9 दिसंबर 2026: "खुद को / मुझे / me" = इसी Gmail खाते का पता (Gmail profile से) */
    private fun selfTo(c: Context, g: G, x: JSONObject) {
        if (!GmailSend.isSelf(x.optString("to"))) return
        val mine = ConnectorStore.googleAccount(c, Catalog.GMAIL.id).takeIf { "@" in it }
            ?: try { g.get("$GM/profile").optString("emailAddress") } catch (e: HttpErr) {
                if (e.code == 401) throw e
                DKLog.d("Gmail profile: HTTP ${e.code} | Google: ${GLog.body(e.body)}"); ""
            }
        if ("@" in mine) x.put("to", mine)
    }

    private fun mailTo(c: Context, x: JSONObject) {
        val to = x.optString("to").trim()
        if (to.isEmpty() || "@" in to || GmailSend.isSelf(to)) return
        if (Catalog.CONTACTS !in ConnectorStore.connected(c)) return
        try {
            val r = G(gToken(c, Catalog.CONTACTS)).get("https://people.googleapis.com/v1/people:searchContacts?readMask=names,emailAddresses&pageSize=5&query=" + enc(to))
            val res = r.optJSONArray("results") ?: return
            for (i in 0 until res.length()) {
                val em = res.optJSONObject(i)?.optJSONObject("person")?.optJSONArray("emailAddresses") ?: continue
                val v = em.optJSONObject(0)?.optString("value").orEmpty()
                if ("@" in v) { x.put("to", v); return }
            }
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    private const val YT = "https://www.googleapis.com/youtube/v3"

    private fun youtube(g: G, a: String, x: JSONObject): String {
        return when (a) {
        "search" -> {
            val it = g.get("$YT/search?part=snippet&type=video&maxResults=5&q=" + enc(x.optString("query"))).optJSONArray("items") ?: JSONArray()
            (0 until it.length()).joinToString("\n") { i -> val o = it.getJSONObject(i); val s = o.optJSONObject("snippet")
                "${s?.optString("title")} | ${s?.optString("channelTitle")} | https://youtu.be/${o.optJSONObject("id")?.optString("videoId")}" }.ifBlank { "No videos found." }
        }
        "my_videos" -> {
            val ch = (g.get("$YT/channels?part=contentDetails,statistics,snippet&mine=true").optJSONArray("items") ?: JSONArray()).optJSONObject(0)
                ?: return "No YouTube channel on this Google account."
            val up = ch.optJSONObject("contentDetails")?.optJSONObject("relatedPlaylists")?.optString("uploads").orEmpty()
            val st = ch.optJSONObject("statistics")
            val head = "${ch.optJSONObject("snippet")?.optString("title")}: ${st?.optString("subscriberCount")} subscribers, ${st?.optString("videoCount")} videos, ${st?.optString("viewCount")} views"
            val pl = g.get("$YT/playlistItems?part=snippet&maxResults=10&playlistId=" + enc(up)).optJSONArray("items") ?: JSONArray()
            val ids = (0 until pl.length()).mapNotNull { k -> pl.getJSONObject(k).optJSONObject("snippet")?.optJSONObject("resourceId")?.optString("videoId") }
            val stats = if (ids.isEmpty()) JSONArray() else g.get("$YT/videos?part=snippet,statistics&id=" + enc(ids.joinToString(","))).optJSONArray("items") ?: JSONArray()
            head + "\n" + (0 until stats.length()).joinToString("\n") { i -> val v = stats.getJSONObject(i)
                "${v.optJSONObject("snippet")?.optString("title")} | ${v.optJSONObject("statistics")?.optString("viewCount")} views | ${v.optJSONObject("statistics")?.optString("likeCount")} likes | https://youtu.be/${v.optString("id")}" }
        }
        "playlists" -> {
            val it = g.get("$YT/playlists?part=snippet,contentDetails&mine=true&maxResults=20").optJSONArray("items") ?: JSONArray()
            (0 until it.length()).joinToString("\n") { i -> val o = it.getJSONObject(i)
                "${o.optJSONObject("snippet")?.optString("title")} | ${o.optJSONObject("contentDetails")?.optInt("itemCount")} videos | id=${o.optString("id")}" }.ifBlank { "No playlists." }
        }
        else -> "unknown action"
        }
    }

    // ================================================================ Meta (Facebook Page / Instagram)
    private fun gr(url: String) = Request.Builder().url(url)
    private fun gget(path: String, token: String): JSONObject =
        JSONObject(exec(gr(Graph.BASE + path + (if ('?' in path) "&" else "?") + "access_token=" + enc(token))) { Graph.error(it) })
    private fun gpost(path: String, token: String, form: Map<String, String>): JSONObject {
        val b = okhttp3.FormBody.Builder(); form.forEach { (k, v) -> if (v.isNotBlank()) b.add(k, v) }; b.add("access_token", token)
        return JSONObject(exec(gr(Graph.BASE + path).post(b.build())) { Graph.error(it) })
    }

    /** token से पेज (टोकन सहित) - Settings "जोड़ो" पर भी यही. User token = /me/accounts, Page token = /me */
    fun loadPages(token: String): List<Graph.Page> {
        val f = "id,name,access_token,instagram_business_account{id,username}"
        val list = try { Graph.pages(gget("/me/accounts?limit=50&fields=" + enc(f), token)) } catch (e: HttpErr) { emptyList() }
        if (list.isNotEmpty()) return list
        val me = gget("/me?fields=" + enc("id,name,instagram_business_account{id,username}"), token)
        val ig = me.optJSONObject("instagram_business_account")
        if (!me.has("instagram_business_account") && me.optString("id").isBlank()) return emptyList()
        return listOf(Graph.Page(me.optString("id"), me.optString("name"), token, ig?.optString("id").orEmpty(), ig?.optString("username").orEmpty()))
    }

    private fun meta(c: Context, id: String, a: String, x: JSONObject): String {
        if (a == "insights") return insightsText(if (id == "fb_page") facebookInsights(c, x.optString("page_id")) else instagramInsights(c))
        var pages = ConnectorStore.metaPages(c)
        if (pages.isEmpty()) { pages = loadPages(ConnectorStore.secret(c, "meta_token")); ConnectorStore.setMetaPages(c, pages) }
        if (pages.isEmpty()) return "No Facebook Page found for this token."
        fun page(): Graph.Page = x.optString("page_id").let { pid -> pages.firstOrNull { it.id == pid || it.name.equals(pid, true) } } ?: pages.first()
        return if (id == "fb_page") when (a) {
            "pages" -> pages.joinToString("\n") { "${it.name} | page_id=${it.id}" + (if (it.igId.isNotBlank()) " | Instagram @${it.igUser}" else "") }
            "posts" -> { val p = page(); val d = gget("/${p.id}/posts?limit=8&fields=" + enc("id,message,created_time,permalink_url"), p.token).optJSONArray("data") ?: JSONArray()
                (0 until d.length()).joinToString("\n") { i -> val o = d.getJSONObject(i); "${o.optString("created_time").take(10)} | ${o.optString("message").take(120)} | post_id=${o.optString("id")}" }.ifBlank { "No posts." } }
            "comments" -> { val p = page(); val d = gget("/${enc(x.optString("post_id"))}/comments?limit=20&fields=" + enc("id,message,from,created_time"), p.token).optJSONArray("data") ?: JSONArray()
                (0 until d.length()).joinToString("\n") { i -> val o = d.getJSONObject(i); "${o.optJSONObject("from")?.optString("name") ?: "someone"}: ${o.optString("message").take(150)} | comment_id=${o.optString("id")}" }.ifBlank { "No comments." } }
            "post" -> { val p = page(); val o = gpost("/${p.id}/feed", p.token, mapOf("message" to x.optString("message"), "link" to x.optString("link"))); "Posted on ${p.name} (post_id=${o.optString("id")})." }
            "photo" -> { val p = page(); val o = gpost("/${p.id}/photos", p.token, mapOf("url" to x.optString("image_url"), "caption" to x.optString("caption"))); "Photo posted on ${p.name} (id=${o.optString("post_id").ifBlank { o.optString("id") }})." }
            "reply" -> { val p = page(); val o = gpost("/${enc(x.optString("comment_id"))}/comments", p.token, mapOf("message" to x.optString("message"))); "Replied (id=${o.optString("id")})." }
            else -> "unknown action"
        } else {
            val p = pages.firstOrNull { it.igId.isNotBlank() } ?: return "No Instagram Business/Creator account is linked to your Facebook Page."
            val ig = p.igId; val t = p.token
            when (a) {
                "profile" -> { val o = gget("/$ig?fields=" + enc("username,name,followers_count,follows_count,media_count,biography"), t)
                    "@${o.optString("username")} | ${o.optInt("followers_count")} followers | ${o.optInt("follows_count")} following | ${o.optInt("media_count")} posts\n${o.optString("biography").take(200)}" }
                "media" -> { val d = gget("/$ig/media?limit=8&fields=" + enc("id,caption,media_type,permalink,timestamp,like_count,comments_count"), t).optJSONArray("data") ?: JSONArray()
                    (0 until d.length()).joinToString("\n") { i -> val o = d.getJSONObject(i)
                        "${o.optString("timestamp").take(10)} | ${o.optString("media_type")} | ${o.optInt("like_count")} likes | ${o.optInt("comments_count")} comments | ${o.optString("caption").take(80)} | media_id=${o.optString("id")}" }.ifBlank { "No posts." } }
                "comments" -> { val d = gget("/${enc(x.optString("media_id"))}/comments?fields=" + enc("id,text,username,timestamp"), t).optJSONArray("data") ?: JSONArray()
                    (0 until d.length()).joinToString("\n") { i -> val o = d.getJSONObject(i); "@${o.optString("username")}: ${o.optString("text").take(150)} | comment_id=${o.optString("id")}" }.ifBlank { "No comments." } }
                "publish_image" -> {
                    val url = x.optString("image_url").trim()
                    if (!url.startsWith("https://")) return "Instagram needs a PUBLIC https image URL. For a photo from the phone, use social_media_task (Instagram app) instead."
                    val cont = gpost("/$ig/media", t, mapOf("image_url" to url, "caption" to x.optString("caption"))).optString("id")
                    // कंटेनर तैयार होने तक (आमतौर पर तुरंत) - 10s तक
                    for (i in 0 until 5) {
                        val s = try { gget("/$cont?fields=status_code", t).optString("status_code") } catch (_: Exception) { "" }
                        if (s == "FINISHED" || s.isBlank()) break
                        if (s == "ERROR" || s == "EXPIRED") return "Instagram could not process the image ($s)."
                        Thread.sleep(2000)
                    }
                    "Posted on Instagram @${p.igUser} (media_id=${gpost("/$ig/media_publish", t, mapOf("creation_id" to cont)).optString("id")})."
                }
                "reply" -> { val o = gpost("/${enc(x.optString("comment_id"))}/replies", t, mapOf("message" to x.optString("message"))); "Replied (id=${o.optString("id")})." }
                else -> "unknown action"
            }
        }
    }

    // ================================================================ सोशल रिव्यू (API वाला पक्का तरीका)
    private const val YTA = "https://youtubeanalytics.googleapis.com/v2/reports"
    private fun day(daysAgo: Long) = java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusDays(daysAgo).toString()

    /** YouTube: Data API (हर वीडियो) + Analytics API (watch time, औसत देखा, सब्सक्राइबर, कहाँ से व्यूज़, 28 बनाम पिछले 28 दिन) */
    fun youtubeInsights(c: Context, count: Int = 15): PlatformData {
        val P = Platform.YOUTUBE
        if (Catalog.YOUTUBE !in ConnectorStore.connected(c)) return PlatformData(P, problems = listOf("YouTube कनेक्टर जुड़ा नहीं (सेटिंग्स → कनेक्टर → YouTube)"))
        val problems = mutableListOf<String>()
        return try {
            val g = G(gTokenFor(c, listOf(Catalog.YT_READ), Catalog.YOUTUBE.id))
            val ch = (g.get("$YT/channels?part=contentDetails,statistics,snippet&mine=true").optJSONArray("items") ?: JSONArray()).optJSONObject(0)
                ?: return PlatformData(P, problems = listOf("इस Google खाते पर YouTube चैनल नहीं मिला"))
            val subs = ch.optJSONObject("statistics")?.optString("subscriberCount")?.toLongOrNull()
            val up = ch.optJSONObject("contentDetails")?.optJSONObject("relatedPlaylists")?.optString("uploads").orEmpty()
            val pl = g.get("$YT/playlistItems?part=contentDetails&maxResults=${count.coerceIn(5, 50)}&playlistId=" + enc(up)).optJSONArray("items") ?: JSONArray()
            val ids = (0 until pl.length()).mapNotNull { pl.optJSONObject(it)?.optJSONObject("contentDetails")?.optString("videoId")?.takeIf { v -> v.isNotBlank() } }
            var posts = if (ids.isEmpty()) emptyList() else InsightsApi.ytVideos(g.get("$YT/videos?part=snippet,statistics,contentDetails&id=" + enc(ids.joinToString(","))))
            var acc = Account(period = "कुल", followers = subs, views = ch.optJSONObject("statistics")?.optString("viewCount")?.toLongOrNull())
            // Analytics: नई इजाज़त चाहिए (पहले जुड़े खातों में नहीं होगी)
            try {
                val ga = G(gTokenFor(c, Catalog.YOUTUBE.scopes, Catalog.YOUTUBE.id))
                val m = "views,estimatedMinutesWatched,averageViewDuration,averageViewPercentage,subscribersGained,subscribersLost,likes,comments,shares"
                if (ids.isNotEmpty()) {
                    val by = ga.get("$YTA?ids=channel%3D%3DMINE&startDate=${day(365)}&endDate=${day(0)}&metrics=" + enc(m) +
                        "&dimensions=video&filters=" + enc("video==" + ids.joinToString(",")) + "&sort=-views&maxResults=50")
                    posts = InsightsApi.ytMerge(posts, InsightsApi.ytAnalyticsByVideo(by))
                }
                val tm = "views,estimatedMinutesWatched,subscribersGained,subscribersLost,likes,comments,shares"
                val now = ga.get("$YTA?ids=channel%3D%3DMINE&startDate=${day(28)}&endDate=${day(0)}&metrics=" + enc(tm))
                val before = ga.get("$YTA?ids=channel%3D%3DMINE&startDate=${day(56)}&endDate=${day(29)}&metrics=" + enc(tm))
                acc = InsightsApi.ytTotals(now, before, subs)
                val traffic = try { InsightsApi.ytTraffic(ga.get("$YTA?ids=channel%3D%3DMINE&startDate=${day(28)}&endDate=${day(0)}&metrics=views&dimensions=insightTrafficSourceType&sort=-views")) } catch (_: Exception) { "" }
                if (traffic.isNotBlank()) acc = acc.copy(notes = "पिछले 28 दिन में व्यूज़ कहाँ से: $traffic")
            } catch (e: NeedLogin) {
                problems += "YouTube Analytics की इजाज़त नहीं मिली - सेटिंग्स → कनेक्टर → YouTube → \"खाता जोड़ो\" एक बार फिर दबाएँ (watch time / औसत देखा / सब्सक्राइबर के लिए)"
            } catch (e: Exception) {
                DKLog.d("YouTube Analytics: ${e.javaClass.simpleName} ${e.message?.take(120)}")
                problems += "YouTube Analytics नहीं चला: ${e.message?.take(120)}"
            }
            PlatformData(P, posts.map(InsightsApi::cleanNotes), acc, sources = listOf("YouTube API"), problems = problems)
        } catch (e: NeedLogin) {
            PlatformData(P, problems = listOf("YouTube की इजाज़त फिर से चाहिए - सेटिंग्स → कनेक्टर → YouTube → खाता जोड़ो"))
        } catch (e: Exception) {
            DKLog.d("YouTube insights: ${e.javaClass.simpleName}")
            PlatformData(P, problems = listOf("YouTube API नहीं चला: ${e.message?.take(150)}"))
        }
    }

    private fun metaPagesOrLoad(c: Context): List<Graph.Page> {
        var pages = ConnectorStore.metaPages(c)
        if (pages.isEmpty()) {
            val t = ConnectorStore.secret(c, "meta_token")
            if (t.isBlank()) return emptyList()
            pages = loadPages(t); ConnectorStore.setMetaPages(c, pages)
        }
        return pages
    }

    /** Meta हर कुछ महीने metric बदलता है: पहला चलने वाला सेट */
    private fun metrics(path: String, token: String, sets: List<String>, extra: String = ""): Map<String, Double> =
        InsightsApi.firstWorking(sets) { m -> InsightsApi.metaInsights(gget("$path?metric=" + enc(m) + extra, token)).takeIf { it.isNotEmpty() } } ?: emptyMap()

    /** Instagram Graph API: खाता (28 दिन बनाम पिछले 28) + हाल की रील/पोस्ट के insights */
    fun instagramInsights(c: Context, count: Int = 12): PlatformData {
        val P = Platform.INSTAGRAM
        if (Catalog.INSTAGRAM !in ConnectorStore.connected(c)) return PlatformData(P, problems = listOf("Instagram (Business/Creator) कनेक्टर जुड़ा नहीं"))
        return try {
            val p = metaPagesOrLoad(c).firstOrNull { it.igId.isNotBlank() }
                ?: return PlatformData(P, problems = listOf("Facebook Page से कोई Instagram Business/Creator खाता जुड़ा नहीं"))
            val ig = p.igId; val t = p.token
            val followers = try { gget("/$ig?fields=followers_count", t).optLong("followers_count").takeIf { it > 0 } } catch (_: Exception) { null }
            val media = gget("/$ig/media?limit=${count.coerceIn(3, 25)}&fields=" + enc("id,caption,media_type,media_product_type,timestamp,like_count,comments_count,permalink"), t)
            val posts = InsightsApi.igMedia(media).map { post ->
                val id = post.notes.substringAfter("id=")
                val reel = post.type == "reel"
                val sets = if (reel) listOf(
                    "views,reach,saved,shares,total_interactions,likes,comments,ig_reels_avg_watch_time,ig_reels_video_view_total_time",
                    "views,reach,saved,shares,total_interactions", "reach,saved,shares", "reach")
                else listOf("views,reach,saved,shares,total_interactions,follows", "reach,saved,shares", "reach")
                InsightsApi.igApply(post, metrics("/$id/insights", t, sets))
            }
            val now = System.currentTimeMillis() / 1000
            val dayS = 86_400L
            fun acct(since: Long, until: Long) = metrics("/$ig/insights", t,
                listOf("reach,views,total_interactions,follows_and_unfollows", "reach,views,total_interactions", "reach"),
                "&period=day&metric_type=total_value&since=$since&until=$until")
            val a = InsightsApi.igAccount(acct(now - 28 * dayS, now), followers, acct(now - 56 * dayS, now - 28 * dayS))
            PlatformData(P, posts.map(InsightsApi::cleanNotes), a, sources = listOf("Instagram Graph API (@${p.igUser})"))
        } catch (e: HttpErr) {
            PlatformData(P, problems = listOf("Instagram API: HTTP ${e.code} ${e.message?.take(120)} (token में instagram_manage_insights इजाज़त चाहिए)"))
        } catch (e: Exception) {
            PlatformData(P, problems = listOf("Instagram API नहीं चला: ${e.message?.take(150)}"))
        }
    }

    /** Facebook Page: पेज की पहुँच (28 दिन) + हाल की पोस्ट और रील के insights */
    fun facebookInsights(c: Context, pageId: String = "", count: Int = 10): PlatformData {
        val P = Platform.FACEBOOK
        if (Catalog.FB_PAGE !in ConnectorStore.connected(c)) return PlatformData(P, problems = listOf("Facebook Page कनेक्टर जुड़ा नहीं"))
        return try {
            val pages = metaPagesOrLoad(c)
            val p = pages.firstOrNull { it.id == pageId || it.name.equals(pageId, true) } ?: pages.firstOrNull()
                ?: return PlatformData(P, problems = listOf("इस token से कोई Facebook Page नहीं मिला"))
            val t = p.token
            val info = try { gget("/${p.id}?fields=followers_count,fan_count", t) } catch (_: Exception) { JSONObject() }
            val followers = info.optLong("followers_count").takeIf { it > 0 } ?: info.optLong("fan_count").takeIf { it > 0 }
            val reels = try {
                InsightsApi.fbPosts(gget("/${p.id}/video_reels?limit=${count.coerceIn(3, 25)}&fields=" + enc("id,description,created_time,updated_time,length,permalink_url"), t))
                    .map { it.copy(type = "reel") }
                    .map { r -> InsightsApi.fbApply(r, metrics("/${r.notes.substringAfter("id=")}/video_insights", t, listOf(
                        "blue_reels_play_count,post_impressions_unique,post_video_avg_time_watched,post_video_view_time,post_video_followers",
                        "blue_reels_play_count,post_impressions_unique", "post_video_views,post_video_views_unique", "post_impressions_unique"))) }
            } catch (_: Exception) { emptyList() }
            val posts = try {
                InsightsApi.fbPosts(gget("/${p.id}/posts?limit=${count.coerceIn(3, 25)}&fields=" + enc("id,message,created_time,permalink_url,shares,reactions.summary(true),comments.summary(true)"), t))
                    .map { r -> InsightsApi.fbApply(r, metrics("/${r.notes.substringAfter("id=")}/insights", t, listOf(
                        "post_impressions_unique,post_impressions,post_video_views", "post_total_media_view_unique,post_media_view", "post_impressions_unique"))) }
            } catch (_: Exception) { emptyList() }
            val m = metrics("/${p.id}/insights", t, listOf("page_impressions_unique,page_post_engagements,page_video_views",
                "page_total_media_view_unique,page_post_engagements", "page_post_engagements"), "&period=days_28")
            val a = Account(period = "पिछले 28 दिन", reach = (m["page_impressions_unique"] ?: m["page_total_media_view_unique"])?.toLong(),
                interactions = m["page_post_engagements"]?.toLong(), views = m["page_video_views"]?.toLong(), followers = followers)
            PlatformData(P, (reels + posts).map(InsightsApi::cleanNotes), a, sources = listOf("Facebook Graph API (${p.name})"))
        } catch (e: HttpErr) {
            PlatformData(P, problems = listOf("Facebook API: HTTP ${e.code} ${e.message?.take(120)} (token में read_insights इजाज़त चाहिए)"))
        } catch (e: Exception) {
            PlatformData(P, problems = listOf("Facebook API नहीं चला: ${e.message?.take(150)}"))
        }
    }

    /** DK लाइव (connector_task) के लिए छोटा साफ़ text */
    private fun insightsText(d: PlatformData): String = buildString {
        val a = com.dk.assistant.insights.Insights.analyze(d)
        append(d.platform.en).append(" insights").append(d.sources.joinToString(prefix = " (", postfix = ")")).append('\n')
        if (!d.account.empty) append("account: ").append(d.account.toJson().toString().take(500)).append('\n')
        com.dk.assistant.insights.Insights.ordered(d.posts).take(12).forEach { append("- ").append(it.toJson().toString().take(300)).append('\n') }
        a.findings.forEach { append("* ").append(it).append('\n') }
        if (d.problems.isNotEmpty()) append("problems: ").append(d.problems.joinToString("; "))
    }.ifBlank { "No insights found." }

    // ================================================================ GitHub (कोडिंग एजेंट वाला GitHub.kt)
    private fun github(c: Context, a: String, x: JSONObject): String {
        val gh = com.dk.assistant.GitHub.fromPrefs(c) ?: return "GitHub token missing - सेटिंग्स → कोडिंग एजेंट में GitHub token डालें."
        val repo = x.optString("repo").ifBlank { com.dk.assistant.Prefs.ghRepo(c) }
        fun branch() = x.optString("branch").ifBlank { gh.defaultBranch(repo) }
        return when (a) {
            "repos" -> gh.repos().take(30).joinToString("\n") { "${it.fullName} (${it.branch})" + if (it.private) " private" else "" }.ifBlank { "No repositories." }
            "files" -> gh.tree(repo, branch()).take(200).joinToString("\n") { it.path }
            "read" -> gh.read(repo, x.optString("path"), branch()) ?: "File not found."
            "search" -> gh.search(repo, x.optString("query")).joinToString("\n").ifBlank { "Nothing found." }
            else -> "unknown action"
        }
    }

    // ================================================================ Settings "जाँचो" बटन
    /** हर कनेक्टर का एक छोटा पढ़ने वाला काम - असली जुड़ाव की जाँच */
    /**
     * 9 दिसंबर 2026: पहले सिर्फ़ token लेकर "इजाज़त मिली हुई है" - API बंद हो तब भी. अब Sheets और Docs दोनों से
     * एक असली (न होने वाली id) कॉल: 404 = API चालू + इजाज़त सही, 403 = साफ़ वजह.
     */
    private fun probeSheetsDocs(c: Context, d: ConnectorDef): String = try {
        val g = G(gToken(c, d))
        val out = listOf("Google Sheets" to "$SH/DK_PROBE_0000000000000000000000000", "Google Docs" to "$DOCS/DK_PROBE_0000000000000000000000000").map { (n, u) ->
            try { g.get(u); "$n: चालू" } catch (e: HttpErr) {
                if (e.code == 404 || e.code == 400) "$n: चालू"
                else GErr.parse(e.code, e.body)?.let { GErr.explain(it, n) } ?: "$n: Failed (HTTP ${e.code}) ${e.message}"
            }
        }
        out.joinToString("\n")
    } catch (_: NeedLogin) { "Failed: Google permission needed again - खाता फिर जोड़ें." } catch (e: Exception) { "Failed: ${e.message}" }

    fun probe(c: Context, d: ConnectorDef): String = when (d.id) {
        "drive" -> run(c, d.id, "search", "{\"query\":\"\"}", false, card = false)
        "gmail" -> run(c, d.id, "search", "{\"query\":\"in:inbox\",\"max\":2}", false, card = false)
        "calendar" -> run(c, d.id, "list", "{\"days\":3}", false, card = false)
        "contacts" -> run(c, d.id, "search", "{\"query\":\"a\"}", false, card = false)
        "tasks" -> run(c, d.id, "list", "{}", false, card = false)
        "sheets_docs" -> probeSheetsDocs(c, d)
        "youtube" -> run(c, d.id, "playlists", "{}", false, card = false)
        "github" -> run(c, d.id, "repos", "{}", false, card = false)
        "fb_page" -> run(c, d.id, "pages", "{}", false, card = false)
        "instagram" -> run(c, d.id, "profile", "{}", false, card = false)
        else -> "—"
    }
}
