package com.dk.assistant

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 2 दिसंबर 2026 (मालिक: "कोई दूसरा अपना रिपो कनेक्ट करे तो भी DK Codespace / GitHub Actions से असली build-test चलाए"):
 * किसी भी रिपो में एक बार का DK सेटअप PR - सारी फ़ाइलें code से बनती हैं (AI कॉल नहीं):
 *  - .devcontainer/ (devcontainer.json + dk-runner.sh + dk-runner-start.sh) - Codespace sandbox वाला runner
 *  - .github/workflows/dk-check.yml - हर PR पर तय build/test commands (cache के साथ)
 *  - .github/dependabot.yml - पुरानी libraries/actions के update PR खुद GitHub बनाता है
 *  - .github/workflows/dk-codeql.yml - public रिपो पर GitHub की सुरक्षा जाँच (JS/TS, Python)
 * मौजूदा फ़ाइल कभी नहीं बदलती (सिर्फ़ जो नहीं है वही जुड़ती है). merge सिर्फ़ user करता है.
 * JUnit: RepoSetupDec2Test
 */
object RepoSetup {
    const val DEVC = ".devcontainer/devcontainer.json"
    const val RUNNER = ".devcontainer/dk-runner.sh"
    const val START = ".devcontainer/dk-runner-start.sh"
    const val CHECK = ".github/workflows/dk-check.yml"
    const val DEPENDABOT = ".github/dependabot.yml"
    const val CODEQL = ".github/workflows/dk-codeql.yml"

    /** रिपो की फ़ाइल -> app के assets में उसका साँचा */
    val ASSETS = linkedMapOf(DEVC to "dk_setup/devcontainer.json", RUNNER to "dk_setup/dk-runner.sh",
        START to "dk_setup/dk-runner-start.sh", CHECK to "dk_setup/dk-check.yml")

    private val ASK = Regex("""(?i)(रिपो|repo|repository|रिपॉज़िटरी)\s*(का|की|को)?\s*(dk\s*)?(सेटअप|setup|set\s*up)|(dk|डीके)\s*(सेटअप|setup)|(setup|set\s*up|सेटअप)\s+(the\s+|my\s+)?(repo|रिपो)""")

    /** user ने साफ़ कहा "रिपो सेटअप करो" / "setup repo" / "DK setup" */
    fun asks(task: String): Boolean = ASK.containsMatchIn(task) && task.length < 300

    fun dependabot(kind: ProjectKind.Kind): String {
        val eco = when (kind) {
            ProjectKind.Kind.ANDROID, ProjectKind.Kind.GRADLE -> "gradle"
            ProjectKind.Kind.NODE -> "npm"
            ProjectKind.Kind.PYTHON -> "pip"
            ProjectKind.Kind.FLUTTER -> "pub"
            else -> ""
        }
        return buildString {
            append("# DK सेटअप (2 दिसंबर 2026): पुरानी libraries / GitHub actions के update PR खुद GitHub बनाता है (हफ़्ते में एक बार)\n")
            append("version: 2\nupdates:\n")
            append("  - package-ecosystem: github-actions\n    directory: /\n    schedule:\n      interval: weekly\n")
            if (eco.isNotEmpty()) append("  - package-ecosystem: $eco\n    directory: /\n    schedule:\n      interval: weekly\n    open-pull-requests-limit: 5\n")
        }
    }

    /** CodeQL बिना build वाली भाषाओं पर ही (public रिपो पर फ़्री); बाकी = null */
    fun codeql(kind: ProjectKind.Kind): String? {
        val lang = when (kind) {
            ProjectKind.Kind.NODE, ProjectKind.Kind.WEB -> "javascript-typescript"
            ProjectKind.Kind.PYTHON -> "python"
            else -> return null
        }
        return "# DK सेटअप (2 दिसंबर 2026): GitHub की सुरक्षा जाँच (CodeQL) - public रिपो पर फ़्री\n" +
            "name: DK CodeQL\non:\n  pull_request:\n  schedule:\n    - cron: '0 3 * * 1'\npermissions:\n  contents: read\n  security-events: write\n" +
            "jobs:\n  analyze:\n    runs-on: ubuntu-latest\n    steps:\n      - uses: actions/checkout@v4\n" +
            "      - uses: github/codeql-action/init@v3\n        with:\n          languages: $lang\n          build-mode: none\n" +
            "      - uses: github/codeql-action/analyze@v3\n"
    }

    /**
     * जो फ़ाइलें जोड़नी हैं (मौजूदा कभी नहीं). template = assets पढ़ने वाला (JUnit में नकली).
     * रिपो में पहले से कोई devcontainer हो तो DK वाला नहीं (user का अपना नहीं टूटे).
     */
    fun files(kind: ProjectKind.Kind, existing: Set<String>, public: Boolean, template: (String) -> String?): Map<String, String> {
        val out = linkedMapOf<String, String>()
        val hasDevc = existing.any { it.startsWith(".devcontainer/") && it.endsWith("devcontainer.json") }
        if (!hasDevc) for (p in listOf(DEVC, RUNNER, START)) if (p !in existing) template(ASSETS.getValue(p))?.let { out[p] = it }
        if (CHECK !in existing) template(ASSETS.getValue(CHECK))?.let { out[CHECK] = it }
        if (DEPENDABOT !in existing && ".github/dependabot.yaml" !in existing) out[DEPENDABOT] = dependabot(kind)
        if (public && CODEQL !in existing) codeql(kind)?.let { out[CODEQL] = it }
        return out
    }

    fun branch(now: Date = Date()) = "feature/dk-setup-" + SimpleDateFormat("MMdd-HHmm", Locale.US).format(now)

    fun prBody(kind: ProjectKind.Kind, files: Collection<String>): String = buildString {
        append("DK कोडिंग एजेंट का एक बार का सेटअप (प्रोजेक्ट: ${kind.hi}). सारी फ़ाइलें code से बनी हैं, कोई मौजूदा फ़ाइल नहीं बदली।\n\n")
        files.forEach { append("- `").append(it).append("` — ").append(why(it)).append('\n') }
        append("\nतय commands (इनके अलावा कुछ नहीं चलता): ")
        append(ProjectKind.commands(kind).joinToString(" → ").ifBlank { "HTML की लोकल फ़ाइलें जाँचना" })
        append("\n\nMerge के बाद DK हर काम में असली build/test चलाएगा (AI ड्राई-रन नहीं).")
    }

    private fun why(p: String) = when (p) {
        DEVC, START -> "Codespace sandbox (DK फ़ोन से चालू/बंद करता है)"
        RUNNER -> "Codespace के अंदर DK runner — सिर्फ़ तय build/test commands"
        CHECK -> "हर PR पर build + tests (cache के साथ)"
        DEPENDABOT -> "पुरानी libraries/actions के update PR"
        CODEQL -> "सुरक्षा जाँच (CodeQL)"
        else -> ""
    }

    /** GitHub की गलती -> हिंदी हल (workflow फ़ाइल के लिए token में Workflows की इजाज़त अलग से चाहिए) */
    fun advice(code: Int, msg: String): String = when {
        msg.contains("workflow", true) || code == 403 || code == 404 ->
            "token में workflow फ़ाइल लिखने की इजाज़त नहीं — classic token: \"workflow\" scope; fine-grained: Workflows: Read and write दें"
        code == 401 -> "GitHub token गलत/expire"
        else -> "GitHub ने मना किया ($code): ${msg.take(120)}"
    }
}
