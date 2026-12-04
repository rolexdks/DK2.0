package com.dk.assistant

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * 4 दिसंबर 2026 (मालिक: "पहले लोकल, फिर API"): फ़ाइल खोजने का क्रम फ़ोन की copy में, बिना GitHub API.
 * आख़िरी test असली रिपो (इसी checkout) की फ़ाइलों पर चलता है - नाम बदल-बदलकर खोज + पहली लाइनें.
 */
class LocalFindTest {
    private val paths = listOf(
        "app/src/main/java/com/dk/assistant/MainActivity.kt",
        "app/src/main/java/com/dk/assistant/SettingsActivity.kt",
        "app/src/main/java/com/dk/assistant/Prefs.kt",
        "app/src/main/res/layout/activity_main.xml",
        "web/src/user-profile.tsx",
        "README.md",
    )
    private val content = mapOf(
        "app/src/main/java/com/dk/assistant/Prefs.kt" to "package x\nobject Prefs {\n  fun ghToken() = \"\"\n}\nclass TokenStore\n",
        "app/src/main/java/com/dk/assistant/MainActivity.kt" to "class MainActivity : AppCompatActivity()\n",
    )

    @Before fun reset() { CoderLive.clear() }

    @Test fun step1_exact() {
        val r = LocalFind.find("app/src/main/java/com/dk/assistant/Prefs.kt", paths)
        assertEquals(LocalFind.How.EXACT, r.best!!.how)
        assertEquals(LocalFind.How.EXACT, LocalFind.find("MainActivity.kt", paths).best!!.how)
        assertEquals(listOf(LocalFind.How.EXACT), r.tried)
    }

    @Test fun step2_ignoreCase() {
        val r = LocalFind.find("mainactivity.KT", paths)
        assertEquals("app/src/main/java/com/dk/assistant/MainActivity.kt", r.best!!.path)
        assertEquals(LocalFind.How.CASE, r.best!!.how)
    }

    @Test fun step3_separators() {
        for (q in listOf("Main_Activity.kt", "main-activity.kt", "main activity.kt", "settings_activity.kt")) {
            val r = LocalFind.find(q, paths)
            assertTrue(q, r.found)
            assertEquals(q, LocalFind.How.SEPARATOR, r.best!!.how)
        }
        assertEquals("web/src/user-profile.tsx", LocalFind.find("UserProfile.tsx", paths).best!!.path)
    }

    @Test fun step4_otherExtension() {
        val r = LocalFind.find("MainActivity.java", paths)
        assertEquals("app/src/main/java/com/dk/assistant/MainActivity.kt", r.best!!.path)
        assertEquals(LocalFind.How.EXTENSION, r.best!!.how)
        assertEquals(LocalFind.How.EXTENSION, LocalFind.find("user_profile.jsx", paths).best!!.how)
        assertEquals(LocalFind.How.EXTENSION, LocalFind.find("main_activity", paths).best!!.how)   // बिना एक्सटेंशन
    }

    @Test fun step5_fuzzy() {
        val r = LocalFind.find("Settings.kt", paths)
        assertEquals("app/src/main/java/com/dk/assistant/SettingsActivity.kt", r.best!!.path)
        assertEquals(LocalFind.How.FUZZY, r.best!!.how)
    }

    @Test fun step6_contentName() {
        val r = LocalFind.find("TokenStore.kt", paths, content = { content[it] })
        assertEquals("app/src/main/java/com/dk/assistant/Prefs.kt", r.best!!.path)
        assertEquals(LocalFind.How.CONTENT, r.best!!.how)
        assertEquals(LocalFind.How.values().toList(), r.tried)
    }

    @Test fun notFound_isNewFile_notError() {
        val r = LocalFind.find("ThemeSwitch.kt", paths, content = { content[it] })
        assertFalse(r.found)
        assertTrue(LocalFind.hint(r).contains("NEW file"))
        assertTrue(LocalFind.screen(r).startsWith("📄 फ़ाइल नहीं मिली, नई बनेगी"))
    }

