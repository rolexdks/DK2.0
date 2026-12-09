package com.dk.assistant.connect

import org.json.JSONArray
import org.json.JSONObject

/**
 * 9 दिसंबर 2026 (मालिक: "Gmail से ड्राफ़्ट/भेज नहीं पा रही, Google Tasks की सूची नहीं, Sheets/Docs बना/पढ़ नहीं पा रही").
 *
 * असली वजहें:
 * 1. Live में `connector_task` router (`dk_agent`) के पीछे था और उसका विवरण ~70 अक्षर में कट जाता था -
 *    मॉडल को न जुड़े कनेक्टर दिखते थे, न action के नाम (draft/send/list/sheet_read...) न parameter -> अंदाज़े वाले नाम
 *    ("send_email", "list_tasks", "create_sheet") = "unknown action". अब [Actions.normalize] ऐसे नाम सही action में बदलता है.
 * 2. मॉडल कभी parameter सीधे (to/subject/body) रखता, `args` में नहीं -> खाली मेल. अब [Args2.merge].
 * 3. Sheets/Docs: न नई शीट बनाने का काम था, न नाम से खोजने का - sheet_id चाहिए था जो कोई बोल नहीं सकता.
 *    अब नाम / लिंक भी चलता है ([GoogleIds]) + sheet_create / sheet_find / doc_find / doc_append.
 * 4. Google Cloud में API बंद / इजाज़त कम = HTTP 403 का अंग्रेज़ी संदेश; अब [GErr] साफ़ बताता है क्या करना है.
 *
 * सब pure (सिर्फ़ org.json) -> JVM test ([ConnectorFixDec9Test]).
 */
object Actions {
    private val ALIAS: Map<String, Map<String, String>> = mapOf(
        "gmail" to mapOf(
            "send_email" to "send", "send_mail" to "send", "sendmail" to "send", "email_send" to "send", "mail_send" to "send",
            "send_message" to "send", "compose_send" to "send", "reply" to "send",
            "create_draft" to "draft", "draft_email" to "draft", "draft_mail" to "draft", "save_draft" to "draft", "compose" to "draft",
            "write" to "draft", "write_email" to "draft", "new_draft" to "draft", "drafts_create" to "draft",
            "list" to "search", "inbox" to "search", "find" to "search", "unread" to "search", "list_emails" to "search",
            "list_mails" to "search", "search_email" to "search", "search_mail" to "search", "get_emails" to "search", "messages" to "search",
            "open" to "read", "get" to "read", "read_email" to "read", "read_mail" to "read", "get_message" to "read", "get_email" to "read",
            // 9 दिसंबर 2026: बना ड्राफ़्ट भेजना
            "draft_send" to "send_draft", "send_drafts" to "send_draft", "drafts_send" to "send_draft", "send_saved_draft" to "send_draft"),
        "calendar" to mapOf(
            "events" to "list", "search" to "list", "find" to "list", "get" to "list", "show" to "list", "list_events" to "list",
            "get_events" to "list", "search_events" to "list", "upcoming" to "list", "read" to "list", "day" to "list",
            "create_event" to "create", "add" to "create", "add_event" to "create", "new_event" to "create", "insert" to "create",
            "delete_event" to "delete", "remove" to "delete", "remove_event" to "delete"),
        "tasks" to mapOf(
            "list_tasks" to "list", "get_tasks" to "list", "show" to "list", "show_tasks" to "list", "read" to "list", "get" to "list",
            "all" to "list", "search" to "list", "open_tasks" to "list", "tasks" to "list",
            "create" to "add", "add_task" to "add", "create_task" to "add", "new" to "add", "new_task" to "add", "insert" to "add", "save" to "add",
            "complete" to "done", "finish" to "done", "mark_done" to "done", "complete_task" to "done", "mark_complete" to "done", "completed" to "done",
            "list_lists" to "lists", "tasklists" to "lists", "task_lists" to "lists", "get_lists" to "lists",
            "remove" to "delete", "delete_task" to "delete", "remove_task" to "delete", "erase" to "delete"),
        "sheets_docs" to mapOf(
            "create_sheet" to "sheet_create", "new_sheet" to "sheet_create", "sheet_new" to "sheet_create", "spreadsheet_create" to "sheet_create",
            "create_spreadsheet" to "sheet_create", "sheets_create" to "sheet_create",
            "read_sheet" to "sheet_read", "get_sheet" to "sheet_read", "open_sheet" to "sheet_read", "sheets_read" to "sheet_read", "spreadsheet_read" to "sheet_read",
            "append" to "sheet_append", "add_row" to "sheet_append", "append_row" to "sheet_append", "sheet_write" to "sheet_append",
            "write_sheet" to "sheet_append", "sheet_add" to "sheet_append", "sheets_append" to "sheet_append", "insert_row" to "sheet_append",
            "find_sheet" to "sheet_find", "search_sheet" to "sheet_find", "list_sheets" to "sheet_find", "sheets" to "sheet_find",
            "sheet_search" to "sheet_find", "sheet_list" to "sheet_find", "find_spreadsheet" to "sheet_find",
            "create_doc" to "doc_create", "new_doc" to "doc_create", "document_create" to "doc_create", "create_document" to "doc_create",
            "docs_create" to "doc_create", "doc_new" to "doc_create",
            "read_doc" to "doc_read", "get_doc" to "doc_read", "open_doc" to "doc_read", "document_read" to "doc_read", "read_document" to "doc_read",
            "find_doc" to "doc_find", "search_doc" to "doc_find", "list_docs" to "doc_find", "docs" to "doc_find", "doc_search" to "doc_find",
            "doc_list" to "doc_find", "find_document" to "doc_find",
            "append_doc" to "doc_append", "doc_write" to "doc_append", "write_doc" to "doc_append", "doc_add" to "doc_append", "add_to_doc" to "doc_append"),
    )

