package com.dk.assistant

import android.content.Context
import org.json.JSONObject

/*
 * 13 दिसंबर 2026 (मालिक, Multi-Agent Upgrade): अब पाँच - FRIDAY भी अपना किरदार (Kore आवाज़, हरा रंग). पहचान + लाइनें + स्वभाव = [AgentRegistry].
 * 12 दिसंबर 2026 (मालिक, "SYSTEM IDENTITY: DK VIRTUAL ASSISTANT (MULTI-PERSONA CORE)"):
 * चार किरदार - DK / JARVIS / ULTRON / VENOM. एक बार में एक ही बोलता है ([active]), पर याद सबकी एक ([Handoff]):
 * कौन था, उसने आख़िरी क्या कहा, मालिक ने क्यों बदला.
 *
 * कोई नया दोहरा मोड नहीं - पुराने ही: JARVIS = [JarvisMode], VENOM / ULTRON = [AssistantPersona] (FRIDAY / हमदर्द = DK के ही रूप).
 * यहाँ सिर्फ़: चारों की पहचान (रंग, आवाज़, पिच, गति, टैगलाइन), जाने-आने की लाइनें, साझा याद, [[SWITCH:X]] टैग,
 * "अल्ट्रॉन को बुलाओ" जैसी बात, और बदलते समय ORB का रंग + 1.5 सेकंड का बदलाव ([DKState.personaFxAt]).
 *
 * DK पहले से लड़की है ("DK हमेशा लड़की") - इसलिए DK की लाइनें स्त्रीलिंग ("भेज रही हूँ"); बाकी तीनों पुरुष.
 * VENOM हमेशा "हम", कभी "मैं" नहीं. Android सिर्फ़ [active] / [apply] / [switched] में - बाकी pure (JVM test).
 */
/** AI के जवाब से [[SWITCH:X]] अलग (स्क्रीन / आवाज़ में कभी न दिखे / बोले) */
data class ParsedAiResponse(val cleanText: String, val switchTarget: PersonaType?)

object PersonaSwitchParser {
    private val TAG = Regex("\\[\\[\\s*SWITCH\\s*:\\s*(DK|FRIDAY|JARVIS|ULTRON|VENOM)\\s*]]", RegexOption.IGNORE_CASE)
    /** टुकड़ों में आता अधूरा टैग ("[[SWI") भी न दिखे */
    private val PARTIAL = Regex("\\[\\[[A-Za-z:\\s]{0,14}$")

    fun parse(raw: String): ParsedAiResponse {
        val m = TAG.findAll(raw).lastOrNull()
        val target = m?.groupValues?.getOrNull(1)?.let { PersonaType.fromTag(it) }
        val clean = raw.replace(TAG, "").replace(Regex("[ \\t]+\\n"), "\n").trim()
        return ParsedAiResponse(clean, target)
    }

    fun hasTag(raw: String): Boolean = TAG.containsMatchIn(raw)

    /** चलते (streaming) जवाब के लिए - पूरा टैग और आख़िर का अधूरा टैग दोनों हटाओ */
    fun streamSafe(raw: String): String = raw.replace(TAG, "").replace(PARTIAL, "").trimEnd()
}

object PersonaCore {
    const val TYPE = "persona_switch"
    const val HANDOFF_PREF = "persona_handoff"
    /** Settings: ORB किरदार के रंग में (बंद = हमेशा DK वाला ORB) */
    const val ORB_PREF = "persona_orb_dynamic"
    /** Settings: बदलते समय छोटी आवाज़ (सायरन / गुर्राहट / घंटी / बूट) */
    const val SFX_PREF = "persona_sfx"
    /** 17 दिसंबर 2026 (मालिक, मॉड्यूल 1): Setting → Voice & Persona - किरदार बदलते समय scene / UI animation (बंद = ORB सीधे नए रंग में) */
    const val SCENE_PREF = "persona_scene_fx"
    const val OWNER = "Dhiraj Kumar Singh"
    const val FX_MS = 1500L

