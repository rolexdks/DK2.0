package com.dk.assistant

import android.content.Context
import android.content.Intent
import com.dk.assistant.agent.master.DoneRules
import org.json.JSONObject

/**
 * 6 दिसंबर 2026 (मालिक: "जो काम बोला था वो दिखाओ" पर "कोई पेज नहीं खुला" - जबकि YouTube खोला था).
 * मालिक के दिए हर पूरे काम की सूची - फ़ोन में सेव (SharedPreferences, ऐप बंद होने के बाद भी, आख़िरी [DoneRules.KEEP]).
 * "मैंने क्या-क्या बोला?" = पूरी सूची क्रम से; "दिखाओ" / "फिर से खोलो" / "तीसरा वाला" = वही ऐप + वही सर्च दोबारा
 * (कॉल / मैसेज कभी दोबारा नहीं - सिर्फ़ कॉल लिस्ट / वही चैट खुलती है). नियम [DoneRules] में (JVM test).
 */
object DoneTasks {
    private const val KEY = "done_tasks_v1"
    /** DK ने सूची बोली = इतनी देर तक "तीसरा वाला दिखाओ" उसी सूची का नंबर */
    private const val LIST_FRESH_MS = 15 * 60_000L
    @Volatile private var cache: List<DoneRules.Task>? = null
    @Volatile private var listedAt = 0L

    private fun sp(c: Context) = c.getSharedPreferences("dk_prefs", Context.MODE_PRIVATE)

    fun all(c: Context): List<DoneRules.Task> = cache ?: DoneRules.decode(sp(c).getString(KEY, "")).also { cache = it }

    @Synchronized fun record(c: Context, make: (Int) -> DoneRules.Task?) {
        val l = all(c)
        val t = make(DoneRules.nextSeq(l)) ?: return
        val now = DoneRules.push(l, t)
        cache = now
        sp(c).edit().putString(KEY, DoneRules.encode(now)).apply()
        DKLog.d("काम की सूची: #${t.seq} ${t.kind.name} \"${DoneRules.describe(t).take(60)}\" (${now.size} याद)")
    }

    private fun home(c: Context): String = try {
        c.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName.orEmpty()
    } catch (_: Exception) { "" }

    /** अभी स्क्रीन पर कोई असली ऐप (होम / DK / system UI नहीं) */
    fun openApp(svc: DKAccessibilityService): String {
        val p = svc.currentPackage()
        return if (p.isBlank() || p == svc.packageName || p == "com.android.systemui" || p == home(svc)) "" else p
    }

    /** तेज़ रास्ते (बिना AI) का काम पूरा हुआ - पहले यही कहीं याद नहीं होता था */
    fun fast(svc: DKAccessibilityService, said: String, action: JSONObject, r: String) {
        if (!LiveFast.ok(action.optString("type"), r)) return
        val pkg = openApp(svc)
        record(svc) { n -> DoneRules.fromAction(n, said, action, pkg, System.currentTimeMillis()) }
    }

    /** AI एजेंट का काम पूरा - जो ऐप अभी खुला है वही (तेज़ रास्ते ने इसी बात का पहला हिस्सा लिखा हो तो उसी में ऐप भरो) */
    fun agent(svc: DKAccessibilityService, said: String) {
        val pkg = openApp(svc)
        val last = all(svc).lastOrNull()
        if (last != null && last.said == said.trim().take(200) && System.currentTimeMillis() - last.at < 10 * 60_000L) return
        record(svc) { n -> DoneRules.fromWords(n, said, pkg, AppLauncher.labelOf(svc, pkg), System.currentTimeMillis(), pkg.isNotBlank()) }
    }

    private fun failed(r: String) = r.startsWith("FAILED") || r.startsWith("ERROR") || r.startsWith("NEEDS") || r.startsWith("ASK") ||
        r.startsWith("Tool failed") || r.contains("\"status\":\"error\"") || r.startsWith("NOT ") || r.contains("nothing sent", true) || r.contains("कुछ नहीं भेजा")

    /** whatsapp_task का नतीजा -> सूची (भेजना / कॉल / वॉइस मैसेज) */
    private fun fromTool(svc: DKAccessibilityService, name: String, args: JSONObject, r: String, said: String) {
        if (failed(r)) return
        val act = args.optString("action").trim().lowercase()
        val contact = args.optString("contact").trim()
        val kind = when {
            name == "whatsapp_task" && act in com.dk.assistant.agent.social.WaVoiceRules.ACTIONS -> DoneRules.Kind.VOICE_MSG
            name == "whatsapp_task" && act in setOf("send_message", "send", "message", "chat_reply") -> DoneRules.Kind.MESSAGE
            name == "whatsapp_task" && act in setOf("voice_call", "video_call", "call", "audio_call") -> DoneRules.Kind.CALL
            else -> return
        }
        record(svc) { n ->
            DoneRules.Task(n, said.trim().take(200), "com.whatsapp", "WhatsApp", kind, contact = contact.take(60), text = args.optString("message").take(200), at = System.currentTimeMillis())
        }
    }

