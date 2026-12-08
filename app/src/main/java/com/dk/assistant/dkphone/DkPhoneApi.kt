package com.dk.assistant.dkphone

import android.Manifest
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.telecom.TelecomManager

/**
 * DK फ़ोन का सार्वजनिक API - बाकी DK (आवाज़ के आदेश वगैरह) सिर्फ़ इसे बुलाता है।
 * हर काम आधिकारिक Telecom API से; कोई स्क्रीन-क्लिक नहीं।
 */
object DkPhoneApi {
    /** DK की InCallService के पास कोई कॉल है (मतलब DK डिफ़ॉल्ट फ़ोन ऐप है और कॉल चल/बज रही है) */
    fun hasCall(): Boolean = CallHub.primary() != null

    fun hasRinging(): Boolean = CallHub.calls.any { CallHub.isIncoming(it) }

    fun answer(): Boolean = CallHub.answer()
    fun end(): Boolean = CallHub.end()
    fun decline(msg: String? = null): Boolean = CallHub.decline(msg)
    fun mute(on: Boolean? = null): Boolean = CallHub.setMuted(on ?: !CallHub.isMuted())
    fun speaker(on: Boolean? = null): Boolean = CallHub.setSpeaker(on ?: !CallHub.isSpeaker())
    fun speakerIsOn(): Boolean = CallHub.isSpeaker()
    fun hold(on: Boolean? = null): Boolean = CallHub.hold(on ?: !CallHub.isHeld())
    fun dtmf(ch: Char) = CallHub.dtmf(ch)

    fun record(c: Context, on: Boolean? = null): Boolean {
        if (!hasCall()) return false
        val want = on ?: !DkRecordService.isRecording
        if (want) DkRecordService.start(c, CallHub.number(CallHub.primary())) else DkRecordService.stop(c)
        return true
    }

    /** TelecomManager.placeCall - सिस्टम कॉल लगाता है, DK डिफ़ॉल्ट हो तो DK की स्क्रीन खुलती है */
    fun placeCall(c: Context, number: String, speaker: Boolean = false): Boolean {
        if (number.isBlank() || !PhoneRoles.has(c, Manifest.permission.CALL_PHONE)) return false
        val tm = c.getSystemService(TelecomManager::class.java) ?: return false
        if (c.checkSelfPermission(Manifest.permission.CALL_PHONE) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        return try {
            val extras = Bundle().apply { if (speaker) putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, true) }
            tm.placeCall(Uri.fromParts("tel", number.trim(), null), extras); true
        } catch (e: SecurityException) { com.dk.assistant.Quiet.note(e); false }
    }

    /** बोला गया आदेश - संभाला तो जवाब का वाक्य, नहीं तो null */
    fun voice(c: Context, text: String?): String? {
        val cmd = PhoneVoiceCmd.parse(text) ?: return null
        if (!hasCall()) return null
        val ok = when (cmd) {
            PhoneVoiceCmd.Cmd.ANSWER -> answer()
            PhoneVoiceCmd.Cmd.END -> end()
            PhoneVoiceCmd.Cmd.SPEAKER_ON -> speaker(true)
            PhoneVoiceCmd.Cmd.SPEAKER_OFF -> speaker(false)
            PhoneVoiceCmd.Cmd.MUTE -> mute(true)
            PhoneVoiceCmd.Cmd.UNMUTE -> mute(false)
            PhoneVoiceCmd.Cmd.HOLD -> hold(true)
            PhoneVoiceCmd.Cmd.UNHOLD -> hold(false)
            PhoneVoiceCmd.Cmd.RECORD_START -> record(c, true)
            PhoneVoiceCmd.Cmd.RECORD_STOP -> record(c, false)
        }
        if (!ok) return null
        return when (cmd) {
            PhoneVoiceCmd.Cmd.ANSWER -> "कॉल उठा ली"
            PhoneVoiceCmd.Cmd.END -> "कॉल काट दी"
            PhoneVoiceCmd.Cmd.SPEAKER_ON -> "स्पीकर चालू"
            PhoneVoiceCmd.Cmd.SPEAKER_OFF -> "स्पीकर बंद"
            PhoneVoiceCmd.Cmd.MUTE -> "माइक बंद"
            PhoneVoiceCmd.Cmd.UNMUTE -> "माइक चालू"
            PhoneVoiceCmd.Cmd.HOLD -> "कॉल होल्ड पर"
            PhoneVoiceCmd.Cmd.UNHOLD -> "होल्ड हटाया"
            PhoneVoiceCmd.Cmd.RECORD_START -> "रिकॉर्डिंग शुरू"
            PhoneVoiceCmd.Cmd.RECORD_STOP -> "रिकॉर्डिंग बंद"
        }
    }
}
