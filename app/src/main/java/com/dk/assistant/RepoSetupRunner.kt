package com.dk.assistant

import android.content.Context
import org.json.JSONObject

/** ऐप वाला हिस्सा: assets से साँचे, GitHub पर branch + commit + PR. एक रिपो पर एक ही बार (याद फ़ोन में) */
object RepoSetupRunner {
    private fun prefs(c: Context) = c.getSharedPreferences("dk_repo_setup", Context.MODE_PRIVATE)

    private fun asset(c: Context, name: String): String? = try { c.assets.open(name).bufferedReader().use { it.readText() } } catch (e: Exception) { Quiet.note(e); null }

    /** CI नहीं मिला: एक बार अपने-आप सेटअप PR (पहले से बना = सिर्फ़ याद दिलाओ) */
    fun offer(c: Context, gh: GitHub, repo: String, onStep: (String) -> Unit) {
        val old = prefs(c).getString(repo, null)
        if (old != null) { onStep("🧰 DK सेटअप PR पहले से है: $old — merge करें तो अगली बार असली build/test चलेगा"); return }
        onStep(open(c, gh, repo))
    }

    /** @return user के लिए एक लाइन (PR link या साफ़ वजह) */
    fun open(c: Context, gh: GitHub, repo: String): String {
        var br = ""
        return try {
            val base = gh.defaultBranch(repo)
            val paths = gh.tree(repo, base).map { it.path }
            val kind = ProjectKind.detect(paths)
            val public = !JSONObject(gh.call("GET", "/repos/$repo")).optBoolean("private", true)
            val files = RepoSetup.files(kind, paths.toSet(), public) { asset(c, it) }
            if (files.isEmpty()) return "🧰 $repo में DK सेटअप पहले से है (devcontainer + check workflow) — कुछ नहीं जोड़ा"
            br = RepoSetup.branch()
            gh.createBranch(repo, br, base)
            gh.commit(repo, br, files, "DK सेटअप: Codespace runner + DK check workflow + Dependabot" + if (RepoSetup.CODEQL in files) " + CodeQL" else "")
            val pr = gh.createPull(repo, br, base, "DK सेटअप: असली build/test (${kind.hi})", RepoSetup.prBody(kind, files.keys))
            prefs(c).edit().putString(repo, pr.url).apply()
            "🧰 DK सेटअप PR बनाया (${kind.hi}, ${files.size} फ़ाइलें): ${pr.url} — आप merge करें तो हर काम में असली build/test चलेगा"
        } catch (e: GitHub.Err) {
            if (br.isNotBlank()) try { gh.deleteBranch(repo, br) } catch (x: Exception) { Quiet.note(x) }
            "🧰 DK सेटअप PR नहीं बना: " + RepoSetup.advice(e.code, e.message.orEmpty())
        } catch (e: Exception) {
            Quiet.note(e)
            "🧰 DK सेटअप PR नहीं बना: ${e.message?.take(120) ?: e.javaClass.simpleName}"
        }
    }
}

/** 2 दिसंबर 2026: "नया रिपो X बनाओ" - रिपो + ढाँचा + DK सेटअप + (वेबसाइट) Pages, सब code से ([NewProject]) */
object NewProjectRunner {
    private fun asset(c: Context, name: String): String? = try { c.assets.open(name).bufferedReader().use { it.readText() } } catch (e: Exception) { Quiet.note(e); null }

    /** IO thread पर. @return user के लिए संदेश */
    fun create(c: Context, gh: GitHub, ask: NewProject.Ask): String = try {
        val login = gh.me()
        val name = NewProject.safeName(ask.name)
        if (gh.repoExists("$login/$name")) "📦 $login/$name पहले से है — कोई दूसरा नाम बताइए, या ऊपर \"रिपो\" से इसे चुनकर काम बताइए"
        else {
            val repo = gh.createRepoAs(name, "DK कोडिंग एजेंट से बना (${ask.kind.hi})", private = !ask.public).ifBlank { "$login/$name" }
            val base = gh.defaultBranch(repo)
            val start = NewProject.scaffold(ask)
            val setup = RepoSetup.files(ask.kind, start.keys + "README.md", ask.public) { asset(c, it) }
            var note = ""
            try { gh.commit(repo, base, start + setup, "DK: नया प्रोजेक्ट ${ask.kind.hi} — शुरुआती ढाँचा + DK सेटअप") }
            catch (e: GitHub.Err) {
                // workflow फ़ाइल की इजाज़त नहीं = बाकी ढाँचा फिर भी (CI बाद में \"रिपो सेटअप करो\" से)
                gh.commit(repo, base, start + setup.filterKeys { !it.startsWith(".github/workflows/") }, "DK: नया प्रोजेक्ट ${ask.kind.hi} — शुरुआती ढाँचा")
                note = "\n⚠ CI workflow नहीं जुड़ा: " + RepoSetup.advice(e.code, e.message.orEmpty()) + " — फिर \"रिपो सेटअप करो\" कहें"
            }
            val site = if (ask.kind == ProjectKind.Kind.WEB) try { gh.enablePages(repo, base) } catch (e: Exception) { Quiet.note(e); "" } else ""
            Prefs.edit(c) { putString("gh_repo", repo); putString("gh_branch", "") }
            "📦 नया रिपो बना: https://github.com/$repo (${if (ask.public) "public" else "private"}, ${ask.kind.hi})\n" +
                "• ढाँचा: " + start.keys.joinToString() + "\n• DK सेटअप: " + setup.keys.joinToString().ifBlank { "—" } +
                (if (ask.kind == ProjectKind.Kind.WEB) "\n• वेबसाइट: " + site.ifBlank { "https://${login.lowercase()}.github.io/$name/" } + " (GitHub Pages, 1-2 मिनट में चालू)" else "") +
                "\n• यही रिपो अब चुना गया है — अब बताइए इसमें क्या बनाना है (हर बदलाव PR से)" + note
        }
    } catch (e: GitHub.Err) {
        "📦 नया रिपो नहीं बना: " + if (e.code == 403 || e.code == 404) "token में Administration: Read and write (नया रिपो बनाने की इजाज़त) दें" else RepoSetup.advice(e.code, e.message.orEmpty())
    } catch (e: Exception) {
        Quiet.note(e); "📦 नया रिपो नहीं बना: ${e.message?.take(120) ?: e.javaClass.simpleName}"
    }
}
