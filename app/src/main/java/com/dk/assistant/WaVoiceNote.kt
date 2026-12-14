package com.dk.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.dk.assistant.agent.social.WaVoiceFormat
import com.dk.assistant.agent.social.WaVoicePlayRules
import com.dk.assistant.agent.social.WaVoiceRules
import com.dk.assistant.dkai.DkaiCastTts
import com.dk.assistant.dkai.DkaiKit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.resume

/**
 * 6 दिसंबर 2026 (मालिक): "फलाने को WhatsApp पर वॉइस मैसेज भेजो" - DK अपनी आवाज़ में बोलकर (TTS) फ़ाइल बनाए
 * और उसी कॉन्टैक्ट की चैट में भेजे.
 * तरीका: TTS -> OGG Opus ([WaOpus], 8 दिसंबर 2026; न बने तो M4A [com.dk.assistant.dkai.BroadcastM4a]) -> Android Share Intent + jid (सीधे उसी की चैट, कॉन्टैक्ट चुनना नहीं) ->
 * WhatsApp की Send स्क्रीन पर "भेजें" Accessibility से (पहले से चलता SEND_FILE रास्ता).
 * Accessibility से माइक बटन दबाकर रिकॉर्ड करना भरोसे का नहीं (बटन दबाए रखना + स्पीकर की आवाज़ माइक में) - इसलिए नहीं.
 * आवाज़: Gemini TTS (DK की चुनी Live आवाज़); key / limit न चले तो फ़ोन की अपनी TTS.
 */
object WaVoiceNote {
    const val ACTION = WaVoiceRules.ACTION
    /** [com.dk.assistant.agent.android.FileFinder.find] इसे सीधे इसी फ़ाइल के रूप में ले */
    const val FILE_PREFIX = "dk_voice_note:"
    private const val DIR = "voice_notes"

    fun ownerName(c: Context): String = WaVoiceRules.ownerName(Prefs.realName(c), Prefs.userName(c))

    fun dir(c: Context) = File(c.cacheDir, DIR)

    /** IO thread: आवाज़ की फ़ाइल (OGG Opus = WhatsApp वॉइस नोट; न बने तो पुराना M4A; वह भी नहीं तो WAV) या null */
    suspend fun make(c: Context, script: String, voice: String? = null, style: String = STYLE): File? {
        val d = dir(c).apply { mkdirs() }
        // 7 दिसंबर 2026 (मालिक: "भेजा हुआ वॉइस मैसेज प्ले करके सुनाओ"): भेजे गए आख़िरी [WaVoicePlayRules.KEEP] की फ़ाइल कभी नहीं मिटती;
        // सिर्फ़ बिना भेजी (अधूरी) 24 घंटे पुरानी फ़ाइलें
        prune(c)
        val stamp = System.currentTimeMillis()
        // 8 दिसंबर 2026: सरल नाम voice_<समय> (.wav कच्ची, .ogg भेजने वाली, .m4a पुराना रास्ता)
        val wav = File(d, WaVoiceFormat.base(stamp) + ".wav")
        // 6 दिसंबर 2026 (मालिक: "वॉइस मैसेज फ़ोन की ऑफलाइन आवाज़ में गया - Gemini TTS की आवाज़ जानी चाहिए"): जड़ - Gemini का
        // एक ही प्रयास (22 s की सीमा, सिर्फ़ Live वाली keys) न चले तो चुपचाप फ़ोन की TTS. अब: आवाज़ वाली key + Live keys, छोटा फिर
        // लंबी सीमा वाला रास्ता, 2 बार; फ़ोन की आवाज़ कभी नहीं ([VoicePolicy.PHONE_TTS_ALLOWED] = false) - न बने तो सच बताओ.
        val ok = withContext(Dispatchers.IO) { geminiWav(c, script, wav, voice, style) } ||
            (VoicePolicy.PHONE_TTS_ALLOWED && phoneTts(c, script, wav))
        if (!ok || !wav.isFile || wav.length() < 1000) return null
        return withContext(Dispatchers.IO) { ogg(wav, d) ?: DkaiCastTts.shareable(wav, d) }
    }

