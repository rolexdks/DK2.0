package com.dk.assistant

/**
 * 14 नवंबर 2026 (मालिक): "कोडिंग एजेंट को कोई काम दूँ तो पहले मेरी बात अच्छे से समझे, तुरंत मुझे बताए कि क्या समझा,
 * फिर popup / बटन से मेरी हाँ (या बदलाव) के बाद ही आगे का काम करे. पहले PR जाँच दिखाकर छोड़ न दे."
 * pure - JVM test से जाँचा ([CoderConfirmTest]).
 */
object CoderConfirm {
    /**
     * हाँ पूछे बिना काम शुरू?
     * 2 दिसंबर 2026 (मालिक ने नियम बदला: "अनुमति नहीं माँगना - एजेंट बदलाव खुद लागू करे और बिना रुके आगे बढ़े।
     * सिर्फ़ PR मर्ज करने की मंज़ूरी मुझसे माँगे, और कहीं नहीं"): काम साफ़ है = तुरंत शुरू (main फिर भी अछूता -
     * नई branch + PR, merge सिर्फ़ मालिक की हाँ से). सिर्फ़ जब समझ में सच में सवाल हो (क्या करना है साफ़ नहीं) तब
     * वह सवाल चैट में पूछा जाता है - यह मंज़ूरी नहीं, जवाब है.
     */
    @Suppress("UNUSED_PARAMETER")
    fun autoStart(solo: Boolean, needsAnswer: Boolean): Boolean = !needsAnswer

    /**
     * 21 दिसंबर 2026 (मालिक: "सीधे काम बोलूँ तो सीधे काम करे. सवाल पूछूँ / 'PR जाँचो, क्या चल रहा है क्या नहीं' बोलूँ तो
     * पहले जाँचकर step-by-step समझाए, फिर मेरी हाँ पर ही काम करे"): [askFirst] = जाँच/सवाल वाली बात - समझ दिखाकर हाँ का इंतज़ार.
     */
    fun autoStart(solo: Boolean, needsAnswer: Boolean, task: String): Boolean = autoStart(solo, needsAnswer) && !askFirst(task)

    /** सीधा काम करने वाले शब्द (ठीक करो, बनाओ, जोड़ो…) - ये हों तो काम तुरंत */
    private val DO = listOf("ठीक करो", "ठीक कर दो", "ठीक कर", "सही करो", "सही कर दो", "फिक्स करो", "फिक्स कर", "fix ", "fix karo",
        "बनाओ", "बना दो", "जोड़ो", "जोड़ दो", "हटाओ", "हटा दो", "बदलो", "बदल दो", "लगाओ", "लगा दो", "डालो", "डाल दो", "सुधारो", "सुधार दो",
        "add ", "create ", "implement", "remove ", "delete ", "replace ", "karo ", "kar do")
    /** जाँच / सवाल / समझाने वाले शब्द */
    private val LOOK = listOf("जाँच", "जांच", "चेक", "check", "review", "रिव्यू", "देखो", "देख कर बताओ", "देखकर बताओ", "बताओ", "बताइए",
        "समझाओ", "समझा दो", "explain", "क्यों", "why", "क्या दिक्कत", "क्या प्रॉब्लम", "क्या समस्या", "कैसे काम", "analyse", "analyze", "inspect")

    /** pure: जाँच/सवाल वाली बात और सीधा काम करने को नहीं कहा = पहले समझाओ, हाँ का इंतज़ार */
    fun askFirst(task: String): Boolean {
        val t = " " + task.lowercase() + " "
        val look = LOOK.any { t.contains(it) } || task.trim().endsWith("?")
        if (!look) return false
        // "देखो और ठीक करो" = सीधा काम. पर "ठीक करना है क्या? बताओ" जैसी सिर्फ़ पूछ - हाँ का इंतज़ार
        val doIt = DO.any { t.contains(it) } && !Regex("(क्या|kya)\\s*(ठीक|fix|बदल|हटा)").containsMatchIn(t)
        return !doIt
    }

    /** popup का शीर्षक / संदेश - समझ में सवाल हों तो सवाल वाला */
    fun title(needsAnswer: Boolean): String = if (needsAnswer) "❓ काम से पहले एक बात साफ़ कीजिए" else "✍ मैंने आपकी बात ऐसे समझी"

    fun message(understood: String, brief: String, wants: List<String>, questions: List<String>): String = buildString {
        append(understood.ifBlank { brief }.trim().take(700))
        if (wants.isNotEmpty()) append("\n\nआप ये चाहते हैं:\n").append(wants.take(6).mapIndexed { i, x -> "${i + 1}. ${x.take(160)}" }.joinToString("\n"))
        if (questions.isNotEmpty()) append("\n\n❓ ").append(questions.first().take(300))
        else append("\n\nसही है तो \"हाँ\" दबाइए - तभी काम शुरू होगा।")
    }

    /** तुरंत शुरू होने वाले काम की समझ: पूरा step-by-step (आख़िरी "हाँ लिखें" वाली लाइन के बिना). खाली हो तो छोटी समझ */
    fun startNote(full: String, short: String): String {
        val body = full.substringBefore("\nक्या मैंने सही समझा?").trim()
        return (if (body.length > 20) body else short.trim()).take(2500)
    }
}
