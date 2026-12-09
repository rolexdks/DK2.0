package com.dk.assistant

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

// GeminiLive का हिस्सा (9 दिसंबर 2026, मालिक): दाम की तुलना ([PriceCompare]) और Instagram रिप्लाई ([IgReply]).
// बात-चीत / आवाज़ का रास्ता नहीं बदलता - सिर्फ़ phone_task / shop_search / web_search के अंदर का काम.

/** एक ही बात पर Gemini ने दो tool (shop_search + web_search) भेजे = एक ही बार शुरू */
internal object PriceGate {
    @Volatile private var lastText = ""
    @Volatile private var lastAt = 0L
    @Synchronized fun fresh(text: String, now: Long = System.currentTimeMillis()): Boolean {
        val t = text.trim().lowercase()
        if (t == lastText && now - lastAt < 20_000) return false
        lastText = t; lastAt = now
        return true
    }
}

/** कतार के काम: दाम-तुलना = हर दुकान अलग; Instagram रिप्लाई = हर कमेंट अलग; बाक़ी वैसे ही ([TaskQueueExtras.expandAll]) */
internal fun GeminiLive.queueExpand(raw: String): List<TaskQueue.Item> {
    val out = TaskQueueExtras.expandAll(raw)
    if (out.any { PriceCompare.isShopItem(it) || IgReply.isItem(it) }) log("कतार: दाम-तुलना / Instagram रिप्लाई - ${out.size} छोटे काम (एक-एक करके)")
    return out
}

/**
 * Gemini ने दाम-तुलना की बात पर shop_search / web_search चुना (phone_task नहीं) = फिर भी आपकी पूरी बात से वही तुलना.
 * आपकी बात में कई अलग काम हों = null (पुराना रास्ता).
 */
internal suspend fun GeminiLive.priceIntercept(name: String, args: JSONObject): String? {
    if (name != "shop_search" && name != "web_search") return null
    val user = turnUser.trim().ifBlank { lastUserLine.trim() }
    if (!TaskQueueExtras.onlyExtra(user)) return null
    val a = PriceCompare.parse(user) ?: return null
    log("दाम-तुलना: Gemini ने $name भेजा - आपकी बात से ${a.shops.joinToString { it.label }} (${if (a.mode == PriceCompare.Mode.WEB) "इंटरनेट से" else "ऐप में एक-एक करके"})")
    if (!PriceGate.fresh(user)) return "QUEUE_OK: this price comparison is already running. Say nothing more - no tool call."
    val items = PriceCompare.items(a)
    if (a.mode == PriceCompare.Mode.WEB) return priceWebNow(items)
    taskQueue?.takeIf { it.running }?.let { return TaskQueue.addedNote(it.add(items)) }
    return startQueue(items)
}

/** वेबसाइट / बैकएंड वाली तुलना: सब दुकानें एक साथ इंटरनेट खोज से (कोई ऐप नहीं खुलता) */
internal suspend fun GeminiLive.priceWebNow(items: List<TaskQueue.Item>): String {
    DKState.set(Mode.THINKING)
    DKState.hint("दाम खोज रही हूँ: " + items.mapNotNull { PriceCompare.shopOf(it)?.label }.joinToString(", "))
    val res = coroutineScope { items.map { async { it to priceShop(it) } }.awaitAll() }
    val results = res.map { (item, r) -> TaskQueue.outcome(r).let { o -> TaskQueue.Result(item, o.ok, o.why, o.detail) } }
    val lines = results.joinToString("; ") { r ->
        "${TaskQueue.label(r.item)}: " + if (r.ok && r.detail.isNotBlank()) r.detail else "दाम नहीं मिला"
    }
    val cmp = PriceCompare.compareLine(results).orEmpty()
    log("दाम-तुलना (इंटरनेट): $lines $cmp")
    return "PRICE_COMPARE (internet search, no app was opened): $lines. $cmp " +
        "Tell the user this in short simple Hindi: each shop's price and which is cheaper by how much. Mention once that these prices are from an internet search " +
        "and the app may show a slightly different live price. Use ONLY these prices - never add or guess any other price."
}