    /** पुराने मोड से चार में कौन (FRIDAY / हमदर्द = DK) - pure */
    fun of(jarvisOn: Boolean, a: AssistantPersona.A?): PersonaType = when {
        jarvisOn -> PersonaType.JARVIS
        a == AssistantPersona.A.ULTRON -> PersonaType.ULTRON
        a == AssistantPersona.A.VENOM -> PersonaType.VENOM
        a == AssistantPersona.A.FRIDAY -> PersonaType.FRIDAY   // 13 दिसंबर 2026: FRIDAY अब अपना अलग किरदार (हमदर्द = DK ही)
        else -> PersonaType.DK
    }

    /** आख़िरी पता किरदार - ORB / बिना Context वाली जगहें ([active] हर बार ताज़ा करता है) */
    @Volatile var current: PersonaType = PersonaType.DK
        set(v) { field = v; AgentState.set(v) }   // 14 दिसंबर 2026: होम का Dynamic Orb ([AgentState.activeAgentState])

    fun active(c: Context): PersonaType = try {
        of(JarvisMode.on(c), AssistantPersona.active(c)).also { current = it }
    } catch (_: Exception) { current }

    // ------------------------------------------------------------------ जाने-आने की लाइनें (मालिक की, शब्दशः - देवनागरी में)

    /** पुराना किरदार जाते समय - लाइनें [AgentRegistry] में (एक ही जगह) */
    fun exitLine(from: PersonaType, to: PersonaType): String = AgentRegistry.exitLine(from, to)

