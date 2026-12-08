package com.dk.assistant.dkphone

import android.app.Service
import android.content.Intent
import android.os.IBinder

/** RESPOND_VIA_MESSAGE - कॉल काटकर "मैसेज भेजें" (सिस्टम या DK की कॉल स्क्रीन से) */
class DkSmsRespondService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val to = intent?.data?.schemeSpecificPart?.substringBefore('?')
        val text = intent?.getStringExtra(Intent.EXTRA_TEXT)
        if (!to.isNullOrBlank() && !text.isNullOrBlank()) SmsRepo.send(applicationContext, to, text)
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
