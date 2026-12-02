package com.dk.assistant

import org.json.JSONObject

/**
 * 2 दिसंबर 2026 (मालिक: "हर काम के लिए API कॉल ज़रूरी नहीं - जो code से हो सकता है वह code से"):
 * रिपो किस तरह का प्रोजेक्ट है (Android / Gradle / Node / Python / Flutter / सादी वेबसाइट) - सिर्फ़ फ़ाइलों के नाम से, AI के बिना.
 * हर तरह के लिए build/test/lint की तय (allowlist) commands - Codespace runner और DK का CI workflow सिर्फ़ यही चलाते हैं,
 * कोई और command कभी नहीं. जहाँ CI नहीं, वहाँ AI "ड्राई-रन" से पहले यही पक्की जाँच ([staticCheck]).
 * JUnit: ProjectKindDec2Test
 */
object ProjectKind {
    enum class Kind(val hi: String) {
        ANDROID("Android (Gradle)"), GRADLE("Gradle (Java/Kotlin)"), NODE("Node / JavaScript"),
        PYTHON("Python"), FLUTTER("Flutter"), WEB("सादी वेबसाइट (HTML/CSS/JS)"), UNKNOWN("अनजान")
    }

    /** runner / workflow कभी इनके बाहर कुछ नहीं चलाते */
    val ALLOW: Set<String> = setOf(
        "./gradlew :app:testDebugUnitTest", "./gradlew :app:assembleDebug", "./gradlew test", "./gradlew build",
        "npm ci", "npm install", "npm test", "npm run build", "npm run lint",
        "pip install -r requirements.txt", "python -m compileall -q .", "python -m pytest -q",
        "flutter pub get", "flutter analyze", "flutter test",
    )

    fun allowed(cmd: String) = cmd.trim() in ALLOW

    private fun top(p: String) = !p.contains('/')

    fun detect(paths: Collection<String>): Kind {
        val set = paths.map { it.trim().removePrefix("./") }.toSet()
        val gradle = set.any { it == "settings.gradle" || it == "settings.gradle.kts" || it == "build.gradle" || it == "build.gradle.kts" }
        return when {
            gradle && set.any { it.endsWith("AndroidManifest.xml") } -> Kind.ANDROID
            "pubspec.yaml" in set -> Kind.FLUTTER
            gradle -> Kind.GRADLE
            "package.json" in set -> Kind.NODE
            set.any { it == "requirements.txt" || it == "pyproject.toml" || it == "setup.py" } -> Kind.PYTHON
            set.count { it.endsWith(".py") } >= 1 && set.none { it.endsWith(".html") } -> Kind.PYTHON
            set.any { it.endsWith(".html") && (top(it) || it.startsWith("docs/") || it.startsWith("public/")) } -> Kind.WEB
            else -> Kind.UNKNOWN
        }
    }

    /** package.json की scripts के नाम (test / build / lint) */
    fun scripts(packageJson: String?): Set<String> {
        if (packageJson.isNullOrBlank()) return emptySet()
        return try {
            val s = JSONObject(packageJson).optJSONObject("scripts") ?: return emptySet()
            s.keys().asSequence().filter { s.optString(it).isNotBlank() }.toSet()
        } catch (_: Exception) { emptySet() }
    }

    /** इस प्रोजेक्ट पर क्रम से चलने वाली commands (सब [ALLOW] में) */
    fun commands(kind: Kind, paths: Collection<String> = emptyList(), scripts: Set<String> = emptySet()): List<String> {
        val set = paths.toSet()
        return when (kind) {
            Kind.ANDROID -> listOf("./gradlew :app:testDebugUnitTest")
            Kind.GRADLE -> listOf("./gradlew test")
            Kind.NODE -> buildList {
                add(if ("package-lock.json" in set) "npm ci" else "npm install")
                if ("lint" in scripts) add("npm run lint")
                if ("test" in scripts) add("npm test")
                if ("build" in scripts) add("npm run build")
            }
            Kind.PYTHON -> buildList {
                if ("requirements.txt" in set) add("pip install -r requirements.txt")
                add("python -m compileall -q .")
                if (set.any { it.substringAfterLast('/').let { n -> n.startsWith("test_") || n.endsWith("_test.py") } }) add("python -m pytest -q")
            }
            Kind.FLUTTER -> listOf("flutter pub get", "flutter analyze", "flutter test")
            Kind.WEB, Kind.UNKNOWN -> emptyList()
        }
    }

    private val LOCAL_REF = Regex("""(?:src|href)\s*=\s*["']([^"'#?]+)["']""", RegexOption.IGNORE_CASE)

    /**
     * CI न हो तब भी पक्की (बिना AI) जाँच: बदली HTML में जुड़ी लोकल फ़ाइलें (script/css/img) सच में हैं, HTML पूरी है,
     * package.json पढ़ी जा सकती है. @return गलतियाँ (खाली = ठीक)
     */
    fun staticCheck(staged: Map<String, String?>, allPaths: Collection<String>): List<String> {
        val have = allPaths.toSet() + staged.filterValues { it != null }.keys
        val out = mutableListOf<String>()
        staged.forEach { (p, c) ->
            if (c == null) return@forEach
            val low = p.lowercase()
            if (low.endsWith(".html") || low.endsWith(".htm")) {
                val dir = p.substringBeforeLast('/', "")
                LOCAL_REF.findAll(c).map { it.groupValues[1].trim() }
                    .filter { it.isNotBlank() && !it.contains("://") && !it.startsWith("//") && !it.startsWith("data:") && !it.startsWith("mailto:") && !it.startsWith("javascript:") && !it.startsWith("{") }
                    .forEach { ref ->
                        val path = norm(if (ref.startsWith("/")) ref.drop(1) else if (dir.isBlank()) ref else "$dir/$ref")
                        val target = if (path.endsWith("/") || path.isBlank()) path + "index.html" else path
                        if (target !in have && "$target/index.html" !in have) out.add("$p: links to \"$ref\" but that file is not in the repository")
                    }
                if (c.contains("<html", true) && !c.contains("</html>", true)) out.add("$p: <html> is opened but </html> is missing (file looks cut)")
            }
            if (p.substringAfterLast('/') == "package.json") try { JSONObject(c) } catch (e: Exception) { out.add("$p: package.json is not valid JSON (${e.message?.take(80)})") }
        }
        return out.distinct()
    }

    /** a/./b/../c -> a/c */
    fun norm(p: String): String {
        val parts = ArrayDeque<String>()
        for (s in p.split('/')) {
            when (s) {
                "", "." -> Unit
                ".." -> { if (parts.isNotEmpty()) parts.removeAt(parts.size - 1) }
                else -> parts.addLast(s)
            }
        }
        return parts.joinToString("/") + if (p.endsWith("/") && parts.isNotEmpty()) "/" else ""
    }
}