/** कतार का एक दुकान वाला काम: उस ऐप में खोज, स्क्रीन पर दिखा असली दाम पढ़ो (AI नहीं); न पढ़ पाए तो फ़ोन एजेंट */
internal suspend fun GeminiLive.priceShop(item: TaskQueue.Item): String {
    val shop = PriceCompare.shopOf(item) ?: return "FAILED: दुकान नहीं पहचानी Tell"
    val q = item.message.ifBlank { item.text }
    if (PriceCompare.isWeb(item)) return priceWebOne(shop, q)
    val lw = com.dk.assistant.agent.android.LockedWork
    if (lw.locked(svc) && !lw.open(svc)) return "FAILED: फ़ोन लॉक है, ऐप नहीं खुल पाया Tell"
    DKState.set(Mode.WORKING)
    val prev = svc.currentPackage()
    val r = try { svc.perform(JSONObject().put("type", "shop_search").put("app", shop.key).put("query", q)) }
        catch (e: CancellationException) { throw e } catch (e: Exception) { "ERROR ${e.message}" }
    log("दाम-तुलना: ${shop.label} में \"$q\" -> ${r.take(80)}")
    // ऐप फ़ोन में नहीं / नहीं खुला = उसी दुकान का दाम इंटरनेट से (साफ़ बताकर)
    if (r.startsWith("ERROR")) {
        log("दाम-तुलना: ${shop.label} ऐप नहीं खुला - इंटरनेट खोज से")
        return priceWebOne(shop, q)
    }
    repeat(3) {
        try { svc.waitSettle(prev, newApp = true, maxMs = 5000L) } catch (e: CancellationException) { throw e } catch (e: Exception) { Quiet.note(e) }
        val offers = try { com.dk.assistant.agent.master.ShopRules.offers(svc.readScreen().text).map { PriceCompare.Offer(it.title, it.price) } }
            catch (e: Exception) { Quiet.note(e); emptyList() }
        PriceCompare.pick(offers, q)?.let { o ->
            log("दाम-तुलना: ${shop.label} - \"${o.title.take(40)}\" ${PriceCompare.rupee(o.price)} (स्क्रीन से पढ़ा, ${offers.size} नतीजे)")
            return PriceCompare.doneLine(o.title, o.price, web = false)
        }
        delay(1200)
    }
    log("दाम-तुलना: ${shop.label} की स्क्रीन से सही दाम नहीं पढ़ा - फ़ोन एजेंट देखेगा")
    return agentQueued("${shop.label} में \"$q\" का दाम पढ़कर बताओ", TaskQueue.FOCUS_NOTE + "\n" + PriceCompare.agentNote(shop, q), 90_000)
}

/** एक दुकान का दाम इंटरनेट खोज (Tavily -> Exa -> Gemini) से */
internal suspend fun GeminiLive.priceWebOne(shop: PriceCompare.Shop, q: String): String {
    val brain = BrainManager(svc).also { it.fromLive = true }
    val r = withTimeoutOrNull(25_000) {
        try { brain.search(PriceCompare.webQuery(shop, q), deep = false) } catch (e: CancellationException) { throw e } catch (e: Exception) { Quiet.note(e); null }
    }
    val p = r?.text?.let { PriceCompare.priceFor(it, shop) }
    log("दाम-तुलना (इंटरनेट): ${shop.label} \"$q\" -> ${p?.let { PriceCompare.rupee(it) } ?: "दाम नहीं मिला"}")
    return if (p == null) PriceCompare.missLine(true) else PriceCompare.doneLine(q, p, web = true)
}

/** कतार का एक Instagram रिप्लाई (एक कमेंट) */
internal suspend fun GeminiLive.igReplyOne(item: TaskQueue.Item): String {
    val k = IgReply.number(item)
    val done = taskQueue?.results?.toList().orEmpty()
    if (IgReply.noMore(done)) return "DONE: कमेंट नंबर $k नहीं है (कमेंट पहले ही ख़त्म)"
    val lw = com.dk.assistant.agent.android.LockedWork
    if (lw.locked(svc) && !lw.open(svc)) return lw.LOCKED_NOTE
    val who = done.filter { IgReply.isItem(it.item) && it.ok }.mapNotNull { IgReply.who(it.detail) }
    return agentQueued(item.text, IgReply.note(k, who), 120_000)
}

/** फ़ोन एजेंट से एक काम (कतार में - पूरा होने तक रुको), बिना तेज़ रास्ते के */
internal suspend fun GeminiLive.agentQueued(req: String, note: String, waitMs: Long): String {
    val before = DKState.lastReply
    val failBefore = DKState.failedAt
    DKState.set(Mode.WORKING)
    val job = agent.run(req, speak = false, note = note)
    val finished = withTimeoutOrNull(waitMs) { job.join() } != null
    if (!finished) job.cancel()
    if (finished) ShowPage.appNow(svc)
    val reply = DKState.lastReply.takeIf { it != before && it.isNotBlank() }
    return LiveFast.agentResult(finished, reply, failed = finished && DKState.failedAt != failBefore)
}
