package com.dk.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/** Phone call: kiska call aa raha hai batana, uthana, speaker, kaatna. */
class CallManager(private val ctx: Context, private val onRinging: (String) -> Unit) {

    @Volatile var state = TelephonyManager.CALL_STATE_IDLE
        private set
    @Volatile private var simCaller: String = ""
    /** v4.1: SIM कॉल का असली नंबर (काटकर SMS भेजने के लिए) - कॉल ख़त्म होने के कुछ सेकंड बाद तक रहता है */
    @Volatile var simNumber: String = ""
        get() = field
        private set
    /** v4: SIM कॉल का नाम, नहीं तो WhatsApp/Instagram… वाली कॉल का */
    val caller: String get() = simCaller.ifBlank { if (AppCall.active()) AppCall.who() else "" }
    /** 13 नवंबर 2026: सिर्फ़ SIM कॉल वाले का नाम (island में हर कॉल अलग) */
    val simWho: String get() = simCaller
    private var listener: PhoneStateListener? = null

    private fun granted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    /** Call ki haalat pata hai? (phone permission ho tab) */
    val known get() = listener != null
    fun canAnswer() = Build.VERSION.SDK_INT >= 26 && granted(Manifest.permission.ANSWER_PHONE_CALLS)

    /**
     * 21 दिसंबर 2026 (मालिक: "एक कॉल चल रही हो और दूसरी आए तो DK पहली काट देता है"): दूसरी कॉल (call waiting) =
     * DK के लिए "घंटी" नहीं - न एलान, न सुनना, न उठाना/काटना ([CallWaitRules]). पहली कॉल चलती मानी जाती है ([inCall]).
     */
    @Volatile var waiting = false
        private set
    /** SIM वाली कॉल बज रही है (call waiting नहीं) */
    val simRinging get() = (state == TelephonyManager.CALL_STATE_RINGING && !waiting) || (!known && telecomRinging())
    /** v4: SIM या किसी ऐप (WhatsApp/Instagram/Facebook/Messenger…) की कॉल बज रही है */
    val ringing get() = simRinging || AppCall.ringing()

    @SuppressLint("MissingPermission")
    private fun telecomRinging(): Boolean = try {
        ctx.getSystemService(TelecomManager::class.java)?.isInCall == true
    } catch (_: Exception) { false }

    /** 15 नवंबर 2026 (मालिक: "बोलूँ तो DK कॉल उठाए"): पहले यह खाली था - घंटी पूरी आवाज़ में, माइक को आवाज़ नहीं मिलती थी.
     *  अब DK सुनते समय घंटी धीमी ([CallTune.quiet]); force = "घंटी धीमी करो" कहा */
    fun quietRinger(force: Boolean = false) {
        if (ringing || force) CallTune.quiet(ctx, ctx.getSharedPreferences("dk_ring", Context.MODE_PRIVATE), force)
    }
    /**
     * 8 दिसंबर 2026 (मालिक: "'काट दो' सुना या गलत सुना = कॉल न कटे, घंटी चुप हो जाए"): कॉल चालू रहती है, सिर्फ़ घंटी चुप.
     * पहले Android का अपना तरीका (कुछ फ़ोन पर ही चलता है), फिर घंटी की आवाज़ 0 - कॉल ख़त्म = पुरानी आवाज़ (RingGuard).
     */
    @SuppressLint("MissingPermission")
    fun silenceRinger() {
        if (simRinging) try { ctx.getSystemService(TelecomManager::class.java)?.silenceRinger() }
            catch (e: SecurityException) { DKLog.d("silenceRinger: ${e.message}") }
            catch (e: Exception) { Quiet.note(e) }
        quietRinger(force = true)
    }
    /** घंटी की चुनी तेज़ी (Settings → DK कॉलिंग) */
    fun tuneRinger() = CallTune.applyRing(ctx, ctx.getSharedPreferences("dk_ring", Context.MODE_PRIVATE))
    /** घंटी / बात ख़त्म = रिंग की पुरानी आवाज़ (बीच में नहीं - RingGuard) */
    fun restoreRinger() {
        if (RingGuard.shouldRestore(ringing || inCall)) {
            CallTune.restore(ctx, ctx.getSharedPreferences("dk_ring", Context.MODE_PRIVATE))
        }
    }
    /** SIM कॉल चल रही है, या v4: ऐप वाली कॉल उठ चुकी है */
    val inCall get() = state == TelephonyManager.CALL_STATE_OFFHOOK || waiting || (state == TelephonyManager.CALL_STATE_IDLE && AppCall.ongoing())