    /**
     * 8 दिसंबर 2026 (मालिक: "वॉइस मैसेज 'ऑडियो फ़ाइल' नहीं, माइक + वेवफ़ॉर्म वाला वॉइस नोट दिखे"): WAV -> OGG Opus ([WaOpus]).
     * न बने (Android 10 से पुराना / encoder नहीं / फ़ाइल ग़लत) = null + लॉग में कारण -> पुराना M4A ताकि संदेश न छूटे.
     */
    private fun ogg(wav: File, d: File): File? {
        val out = File(d, wav.nameWithoutExtension + ".ogg")
        return try {
            val (pcm, rate) = DkaiKit.wavPcm(wav.readBytes())
            val info = WaOpus.encode(pcm, rate, out)
            DKLog.d("वॉइस मैसेज: OGG Opus बना और जाँचा (${out.name}, ${out.length() / 1024} KB, ${info.durationMs} ms, ${WaVoiceFormat.OPUS_RATE} Hz मोनो, " +
                "${WaVoiceFormat.BIT_RATE / 1000} kbps, pre-skip ${info.preSkip}, ${info.pages} pages)")
            out
        } catch (e: Throwable) {
            out.delete()
            DKLog.d("वॉइस मैसेज: OGG Opus नहीं बना (${e.javaClass.simpleName}: ${e.message?.take(80)}) - पुराना M4A (ऑडियो) भेज रहा हूँ")
            null
        }
    }

    /**
     * WhatsApp ने OGG Opus वाला share नहीं लिया (Intent नहीं खुला) = उसी आवाज़ की पुरानी M4A फ़ाइल (content:// uri, MIME) - SocialAgent.open
     * दोबारा उसी चैट में भेजे. [uri] हमारी voice_notes की .ogg न हो = null.
     */
    fun m4aFallback(c: Context, uri: String): Pair<String, String>? = try {
        val name = android.net.Uri.parse(uri).lastPathSegment.orEmpty().substringAfterLast('/')
        val f = File(dir(c), name)
        if (!name.endsWith(".ogg") || !f.isFile) null else {
            val wav = File(dir(c), f.nameWithoutExtension + ".wav")
            val m4a = if (wav.isFile) DkaiCastTts.shareable(wav, dir(c)) else null
            if (m4a == null || m4a.extension != "m4a" || !m4a.isFile) null
            else androidx.core.content.FileProvider.getUriForFile(c, c.packageName + ".files", m4a).toString() to WaVoiceFormat.M4A_MIME
        }
    } catch (e: Exception) { DKLog.d("वॉइस मैसेज: M4A fallback नहीं बना (${e.message?.take(60)})"); null }

    /** Gemini TTS (DK की चुनी आवाज़) -> [out]. सब keys, 2 तरीके, 2 बार */
    internal fun geminiKeys(c: Context): List<String> = (listOf(Prefs.ttsGeminiKey(c)) + DkaiCastTts.keys(c)).filter { it.isNotBlank() }.distinct()

    private suspend fun geminiWav(c: Context, script: String, out: File, voiceOverride: String? = null, style: String = STYLE): Boolean {
        val keys = geminiKeys(c)
        if (keys.isEmpty()) { DKLog.d("वॉइस मैसेज: Gemini की key नहीं"); return false }
        val voice = voiceOverride?.takeIf { it.isNotBlank() } ?: Prefs.geminiVoice(c)
        for (round in 0 until 2) {
            val w = try { GeminiTts.synthesizeAny(keys, script, voice, style) } catch (e: Exception) {
                DKLog.d("वॉइस मैसेज: Gemini आवाज़ (तेज़ रास्ता) नहीं बनी: ${e.message?.take(80)}")
                try { GeminiTts.synthesizeDialog(keys, listOf("DK" to script), mapOf("DK" to voice), "warm, clear, polite personal assistant") } catch (e2: Exception) {
                    DKLog.d("वॉइस मैसेज: Gemini आवाज़ (लंबा रास्ता) नहीं बनी: ${e2.message?.take(80)}"); null
                }
            }
            if (w != null) {
                val ok = try { val (pcm, rate) = DkaiKit.wavPcm(w); DkaiCastTts.writeWav(out, pcm, rate); true } catch (e: Exception) { Quiet.note(e); false }
                if (ok && out.length() >= 1000) { DKLog.d("वॉइस मैसेज: Gemini आवाज़ ($voice) बनी"); return true }
            }
            if (round == 0) kotlinx.coroutines.delay(1500)
        }
        return false
    }

