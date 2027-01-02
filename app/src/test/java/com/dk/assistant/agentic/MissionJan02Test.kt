package com.dk.assistant.agentic

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 2 जनवरी 2027 (मालिक, वीडियो): एक बार में जुड़े हुए कई कदम - WhatsApp से logo, Lovable पर Google से लॉगिन, वेबसाइट, publish,
 * link client को WhatsApp पर - बारी-बारी, हर कदम दो बार जाँच, आख़िर में रिपोर्ट. आवाज़ / चैट दोनों.
 */
class MissionJan02Test {
    private fun src(p: String) = listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map(::File).first { it.exists() }.readText()

    private val video = "Lovable pe Google se sign in karo, client Vaibhav Adarsh ki website banao, unke WhatsApp me last 2 photos me logo hai, " +
        "use download karke use karo, website publish karo aur link unko WhatsApp pe bhej do"

    // ---------------- कब मिशन

    @Test fun videoCommandIsMission() {
        assertTrue(Mission.detect(video))
        assertTrue(Mission.detect("व्हाट्सऐप से राहुल की भेजी आखिरी फ़ोटो डाउनलोड करो, फिर उसे इंस्टाग्राम पर पोस्ट कर दो"))
        assertTrue(Mission.detect("एक कैफ़े की वेबसाइट बनाओ, उसकी HTML फ़ाइल सेव करो, फिर GitHub पर पुश करके Vercel पर डिप्लॉय कर दो"))
        assertTrue(Mission.detect("website bana ke netlify pe upload karo aur link mujhe whatsapp pe bhej do"))
    }

    @Test fun independentTasksStayOldQueue() {
        // आपस में न जुड़े काम = पुरानी कतार (वैसी ही)
        assertFalse(Mission.detect("सुबह 6 बजे का अलार्म लगाओ, राहुल को व्हाट्सऐप पर हाय भेजो और यूट्यूब पर गाना चलाओ"))
        // एक ही ऐप का सिलसिला = पुराना एक-एजेंट रास्ता ([WorkFlow.oneFlow])
        assertFalse(Mission.detect("ब्लिंकिट ओपन करो उसमें डाइट कोक सर्च करके कार्ट में ऐड कर दो"))
        // अकेली वेबसाइट = DK Forge (पहले जैसा)
        assertFalse(Mission.detect("एक कैफ़े की वेबसाइट बनाओ"))
        assertFalse(Mission.detect("youtube kholo"))
    }

    // ---------------- योजना

    @Test fun parsesAiPlan() {
        val js = """```json
            {"title":"Client website","steps":[
             {"n":1,"chip":"Logo","goal":"WhatsApp में Vaibhav Adarsh की चैट की आख़िरी 2 फ़ोटो डाउनलोड करो","check":"फ़ोटो सेव हुई","kind":"screen"},
             {"n":2,"chip":"Lovable","goal":"Chrome में lovable.dev खोलो, Google से sign in करो, step 1 वाले logo से वेबसाइट बनाओ","check":"preview दिखे"},
             {"n":3,"chip":"Publish","goal":"Lovable में Publish दबाओ और link कॉपी करो","check":"lovable.app link दिखे"},
             {"n":4,"chip":"Link","goal":"step 3 का link WhatsApp पर Vaibhav Adarsh को भेजो","check":"मैसेज भेजा गया"}]}
            ```"""
        val p = Mission.parsePlan(js)
        assertNotNull(p)
        assertEquals(4, p!!.size)
        assertEquals("Lovable", p[1].chip)
        assertEquals(Mission.Kind.SCREEN, p[0].kind)
        assertNull(Mission.parsePlan("नहीं पता"))
        assertNull(Mission.parsePlan("""{"steps":[{"goal":"एक ही कदम"}]}"""))
    }

    @Test fun localPlanKeepsOrder() {
        val p = Mission.localPlan("व्हाट्सऐप से आखिरी फ़ोटो डाउनलोड करो, फिर उसे इंस्टाग्राम पर पोस्ट कर दो")
        assertEquals(2, p.size)
        assertTrue(p[0].goal.contains("डाउनलोड"))
        assertTrue(p[1].goal.contains("इंस्टाग्राम"))
        val f = Mission.localPlan("एक कैफ़े की वेबसाइट बनाओ, फिर उसे GitHub पर पुश करो")
        assertEquals(Mission.Kind.FORGE, f[0].kind)
        assertEquals(Mission.Kind.SCREEN, f[1].kind)
    }

    @Test fun builderNamedIsNotForge() {
        assertFalse(Mission.forgeStep("Lovable पर client की वेबसाइट बनाओ"))
        assertTrue(Mission.forgeStep("तुम खुद एक कैफ़े की वेबसाइट बनाओ"))
        // DK का अपना Forge Lovable / Vercel वाली बात नहीं पकड़ता (पहले Lovable की जगह Forge खुल जाता था)
        assertNull(com.dk.assistant.forge.ForgeIntent.extract("Lovable pe client ki website banao"))
        assertNotNull(com.dk.assistant.forge.ForgeIntent.extract("ek cafe ki website banao"))
    }

    // ---------------- सामान (link / फ़ाइल)

