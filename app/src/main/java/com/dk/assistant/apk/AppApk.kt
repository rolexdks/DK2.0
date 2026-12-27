package com.dk.assistant.apk

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.dk.assistant.DKLog
import com.dk.assistant.GitHub
import com.dk.assistant.InstallReceiver
import com.dk.assistant.Quiet
import com.dk.assistant.UiLang
import com.dk.assistant.Updater
import com.dk.assistant.dkai.DkaiPick
import com.dk.assistant.studio.StudioCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * दिसंबर 2026: DK से बना ऐप / खेल -> user के GitHub (निजी repo dk-apps) -> GitHub Actions से APK -> गलती = log पढ़कर AI से सुधार
 * (अधिकतम [AppApkKit.MAX_FIXES] बार) -> APK फ़ोन में -> PackageInstaller, Android की "Install" वाली स्क्रीन पर user की हाँ से.
 * GitHub token वही जो Settings में है - फ़ोन के ताले (AndroidKeyStore, [com.dk.assistant.SecretPrefs]) में बंद रहता है.
 */
object AppApk {
    /** [files] = repo में जाने वाली सारी फ़ाइलें; [onFixed] = AI ने ठीक की फ़ाइलें (स्टूडियो में भी लिखने के लिए) */
    class Work(val title: String, val slug: String, val files: Map<String, String>, val onFixed: ((Map<String, String>) -> Unit)? = null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    @Volatile private var job: Job? = null
    val busy: Boolean get() = job?.isActive == true
    private val steps = mutableListOf<String>()
    @Volatile private var listener: (() -> Unit)? = null
    @Volatile var lastApk: File? = null; private set
    @Volatile private var lastTitle = ""

    private fun step(t: String) {
        synchronized(steps) { steps.add(t); while (steps.size > 40) steps.removeAt(0) }
        DKLog.d("APK: $t")
        scope.launch { listener?.invoke() }
    }
    private fun stepsText() = synchronized(steps) { steps.joinToString("\n") }

    /** शुरू करो + कदम दिखाने वाली खिड़की */
    fun start(a: Activity, w: Work) {
        if (busy) { show(a); return }
        if (GitHub.fromPrefs(a) == null) {
            AlertDialog.Builder(a).setTitle(UiLang.s("GitHub token चाहिए"))
                .setMessage(UiLang.s("APK GitHub Actions पर बनता है. Settings → कोडिंग एजेंट में GitHub token डालें (वह फ़ोन के ताले में बंद रहता है). " +
                    "token में Contents, Actions और Workflows: Read and write की इजाज़त चाहिए."))
                .setPositiveButton(UiLang.s("ठीक"), null).show()
            return
        }
        synchronized(steps) { steps.clear() }
        lastApk = null; lastTitle = w.title
        val app = a.applicationContext
        job = scope.launch {
            try { run(app, w) } catch (e: Exception) {
                Quiet.note(e)
                val m = e.message.orEmpty()
                step("❌ " + m.take(300).ifBlank { "APK नहीं बना" })
                if (m.contains("403") || m.contains("404") || m.contains("workflow", true))
                    step("सुझाव: token में Contents, Actions और Workflows की Read and write इजाज़त दें")
            }
        }
        show(a)
    }

    /** कदम दिखाने वाली खिड़की (बंद करने पर भी काम पीछे चलता रहता है) */
    fun show(a: Activity) {
        val tv = TextView(a).apply { setPadding(48, 24, 48, 24); textSize = 14f; text = stepsText() }
        val sv = ScrollView(a).apply { addView(tv) }
        val d = AlertDialog.Builder(a).setTitle(UiLang.s("APK: ") + lastTitle).setView(sv)
            .setPositiveButton(UiLang.s("छिपाएँ"), null)
            .setNeutralButton(UiLang.s("Install करें")) { _, _ -> lastApk?.let { f -> install(a, f) } }
            .setNegativeButton(UiLang.s("रोको")) { _, _ -> if (busy) { job?.cancel(); step("⏹ रोक दिया") } }
            .create()
        listener = {
            tv.text = stepsText(); sv.post { sv.fullScroll(ScrollView.FOCUS_DOWN) }
            d.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = lastApk != null
            d.getButton(AlertDialog.BUTTON_NEGATIVE)?.isEnabled = busy
        }
        d.setOnShowListener { listener?.invoke() }
        d.setOnDismissListener { listener = null }
        d.show()
    }

    private suspend fun io(f: () -> Unit) = withContext(Dispatchers.IO) { f() }

    private suspend fun run(c: Context, w: Work) {
        val gh = GitHub.fromPrefs(c) ?: throw IllegalStateException("GitHub token नहीं")
        val files = LinkedHashMap(w.files)
        val branch = AppApkKit.branch(w.slug)
        step("GitHub से जुड़ रहा हूँ…")
        val login = withContext(Dispatchers.IO) { gh.me() }
        val repo = "$login/${AppApkKit.REPO}"
        val fresh = withContext(Dispatchers.IO) { !gh.repoExists(repo) }
        if (fresh) {
            step("आपका निजी repo $repo बना रहा हूँ")
            io { gh.createRepoAs(AppApkKit.REPO, "DK से बने ऐप और खेल (APK)", true) }
            delay(3000)
        }
        val has = withContext(Dispatchers.IO) { gh.branches(repo).contains(branch) }
        if (!has) io { gh.createBranch(repo, branch, gh.defaultBranch(repo)) }
        var round = 0
        while (true) {
            step(if (round == 0) "${files.size} फ़ाइलें GitHub ($repo • $branch) पर भेज रहा हूँ" else "सुधार $round/${AppApkKit.MAX_FIXES} भेज रहा हूँ")
            files[AppApkKit.BUILD_FILE] = "DK build ${System.currentTimeMillis()}\n"
            io { gh.commit(repo, branch, files, if (round == 0) "DK: ${w.title} - APK build" else "DK: build की गलती ठीक (सुधार $round)") }
            val sha = withContext(Dispatchers.IO) { gh.remoteBranchSha(repo, branch) }
            step("GitHub Actions पर APK बन रहा है (5-10 मिनट)…")
            val run = watch(gh, repo, sha)
            if (run.conclusion == "success") {
                step("✅ build पास - APK उतार रहा हूँ")
                val art = withContext(Dispatchers.IO) { gh.artifacts(repo, run.id) }.firstOrNull { it.name == AppApkKit.ARTIFACT && !it.expired }
                    ?: throw IllegalStateException("build पास पर APK artifact नहीं मिला")
                val out = File(File(c.cacheDir, "made-apk").apply { mkdirs() }, AppApkKit.branch(w.slug) + ".apk")
                val name = withContext(Dispatchers.IO) { gh.artifactApk(repo, art.id, out) } ?: throw IllegalStateException("zip में APK नहीं मिला")
                lastApk = out
                step("📦 $name (${out.length() / 1024} KB) फ़ोन में आ गया - \"Install करें\" दबाएँ, Android आपसे पूछेगा")
                return
            }
            step("❌ build नहीं बना (${run.conclusion}) - log पढ़ रहा हूँ")
            val log = withContext(Dispatchers.IO) { gh.failureLog(repo, run.id) }
            step(log.lineSequence().filter { it.isNotBlank() }.take(3).joinToString("\n").take(400))
            if (round >= AppApkKit.MAX_FIXES) throw IllegalStateException("${AppApkKit.MAX_FIXES} बार सुधारकर भी build नहीं बना - GitHub पर log देखें: ${run.url}")
            round++
            step("🛠 AI से गलती ठीक करवा रहा हूँ ($round/${AppApkKit.MAX_FIXES})")
            val reply = DkaiPick.ask(c, AppApkKit.FIX_SYSTEM, AppApkKit.fixPrompt(log, files, round))
                ?: throw IllegalStateException("AI से जवाब नहीं मिला - AI दिमाग की key / इंटरनेट देखें")
            val fixed = StudioCore.parse(reply).files.filterKeys { AppApkKit.allowedFix(it, files.keys) }
            if (fixed.isEmpty()) throw IllegalStateException("AI ने कोई सही सुधार नहीं दिया")
            files.putAll(fixed)
            w.onFixed?.let { cb -> try { cb(fixed) } catch (e: Exception) { Quiet.note(e) } }
            step("बदली फ़ाइलें: " + fixed.keys.joinToString(", ").take(300))
        }
    }

    /** commit का build पूरा होने तक (35 मिनट तक) */
    private suspend fun watch(gh: GitHub, repo: String, sha: String): GitHub.Run {
        val until = System.currentTimeMillis() + 35 * 60_000L
        var seen = false
        while (System.currentTimeMillis() < until) {
            delay(if (seen) 15_000 else 8_000)
            val r = try { withContext(Dispatchers.IO) { gh.runsFor(repo, sha) }.firstOrNull { it.name == "DK APK" } } catch (e: Exception) { Quiet.note(e); null }
            if (r == null) continue
            if (!seen) { seen = true; step("build शुरू: ${r.url}") }
            if (r.status == "completed") return r
        }
        throw IllegalStateException(if (seen) "build 35 मिनट में पूरा नहीं हुआ" else "GitHub Actions पर build शुरू ही नहीं हुआ - repo में Actions चालू करें")
    }

    /** PackageInstaller: Android खुद "Install करें?" पूछता है - user की हाँ के बिना कुछ नहीं */
    fun install(a: Activity, apk: File) {
        if (!Updater.canInstall(a)) {
            UiLang.toast(a, "पहले DK को \"अनजान ऐप install\" की इजाज़त दें, फिर दोबारा \"Install करें\"", android.widget.Toast.LENGTH_LONG).show()
            Updater.askInstallPermission(a); return
        }
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val installer = a.packageManager.packageInstaller
                    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setSize(apk.length()) }
                    val id = installer.createSession(params)
                    installer.openSession(id).use { s ->
                        try {
                            s.openWrite("app.apk", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out, 64 * 1024) }; s.fsync(out) }
                            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                            val i = Intent(a, InstallReceiver::class.java)
                                .putExtra(InstallReceiver.EXTRA_OK, "ऐप install हो गया").putExtra(InstallReceiver.EXTRA_FAIL, "ऐप install नहीं हुआ")
                            s.commit(PendingIntent.getBroadcast(a, id, i, flags).intentSender)
                        } catch (e: Exception) { s.abandon(); throw e }
                    }
                }
            } catch (e: Exception) {
                Quiet.note(e)
                UiLang.toast(a, "install शुरू नहीं हुआ: ${e.message.orEmpty().take(120)}", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
}
