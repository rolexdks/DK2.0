package com.dk.assistant

/**
 * 2 दिसंबर 2026 (मालिक: "कोई नया ऐप / वेबसाइट GitHub पर बनवाना चाहे"): नया रिपो + शुरुआती ढाँचा (scaffold) + DK सेटअप (CI,
 * devcontainer, Dependabot) - सब code से, AI कॉल नहीं. वेबसाइट = public रिपो + GitHub Pages (फ़्री) पर तुरंत चालू पता.
 * उसके बाद असली काम ("इसमें login page बनाओ") DK की टीम उसी नए रिपो में PR से करती है.
 * JUnit: NewProjectDec2Test
 */
object NewProject {
    private val ASK = Regex("""(?i)(नया|नई|new|create|बनाओ)\s+(github\s+)?(रिपो|repo|repository|प्रोजेक्ट|project)""")
    private val NAME = Regex("""(?i)(?:नाम|name(?:d)?|called)\s*[:=]?\s*["'“]?([A-Za-z0-9][A-Za-z0-9._-]{1,60})""")
    private val AFTER = Regex("""(?i)(?:repo|रिपो|project|प्रोजेक्ट)\s+["'“]?([A-Za-z0-9][A-Za-z0-9._-]{1,60})""")

    data class Ask(val name: String, val kind: ProjectKind.Kind, val public: Boolean)

    /** "नया रिपो my-shop वेबसाइट" / "new repo named todo-app node" - नहीं तो null */
    fun parse(task: String): Ask? {
        if (task.length > 400 || !ASK.containsMatchIn(task)) return null
        val name = (NAME.find(task) ?: AFTER.find(task))?.groupValues?.get(1)?.trimEnd('.', '-')
            ?.takeIf { it.lowercase() !in setOf("named", "name", "for", "with", "and", "में", "का") } ?: return null
        val t = task.lowercase()
        val kind = when {
            Regex("""python|पायथन|flask|django""").containsMatchIn(t) -> ProjectKind.Kind.PYTHON
            Regex("""node|react|javascript|जावास्क्रिप्ट|express|\bjs\b""").containsMatchIn(t) -> ProjectKind.Kind.NODE
            else -> ProjectKind.Kind.WEB
        }
        // वेबसाइट = Pages के लिए public; बाकी private (user ने खुद public कहा तो public)
        val public = kind == ProjectKind.Kind.WEB || Regex("""public|पब्लिक""").containsMatchIn(t)
        return Ask(name, kind, public)
    }

    fun scaffold(a: Ask): Map<String, String> {
        val readme = "# ${a.name}\n\nDK कोडिंग एजेंट से बना (${a.kind.hi}). आगे का काम DK से कहें: \"इसमें … बनाओ\" — हर बदलाव PR से, merge आपकी हाँ से.\n"
        return when (a.kind) {
            ProjectKind.Kind.NODE -> linkedMapOf(
                "README.md" to readme + "\n```\nnpm install\nnpm test\nnpm start\n```\n",
                ".gitignore" to "node_modules/\ndist/\n.env\n",
                "package.json" to "{\n  \"name\": \"${a.name.lowercase()}\",\n  \"version\": \"0.1.0\",\n  \"private\": true,\n  \"main\": \"index.js\",\n" +
                    "  \"scripts\": {\n    \"start\": \"node index.js\",\n    \"test\": \"node --test\"\n  }\n}\n",
                "index.js" to "// ${a.name}: शुरुआती कोड (DK)\nfunction hello(name) {\n  return `नमस्ते, ${'$'}{name}!`;\n}\n\nmodule.exports = { hello };\n\n" +
                    "if (require.main === module) console.log(hello('दुनिया'));\n",
                "test/index.test.js" to "const test = require('node:test');\nconst assert = require('node:assert');\nconst { hello } = require('../index.js');\n\n" +
                    "test('hello', () => {\n  assert.strictEqual(hello('DK'), 'नमस्ते, DK!');\n});\n")
            ProjectKind.Kind.PYTHON -> linkedMapOf(
                "README.md" to readme + "\n```\npip install -r requirements.txt\npython -m pytest -q\npython main.py\n```\n",
                ".gitignore" to "__pycache__/\n.venv/\n*.pyc\n.env\n",
                "requirements.txt" to "pytest\n",
                "main.py" to "\"\"\"${a.name}: शुरुआती कोड (DK)\"\"\"\n\n\ndef hello(name: str) -> str:\n    return f\"नमस्ते, {name}!\"\n\n\nif __name__ == \"__main__\":\n    print(hello(\"दुनिया\"))\n",
                "test_main.py" to "from main import hello\n\n\ndef test_hello():\n    assert hello(\"DK\") == \"नमस्ते, DK!\"\n")
            else -> linkedMapOf(
                "README.md" to readme,
                "index.html" to "<!doctype html>\n<html lang=\"hi\">\n<head>\n  <meta charset=\"utf-8\">\n  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n" +
                    "  <title>${a.name}</title>\n  <link rel=\"stylesheet\" href=\"style.css\">\n</head>\n<body>\n  <main>\n    <h1>${a.name}</h1>\n" +
                    "    <p>यह वेबसाइट DK कोडिंग एजेंट ने बनाई है। आगे क्या बनाना है, DK को बताइए।</p>\n  </main>\n  <script src=\"script.js\"></script>\n</body>\n</html>\n",
                "style.css" to "body { font-family: system-ui, sans-serif; margin: 0; background: #f7f7f8; color: #1d1d1f; }\n" +
                    "main { max-width: 720px; margin: 10vh auto; padding: 24px; }\nh1 { font-size: 2rem; }\n",
                "script.js" to "// ${a.name}: शुरुआती JavaScript (DK)\ndocument.documentElement.dataset.ready = 'yes';\n")
        }
    }

    /** रिपो का नाम GitHub के नियम से (अक्षर/अंक/-/_/.) */
    fun safeName(n: String): String = n.replace(Regex("[^A-Za-z0-9._-]"), "-").trim('-', '.').take(80).ifBlank { "dk-project" }
}
