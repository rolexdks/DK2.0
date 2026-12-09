package com.dk.assistant

/**
 * 9 दिसंबर 2026 (मालिक): कतार के आख़िर का सार - दाम की तुलना ([PriceCompare]) और Instagram रिप्लाई ([IgReply]) के साथ.
 * इन दोनों के बिना वाली कतार = बिल्कुल पुराना [TaskQueue.report] (कुछ नहीं बदलता).
 * बोलने वाला सार छोटा; हर रिप्लाई का ब्योरा [details] में (मालिक पूछे तभी बताना).
 */
object TaskQueueExtras {

    /**
     * पूरी बात -> कतार के काम. पूरी बात ही दाम की तुलना / Instagram रिप्लाई हो (कोई दूसरा काम नहीं) = पूरी बात से
     * (बीच के "।" / "," से नाम या दुकान न टूटे); कई अलग काम = हर हिस्सा अपने आप ([PriceCompare.expand], [IgReply.expand]).
     */
    fun expandAll(raw: String): List<TaskQueue.Item> {
        val items = TaskQueue.split(raw)
        if (items.isEmpty()) return items
        PriceCompare.parse(raw)?.let { a -> if (items.all { it.domain == "other" || it.domain == TaskQueue.SHOP }) return PriceCompare.items(a) }
        IgReply.count(raw)?.let { n -> if (items.all { it.domain == "other" || it.domain == "instagram" }) return IgReply.items(n) }
        return items.flatMap { PriceCompare.expand(it) }.flatMap { IgReply.expand(it) }
    }

    /** पूरी बात सिर्फ़ दाम की तुलना / Instagram रिप्लाई है (कोई दूसरा काम नहीं)? */
    fun onlyExtra(raw: String): Boolean {
        if (raw.isBlank()) return false
        val l = expandAll(raw)
        return l.isNotEmpty() && l.all { PriceCompare.isShopItem(it) || IgReply.isItem(it) }
    }

    fun report(results: List<TaskQueue.Result>, name: String, stopped: Boolean = false, left: Int = 0): String {
        val ig = results.filter { IgReply.isItem(it.item) }
        val shop = results.filter { PriceCompare.isShopItem(it.item) }
        if (ig.isEmpty() && shop.isEmpty()) return TaskQueue.report(results, name, stopped, left)
        val rest = results.filterNot { IgReply.isItem(it.item) }
        val sb = StringBuilder()
        if (rest.isNotEmpty()) sb.append(TaskQueue.report(rest, name, stopped && ig.isEmpty(), left))
        else sb.append(name.trim().ifBlank { "बॉस" }).append(",")
        PriceCompare.compareLine(shop)?.let { sb.append(" ").append(it) }
        IgReply.summaryLine(ig)?.let { sb.append(" ").append(it) }
        if (stopped && (ig.isNotEmpty() || rest.isEmpty())) sb.append(" आपके कहने पर बाक़ी ${if (left > 0) "$left " else ""}काम रोक दिए।")
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    /** हर Instagram रिप्लाई का ब्योरा (खाली = कोई नहीं) */
    fun details(results: List<TaskQueue.Result>): String =
        results.filter { IgReply.isItem(it.item) }.joinToString(" | ") { r ->
            "कमेंट ${IgReply.number(r.item)}: " + if (r.ok) r.detail.ifBlank { "हो गया" } else "नहीं हो पाया (${r.why.ifBlank { "पूरा नहीं हुआ" }})"
        }

    /** Gemini को: छोटा सार बोलो; ब्योरा सिर्फ़ पूछने पर */
    fun summaryNote(summary: String, details: String): String =
        TaskQueue.summaryNote(summary) + (if (details.isBlank()) "" else
            " DETAILS (do NOT read these out now; use them only if the user later asks what was replied): $details")
}