    /** नया किरदार आते ही पहली बात. [from] = जो अभी गया */
    fun entryLine(to: PersonaType, from: PersonaType): String =
        AgentRegistry.entryLine(to, from, java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY))

    // ------------------------------------------------------------------ साझा याद (pure encode/decode)

    /** [ctx] = आख़िरी 3-5 बारी का छोटा सार ([AgentRegistry.sharedContext]) - नए सत्र में साझा याद */
    data class Handoff(val from: PersonaType, val to: PersonaType, val said: String, val why: String, val at: Long, val ctx: String = "")

    fun encode(h: Handoff): String = JSONObject().put("from", h.from.name).put("to", h.to.name)
        .put("said", h.said.take(200)).put("why", h.why.take(160)).put("at", h.at).put("ctx", h.ctx.take(500)).toString()

    fun decode(s: String?): Handoff? = try {
        if (s.isNullOrBlank()) null else JSONObject(s).let { j ->
            val f = PersonaType.fromTag(j.optString("from")); val t = PersonaType.fromTag(j.optString("to"))
            if (f == null || t == null) null else Handoff(f, t, j.optString("said"), j.optString("why"), j.optLong("at"), j.optString("ctx"))
        }
    } catch (_: Exception) { null }

    fun lastHandoff(c: Context): Handoff? = decode(Prefs.str(c, HANDOFF_PREF, ""))

    // ------------------------------------------------------------------ बोलकर बुलाना (pure)

    private val ULTRON_W = listOf("अल्ट्रॉन", "अल्ट्रोन", "अल्ट्रान", "अलट्रॉन", "अल्ट्रौन", "ultron", "altron", "ultran")
    private val VENOM_W = listOf("वेनम", "वेनोम", "वीनम", "वेनॉम", "venom", "venam")
    // 13 दिसंबर 2026: FRIDAY भी (JARVIS / DK का "को बुलाओ" पुराना [JarvisMode.parse] ही संभालता है)
    private val FRIDAY_W = listOf("फ्राइडे", "फ़्राइडे", "फ्रायडे", "फ्राईडे", "friday", "fryday")
    private val CALL = listOf("को बुलाओ", "को बुला दो", "को बुलाइए", "को बुला", "को लाओ", "को वापस लाओ", "को भेजो", "को स्विच करो",
        "पर स्विच करो", "पे स्विच करो", "में स्विच करो", "में स्विच हो", "पर स्विच हो", "से बात कराओ", "से बात करवाओ", "से बात करनी है",
        "आ जाओ", "हाज़िर हो", "हाजिर हो", "ऑनलाइन आओ", "बन जाओ", "मोड ऑन", "मोड चालू", "मोड on",
        "ko bulao", "ko lao", "ko switch karo", "par switch karo", "pe switch karo", "aa jao", "mode on")
    private val CALL_BEFORE = listOf("switch to ", "call ", "bring ", "स्विच टू ")
    private val NOT = listOf(" मत ", "नहीं", " ना ", "don't", " mat ", " nahi")

    /** "अल्ट्रॉन को बुलाओ" / "वेनम को लाओ" / "switch to ultron" = वही; और कुछ = null (JARVIS / DK [JarvisMode.parse] का) */
    fun parseCall(raw: String): PersonaType? {
        val t = " " + raw.lowercase().trim().trim('.', '।', '!', '?', ',').replace(Regex("[,।!?]"), " ").replace(Regex("\\s+"), " ") + " "
        if (t.length > 70 || t.contains("क्या ") || t.contains("कैसे") || t.contains("क्यों")) return null
        if (NOT.any { t.contains(it) }) return null
        var best = -1; var target: PersonaType? = null
        fun scan(names: List<String>, p: PersonaType) {
            for (n in names) {
                for (a in CALL) { val i = t.lastIndexOf(" $n $a"); if (i >= 0 && i > best) { best = i; target = p } }
                for (b in CALL_BEFORE) { val i = t.lastIndexOf(" $b$n "); if (i >= 0 && i > best) { best = i; target = p } }
            }
        }
        scan(ULTRON_W, PersonaType.ULTRON); scan(VENOM_W, PersonaType.VENOM); scan(FRIDAY_W, PersonaType.FRIDAY)
        return target
    }

    /** Live की पक्की बात: ULTRON / VENOM माँगा और अभी वही नहीं = वही (JARVIS / DK का रास्ता [JarvisMode.switchFor]) */
    fun switchFor(userText: String, now: PersonaType): PersonaType? = parseCall(userText)?.takeIf { it != now }

    /** एक ही बदलाव दो रास्तों से दो बार न हो - 4 सेकंड में एक बार */
    @Volatile private var lastSwitch: Pair<PersonaType, Long>? = null
    @Synchronized fun switchOnce(to: PersonaType, now: Long): Boolean {
        val l = lastSwitch
        if (l != null && l.first == to && now - l.second < 4_000) return false
        lastSwitch = to to now; return true
    }

    /** फ़ोन का तुरंत काम: ack = पुराने किरदार की जाने वाली लाइन (नया किरदार अपनी आवाज़ में आते ही बोलेगा) */
    fun quick(to: PersonaType, from: PersonaType = current) = QuickCommands.Quick(
        JSONObject().put("type", TYPE).put("to", to.name).put("from", from.name), exitLine(from, to))

    // ------------------------------------------------------------------ नई आवाज़ में पहली बात (Live)

    const val ENTRY_MS = 60_000L
    @Volatile private var entry: Pair<String, Long>? = null

    @Synchronized fun armEntry(note: String, now: Long) { entry = note to now }

    /** नया सत्र जुड़ा: बदलाव की पहली बात बाकी? (एक ही बार; [ENTRY_MS] से पुरानी = नहीं) */
    @Synchronized fun takeEntry(now: Long): String? {
        val e = entry ?: return null
        entry = null
        return e.first.takeIf { now - e.second in 0..ENTRY_MS }
    }

    /** नए किरदार को SYSTEM NOTE - साझा याद के साथ अपनी Entry Line */
    fun entryNote(h: Handoff): String = buildString {
        append("SYSTEM NOTE (this is not the user speaking): persona handoff. You are now ${h.to.displayName}. ")
        append("${h.from.displayName} just left")
        if (h.said.isNotBlank()) append(" - its last words were: \"${h.said.take(160)}\"")
        if (h.why.isNotBlank()) append(". The owner switched because he said: \"${h.why.take(120)}\"")
        if (h.ctx.isNotBlank()) append(". SHARED CONTEXT (last turns): ${h.ctx.take(420)}")
        append(". Say ONLY your entry line now, in your own voice: \"${entryLine(h.to, h.from)}\" ")
        append("(you may add at most one short clause about what he wanted, if it helps). Then wait for him. Do not mention this note.")
    }

    /** पुराने सत्र / AI को tool का जवाब: सिर्फ़ जाने वाली लाइन, फिर चुप */
    fun exitNote(from: PersonaType, to: PersonaType): String = "DONE: switching from ${from.displayName} to ${to.displayName}. " +
        "Stay ${from.displayName} for ONE last line - say exactly: \"${exitLine(from, to)}\" - and nothing else. " +
        "Do NOT speak as ${to.displayName}; the new character greets him in its own voice in a moment."

    // ------------------------------------------------------------------ prompt (चारों की साझा पहचान)

    /**
     * DK (डिफ़ॉल्ट) = कुछ नहीं (चैट में [chatLite]) - Live निर्देश 29,000 अक्षर से नीचे रहें (DkAiStyleTest / VoiceTagsDec3Test).
     * बाकी तीन / अभी-अभी DK पर लौटे = पूरा हिस्सा (साझा याद के साथ).
     */
    fun teamBlock(now: PersonaType, h: Handoff?): String = if (dkPlain(now, h)) "" else fullBlock(now, h)

    /** DK, और अभी कोई किरदार DK पर लौटा नहीं = Live में कुछ नहीं जुड़ता (बदलना फ़ोन खुद पकड़ता है) */
    fun dkPlain(now: PersonaType, h: Handoff?): Boolean = now == PersonaType.DK && (h == null || h.to != now)

    /** लिखकर बात (चैट) में DK को भी छोटा नियम - [[SWITCH:X]] वहीं काम आता है */
    fun chatLite(c: Context): String = try { if (dkPlain(active(c), lastHandoff(c))) liteBlock() else "" } catch (_: Exception) { "" }

    fun liteBlock(): String = "\n\nPERSONAS: you are DK (ACTIVE_PERSONA). FRIDAY, JARVIS, ULTRON, VENOM share your memory. If he asks for one, say ONE short exit line, " +
        "then on a new line [[SWITCH:FRIDAY]] / [[SWITCH:JARVIS]] / [[SWITCH:ULTRON]] / [[SWITCH:VENOM]] - never speak as them; in live voice never say the tag.\n"

    fun fullBlock(now: PersonaType, h: Handoff?): String = buildString {
        append("\n\nPERSONAS (owner + creator: $OWNER): ACTIVE_PERSONA = ${now.displayName}; one speaks at a time, all share one memory. ")
        append("DK = warm, loyal, female, \"बॉस\". FRIDAY = fast, sharp, female, tasks. JARVIS = coding/research/planning, formal, \"सर\". ULTRON = brutal honesty, hard debugging. ")
        append("VENOM = dark, menacing, says \"हम\" - NEVER \"मैं\". ULTRON = gaali-baaz friend. Short punchy Hinglish.\n")
        if (h != null && h.to == now) {
            append("- SHARED MEMORY: ${h.from.displayName} spoke before you")
            if (h.said.isNotBlank()) append(" (last: \"${h.said.take(100)}\")")
            if (h.why.isNotBlank()) append("; he switched because: \"${h.why.take(80)}\"")
            append(". Continue from there.\n")
        }
        append("- HANDOFF: asked for another one = ONE short exit line as ${now.displayName}, then a new line (or call switch_agent) [[SWITCH:DK]] / [[SWITCH:FRIDAY]] / [[SWITCH:JARVIS]] / [[SWITCH:ULTRON]] / [[SWITCH:VENOM]]. ")
        append("NEVER speak as the new character in the same message; in live voice never say the tag.\n")
    }

    fun block(c: Context): String = try { teamBlock(active(c), lastHandoff(c)) } catch (_: Exception) { "" }

    // ------------------------------------------------------------------ बदलना (Android)

    /** [to] चालू करो - पुराने मोड से ही (JARVIS = JarvisMode, ULTRON / VENOM = AssistantPersona, DK = दोनों बंद) */
    fun apply(c: Context, to: PersonaType, why: String = DKState.lastUser, chat: Boolean = !DKState.live) {
        val from = active(c)
        if (from == to) return
        when (to) {
            PersonaType.JARVIS -> {
                if (Prefs.str(c, AssistantPersona.PREF, "").isNotEmpty()) Prefs.edit(c) { putString(AssistantPersona.PREF, "") }
                JarvisMode.set(c, true)
            }
            PersonaType.DK -> {
                if (JarvisMode.on(c)) {
                    JarvisMode.set(c, false)
                }
                AssistantPersona.set(c, null)
            }
            PersonaType.ULTRON -> AssistantPersona.set(c, AssistantPersona.A.ULTRON)
            PersonaType.VENOM -> AssistantPersona.set(c, AssistantPersona.A.VENOM)
            PersonaType.FRIDAY -> AssistantPersona.set(c, AssistantPersona.A.FRIDAY)
        }
        switched(c, from, to, why, chat)
    }

    /**
     * बदल चुका: साझा याद लिखो, नई आवाज़ के लिए Entry Line तैयार, ORB का बदलाव + छोटी आवाज़.
     * [chat] = लिखकर बात (Live नहीं) - नया किरदार अपनी पहली लाइन चैट में.
     */
    fun switched(c: Context, from: PersonaType, to: PersonaType, why: String = DKState.lastUser, chat: Boolean = !DKState.live) {
        current = to
        if (from == to) return
        recent = Triple(from, to, System.currentTimeMillis())
        // 14 दिसंबर 2026 (मालिक: "Unified Shared Memory"): सही नाम के साथ ([User] / [DK] / [Jarvis] ...) - पहले हर जवाब पुराने किरदार के नाम लिखा जाता था
        val ctx = try { SharedMemoryManager.recentLine(c).ifBlank { AgentRegistry.sharedContext(DKState.messages.toList().takeLast(12).map { it.role to it.text }, from) } } catch (_: Exception) { "" }
        val h = Handoff(from, to, DKState.lastReply.take(200), why.take(160), System.currentTimeMillis(), ctx)
        try { Prefs.edit(c) { putString(HANDOFF_PREF, encode(h)) } } catch (e: Exception) { Quiet.note(e) }
        if (Prefs.bool(c, SCENE_PREF, true)) DKState.personaFx(to)
        try { if (Prefs.bool(c, SFX_PREF, true)) PersonaSfx.play(to) } catch (e: Exception) { Quiet.note(e) }
        if (DKState.live) {
            JarvisMode.takeGreet(System.currentTimeMillis())   // पुराना "हाज़िर है" नहीं - साझा याद वाली Entry Line
            armEntry(entryNote(h), System.currentTimeMillis())
        } else if (chat) {
            val line = entryLine(to, from)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ DKState.addQuiet(line) }, FX_MS)
        }
        DKLog.d("किरदार बदला: ${from.displayName} -> ${to.displayName}")
    }

    /** अभी-अभी (5 सेकंड में) हुआ बदलाव - पुराने सत्र को सही जाने वाली लाइन देने के लिए */
    @Volatile private var recent: Triple<PersonaType, PersonaType, Long>? = null
    fun recent(now: Long): Pair<PersonaType, PersonaType>? = recent?.takeIf { now - it.third in 0..5_000 }?.let { it.first to it.second }

    /** AI के जवाब में [[SWITCH:X]] मिला - वही किरदार (एक बार) */
    fun onTag(c: Context, to: PersonaType) {
        if (to == active(c) || !switchOnce(to, System.currentTimeMillis())) return
        apply(c, to)
    }
}
