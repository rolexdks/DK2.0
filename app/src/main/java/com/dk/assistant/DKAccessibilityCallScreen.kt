package com.dk.assistant

import com.dk.assistant.callscreen.CallScreen
import com.dk.assistant.callscreen.CallScreenCore
import com.dk.assistant.callscreen.CallTap
import com.dk.assistant.callscreen.CallTapCore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// 19 दिसंबर 2026 (मालिक: "डीके कॉलर आईडी / कॉल स्क्रीनिंग"): DKAccessibilityService का नया हिस्सा.
// Settings → DK कॉलिंग → "डीके कॉलर आईडी" बंद = यहाँ का कुछ नहीं चलता (पुरानी DK कॉलिंग वैसी ही).
//
// आवाज़ का रास्ता (Android की सीमा): आम ऐप कॉल के अंदर सीधे आवाज़ नहीं डाल सकता. इसलिए DK कॉल उठाकर स्पीकर चालू करता है -
// DK की आवाज़ स्पीकर से फ़ोन के माइक में जाती है (कॉलर सुनता है), कॉलर की आवाज़ स्पीकर से निकलती है और DK का अपना माइक
// (Accessibility service को कॉल के दौरान भी माइक मिलता है) उसे सुनता है.

/**
 * घंटी बजी (SIM कॉल). true = DK ने कॉल अपने हाथ में ली (अनजान नंबर - पुराना एलान नहीं).
 * सेव कॉन्टैक्ट = false (पुराना एलान चलता है), पीछे टाइमर: मालिक न उठाए तो घंटी कटने से 5-10 सेकंड पहले DK उठाएगा.
 */
internal fun DKAccessibilityService.screenOnRing(): Boolean {
    if (!CallScreen.on(this) || CallScreen.active) return false
    if (!calls.known || !calls.simRinging) return false          // फ़ोन की हालत पता नहीं / ऐप वाली कॉल = पहले जैसा
    // कॉन्टैक्ट पढ़ने की इजाज़त नहीं = कौन सेव है पता नहीं - तब हर कॉल को अनजान मानकर उठाना गलत; खुद से कुछ नहीं (आवाज़-कमांड चलती है)
    if (!CallScreen.canTell(this)) { DKLog.d("कॉलर आईडी: कॉन्टैक्ट की इजाज़त नहीं - अपने-आप नहीं उठाऊँगा"); return false }
    // 20 दिसंबर 2026 (मालिक: "उठाकर चुप, 20 सेकंड में कट"): DK कॉलर से सच में बात कर सके तभी उठाओ - नहीं तो कॉल
    // पहले जैसी (पुराना एलान), और मालिक को कारण. (पहले: उठाता, कॉलर तक आवाज़ नहीं जाती, कुछ न सुनकर कॉल काट देता)
    if (!CallTap.canScreen(this)) {
        val r = CallTap.ready(this)
        DKLog.d("कॉलर आईडी: DK कॉल में सीधे नहीं बोल सकता ($r) - नहीं उठाऊँगा")
        CallScreen.notify(this, "डीके कॉलर आईडी ने कॉल नहीं उठाई", CallTapCore.hint(r))
        return false
    }
    if (CallTap.ready(this) == CallTapCore.Ready.READY)   // उठाते ही ग्रीटिंग तुरंत (आवाज़ पहले से बनी)
        scope.launch { try { CallTap.warm(speaker, listOf(CallScreenCore.greeting(Prefs.userName(this@screenOnRing)))) } catch (e: Exception) { Quiet.note(e) } }
    val number = calls.simNumber
    val saved = CallScreen.saved(this, number)
    val wait = CallScreenCore.pickDelayMs(saved, CallScreen.ringSec(this))
    DKLog.d("कॉलर आईडी: ${if (saved) "सेव कॉन्टैक्ट" else "अनजान नंबर"} - ${wait / 1000} सेकंड बाद उठाऊँगा (मालिक पहले न उठाएँ तो)")
    CallScreen.schedule(scope.launch {
        val until = System.currentTimeMillis() + wait
        while (System.currentTimeMillis() < until) {
            if (!calls.simRinging || calls.inCall) return@launch       // मालिक ने उठा ली / कॉल कट गई
            delay(250)
        }
        if (calls.simRinging && !calls.inCall && !CallScreen.active) screenCall(if (saved) "सेव कॉन्टैक्ट, मालिक ने नहीं उठाई" else "अनजान नंबर")
    })
    return !saved
}

/** "डीके, कॉल उठाकर बात करो" - घंटी बज रही हो तो तुरंत */
internal fun DKAccessibilityService.startScreening(from: String) {
    if (CallScreen.active || !calls.ringing) return
    if (!CallTap.canScreen(this)) {
        val r = CallTap.ready(this)
        DKLog.d("कॉलर आईडी: मालिक ने कहा, पर DK कॉल में सीधे नहीं बोल सकता ($r)")
        CallScreen.notify(this, "DK कॉल पर बात नहीं कर सकता", CallTapCore.hint(r))
        scope.launch { try { speaker.speakQuick("सर, मैं अभी कॉल में सीधे नहीं बोल सकता। कारण सूचना में लिखा है।") } catch (e: Exception) { Quiet.note(e) } }
        return
    }
    CallScreen.cancelTimer()
    hushForCall()
    callPending = false
    DKLog.d("कॉलर आईडी: मालिक ने कहा - कॉल उठाकर बात करो ($from)")
    scope.launch { screenCall("मालिक ने कहा") }
}

