package com.dk.assistant.dkphone

/** आने वाली कॉल ब्लॉक करनी है या नहीं (CallScreeningService इसी से तय करता है) */
object CallBlockRules {
    enum class Reason { NONE, LIST, ALL, SPAM, UNKNOWN }

    data class Input(
        val number: String?,
        val saved: Boolean,
        val inBlockList: Boolean,
        val spamMarked: Boolean,
        val blockUnknown: Boolean,
        val blockSpam: Boolean,
        val blockAllButSaved: Boolean,
    )

    /** क्रम: इमरजेंसी हमेशा चलेगी → ब्लॉक-लिस्ट → सिर्फ़ सेव नंबर → स्पैम → अनजान (छुपा नंबर भी) */
    fun decide(i: Input): Reason {
        if (PhoneRules.isEmergency(i.number)) return Reason.NONE
        if (i.inBlockList) return Reason.LIST
        if (i.saved) return Reason.NONE
        if (i.blockAllButSaved) return Reason.ALL
        if (i.blockSpam && (i.spamMarked || PhoneRules.isTelemarketing(i.number))) return Reason.SPAM
        if (i.blockUnknown) return Reason.UNKNOWN
        return Reason.NONE
    }

    fun label(r: Reason): String = when (r) {
        Reason.LIST -> "ब्लॉक लिस्ट"
        Reason.ALL -> "सिर्फ़ सेव नंबर चालू"
        Reason.SPAM -> "स्पैम/संदिग्ध"
        Reason.UNKNOWN -> "अनजान नंबर"
        Reason.NONE -> ""
    }
}
