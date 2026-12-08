package com.dk.assistant.dkphone

/** आया SMS कहाँ जाए: इनबॉक्स / अनजान फ़ोल्डर / छुपे प्रमोशन / ब्लॉक (बिना सूचना) */
object SmsRules {
    enum class Box { INBOX, UNKNOWN, PROMO_HIDDEN, BLOCKED }

    data class Route(val box: Box, val notify: Boolean)

    data class Input(
        val cat: SmsClassifier.Cat,
        val saved: Boolean,
        val numberBlocked: Boolean,
        val autoBlockSpam: Boolean,
        val hidePromo: Boolean,
        val unknownFolder: Boolean,
        val sender: String?,
    )

    fun route(i: Input): Route {
        val emergency = PhoneRules.isEmergency(i.sender)
        // नंबर उपयोगकर्ता ने खुद ब्लॉक किया = हमेशा ब्लॉक (OTP/बैंक भी), सिवाय इमरजेंसी
        if (i.numberBlocked && !emergency) return Route(Box.BLOCKED, false)
        val protected = i.cat == SmsClassifier.Cat.OTP || i.cat == SmsClassifier.Cat.BANK
        if (!protected && !i.saved && !emergency && i.autoBlockSpam && i.cat == SmsClassifier.Cat.SPAM) return Route(Box.BLOCKED, false)
        if (!protected && i.hidePromo && i.cat == SmsClassifier.Cat.PROMO) return Route(Box.PROMO_HIDDEN, false)
        if (!protected && i.unknownFolder && !i.saved && i.cat == SmsClassifier.Cat.PERSONAL) return Route(Box.UNKNOWN, true)
        return Route(Box.INBOX, true)
    }
}