    /**
     * मॉडल का लिखा action -> उस कनेक्टर का असली action नाम. मिल जाए = वही नाम, न मिले = जैसा आया (Gate साफ़ गलती देगा).
     * "gmail.send" / "gmail_send" / "Send Email" भी.
     */
    fun normalize(connector: String, tools: List<ToolSpec>, raw: String): String {
        val names = tools.map { it.name }
        val a0 = raw.trim()
        names.firstOrNull { it.equals(a0, true) }?.let { return it }
        var s = a0.lowercase().replace(Regex("[\\s.\\-/]+"), "_").trim('_')
        for (p in listOf(connector, "google_$connector", "gmail", "google", "tasks", "task", "sheets_docs")) {
            if (s.startsWith(p + "_") && s.length > p.length + 1) { s = s.removePrefix(p + "_"); break }
        }
        names.firstOrNull { it == s }?.let { return it }
        ALIAS[connector]?.get(s)?.takeIf { it in names }?.let { return it }
        return a0
    }
}

object Args2 {
    private val OWN = setOf("connector", "action", "args", "confirmed", "tool", "args_json")

    /** connector_task के call में args के बाहर पड़े parameter (to, subject...) भी args में ([Args.parse] वाला ही) */
    fun merge(call: JSONObject): JSONObject {
        val a = Args.parse(call.opt("args"))
        for (k in call.keys()) if (k !in OWN && !a.has(k)) a.put(k, call.get(k))
        return a
    }

    /** sheet की कई पंक्तियाँ: [[..],[..]] = कई, [..] / "a, b" = एक */
    fun rows(v: Any?): JSONArray {
        val parsed: Any? = if (v is String && v.trim().startsWith("[")) try { JSONArray(v.trim()) } catch (_: Exception) { v } else v
        if (parsed is JSONArray && parsed.length() > 0 && (0 until parsed.length()).all { parsed.opt(it) is JSONArray }) return parsed
        val one = Args.row(parsed)
        return if (one.length() == 0) JSONArray() else JSONArray().put(one)
    }
}

object GoogleIds {
    private val URL_ID = Regex("/d/([A-Za-z0-9_-]{20,})")
    private val BARE = Regex("^[A-Za-z0-9_-]{25,}$")

    /** लिंक या असली id -> id; नाम (\"बजट शीट\") = null (नाम से खोजो) */
    fun extract(raw: String?): String? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        URL_ID.find(s)?.let { return it.groupValues[1] }
        return if (BARE.matches(s)) s else null
    }

    const val SHEET_MIME = "application/vnd.google-apps.spreadsheet"
    const val DOC_MIME = "application/vnd.google-apps.document"

    /** Drive files.list का q: उसी तरह की फ़ाइल, नाम में शब्द (खाली = सब हाल की) */
    fun query(name: String, mime: String): String {
        val n = name.trim().replace("\\", "\\\\").replace("'", "\\'")
        return "mimeType = '$mime' and trashed = false" + if (n.isEmpty()) "" else " and name contains '$n'"
    }
}