/** कॉल उठी हुई है: DK बोले (कॉल में सुनाई दे, इसलिए पूरी आवाज़) */
private suspend fun DKAccessibilityService.sayInCall(text: String) {
    if (!calls.inCall) return
    DKState.reply(text)
    speaker.fullCallVolume()
    try { speaker.speak(text) } catch (e: Exception) { Quiet.note(e) }
    delay(250)     // आवाज़ की गूँज ख़त्म हो, फिर सुनो
}

/** कॉलर की एक बात - DK का अपना माइक (मालिक-पहचान नहीं, यह कॉलर की आवाज़ है) */
private suspend fun DKAccessibilityService.hearCaller(e: Ear, ms: Long): String? = withTimeoutOrNull(ms) {
    while (calls.inCall) {
        val pcm = e.nextUtterance() ?: return@withTimeoutOrNull null
        if (!calls.inCall) return@withTimeoutOrNull null
        val t = try { Transcriber.transcribe(this@hearCaller, pcm) } catch (ex: Exception) { Quiet.note(ex); null }
        if (!t.isNullOrBlank()) return@withTimeoutOrNull CallScreenCore.clean(t)
    }
    null
}?.takeIf { it.isNotBlank() }

/** कॉल उठाओ, ग्रीटिंग, सुनो, तय करो: जोड़ो या संदेश लेकर कॉल ख़त्म */
internal suspend fun DKAccessibilityService.screenCall(why: String) {
    if (CallScreen.active) return
    // 20 दिसंबर 2026: सीधा रास्ता (Shizuku) तैयार = DK की आवाज़ सीधे कॉल में, फ़ोन का स्पीकर चुप (DKAccessibilityCallDirect.kt).
    // नीचे का पुराना स्पीकर वाला तरीका सिर्फ़ तब, जब मालिक ने Settings में उसे खुद चुना हो.
    if (CallTap.ready(this) == CallTapCore.Ready.READY) { screenCallDirect(why); return }
    if (!CallTap.speakerMode(this)) return
    CallScreen.active = true
    CallScreen.cancelTimer()
    val owner = Prefs.userName(this)
    val number = calls.simNumber
    val name = calls.simWho.takeIf { CallScreen.saved(this, number) }.orEmpty()
    val who = CallScreenCore.caller(name, number)
    var kind = CallScreenCore.Kind.UNCLEAR
    var said = ""
    var message = ""
    var connected = false
    var picked = false
    val ear2 = Ear(this, { speaker.busy })
    try {
        hushForCall()
        callPending = false
        try { callEar.stop() } catch (e: Exception) { Quiet.note(e) }
        try { ear.release() } catch (e: Exception) { Quiet.note(e) }       // सुनने वाला loop का माइक छोड़ो (एक ही माइक)
        val r = answerCall(true)
        picked = calls.inCall
        if (!picked) { DKLog.d("कॉलर आईडी: कॉल नहीं उठी ($r)"); return }
        // Bluetooth जुड़ा हो तब भी स्पीकर - वरना DK की आवाज़ कॉल में नहीं जाती
        setSpeaker(true)
        delay(CallScreenCore.AFTER_PICK_MS)
        if (CallRoute.btConnected(this)) { delay(800); setSpeaker(true) }   // answerCall 1.5s बाद Bluetooth पर ले जाता है
        CallScreen.notify(this, "DK कॉल पर बात कर रहा है", "$who - $why")
        sayInCall(CallScreenCore.greeting(owner))
        for (turn in 1..2) {
            val heard = hearCaller(ear2, CallScreenCore.LISTEN_MS)
            if (!calls.inCall) return
            if (heard == null) { if (turn == 1) { sayInCall(CallScreenCore.REPEAT_LINE); continue } else break }
            said = (said + " " + heard).trim()
            if (CallScreenCore.asksSecret(heard)) sayInCall(CallScreenCore.NO_SECRET_LINE)
            kind = CallScreenCore.classify(said)
            if (kind != CallScreenCore.Kind.UNCLEAR) break
            if (turn == 1) sayInCall(CallScreenCore.ASK_WHO_LINE)
        }
        if (kind == CallScreenCore.Kind.UNCLEAR && said.isNotBlank()) kind = CallScreenCore.Kind.NORMAL
        DKLog.d("कॉलर आईडी: \"${said.take(60)}\" -> ${kind.hi}")
        when {
            CallScreenCore.connects(kind) -> {
                sayInCall(CallScreenCore.connectLine(owner))
                connected = true
                // कॉल चालू रहती है, DK चुप - मालिक फ़ोन उठाकर बात करें (स्पीकर बंद = कान पर सामान्य बात)
                setSpeaker(false)
                CallScreen.alertOwner(this, who, kind, said)
            }
            said.isBlank() -> { sayInCall(CallScreenCore.noVoiceLine(owner)); if (calls.inCall) endCall() }
            else -> {
                sayInCall(CallScreenCore.busyLine(owner))
                message = hearCaller(ear2, CallScreenCore.MESSAGE_MS).orEmpty()
                if (calls.inCall) {
                    sayInCall(if (message.isBlank()) CallScreenCore.noMessageLine(owner) else CallScreenCore.thanksLine(owner))
                    if (calls.inCall) endCall()
                }
            }
        }
    } catch (e: Exception) {
        DKLog.d("कॉलर आईडी: ${e.message}"); DKBug.report("call", e, "कॉल स्क्रीनिंग")
    } finally {
        try { ear2.release() } catch (e: Exception) { Quiet.note(e) }
        CallScreen.active = false
        DKState.set(Mode.IDLE)
        if (picked) {
            val m = CallScreenCore.Msg(System.currentTimeMillis(), number, name, name.isNotBlank(), kind, said, message, connected, why)
            CallScreen.save(this, m)
            if (!connected) CallScreen.notify(this, "कॉल का संदेश - $who", CallScreenCore.ownerNote(m))
        }
    }
}
