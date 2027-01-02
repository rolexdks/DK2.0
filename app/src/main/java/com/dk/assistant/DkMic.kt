package com.dk.assistant

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper

/** नियम (JVM test): बोलना रुकने के बाद कब अपने-आप रोकें */
object DkMicRules {
    /** Settings / चुनने की हर जगह पर सुनने वाले (DK के अंदर वाले) मॉडल का नाम */
    const val STT_NAME = "DK STT"
    /** बोले गए शब्द इतनी देर न बदलें = बात पूरी (अपने-आप रोको) */
    const val QUIET_END_MS = 2_200L
    /** कुछ न बोले तो इतनी देर बाद रोको */
    const val NOTHING_MS = 8_000L
    /** ज़्यादा से ज़्यादा */
    const val MAX_MS = 60_000L

    fun autoStop(text: String, sinceChangeMs: Long, totalMs: Long): Boolean =
        totalMs >= MAX_MS || (text.isBlank() && totalMs >= NOTHING_MS) || (text.isNotBlank() && sinceChangeMs >= QUIET_END_MS)
}

/**
 * 2 जनवरी 2027 (मालिक: "टीचर मोड / गेम मोड में माइक टैप करो तो Google वाला खुलता है - वह नहीं, DK के अंदर वाला ही खुले").
 * जड़: [TeacherActivity] और [com.dk.assistant.games.GameHubActivity] सीधे RecognizerIntent (Google का popup) खोलते थे.
 * अब वही DK STT जो चैट / DK AI का माइक चलाता है ([SherpaDictation.pick]: DK आवाज़ tinyasr -> Sherpa -> फ़ोन वाली
 * पहचान स्क्रीन के अंदर, कोई Google popup नहीं). टैप = सुनना शुरू, दोबारा टैप या चुप्पी = रोको और [onDone] में पूरा लिखा.
 */
class DkMic(
    private val act: Activity,
    /** बोलते-बोलते अब तक का लिखा */
    private val onText: (String) -> Unit,
    /** सुनना बंद: पूरा लिखा (खाली = कुछ नहीं सुना), [note] = गलती का संदेश */
    private val onDone: (text: String, note: String?) -> Unit,
) {
    private val h = Handler(Looper.getMainLooper())
    private var d: Dictation? = null
    private var last = ""
    private var changedAt = 0L
    private var startAt = 0L
    val listening: Boolean get() = d != null

    private val tick = object : Runnable {
        override fun run() {
            val cur = d ?: return
            val now = System.currentTimeMillis()
            if (DkMicRules.autoStop(cur.text, now - changedAt, now - startAt)) stop() else h.postDelayed(this, 250)
        }
    }

    /** टैप: चालू हो तो रोको, नहीं तो सुनो. false = माइक की इजाज़त माँगी (दोबारा टैप करें) */
    fun toggle(): Boolean {
        if (d != null) { stop(); return true }
        if (act.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            try { act.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 4711) } catch (e: Exception) { Quiet.note(e) }
            return false
        }
        last = ""; startAt = System.currentTimeMillis(); changedAt = startAt
        var mine: Dictation? = null
        val x = SherpaDictation.pick(act,
            onText = { t -> h.post { heard(mine, t) } },
            onLevel = { _ -> Unit },
            onEnd = { msg -> h.post { if (d === mine) finish(d?.text ?: last, msg) } },
            phone = { t, l, e -> InlineDictation(act, onText = t, onLevel = l, onEnd = e) })
        mine = x
        d = x
        try { x.start() } catch (e: Exception) { Quiet.note(e); finish("", "माइक शुरू नहीं हुआ"); return true }
        h.postDelayed(tick, 250)
        return true
    }

    private fun heard(mine: Dictation?, t: String) {
        if (d !== mine) return
        if (t != last) { last = t; changedAt = System.currentTimeMillis() }
        onText(t)
    }

    fun stop() {
        val x = d ?: return
        val t = try { x.stop() } catch (e: Exception) { Quiet.note(e); last }
        finish(t.ifBlank { last }, null)
    }

    fun cancel() {
        val x = d ?: return
        d = null; h.removeCallbacks(tick)
        try { x.cancel() } catch (e: Exception) { Quiet.note(e) }
    }

    private fun finish(t: String, note: String?) {
        if (d == null) return
        d = null; h.removeCallbacks(tick)
        onDone(t.trim(), note)
    }
}