object TaskLists {
    /** tasklists जवाब में से नाम वाली सूची का id (पूरा मेल पहले, फिर हिस्सा) */
    fun pick(resp: JSONObject, name: String): String? {
        val items = resp.optJSONArray("items") ?: return null
        val n = name.trim().lowercase()
        if (n.isEmpty()) return null
        val all = (0 until items.length()).mapNotNull { items.optJSONObject(it) }
        return (all.firstOrNull { it.optString("title").trim().lowercase() == n }
            ?: all.firstOrNull { it.optString("title").lowercase().contains(n) || n.contains(it.optString("title").lowercase().ifBlank { "\u0000" }) })
            ?.optString("id")
    }

    fun titles(resp: JSONObject): List<String> {
        val items = resp.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { items.optJSONObject(it)?.optString("title") }.filter { it.isNotBlank() }
    }

    /** खुले काम में से नाम से id (task_id न हो / id की जगह नाम आया) */
    fun taskByTitle(resp: JSONObject, title: String): String? {
        val items = resp.optJSONArray("items") ?: return null
        val n = title.trim().lowercase()
        if (n.isEmpty()) return null
        val all = (0 until items.length()).mapNotNull { items.optJSONObject(it) }
        return (all.firstOrNull { it.optString("title").trim().lowercase() == n } ?: all.firstOrNull { it.optString("title").lowercase().contains(n) })?.optString("id")
    }
}

object GErr {
    enum class Type { API_OFF, SCOPE, OTHER }

    data class Info(val type: Type, val api: String, val link: String, val message: String)

    private fun apiName(s: String): String = when {
        s.contains("gmail", true) -> "Gmail API"
        s.contains("tasks", true) -> "Google Tasks API"
        s.contains("sheets", true) -> "Google Sheets API"
        s.contains("docs", true) -> "Google Docs API"
        s.contains("drive", true) -> "Google Drive API"
        s.contains("calendar", true) -> "Google Calendar API"
        s.contains("people", true) -> "People API"
        s.contains("youtube", true) -> "YouTube Data API"
        else -> "यह Google API"
    }

    /** Google का error JSON -> किस तरह की गलती */
    fun parse(code: Int, body: String): Info? {
        val err = try { JSONObject(body).optJSONObject("error") } catch (_: Exception) { null } ?: return null
        val msg = err.optString("message")
        val status = err.optString("status")
        val reasons = StringBuilder()
        err.optJSONArray("errors")?.let { a -> for (i in 0 until a.length()) reasons.append(a.optJSONObject(i)?.optString("reason")).append(' ') }
        var link = ""; var service = ""
        err.optJSONArray("details")?.let { a ->
            for (i in 0 until a.length()) {
                val d = a.optJSONObject(i) ?: continue
                reasons.append(d.optString("reason")).append(' ')
                d.optJSONObject("metadata")?.let { m ->
                    if (link.isBlank()) link = m.optString("activationUrl")
                    if (service.isBlank()) service = m.optString("service")
                }
            }
        }
        val all = "$status $reasons $msg"
        val off = all.contains("SERVICE_DISABLED") || all.contains("accessNotConfigured") ||
            msg.contains("has not been used in project", true) || (msg.contains("is disabled", true) && msg.contains("API", false))
        if (code == 403 && off) return Info(Type.API_OFF, apiName("$service $msg $link"), link, msg)
        val scope = all.contains("ACCESS_TOKEN_SCOPE_INSUFFICIENT") || all.contains("insufficientPermissions") ||
            msg.contains("insufficient authentication scopes", true)
        if (code == 403 && scope) return Info(Type.SCOPE, apiName("$service $msg"), "", msg)
        return null
    }

    /** मॉडल के लिए साफ़ नतीजा (वह user को यही बताए) */
    fun explain(info: Info, title: String): String = when (info.type) {
        Type.API_OFF -> "FAILED: ${info.api} is turned OFF in the Google Cloud project of DK's sign-in, so $title cannot work yet. " +
            "Tell the user: Google Cloud Console → APIs & Services → Library → '${info.api}' → Enable (जिस project का OAuth client DK में है), फिर 2-3 मिनट बाद दोबारा बोलें." +
            (if (info.link.isNotBlank()) " Link: ${info.link}" else "")
        Type.SCOPE -> "FAILED: $title permission is missing for this account. Tell the user: सेटिंग्स → कनेक्टर → $title → डिस्कनेक्ट करके फिर खाता जोड़ें और सारी इजाज़त (checkbox) टिक करें."
        Type.OTHER -> "FAILED: ${info.message.take(200)}"
    }
}
