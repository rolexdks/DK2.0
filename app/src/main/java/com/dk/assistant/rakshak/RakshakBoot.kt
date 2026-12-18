package com.dk.assistant.rakshak

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 18 दिसंबर 2026: फ़ोन बंद करके चालू किया और [Rakshak] चल रहा था (PIN नहीं डला) = फिर सायरन + लोकेशन */
class RakshakBoot : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent?) {
        if (i?.action != Intent.ACTION_BOOT_COMPLETED && i?.action != "android.intent.action.LOCKED_BOOT_COMPLETED") return
        try { Rakshak.resume(c) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }
}
