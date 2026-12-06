package com.dk.assistant.ironlock

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import android.provider.AlarmClock
import com.dk.assistant.DKLog
import com.dk.assistant.Quiet

/**
 * 6 दिसंबर 2026: "मज़बूत लॉक" - DK Device Owner हो (ADB से एक बार, [IronAdbActivity]) तो:
 * Lock Task Mode ([IronLockActivity]) - होम / रीसेंट / दूसरे ऐप सिस्टम ख़ुद रोकता है; सिर्फ़ DK, डायलर, कॉल और घड़ी चलते हैं;
 * लॉक के दौरान Safe Mode बंद (DISALLOW_SAFE_BOOT). लॉक खुलते ही सब पाबंदी हटती है.
 * Device Owner न हो तो कुछ नहीं - साधारण ओवरले वाला लॉक चलता है.
 */
class IronAdmin : DeviceAdminReceiver() {
    companion object {
        const val ADB_CMD = "adb shell dpm set-device-owner com.dk.assistant/.ironlock.IronAdmin"

        fun cn(c: Context) = ComponentName(c, IronAdmin::class.java)
        private fun dpm(c: Context) = c.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager

        fun isOwner(c: Context): Boolean = try { dpm(c)?.isDeviceOwnerApp(c.packageName) == true } catch (e: Exception) { Quiet.note(e); false }

        /** लॉक के समय चलने वाले ऐप: DK, डायलर, कॉल, घड़ी */
        fun allowedPkgs(c: Context): Array<String> {
            val pm = c.packageManager
            val s = linkedSetOf(c.packageName, "com.android.server.telecom", "com.android.phone", "com.android.incallui", "com.android.emergency")
            IronLock.dialer(c)?.let { s.add(it) }
            for (i in listOf(Intent(Intent.ACTION_DIAL), Intent(AlarmClock.ACTION_SHOW_ALARMS), Intent(AlarmClock.ACTION_SET_ALARM))) {
                try { pm.queryIntentActivities(i, 0).forEach { s.add(it.activityInfo.packageName) } } catch (e: Exception) { Quiet.note(e) }
            }
            return s.toTypedArray()
        }

        fun onLock(c: Context) {
            if (!isOwner(c)) return
            val d = dpm(c) ?: return
            try {
                d.setLockTaskPackages(cn(c), allowedPkgs(c))
                if (Build.VERSION.SDK_INT >= 28) d.setLockTaskFeatures(cn(c),
                    DevicePolicyManager.LOCK_TASK_FEATURE_GLOBAL_ACTIONS or DevicePolicyManager.LOCK_TASK_FEATURE_KEYGUARD or
                        DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO or DevicePolicyManager.LOCK_TASK_FEATURE_NOTIFICATIONS)
                d.addUserRestriction(cn(c), UserManager.DISALLOW_SAFE_BOOT)
            } catch (e: Exception) { DKLog.d("आयरन लॉक (Device Owner): ${e.message?.take(120)}") }
        }

        fun onEmergency(c: Context) = Unit

        fun onUnlock(c: Context) {
            if (!isOwner(c)) return
            try { dpm(c)?.clearUserRestriction(cn(c), UserManager.DISALLOW_SAFE_BOOT) } catch (e: Exception) { Quiet.note(e) }
        }

        /** Device Owner हटाना (सिर्फ़ लॉक न लगा हो तब - Settings से) */
        fun release(c: Context): Boolean {
            if (IronLock.locked(c) || !isOwner(c)) return false
            return try {
                onUnlock(c)
                @Suppress("DEPRECATION") dpm(c)?.clearDeviceOwnerApp(c.packageName)
                true
            } catch (e: Exception) { DKLog.d("Device Owner नहीं हटा: ${e.message?.take(120)}"); false }
        }
    }
}
