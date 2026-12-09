package com.dk.assistant.connect

import com.dk.assistant.LiveDiet
import com.dk.assistant.LiveToolSlim
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 9 दिसंबर 2026: Gmail ड्राफ़्ट/भेजो, Google Tasks सूची, Sheets/Docs बनाओ/पढ़ो - जुड़े कनेक्टर सच में चलें */
class ConnectorFixDec9Test {

    // ---- 1. Live: connector_task router के पीछे नहीं, पूरा विवरण
    private fun liveTools(): JSONArray {
        val desc = ToolText.describe(listOf(Catalog.GMAIL, Catalog.TASKS, Catalog.SHEETS_DOCS)) ?: error("desc")
        val decls = JSONArray()
            .put(JSONObject().put("name", "phone_task").put("description", "phone").put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject().put("request", JSONObject().put("type", "STRING")))))
            .put(JSONObject().put("name", "coding_task").put("description", "code").put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject().put("task", JSONObject().put("type", "STRING")))))
            .put(ConnectorTool.declarationFor(desc))
        return JSONArray().put(JSONObject().put("functionDeclarations", decls))
    }

    private fun decl(tools: JSONArray, name: String): JSONObject? {
        val d = tools.getJSONObject(0).getJSONArray("functionDeclarations")
        return (0 until d.length()).map { d.getJSONObject(it) }.firstOrNull { it.optString("name") == name }
    }

    @Test fun connectorTask_isCore_withFullActionList() {
        assertTrue(ToolText.NAME in LiveToolSlim.KEEP_IF_PRESENT)
        val tools = liveTools(); val full = JSONArray(tools.toString())
        val r = LiveToolSlim.slimInPlace(tools, true)
        assertFalse(ToolText.NAME in r.routed)
        assertTrue("coding_task" in r.routed)   // बाकी router वैसा ही
        LiveDiet.tools(tools, full)
        val d = decl(tools, ToolText.NAME)
        assertNotNull(d)
        val text = d?.optString("description").orEmpty()
        for (w in listOf("gmail:", "draft(to,subject,body)", "send(to,subject,body)[ASK FIRST]", "tasks:", "list(list)", "lists()",
                "sheets_docs:", "sheet_create", "sheet_find", "doc_create", "doc_read")) assertTrue(w, text.contains(w))
    }

    // ---- 2. अंदाज़े वाले action नाम
    @Test fun actionAliases_mapToRealActions() {
        fun n(c: ConnectorDef, a: String) = Actions.normalize(c.id, c.tools, a)
        assertEquals("send", n(Catalog.GMAIL, "send_email"))
        assertEquals("send", n(Catalog.GMAIL, "Send Email"))
        assertEquals("send", n(Catalog.GMAIL, "gmail.send"))
        assertEquals("draft", n(Catalog.GMAIL, "create_draft"))
        assertEquals("draft", n(Catalog.GMAIL, "DRAFT"))
        assertEquals("search", n(Catalog.GMAIL, "list_emails"))
        assertEquals("list", n(Catalog.TASKS, "list_tasks"))
        assertEquals("add", n(Catalog.TASKS, "create_task"))
        assertEquals("done", n(Catalog.TASKS, "complete"))
        assertEquals("lists", n(Catalog.TASKS, "tasklists"))
        assertEquals("sheet_create", n(Catalog.SHEETS_DOCS, "create_sheet"))
        assertEquals("sheet_create", n(Catalog.SHEETS_DOCS, "create_spreadsheet"))
        assertEquals("sheet_read", n(Catalog.SHEETS_DOCS, "read_sheet"))
        assertEquals("sheet_append", n(Catalog.SHEETS_DOCS, "add_row"))
        assertEquals("doc_create", n(Catalog.SHEETS_DOCS, "create_document"))
        assertEquals("doc_find", n(Catalog.SHEETS_DOCS, "list_docs"))
        // पहचान न हो = जैसा आया (Gate साफ़ गलती दे)
        assertEquals("explode", n(Catalog.GMAIL, "explode"))
        assertTrue(Gate.check("gmail", Catalog.GMAIL.tools, n(Catalog.GMAIL, "explode"), JSONObject(), true) is Gate.Verdict.Bad)
    }

    @Test fun aliasedSend_stillAsksFirst() {
        val a = Actions.normalize("gmail", Catalog.GMAIL.tools, "send_email")
        assertTrue(Gate.check("gmail", Catalog.GMAIL.tools, a, JSONObject().put("to", "a@b.com"), false) is Gate.Verdict.Ask)
        assertTrue(Gate.check("gmail", Catalog.GMAIL.tools, a, JSONObject().put("to", "a@b.com"), true) is Gate.Verdict.Go)
        val d = Actions.normalize("gmail", Catalog.GMAIL.tools, "create_draft")
        assertTrue(Gate.check("gmail", Catalog.GMAIL.tools, d, JSONObject(), false) is Gate.Verdict.Go)
    }

    // ---- 3. args बाहर पड़े हों
    @Test fun flatParams_mergedIntoArgs() {
        val call = JSONObject().put("connector", "gmail").put("action", "draft").put("to", "a@b.com").put("subject", "Hi").put("body", "नमस्ते")
        val a = Args2.merge(call)
        assertEquals("a@b.com", a.getString("to")); assertEquals("नमस्ते", a.getString("body"))
        assertFalse(a.has("connector")); assertFalse(a.has("action"))
        val call2 = JSONObject().put("args", "{\"to\":\"x@y.com\"}").put("to", "other@z.com").put("subject", "S")
        val b = Args2.merge(call2)
        assertEquals("x@y.com", b.getString("to"))   // args वाला जीतता
        assertEquals("S", b.getString("subject"))
    }

    @Test fun rows_singleAndMany() {
        assertEquals(1, Args2.rows("a, b, c").length())
        assertEquals(3, Args2.rows("a, b, c").getJSONArray(0).length())
        assertEquals(2, Args2.rows("[[\"a\",\"b\"],[\"c\",\"d\"]]").length())
        assertEquals(1, Args2.rows(JSONArray().put("x").put("y")).length())
        assertEquals(0, Args2.rows(null).length())
    }

    // ---- 4. शीट/डॉक: लिंक, id, नाम
    @Test fun googleIds_fromLinkIdOrName() {
        val id = "1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-ab"
        assertEquals(id, GoogleIds.extract("https://docs.google.com/spreadsheets/d/$id/edit#gid=0"))
        assertEquals(id, GoogleIds.extract("https://docs.google.com/document/d/$id/edit"))
        assertEquals(id, GoogleIds.extract(id))
        assertNull(GoogleIds.extract("बजट शीट"))
        assertNull(GoogleIds.extract("Budget 2026"))
        assertNull(GoogleIds.extract(""))
        val q = GoogleIds.query("Ram's list", GoogleIds.SHEET_MIME)
        assertTrue(q.contains("mimeType = 'application/vnd.google-apps.spreadsheet'"))
        assertTrue(q.contains("name contains 'Ram\\'s list'"))
        assertFalse(GoogleIds.query("", GoogleIds.DOC_MIME).contains("name contains"))
    }

    @Test fun sheetsDocs_hasCreateAndFind_oldActionsKept() {
        val n = Catalog.SHEETS_DOCS.tools.map { it.name }
        for (a in listOf("sheet_read", "sheet_append", "doc_create", "doc_read", "sheet_create", "sheet_find", "doc_find", "doc_append")) assertTrue(a, a in n)
        assertTrue(Catalog.SD_FIND in Catalog.SHEETS_DOCS.scopes)
        assertTrue(Catalog.SHEETS_DOCS.tools.none { it.risky })
        val t = Catalog.TASKS.tools.map { it.name }
        assertTrue(t.containsAll(listOf("list", "add", "done", "lists")))
    }

    // ---- 5. Tasks की सूचियाँ
    @Test fun taskLists_pickByName() {
        val r = JSONObject().put("items", JSONArray()
            .put(JSONObject().put("id", "L1").put("title", "My Tasks"))
            .put(JSONObject().put("id", "L2").put("title", "Shopping"))
            .put(JSONObject().put("id", "L3").put("title", "Office work")))
        assertEquals("L2", TaskLists.pick(r, "shopping"))
        assertEquals("L3", TaskLists.pick(r, "office"))
        assertNull(TaskLists.pick(r, "gym"))
        assertEquals(listOf("My Tasks", "Shopping", "Office work"), TaskLists.titles(r))
        val tasks = JSONObject().put("items", JSONArray().put(JSONObject().put("id", "T1").put("title", "दूध लाना")).put(JSONObject().put("id", "T2").put("title", "Bill pay karna")))
        assertEquals("T1", TaskLists.taskByTitle(tasks, "दूध लाना"))
        assertEquals("T2", TaskLists.taskByTitle(tasks, "bill"))
        assertNull(TaskLists.taskByTitle(tasks, "gym"))
    }

    // ---- 6. Google की गलती साफ़
    @Test fun apiDisabled_explainedClearly() {
        val body = """{"error":{"code":403,"message":"Google Tasks API has not been used in project 123 before or it is disabled. Enable it by visiting https://console.developers.google.com/apis/api/tasks.googleapis.com/overview?project=123 then retry.","status":"PERMISSION_DENIED",
            "details":[{"@type":"type.googleapis.com/google.rpc.ErrorInfo","reason":"SERVICE_DISABLED","metadata":{"service":"tasks.googleapis.com","activationUrl":"https://console.developers.google.com/apis/api/tasks.googleapis.com/overview?project=123"}}]}}"""
        val i = GErr.parse(403, body)
        assertEquals(GErr.Type.API_OFF, i?.type)
        assertEquals("Google Tasks API", i?.api)
        val msg = GErr.explain(i ?: error("info"), "Google Tasks")
        assertTrue(msg.startsWith("FAILED:")); assertTrue(msg.contains("Enable")); assertTrue(msg.contains("tasks.googleapis.com"))
    }

    @Test fun scopeMissing_saysReconnect() {
        val body = """{"error":{"code":403,"message":"Request had insufficient authentication scopes.","status":"PERMISSION_DENIED","details":[{"reason":"ACCESS_TOKEN_SCOPE_INSUFFICIENT"}]}}"""
        val i = GErr.parse(403, body)
        assertEquals(GErr.Type.SCOPE, i?.type)
        assertTrue(GErr.explain(i ?: error("info"), "Gmail").contains("डिस्कनेक्ट"))
        assertNull(GErr.parse(404, """{"error":{"code":404,"message":"Requested entity was not found.","status":"NOT_FOUND"}}"""))
        assertNull(GErr.parse(403, "not json"))
    }

    // ---- 7. Gmail: बिना पते का ड्राफ़्ट
    @Test fun draftWithoutTo_hasNoEmptyToHeader() {
        val mime = String(java.util.Base64.getUrlDecoder().decode(Gmail.raw("", "Hello", "body")), Charsets.UTF_8)
        assertFalse(mime.contains("To:"))
        assertTrue(mime.startsWith("Subject: Hello\r\n"))
        val m2 = String(java.util.Base64.getUrlDecoder().decode(Gmail.raw("a@b.com", "नमस्ते", "हिंदी")), Charsets.UTF_8)
        assertTrue(m2.startsWith("To: a@b.com\r\n")); assertTrue(m2.contains("=?UTF-8?B?"))
    }

    @Test fun toolText_tellsModelHonesty() {
        val d = ToolText.describe(listOf(Catalog.GMAIL)).orEmpty()
        assertTrue(d.contains("Say done ONLY when the result says it was done"))
        assertTrue(d.contains("link or the file's name"))
    }
}
