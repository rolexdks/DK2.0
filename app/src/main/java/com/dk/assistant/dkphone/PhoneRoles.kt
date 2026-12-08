package com.dk.assistant.dkphone

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager

/** डिफ़ॉल्ट फ़ोन / कॉलर आईडी / मैसेज ऐप की भूमिका + अनुमतियाँ (सिर्फ़ आधिकारिक API) */
object PhoneRoles {
    enum class Role(val title: String) { DIALER("DK को डिफ़ॉल्ट फ़ोन ऐप बनाएँ"), SCREENING("DK को डिफ़ॉल्ट कॉलर आईडी ऐप बनाएँ"), SMS("DK को डिफ़ॉल्ट मैसेज ऐप बनाएँ") }

    val PERMISSIONS: Array<String> get() = buildList {
        add(Manifest.permission.CALL_PHONE); add(Manifest.permission.READ_PHONE_STATE)
        add(Manifest.permission.ANSWER_PHONE_CALLS); add(Manifest.permission.READ_CONTACTS)
        add(Manifest.permission.READ_CALL_LOG); add(Manifest.permission.WRITE_CALL_LOG)
        add(Manifest.permission.RECORD_AUDIO); add(Manifest.permission.READ_SMS)
        add(Manifest.permission.SEND_SMS); add(Manifest.permission.RECEIVE_SMS); add(Manifest.permission.RECEIVE_MMS)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    fun missing(c: Context) = PERMISSIONS.filter { c.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    fun has(c: Context, perm: String) = c.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED

    /** सूचना दिखाओ - Android 13+ पर इजाज़त न हो = चुपचाप नहीं, बस न दिखे (लॉग) */
    fun notify(c: Context, id: Int, n: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            com.dk.assistant.DKLog.d("DK फ़ोन: सूचना की इजाज़त नहीं - सूचना नहीं दिखी"); return
        }
        try { androidx.core.app.NotificationManagerCompat.from(c).notify(id, n) } catch (e: SecurityException) { com.dk.assistant.Quiet.note(e) }
    }

    private fun roleName(r: Role) = when (r) {
        Role.DIALER -> "android.app.role.DIALER"
        Role.SCREENING -> "android.app.role.CALL_SCREENING"
        Role.SMS -> "android.app.role.SMS"
    }

    fun isHeld(c: Context, r: Role): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = c.getSystemService(RoleManager::class.java) ?: return false
            return runCatching { rm.isRoleHeld(roleName(r)) }.getOrDefault(false)
        }
        return when (r) {
            Role.DIALER -> runCatching { c.getSystemService(TelecomManager::class.java)?.defaultDialerPackage == c.packageName }.getOrDefault(false)
            Role.SMS -> Telephony.Sms.getDefaultSmsPackage(c) == c.packageName
            Role.SCREENING -> false // Android 10 से पहले कॉल-स्क्रीनिंग भूमिका नहीं होती
        }
    }

    fun available(c: Context, r: Role): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = c.getSystemService(RoleManager::class.java) ?: return false
            return runCatching { rm.isRoleAvailable(roleName(r)) }.getOrDefault(false)
        }
        return r != Role.SCREENING
    }

    @SuppressLint("QueryPermissionsNeeded")
    fun requestIntent(c: Context, r: Role): Intent? {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = c.getSystemService(RoleManager::class.java) ?: return null
            return runCatching { rm.createRequestRoleIntent(roleName(r)) }.getOrNull()
        }
        @Suppress("DEPRECATION")
        return when (r) {
            Role.DIALER -> Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, c.packageName)
            Role.SMS -> Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, c.packageName)
            Role.SCREENING -> null
        }
    }

    fun request(a: Activity, r: Role, code: Int): Boolean {
        val i = requestIntent(a, r) ?: return false
        return runCatching { a.startActivityForResult(i, code); true }.getOrDefault(false)
    }

    // --- बैटरी छूट (अपने-आप, किसी दूसरी सेवा के बिना) ---
    fun batteryExempt(c: Context): Boolean = c.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(c.packageName) ?: false

    @SuppressLint("BatteryLife")
    fun batteryIntent(c: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${c.packageName}"))

    /** Android 14: फ़ुल-स्क्रीन कॉल की अनुमति */
    fun canFullScreen(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        return runCatching { c.getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent() }.getOrDefault(true)
    }
    fun fullScreenIntent(c: Context): Intent =
        Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", Uri.parse("package:${c.packageName}"))
}
