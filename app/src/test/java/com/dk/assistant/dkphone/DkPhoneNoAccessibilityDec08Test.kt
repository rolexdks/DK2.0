package com.dk.assistant.dkphone

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * DK फ़ोन (8 दिसंबर 2026, मालिक: "Accessibility से पूरी तरह अलग"):
 * dkphone पैकेज में स्क्रीन-क्लिक वाली सेवा का कोई ज़िक्र नहीं, और Manifest में डायलर/कॉलर-आईडी/मैसेज भूमिका के सारे हिस्से हैं।
 */
class DkPhoneNoAccessibilityDec08Test {
    private fun root(): File {
        var d: File? = File("").absoluteFile
        while (d != null) {
            listOf(File(d, "src/main"), File(d, "app/src/main")).firstOrNull { File(it, "AndroidManifest.xml").exists() }?.let { return it }
            d = d.parentFile
        }
        error("src/main नहीं मिला")
    }

    @Test fun noAccessibilityInDkPhone() {
        val files = File(root(), "java/com/dk/assistant/dkphone").listFiles { f -> f.extension == "kt" }!!.toList()
        assertTrue("dkphone फ़ाइलें मिलनी चाहिए", files.size >= 15)
        val banned = listOf("accessibility", "performGlobalAction", "AccessibilityNodeInfo", "DKAccessibility", "dispatchGesture", "GLOBAL_ACTION")
        for (f in files) {
            // कोड, टिप्पणी, लिखावट - कहीं भी नहीं (मालिक: "कोई ज़िक्र बचा हो तो हटाओ")
            val t = f.readText()
            for (b in banned) if (t.contains(b, ignoreCase = true)) fail("${f.name} में '$b' मिला")
        }
    }

    @Test fun manifestHasRoleParts() {
        val m = File(root(), "AndroidManifest.xml").readText()
        for (need in listOf(
            "dkphone.DkInCallService", "android.permission.BIND_INCALL_SERVICE", "android.telecom.IN_CALL_SERVICE_UI", "android.telecom.InCallService",
            "dkphone.DkCallScreeningService", "android.permission.BIND_SCREENING_SERVICE", "android.telecom.CallScreeningService",
            "android.intent.action.DIAL", "android:scheme=\"tel\"",
            "dkphone.DkSmsReceiver", "android.provider.Telephony.SMS_DELIVER", "android.permission.BROADCAST_SMS",
            "dkphone.DkMmsReceiver", "android.provider.Telephony.WAP_PUSH_DELIVER", "application/vnd.wap.mms-message",
            "dkphone.DkSmsRespondService", "android.intent.action.RESPOND_VIA_MESSAGE", "android.permission.SEND_RESPOND_VIA_MESSAGE",
            "android.intent.action.SENDTO", "android:scheme=\"smsto\"",
            "android.permission.WRITE_CALL_LOG", "android.permission.READ_SMS", "android.permission.RECEIVE_SMS", "android.permission.RECEIVE_MMS",
            "android.permission.USE_FULL_SCREEN_INTENT", "android.permission.RECORD_AUDIO", "android.permission.ANSWER_PHONE_CALLS",
            "dkphone.DkRecordService",
        )) assertTrue("Manifest में '$need' नहीं", m.contains(need))
    }

    @Test fun usesOfficialApisOnly() {
        val d = File(root(), "java/com/dk/assistant/dkphone")
        val hub = File(d, "CallHub.kt").readText()
        for (s in listOf("call.answer(", "call.disconnect()", "call.reject(", "s.setMuted(", "s.setAudioRoute(", "call.hold()", "call.playDtmfTone(", "setFullScreenIntent("))
            assertTrue("CallHub में $s", hub.contains(s))
        assertTrue(File(d, "DkPhoneApi.kt").readText().contains("tm.placeCall("))
        assertTrue(File(d, "DkCallScreeningService.kt").readText().contains("respondToCall("))
        assertTrue(File(d, "DkBlock.kt").readText().contains("BlockedNumberContract"))
        assertTrue(File(d, "SmsRepo.kt").readText().contains("sendMultipartTextMessage"))
        assertTrue(File(d, "DkRecordService.kt").readText().contains("MediaRecorder.AudioSource.VOICE_CALL"))
    }

    @Test fun oldVoicePathsUseDkPhoneApi() {
        val m = File(root(), "java/com/dk/assistant")
        val calls = File(m, "DKAccessibilityCalls.kt").readText()
        for (f in listOf("answerCall", "endCall", "muteCall", "setSpeaker")) {
            val i = calls.indexOf("DKAccessibilityService.$f(")
            assertTrue(f, i >= 0 && calls.substring(i, i + 600).contains("DkPhoneApi"))
        }
        assertTrue(File(m, "CallManager.kt").readText().contains("DkPhoneApi.answer()"))
        assertTrue(File(m, "PhoneActions.kt").readText().contains("DkPhoneApi.placeCall"))
        assertTrue(File(m, "DKAccessibilityService.kt").readText().contains("\"record_call\" ->"))
    }
}