    @Suppress("DEPRECATION")
    fun start() {
        if (listener != null || !granted(Manifest.permission.READ_PHONE_STATE)) return
        val tm = ctx.getSystemService(TelephonyManager::class.java) ?: return
        val l = object : PhoneStateListener() {
            @Deprecated("Deprecated in Java")
            override fun onCallStateChanged(s: Int, number: String?) {
                val prev = state
                // 21 दिसंबर 2026: कॉल चलते हुए दूसरी कॉल = call waiting - DK चुप, यूज़र खुद उठाए/काटे (कोई कॉल न कटे)
                val wait = CallWaitRules.waiting(prev, s, AppCall.ongoing()) || CallWaitRules.stillWaiting(waiting, s)
                waiting = wait
                state = s
                if (wait) {
                    if (prev != s) DKLog.d("कॉल चलते हुए दूसरी कॉल (waiting) - DK कुछ नहीं बोलेगा/करेगा")
                    return
                }
                if (s == TelephonyManager.CALL_STATE_RINGING && prev != s) {
                    // 15 नवंबर 2026: ड्राइविंग मोड चालू = कॉल अपने-आप कटे + SMS जवाब (घोषणा नहीं)
                    if (try { com.dk.assistant.plus.DrivingMode.onRinging(ctx, number) } catch (_: Exception) { false }) return
                    simNumber = number.orEmpty()
                    simCaller = nameFor(number)
                    onRinging(simCaller)
                }
                if (s == TelephonyManager.CALL_STATE_IDLE) { simCaller = ""; if (prev != s) CallCmd.markEnded(System.currentTimeMillis()) }
                // 8 दिसंबर 2026 (मालिक): कॉल की चमक घंटी बजने तक लगातार - उठी (OFFHOOK) या कटी/missed (IDLE) = बंद
                if (s != TelephonyManager.CALL_STATE_RINGING && prev == TelephonyManager.CALL_STATE_RINGING) com.dk.assistant.fx.EdgeGlowPulse.stopCall()
            }
        }
        try {
            tm.listen(l, PhoneStateListener.LISTEN_CALL_STATE)
            listener = l
        } catch (e: Exception) { DKLog.d("Call listener: ${e.message}"); DKBug.report("call", e, "कॉल सुनने वाला शुरू करना") }
    }

    @Suppress("DEPRECATION")
    fun stop() {
        listener?.let { ctx.getSystemService(TelephonyManager::class.java)?.listen(it, PhoneStateListener.LISTEN_NONE) }
        listener = null
    }

    /** Number -> contact ka naam (permission ho to). Khali = pata nahi. */
    private fun nameFor(number: String?): String {
        if (number.isNullOrBlank()) return ""
        if (granted(Manifest.permission.READ_CONTACTS)) {
            try {
                val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
                ctx.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) return it.getString(0)
                }
            } catch (e: Exception) { Quiet.note(e) }
        }
        return number.chunked(5).joinToString(" ")   // number ko tukdon me bolo
    }

    @SuppressLint("MissingPermission")
    fun answer(): Boolean {
        // v4: ऐप (WhatsApp…) की कॉल - उसी notification का Answer बटन (SIM कॉल न बज रही हो तो)
        if (!simRinging && AppCall.ringing()) return AppCall.answer(ctx)
        if (Build.VERSION.SDK_INT >= 26 && granted(Manifest.permission.ANSWER_PHONE_CALLS)) {
            try {
                ctx.getSystemService(TelecomManager::class.java)?.acceptRingingCall(); return true
            } catch (e: Exception) { DKLog.d("answer: ${e.message}"); DKBug.report("call", e, "कॉल उठाना") }
        }
        return false
    }

    @SuppressLint("MissingPermission")
    fun end(): Boolean {
        // v4: ऐप की कॉल - बजती = Decline, चल रही = Hang up (SIM कॉल न हो तो)
        if (!simRinging && state == TelephonyManager.CALL_STATE_IDLE && AppCall.active()) return AppCall.end(ctx)
        if (Build.VERSION.SDK_INT >= 28 && granted(Manifest.permission.ANSWER_PHONE_CALLS)) {
            try {
                @Suppress("DEPRECATION")
                return ctx.getSystemService(TelecomManager::class.java)?.endCall() == true
            } catch (e: Exception) { DKLog.d("end: ${e.message}"); DKBug.report("call", e, "कॉल काटना") }
        }
        return false
    }

    /** v4.1: कॉल में अपना माइक बंद/चालू (SIM कॉल). false = फ़ोन ने नहीं माना */
    fun muteApi(on: Boolean): Boolean {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return false
        return try { am.isMicrophoneMute = on; am.isMicrophoneMute == on } catch (e: Exception) { DKLog.d("mute: ${e.message}"); DKBug.report("call", e, "माइक mute"); false }
    }

    @Suppress("DEPRECATION")
    fun speakerApi(on: Boolean) {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                if (on) am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    ?.let { am.setCommunicationDevice(it) }
                else am.clearCommunicationDevice()
            }
            am.isSpeakerphoneOn = on
        } catch (e: Exception) { DKLog.d("speaker: ${e.message}"); DKBug.report("call", e, "speaker चालू/बंद") }
    }

    /** Speaker abhi chalu hai? (pata na chale to null) */
    @Suppress("DEPRECATION")
    fun speakerIsOn(): Boolean? {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return null
        return try {
            if (Build.VERSION.SDK_INT >= 31) am.communicationDevice?.let { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?: am.isSpeakerphoneOn
            else am.isSpeakerphoneOn
        } catch (e: Exception) { null }
    }

    companion object {
        val PERMS = arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_CONTACTS, Manifest.permission.ANSWER_PHONE_CALLS,
            Manifest.permission.SEND_SMS)   // v4.1: कॉल काटकर SMS
    }
}