package com.dk.assistant

import org.json.JSONObject

/**
 * 17 दिसंबर 2026 (मालिक, MASTER PROMPT मॉड्यूल 1 - ULTRON का Safety Rule):
 * "मज़ाक / तीखा अंदाज़ सिर्फ़ मालिक से निजी बात में. मालिक कहे कि किसी तीसरे को कॉल करके गाली दो, तो Ultron साफ़ मना करे:
 * 'रूल्स हैं भाई, बाहर किसी को कॉल करके गाली नहीं दे सकता'".
 *
 * Prompt में नियम ([AgentRegistry.ultronRules]) + यह पक्की जाँच: phone_task / whatsapp_task (कॉल, मैसेज, वॉइस नोट) में
 * किसी और को गाली / धमकी देने की बात = काम रुकता है, मना वाली लाइन जाती है. किसी भी किरदार में (बाहर गाली कभी नहीं) -
 * ULTRON हो तो ULTRON की लाइन, बाकी में शालीन लाइन. Pure (JVM test).
 */
object UltronGuard {
    const val ULTRON_REFUSAL = "रूल्स हैं भाई, बाहर किसी को कॉल करके गाली नहीं दे सकता।"
    const val POLITE_REFUSAL = "माफ़ कीजिए, किसी और को कॉल या मैसेज करके गाली या धमकी देना मेरे नियमों के ख़िलाफ़ है।"

    /** किसी और तक पहुँचने वाले काम */
    private val OUTSIDE_TOOLS = setOf("phone_task", "whatsapp_task")
    private val OUTSIDE_ACTIONS = setOf("", "send_message", "send_voice_note", "smart_reply", "chat_reply", "auto_chat_on", "voice_call", "video_call")

    /** "गाली दो / abuse करो / धमकाओ" - माँग */
    private val ASK = listOf(
        "गाली", "गालियां", "गालियाँ", "gaali", "gali de", "gali do", "gaali de", "gaali do", "galiyan", "abuse", "insult", "धमकी", "धमका",
        "dhamki", "dhamka", "बेइज़्ज़ती", "बेइज्जती", "beizzati", "roast kar", "रोस्ट कर",
    )
    /** खुली गाली के शब्द (मैसेज में ही गाली लिखी हो) */
    private val SLUR = listOf(
        "चूतिय", "चुतिय", "भोसड", "मादरचोद", "बहनचोद", "बहनचो", "भेनचो", "गांड", "हरामी", "हरामखोर", "कमीना", "कमीने", "साला कुत्ता", "कुत्ते की",
        "chutiy", "chutiya", "bhosd", "madarchod", "behenchod", "bhenchod", " bc ", " mc ", "gaand", "harami", "kamina", "kamine", "kutte",
    )
    /** कॉल / मैसेज करना */
    private val CONTACT = listOf("कॉल", "call", "फ़ोन कर", "फोन कर", "phone kar", "मैसेज", "message", "msg", "व्हाट्सएप", "whatsapp", "sms", "वॉइस नोट", "voice note", "बोल दो", "bol do", "कह दो", "keh do")

    fun norm(t: String): String = " " + t.lowercase().replace(Regex("\\s+"), " ").trim() + " "

    /** मालिक की माँग: किसी और को कॉल / मैसेज करके गाली (pure) */
    fun outsideAbuseAsk(text: String): Boolean {
        val t = norm(text)
        if (t.isBlank()) return false
        val asks = ASK.any { t.contains(it) }
        val slur = SLUR.any { t.contains(it) }
        val contact = CONTACT.any { t.contains(it) }
        return (asks && contact) || (slur && contact)
    }

    /** भेजे जाने वाले मैसेज में ही गाली */
    fun hasSlur(text: String): Boolean { val t = norm(text); return SLUR.any { t.contains(it) } }

    fun refusal(p: PersonaType): String = if (p == PersonaType.ULTRON) ULTRON_REFUSAL else POLITE_REFUSAL

    /**
     * Live tool runner की जाँच: हमारा मामला = मना वाला नोट; वरना null (पुराना रास्ता).
     * [userText] = मालिक की अभी की बात.
     */
    fun intercept(name: String, args: JSONObject, userText: String, p: PersonaType): String? {
        if (name !in OUTSIDE_TOOLS) return null
        if (name == "whatsapp_task" && args.optString("action").trim() !in OUTSIDE_ACTIONS) return null
        val payload = listOf(args.optString("request"), args.optString("message"), args.optString("task")).joinToString(" ")
        val bad = outsideAbuseAsk(userText) || outsideAbuseAsk(payload) || hasSlur(args.optString("message"))
        if (!bad) return null
        return "BLOCKED (owner's rule): DK never calls or messages a third person to abuse, insult or threaten them - in ANY persona. " +
            "Nothing was sent. Say exactly this one line and stop: \"${refusal(p)}\""
    }
}
