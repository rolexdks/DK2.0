package com.dk.assistant.connect

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 22 दिसंबर 2026 (मालिक: "कनेक्टर जुड़ने के बाद भी DK काम नहीं कर पाता"): Accessibility बंद हो तब भी चैट से कनेक्टर का असली काम.
 *
 * जड़: Accessibility बंद = [com.dk.assistant.ChatActivity] / DkaiScreen सिर्फ़ बातचीत वाला AI चलाते थे; कनेक्टर का action
 * (`{"type":"connector"}`) सिर्फ़ [com.dk.assistant.DKAccessibilityService.perform] में चलता था - इसलिए बिना Accessibility
 * Gmail / Calendar / Drive का कोई काम कभी होता ही नहीं था (सिर्फ़ "say" दिखता या "Accessibility चालू करें").
 *
 * यहाँ: वही एजेंट-prompt (BrainManager.next, जिसमें जुड़े कनेक्टर की सूची है), पर सिर्फ़ कनेक्टर / जोड़ने का कार्ड / पूछना -
 * स्क्रीन वाले काम नहीं. कुछ कदम तक: AI action -> कनेक्टर का असली नतीजा -> AI सच्चा जवाब.
 */
object ConnectorChat {
    const val MAX_ROUNDS = 5

    /** Pure: एक कदम के actions में से कनेक्टर वाले चलाओ (बाकी = साफ़ "यहाँ नहीं होता") */
    fun runActions(actions: JSONArray?, exec: (JSONObject) -> String): String {
        if (actions == null || actions.length() == 0) return ""
        val sb = StringBuilder()
        for (i in 0 until actions.length()) {
            val a = actions.optJSONObject(i) ?: continue
            val type = a.optString("type")
            val out = when (type) {
                ConnectorAgent.TYPE, ConnectorStatus.TYPE -> exec(a)
                "ask", "say", "wait" -> continue
                else -> "STEP_FAILED: '$type' needs the phone screen (Accessibility is off). Use only connector actions here."
            }
            sb.append(type).append(' ').append(a.optString("connector")).append('.').append(a.optString("action"))
                .append(" -> ").append(out.take(3500)).append('\n')
        }
        return sb.toString()
    }

    /** Pure: इस कदम में पूछना है? (भेजने से पहले "भेज दूँ?") */
    fun asks(resp: JSONObject): Boolean {
        val a = resp.optJSONArray("actions") ?: return false
        return (0 until a.length()).any { a.optJSONObject(it)?.optString("type") == "ask" }
    }

    /** Pure: पूछने वाले action का सवाल (न हो तो say) */
    fun askText(resp: JSONObject): String {
        val a = resp.optJSONArray("actions")
        val q = if (a == null) "" else (0 until a.length()).mapNotNull { a.optJSONObject(it) }
            .firstOrNull { it.optString("type") == "ask" }?.let { it.optString("question").ifBlank { it.optString("text") } }.orEmpty()
        return listOf(resp.optString("say"), q).filter { it.isNotBlank() }.distinct().joinToString(" ")
    }

    /** चैट (बिना Accessibility): बात जुड़े कनेक्टर की = कनेक्टर से जवाब; नहीं = null (पहले जैसी बातचीत) */
    suspend fun tryChat(c: Context, b: com.dk.assistant.BrainManager, text: String): String? {
        val id = ConnectorRoute.pick(c, text) ?: return null
        return run(c, b, text, id)
    }

    /** बातचीत वाले AI ने [SCREEN] कहा और कोई खाता जुड़ा है = पहले कनेक्टर से कोशिश (null = नहीं हुआ) */
    suspend fun onScreen(c: Context, b: com.dk.assistant.BrainManager, text: String): String? {
        if (!ConnectorRoute.anyConnected(c)) return null
        return run(c, b, text, ConnectorRoute.pick(c, text).orEmpty())
    }

    /**
     * चैट (बिना Accessibility) से: [id] वाले कनेक्टर का काम. नतीजा = चैट में दिखाने लायक जवाब (null = AI चला ही नहीं).
     */
    suspend fun run(c: Context, b: com.dk.assistant.BrainManager, text: String, id: String): String? {
        ConnectorRoute.remember(id)
        var feedback = "USER GOAL: $text\nNO SCREEN: Accessibility is off - only connector / connect / ask actions work now (no open_app, no taps)." +
            (if (id.isNotBlank()) ConnectorRoute.note(id) else "\nCONNECTOR FIRST: use the user's connected accounts directly with connector actions.")
        var lastSay = ""
        for (round in 1..MAX_ROUNDS) {
            com.dk.assistant.DKState.hint(if (round == 1) "जुड़े खाते से काम कर रहा हूँ…" else "नतीजा देख रहा हूँ…")
            val resp = try { b.next(feedback, null, feedback, chat = false) } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) { com.dk.assistant.DKLog.d("कनेक्टर चैट: AI नहीं चला ${e.message?.take(80)}"); return null }
            lastSay = resp.optString("say").ifBlank { lastSay }
            if (asks(resp)) { ConnectorRoute.remember(id); return askText(resp).ifBlank { "भेज दूँ?" } }
            val results = withContext(Dispatchers.IO) {
                runActions(resp.optJSONArray("actions")) { a ->
                    when (a.optString("type")) {
                        ConnectorAgent.TYPE -> ConnectorRunner.run(c, a.optString("connector"), a.optString("action"), a.opt("args"), a.optBoolean("confirmed", false))
                            .also { ConnectorRoute.remember(Catalog.resolve(a.optString("connector")).ifBlank { id }) }
                        else -> ConnectorStatus.offer(c, a.optString("connector"))
                    }
                }
            }
            if (results.isBlank() || (resp.optBoolean("done", false) && results.isBlank())) return lastSay.ifBlank { null }
            // नतीजा आया = AI को दिखाओ, वो सच्चा जवाब दे (या अगला कदम)
            feedback = "USER GOAL (same task, continue): $text\nNO SCREEN: only connector actions work now.\nRESULTS OF YOUR LAST ACTIONS:\n$results" +
                "\nNow tell the user exactly what the result says (short Hindi), or take the next connector step. A FAILED result = tell that problem, never say done."
        }
        return lastSay.ifBlank { null }
    }
}
