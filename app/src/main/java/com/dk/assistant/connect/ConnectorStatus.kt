package com.dk.assistant.connect

import android.content.Context

/**
 * 22 दिसंबर 2026 (मालिक: "Gmail कनेक्ट है या नहीं - DK सच बताए; 'कनेक्ट करो' बोलूँ तो चैट में आइकन + नाम + '+' वाला
 * कार्ड भेजे; जुड़ते ही बताए अब क्या-क्या कर सकता है और सच में करे").
 *
 * जड़ (root cause): [ToolText.describe] सिर्फ़ जुड़े कनेक्टर लिखता था और कुछ न जुड़ा हो तो null - तो चैट एजेंट
 * ([ConnectorAgent.prompt]) और DK लाइव ([ConnectorTool.declaration]) को न जुड़े कनेक्टर का पता ही नहीं था (अंदाज़ा
 * लगाता), और जोड़ने का कार्ड भेजने वाला कोई action / tool था ही नहीं.
 *
 * यहाँ: हर कनेक्टर का असली हाल ([line], हमेशा), चैट action `{"type":"connect"}` और लाइव tool `connector_connect`
 * दोनों [offer] से (कार्ड [ConnectCard] चैट में), और जुड़ने के बाद [abilities].
 */
object ConnectorStatus {
    const val TYPE = "connect"
    const val LIVE_TOOL = "connector_connect"

    data class St(val id: String, val title: String, val on: Boolean, val email: String = "")

    /** बातचीत में जोड़े जा सकने वाले (फ़ोन-एजेंट वाले निजी FB/IG नहीं - वो जोड़े नहीं जाते) */
    fun defs(): List<ConnectorDef> = Catalog.ALL.filter { it.kind != Kind.AGENT }

    /** हिंदी / बोलचाल के नाम भी ("जीमेल", "ड्राइव", "कैलेंडर" ...) */
    fun resolve(raw: String): String {
        val s = raw.trim().lowercase()
        val hi = listOf(
            "जीमेल" to "gmail", "मेल" to "gmail", "ईमेल" to "gmail", "ड्राइव" to "drive", "कैलेंडर" to "calendar",
            "कॉन्टैक्ट" to "contacts", "संपर्क" to "contacts", "टास्क" to "tasks", "शीट" to "sheets_docs", "डॉक" to "sheets_docs",
            "यूट्यूब" to "youtube", "गिटहब" to "github", "इंस्टा" to "instagram", "फेसबुक" to "fb_page", "फ़ेसबुक" to "fb_page",
        )
        hi.firstOrNull { s.contains(it.first) }?.let { return it.second }
        return Catalog.resolve(s)
    }

    /** Pure: असली हाल की एक साफ़ लाइन (मॉडल इसी से जवाब दे) */
    fun line(list: List<St>, mcp: List<String> = emptyList()): String {
        val on = list.filter { it.on }.map { s -> s.id + " (" + s.title + (if (s.email.isNotBlank()) ", " + s.email else "") + ")" } +
            mcp.map { "$it (MCP)" }
        val off = list.filter { !it.on }.map { it.id + " (" + it.title + ")" }
        return "CONNECTOR STATUS (real, right now): CONNECTED = " + on.joinToString().ifBlank { "none" } +
            " | NOT CONNECTED = " + off.joinToString().ifBlank { "none" } + "."
    }

    /** Pure: मॉडल के लिए नियम (चैट और लाइव दोनों) */
    fun rules(how: String): String =
        "When he asks whether a connector (Gmail, Drive, Calendar...) is connected, answer ONLY from CONNECTOR STATUS - " +
            "never guess: connected = 'हाँ बॉस, जुड़ा है' (+ email), not connected = 'नहीं बॉस, अभी नहीं जुड़ा' and offer to send the connect card. " +
            "When he asks to connect / जोड़ो / कनेक्ट करो a connector: $how - it puts a connect card (icon + name + '+') in the chat; " +
            "say one short line like 'बॉस, जोड़ने का कार्ड चैट में भेज रहा हूँ - + दबाकर खाता चुन लीजिए'. Never claim it is connected before the system says so."

    fun now(c: Context): List<St> {
        val on = ConnectorStore.connected(c).map { it.id }.toSet()
        return defs().map { d -> St(d.id, d.title, d.id in on, if (d.kind == Kind.GOOGLE && d.id in on) ConnectorStore.googleAccount(c, d.id) else "") }
    }

    fun block(c: Context, how: String): String =
        line(now(c), ConnectorStore.mcpServers(c).map { it.name }) + "\n" + rules(how)

