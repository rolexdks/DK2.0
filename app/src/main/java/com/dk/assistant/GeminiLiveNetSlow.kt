package com.dk.assistant

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 18 दिसंबर 2026 (मालिक): बोलना खत्म -> Gemini देर कर रहा (धीमा/बंद इंटरनेट) = पहले से बनी छोटी आवाज़ ([NetSlowAck]).
 * उसी आवाज़ में जो अभी बोल रही है ([com.dk.assistant.voice.HeyDk.sameVoicePcm]); न बने तो चुप (दूसरी आवाज़ में नहीं).
 */
internal fun GeminiLive.watchNetSlow(turnAt: Long) {
    if (!Prefs.bool(svc, NetSlowAck.KEY, true)) return
    svc.scope.launch {
        var waited = 0L
        for (stage in 1..2) {
            val wait = NetSlowAck.delayFor(stage) - waited
            delay(wait); waited += wait
            if (stopped) return@launch
            val ok = NetSlowAck.due(true, eosAt == turnAt, firstAudioAt != 0L, isPlaying(), toolJobs.isNotEmpty(), turnDet.inSpeech, muteTurn)
            if (!ok) return@launch
            val female = try { GirlfriendPersona.female(Prefs.voiceGender(svc)) && !AssistantPersona.male(svc) && !JarvisMode.on(svc) } catch (e: Exception) { Quiet.note(e); true }
            val line = NetSlowAck.line(stage, female)
            val pcm = try { com.dk.assistant.voice.HeyDk.sameVoicePcm(svc, line, speakerId()) } catch (e: Exception) { Quiet.note(e); null }
            if (pcm == null) { log("जवाब ${waited / 1000.0}s से नहीं आया - \"$line\" इसी आवाज़ में बना नहीं, चुप रहा"); return@launch }
            // बनते-बनते जवाब आ गया = मत बोलो
            if (eosAt != turnAt || firstAudioAt != 0L || isPlaying()) return@launch
            log("जवाब ${waited / 1000.0}s से नहीं आया (धीमा इंटरनेट?) - पहले \"$line\" बोला, जवाब आते ही वह भी बजेगा")
            LatencyBoard.count(if (stage == 1) "धीमा जवाब: \"देखता हूँ\" बोला" else "धीमा इंटरनेट: \"एक पल\" बोला")
            LiveTurnProbe.said(line)
            playOut(pcm)
        }
    }
}
