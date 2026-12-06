package com.dk.assistant.ironlock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 6 दिसंबर 2026: फ़ोन चालू / ऐप अपडेट होते ही - आयरन लॉक का टाइमर या लॉक चल रहा था तो तुरंत फिर से.
 * बचा समय सेव अंत-समय से ([IronRules.left]) - बंद रहने का समय भी कटता है. (BOOT_COMPLETED = फ़ोन का अपना स्क्रीन लॉक पहली बार खुलते ही).
 */
class IronBoot : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent?) {
        if (IronStore.phase(c) == IronRules.Phase.OFF) return
        IronService.start(c)
    }
}
