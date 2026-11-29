package com.dk.assistant.onboard

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.dk.assistant.DKLog

/**
 * 29 नवंबर 2026 (मालिक): "पहली बार में कौन-कौन सी परमिशन है - हर एक को अलग से ऑन करने का option, और 'सब चालू करें'
 * जिस पर एक-एक करके सब परमिशन ऑन होती जाएँ, अपने-आप अगली पर". DK की असली ज़रूरत वाली इजाज़तें, क्रम से.
 * [runtime] = Android का "Allow" वाला popup; [open] = फ़ोन की सेटिंग वाला पन्ना (वहाँ DK चालू करके लौटें).
 */
class OnboardPerm(
    val id: String,
    val title: String,
    val why: String,
    val runtime: Array<String> = emptyArray(),
    val open: ((Activity) -> Unit)? = null,
    val granted: (Context) -> Boolean
)

object OnboardPerms {
    private fun has(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED
    private fun hasAll(c: Context, ps: Array<String>) = ps.all { has(c, it) }

    private fun go(a: Activity, vararg intents: Intent) {
        for (i in intents) try { a.startActivity(i); return } catch (e: Exception) { DKLog.caught("OnboardPerms.go", e) }
        com.dk.assistant.Setup.openAppInfo(a)
    }

    private fun pkg(a: Activity) = Uri.parse("package:" + a.packageName)

    private val CALLS get() = com.dk.assistant.CallManager.PERMS
    private val LOCATION = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    /** इस फ़ोन (Android version) पर लागू इजाज़तें, क्रम से - पहले सबसे ज़रूरी */
    fun list(): List<OnboardPerm> = buildList {
        add(OnboardPerm("mic", "माइक", "आपकी आवाज़ सुनने के लिए - DK लाइव, \"हेलो DK\" और बोलकर टाइप",
            runtime = arrayOf(Manifest.permission.RECORD_AUDIO)) { has(it, Manifest.permission.RECORD_AUDIO) })
        if (Build.VERSION.SDK_INT >= 33) add(OnboardPerm("notify", "नोटिफ़िकेशन दिखाना", "अलार्म, याद दिलाना और DK चालू होने की पट्टी",
            runtime = arrayOf(Manifest.permission.POST_NOTIFICATIONS)) { has(it, Manifest.permission.POST_NOTIFICATIONS) })
        add(OnboardPerm("a11y", "फ़ोन कंट्रोल (Accessibility)", "आपके कहने पर ऐप खोलना, बटन दबाना, मैसेज भेजना",
            open = { com.dk.assistant.Setup.openAccessibility(it) }) { com.dk.assistant.Setup.accessibilityOn(it) })
        add(OnboardPerm("calls", "कॉल, कॉन्टैक्ट और SMS", "\"माँ को कॉल करो\", आने वाली कॉल का नाम बताना, कॉल काटकर SMS",
            runtime = CALLS) { hasAll(it, CALLS) })
        add(OnboardPerm("dial", "सीधी कॉल", "बिना डायलर खोले सीधे कॉल लगाना",
            runtime = arrayOf(Manifest.permission.CALL_PHONE)) { has(it, Manifest.permission.CALL_PHONE) })
        add(OnboardPerm("photos", "फ़ोटो", "सबसे नई फ़ोटो / स्क्रीनशॉट खोलना और भेजना",
            runtime = arrayOf(com.dk.assistant.PhoneActions.PHOTO_PERM)) { has(it, com.dk.assistant.PhoneActions.PHOTO_PERM) })
        add(OnboardPerm("camera", "कैमरा", "टॉर्च, चेहरा पहचान (फ़ोन पर ही) और लाइव में दिखाना",
            runtime = arrayOf(Manifest.permission.CAMERA)) { has(it, Manifest.permission.CAMERA) })
        add(OnboardPerm("location", "लोकेशन", "मौसम और आपके कहने पर \"लोकेशन भेजो\"",
            runtime = LOCATION) { has(it, Manifest.permission.ACCESS_COARSE_LOCATION) })
        add(OnboardPerm("notif_read", "नोटिफ़िकेशन पढ़ना", "\"क्या मैसेज आया\" बताना और आपके कहने पर जवाब देना",
            open = { com.dk.assistant.DKNotifListener.openSettings(it) }) { com.dk.assistant.DKNotifListener.enabled(it) })
        add(OnboardPerm("battery", "बैटरी में रोक नहीं", "\"हेलो DK\" और अलार्म बंद स्क्रीन पर भी चलते रहें",
            open = { com.dk.assistant.Setup.requestBatteryExempt(it) }) { com.dk.assistant.Setup.batteryExempt(it) })
        add(OnboardPerm("dnd", "Do Not Disturb", "\"फ़ोन साइलेंट करो\" / \"DND चालू करो\"",
            open = { go(it, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }) {
            (it.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager)?.isNotificationPolicyAccessGranted == true
        })
        add(OnboardPerm("write", "सिस्टम सेटिंग बदलना", "\"चमक बढ़ाओ\", रिंगटोन बदलना",
            open = { go(it, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkg(it)), Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)) }) {
            Settings.System.canWrite(it)
        })
        if (Build.VERSION.SDK_INT >= 31) add(OnboardPerm("media", "फ़ोटो मिटाना (मीडिया मैनेजमेंट)", "\"आज के स्क्रीनशॉट डिलीट करो\" बिना हर बार Allow",
            open = { go(it, Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, pkg(it))) }) { com.dk.assistant.MediaDelete.canManage(it) })
        add(OnboardPerm("install", "ऐप इंस्टॉल (अपडेट)", "DK का नया version अपने-आप इंस्टॉल करना",
            open = { com.dk.assistant.Updater.askInstallPermission(it) }) { com.dk.assistant.Updater.canInstall(it) })
    }
}
