package com.dk.assistant.dkphone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.dk.assistant.R

/** WAP_PUSH_DELIVER (MMS) - डिफ़ॉल्ट मैसेज ऐप बनने के लिए ज़रूरी। MMS डाउनलोड अभी DK नहीं करता - साफ़ बताता है। */
class DkMmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        CallHub.channels(c)
        val n = NotificationCompat.Builder(c, CallHub.CH_MISC).setSmallIcon(R.drawable.ic_dk)
            .setContentTitle("MMS आया (फ़ोटो/मीडिया संदेश)")
            .setContentText("DK फ़ोन अभी MMS खोल नहीं सकता - इसे देखने के लिए कुछ देर के लिए दूसरा मैसेज ऐप डिफ़ॉल्ट करें")
            .setAutoCancel(true).build()
        runCatching { NotificationManagerCompat.from(c).notify(77190, n) }
    }
}