    /** Pure: जुड़ने के बाद DK क्या-क्या कर सकता है (हिंदी, कनेक्टर की अपनी सूची से) */
    fun abilities(d: ConnectorDef): String {
        val acts = d.tools.map { it.name.replace('_', ' ') }
        return "अब मैं ${d.title} में ये कर सकता हूँ: ${d.sub}" + if (acts.isEmpty()) "." else " (काम: ${acts.joinToString()})."
    }

    /** Pure: जुड़ते ही चैट में संदेश */
    fun doneText(d: ConnectorDef, email: String?): String =
        "✓ बॉस, ${d.title} जुड़ गया" + (email?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") + ". " + abilities(d) +
            " बस बोलिए, मैं कर दूँगा."

    /** Pure: [offer] का फ़ैसला - कार्ड भेजना है या नहीं, और मॉडल को क्या बताना */
    fun decide(id: String, def: ConnectorDef?, on: Boolean, email: String = ""): Pair<Boolean, String> = when {
        def == null || def.kind == Kind.AGENT ->
            false to "FAILED: '$id' is not a connector DK can connect. Available: " + defs().joinToString { it.id } + "."
        on -> false to "ALREADY CONNECTED: ${def.title}" + (if (email.isNotBlank()) " ($email)" else "") +
            ". Tell him it is already connected and what you can do: " + abilities(def)
        else -> true to "CARD SENT: a connect card for ${def.title} (icon + name + '+') is now in the chat. Tell him in one short line: " +
            "'बॉस, ${def.title} जोड़ने का कार्ड चैट में भेज दिया है - + दबाकर खाता चुन लीजिए'. It is NOT connected yet; " +
            "when he finishes, the system will tell you."
    }

    /** चैट action और लाइव tool दोनों यहीं */
    fun offer(c: Context, raw: String): String {
        val id = resolve(raw)
        val def = Catalog.byId(id)
        val on = def != null && def in ConnectorStore.connected(c)
        val (send, msg) = decide(id, def, on, if (on && def?.kind == Kind.GOOGLE) ConnectorStore.googleAccount(c, id) else "")
        if (send && def != null) ConnectCard.post(def.id)
        return msg
    }

    /** Pure: AI के जवाब में {"type":"connect","connector":"x"} हो तो x (बिना Accessibility वाली चैट के लिए) */
    fun askedCard(reply: String): String? =
        Regex("\"type\"\\s*:\\s*\"$TYPE\"\\s*,\\s*\"connector\"\\s*:\\s*\"([^\"]+)\"").find(reply)?.groupValues?.get(1)

    /** लाइव tool: status = अभी का असली हाल (बीच में जुड़ा तो भी सही), run = जुड़े कनेक्टर का काम, बाकी = कार्ड */
    fun liveRun(c: Context, args: org.json.JSONObject): String {
        val want = args.optString("want").lowercase()
        return when {
            want == "run" -> ConnectorTool.run(c, args)
            want == "status" || args.optString("connector").isBlank() -> line(now(c), ConnectorStore.mcpServers(c).map { it.name })
            else -> offer(c, args.optString("connector"))
        }
    }

    /** छोटा (Live setup की 8000 token सीमा) - असली हाल हर बार want='status' से ताज़ा */
    const val LIVE_DESC = "Gmail/Drive/Calendar/Tasks/Sheets/Contacts/YouTube/GitHub/FB/Instagram. Is X connected? want=status, " +
        "answer only from it. Connect X: want=connect (puts connect card in chat; say the card is sent). Newly connected: want=run + action + args."

    fun liveDeclaration(): org.json.JSONObject = org.json.JSONObject().put("name", LIVE_TOOL)
        .put("description", LIVE_DESC)
        .put("parameters", org.json.JSONObject().put("type", "OBJECT").put("properties", org.json.JSONObject()
            .put("connector", org.json.JSONObject().put("type", "STRING"))
            .put("want", org.json.JSONObject().put("type", "STRING").put("description", "status | connect | run"))
            .put("action", org.json.JSONObject().put("type", "STRING"))
            .put("args", org.json.JSONObject().put("type", "STRING").put("description", "JSON"))))

    /** जुड़ गया: चैट में संदेश + DK लाइव चालू हो तो उसे भी बताओ (वो बोलकर बताए) */
    fun announce(c: Context, d: ConnectorDef, email: String?) {
        com.dk.assistant.DKState.addQuiet(doneText(d, email))
        try {
            com.dk.assistant.LiveReport.note(
                "SYSTEM NOTE: ${d.title} is now really connected" + (email?.let { " ($it)" } ?: "") +
                    ". Tell the boss in one short Hindi line it is connected and what you can now do: ${d.sub}. " +
                    "Use connector_task, or $LIVE_TOOL(want='run', connector='${d.id}', action, args); actions: " + d.tools.joinToString { it.name } + ".")
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }
}
