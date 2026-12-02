package com.dk.assistant

/**
 * 2 दिसंबर 2026 (मालिक: "बड़ा प्रोजेक्ट - कई काम, हर काम की हालत बैकएंड में, वहीं से आगे"): एक संदेश के कई काम ([TaskSplit])
 * GitHub Issue की checklist में. हर काम की हालत वहीं ("- [x]" = पूरा); user खुद भी ✔ लगा सकता है.
 * अगली बार वही सूची = Issue पढ़कर पूरे काम छोड़ो, सिर्फ़ बाकी AI को (code से, AI कॉल नहीं). JUnit: IssueTasksDec2Test
 */
object IssueTasks {
    private const val MARK = "<!-- dk-tasks:"
    private val CHECK = Regex("""^\s*-\s*\[([ xX])]\s*T(\d{1,2})\b""")

    /** वही काम-सूची = वही key (शब्द/अंतर/विराम चिह्न से फ़र्क नहीं) */
    fun key(list: List<TaskSplit.Item>): String =
        Integer.toHexString(list.joinToString("|") { AnswerCache.norm(it.text) }.hashCode())

    fun marker(key: String) = "$MARK$key -->"

    fun title(list: List<TaskSplit.Item>): String =
        "DK काम: " + list.firstOrNull()?.text.orEmpty().take(60) + if (list.size > 1) " (+${list.size - 1})" else ""

    fun body(list: List<TaskSplit.Item>, key: String, pr: String = ""): String = buildString {
        append("DK कोडिंग एजेंट की काम-सूची (${list.size}). ✔ = पूरा। आप खुद भी ✔ लगा सकते हैं — DK अगली बार उसे छोड़ देगा।\n\n")
        list.forEach { append("- [").append(if (it.status == TaskSplit.DONE) "x" else " ").append("] T${it.no}. ${it.text.take(200)} — ${it.status}\n") }
        if (pr.isNotBlank()) append("\nPR: ").append(pr).append('\n')
        append('\n').append(marker(key)).append('\n')
    }

    /** Issue में ✔ वाले काम */
    fun done(body: String): Set<Int> = body.lines().mapNotNull { l ->
        CHECK.find(l)?.takeIf { it.groupValues[1].equals("x", true) }?.groupValues?.get(2)?.toIntOrNull()
    }.toSet()

    fun isOurs(body: String, key: String) = body.contains(marker(key))

    /** Issue से पूरे हुए काम सूची में */
    fun apply(list: List<TaskSplit.Item>, done: Set<Int>): List<TaskSplit.Item> =
        list.map { if (it.no in done) it.copy(status = TaskSplit.DONE) else it }

    /** AI को सिर्फ़ बाकी काम; पूरे हुए एक लाइन में (दोबारा नहीं) */
    fun forAi(list: List<TaskSplit.Item>): String {
        val left = list.filter { it.status != TaskSplit.DONE }
        val done = list.filter { it.status == TaskSplit.DONE }
        if (done.isEmpty()) return TaskSplit.forAi(list)
        return (if (left.size >= 1) TaskSplit.forAi(left) else "") +
            "ALREADY DONE in an earlier run (GitHub Issue ✔ - do NOT redo): " + done.joinToString { "T${it.no}" } + "\n"
    }
}