    @Test fun screen_calmColorAndCounts() {
        CoderLive.begin()
        CoderLive.finding("app/x/ThemeSwitch.kt")
        assertEquals("🔍 फ़ाइल खोज रहा हूँ… ThemeSwitch.kt", CoderLive.view().current!!.title)
        CoderLive.file("app/x/ThemeSwitch.kt", CoderLive.HOW_NEW)
        val f = CoderLive.view().files.single()
        assertTrue(CoderLive.calm(f))
        assertEquals("📄 फ़ाइल नहीं मिली, नई बनेगी: ThemeSwitch.kt", CoderLive.label(f))
        // GET पर 404 = शांत "नहीं मिली", लाल "नहीं हुआ" नहीं
        val t = CoderLive.toolStart("getContent", "GET /repos/a/b/contents/x.kt")
        CoderLive.toolEnd(t, false, missing = true)
        val e = CoderLive.view().all.first { it.id == t }
        assertEquals(CoderLive.State.MISSING, e.state)
        assertTrue(CoderLive.calm(e))
        assertFalse(CoderLive.label(e).contains("नहीं हुआ"))
        assertTrue(CoderLive.label(e).contains("नई बनेगी"))
        // असली असफलता अब भी "नहीं हुआ"
        val t2 = CoderLive.toolStart("createPullRequest"); CoderLive.toolEnd(t2, false)
        val e2 = CoderLive.view().all.first { it.id == t2 }
        assertEquals(CoderLive.State.FAILED, e2.state); assertFalse(CoderLive.calm(e2)); assertTrue(CoderLive.label(e2).endsWith("नहीं हुआ"))
        // गिनती: API बनाम लोकल
        CoderLive.countApi(); CoderLive.countLocal(); CoderLive.countLocal()
        assertEquals(1, CoderLive.apiCount); assertEquals(2, CoderLive.localCount)
        CoderLive.end()
        assertTrue(CoderLive.view().all.last().title.startsWith("📊 इस काम में GitHub API कॉल: 1"))
        CoderLive.begin(); assertEquals(0, CoderLive.apiCount)   // नया काम = नई गिनती
    }

    @Test fun billing_deniedOnce_notAskedAgain() {
        val k = CodespaceMeter.tokenKey("ghp_abc")
        assertEquals(16, k.length); assertFalse(k.contains("abc"))
        assertTrue(CodespaceMeter.skipDenied(k, k))
        assertFalse(CodespaceMeter.skipDenied(k, CodespaceMeter.tokenKey("ghp_new")))   // नया token = एक बार फिर
        assertFalse(CodespaceMeter.skipDenied("", ""))
    }

    /** असली रिपो (यही checkout): git ls-files जैसी सूची फ़ाइल-सिस्टम से, फिर नाम बदल-बदलकर खोज - कोई नेटवर्क नहीं */
    @Test fun realRepo_findAndRead() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.firstOrNull { File(it, "settings.gradle.kts").isFile && File(it, "app").isDirectory }
        assumeTrue("repo root नहीं मिला", root != null)
        val skip = setOf(".git", "build", ".gradle", "node_modules")
        val all = root!!.walkTopDown().onEnter { it.name !in skip }.filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath }.toList()
        val want = "app/src/main/java/com/dk/assistant/CodingActivity.kt"
        assumeTrue(want in all)
        val report = StringBuilder("LOCAL FIND (repo files: ${all.size}, GitHub API calls: 0)\n")
        for ((q, how) in listOf(
            "CodingActivity.kt" to LocalFind.How.EXACT,
            "codingactivity.KT" to LocalFind.How.CASE,
            "Coding_Activity.kt" to LocalFind.How.SEPARATOR,
            "coding-activity.kt" to LocalFind.How.SEPARATOR,
            "CodingActivity.java" to LocalFind.How.EXTENSION,
        )) {
            val r = LocalFind.find(q, all, content = { File(root, it).takeIf { f -> f.length() < 1_000_000 }?.readText() })
            assertEquals(q, want, r.best?.path)
            assertEquals(q, how, r.best!!.how)
            report.append("  \"$q\" -> ${r.best!!.path} [${r.best!!.how.name}]\n")
        }
        val first = File(root, want).readLines().take(5)
        assertEquals("package com.dk.assistant", first.first())
        report.append("  first lines of $want:\n").append(first.joinToString("\n") { "    $it" })
        File(root, "app/build").mkdirs(); File(root, "app/build/local-find.txt").writeText(report.toString())
        println(report)
    }
}
