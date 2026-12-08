package com.dk.assistant.dkphone

/** कॉल के दौरान बोले गए आदेश - "उठाओ", "काटो", "स्पीकर चालू करो", "रिकॉर्ड शुरू करो" ... */
object PhoneVoiceCmd {
    enum class Cmd { ANSWER, END, SPEAKER_ON, SPEAKER_OFF, MUTE, UNMUTE, HOLD, UNHOLD, RECORD_START, RECORD_STOP }

    private fun has(t: String, vararg w: String) = w.any { t.contains(it) }

    fun parse(raw: String?): Cmd? {
        val t = (raw ?: "").lowercase().trim()
        if (t.isEmpty()) return null
        val off = has(t, "बंद", " off", "हटाओ", "रोको", "stop", "band") || t.endsWith("off")
        if (has(t, "रिकॉर्ड", "रिकार्ड", "record")) return if (off) Cmd.RECORD_STOP else Cmd.RECORD_START
        if (has(t, "स्पीकर", "speaker", "लाउड", "loud")) return if (off) Cmd.SPEAKER_OFF else Cmd.SPEAKER_ON
        if (has(t, "अनम्यूट", "unmute")) return Cmd.UNMUTE
        if (has(t, "म्यूट", "mute")) return if (off) Cmd.UNMUTE else Cmd.MUTE
        if (has(t, "होल्ड", "hold")) return if (has(t, "हटाओ", "बंद", "off", "unhold", "वापस")) Cmd.UNHOLD else Cmd.HOLD
        if (has(t, "उठाओ", "उठा", "रिसीव", "receive", "answer", "आंसर", "uthao", "utha", "pick")) return Cmd.ANSWER
        if (has(t, "काटो", "काट", "कट", "रखो", "रख दो", "end", "cut", "kato", "kaat", "hang", "डिस्कनेक्ट", "disconnect", "reject", "मना"))
            return Cmd.END
        return null
    }
}
