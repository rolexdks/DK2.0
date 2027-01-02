package com.dk.assistant.agentic

import org.json.JSONObject

/**
 * 1 जनवरी 2027 (मालिक: "कोई-कोई वेबसाइट के अंदर मुझे बताना पड़ता है कि ये यहाँ है, वहाँ टैप करो. तो बोलता है मुझे नहीं दिख रहा.
 * उसे खुद देखना चाहिए - खुद स्क्रीनशॉट ले और देखे"): AI (element list से) कहे "नहीं दिख रहा / नहीं मिला / आप टैप कर दीजिए /
 * बताइए कहाँ टैप करूँ" = मालिक से पूछने / हार मानने से पहले DK खुद screenshot लेकर देखे (ज़्यादा से ज़्यादा [MAX] बार). pure
 */
object SelfLook {
    const val MAX = 2

    private val CANT = Regex(
        "(?i)नहीं\\s*दिख|दिख\\s*नहीं|नहीं\\s*मिल\\s*र|मिल\\s*नहीं\\s*र|नज़र\\s*नहीं|नजर\\s*नहीं|" +
            "(?:आप|तुम)\\s.{0,30}(?:टैप|क्लिक|दबा)\\s*(?:कर\\s*)?(?:दे|दीजिए|दो|देंगे|दें)|कहाँ\\s*(?:पर\\s*)?(?:टैप|क्लिक|दबा)|" +
            "बता(?:इए|इये|ओ|दीजिए|दें)\\s.{0,20}कहाँ|" +
            // 2 जनवरी 2027 (मालिक: "बोलती है स्क्रीन पर दिख रहा है, आप ऐड कर लो - जबकि मैंने बोला तुम ऐड करो")
            "(?:आप|तुम)\\s.{0,30}(?:ऐड|एड|जोड़|डाल|खरीद|सिलेक्ट|चुन)\\s*(?:कर\\s*)?(?:लो|लीजिए|लें|लेना|सकते|सकती|दीजिए|दें|दो)|" +
            "you\\s+can\\s+(?:now\\s+)?(?:add|tap|select|pick)|(?:please\\s+)?add\\s+it\\s+yourself|" +
            "can'?t\\s+(?:see|find)|cannot\\s+(?:see|find)|not\\s+visible|don'?t\\s+see|where\\s+(?:should|do)\\s+i\\s+(?:tap|click)|(?:please|you)\\s+tap",
    )

    /** यह बात = "मुझे नहीं दिख रहा / आप टैप कर दो" वाली? */
    fun cantSee(text: String): Boolean = text.isNotBlank() && CANT.containsMatchIn(text)

    /** AI का जवाब (say या ask वाला सवाल) = खुद देखे बिना हार / मालिक से जगह पूछना */
    fun gaveUp(resp: JSONObject): Boolean {
        if (cantSee(resp.optString("say"))) return true
        val acts = resp.optJSONArray("actions") ?: return false
        for (i in 0 until acts.length()) {
            val a = acts.optJSONObject(i) ?: continue
            if (a.optString("type") == "ask" && cantSee(a.optString("question"))) return true
        }
        return false
    }

    const val NOTE = "NOTE: you said you cannot see / find it, or asked the owner where to tap. Do NOT ask him - DK took a SCREENSHOT now. " +
        "Look at the picture yourself, find the thing the owner asked for (button, product, link, box) and tap it with {\"type\":\"tap\",\"x\":..,\"y\":..} " +
        "in real screen pixels, or scroll to find it. Only if it is truly not on the screen after scrolling, say honestly what you see instead."

    fun line(female: Boolean): String = "स्क्रीनशॉट लेकर खुद देख ${if (female) "रही" else "रहा"} हूँ।"
}
