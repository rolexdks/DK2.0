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
