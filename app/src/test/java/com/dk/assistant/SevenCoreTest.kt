package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SevenCoreTest {
    private val src = "fun a() {\n    println(1)\n}\n\nfun b() {\n    println(1)\n}\n"

    // ---- मोड
    @Test fun mode_decisions() {
        assertEquals(Seven.Mode.NORMAL, Seven.decideMode(false, null, "", null, false).mode)
        assertEquals(Seven.Mode.NORMAL, Seven.decideMode(true, true, "", null, false).mode)          // रिपो नहीं चुना
        assertEquals(Seven.Mode.NORMAL, Seven.decideMode(true, true, "u/r", true, true).mode)       // खुद नॉर्मल चुना
        assertEquals(Seven.Mode.GITHUB, Seven.decideMode(true, true, "u/r", true, false).mode)
        val badTok = Seven.decideMode(true, false, "u/r", null, false)
        assertTrue(badTok.blocked); assertTrue(badTok.problem.contains("टोकन")); assertTrue(badTok.problem.contains("नॉर्मल मोड"))
        val noRepo = Seven.decideMode(true, true, "u/gone", false, false)
        assertTrue(noRepo.blocked); assertTrue(noRepo.problem.contains("not found"))
    }

    @Test fun kind() {
        assertEquals(Seven.Kind.BUG, Seven.kindOf("bug", "x"))
        assertEquals(Seven.Kind.QUESTION, Seven.kindOf("question", "x"))
        assertEquals(Seven.Kind.FEATURE, Seven.kindOf("feature", "डार्क मोड जोड़ो"))
        assertEquals(Seven.Kind.BUG, Seven.kindOf(null, "ऐप crash हो रहा है"))
        assertEquals(Seven.Kind.FEATURE, Seven.kindOf(null, "नया बटन जोड़ो"))
    }

    // ---- JSON / प्लान
    @Test fun json_andPlan() {
        assertEquals("bug", Seven.json("ठीक है ```json\n{\"kind\":\"bug\",\"x\":\"a } b\"}\n```")!!.optString("kind"))
        assertNull(Seven.json("कुछ नहीं"))
        assertEquals(listOf("a.kt", "b.kt"), Seven.planReads("""{"read":["a.kt","b.kt"]}"""))
        assertNull(Seven.planReads("""{"steps":[]}"""))
    }

    // ---- नॉर्मल मोड
    @Test fun filesFromMessage_names() {
        val msg = "यह मेरा कोड है, बग ढूँढो\nFile: app.js\n```js\nconst x = 1\n```\n```python main.py\nprint(1)\n```\n```css\nh1{}\n```"
        val f = Seven.filesFromMessage(msg)
        assertEquals(listOf("app.js", "main.py", "code1.css"), f.keys.toList())
        assertEquals("const x = 1", f["app.js"])
        assertTrue(Seven.filesFromMessage("सिर्फ़ बात").isEmpty())
    }

    @Test fun formatFiles_eachWithName() {
        val t = Seven.formatFiles(linkedMapOf("index.html" to "<h1>x</h1>", "old.js" to null))
        assertTrue(t.contains("📄 index.html\n```html\n<h1>x</h1>\n```"))
        assertTrue(t.contains("🗑 old.js"))
    }

    // ---- syntax
    @Test fun syntax_languages() {
        assertNull(Syntax.check("a.kt", "val s = \"a{\" + '}'\nfun x() { }"))
        assertNotNull(Syntax.check("a.kt", "fun x() {"))
        assertNull(Syntax.check("a.js", "const t = `a ${'$'}{b} }`; function f() { return '{' }"))
        assertNotNull(Syntax.check("a.js", "function f() { return [1, 2 }"))
        assertNull(Syntax.check("a.py", "# comment (\nd = {'a': [1, 2]}\ns = '''\n(\n'''"))
        assertNotNull(Syntax.check("a.json", "{\"a\": }"))
        assertNotNull(Syntax.check("a.xml", "<a><b></a>"))
        assertNull(Syntax.check("a.html", "<div>"))                     // HTML ढीला - नहीं रोकते
        assertNotNull(Syntax.check("a.kt", "fun x() {}\n<<<FIND"))
    }

    @Test fun report_format() {
        val r = Seven.report("बटन जोड़ो", Seven.Mode.GITHUB, listOf("A.kt" to "बटन जोड़ा"),
            listOf(Seven.Bug("crash", "A.kt:3", "null", "check जोड़ा")), true, "", "https://pr/1", "backup/dk-1")
        listOf("काम क्या था", "क्या हुआ", "A.kt — बटन जोड़ा", "बग / एरर", "जड़ कहाँ थी: A.kt:3", "कैसे ठीक किया", "टेस्ट का नतीजा: ✅ पास",
            "क्या मैं PR को merge कर दूँ?").forEach { assertTrue(it, r.contains(it)) }
        val n = Seven.report("x", Seven.Mode.NORMAL, emptyList(), emptyList(), false, "e", "", "")
        assertFalse(n.contains("merge")); assertTrue(n.contains("❌ फ़ेल"))
    }

    @Test fun everyAgentHasOwnShortPrompt() {
        // 21 दिसंबर 2026: पुराने 7-एजेंट (प्लानर/कोडर/रिव्यूअर/डिबगर/परफॉरमेंस/डिप्लॉय) के prompts हटे - वे नाम अब आम नियम पाते हैं
        val live = listOf(Seven.Agent.MANAGER, Seven.Agent.TESTER, Seven.Agent.GIT, Seven.Agent.PROMPT, Seven.Agent.QA, Seven.Agent.EXPLAINER)
        assertEquals(live.size, live.map { Seven.Prompts.of(it) }.distinct().size)
        live.forEach { assertTrue(it.name, Seven.Prompts.of(it).contains("ONLY job")) }
        listOf(Seven.Agent.PLANNER, Seven.Agent.CODER, Seven.Agent.REVIEWER, Seven.Agent.DEBUGGER).forEach {
            assertEquals(it.name, Seven.Prompts.RULES, Seven.Prompts.of(it))
        }
    }

    @Test fun dispatchableWorkflow_onlyPrCheckThatCanRunByHand() {
        val check = "on:\n  pull_request:\n  workflow_dispatch:\njobs: {}"
        val build = "on:\n  push:\n    branches: [main]\n  workflow_dispatch:\n"
        val prOnly = "on:\n  pull_request:\n# workflow_dispatch:\n"
        assertEquals("check.yml", Seven.dispatchable(listOf("build.yml" to build, "check.yml" to check)))
        assertNull(Seven.dispatchable(listOf("build.yml" to build, "pr.yml" to prOnly)))
    }

    @Test fun report_neverDoneBeforeCheckPasses_alwaysPrAndCheck() {
        val fail = Seven.report("x", Seven.Mode.GITHUB, emptyList(), emptyList(), false, "e: X.kt:3", "", "b", Seven.CheckState.FAIL, "https://ci/9")
        assertFalse(fail.contains("✅ काम पूरा हुआ"))
        assertTrue(fail.contains("PR: अभी नहीं बना")); assertTrue(fail.contains("चेक की हालत: ❌ फ़ेल — https://ci/9"))
        val running = Seven.report("x", Seven.Mode.GITHUB, emptyList(), emptyList(), null, "", "https://pr/1", "b", Seven.CheckState.RUNNING)
        assertFalse(running.contains("✅ काम पूरा हुआ")); assertTrue(running.contains("⏳")); assertFalse(running.contains("merge कर दूँ"))
        val noPr = Seven.report("x", Seven.Mode.GITHUB, emptyList(), emptyList(), true, "", "", "b", Seven.CheckState.PASS)
        assertFalse(noPr.contains("✅ काम पूरा हुआ"))
        val ok = Seven.report("x", Seven.Mode.GITHUB, emptyList(), emptyList(), true, "", "https://pr/1", "b", Seven.CheckState.PASS, "https://ci/1")
        assertTrue(ok.contains("✅ काम पूरा हुआ")); assertTrue(ok.contains("PR: https://pr/1")); assertTrue(ok.contains("चेक की हालत: ✅ पास — https://ci/1"))
    }
}
