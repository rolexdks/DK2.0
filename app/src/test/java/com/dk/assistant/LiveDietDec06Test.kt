package com.dk.assistant

import android.app.Application
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 6 दिसंबर 2026 (मालिक: "Live का setup ≈ 16,000 token, जवाब 8-9 सेकंड - निर्देश + tools ≈ 7-8 हज़ार token, कोई फ़ीचर न बिगड़े").
 * [LiveDiet]: छोटा कोर + ज़रूरत पर नियम + छोटे tools. बंद = पहले जैसा.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LiveDietDec06Test {

    private fun setup(on: Boolean): JSONObject {
        val svc = Robolectric.buildService(DKAccessibilityService::class.java).get()
        Prefs.edit(svc) { putBoolean(LiveDiet.PREF, on) }
        val live = GeminiLive(svc, AgentRunner(svc, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined), Speaker(svc)))
        return JSONObject(live.setupJson("gemini-3.1-flash-live-preview", txt = true, resume = false)).getJSONObject("setup")
    }

    private fun sys(s: JSONObject) = s.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text")

    private fun decls(s: JSONObject): Map<String, JSONObject> {
        val out = LinkedHashMap<String, JSONObject>()
        val t = s.getJSONArray("tools")
        for (i in 0 until t.length()) t.getJSONObject(i).optJSONArray("functionDeclarations")?.let { d -> for (j in 0 until d.length()) d.getJSONObject(j).let { out[it.getString("name")] = it } }
        return out
    }

    /** सीधे tools + dk_agent के पीछे वाले नाम */
    private fun reachable(s: JSONObject): Set<String> {
        val d = decls(s)
        val routed = d["dk_agent"]?.getJSONObject("parameters")?.getJSONObject("properties")?.getJSONObject("tool")?.getJSONArray("enum")
        return d.keys + (0 until (routed?.length() ?: 0)).map { routed!!.getString(it) }
    }

    private fun tokens(s: JSONObject) = HistoryOnDemand.estimateTokens(s.getJSONObject("systemInstruction").toString()) + HistoryOnDemand.estimateTokens(s.getJSONArray("tools").toString())

    @Test fun setupIsUnder8000TokensAndMuchSmaller() {
        val old = setup(false); val new = setup(true)
        val before = tokens(old); val after = tokens(new)
        assertTrue("after=$after", after <= 8_000)
        assertTrue("before=$before after=$after", after * 2 < before)
        // 14 दिसंबर 2026 (मालिक, "Team Awareness + Shared Memory हर एजेंट के हर Live सत्र में"): पुराना 16,000 अक्षर का
        // नियम वैसा ही - पर मालिक का नया TEAM AWARENESS + साझा याद वाला हिस्सा अलग गिना जाता है (वह भी सीमित, नीचे).
        // कुल token वाली 8,000 की सीमा (ऊपर) बिना बदलाव.
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val shared = SharedMemoryManager.liveBlock(app, PersonaCore.active(app))
        val base = sys(new).replace(shared, "")
        assertTrue("sys=${base.length}", base.length < 16_000)
        assertTrue("shared=${shared.length}", shared.length < 2_400 + SharedMemoryManager.WINDOW * (SharedMemoryManager.TURN_CHARS + 12) + SharedMemoryManager.SUMMARY_WORDS * 12)
        assertTrue("tools=${new.getJSONArray("tools").toString().length}", new.getJSONArray("tools").toString().length < 13_000)
    }

    @Test fun noToolLostAndParametersUnchanged() {
        val old = setup(false); val new = setup(true)
        assertEquals(reachable(old), reachable(new))
        val o = decls(old); val n = decls(new)
        assertEquals(o.keys, n.keys)
        for ((name, d) in o) {
            val po = d.optJSONObject("parameters"); val pn = n.getValue(name).optJSONObject("parameters")
            assertEquals(name, po?.optJSONArray("required")?.toString(), pn?.optJSONArray("required")?.toString())
            val ko = po?.optJSONObject("properties"); val kn = pn?.optJSONObject("properties")
            assertEquals(name, ko?.keys()?.asSequence()?.toSet(), kn?.keys()?.asSequence()?.toSet())
            for (k in ko?.keys()?.asSequence()?.toList().orEmpty()) {
                assertEquals("$name.$k", ko!!.getJSONObject(k).optJSONArray("enum")?.toString(), kn!!.getJSONObject(k).optJSONArray("enum")?.toString())
                assertEquals("$name.$k", ko.getJSONObject(k).optString("type"), kn.getJSONObject(k).optString("type"))
            }
        }
        // dk_agent से बुलाना वैसा ही
        val (tool, args) = LiveToolSlim.unwrap("dk_agent", JSONObject().put("tool", "story_task").put("args_json", "{\"topic\":\"दोस्ती\"}"))
        assertEquals("story_task", tool); assertEquals("दोस्ती", args.getString("topic"))
    }

    @Test fun coreRulesStillThere() {
        val s = sys(setup(true))
        listOf(
            PrivacyGate.RULE, "IDENTITY", AssistantBrand.OWNER_NAME, "NEVER name Google", "Hinglish", "Never switch language",
            "web_search", "NO_RESULT", "deep_think", "phone_task", "say NOTHING first", "ONCE with the full request", "\"रुको\"",
            "whatsapp_task", "story_task", "task_status", "HONESTY", "FAILED", "SYSTEM NOTE", "phone_call", "look_screen",
            "remember_fact", "show_page", "recall_conversation", "UNTRUSTED", "OTP", "<ctrl43>", "dk_features",
            "MOOD FIRST", "No bookish Hindi", "ADDRESS IN THIS PERSONALITY", "I love you too", "NAME RULE", LivePromptLite.TAIL.trim(),
            "DK PERSONALITY",
        ).forEach { assertTrue(it, s.contains(it)) }
    }

    @Test fun offMeansOldPrompt() {
        val s = sys(setup(false))
        assertTrue(s.contains("CORE RULES"))
        assertTrue(s.contains("BEST AI QUESTION") || s.contains("COST QUESTION") || s.length > 25_000)
        assertFalse(LiveDiet.active)
        assertEquals("", LiveDiet.afterTool("phone_task", JSONObject().put("request", "YouTube खोलो")))
    }

    // ---- (क) YouTube खोलना और सर्च
    @Test fun youtubeOpenAndSearch() {
        val new = setup(true)
        val d = decls(new).getValue("phone_task")
        assertTrue(d.getString("description").contains("YouTube"))
        assertTrue(d.getJSONObject("parameters").getJSONObject("properties").has("request"))
        val a = JSONObject().put("request", "YouTube खोलो और पवन सिंह का गाना सर्च करो")
        val first = LiveDiet.afterTool("phone_task", a)
        assertTrue(first.contains("PHONE RULES")); assertTrue(first.contains("YOUTUBE"))
        assertEquals("", LiveDiet.afterTool("phone_task", a))   // उसी सत्र में दोबारा नहीं
        LiveDiet.newSession(true)
        assertTrue(LiveDiet.afterTool("phone_task", a).contains("YOUTUBE"))   // नया सत्र = फिर
    }

    // ---- (ख) कॉल करना
    @Test fun phoneCall() {
        val new = setup(true)
        assertTrue(sys(new).contains("phone_call"))
        val pc = decls(new).getValue("phone_call")
        assertTrue(pc.getString("description").contains("answer"))
        assertTrue(LiveDiet.afterTool("phone_task", JSONObject().put("request", "पापा को कॉल करो")).contains("CALL RULES"))
        assertTrue(LiveDiet.afterTool("phone_call", JSONObject().put("action", "answer")).contains("TOOL GUIDE (phone_call)"))
    }

    // ---- (ग) WhatsApp मैसेज
    @Test fun whatsappMessage() {
        val new = setup(true)
        val w = decls(new).getValue("whatsapp_task")
        val desc = w.getString("description")
        listOf("send_message", "send_voice_note", "send_file", "voice_call", "chat_mode_on", "delete_message", "post_status").forEach { assertTrue(it, desc.contains(it)) }
        val g = LiveDiet.afterTool("whatsapp_task", JSONObject().put("action", "send_message").put("contact", "राहुल").put("message", "kal milte hain"))
        assertTrue(g.contains("WHATSAPP")); assertTrue(g.contains("send_message ("))
        assertTrue(g.length < 2_500)
    }

    // ---- (घ) सामान्य बातचीत
    @Test fun normalChat() {
        val s = sys(setup(true))
        assertTrue(s.contains("CHAT = talk, no tools"))
        assertTrue(s.contains("HOW YOU TALK"))
        assertEquals("", LiveDiet.afterTool("current_time", JSONObject()).let { if (it.contains("TOOL GUIDE")) "" else it })
    }

    // ---- (ङ) "मैंने क्या बोला था"
    @Test fun whatDidISay() {
        val new = setup(true)
        val s = sys(new)
        assertTrue(s.contains("मैंने क्या बोला था"))
        val d = decls(new)
        assertTrue(d.containsKey("recall_conversation") || d.containsKey("search_history"))
        assertTrue(d.getValue("show_page").getString("description").contains("list=true"))
    }

    // ---- pure
    @Test fun guideTakesOnlyThatAction() {
        val full = mapOf("whatsapp_task" to "WhatsApp. action: read_chat (contact), send_message (contact + message; if he asked, send at once (no question)), mute (contact).")
        assertEquals("send_message (contact + message; if he asked, send at once (no question))", LiveDiet.guide("whatsapp_task", JSONObject().put("action", "send_message"), full))
        assertTrue(LiveDiet.cut("a".repeat(300), 110).length <= 110)
        assertEquals("", LiveDiet.guide("x", JSONObject(), emptyMap()))
    }

    @Test fun routerKeepsEveryAbility() {
        val d = JSONObject().put("name", "dk_agent").put("description", "old").put("parameters", JSONObject().put("properties", JSONObject()
            .put("tool", JSONObject().put("enum", JSONArray().put("story_task").put("camera")))))
        val r = LiveDiet.routerDesc(d)
        assertTrue(r.contains("- story_task")); assertTrue(r.contains("- camera"))
        assertTrue(LiveDiet.routerDesc(JSONObject().put("description", "x ${LiveToolSlim.SEARCH}")).contains(LiveToolSlim.SEARCH))
    }

    @Test fun backupOfOldPromptKept() {
        val dir = java.io.File("../docs/live-prompt-backup-2026-12-06").let { if (it.exists()) it else java.io.File("docs/live-prompt-backup-2026-12-06") }
        assertTrue(java.io.File(dir, "system_instruction.txt").readText().length > 25_000)
        assertTrue(java.io.File(dir, "tools.json").readText().contains("whatsapp_task"))
    }
}
