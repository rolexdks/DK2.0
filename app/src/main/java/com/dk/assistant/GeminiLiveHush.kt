package com.dk.assistant

/**
 * 9 दिसंबर 2026 (मालिक): बीच की परत - आपकी बात (फ़ोन का caption, अधूरा भी, या Live का अपना लिखा) में "चुप रहो" जैसा
 * हुक्म ([HushCmd]) आते ही:
 *  1. Gemini का बनता जवाब फेंको (muteTurn + dropOld) - आगे आए टुकड़े न बजें, न लिखे जाएँ
 *  2. बजती आवाज़ तुरंत बंद (AudioTrack flush + आवाज़ इंजन की कतार [flushPlayback]) + फ़ोन की अपनी आवाज़ (speaker)
 *  3. कोई जवाब नहीं ("ठीक है" भी नहीं): Live चुपचाप बंद (stopLive quiet) -> "Hey DK" चालू हो तो फिर वेक वर्ड सुनना
 * DK की अपनी गूँज ("...चुप...") = हुक्म नहीं. चल रहे काम (फ़ोन एजेंट वगैरह) नहीं रुकते - वह "सब काम रोको" ([StopAll]) है.
 * @return true = चुप कराया (बाकी caption / text वाला रास्ता न चले)
 */
@Volatile private var hushAt = 0L

internal fun GeminiLive.hushCheck(t: String, src: String): Boolean {
    val now = System.currentTimeMillis()
    val dkNear = isPlaying() || now - playEnd < 1500
    val echo = dkNear && BargeGate.isEcho(t, dkHeardNow())
    if (!HushCmd.act(t, Prefs.wakeWords(svc), dkNear, echo)) return false
    if (!HushCmd.fresh(hushAt, now)) return true
    hushAt = now
    muteTurn = true; muteAt = now
    dropOld = true
    askQueue.clear()
    flushPlayback()
    try { svc.speaker.stop() } catch (e: Exception) { Quiet.note(e) }
    DKState.hint("")
    log("चुप कराया ($src): \"${t.take(30)}\" - आवाज़ बंद, जवाब नहीं, वेक वर्ड पर वापस")
    android.os.Handler(android.os.Looper.getMainLooper()).post { svc.stopLive(HushCmd.why(t), quiet = true) }
    return true
}
