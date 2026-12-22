package com.dk.assistant.connect

import android.content.Context

/**
 * 9 दिसंबर 2026 (मालिक: "सारे कनेक्टर connected दिखते हैं पर काम नहीं करते; DK की हर कमांड के लिए ये टूल एजेंट की सूची में हों,
 * 'कैलेंडर देखो' / 'मेल भेजो' पर सामान्य जवाब नहीं, सही टूल चले"):
 * जड़: connector_task सिर्फ़ DK लाइव (आवाज़ वाले Gemini Live) में था. लिखकर / आम कमांड वाला एजेंट ([com.dk.assistant.BrainManager])
 * इन्हें जानता ही नहीं था = AI अंदाज़े से "कुछ नहीं है" बोल देता था. अब उसी एजेंट की action-सूची में {"type":"connector"} -
 * जुड़े कनेक्टर और उनके काम ([ToolText.describe] वाली ही सूची), चलाता है [com.dk.assistant.DKAccessibilityService.perform].
 */
object ConnectorAgent {
    const val TYPE = "connector"

    fun prompt(c: Context): String = try {
        val desc = ToolText.describe(ConnectorStore.connected(c), ConnectorStore.mcpServers(c).associate { it.id to (it.name to it.tools) })
        // 22 दिसंबर 2026 (मालिक: "Gmail जुड़ा है या नहीं, सच बताए"): असली हाल हमेशा, कुछ न जुड़ा हो तब भी ([ConnectorStatus])
        statusBlock(c) + if (desc == null) "" else block(desc, java.time.LocalDate.now(GCal.ZONE).toString())
    } catch (e: Exception) { com.dk.assistant.Quiet.note(e); "" }

    fun statusBlock(c: Context): String = "\n\n" + ConnectorStatus.block(c,
        "reply with {\"type\":\"${ConnectorStatus.TYPE}\",\"connector\":\"gmail\"} (set \"done\": true)")

    /** शुद्ध (test होता है) */
    fun block(desc: String, today: String): String = "\n\nCONNECTED ACCOUNTS (the user's own Google account etc. - REAL data, never guess it):\n" +
        "{\"type\":\"connector\",\"connector\":\"calendar\",\"action\":\"list\",\"args\":{\"date\":\"2026-12-16\"},\"confirmed\":false}\n" +
        "Use this action (set \"done\": false) WHENEVER the user asks about his mail, calendar / dates / birthdays / meetings, tasks, " +
        "Drive files, sheets, docs, contacts, YouTube or GitHub - e.g. 'कैलेंडर देखो', '16 दिसंबर को क्या है', 'मेल भेजो', 'टास्क जोड़ो'. " +
        "Never answer such a question from your own guess; the result comes back next turn - then tell him exactly what it says. " +
        "Today is $today (Asia/Kolkata). For a spoken day give args.date (2026-12-16, 16 December, tomorrow). " +
        "Sending mail: make the text, ask once with {\"type\":\"ask\"} ('भेज दूँ?'), and only after a clear yes call gmail send (or send_draft) with confirmed=true; then say the Gmail message_id. " +
        "If a result starts with FAILED, tell the user that exact problem (do not say done).\n" + desc
}
