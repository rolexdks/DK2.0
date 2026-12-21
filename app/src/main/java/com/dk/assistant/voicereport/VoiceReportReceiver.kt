package com.dk.assistant.voicereport

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.dk.assistant.Quiet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 21 दिसंबर 2026 (मालिक: "ऐप बाहर हो तो notification से, वहाँ भी सीधा भेजने का ऑप्शन"): notification के "भेजें" / "हटाओ"
 * बटन - ऐप खोले बिना सीधे भेजो (सर्वर GitHub issue बनाता है).
 */
class VoiceReportReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val app = c.applicationContext
        when (i.action) {
            DISMISS -> { VoiceReport.dismiss(); VoiceReport.cancel(app) }
            SEND -> {
                VoiceReport.notifyLine(app, "फ़ीडबैक भेज रहा हूँ…", done = true)
                val pr = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        VoiceReport.quickSend(app)
                            .onSuccess { VoiceReport.notifyLine(app, VoiceReportCore.sentLine(it), done = true) }
                            .onFailure { VoiceReport.notifyLine(app, VoiceReportCore.failLine(it.message), done = false) }
                    } catch (e: Exception) { Quiet.note(e) } finally { pr.finish() }
                }
            }
            else -> Unit
        }
    }

    companion object {
        const val SEND = "com.dk.assistant.voicereport.SEND"
        const val DISMISS = "com.dk.assistant.voicereport.DISMISS"

        fun pending(c: Context, action: String): PendingIntent = PendingIntent.getBroadcast(c, if (action == SEND) 7411 else 7412,
            Intent(c, VoiceReportReceiver::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
