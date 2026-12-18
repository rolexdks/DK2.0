package com.dk.assistant.rakshak

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 18 दिसंबर 2026: फ़ोन बंद करके चालू किया और [Rakshak] चल रहा था (PIN नहीं डला) = फिर सायरन + लोकेशन.
 * DK प्रोटेक्टर चालू हो = फ़ोन चालू होते ही / DK अपडेट होते ही पीछे की सेवा ([RakshakService]) फिर शुरू.
 */
class RakshakBoot : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent?) {
        val a = i?.action
        if (a != Intent.ACTION_BOOT_COMPLETED && a != "android.intent.action.LOCKED_BOOT_COMPLETED" &&
            a != Intent.ACTION_MY_PACKAGE_REPLACED && a != "android.intent.action.QUICKBOOT_POWERON") return
        try { if (Rakshak.on(c)) RakshakService.start(c.applicationContext) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
        try { Rakshak.resume(c) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }
}