    @Test fun carriesLinkAndFile() {
        val c = Mission.Carry()
        val s = Mission.Step(3, "Publish", "publish")
        Mission.absorb(c, s, "साइट publish हो गई: vaibhav-adarsh-showcase.lovable.app", "Published! Visit vaibhav-adarsh-showcase.lovable.app Copy link")
        assertTrue(c.links.contains("https://vaibhav-adarsh-showcase.lovable.app"))
        Mission.absorb(c, Mission.Step(1, "Logo", "logo"), "logo सेव: Download/DK/logo.png", "")
        assertTrue(c.files.contains("Download/DK/logo.png"))
        val note = Mission.stepNote(video, listOf(Mission.Step(1, "Logo", "a"), Mission.Step(2, "Link", "step 1 का link भेजो")), 1, c, 1, "")
        assertTrue(note.contains("https://vaibhav-adarsh-showcase.lovable.app"))
        assertTrue(note.contains("DO ONLY STEP 2"))
        assertTrue(note.contains("ANY normal task"))
    }

    // ---------------- दो बार जाँच

    @Test fun twoChecks() {
        val ok = Mission.Check(Mission.Verdict.OK, "भेजा गया")
        val un = Mission.Check(Mission.Verdict.UNKNOWN)
        val no = Mission.Check(Mission.Verdict.FAIL, "login पेज पर ही")
        assertEquals(Mission.Verdict.OK, Mission.merge(ok, un, false).verdict)
        assertEquals(Mission.Verdict.FAIL, Mission.merge(ok, no, true).verdict)
        assertEquals(Mission.Verdict.UNKNOWN, Mission.merge(un, un, true).verdict)
        assertTrue(Mission.passed(Mission.merge(un, un, true), true))
        assertFalse(Mission.passed(Mission.merge(un, un, false), false))
        assertEquals(Mission.Verdict.OK, Mission.parseVerdict("""{"verdict":"ok","proof":"x"}""").verdict)
        assertEquals(Mission.Verdict.UNKNOWN, Mission.parseVerdict(null).verdict)
    }

    // ---------------- चलाने वाला (नकली फ़ोन)

    @Test fun runnerCarriesRetriesAndReports() = runBlocking {
        val notes = ArrayList<String>()
        var tries2 = 0
        val r = MissionRun(
            ai = { sys, _ -> if (sys == Mission.VERIFY_SYSTEM) """{"verdict":"unknown"}""" else null },
            runStep = { s, n ->
                notes += n
                when (s.n) {
                    1 -> true to "publish हो गया: abc.lovable.app"
                    else -> { tries2++; (tries2 >= 2) to "भेज दिया" }
                }
            },
            forge = { _, _ -> false to "" },
            screen = { "com.whatsapp" to "chat" },
            gapMs = 0
        )
        val steps = listOf(Mission.Step(1, "Publish", "publish करो"), Mission.Step(2, "Link", "step 1 का link WhatsApp पर भेजो"))
        val out = r.run(video, steps)
        assertEquals(2, out.results.size)
        assertTrue(out.results.all { it.ok })
        assertEquals(2, out.results[1].tries)
        // दूसरे कदम को पहले कदम का link मिला
        assertTrue(notes.last().contains("https://abc.lovable.app"))
        assertTrue(notes.last().contains("ATTEMPT 2"))
        val rep = Mission.report("विवेक", out.results, 2, out.carry)
        assertTrue(rep.startsWith("✅ काम पूरा हुआ"))
        assertTrue(rep.contains("क्या किया"))
        assertTrue(rep.contains("https://abc.lovable.app"))
    }

    @Test fun runnerStopsWhenNextNeedsFailedStep() = runBlocking {
        var ran2 = false
        val r = MissionRun(
            ai = { _, _ -> """{"verdict":"fail","proof":"login पेज पर ही"}""" },
            runStep = { s, _ -> if (s.n == 2) ran2 = true; false to "नहीं हुआ" },
            forge = { _, _ -> false to "" },
            screen = { "x" to "y" },
            gapMs = 0
        )
        val out = r.run("x", listOf(Mission.Step(1, "Lovable", "publish"), Mission.Step(2, "Link", "step 1 का link भेजो")))
        assertEquals(1, out.results.size)
        assertEquals(Mission.MAX_TRIES, out.results[0].tries)
        assertFalse(ran2)
        assertTrue(Mission.report("", out.results, 2, out.carry).contains("बाक़ी 1 कदम"))
    }

    @Test fun chipsLikeVideo() {
        val steps = listOf(Mission.Step(1, "Logo", "a"), Mission.Step(2, "Lovable", "b"), Mission.Step(3, "Link", "c"))
        val c = Mission.chips(steps, listOf(Mission.Result(steps[0], true)), 1)
        assertEquals("✅ Logo → ⏳ Lovable → ▫️ Link", c)
    }

    // ---------------- तार जुड़े (चैट + DK लाइव)

    @Test fun wiredInChatAndLive() {
        val ar = src("AgentRunner.kt")
        assertTrue(ar.contains("if (runMission(goal, note)) return"))
        assertTrue(ar.indexOf("if (runMission(goal, note)) return") < ar.indexOf("if (runWebAgent(goal, note)) return"))
        // पैसे / OTP की रोक हर कदम पर वैसी ही (कदम आम execute() से चलते हैं)
        assertTrue(ar.contains("execute(s.goal, note)"))
        val lq = src("GeminiLiveQueue.kt")
        assertTrue(lq.indexOf("Mission.detect(src)") in 1 until lq.indexOf("WorkFlow.oneFlow(src)"))
        assertTrue(src("GeminiLiveMission.kt").contains("liveSteps(job)"))
    }
}
