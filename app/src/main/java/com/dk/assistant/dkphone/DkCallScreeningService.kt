package com.dk.assistant.dkphone

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService

/**
 * कॉलर आईडी/कॉल-स्क्रीनिंग भूमिका - सिस्टम हर आने वाली कॉल पर इसे खुद बुलाता है।
 * ब्लॉक कॉल: काटो, कॉल-लॉग में न डालो, सूचना नहीं - और DK की "ब्लॉक की गई" सूची में लिखो।
 */
class DkCallScreeningService : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        val incoming = Build.VERSION.SDK_INT < 29 || details.callDirection == Call.Details.DIRECTION_INCOMING
        if (!incoming) { respondToCall(details, CallResponse.Builder().build()); return }
        val number = details.handle?.schemeSpecificPart
        val c = applicationContext
        val reason = runCatching {
            CallBlockRules.decide(
                CallBlockRules.Input(
                    number = number,
                    saved = !number.isNullOrBlank() && ContactsRepo.isSaved(c, number),
                    inBlockList = DkBlock.isBlocked(c, number),
                    spamMarked = DkPhonePrefs.isSpam(c, number),
                    blockUnknown = DkPhonePrefs.on(c, DkPhonePrefs.BLOCK_UNKNOWN),
                    blockSpam = DkPhonePrefs.on(c, DkPhonePrefs.BLOCK_SPAM),
                    blockAllButSaved = DkPhonePrefs.on(c, DkPhonePrefs.BLOCK_ALL_BUT_SAVED),
                ),
            )
        }.getOrDefault(CallBlockRules.Reason.NONE)

        val r = CallResponse.Builder()
        if (reason != CallBlockRules.Reason.NONE) {
            r.setDisallowCall(true).setRejectCall(true).setSkipCallLog(false).setSkipNotification(true)
            DkPhonePrefs.logBlockedCall(c, number ?: "छुपा नंबर", CallBlockRules.label(reason))
        }
        respondToCall(details, r.build())
    }
}
