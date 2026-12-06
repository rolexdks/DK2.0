package com.dk.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.dk.assistant.agent.social.WaVoiceRules
import com.dk.assistant.dkai.DkaiCastTts
import com.dk.assistant.dkai.DkaiKit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.resume

/**
 * 6 दिसंबर 2026 (मालिक): "फलाने को WhatsApp पर वॉइस मैसेज भेजो" - DK अपनी आवाज़ में बोलकर (TTS) फ़ाइल बनाए
 * और उसी कॉन्टैक्ट की चैट में भेजे.
 * तरीका: TTS -> M4A ([com.dk.assistant.dkai.BroadcastM4a]) -> Android Share Intent + jid (सीधे उसी की चैट, कॉन्टैक्ट चुनना नहीं) ->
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

    /** IO thread: आवाज़ की फ़ाइल (M4A; न बने तो WAV) या null */
    suspend fun make(c: Context, script: String): File? {
        val d = dir(c).apply { mkdirs() }
        d.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 3600_000L }?.forEach { it.delete() }
        val stamp = System.currentTimeMillis()
        val wav = File(d, "dk_voice_$stamp.wav")
        // 6 दिसंबर 2026 (मालिक: "वॉइस मैसेज फ़ोन की ऑफलाइन आवाज़ में गया - Gemini TTS की आवाज़ जानी चाहिए"): जड़ - Gemini का
        // एक ही प्रयास (22 s की सीमा, सिर्फ़ Live वाली keys) न चले तो चुपचाप फ़ोन की TTS. अब: आवाज़ वाली key + Live keys, छोटा फिर
        // लंबी सीमा वाला रास्ता, 2 बार; फ़ोन की आवाज़ कभी नहीं ([VoicePolicy.PHONE_TTS_ALLOWED] = false) - न बने तो सच बताओ.
        val ok = withContext(Dispatchers.IO) { geminiWav(c, script, wav) } ||
            (VoicePolicy.PHONE_TTS_ALLOWED && phoneTts(c, script, wav))
        if (!ok || !wav.isFile || wav.length() < 1000) return null
        return withContext(Dispatchers.IO) { DkaiCastTts.shareable(wav, d) }
    }

    /** Gemini TTS (DK की चुनी आवाज़) -> [out]. सब keys, 2 तरीके, 2 बार */
    internal fun geminiKeys(c: Context): List<String> = (listOf(Prefs.ttsGeminiKey(c)) + DkaiCastTts.keys(c)).filter { it.isNotBlank() }.distinct()

    private suspend fun geminiWav(c: Context, script: String, out: File): Boolean {
        val keys = geminiKeys(c)
        if (keys.isEmpty()) { DKLog.d("वॉइस मैसेज: Gemini की key नहीं"); return false }
        val voice = Prefs.geminiVoice(c)
        for (round in 0 until 2) {
            val w = try { GeminiTts.synthesizeAny(keys, script, voice, STYLE) } catch (e: Exception) {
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
        val script = WaVoiceRules.script(owner, msg)
        val f = make(svc, script) ?: return WaVoiceRules.TTS_FAILED
        DKLog.d("वॉइस मैसेज: \"${script.take(60)}\" -> ${f.name} (${f.length() / 1024} KB), $contact को WhatsApp पर")
        val a = JSONObject().put("action", "send_file").put("contact", contact).put("file", FILE_PREFIX + f.absolutePath)
        val r = com.dk.assistant.agent.android.SocialAgent.start(svc, a, com.dk.assistant.agent.social.Platform.WHATSAPP, ownerAsked = true)
        return if (r.contains("\"error\"") || r.startsWith("FAILED") || r.startsWith("ERROR")) r else r + "\n" + WaVoiceRules.sentNote(contact)
    }
}
