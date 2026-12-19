package com.dk.assistant

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import com.dk.assistant.callscreen.CallHandover
import com.dk.assistant.callscreen.CallScreen
import com.dk.assistant.callscreen.CallScreenCore
import com.dk.assistant.callscreen.CallTap
import com.dk.assistant.callscreen.CallTapCore
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

// 20 दिसंबर 2026 (मालिक: "DK उठाकर 10 सेकंड चुप, 20 सेकंड में कॉल कट. DK की आवाज़ सीधे कॉलर तक, मेरे स्पीकर पर नहीं;
// उठाने के बाद फ़ोन पर कुछ न दिखे; 'हाँ बात कराओ' = रिंगटोन फिर बजे, मैं उठाऊँ").
// DKAccessibilityService का नया हिस्सा: कॉल का सीधा रास्ता ([CallTap], Shizuku). जड़ [CallTapCore] में लिखी है.

/** DK की बात सीधे कॉल में (स्क्रीन पर भी लिखी) */
private suspend fun DKAccessibilityService.sayDirect(tap: CallTap.Session, text: String) {
    if (!calls.inCall || !tap.alive) return
    DKState.reply(text)
    tap.say(speaker, text)
}

/** कॉल स्क्रीन फिर सामने (मालिक बात करें) */
@SuppressLint("MissingPermission")
private fun DKAccessibilityService.showCallScreen() {
    try { getSystemService(android.telecom.TelecomManager::class.java)?.showInCallScreen(false) } catch (e: Exception) { Quiet.note(e) }
}

/**
 * मालिक को रिंग (कॉल चालू, कॉलर को "लाइन पर बने रहिए"). true = मालिक ने "बात करें" दबाया.
 * मालिक खुद DK का संदेश / कॉल स्क्रीन खोलकर भी उठा सकते हैं - तब भी DK हट जाता है ([CallHandover.takeAsked]).
 */
private suspend fun DKAccessibilityService.ringOwner(tap: CallTap.Session, who: String, kind: CallScreenCore.Kind, said: String): Boolean {
    val owner = Prefs.userName(this)
    CallHandover.startRing(this)
    CallHandover.note(this, "${kind.hi} कॉल: $who - आपसे बात करना चाहते हैं",
        if (said.isBlank()) "DK ने कॉलर को रोका है। \"बात करें\" दबाइए।" else "कहा: \"${said.take(160)}\" - \"बात करें\" दबाइए।", "बात करें")
    var lastHold = System.currentTimeMillis()
    val until = lastHold + CallTapCore.OWNER_RING_MS
    try {
        while (calls.inCall && tap.alive && System.currentTimeMillis() < until) {
            if (CallHandover.takeAsked) return true
            CallHandover.keepRinging()
            if (System.currentTimeMillis() - lastHold > CallTapCore.HOLD_EVERY_MS) { tap.say(speaker, CallScreenCore.HOLD_LINE); lastHold = System.currentTimeMillis() }
            delay(200)
        }
        return CallHandover.takeAsked
    } finally {
        CallHandover.stopRing(this)
        if (!CallHandover.takeAsked) CallScreen.notify(this, "कॉल: $who", "आपने नहीं उठाया - DK ${CallScreenCore.ownerWho(owner).ifBlank { "आपके" }} लिए संदेश ले रहा है")
    }
}

/** मालिक कॉल पर: DK का रास्ता बंद (आवाज़ मालिक के फ़ोन पर लौटे), म्यूट हटाओ, कॉल स्क्रीन सामने */
private suspend fun DKAccessibilityService.giveToOwner(tap: CallTap.Session?, muted: Boolean) {
    tap?.close()
    CallHandover.stopRing(this)
    CallHandover.clearNote(this)
    showCallScreen()
    delay(700)
    if (muted && calls.inCall) try { muteCall(false) } catch (e: Exception) { Quiet.note(e) }
    if (calls.inCall) try { calls.speakerApi(false) } catch (e: Exception) { Quiet.note(e) }
}