    /** मॉडल के संदर्भ में (हर connect / reconnect पर systemInstruction, एजेंट के note में) */
    fun contextFor(c: Context): String = DoneRules.contextBlock(all(c))

    private fun spokenText(args: JSONObject, heard: String) =
        (args.optString("request").ifBlank { args.optString("task") } + " " + heard).trim()

    /**
     * Live tool से पहले: "मैंने क्या-क्या बोला" = सूची; "जो काम बोला था दिखाओ" / "तीसरा वाला" = दोबारा चलाओ.
     * null = यह पुराने काम की बात नहीं (पुराना रास्ता).
     */
    suspend fun liveIntercept(svc: DKAccessibilityService, name: String, args: JSONObject, heard: String): String? {
        if (name !in setOf("phone_task", "computer_task", "show_page", "task_status", "whatsapp_task", "look_screen", "recall_conversation", "search_history")) return null
        val l = all(svc)
        if (name == "show_page") {
            if (args.optBoolean("list")) return listNote(l)
            val w = args.optString("which").trim()
            if (w.isNotBlank() && l.isNotEmpty()) return replay(svc, DoneRules.pick(l, DoneRules.refOf(w)) ?: return null)
        }
        val t = if (name == "whatsapp_task") heard else spokenText(args, heard)
        if (DoneRules.isListAsk(t)) return listNote(l)
        if (name == "whatsapp_task") {
            // "क्या भेजा था दिखाओ" = आख़िरी मैसेज वाली चैट (पूछे बिना)
            val ref = DoneRules.ref(t, l, afterList = System.currentTimeMillis() - listedAt < LIST_FRESH_MS)
            return if (ref == DoneRules.Ref.LastMessage && args.optString("contact").isBlank()) replay(svc, DoneRules.pick(l, ref) ?: return null) else null
        }
        if (name !in setOf("phone_task", "computer_task", "show_page")) return null
        val ref = DoneRules.ref(t, l, afterList = System.currentTimeMillis() - listedAt < LIST_FRESH_MS) ?: return null
        val task = DoneRules.pick(l, ref) ?: return null
        DKLog.d("काम की सूची: \"${t.take(40)}\" -> #${task.seq} दोबारा दिखाओ")
        return replay(svc, task)
    }

    private fun listNote(l: List<DoneRules.Task>): String {
        if (l.isNotEmpty()) listedAt = System.currentTimeMillis()
        return DoneRules.listReply(l)
    }

    /** सबसे ताज़ा काम दोबारा ([ShowPage.show] में कुछ याद न हो तब) */
    suspend fun replayLatest(svc: DKAccessibilityService): String? = all(svc).lastOrNull()?.let { replay(svc, it) }

    /** वही काम सामने: ऐप + वही सर्च; कॉल = कॉल लिस्ट; मैसेज = वही चैट. कुछ भेजा / मिलाया नहीं जाता */
    suspend fun replay(svc: DKAccessibilityService, t: DoneRules.Task): String {
        DKState.set(Mode.WORKING)
        val ok = try {
            if (t.kind == DoneRules.Kind.MESSAGE || t.kind == DoneRules.Kind.VOICE_MSG) {
                if (t.contact.isBlank()) false
                else !com.dk.assistant.agent.android.WaLook.openChat(svc, t.contact).startsWith("FAILED")
            } else {
                val a = DoneRules.replayAction(t)
                when {
                    a != null -> LiveFast.ok(a.optString("type"), svc.perform(a))
                    t.pkg.isNotBlank() -> svc.packageManager.getLaunchIntentForPackage(t.pkg)?.let { svc.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } ?: false
                    else -> false
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Quiet.note(e); false }
        DKLog.d("काम की सूची: #${t.seq} दोबारा -> ${if (ok) "खुला" else "नहीं खुला"}")
        return DoneRules.shownNote(t, ok)
    }

    /** हर tool के बाद: काम सूची में + नतीजे के साथ अब तक के काम (मॉडल को "वो वाला" याद रहे) */
    fun afterTool(svc: DKAccessibilityService, name: String, args: JSONObject, r: String, heard: String): String {
        try { fromTool(svc, name, args, r, heard.ifBlank { args.optString("contact") + " " + args.optString("message") }) } catch (e: Exception) { Quiet.note(e) }
        if (name !in setOf("phone_task", "show_page", "whatsapp_task")) return r
        // ऐप खुला हो तो "कुछ नहीं खुला" कभी नहीं
        val open = try { openApp(svc) } catch (_: Exception) { "" }
        val now = if (open.isNotBlank()) "\nON SCREEN NOW: ${AppLauncher.labelOf(svc, open).ifBlank { open }} is open (never say nothing is open)." else ""
        val ctx = contextFor(svc).take(700)
        return if (ctx.isBlank() && now.isBlank()) r else r.take(1500 - ctx.length - now.length).trimEnd() + now + ctx
    }
}
