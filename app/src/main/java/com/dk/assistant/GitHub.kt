package com.dk.assistant

import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * GitHub connector (REST API + aapka Personal Access Token).
 * Padhna, file likhna/badalna/mitana aur ek hi commit me push (Git Data API).
 * Token: github.com -> Settings -> Developer settings -> Fine-grained token -> Contents: Read and write,
 * Pull requests: Read and write (सुरक्षित PR मोड), Actions: Read (build/tests देखना), Issues: Read and write (issue पढ़कर ठीक करना).
 */
class GitHub(private val token: String) {
    class Err(val code: Int, msg: String) : java.io.IOException(msg)
    data class Repo(val fullName: String, val branch: String, val private: Boolean)
    data class Entry(val path: String, val size: Int)

    private val api = "https://api.github.com"
    private val JSON = "application/json".toMediaType()

    private fun req(path: String) = Request.Builder().url(if (path.startsWith("http")) path else api + path)
        .header("Authorization", "Bearer $token")
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", "DK-Assistant")

    /** आखिरी जवाब का X-OAuth-Scopes (सिर्फ़ classic token भेजता है; fine-grained = null) */
    @Volatile private var lastScopes: String? = null

    /**
     * हर GitHub API कॉल: अस्थायी गलती (नेटवर्क, 5xx, secondary rate limit) पर अपने-आप 2 बार और (कुल [Retry.ATTEMPTS]),
     * तब भी fail हो तभी गलती आगे (user को रिपोर्ट). 4xx (token/इजाज़त/नहीं मिला) पर दोबारा कोशिश नहीं.
     */
    private fun run(b: Request.Builder): String {
        // 2 दिसंबर 2026 (मालिक: लाइव दृश्य "GitHub… listWorkflowRuns"): कोडिंग का काम चल रहा हो तभी (बाकी ऐप पर कोई असर नहीं)
        if (!CoderLive.active || quiet.get() == true) return runRetry(b)
        val rq = b.build()
        val id = CoderLive.toolStart(GhName.of(rq.method, rq.url.encodedPath), rq.method + " " + rq.url.encodedPath)
        var ok = false; var missing = false
        // 4 दिसंबर 2026: GET पर 404 = चीज़ मौजूद नहीं (जैसे नई फ़ाइल) - असफलता नहीं, स्क्रीन पर शांत रंग
        try { return runRetry(b).also { ok = true } } catch (e: Err) { missing = e.code == 404 && rq.method == "GET"; throw e }
        finally { CoderLive.toolEnd(id, ok, missing) }
    }

    private fun runRetry(b: Request.Builder): String {
        var attempt = 1
        while (true) {
            try { return runOnce(b) } catch (e: Err) {
                if (attempt >= Retry.ATTEMPTS || !Retry.isTransient(e.code, e.message.orEmpty())) throw e
                DKLog.d("GitHub ${e.code}: ${e.message?.take(80)} - अपने-आप दोबारा (${attempt + 1}/${Retry.ATTEMPTS})")
            } catch (e: java.io.IOException) {
                if (attempt >= Retry.ATTEMPTS || !Retry.isNetwork(e)) throw e
                DKLog.d("GitHub नेटवर्क (${e.javaClass.simpleName}) - अपने-आप दोबारा (${attempt + 1}/${Retry.ATTEMPTS})")
            }
            Thread.sleep(Retry.backoffMs(attempt))
            attempt++
        }
    }

    private fun runOnce(b: Request.Builder): String = http.also { CoderLive.countApi() }.newCall(b.build()).execute().use { r ->
        val s = r.body?.string() ?: ""
        lastScopes = r.header("X-OAuth-Scopes")
        if (!r.isSuccessful) {
            val m = try { JSONObject(s).optString("message") } catch (_: Exception) { s.take(160) }
            throw Err(r.code, when (r.code) {
                401 -> "GitHub token गलत है या expire हो गया"
                403 -> if (m.contains("secondary rate limit", true)) "GitHub secondary rate limit ($m)"
                    else if (m.contains("rate limit", true)) "GitHub की limit खत्म, थोड़ी देर बाद"
                    else permissionAdvice(403, r.header("X-Accepted-GitHub-Permissions"), lastScopes, m, "")
                404 -> "नहीं मिला (repo/file/branch का नाम देखें, या token को इस repo की इजाज़त दें)"
                409 -> "Repo खाली है या टकराव ($m)"
                422 -> "GitHub ने मना किया: $m"
                else -> "GitHub ${r.code}: $m"
            })
        }
        s
    }

    private fun get(path: String) = run(req(path).get())
    private fun post(path: String, body: JSONObject) = run(req(path).post(body.toString().toRequestBody(JSON)))
    private fun patch(path: String, body: JSONObject) = run(req(path).patch(body.toString().toRequestBody(JSON)))

    private fun enc(p: String) = p.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    /** Token kiska hai (login naam) */
    fun me(): String = JSONObject(get("/user")).optString("login")

    // ---------------------------------------------------------------- नवंबर 2026: Website Forge -> GitHub Pages (सिर्फ़ मालिक के कहने पर)
    /** repo है? (404 = नहीं) */
    fun repoExists(repo: String): Boolean = try { get("/repos/$repo"); true } catch (e: Err) { if (e.code == 404) false else throw e }

    /** नया public repo (README के साथ, ताकि branch हो) - Pages free में public repo पर ही */
    fun createRepo(name: String, description: String): String =
        JSONObject(post("/user/repos", JSONObject().put("name", name).put("description", description).put("private", false).put("auto_init", true)))
            .optString("full_name")

    /** 2 दिसंबर 2026: नया रिपो - private/public चुनकर (README के साथ). [createRepo] (वेबसाइट Forge) वैसा ही रहा */
    fun createRepoAs(name: String, description: String, private: Boolean): String =
        JSONObject(post("/user/repos", JSONObject().put("name", name).put("description", description).put("private", private).put("auto_init", true)))
            .optString("full_name")

    /** 2 दिसंबर 2026: खुला Issue जिसके विवरण में यह निशान हो (DK की काम-सूची). null = नहीं मिला. PR नहीं गिने */
    fun issueFind(repo: String, marker: String): Pair<Int, String>? {
        val a = JSONArray(get("/repos/$repo/issues?state=open&per_page=50"))
        return (0 until a.length()).map { a.getJSONObject(it) }
            .firstOrNull { !it.has("pull_request") && it.optString("body").contains(marker) }
            ?.let { it.optInt("number") to it.optString("body") }
    }