    private const val STYLE = "Say it warmly and clearly, like a polite personal assistant:"

    private suspend fun phoneTts(c: Context, text: String, out: File): Boolean = withTimeoutOrNull(25_000) {
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                var tts: TextToSpeech? = null
                fun end(ok: Boolean) { try { tts?.shutdown() } catch (e: Exception) { Quiet.note(e) }; if (cont.isActive) cont.resume(ok) }
                tts = TextToSpeech(c.applicationContext) { st ->
                    if (st != TextToSpeech.SUCCESS) { end(false); return@TextToSpeech }
                    val t = tts ?: return@TextToSpeech end(false)
                    t.language = java.util.Locale("hi", "IN")
                    t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) = Unit
                        override fun onDone(id: String?) { end(true) }
                        @Deprecated("old api") override fun onError(id: String?) { end(false) }
                    })
                    if (t.synthesizeToFile(text, null, out, "dk_voice") != TextToSpeech.SUCCESS) end(false)
                }
                cont.invokeOnCancellation { try { tts?.shutdown() } catch (e: Exception) { Quiet.note(e) } }
            }
        }
    } ?: false

    /** whatsapp_task action=send_voice_note: बोलो -> फ़ाइल -> उसी की चैट में भेजो */
    suspend fun send(svc: DKAccessibilityService, args: JSONObject): String {
        val contact = args.optString("contact").trim()
        val msg = args.optString("message").trim()
        if (contact.isBlank() || msg.isBlank()) return WaVoiceRules.NEED_FIELDS
        val owner = ownerName(svc)
        if (owner.isBlank()) return WaVoiceRules.NAME_MISSING
        DKState.set(Mode.WORKING)
        // 7 दिसंबर 2026 (मालिक): "नमस्ते / Good evening, मैं DK हूँ, धीरज सर का असिस्टेंट। उन्होंने कहा है कि ..."
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        // 14 दिसंबर 2026 (मालिक): जो किरदार अभी बात कर रहा (ULTRON / VENOM / JARVIS / FRIDAY) वही अपने नाम, आवाज़ और अंदाज़ से
        val p = PersonaCore.active(svc)
        val script = if (p == PersonaType.DK) WaVoiceRules.greetScript(owner, msg, hour, args.optString("greet"))
            else WaVoiceRules.agentScript(p, owner, msg, hour, args.optString("greet"))
        val f = (if (p == PersonaType.DK) make(svc, script) else make(svc, script, agentVoice(svc, p), WaVoiceRules.voiceStyle(p)))
            ?: return WaVoiceRules.TTS_FAILED
        DKLog.d("वॉइस मैसेज: \"${script.take(60)}\" -> ${f.name} (${f.length() / 1024} KB), $contact को WhatsApp पर")
        val a = JSONObject().put("action", "send_file").put("contact", contact).put("file", FILE_PREFIX + f.absolutePath)
        val r = com.dk.assistant.agent.android.SocialAgent.start(svc, a, com.dk.assistant.agent.social.Platform.WHATSAPP, ownerAsked = true)
        if (r.contains("\"error\"") || r.startsWith("FAILED") || r.startsWith("ERROR")) return r
        remember(svc, WaVoicePlayRules.Note(f.absolutePath, contact, System.currentTimeMillis(), script))
        return r + "\n" + WaVoiceRules.sentNote(contact)
    }

    /** किरदार की Gemini आवाज़: JARVIS = Settings वाली, बाकी = उनकी अपनी (DK = चुनी हुई) */
    fun agentVoice(c: Context, p: PersonaType): String = when (p) {
        PersonaType.DK -> Prefs.geminiVoice(c)
        PersonaType.JARVIS -> JarvisMode.voice(c)
        else -> p.voiceId
    }

    // ------------------------------------------------------------------ 7 दिसंबर 2026: भेजे गए वॉइस मैसेज याद + सुनाना

    private const val SENT_KEY = "wa_voice_sent_v1"
    private fun sp(c: Context) = c.getSharedPreferences("dk_prefs", Context.MODE_PRIVATE)

    /** भेजे गए वॉइस मैसेज (पुराने से नए) - ऐप बंद / फ़ोन restart के बाद भी (SharedPreferences) */
    fun sent(c: Context): List<WaVoicePlayRules.Note> = WaVoicePlayRules.decode(sp(c).getString(SENT_KEY, ""))

    /** सबसे नया कब भेजा (0 = कभी नहीं) - "play it" जैसे छोटे वाक्य पहचानने के लिए */
    fun lastSentAt(c: Context): Long = (try { sent(c).lastOrNull()?.at ?: 0L } catch (e: Exception) { Quiet.note(e); 0L }).also { WaVoicePlayRules.lastSentAt = maxOf(WaVoicePlayRules.lastSentAt, it) }

    @Synchronized fun remember(c: Context, n: WaVoicePlayRules.Note) {
        val before = sent(c)
        val after = WaVoicePlayRules.push(before, n)
        sp(c).edit().putString(SENT_KEY, WaVoicePlayRules.encode(after)).apply()
        WaVoicePlayRules.lastSentAt = n.at
        WaVoicePlayRules.dropped(before, after).forEach { o -> try { File(o.path).delete() } catch (e: Exception) { Quiet.note(e) } }
        DKLog.d("वॉइस मैसेज याद: ${n.contact} - ${File(n.path).name} (${after.size} याद)")
    }

    /** cache/voice_notes की सफ़ाई: सूची वाली फ़ाइलें रखो, बाकी (भेजी नहीं गईं) 24 घंटे बाद */
    private fun prune(c: Context) = try {
        val d = dir(c)
        val files = d.listFiles()?.map { it.name to it.lastModified() }.orEmpty()
        WaVoicePlayRules.toDelete(files, sent(c), System.currentTimeMillis()).forEach { File(d, it).delete() }
    } catch (e: Exception) { Quiet.note(e) }

    /**
     * Live tool play_last_voice_message (और whatsapp_task action): सेव की फ़ाइल फ़ोन के स्पीकर पर; फ़ाइल नहीं = WhatsApp की उसी चैट में
     * आख़िरी वॉइस मैसेज के play पर tap. [hold] = Live की माइक रोको (true) / फिर सुनो (false).
     */
    suspend fun playLast(svc: DKAccessibilityService, contactRaw: String, hold: (Boolean) -> Unit, beforeStart: suspend () -> Unit = {}): String {
        val contact = contactRaw.trim()
        val list = sent(svc)
        val n = WaVoicePlayRules.pick(list, contact) ?: return WaVoicePlayRules.noneNote(contact).also { DKLog.d("वॉइस मैसेज सुनाना: कोई भेजा नहीं (${contact.ifBlank { "कोई भी" }})") }
        val f = File(n.path)
        if (f.isFile && f.length() > 0) {
            val ok = WaVoicePlayer.play(svc, f, hold, beforeStart)
            DKLog.d("वॉइस मैसेज सुनाना: ${n.contact} - ${f.name} -> ${if (ok) "चल रहा" else "नहीं चला"}")
            if (ok) return WaVoicePlayRules.playingNote(n)
        } else DKLog.d("वॉइस मैसेज सुनाना: फ़ाइल नहीं मिली (${f.name}) - WhatsApp में ${n.contact} की चैट")
        if (n.contact.isBlank()) return WaVoicePlayRules.failNote("the saved file is missing and the contact is unknown")
        val r = com.dk.assistant.agent.android.WaLook.playLastVoice(svc, n.contact)
        if (r != null) return WaVoicePlayRules.failNote(r)
        // WhatsApp ख़ुद चला रहा है (कितनी देर पता नहीं) - बोली बात की लंबाई जितना माइक रोको, फिर सुनो
        val ms = WaVoicePlayRules.holdMs(n.text)
        hold(true)
        kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { kotlinx.coroutines.delay(ms); hold(false) }
        return WaVoicePlayRules.fallbackNote(n.contact)
    }
}
