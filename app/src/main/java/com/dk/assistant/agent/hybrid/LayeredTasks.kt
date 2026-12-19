package com.dk.assistant.agent.hybrid

import com.dk.assistant.TaskQueue

/**
 * 19 दिसंबर 2026 (मालिक: Task Decomposition + Strict Layered Sorting + Sequential Execution) - बिना Live वाले रास्ते के लिए.
 *
 * एक साँस में बोले गए कई काम -> अलग-अलग काम ([TaskQueue.split]; एक ही ऐप का सिलसिला एक ही काम रहता है) ->
 * परतों का क्रम ([TaskQueue.plan] / [TaskQueue.layer]):
 *  1 तुरंत सिस्टम (बैटरी, अलार्म, टाइमर, सेटिंग्स) -> 2 पीछे वाला ऐप-काम (WhatsApp भेजना, Maps नेविगेशन)
 *  -> 3 सामने वाला ऐप-काम -> 4 गाना / वीडियो (YouTube) सबसे आख़िर, ताकि वह चलता रहे और बाक़ी काम पहले पूरे हों.
 * मालिक ने "इसी क्रम में" कहा = बोला गया क्रम. pure (JVM test).
 */
object LayeredTasks {

    /** Hinglish हुक्म ("alarm lagao, phir whatsapp karo") */
    private val HINGLISH = Regex("\\b(karo|kar\\s+do|kholo|lagao|chalao|bajao|bhejo|batao|dikhao|band\\s+karo|on\\s+karo)\\b", RegexOption.IGNORE_CASE)

    /** कम से कम 2 अलग काम हों तो परतों वाला क्रम; नहीं = null (पुराना रास्ता) */
    fun plan(goal: String): List<TaskQueue.Item>? {
        val g = goal.trim()
        if (g.length < 8 || !(TaskQueue.isCommand(g) || HINGLISH.containsMatchIn(g))) return null
        val items = TaskQueue.split(g)
        if (items.size < 2) return null
        return TaskQueue.plan(items, g)
    }

    fun startLine(n: Int): String = "ठीक है, $n काम हैं। मैं इन्हें सही क्रम में एक-एक करके कर रहा हूँ।"
}
