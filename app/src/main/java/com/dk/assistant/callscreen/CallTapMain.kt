package com.dk.assistant.callscreen

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.Looper
import androidx.annotation.RequiresApi
import java.io.BufferedOutputStream
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * 20 दिसंबर 2026: DK का छोटा मददगार जो **Shizuku से shell (uid 2000) बनकर** चलता है (`app_process`, इसी APK की classes).
 * shell के पास Android की `CALL_AUDIO_INTERCEPTION` इजाज़त है - आम ऐप के पास नहीं. इससे:
 *  - कॉलर की आवाज़ सीधे कॉल से (VOICE_DOWNLINK) -> stdout (16 kHz mono PCM)
 *  - stdin (24 kHz mono PCM, DK की आवाज़) -> सीधे कॉल में (USAGE_CALL_ASSISTANT) - कॉलर के फ़ोन में सुनाई दे
 *  - फ़ोन का अपना स्पीकर / ईयरपीस / माइक कॉल से हटे (MODE_CALL_REDIRECT) - मालिक के फ़ोन से कुछ न बजे
 * stdin बंद (DK ने कहा "बस" / DK रुक गया) या कॉल ख़त्म = मोड वापस, सब छोड़कर बाहर. ये रास्ते AOSP के
 * AudioManager.getCallDownlinkExtractionAudioRecord / getCallUplinkInjectionAudioTrack जैसे ही बनाए हैं (वही attributes),
 * बस Context shell के नाम से (नहीं तो AudioFlinger "invalid attr" कहकर मना करता है).
 *
 * stderr पर सिर्फ़ हालत की पंक्तियाँ ("OK", "ERR …", "LVL …") - आवाज़ कभी नहीं.
 * यहाँ DK का कोई और code नहीं बुलाना (यह अलग process है - न Application, न DKLog).
 */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi", "BlockedPrivateApi", "WrongConstant", "MissingPermission", "NewApi")
object CallTapMain {
    private const val SHELL = "com.android.shell"
    private const val SHELL_UID = 2000
    private const val USAGE_CALL_ASSISTANT = 17
    private const val MODE_CALL_REDIRECT = 5
    private const val MAX_LIFE_MS = 15 * 60_000L

    @Volatile private var running = true

    @JvmStatic
    fun main(args: Array<String>) {
        val mode = args.getOrNull(0) ?: "probe"
        try {
            try { if (Looper.getMainLooper() == null) Looper.prepareMainLooper() } catch (_: Throwable) { /* पहले से है */ }
            val ctx = shellContext()
            val am = audioManager(ctx)
            if (mode == "probe") {
                println("SDK=" + Build.VERSION.SDK_INT)
                println("MODE=" + am.mode)
                println("CAN=" + interceptable(am))
                System.out.flush()
            } else tap(ctx, am)
        } catch (t: Throwable) {
            System.err.println("ERR " + t.javaClass.simpleName + ": " + (t.message ?: "").take(200)); System.err.flush()
            if (mode == "probe") { println("CAN=unknown"); System.out.flush() }
        }
        System.exit(0)
    }

    /** system context (scrcpy जैसा: ActivityThread बिना Application) -> shell के नाम वाला */
    private fun shellContext(): Context {
        val at = Class.forName("android.app.ActivityThread")
        val ctor = at.getDeclaredConstructor().apply { isAccessible = true }
        val thread = ctor.newInstance()
        try { at.getDeclaredField("sCurrentActivityThread").apply { isAccessible = true }.set(null, thread) } catch (_: Throwable) { /* पुराना Android */ }
        val sys = at.getDeclaredMethod("getSystemContext").apply { isAccessible = true }.invoke(thread) as Context
        return if (Build.VERSION.SDK_INT >= 31) ShellContext(sys) else sys
    }

    @RequiresApi(31)
    private class ShellContext(base: Context) : ContextWrapper(base) {
        override fun getPackageName(): String = SHELL
        override fun getOpPackageName(): String = SHELL
        override fun getAttributionSource(): AttributionSource = AttributionSource.Builder(SHELL_UID).setPackageName(SHELL).build()
        override fun getApplicationContext(): Context = this
    }