    /**
     * 21 दिसंबर 2026 (मालिक: "GitHub पर issue है, एजेंट ठीक नहीं कर पाता"): जड़ - एजेंट issue पढ़ ही नहीं सकता था (सिर्फ़ नंबर).
     * Issue #number का पूरा हिसाब (शीर्षक, हालत, labels, विवरण, आख़िरी टिप्पणियाँ) एजेंट के पढ़ने लायक. null = नहीं मिला / यह PR है.
     */
    fun issueText(repo: String, number: Int): String? {
        val o = try { JSONObject(get("/repos/$repo/issues/$number")) } catch (e: Err) { if (e.code == 404 || e.code == 410) return null else throw e }
        if (o.has("pull_request")) return null
        val labels = o.optJSONArray("labels")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } } }.orEmpty()
        val comments = if (o.optInt("comments") <= 0) emptyList() else try {
            val a = JSONArray(get("/repos/$repo/issues/$number/comments?per_page=30"))
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { (it.optJSONObject("user")?.optString("login").orEmpty()) to it.optString("body") }
        } catch (e: Err) { if (e.code == 404) emptyList() else throw e }
        return IssueRef.block(number, o.optString("title"), o.optString("state"), labels, o.optString("body"), comments)
    }

    /** Issue पर टिप्पणी (जैसे "PR #N में ठीक किया") */
    fun issueComment(repo: String, number: Int, body: String) { post("/repos/$repo/issues/$number/comments", JSONObject().put("body", body)) }

    /** नया Issue. @return number to html_url */
    fun issueCreate(repo: String, title: String, body: String): Pair<Int, String> =
        JSONObject(post("/repos/$repo/issues", JSONObject().put("title", title).put("body", body))).let { it.optInt("number") to it.optString("html_url") }

    /** Issue का विवरण बदलो; close = सब काम पूरे */
    fun issueEdit(repo: String, number: Int, body: String, close: Boolean): String =
        JSONObject(patch("/repos/$repo/issues/$number", JSONObject().put("body", body).put("state", if (close) "closed" else "open"))).optString("html_url")

    /** 2 दिसंबर 2026: इस commit के fail हुए checks की annotations (फ़ाइल:लाइन) - [CheckNotes] */
    fun annotations(repo: String, sha: String): List<String> {
        val runs = JSONObject(get("/repos/$repo/commits/$sha/check-runs?per_page=50")).optJSONArray("check_runs") ?: return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until runs.length()) {
            val r = runs.optJSONObject(i) ?: continue
            if (r.optString("conclusion") !in setOf("failure", "timed_out", "action_required")) continue
            if ((r.optJSONObject("output")?.optInt("annotations_count", 0) ?: 0) == 0) continue
            out.addAll(CheckNotes.format(JSONArray(get("/repos/$repo/check-runs/${r.optLong("id")}/annotations?per_page=50"))))
            if (out.size >= CheckNotes.MAX) break
        }
        return out
    }

    /** Pages चालू (पहले से चालू = ठीक). return = साइट का पता */
    fun enablePages(repo: String, branch: String): String {
        try { post("/repos/$repo/pages", JSONObject().put("source", JSONObject().put("branch", branch).put("path", "/"))) }
        catch (e: Err) { if (e.code != 409 && e.code != 422) throw e }
        return try { JSONObject(get("/repos/$repo/pages")).optString("html_url") } catch (_: Exception) { "" }
    }

    /** Aapke repos (naye pehle) */
    fun repos(): List<Repo> {
        val a = JSONArray(get("/user/repos?per_page=100&sort=updated&affiliation=owner,collaborator"))
        return (0 until a.length()).map { a.getJSONObject(it) }
            .map { Repo(it.optString("full_name"), it.optString("default_branch", "main"), it.optBoolean("private")) }
    }

    fun defaultBranch(repo: String): String = JSONObject(get("/repos/$repo")).optString("default_branch", "main")

    // ---------------------------------------------------------------- 7-एजेंट सिस्टम: रिपो/branch चुनना, draft PR
    /** token से खुलने वाले सारे रिपो (अपने + साथी + organization), नए पहले. maxPages × 100 तक */
    fun reposAll(maxPages: Int = 10): List<Repo> {
        val out = mutableListOf<Repo>()
        for (page in 1..maxPages) {
            val a = JSONArray(get("/user/repos?per_page=100&page=$page&sort=updated&affiliation=owner,collaborator,organization_member"))
            (0 until a.length()).map { a.getJSONObject(it) }
                .forEach { out.add(Repo(it.optString("full_name"), it.optString("default_branch", "main"), it.optBoolean("private"))) }
            if (a.length() < 100) break
        }
        return out.distinctBy { it.fullName }
    }

    /** रिपो की branches (default पहले) */
    fun branches(repo: String, maxPages: Int = 5): List<String> {
        val out = mutableListOf<String>()
        for (page in 1..maxPages) {
            val a = JSONArray(get("/repos/$repo/branches?per_page=100&page=$page"))
            (0 until a.length()).forEach { out.add(a.getJSONObject(it).optString("name")) }
            if (a.length() < 100) break
        }
        return out.filter { it.isNotBlank() }
    }

    /** Draft PR: टेस्ट चलाने के लिए (GitHub Actions pull_request पर चलते हैं); पास होने पर ही review के लिए तैयार */
    fun createDraftPull(repo: String, head: String, base: String, title: String, body: String): Pull = try {
        pull(JSONObject(post("/repos/$repo/pulls", JSONObject().put("title", title.take(120)).put("head", head)
            .put("base", base).put("body", body).put("maintainer_can_modify", true).put("draft", true))))
    } catch (e: Err) {
        if (e.code == 422 && e.message.orEmpty().contains("already exists", true)) openPullFor(repo, head) ?: throw e
        // कुछ रिपो/plan में draft नहीं चलता -> साधारण PR (merge फिर भी सिर्फ़ मंज़ूरी से)
        else if (e.code == 422 && e.message.orEmpty().contains("draft", true)) createPull(repo, head, base, title, body) else throw e
    }

    /** PR draft है? */
    fun isDraft(repo: String, number: Int): Boolean = JSONObject(get("/repos/$repo/pulls/$number")).optBoolean("draft", false)

    /** Draft PR → "Ready for review" (REST में नहीं, GraphQL से) */
    fun markReady(repo: String, number: Int) {
        val node = JSONObject(get("/repos/$repo/pulls/$number")).optString("node_id")
        if (node.isBlank()) throw Err(404, "PR का node id नहीं मिला")
        val q = "mutation(${'$'}id:ID!){markPullRequestReadyForReview(input:{pullRequestId:${'$'}id}){pullRequest{isDraft}}}"
        val r = JSONObject(post("/graphql", JSONObject().put("query", q).put("variables", JSONObject().put("id", node))))
        r.optJSONArray("errors")?.takeIf { it.length() > 0 }?.let { throw Err(422, it.getJSONObject(0).optString("message")) }
    }

    /** Repo ki saari files (sirf files, folder nahi) */
    fun tree(repo: String, branch: String): List<Entry> = treeFull(repo, branch).first

    /**
     * 6 दिसंबर 2026 (मालिक: "हर फ़ाइल के लिए getContent अलग-अलग, 20-30 बार 'नई बनेगी'"): पूरे रिपो की फ़ाइल-सूची
     * एक ही कॉल में (Git Trees API, recursive=1). second = GitHub ने सूची काटी (बहुत बड़ा रिपो) - तब इस पर पक्का भरोसा नहीं.
     */
    /**
     * 6 दिसंबर 2026: वही एक कॉल (git/trees/{branch}?recursive=1) - फ़ाइल -> sha. नई/पुरानी फ़ाइल और पुरानी का sha
     * इसी से (हर फ़ाइल का getContent नहीं). second = सूची कटी (बहुत बड़ा रिपो).
     */
    fun treeShas(repo: String, branch: String): Pair<Map<String, String>, Boolean> {
        val o = JSONObject(get("/repos/$repo/git/trees/${enc(branch)}?recursive=1"))
        val t = o.optJSONArray("tree") ?: JSONArray()
        return (0 until t.length()).map { t.getJSONObject(it) }.filter { it.optString("type") == "blob" }
            .associate { it.optString("path") to it.optString("sha") } to o.optBoolean("truncated", false)
    }

    /** sha से फ़ाइल (text) - tree की सूची से मिला sha, getContent नहीं */
    fun blobText(repo: String, sha: String): String =
        String(Base64.decode(JSONObject(get("/repos/$repo/git/blobs/$sha")).optString("content"), Base64.DEFAULT), Charsets.UTF_8)

    fun treeFull(repo: String, branch: String): Pair<List<Entry>, Boolean> {
        val o = JSONObject(get("/repos/$repo/git/trees/${enc(branch)}?recursive=1"))
        val t = o.optJSONArray("tree") ?: JSONArray()
        return (0 until t.length()).map { t.getJSONObject(it) }.filter { it.optString("type") == "blob" }
            .map { Entry(it.optString("path"), it.optInt("size")) } to o.optBoolean("truncated", false)
    }

    /** File padho (text). null = file nahi hai */
    fun read(repo: String, path: String, branch: String): String? {
        val s = try { get("/repos/$repo/contents/${enc(path)}?ref=${enc(branch)}") } catch (e: Err) { if (e.code == 404) return null else throw e }
        val o = JSONObject(s)
        if (o.optString("type") != "file") throw Err(400, "$path file नहीं है")
        val c = o.optString("content")
        if (c.isBlank() && o.optInt("size") > 0) {
            // 1 MB se badi: blob se lo
            val b = JSONObject(get("/repos/$repo/git/blobs/${o.optString("sha")}"))
            return String(Base64.decode(b.optString("content"), Base64.DEFAULT), Charsets.UTF_8)
        }
        return String(Base64.decode(c, Base64.DEFAULT), Charsets.UTF_8)
    }

    /** Code me shabd dhundo (GitHub code search; sirf default branch) */
    fun search(repo: String, q: String): List<String> {
        val o = JSONObject(get("/search/code?per_page=30&q=" + java.net.URLEncoder.encode("$q repo:$repo", "UTF-8")))
        val a = o.optJSONArray("items") ?: JSONArray()
        return (0 until a.length()).map { a.getJSONObject(it).optString("path") }
    }

    /**
     * Poore repo ki ek copy (zip) - har file alag-alag API se maangne ki jagah EK request.
     * Sirf text files (binary / 400 KB se badi chhod di). path -> content
     */
    /**
     * skipped (नवंबर 2026): जो फ़ाइलें text नहीं (png/webp/jar…) या 1MB से बड़ी होने से map में नहीं आईं, उनके path -
     * ताकि "@drawable/x मौजूद है?" वाली जाँच png वाले drawable को गायब न समझे. रिपो 80MB से बड़ा = [TRUNCATED] भी.
     */
    fun snapshot(repo: String, branch: String, skipped: MutableSet<String>? = null): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val tool = CoderLive.toolStart("downloadZipball", "GET /repos/$repo/zipball/$branch")
        var ok = false
        try {
        CoderLive.countApi()   // 4 दिसंबर 2026: पूरा रिपो = सिर्फ़ यही 1 कॉल
        val r = zipHttp.newCall(req("/repos/$repo/zipball/${enc(branch)}").get().build()).execute()
        r.use { resp ->
            if (!resp.isSuccessful) throw Err(resp.code, "repo zip नहीं मिला (${resp.code})")
            val zin = java.util.zip.ZipInputStream(resp.body!!.byteStream())
            var e = zin.nextEntry
            var total = 0L
            while (e != null) {
                if (!e.isDirectory) {
                    val path = e.name.substringAfter('/')           // "owner-repo-sha/" hatao
                    // 2 दिसंबर 2026 (crash की जड़): पहले हर entry (2 MB के model, तस्वीरें…) पूरी memory में पढ़ी जाती थी,
                    // फिर छोड़ी जाती थी. अब सिर्फ़ 1 MB तक, और binary दिखते ही बाकी बिना memory के पार.
                    val r = readText(zin, SNAP_FILE_MAX)
                    total += r.size
                    if (path.isNotBlank() && r.bytes != null) out[path] = String(r.bytes, Charsets.UTF_8)
                    else if (path.isNotBlank()) skipped?.add(path)
                }
                if (total > 80_000_000L) { skipped?.add(TRUNCATED); break }   // bahut bada repo - baaki API se
                e = zin.nextEntry
            }
        }
        ok = true
        return out
        } finally { CoderLive.toolEnd(tool, ok) }
    }

    data class Run(val id: Long, val name: String, val status: String, val conclusion: String, val url: String, val event: String = "")

    /** Is commit par chale GitHub Actions (build) */
    fun runsFor(repo: String, sha: String): List<Run> {
        val o = JSONObject(get("/repos/$repo/actions/runs?head_sha=$sha&per_page=10"))
        val a = o.optJSONArray("workflow_runs") ?: JSONArray()
        return (0 until a.length()).map { a.getJSONObject(it) }.map {
            Run(it.optLong("id"), it.optString("name"), it.optString("status"), it.optString("conclusion"), it.optString("html_url"), it.optString("event"))
        }
    }

    // ---------------------------------------------------------------- Emulator के screenshot (Actions artifact)
    data class Artifact(val id: Long, val name: String, val expired: Boolean, val size: Long)

    /** एक run के artifacts (जैसे uaag-screenshots, DK-apk) */
    fun artifacts(repo: String, runId: Long): List<Artifact> {
        val a = JSONObject(get("/repos/$repo/actions/runs/$runId/artifacts?per_page=30")).optJSONArray("artifacts") ?: JSONArray()
        return (0 until a.length()).map { a.getJSONObject(it) }
            .map { Artifact(it.optLong("id"), it.optString("name"), it.optBoolean("expired"), it.optLong("size_in_bytes")) }
    }

    /**
     * artifact की zip से तस्वीरें (png/jpg) + छोटी text फ़ाइलें. GitHub zip के लिए दूसरी जगह भेजता है (redirect) -
     * OkHttp उसे खुद मानता है और दूसरी जगह token नहीं भेजता. [maxImages] से ज़्यादा तस्वीरें नहीं.
     * @return फ़ाइल-नाम -> bytes
     */
    fun artifactFiles(repo: String, artifactId: Long, maxImages: Int = 8): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        CoderLive.countApi()
        zipHttp.newCall(req("/repos/$repo/actions/artifacts/$artifactId/zip").get().build()).execute().use { resp ->
            if (!resp.isSuccessful) throw Err(resp.code, if (resp.code == 403 || resp.code == 404)
                "screenshot नहीं मिले (${resp.code}) — token में Actions: Read की इजाज़त दें" else "screenshot zip नहीं मिली (${resp.code})")
            val zin = java.util.zip.ZipInputStream(resp.body!!.byteStream())
            var e = zin.nextEntry
            var imgs = 0
            while (e != null) {
                val n = e.name.substringAfterLast('/')
                if (!e.isDirectory && n.isNotBlank()) {
                    val img = Shots.isImage(n)
                    if ((img && imgs < maxImages) || Shots.isText(n)) {
                        val b = zin.readBytes()
                        if (b.size <= 6_000_000) { out[n] = b; if (img) imgs++ }
                    }
                }
                e = zin.nextEntry
            }
        }
        return out
    }

    /**
     * दिसंबर 2026 (DK से बने ऐप का APK): artifact की zip से पहली .apk फ़ाइल [out] में (सीधे disk पर - memory में नहीं).
     * @return apk का नाम, न मिले तो null
     */
    fun artifactApk(repo: String, artifactId: Long, out: java.io.File): String? {
        CoderLive.countApi()
        zipHttp.newCall(req("/repos/$repo/actions/artifacts/$artifactId/zip").get().build()).execute().use { resp ->
            if (!resp.isSuccessful) throw Err(resp.code, "APK की zip नहीं मिली (${resp.code}) — token में Actions: Read की इजाज़त दें")
            val body = resp.body ?: return null
            java.util.zip.ZipInputStream(body.byteStream()).use { zin ->
                var e = zin.nextEntry
                while (e != null) {
                    val n = e.name.substringAfterLast('/')
                    if (!e.isDirectory && n.endsWith(".apk", true)) {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { o -> zin.copyTo(o, 64 * 1024) }
                        return n
                    }
                    e = zin.nextEntry
                }
            }
        }
        return null
    }

    // ---------------------------------------------------------------- रिपो डॉक्टर: पूरे रिपो की हालत
    private fun iso(t: String): Long = try { java.time.Instant.parse(t).toEpochMilli() } catch (_: Exception) { 0L }

    /** सारे खुले PR (सबसे नए पहले) */
    fun openPulls(repo: String, max: Int = 30): List<RepoDoctor.Pr> {
        val a = JSONArray(get("/repos/$repo/pulls?state=open&per_page=${max.coerceIn(1, 100)}&sort=updated&direction=desc"))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            RepoDoctor.Pr(o.optInt("number"), o.optString("title"), o.optString("html_url"),
                o.optJSONObject("head")?.optString("ref").orEmpty(), o.optJSONObject("base")?.optString("ref").orEmpty(),
                o.optBoolean("draft"), o.optJSONObject("head")?.optString("sha").orEmpty(),
                o.optJSONObject("user")?.optString("login").orEmpty(), iso(o.optString("updated_at")))
        }
    }

    /** एक PR (अपनाने के लिए). null = नहीं मिला */
    fun pullInfo(repo: String, number: Int): RepoDoctor.Pr? {
        val o = try { JSONObject(get("/repos/$repo/pulls/$number")) } catch (e: Err) { if (e.code == 404) return null else throw e }
        return RepoDoctor.Pr(o.optInt("number"), o.optString("title"), o.optString("html_url"),
            o.optJSONObject("head")?.optString("ref").orEmpty(), o.optJSONObject("base")?.optString("ref").orEmpty(),
            o.optBoolean("draft"), o.optJSONObject("head")?.optString("sha").orEmpty(),
            o.optJSONObject("user")?.optString("login").orEmpty(), iso(o.optString("updated_at")),
            if (o.isNull("mergeable")) null else o.optBoolean("mergeable"), open = o.optString("state") == "open")
    }

    /** जाँचकर्ता: PR में कौन-सी फ़ाइलें बदलीं (patch समेत) */
    fun pullFiles(repo: String, number: Int, max: Int = 300): List<RepoInspector.PFile> {
        val out = mutableListOf<RepoInspector.PFile>()
        var page = 1
        while (out.size < max && page <= 3) {
            val a = JSONArray(get("/repos/$repo/pulls/$number/files?per_page=100&page=$page"))
            for (i in 0 until a.length()) { val o = a.getJSONObject(i)
                out += RepoInspector.PFile(o.optString("filename"), o.optString("status"), o.optInt("additions"), o.optInt("deletions"), o.optString("patch")) }
            if (a.length() < 100) break
            page++
        }
        return out.take(max)
    }

    /** जाँचकर्ता: PR का विवरण (body) + merged या नहीं */
    fun pullDetail(repo: String, number: Int): RepoInspector.PDetail? {
        val o = try { JSONObject(get("/repos/$repo/pulls/$number")) } catch (e: Err) { if (e.code == 404) return null else throw e }
        return RepoInspector.PDetail(o.optInt("number"), o.optString("title"), o.optString("html_url"), o.optString("body").let { if (it == "null") "" else it },
            o.optString("state"), !o.isNull("merged_at") && o.optString("merged_at").isNotBlank(), o.optString("merged_at").let { if (it == "null") "" else it },
            o.optJSONObject("head")?.optString("ref").orEmpty(), o.optJSONObject("head")?.optString("sha").orEmpty(),
            if (o.isNull("mergeable")) null else o.optBoolean("mergeable"), o.optString("mergeable_state"),
            o.optInt("changed_files"), o.optInt("additions"), o.optInt("deletions"), o.optInt("commits"))
    }

    /** जाँचकर्ता: हाल में बंद/merge हुए PR (सबसे नए पहले) */
    fun closedPulls(repo: String, n: Int = 8): List<RepoInspector.PDetail> {
        val a = JSONArray(get("/repos/$repo/pulls?state=closed&per_page=${n.coerceIn(1, 50)}&sort=updated&direction=desc"))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            RepoInspector.PDetail(o.optInt("number"), o.optString("title"), o.optString("html_url"), o.optString("body").let { if (it == "null") "" else it },
                o.optString("state"), !o.isNull("merged_at") && o.optString("merged_at").isNotBlank(), o.optString("merged_at").let { if (it == "null") "" else it },
                o.optJSONObject("head")?.optString("ref").orEmpty(), o.optJSONObject("head")?.optString("sha").orEmpty())
        }
    }

    /** रिपो के सबसे नए GitHub Actions runs (हर branch के) */
    fun recentRuns(repo: String, n: Int = 40): List<RepoDoctor.RunI> {
        val o = JSONObject(get("/repos/$repo/actions/runs?per_page=${n.coerceIn(1, 100)}"))
        val a = o.optJSONArray("workflow_runs") ?: JSONArray()
        return (0 until a.length()).map { a.getJSONObject(it) }.map {
            RepoDoctor.RunI(it.optLong("id"), it.optString("name"), it.optString("status"), it.optString("conclusion"),
                it.optString("html_url"), it.optString("event"), it.optString("head_branch"), it.optString("head_sha"),
                iso(it.optString("run_started_at").ifBlank { it.optString("created_at") }), it.optString("path").substringAfterLast('/'))
        }
    }

    /** commit कब बना (ms) */
    fun commitTimeMs(repo: String, sha: String): Long =
        iso(JSONObject(get("/repos/$repo/commits/$sha")).optJSONObject("commit")?.optJSONObject("committer")?.optString("date").orEmpty())

    /** head branch, base से कितने commit आगे है */
    /** v4.4: base...head में बदली हर फ़ाइल (status removed/modified/added, +/- लाइन) - डिबगर को पूरे काम का हिसाब */
    fun compareFiles(repo: String, base: String, head: String): List<CodeGuard.Change> {
        val a = JSONObject(get("/repos/$repo/compare/${enc(base)}...${enc(head)}")).optJSONArray("files") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            CodeGuard.Change(o.optString("filename"), o.optString("status"), o.optInt("additions"), o.optInt("deletions"))
        }
    }

    fun aheadBy(repo: String, base: String, head: String): Int =
        JSONObject(get("/repos/$repo/compare/${enc(base)}...${enc(head)}")).optInt("ahead_by", 0)

    /** फँसा हुआ run रोको */
    fun cancelRun(repo: String, runId: Long) { post("/repos/$repo/actions/runs/$runId/cancel", JSONObject()) }

    /** पूरा run दोबारा (cancel हुआ/फँसा run - rerun-failed-jobs सिर्फ़ fail पर चलता है) */
    fun rerunAll(repo: String, runId: Long) { post("/repos/$repo/actions/runs/$runId/rerun", JSONObject()) }

    /** सबसे नई release (डिप्लॉयमेंट एजेंट: APK सच में बनी?). null = कोई release नहीं */
    fun latestRelease(repo: String): SevenPlus.Deploy.Rel? {
        val s = try { get("/repos/$repo/releases/latest") } catch (e: Err) { if (e.code == 404) return null else throw e }
        val o = JSONObject(s)
        val a = o.optJSONArray("assets") ?: JSONArray()
        val ms = try { java.time.Instant.parse(o.optString("published_at")).toEpochMilli() } catch (_: Exception) { 0L }
        return SevenPlus.Deploy.Rel(o.optString("tag_name"), o.optString("name"), o.optString("target_commitish"),
            (0 until a.length()).map { a.getJSONObject(it).optString("name") }, o.optString("html_url"), ms)
    }

    /** workflow (जिसमें workflow_dispatch हो) को किसी branch पर चलाओ - PR से पहले build. token में Actions: Read and write चाहिए */
    fun dispatchWorkflow(repo: String, workflowFile: String, ref: String) {
        post("/repos/$repo/actions/workflows/${enc(workflowFile)}/dispatches", JSONObject().put("ref", ref))
    }

    /** Fail hue build ki asli galtiyan (Kotlin "e: ...", "error:", Gradle "What went wrong") - chhota hissa */
    fun failureLog(repo: String, runId: Long): String {
        val jobs = JSONObject(get("/repos/$repo/actions/runs/$runId/jobs?per_page=30")).optJSONArray("jobs") ?: JSONArray()
        val sb = StringBuilder()
        for (i in 0 until jobs.length()) {
            val j = jobs.getJSONObject(i)
            if (j.optString("conclusion") != "failure") continue
            val steps = j.optJSONArray("steps") ?: JSONArray()
            val failedStep = (0 until steps.length()).map { steps.getJSONObject(it) }.firstOrNull { it.optString("conclusion") == "failure" }?.optString("name") ?: "?"
            sb.append("JOB: ${j.optString("name")} • FAILED STEP: $failedStep\n")
            val log = try { get("/repos/$repo/actions/jobs/${j.optLong("id")}/logs") } catch (e: Exception) { DKBug.report("github", e, "build का लॉग पढ़ना"); "" }
            // v3.89: असली एरर सबसे ऊपर (फ़ाइल:लाइन के साथ), runner के path रिपो वाले, बेकार Task/warning लाइनें हटीं
            sb.append(BuildLog.digest(log, 30_000)).append("\n")
        }
        return sb.toString().ifBlank { "(build fail hua par log nahi mila)" }
    }

    private fun put(path: String, body: JSONObject) = run(req(path).put(body.toString().toRequestBody(JSON)))
    private fun delete(path: String) = run(req(path).delete())
    /** नवंबर 2026: Codespaces sandbox ([CoderSandbox]) के लिए सीधी कॉल - वही token/retry/गलती-संदेश */
    internal fun call(method: String, path: String, body: JSONObject? = null): String = when (method) {
        "GET" -> get(path); "POST" -> post(path, body ?: JSONObject())
        // 6 दिसंबर 2026: branch हटाना = सुरक्षित रास्ता (है भी? मुख्य/सुरक्षित नहीं; न हो तो चुपचाप आगे)
        "DELETE" -> refBranch(path)?.let { (r, b) -> deleteBranch(r, b).also { if (!it.ok) throw Err(it.code, it.text) }; "" } ?: delete(path)
        else -> throw IllegalArgumentException(method)
    }

    data class Pull(val number: Int, val url: String, val head: String, val base: String)

    private fun pull(o: JSONObject) = Pull(o.optInt("number"), o.optString("html_url"),
        o.optJSONObject("head")?.optString("ref").orEmpty(), o.optJSONObject("base")?.optString("ref").orEmpty())

    /** Pull Request banao (head branch -> base). Token me "Pull requests: Read and write" chahiye */
    fun createPull(repo: String, head: String, base: String, title: String, body: String): Pull = try {
        pull(JSONObject(post("/repos/$repo/pulls", JSONObject().put("title", title.take(120)).put("head", head)
            .put("base", base).put("body", body).put("maintainer_can_modify", true))))
    } catch (e: Err) {
        // ऑटो-रिट्राई में पहली कोशिश से PR बन चुका था (422 already exists) -> वही PR लो, दूसरा नहीं
        if (e.code == 422 && e.message.orEmpty().contains("already exists", true)) openPullFor(repo, head) ?: throw e else throw e
    }

    /** PR का विवरण बदलो (जैसे बैकअप/जड़ की जानकारी जोड़ना) */
    fun editPullBody(repo: String, number: Int, body: String) { patch("/repos/$repo/pulls/$number", JSONObject().put("body", body)) }

    /** head branch base से कितने commit पीछे है (base में नया काम आया जो PR के tests में नहीं चला) */
    fun behindBy(repo: String, base: String, head: String): Int =
        JSONObject(get("/repos/$repo/compare/${enc(base)}...${enc(head)}")).optInt("behind_by", 0)

    /** PR branch में नया base (main) लाओ - GitHub नया merge commit बनाता है और PR के tests फिर चलते हैं */
    fun updateBranch(repo: String, number: Int, expectedHeadSha: String) {
        put("/repos/$repo/pulls/$number/update-branch", JSONObject().put("expected_head_sha", expectedHeadSha))
    }

    /**
     * GitHub की अपनी दिक्कत (नेटवर्क/runner) से fail हुई jobs दोबारा चलाओ (code वही).
     * Token में Actions: Read and write चाहिए; न हो तो Err 403.
     */
    fun rerunFailed(repo: String, runId: Long) { post("/repos/$repo/actions/runs/$runId/rerun-failed-jobs", JSONObject()) }

    /** Is branch ka khula PR (agar pehle se bana ho) */
    fun openPullFor(repo: String, head: String): Pull? {
        val owner = repo.substringBefore('/')
        val a = JSONArray(get("/repos/$repo/pulls?state=open&per_page=5&head=" + java.net.URLEncoder.encode("$owner:$head", "UTF-8")))
        return if (a.length() == 0) null else pull(a.getJSONObject(0))
    }

    /** PR ki halat: state (open/closed), merged, mergeable (null = GitHub abhi hisaab laga raha) aur head sha */
    data class PullState(val open: Boolean, val merged: Boolean, val mergeable: Boolean?, val headSha: String)

    fun pullState(repo: String, number: Int): PullState {
        val o = JSONObject(get("/repos/$repo/pulls/$number"))
        return PullState(o.optString("state") == "open", o.optBoolean("merged"),
            if (o.isNull("mergeable")) null else o.optBoolean("mergeable"), o.optJSONObject("head")?.optString("sha").orEmpty())
    }

    /** PR merge (squash = main par ek saaf commit). @return merge commit sha */
    fun mergePull(repo: String, number: Int, title: String, method: String = "squash"): String =
        JSONObject(put("/repos/$repo/pulls/$number/merge", JSONObject().put("merge_method", method).put("commit_title", title.take(120))))
            .optString("sha")

    /**
     * 6 दिसंबर 2026 (मालिक: deleteRef लाल "नहीं हुआ"). जड़: रिपो में "Automatically delete head branches" चालू -
     * PR merge होते ही GitHub खुद branch हटा देता है, फिर हमारा DELETE = 422 "Reference does not exist".
     * अब: (1) मुख्य/सुरक्षित branch कभी नहीं, (2) पहले देखो branch है भी - नहीं तो DELETE चलाओ ही मत,
     * (3) 404/422 = "पहले से नहीं थी" (गलती नहीं), (4) असली status + body log और स्क्रीन पर कारण.
     * रास्ता: DELETE /repos/{owner}/{repo}/git/refs/heads/{branch} (refs/ दोबारा नहीं).
     */
    fun deleteBranch(repo: String, branch: String): DelResult {
        val b = branch.trim().removePrefix("refs/").removePrefix("heads/")
        if (b.isBlank()) return DelResult(Del.SKIPPED, 0, "branch का नाम खाली")
        val def = try { defaultBranchCached(repo) } catch (e: Exception) { return DelResult(Del.SKIPPED, 0, "मुख्य शाखा पता नहीं चली (${e.message?.take(80)}) - नहीं हटाई") }
        if (b == def || b == "main" || b == "master") return DelResult(Del.SKIPPED, 0, "मुख्य शाखा $b - कभी नहीं हटती")
        // है भी? (matching-refs = 200 + सूची, 404 की लाइन नहीं बनती)
        val refs = try { JSONArray(get("/repos/$repo/git/matching-refs/heads/${enc(b)}")) } catch (e: Err) {
            return delFail(b, e.code, e.message.orEmpty())
        }
        if ((0 until refs.length()).none { refs.getJSONObject(it).optString("ref") == "refs/heads/$b" }) {
            DKLog.d("GitHub deleteRef $b: branch पहले से नहीं थी (DELETE नहीं चलाया)")
            return DelResult(Del.ABSENT, 0, "branch पहले से नहीं थी")
        }
        val prot = try { JSONObject(get("/repos/$repo/branches/${enc(b)}")).optBoolean("protected", false) } catch (e: Err) {
            if (e.code == 404) return DelResult(Del.ABSENT, 404, "branch पहले से नहीं थी")
            return delFail(b, e.code, e.message.orEmpty())
        }
        if (prot) return DelResult(Del.SKIPPED, 0, "सुरक्षित (protected) शाखा $b - नहीं हटाई")
        return deleteRefRaw(repo, b)
    }

    /** असली DELETE: status + body बिना बदले log में, स्क्रीन पर कारण के साथ */
    private fun deleteRefRaw(repo: String, b: String): DelResult {
        val rq = req("/repos/$repo/git/refs/heads/${enc(b)}").delete()
        val id = CoderLive.toolStart("deleteRef", "DELETE /git/refs/heads/$b")
        var res = DelResult(Del.FAILED, 0, "")
        try {
            val (code, body) = try {
                http.also { CoderLive.countApi() }.newCall(rq.build()).execute().use { r -> r.code to (r.body?.string() ?: "") }
            } catch (e: java.io.IOException) { 0 to "नेटवर्क: ${e.javaClass.simpleName} ${e.message.orEmpty()}" }
            DKLog.d("GitHub deleteRef $b: HTTP $code ${body.take(300)}")
            res = delResult(code, body)
            return res
        } finally {
            CoderLive.toolEnd(id, res.kind == Del.DELETED || res.kind == Del.ABSENT, note = res.text)
        }
    }

    private fun delFail(b: String, code: Int, msg: String): DelResult {
        DKLog.d("GitHub deleteRef $b जाँच: HTTP $code $msg")
        return delResult(code, msg)
    }

    /** "/repos/o/r/git/refs/heads/x/y" -> (o/r, x/y), नहीं तो null */
    private fun refBranch(path: String): Pair<String, String>? {
        val m = Regex("^/repos/([^/]+/[^/]+)/git/refs/heads/(.+)$").find(path.substringBefore('?')) ?: return null
        return m.groupValues[1] to java.net.URLDecoder.decode(m.groupValues[2], "UTF-8")
    }

    private val defaults = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun defaultBranchCached(repo: String) = defaults.getOrPut(repo) { defaultBranch(repo) }

    fun createBranch(repo: String, newBranch: String, from: String) {
        val sha = JSONObject(get("/repos/$repo/git/ref/heads/${enc(from)}")).getJSONObject("object").getString("sha")
        post("/repos/$repo/git/refs", JSONObject().put("ref", "refs/heads/$newBranch").put("sha", sha))
    }

    /**
     * Push से पहले: क्या इस token से इस repo में लिख सकते हैं (Contents: Read and write)?
     * @return null = ठीक है; वरना साफ़ हिंदी में कि token में क्या बदलना है
     */
    fun checkWrite(repo: String): String? {
        val info = try { JSONObject(get("/repos/$repo")) } catch (e: Err) {
            return if (e.code == 404) permissionAdvice(404, null, lastScopes, "", repo) else if (e.code == 401) e.message else null
        }
        val scopes = lastScopes
        // classic token: repo scope चाहिए
        if (!scopes.isNullOrBlank() && !scopes.split(',').map { it.trim() }.any { it == "repo" || (it == "public_repo" && !info.optBoolean("private")) })
            return permissionAdvice(403, null, scopes, "", repo)
        // आपका GitHub account ही इस repo में लिख नहीं सकता
        if (info.optJSONObject("permissions")?.optBoolean("push", true) == false)
            return "आपके GitHub account को $repo में लिखने (push) की इजाज़त नहीं है — repo के मालिक से Write access माँगें।"
        // fine-grained token: एक छोटा blob बनाकर असली इजाज़त जाँचो (commit नहीं बनता, कुछ नहीं बदलता)
        return try {
            post("/repos/$repo/git/blobs", JSONObject().put("content", "dk").put("encoding", "utf-8")); null
        } catch (e: Err) {
            when (e.code) {
                403, 404 -> permissionAdvice(e.code, null, scopes, "", repo)
                else -> null // नेटवर्क/दूसरी दिक्कत - असली commit में पता चलेगा
            }
        }
    }

    fun remoteBranchSha(repo: String, branch: String): String =
        JSONObject(get("/repos/$repo/git/ref/heads/${enc(branch)}")).getJSONObject("object").getString("sha")

    /**
     * Saare badlaav EK commit me push. changes: path -> naya content (null = file mitao).
     * @return commit ka link
     */
    fun commit(repo: String, branch: String, changes0: Map<String, String?>, message: String): String {
        require(changes0.isNotEmpty()) { "कोई बदलाव नहीं" }
        // नवंबर 2026: तस्वीर/font जैसी binary फ़ाइल text से कभी नहीं (dk_theme_bg.webp 789 byte की टूटी बनी थी)
        BinaryGuard.blockedWrites(changes0).forEach { DKLog.d("GitHub: binary लिखना रोका: $it") }
        val changes = BinaryGuard.safeChanges(changes0)
        if (changes.isEmpty()) throw NoChange("सिर्फ़ binary फ़ाइलें लिखनी थीं — रोकीं, कोई commit नहीं")
        return try { commitOnce(repo, branch, changes, message) } catch (e: Err) {
            // बीच में branch पर कोई और commit आ गया (fast forward नहीं) -> नए head पर एक बार और
            if (e.code != 422 || !e.message.orEmpty().contains("fast forward", true)) throw e
            commitOnce(repo, branch, changes, message)
        }
    }

    /** सुधार से tree हूबहू वही रहा - खाली commit नहीं बनाया (वही build दोबारा चलाना बेकार) */
    class NoChange(msg: String) : IllegalStateException(msg)

    /** branch हटाने का नतीजा */
    enum class Del { DELETED, ABSENT, SKIPPED, NO_PERMISSION, FAILED }
    class DelResult(val kind: Del, val code: Int, val body: String) {
        /** स्क्रीन/लॉग की छोटी हिंदी लाइन (कारण सहित) */
        val text: String get() = when (kind) {
            Del.DELETED -> "branch हटाई"
            Del.ABSENT -> "branch पहले से नहीं थी"
            Del.SKIPPED -> body
            Del.NO_PERMISSION -> "$NO_WRITE (HTTP $code${if (body.isBlank()) "" else ": " + body.take(120)})"
            Del.FAILED -> "HTTP $code: " + body.take(160).ifBlank { "खाली जवाब" }
        }
        val ok get() = kind != Del.NO_PERMISSION && kind != Del.FAILED
    }

    /**
     * नवंबर 2026: binary फ़ाइलें (तस्वीर/font) base branch से हूबहू वापस - blob sha से, bytes text नहीं बनते.
     * base पर न हो तो branch से हटाओ. @return commit का link, कुछ न बदला हो तो ""
     */
    fun restoreFromBase(repo: String, branch: String, base: String, paths: Collection<String>, message: String): String {
        if (paths.isEmpty()) return ""
        val baseTree = JSONObject(get("/repos/$repo/git/trees/${enc(base)}?recursive=1")).optJSONArray("tree") ?: JSONArray()
        val sha = (0 until baseTree.length()).map { baseTree.getJSONObject(it) }.filter { it.optString("type") == "blob" }
            .associate { it.optString("path") to it.optString("sha") }
        val head = JSONObject(get("/repos/$repo/git/ref/heads/${enc(branch)}")).getJSONObject("object").getString("sha")
        val headTree = JSONObject(get("/repos/$repo/git/commits/$head")).getJSONObject("tree").getString("sha")
        val items = JSONArray()
        paths.forEach { p ->
            items.put(JSONObject().put("path", p.trimStart('/')).put("mode", "100644").put("type", "blob")
                .put("sha", sha[p.trimStart('/')] ?: JSONObject.NULL))
        }
        val tree = JSONObject(post("/repos/$repo/git/trees", JSONObject().put("base_tree", headTree).put("tree", items))).getString("sha")
        if (tree == headTree) return ""
        val c = JSONObject(post("/repos/$repo/git/commits", JSONObject().put("message", message)
            .put("tree", tree).put("parents", JSONArray().put(head))))
        patch("/repos/$repo/git/refs/heads/${enc(branch)}", JSONObject().put("sha", c.getString("sha")).put("force", false))
        return c.optString("html_url").ifBlank { "https://github.com/$repo/commit/${c.getString("sha")}" }
    }

    private fun commitOnce(repo: String, branch: String, changes: Map<String, String?>, message: String): String {
        val head = JSONObject(get("/repos/$repo/git/ref/heads/${enc(branch)}")).getJSONObject("object").getString("sha")
        val baseTree = JSONObject(get("/repos/$repo/git/commits/$head")).getJSONObject("tree").getString("sha")
        val items = JSONArray()
        changes.forEach { (path, content) ->
            val it = JSONObject().put("path", path.trimStart('/')).put("mode", "100644").put("type", "blob")
            if (content == null) it.put("sha", JSONObject.NULL) else it.put("content", content)
            items.put(it)
        }
        val tree = JSONObject(post("/repos/$repo/git/trees", JSONObject().put("base_tree", baseTree).put("tree", items))).getString("sha")
        // नवंबर 2026: feature/dk-1110-2225 पर 3 खाली commit बने (सुधार ने कुछ नहीं बदला, फिर भी वही build) - अब नहीं
        if (tree == baseTree) throw NoChange("सुधार से कोई फ़ाइल नहीं बदली (खाली commit नहीं बनाया)")
        val c = JSONObject(post("/repos/$repo/git/commits", JSONObject().put("message", message)
            .put("tree", tree).put("parents", JSONArray().put(head))))
        val sha = c.getString("sha")
        patch("/repos/$repo/git/refs/heads/${enc(branch)}", JSONObject().put("sha", sha).put("force", false))
        // पक्का करो: GitHub पर branch सच में नए commit पर है - तभी "push हो गया"
        val now = try { remoteBranchSha(repo, branch) } catch (_: Exception) { sha }
        if (now != sha) throw Err(409, "Push पक्का नहीं हुआ: $branch अभी भी ${now.take(7)} पर है, नया commit ${sha.take(7)} नहीं पहुँचा — फिर से push करें")
        return c.optString("html_url").ifBlank { "https://github.com/$repo/commit/${c.getString("sha")}" }
    }

    companion object {
        /** 7 दिसंबर 2026: इस thread के कॉल लाइव दृश्य में अलग लाइन नहीं बनाते (polling - [quietly]) */
        internal val quiet = ThreadLocal<Boolean>()

        /** [f] के अंदर के GitHub कॉल = बार-बार की जाँच (polling): लाइव दृश्य में हर कॉल की नई लाइन नहीं (गिनती वैसी ही) */
        fun <T> quietly(f: () -> T): T {
            val old = quiet.get()
            quiet.set(true)
            try { return f() } finally { quiet.set(old) }
        }

        /** zip की एक entry: bytes = text (≤ [limit], binary नहीं), वरना null. size = कुल कितने byte थे */
        internal class Read(val bytes: ByteArray?, val size: Long)

        internal fun readText(input: java.io.InputStream, limit: Int): Read {
            val buf = java.io.ByteArrayOutputStream(minOf(limit, 64 * 1024))
            val chunk = ByteArray(16 * 1024)
            var size = 0L; var keep = true
            while (true) {
                val n = input.read(chunk); if (n < 0) break
                if (keep) {
                    // पहले 4000 byte में 0 = binary (पहले जैसा नियम)
                    val head = (4000 - size).coerceAtLeast(0).toInt().coerceAtMost(n)
                    for (i in 0 until head) if (chunk[i] == 0.toByte()) { keep = false; break }
                    if (keep && size + n > limit) keep = false
                    if (keep) buf.write(chunk, 0, n) else buf.reset()
                }
                size += n
            }
            return Read(if (keep) buf.toByteArray() else null, size)
        }

        internal const val SNAP_FILE_MAX = 1_000_000

        const val NO_WRITE = "टोकन में Contents: Read and write की अनुमति नहीं है।"

        /** HTTP status -> नतीजा (pure - JVM test). 404/422 = पहले से नहीं थी, 401/403 = इजाज़त नहीं */
        fun delResult(code: Int, body: String): DelResult {
            val m = try { JSONObject(body).optString("message").ifBlank { body } } catch (_: Exception) { body }
            return when (code) {
                in 200..299 -> DelResult(Del.DELETED, code, "")
                404, 422 -> DelResult(Del.ABSENT, code, m)
                401, 403 -> DelResult(Del.NO_PERMISSION, code, m)
                else -> DelResult(Del.FAILED, code, m)
            }
        }

        private val http = com.dk.assistant.NetFix.builder()
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build()
        private val zipHttp = com.dk.assistant.NetFix.builder()
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS).build()
        const val TOKEN_URL = "https://github.com/settings/personal-access-tokens/new"
        /** snapshot पूरा नहीं आया (रिपो 80MB से बड़ा) - skipped में यह निशान */
        const val TRUNCATED = "\u0000truncated"
        /**
         * 403/404 पर साफ़ हिंदी: token में क्या बदलना है.
         * accepted = X-Accepted-GitHub-Permissions (fine-grained), scopes = X-OAuth-Scopes (classic).
         */
        fun permissionAdvice(code: Int, accepted: String?, scopes: String?, msg: String, repo: String): String {
            val r = if (repo.isBlank()) "इस repo" else repo
            val need = accepted?.split(',', ';')?.map { it.trim() }?.filter { it.isNotBlank() }
                ?.joinToString { p -> p.substringBefore('=').replace('_', ' ').replaceFirstChar { it.uppercase() } + ": " + if (p.endsWith("write")) "Read and write" else "Read" }
            return when {
                !scopes.isNullOrBlank() -> "GitHub token (classic) में \"repo\" scope नहीं है (अभी: $scopes)। " +
                    "github.com → Settings → Developer settings → Personal access tokens → Tokens (classic) → token खोलें → \"repo\" पर ✔ लगाएँ → Update token।"
                code == 404 -> "Token को $r दिखता ही नहीं। github.com → Settings → Developer settings → Fine-grained tokens → token खोलें → " +
                    "Repository access में \"$r\" चुनें, और Repository permissions → Contents: Read and write दें → Save।"
                else -> "Token को $r में लिखने की इजाज़त नहीं${if (msg.isBlank()) "" else " ($msg)"}। " +
                    "github.com → Settings → Developer settings → Fine-grained tokens → token खोलें → Repository access में यह repo, " +
                    "Repository permissions → ${need?.takeIf { it.isNotBlank() } ?: "Contents: Read and write"} दें → Save। फिर काम दोबारा भेजें।"
            }
        }

        fun fromPrefs(c: android.content.Context): GitHub? = Prefs.ghToken(c).takeIf { it.isNotBlank() }?.let { GitHub(it) }
    }
}
