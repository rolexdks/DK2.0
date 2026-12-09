package com.dk.assistant.connect

import org.json.JSONObject

/**
 * 9 दिसंबर 2026 (मालिक: "गूगल का असली रिस्पॉन्स और एरर लॉग में छापो, कोई एरर चुपचाप नहीं, एरर स्क्रीन पर साफ़ दिखे"):
 * लॉग / स्क्रीन के लिए Google का जवाब छोटा करना. Token कभी नहीं (URL में access_token / key हो तो छिपा).
 * शुद्ध हिस्सा - JVM test [ConnectorShowTest].
 */
object GLog {
    private const val MAX = 1500
    private val SECRET = Regex("(access_token|key|token)=[^&\\s]+", RegexOption.IGNORE_CASE)
    private val BEARER = Regex("(?i)bearer\\s+[A-Za-z0-9._\\-]+")

    fun url(u: String): String = SECRET.replace(u, "$1=***").take(300)

    fun body(b: String): String = BEARER.replace(b, "Bearer ***").replace(Regex("\\s+"), " ").trim().take(MAX).ifBlank { "(खाली)" }

    /** स्क्रीन / मॉडल के लिए असली Google गलती: "Google: HTTP 403 PERMISSION_DENIED - <message>" */
    fun raw(code: Int, body: String): String {
        val e = try { JSONObject(body).optJSONObject("error") } catch (_: Exception) { null }
        val status = e?.optString("status").orEmpty()
        val msg = e?.optString("message").orEmpty().ifBlank { body.replace(Regex("\\s+"), " ").take(200) }
        return "\n[Google: HTTP $code" + (if (status.isNotBlank()) " $status" else "") + (if (msg.isNotBlank()) " - ${msg.take(250)}" else "") + "]"
    }
}

/** Gmail भेजने का नतीजा - Google का message id ज़रूर (मालिक: "message id दिखाओ ताकि पक्का हो कि मेल गया") */
object GmailSend {
    private val SELF = setOf("me", "myself", "self", "खुद", "ख़ुद", "मुझे", "मैं", "मेरे को", "khud", "mujhe", "मेरा", "अपने आप को", "apne aap")

    fun isSelf(to: String): Boolean = to.trim().lowercase() in SELF

    /** messages.send / drafts.send का जवाब: id + threadId + labelIds (SENT) */
    fun sent(to: String, o: JSONObject): String {
        val id = o.optString("id"); val th = o.optString("threadId")
        val labels = o.optJSONArray("labelIds")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        if (id.isBlank()) return "FAILED: Gmail did not return a message id - the mail may NOT have been sent. Google said: " + GLog.body(o.toString()).take(300)
        return "SENT" + (if (to.isNotBlank()) " to $to" else "") + ". Gmail message_id=$id" +
            (if (th.isNotBlank()) ", thread_id=$th" else "") + (if (labels.isNotEmpty()) ", labels=${labels.joinToString(",")}" else "") +
            ". Tell the user it was sent and say this message id."
    }
}

/**
 * चलाए गए टूल का कार्ड (मालिक: "चलाए गए टूल का नाम और नतीजा स्क्रीन पर कार्ड में दिखे").
 * चैट में एक निशान वाला संदेश ([MARK]) - चैट स्क्रीन इसे बुलबुले की जगह कार्ड बनाती है ([ToolCardView]).
 */
object ToolCard {
    const val MARK = "[DK_TOOL]"
    private const val MAX = 1800

    data class Card(val tool: String, val ok: Boolean, val ask: Boolean, val result: String)

    fun ok(result: String): Boolean = !failed(result) && !asks(result)
    fun failed(result: String): Boolean = result.trimStart().let { it.startsWith("FAILED") || it.contains("[Google: HTTP") }
    fun asks(result: String): Boolean = result.trimStart().startsWith("NEEDS USER CHOICE")

    fun text(connector: String, action: String, result: String): String =
        MARK + "$connector.$action" + "\n" + result.trim().take(MAX)

    fun parse(t: String): Card? {
        if (!t.startsWith(MARK)) return null
        val body = t.removePrefix(MARK)
        val tool = body.substringBefore('\n').trim()
        val r = body.substringAfter('\n', "").trim()
        return Card(tool, ok(r), asks(r), r)
    }

    /** स्क्रीन पर कैसा दिखे: हेडर (टूल + पास / फ़ेल / पूछना) */
    fun title(c: Card): String = "टूल: ${c.tool}  •  " + when {
        c.ask -> "आपकी हाँ चाहिए"
        c.ok -> "पास"
        else -> "फ़ेल"
    }

    fun post(connector: String, action: String, result: String) {
        com.dk.assistant.DKState.addQuiet(text(connector, action, result))
    }
}
