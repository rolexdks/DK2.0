package com.dk.assistant.agentic

/**
 * 1 जनवरी 2027 (मालिक: "जो झूठा हो रहा है, उसे सही करो" / "बिना जाँचे 'हो गया' मत कहो").
 * जड़ (चरण 1): `resp.optBoolean("done", !hasActions)` - मॉडल का जवाब खाली / टूटा हो (न कदम, न "done") तो DK उसे "काम पूरा" मान लेता था
 * और मॉडल की बात ("कर दिया") बोलकर रुक जाता था. एजेंटिक मोड में अब: "done" साफ़ न लिखा हो = पूरा नहीं; मॉडल से अगला एक कदम माँगो.
 * दो बार लगातार ऐसा = सच बताकर रुको (झूठा "हो गया" नहीं). pure - JVM test (DoneRuleJan01Test).
 */
object DoneRule {
    const val MAX_IDLE = 2

    /** pure: इस जवाब को "काम पूरा" मानें? [hasDoneKey] = जवाब में "done" लिखा है */
    fun done(hasDoneKey: Boolean, doneVal: Boolean, hasActions: Boolean, agentic: Boolean, chat: Boolean): Boolean =
        if (hasDoneKey) doneVal else if (agentic && !chat) false else !hasActions

    /** pure: न कदम, न "done" - मॉडल से दोबारा माँगो (एजेंटिक, फ़ोन वाला काम) */
    fun idle(hasDoneKey: Boolean, hasActions: Boolean, agentic: Boolean, chat: Boolean): Boolean =
        agentic && !chat && !hasDoneKey && !hasActions

    const val NOTE = "\nYOUR LAST REPLY had no actions and no \"done\". The task is NOT finished. Look at the screen and send exactly ONE next action, " +
        "or \"done\": true only if the SCREEN ELEMENTS prove the task is complete, or ask the owner if you are blocked."

    const val STOP = "AI ने आगे का कदम नहीं बताया और स्क्रीन पर काम पूरा होने का सबूत नहीं दिखा, इसलिए 'हो गया' नहीं कह रहा। एक बार स्क्रीन देख लीजिए।"
}
