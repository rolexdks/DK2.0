package com.dk.assistant.dkphone

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import com.dk.assistant.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * कॉल रिकॉर्डिंग - चुपचाप (कोई बीप नहीं, सामने वाले को कुछ सुनाई नहीं देता)। सिर्फ़ RECORD_AUDIO + MediaRecorder।
 * स्रोत का क्रम VOICE_CALL → VOICE_COMMUNICATION → MIC; अगर 2.5 सेकंड तक बिल्कुल आवाज़ न आए तो अगला स्रोत।
 * फ़ाइल: Android/data/<ऐप>/files/CallRecordings (.m4a) (फ़ोन पर ही)।
 */
class DkRecordService : Service() {
    companion object {
        private const val TAG = "DkRecord"
        const val N_REC = 77103
        @Volatile var isRecording = false; private set
        @Volatile var startedAt = 0L; private set
        @Volatile var source: RecordRules.Src? = null; private set
        @Volatile var note: String = ""; private set
        @Volatile var lastFile: File? = null; private set

        fun dir(c: Context): File = File(c.getExternalFilesDir(null) ?: c.filesDir, "CallRecordings").apply { mkdirs() }

        fun start(c: Context, who: String?) {
            if (isRecording) return
            if (!PhoneRoles.has(c, android.Manifest.permission.RECORD_AUDIO)) { note = "माइक की अनुमति नहीं - DK फ़ोन सेटिंग में अनुमति दें"; CallHub.changed(); return }
            val i = Intent(c, DkRecordService::class.java).putExtra("who", who)
            runCatching { if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i) }
                .onFailure { note = "रिकॉर्डिंग शुरू नहीं हुई: ${it.message}"; Log.w(TAG, "start", it); CallHub.changed() }
        }

        fun stop(c: Context) { if (isRecording || startedAt != 0L) c.stopService(Intent(c, DkRecordService::class.java)) }

        fun list(c: Context): List<File> = dir(c).listFiles { f -> f.isFile && f.length() > 0 }?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    private var rec: MediaRecorder? = null
    private var file: File? = null
    private var who: String? = null
    private val h = Handler(Looper.getMainLooper())
    private var srcIndex = 0
    private var silentTicks = 0
    private var speakerWasOn = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        CallHub.channels(this)
        val n = NotificationCompat.Builder(this, CallHub.CH_ONGOING).setSmallIcon(R.drawable.ic_dk)
            .setContentTitle("कॉल रिकॉर्ड हो रही है").setContentText("फ़ाइल फ़ोन में ही सेव होगी").setOngoing(true).setSilent(true).build()
        runCatching {
            if (Build.VERSION.SDK_INT >= 30) startForeground(N_REC, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(N_REC, n)
        }.onFailure { note = "रिकॉर्डिंग की अनुमति नहीं मिली (Android ने रोका): ${it.message}"; CallHub.changed(); stopSelf(); return START_NOT_STICKY }
        if (!isRecording) {
            who = intent?.getStringExtra("who")
            who = ContactsRepo.byNumber(this, who)?.name ?: who
            srcIndex = 0; speakerWasOn = CallHub.isSpeaker()
            startFrom()
        }
        return START_NOT_STICKY
    }

    private fun androidSrc(s: RecordRules.Src) = when (s) {
        RecordRules.Src.VOICE_CALL -> MediaRecorder.AudioSource.VOICE_CALL
        RecordRules.Src.VOICE_COMMUNICATION -> MediaRecorder.AudioSource.VOICE_COMMUNICATION
        RecordRules.Src.MIC -> MediaRecorder.AudioSource.MIC
    }

    private fun startFrom() {
        while (srcIndex < RecordRules.ORDER.size) {
            val s = RecordRules.ORDER[srcIndex]
            if (s == RecordRules.Src.MIC && DkPhonePrefs.on(this, DkPhonePrefs.SPEAKER_FOR_MIC, true)) CallHub.setSpeaker(true)
            if (tryStart(s)) return
            srcIndex++
        }
        note = "इस फ़ोन पर कोई रिकॉर्डिंग स्रोत नहीं चला"; isRecording = false; CallHub.changed(); stopSelf()
    }

    @Suppress("DEPRECATION")
    private fun tryStart(s: RecordRules.Src): Boolean {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val f = File(dir(this), RecordRules.fileName(who, stamp))
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        return try {
            r.setAudioSource(androidSrc(s))
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1); r.setAudioSamplingRate(44100); r.setAudioEncodingBitRate(96000)
            r.setOutputFile(f.path)
            r.prepare(); r.start()
            rec = r; file = f; source = s; isRecording = true
            if (startedAt == 0L) startedAt = System.currentTimeMillis()
            note = RecordRules.note(s, CallHub.isSpeaker())
            lastFile = f; silentTicks = 0
            Log.i(TAG, "recording with $s -> ${f.name}")
            CallHub.refreshNotifications(); CallHub.changed()
            h.postDelayed(watch, 500)
            true
        } catch (e: Exception) {
            Log.w(TAG, "source $s failed: ${e.message}")
            runCatching { r.release() }; f.delete(); false
        }
    }

    /** स्रोत चालू है पर आवाज़ शून्य (कई फ़ोन VOICE_CALL को चुप कर देते हैं) → अगला स्रोत */
    private val watch = object : Runnable {
        override fun run() {
            val r = rec ?: return
            val amp = runCatching { r.maxAmplitude }.getOrDefault(0)
            if (amp == 0) silentTicks++ else silentTicks = -1000
            if (silentTicks >= 5 && source != RecordRules.Src.MIC) {
                Log.i(TAG, "$source silent - switching")
                release(deleteFile = true); srcIndex++; startFrom(); return
            }
            h.postDelayed(this, 500)
        }
    }

    private fun release(deleteFile: Boolean) {
        h.removeCallbacks(watch)
        rec?.let { runCatching { it.stop() }; runCatching { it.release() } }
        rec = null
        if (deleteFile) file?.delete()
    }

    override fun onDestroy() {
        release(deleteFile = false)
        if (source == RecordRules.Src.MIC && !speakerWasOn && DkPhonePrefs.on(this, DkPhonePrefs.SPEAKER_FOR_MIC, true) && CallHub.primary() != null) CallHub.setSpeaker(false)
        isRecording = false; startedAt = 0L
        file?.takeIf { it.exists() && it.length() == 0L }?.delete()
        CallHub.refreshNotifications(); CallHub.changed()
        super.onDestroy()
    }
}
