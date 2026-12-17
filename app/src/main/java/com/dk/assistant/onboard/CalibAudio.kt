package com.dk.assistant.onboard

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import com.dk.assistant.DKLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 17 दिसंबर 2026 (Module 2): कैलिब्रेशन के माइक नाप - फ़ोन पर ही, कुछ सेव / बाहर नहीं जाता (सिर्फ़ RMS संख्या).
 * हर नाप छोटा (≤ 3 s) और गलती पर 0.0 = कैलिब्रेशन कभी अटके नहीं. RECORD_AUDIO की इजाज़त पहले जाँची जाती है (बुलाने वाले में).
 */
object CalibAudio {
    private const val RATE = 16_000

    /** [ms] तक माइक सुनो, पूरा RMS लौटाओ. [aec] = फ़ोन का echo-cancel (Live वाला रास्ता) */
    @SuppressLint("MissingPermission")
    suspend fun listen(ms: Int, aec: Boolean = true, peak: Boolean = false): Double = withContext(Dispatchers.IO) {
        var rec: AudioRecord? = null
        var canceler: AcousticEchoCanceler? = null
        try {
            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(2048)
            val src = if (aec) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION
            rec = AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 2)
            if (rec.state != AudioRecord.STATE_INITIALIZED) return@withContext 0.0
            if (aec) canceler = try { if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true } else null } catch (_: Exception) { null }
            rec.startRecording()
            val buf = ShortArray(1600)              // 100 ms
            val total = RATE.toLong() * ms / 1000
            var got = 0L; var sum = 0.0; var count = 0L; var best = 0.0
            while (got < total) {
                val n = rec.read(buf, 0, buf.size)
                if (n <= 0) break
                got += n
                val r = CalibrationPlus.rms(buf, n)
                if (r > best) best = r
                sum += r * r * n; count += n
            }
            if (peak) best else if (count == 0L) 0.0 else kotlin.math.sqrt(sum / count)
        } catch (e: Exception) { DKLog.caught("CalibAudio.listen", e); 0.0 }
        finally {
            try { canceler?.release() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
            try { rec?.stop() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
            try { rec?.release() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
        }
    }

    /** [ms] तक का कच्चा PCM (कमरे की आवाज़ पहचान के लिए) - मेमोरी में ही, सेव नहीं. गलती = खाली */
    @SuppressLint("MissingPermission")
    suspend fun capture(ms: Int): ShortArray = withContext(Dispatchers.IO) {
        var rec: AudioRecord? = null
        try {
            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(2048)
            rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 2)
            if (rec.state != AudioRecord.STATE_INITIALIZED) return@withContext ShortArray(0)
            val out = ShortArray((RATE.toLong() * ms / 1000).toInt())
            rec.startRecording()
            var got = 0
            while (got < out.size) {
                val n = rec.read(out, got, minOf(1600, out.size - got))
                if (n <= 0) break
                got += n
            }
            if (got < out.size) out.copyOf(got) else out
        } catch (e: Exception) { DKLog.caught("CalibAudio.capture", e); ShortArray(0) }
        finally { try { rec?.stop() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }; try { rec?.release() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) } }
    }

    /** 1 kHz टोन बजाते हुए (echo-cancel चालू) माइक का RMS = DK की अपनी आवाज़ कितनी लौटी */
    suspend fun toneEcho(ms: Int = 1500): Double = withContext(Dispatchers.IO) {
        var track: AudioTrack? = null
        try {
            val pcm = CalibrationPlus.tone(RATE, ms)
            track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep(150)                       // टोन शुरू हो जाए
            listen(ms - 300, aec = true)
        } catch (e: Exception) { DKLog.caught("CalibAudio.tone", e); 0.0 }
        finally {
            try { track?.stop() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
            try { track?.release() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
        }
    }
}
