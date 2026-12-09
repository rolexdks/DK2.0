package com.dk.assistant

import org.json.JSONObject

/**
 * 9 दिसंबर 2026 (मालिक): Live में "हाँ, बॉस की प्रोफ़ाइल पर ले चलो" पर Gemini कोई भी tool चुने (phone_task / social_media_task /
 * web_search / show_page) - बात [CreatorContact] वाली इंस्टाग्राम प्रोफ़ाइल खोलने की हो तो सीधे वही खोलो (ऐप, नहीं तो ब्राउज़र).
 * बाकी हर बात = null (पुराना रास्ता).
 */
internal fun GeminiLive.creatorIntercept(name: String, args: JSONObject): String? {
    if (name !in TOOLS) return null
    val req = listOf("request", "task", "query", "text").joinToString(" ") { args.optString(it) }
    val user = turnUser.trim().ifBlank { lastUserLine.trim() }.lowercase()
    val byTool = req.contains("rolexdks", true) && CreatorContact.wantsOpen(req.lowercase() + " खोलो", 0L, 0L)
    if (!byTool && !CreatorContact.wantsOpen(user, 0L, 0L)) return null
    log("बॉस की इंस्टाग्राम प्रोफ़ाइल: $name से @${CreatorContact.IG_USER} खोल रही हूँ")
    return if (CreatorOpen.open(svc)) "DONE: opened Instagram profile @${CreatorContact.IG_USER} (boss / creator). Say in one short Hindi line that his profile is open and they can message him there."
    else "FAILED: Instagram did not open. Tell them to search @${CreatorContact.IG_USER} on Instagram."
}

private val TOOLS = setOf("phone_task", "social_media_task", "web_search", "show_page", "computer_task", "shop_search")