    private fun audioManager(ctx: Context): AudioManager = try {
        AudioManager::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(ctx)
    } catch (_: Throwable) { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    private fun interceptable(am: AudioManager): Boolean =
        am.javaClass.getMethod("isPstnCallAudioInterceptable").invoke(am) as Boolean

    private fun redirectPstn(): Int = try { AudioManager::class.java.getDeclaredField("CALL_REDIRECT_PSTN").getInt(null) } catch (_: Throwable) { 1 }

    private fun call(o: Any, name: String, type: Class<*>, v: Any) {
        o.javaClass.getMethod(name, type).invoke(o, v)
    }

    private fun tap(ctx: Context, am: AudioManager) {
        if (Build.VERSION.SDK_INT < CallTapCore.MIN_SDK) { fail("Android 13 से पुराना"); return }
        if (!interceptable(am)) { fail("फ़ोन रास्ता नहीं देता (isPstnCallAudioInterceptable=false)"); return }
        // कॉल उठने के बाद ही (MODE_IN_CALL) ये बनते हैं
        val until = System.currentTimeMillis() + 3_000
        while (am.mode != AudioManager.MODE_IN_CALL && am.mode != MODE_CALL_REDIRECT && System.currentTimeMillis() < until) Thread.sleep(100)
        if (am.mode != AudioManager.MODE_IN_CALL && am.mode != MODE_CALL_REDIRECT) { fail("कॉल चालू नहीं (mode=" + am.mode + ")"); return }
        val pstn = redirectPstn()

        val recAttrB = AudioAttributes.Builder()
        call(recAttrB, "setInternalCapturePreset", Int::class.javaPrimitiveType!!, MediaRecorder.AudioSource.VOICE_DOWNLINK)
        val recFmt = AudioFormat.Builder().setSampleRate(CallTapCore.DOWN_RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
        val rb = AudioRecord.Builder()
        call(rb, "setAudioAttributes", AudioAttributes::class.java, recAttrB.build())
        rb.setAudioFormat(recFmt)
        rb.setBufferSizeInBytes(maxOf(AudioRecord.getMinBufferSize(CallTapCore.DOWN_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), CallTapCore.DOWN_FRAME_BYTES * 10))
        call(rb, "setCallRedirectionMode", Int::class.javaPrimitiveType!!, pstn)
        try { rb.setContext(ctx) } catch (_: Throwable) { /* पुराना Android */ }
        val rec = rb.build()

        val trackAttrB = AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        call(trackAttrB, "setSystemUsage", Int::class.javaPrimitiveType!!, USAGE_CALL_ASSISTANT)
        val upFmt = AudioFormat.Builder().setSampleRate(CallTapCore.UP_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
        val tb = AudioTrack.Builder().setAudioAttributes(trackAttrB.build()).setAudioFormat(upFmt)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(CallTapCore.UP_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), CallTapCore.UP_RATE / 5 * 2))
        call(tb, "setCallRedirectionMode", Int::class.javaPrimitiveType!!, pstn)
        try { tb.javaClass.getMethod("setContext", Context::class.java).invoke(tb, ctx) } catch (_: Throwable) { /* Android 13 में नहीं */ }
        val track = tb.build()

        if (rec.state != AudioRecord.STATE_INITIALIZED || track.state != AudioTrack.STATE_INITIALIZED) {
            fail("आवाज़ के रास्ते नहीं खुले (rec=" + rec.state + " track=" + track.state + ")")
            try { rec.release(); track.release() } catch (_: Throwable) { /* ignore */ }
            return
        }
        rec.startRecording(); track.play()
        // फ़ोन का अपना स्पीकर / ईयरपीस / माइक कॉल से हटाओ (shell के पास MODIFY_PHONE_STATE)
        try { am.mode = MODE_CALL_REDIRECT } catch (t: Throwable) { System.err.println("ERR mode: " + t.message) }
        System.err.println("OK mode=" + am.mode); System.err.flush()

        val upQ = LinkedBlockingQueue<ByteArray>()
        val reader = Thread({
            val inp = System.`in`
            val buf = ByteArray(CallTapCore.UP_RATE / 50 * 2)
            try {
                while (running) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    if (n > 0) upQ.put(buf.copyOf(n))
                }
            } catch (_: Throwable) { /* DK चला गया */ }
            running = false
        }, "dk-tap-in").apply { isDaemon = true; start() }

        val writer = Thread({
            val silence = ByteArray(CallTapCore.UP_RATE / 50 * 2)
            try {
                while (running) {
                    val b = upQ.poll(20, TimeUnit.MILLISECONDS) ?: silence
                    track.write(b, 0, b.size)
                }
            } catch (_: Throwable) { running = false }
        }, "dk-tap-up").apply { isDaemon = true; start() }

        val out = BufferedOutputStream(FileOutputStream(FileDescriptor.out), CallTapCore.DOWN_FRAME_BYTES * 4)
        val frame = ByteArray(CallTapCore.DOWN_FRAME_BYTES)
        val born = System.currentTimeMillis()
        var lastLvl = born; var peak = 0; var voiced = 0; var lastModeOk = born
        try {
            while (running) {
                val n = rec.read(frame, 0, frame.size)
                if (n < 0) {
                    System.err.println("ERR read " + n)
                    break
                }
                if (n == 0) continue
                out.write(frame, 0, n); out.flush()
                var p = 0
                var i = 0
                while (i + 1 < n) {
                    val v = kotlin.math.abs(((frame[i].toInt() and 0xff) or (frame[i + 1].toInt() shl 8)).toShort().toInt())
                    p = maxOf(p, v)
                    i += 2
                }
                if (p > peak) peak = p
                if (p > 800) voiced++
                val now = System.currentTimeMillis()
                if (now - lastLvl > 5_000) { System.err.println("LVL peak=$peak voiced=$voiced mode=" + am.mode); System.err.flush(); peak = 0; voiced = 0; lastLvl = now }
                val m = am.mode
                if (m == AudioManager.MODE_IN_CALL || m == MODE_CALL_REDIRECT) lastModeOk = now
                if (now - lastModeOk > 2_000) { System.err.println("END कॉल ख़त्म"); break }
                if (now - born > MAX_LIFE_MS) { System.err.println("END बहुत देर"); break }
            }
        } catch (t: Throwable) {
            System.err.println("ERR " + t.message)
        } finally {
            running = false
            // अपना मोड-अनुरोध वापस: Telecom का IN_CALL फिर चलता है (कॉल चालू हो तो आवाज़ फ़ोन पर लौटती है)
            try { am.mode = AudioManager.MODE_NORMAL } catch (_: Throwable) { /* ignore */ }
            try { rec.stop() } catch (_: Throwable) { /* ignore */ }
            try { track.stop() } catch (_: Throwable) { /* ignore */ }
            try { rec.release(); track.release() } catch (_: Throwable) { /* ignore */ }
            try { writer.join(300); reader.interrupt() } catch (_: Throwable) { /* ignore */ }
            System.err.println("BYE"); System.err.flush()
        }
    }

    private fun fail(why: String) { System.err.println("ERR $why"); System.err.flush() }
}