/** कॉलर की एक बात, बीच में मालिक ने "मैं बात करूँगा" दबाया तो वहीं रुको */
private suspend fun DKAccessibilityService.hearDirect(tap: CallTap.Session, ms: Long): String? {
    val until = System.currentTimeMillis() + ms
    while (calls.inCall && tap.alive && !CallHandover.takeAsked && System.currentTimeMillis() < until) {
        val t = tap.hear(minOf(500L, until - System.currentTimeMillis()).coerceAtLeast(1L))
        if (t != null) return t
    }
    return null
}

/**
 * कॉल उठाओ, सीधे कॉल में ग्रीटिंग, कॉलर की बात सीधे कॉल से सुनो, तय करो: मालिक को रिंग करके जोड़ो या संदेश लेकर कॉल ख़त्म.
 * सीधा रास्ता न खुले = कॉल मालिक को (DK कुछ नहीं काटता).
 */
internal suspend fun DKAccessibilityService.screenCallDirect(why: String) = coroutineScope {
    if (CallScreen.active) return@coroutineScope
    CallScreen.active = true
    CallScreen.cancelTimer()
    val owner = Prefs.userName(this@screenCallDirect)
    val number = calls.simNumber
    val name = calls.simWho.takeIf { CallScreen.saved(this@screenCallDirect, number) }.orEmpty()
    val who = CallScreenCore.caller(name, number)
    var kind = CallScreenCore.Kind.UNCLEAR
    var said = ""
    var message = ""
    var connected = false
    var picked = false
    var muted = false
    var tap: CallTap.Session? = null
    CallHandover.register(this@screenCallDirect)
    try {
        hushForCall()
        callPending = false
        try { callEar.stop() } catch (e: Exception) { Quiet.note(e) }
        try { ear.release() } catch (e: Exception) { Quiet.note(e) }
        // उठाने से पहले ही ग्रीटिंग की आवाज़ तैयार (उठाते ही बोले - 10 सेकंड की चुप्पी नहीं)
        val greet = CallScreenCore.greeting(owner)
        val warm = async { try { CallTap.warm(speaker, listOf(greet)) } catch (e: Exception) { Quiet.note(e) } }
        val r = answerCall(false)
        picked = calls.inCall
        if (!picked) { DKLog.d("कॉलर आईडी: कॉल नहीं उठी ($r)"); warm.cancel(); return@coroutineScope }
        val t = CallTap.start(this@screenCallDirect)
        if (t == null) {
            // सीधा रास्ता नहीं खुला: कॉल मालिक को - काटना नहीं
            DKLog.d("कॉलर आईडी: सीधा रास्ता नहीं खुला - कॉल आपको दे रहा हूँ")
            connected = true
            CallScreen.alertOwner(this@screenCallDirect, who, CallScreenCore.Kind.UNCLEAR, "")
            giveToOwner(null, false)
            return@coroutineScope
        }
        tap = t
        // फ़ोन का माइक कॉल से हटे (आसपास की आवाज़ कॉलर तक नहीं) - फिर कॉल स्क्रीन हटाओ
        muted = !muteCall(true).contains("नहीं हो पाया")
        performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        CallHandover.note(this@screenCallDirect, "DK कॉल पर बात कर रहा है - $who", "आपके फ़ोन से आवाज़ नहीं आएगी। खुद बात करनी हो तो \"मैं बात करूँगा\" दबाइए।", "मैं बात करूँगा")
        warm.await()
        sayDirect(t, greet)
        val restLines = listOf(CallScreenCore.connectLine(owner), CallScreenCore.busyLine(owner), CallScreenCore.thanksLine(owner), CallScreenCore.HOLD_LINE)
        val warmRest = async { try { CallTap.warm(speaker, restLines) } catch (e: Exception) { Quiet.note(e) } }
        var wants = false
        for (turn in 1..3) {
            val heard = hearDirect(t, CallScreenCore.LISTEN_MS)
            if (!calls.inCall || CallHandover.takeAsked) break
            if (heard == null) { if (turn < 3) { sayDirect(t, CallScreenCore.REPEAT_LINE); continue } else break }
            said = (said + " " + heard).trim()
            if (CallScreenCore.asksSecret(heard)) sayDirect(t, CallScreenCore.NO_SECRET_LINE)
            kind = CallScreenCore.classify(said)
            wants = CallScreenCore.wantsOwner(said)
            if (kind != CallScreenCore.Kind.UNCLEAR || wants) break
            if (turn == 1) sayDirect(t, CallScreenCore.ASK_WHO_LINE)
        }
        warmRest.cancel()
        if (kind == CallScreenCore.Kind.UNCLEAR && said.isNotBlank()) kind = CallScreenCore.Kind.NORMAL
        DKLog.d("कॉलर आईडी: \"${said.take(60)}\" -> ${kind.hi}${if (wants) " (बात कराना चाहते हैं)" else ""}")
        suspend fun handover(): Boolean {
            if (!CallHandover.takeAsked) sayDirect(t, CallScreenCore.connectLine(owner))
            val took = CallHandover.takeAsked || ringOwner(t, who, kind, said)
            if (took && calls.inCall) { connected = true; giveToOwner(t, muted); tap = null; muted = false }
            return took
        }
        when {
            !calls.inCall -> Unit
            CallHandover.takeAsked -> { connected = true; giveToOwner(t, muted); tap = null; muted = false }
            CallScreenCore.connects(kind) || wants -> {
                if (!handover() && calls.inCall) {
                    sayDirect(t, CallScreenCore.ownerNoPickLine(owner))
                    message = hearDirect(t, CallScreenCore.MESSAGE_MS).orEmpty()
                    if (calls.inCall) { sayDirect(t, if (message.isBlank()) CallScreenCore.noMessageLine(owner) else CallScreenCore.thanksLine(owner)); if (calls.inCall) endCall() }
                }
            }
            said.isBlank() -> { sayDirect(t, CallScreenCore.noVoiceLine(owner)); if (calls.inCall) endCall() }
            else -> {
                sayDirect(t, CallScreenCore.busyLine(owner))
                message = hearDirect(t, CallScreenCore.MESSAGE_MS).orEmpty()
                if (CallHandover.takeAsked || (message.isNotBlank() && CallScreenCore.wantsOwner(message))) {
                    if (!handover() && calls.inCall) {
                        sayDirect(t, CallScreenCore.noMessageLine(owner)); if (calls.inCall) endCall()
                    }
                } else if (calls.inCall) {
                    sayDirect(t, if (message.isBlank()) CallScreenCore.noMessageLine(owner) else CallScreenCore.thanksLine(owner))
                    if (calls.inCall) endCall()
                }
            }
        }
    } catch (e: Exception) {
        DKLog.d("कॉलर आईडी (सीधा): ${e.message}"); DKBug.report("call", e, "कॉल स्क्रीनिंग - सीधा रास्ता")
    } finally {
        val left = tap
        if (left != null) {
            // कुछ अधूरा रह गया और कॉल चालू = मालिक को दो (DK चुपचाप कॉल नहीं पकड़े रहे)
            if (calls.inCall && !connected) { try { giveToOwner(left, muted) } catch (e: Exception) { Quiet.note(e) } } else left.close()
        }
        CallHandover.stopRing(this@screenCallDirect)
        CallHandover.clearNote(this@screenCallDirect)
        CallHandover.unregister(this@screenCallDirect)
        CallScreen.active = false
        DKState.set(Mode.IDLE)
        if (picked) {
            val m = CallScreenCore.Msg(System.currentTimeMillis(), number, name, name.isNotBlank(), kind, said, message, connected, why)
            CallScreen.save(this@screenCallDirect, m)
            if (!connected) CallScreen.notify(this@screenCallDirect, "कॉल का संदेश - $who", CallScreenCore.ownerNote(m))
        }
    }
}
