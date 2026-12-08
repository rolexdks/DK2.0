package com.dk.assistant.dkphone

import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService

/**
 * DK फ़ोन की कॉल स्क्रीन सेवा - DK डिफ़ॉल्ट फ़ोन ऐप हो तो सिस्टम (Telecom) इसे खुद चालू करता है,
 * DK की मुख्य सेवा बंद हो तब भी।
 */
class DkInCallService : InCallService() {
    override fun onCreate() { super.onCreate(); CallHub.service = this; CallHub.channels(this) }

    override fun onCallAdded(call: Call) { CallHub.service = this; CallHub.onAdded(this, call) }

    override fun onCallRemoved(call: Call) { CallHub.onRemoved(call) }

    @Deprecated("Android 14 में भी चलता है")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        CallHub.audio = audioState; CallHub.refreshNotifications(); CallHub.changed()
    }

    override fun onDestroy() {
        if (CallHub.service === this) CallHub.service = null
        super.onDestroy()
    }
}
