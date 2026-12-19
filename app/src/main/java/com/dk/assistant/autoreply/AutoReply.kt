package com.dk.assistant.autoreply

import android.app.Notification
import android.content.Context
import android.os.Bundle
import com.dk.assistant.BrainManager
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.DKNotifListener
import com.dk.assistant.DKState
import com.dk.assistant.agent.android.WaAutoChat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/**
 * नवंबर 2026 (मालिक): ऑटो रिप्लाई - Android हिस्सा (सेटिंग, फ़ोन में कौन-से मैसेज ऐप हैं, notification आते ही जवाब).
 * फ़ैसले और AI के नियम [AutoReplyCore] में. जवाब notification के "जवाब दें" बटन से जाता है - स्क्रीन नहीं छीनता, कोई ऐप नहीं खुलता,
 * इसलिए DK के बाकी काम (फ़ॉर्म भरना, WhatsApp चैटिंग मोड...) से टकराव नहीं. WhatsApp का "अपने-आप बात" / चैटिंग मोड चालू हो
 * तो WhatsApp वही सँभालता है, यह नहीं (दो जवाब कभी नहीं).
 */
object AutoReply {
    private const val PREFS = "dk_auto_reply"
    private const val K_ON = "on"
    private const val K_STYLE = "style"
    private const val K_SEEN = "seen_apps"
    private const val K_STATUS = "last_status"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gen = HashMap<String, Int>()
    private val chats = HashMap<String, AutoReplyCore.ChatState>()
    /** DK के अपने भेजे जवाब - इन्हें मालिक का ढंग समझकर नहीं सीखना */
    private val dkSent = ArrayDeque<String>()

    private fun sp(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun on(c: Context): Boolean = sp(c).getBoolean(K_ON, false)
    fun setOn(c: Context, v: Boolean) { sp(c).edit().putBoolean(K_ON, v).apply(); DKLog.d("ऑटो रिप्लाई: " + if (v) "चालू" else "बंद") }

    /** हर ऐप का अपना स्विच - शुरू में बंद */
    fun appOn(c: Context, pkg: String): Boolean = sp(c).getBoolean("app_$pkg", false)
    fun setApp(c: Context, pkg: String, v: Boolean) { sp(c).edit().putBoolean("app_$pkg", v).apply() }

    fun installed(c: Context, pkg: String): Boolean = try {
        c.packageManager.getLaunchIntentForPackage(pkg) != null
    } catch (_: Exception) { false }

    /** फ़ोन में जो मैसेज वाले ऐप हैं (जाने-माने + DK ने notification से पहचाने) */
    fun apps(c: Context): List<AutoReplyCore.App> = AutoReplyCore.available({ installed(c, it) }, seen(c), c.packageName)

    fun onCount(c: Context): Int = apps(c).count { appOn(c, it.pkg) }

    private fun seen(c: Context): List<AutoReplyCore.App> = try {
        val a = JSONArray(sp(c).getString(K_SEEN, "[]"))
        (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { AutoReplyCore.App(it.optString("p"), it.optString("n")) } }
    } catch (_: Exception) { emptyList() }

    private fun remember(c: Context, pkg: String) {
        if (AutoReplyCore.known(pkg) != null || seen(c).any { it.pkg == pkg }) return
        val name = try { c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { return }
        val list = (seen(c) + AutoReplyCore.App(pkg, name)).takeLast(30)
        sp(c).edit().putString(K_SEEN, JSONArray().apply { list.forEach { put(JSONObject().put("p", it.pkg).put("n", it.name)) } }.toString()).apply()
    }

    fun style(c: Context): List<String> = try {
        val a = JSONArray(sp(c).getString(K_STYLE, "[]")); (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
    } catch (_: Exception) { emptyList() }

    /** सेटिंग से: मालिक ने खुद अपने जैसे मैसेज लिखे (हर लाइन एक) - लौटाता है कुल नमूने */
    fun addSamples(c: Context, lines: String): Int {
        learn(c, lines.lines().map { it.trim() }.filter { it.isNotEmpty() })
        return style(c).size
    }

    fun clearStyle(c: Context) { sp(c).edit().remove(K_STYLE).apply() }

    private fun learn(c: Context, mine: List<String>) {
        if (mine.isEmpty()) return
        val old = style(c)
        val next = AutoReplyCore.addStyle(old, mine)
        if (next != old) sp(c).edit().putString(K_STYLE, JSONArray(next).toString()).apply()
    }

    /** 13 नवंबर 2026: हर बातचीत का सबसे नया notification (जवाब हमेशा सबसे नए हाल पर, पुराने पर नहीं) */
    private data class Snap(val key: String, val title: String, val msgs: List<AutoReplyCore.In>, val self: String)
    private val latest = HashMap<String, Snap>()
    /** एक बातचीत में एक समय पर एक ही जवाब बनता/जाता है - दो साथ-साथ कभी नहीं (डबल मैसेज की जड़) */
    private val locks = HashMap<String, Mutex>()
    private fun lock(k: String) = synchronized(locks) { locks.getOrPut(k) { Mutex() } }

    /** जिस मैसेज का आख़िरी जवाब दिया - फ़ोन में सहेजा (DK बंद-चालू हो / notification फिर आए तब भी दोबारा जवाब नहीं) */
    private fun answered(c: Context, k: String): String = sp(c).getString("ans_$k", "").orEmpty()
    private fun setAnswered(c: Context, k: String, fp: String) { sp(c).edit().putString("ans_$k", fp).apply() }

    /** 18 दिसंबर 2026: हर चैट की आख़िरी [SmartReply.MAX_HISTORY] बातें फ़ोन में ही (सिर्फ़ इसी फ़ोन में, कहीं भेजी नहीं जातीं) */
    private fun history(c: Context, k: String): List<AutoReplyCore.In> = try {
        val a = JSONArray(sp(c).getString("hist_$k", "[]"))
        (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { AutoReplyCore.In(it.optString("w"), it.optString("t"), it.optLong("a"), it.optBoolean("m")) } }
    } catch (e: Exception) { com.dk.assistant.Quiet.note(e); emptyList() }

    private fun saveHistory(c: Context, k: String, l: List<AutoReplyCore.In>) {
        val a = JSONArray()
        l.takeLast(SmartReply.MAX_HISTORY).forEach { a.put(JSONObject().put("w", it.who).put("t", it.text.take(500)).put("a", it.at).put("m", it.mine)) }
        sp(c).edit().putString("hist_$k", a.toString()).apply()
    }

    /** notification के MessagingStyle मैसेज: भेजने वाला, text, समय */
    fun parse(arr: Array<android.os.Parcelable>?): List<AutoReplyCore.In> = arr.orEmpty().mapNotNull { p ->
        val b = p as? Bundle ?: return@mapNotNull null
        val text = b.getCharSequence("text")?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return@mapNotNull null
        val sender = b.getCharSequence("sender")?.toString()
            ?: (if (android.os.Build.VERSION.SDK_INT >= 28) (b.get("sender_person") as? android.app.Person)?.name?.toString() else null)
        val who = sender.orEmpty().trim()
        AutoReplyCore.In(who, text, b.getLong("time", 0L), who.isEmpty())
    }

    private fun selfName(extras: Bundle): String =
        extras.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME)?.toString()
            ?: (if (android.os.Build.VERSION.SDK_INT >= 28) (extras.get(Notification.EXTRA_MESSAGING_PERSON) as? android.app.Person)?.name?.toString() else null)
            ?: ""

    private fun sentList(): List<String> = synchronized(dkSent) { dkSent.toList() }

    /** DKNotifListener से: नया notification आया (हर बार - बंद हो तो तुरंत लौटता है) */
    fun onPosted(c: Context, nKey: String, pkg: String, title: String, extras: Bundle, canReply: Boolean) {
        try {
            if (pkg == c.packageName) return
            SmartReply.owner = com.dk.assistant.Prefs.userName(c)
            val h = WaAutoChat.history(extras.getParcelableArray(Notification.EXTRA_MESSAGES))
            if (canReply && AutoReplyCore.looksLikeMessenger(h.isNotEmpty(), canReply)) remember(c, pkg)
            val self = selfName(extras)
            val parsed = AutoReplyCore.markMine(parse(extras.getParcelableArray(Notification.EXTRA_MESSAGES)), self, emptyList())
            // ढंग सीखना: मालिक के अपने भेजे मैसेज (बंद हो तब भी - ताकि चालू करते ही उसी ढंग में लिखे). DK के अपने भेजे जवाब नहीं.
            val sentNow = sentList().map { it.trim() }.toHashSet()
            val mine = parsed.filter { it.mine }.map { it.text }.filter { m -> m.trim() !in sentNow }
            learn(c, mine)
            if (!on(c)) return
            val raw = parsed.ifEmpty {
                val t = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
                if (t.isBlank()) emptyList() else listOf(AutoReplyCore.In(title, t.trim(), 0L, false))
            }
            if (raw.isEmpty()) return
            val msgs = AutoReplyCore.markMine(raw, self, sentList())
            val k = AutoReplyCore.chatKey(pkg, title)
            val pending = AutoReplyCore.unanswered(msgs)
            AutoReplyCore.pendingSkip(pending, answered(c, k))?.let { return }
            val last = pending.last()
            val isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)
            // 19 दिसंबर 2026: चैटिंग मोड Live में बॉस से पूछता है - Live बंद = वह कुछ नहीं करता, यहाँ से जवाब ([AutoReplyCore.otherBusy])
            val busy = pkg.startsWith("com.whatsapp") && WaAutoChat.active() &&
                AutoReplyCore.otherBusy(WaAutoChat.sessionActive(), WaAutoChat.chatActive(), com.dk.assistant.DKState.live)
            val st = synchronized(chats) { chats[k]?.copy(lastAnswered = "") }     // वही मैसेज = ऊपर pendingSkip (समय + text) से
            val now = System.currentTimeMillis()
            val app = AutoReplyCore.known(pkg)?.name ?: try { c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
            var wait = AutoReplyCore.SETTLE_MS
            // 18 दिसंबर 2026 (मालिक): इमरजेंसी (अस्पताल / हादसा / इमरजेंसी में पैसे...) = माफ़ी + "मैं DK, असिस्टेंट हूँ, उन्हें कॉल कीजिए"
            val emerg = Emergency.detect(AutoReplyCore.afterAnswered(pending, answered(c, k)).ifEmpty { pending }.map { it.text })
            val d0 = AutoReplyCore.decide(true, appOn(c, pkg), c.packageName, pkg, last.text, false, isGroup, canReply, busy, st, now)
            if (emerg && (d0 !is AutoReplyCore.Decision.Skip || d0.why == "too soon" || d0.why == "hour limit")) {
                synchronized(latest) { latest[k] = Snap(nKey, title, raw, self) }
                synchronized(gen) { gen[k] = (gen[k] ?: 0) + 1 }        // चल रहा आम जवाब न जाए
                scope.launch { lock(k).withLock { emergencyReply(c, k, app) } }
                return
            }
            when (val d = d0) {
                is AutoReplyCore.Decision.Skip -> {
                    // अभी-अभी जवाब दिया था और उन्होंने फिर लिखा = छोड़ना नहीं, थोड़ा रुककर सब का एक ही जवाब
                    if (d.why != "too soon" || st == null) {
                        if (d.why != "app off" && d.why != "group") { status(c, "$app: ${title.take(24)} - जवाब नहीं (${d.why})") }
                        return
                    }
                    wait += (AutoReplyCore.GAP_MS - (now - st.lastAt)).coerceAtLeast(0L)
                }
                AutoReplyCore.Decision.AskOwner -> {
                    setAnswered(c, k, AutoReplyCore.fp(last))       // एक बार बताया - वही बात दोबारा नहीं
                    DKLog.d("ऑटो रिप्लाई ($app): पैसे/OTP जैसी बात - खुद जवाब नहीं, आपको बताया")
                    tell(AutoReplyCore.askNote(app, title, last.text))
                    return
                }
                AutoReplyCore.Decision.Reply -> Unit
            }
            synchronized(latest) { latest[k] = Snap(nKey, title, raw, self) }
            val my = synchronized(gen) { (gen[k] ?: 0).plus(1).also { gen[k] = it } }
            scope.launch {
                delay(wait)          // और मैसेज आ रहे हों तो रुककर एक ही जवाब
                if (synchronized(gen) { gen[k] } != my || !on(c) || !appOn(c, pkg)) return@launch
                // 19 दिसंबर 2026 (जड़ #4): फ़ोन सो रहा हो (स्क्रीन बंद) तो CPU बीच में रुककर AI/भेजना अटकता था - काम के दौरान जगाए रखो
                awake(c) { lock(k).withLock {
                    // सबसे नया हाल दोबारा देखो: बीच में जवाब जा चुका हो (या DK का अपना जवाब आया हो) तो कुछ नहीं
                    val snap = synchronized(latest) { latest[k] } ?: return@withLock
                    val now2 = AutoReplyCore.markMine(snap.msgs, snap.self, sentList())
                    val ans = answered(c, k)
                    val pend = AutoReplyCore.unanswered(now2)
                    if (AutoReplyCore.pendingSkip(pend, ans) != null) return@withLock
                    val fresh = AutoReplyCore.afterAnswered(pend, ans).ifEmpty { pend }
                    // 18 दिसंबर 2026 (मालिक): पूरी चैट (फ़ोन में रखी पुरानी बातें भी) + सामने वाले की भाषा/लिपि + इस व्यक्ति से मालिक का ढंग,
                    // AI पहले समझे (INTENT) फिर जवाब (REPLY) - [SmartReply]
                    val full = AutoReplyCore.markMine(SmartReply.merge(history(c, k), now2), snap.self, sentList())
                    saveHistory(c, k, full)
                    val sys = AutoReplyCore.system(app, style(c)) + "\n" + SmartReply.rules(fresh.map { it.text }, SmartReply.ownerWith(full, sentList()))
                    // 19 दिसंबर 2026 (जड़ #2): पहले AI फेल (key/नेट/सर्वर) = null = "ज़रूरत नहीं" मानकर मैसेज हमेशा के लिए छोड़ दिया जाता था.
                    // अब: पूरी चेन (अपनी key → Live की key → DK सर्वर) दो बार; फिर भी कुछ नहीं = उनकी भाषा में छोटा सादा जवाब ([AutoReplyCore.fallbackText])
                    val prompt = AutoReplyCore.promptAll(snap.title, full, fresh, SmartReply.PROMPT_MAX) + SmartReply.UNDERSTAND
                    var raw: String? = null
                    for (t in 1..AutoReplyCore.AI_TRIES) {
                        raw = try { BrainManager(c).quickText(sys, prompt) } catch (e: kotlinx.coroutines.CancellationException) { throw e
                        } catch (e: Exception) { DKLog.d("ऑटो रिप्लाई ($app): AI गलती - ${e.message?.take(80)}"); null }
                        // मालिक के ढंग वाले नमूने जैसा का तैसा उठा लिया = बात से मेल नहीं; एक बार फिर
                        val r0 = SmartReply.reply(raw).orEmpty()
                        if (t < AutoReplyCore.AI_TRIES && AutoReplyCore.copiedSample(r0, style(c) + SmartReply.ownerWith(full, sentList()))) {
                            DKLog.d("ऑटो रिप्लाई ($app): AI ने पुराना मैसेज दोहराया - फिर से"); raw = null; continue
                        }
                        if (!AutoReplyCore.aiFailed(raw)) break
                        if (t < AutoReplyCore.AI_TRIES) delay(AutoReplyCore.RETRY_MS)
                    }
                    val aiDown = AutoReplyCore.aiFailed(raw)
                    val said = if (aiDown) null else SmartReply.reply(raw)
                    // AI ने समझा कि सच्ची इमरजेंसी है (शब्दों से नहीं पकड़ी गई थी) = माफ़ी वाला जवाब
                    if (Emergency.marked(said)) { emergencyReply(c, k, app); return@withLock }
                    val text = if (aiDown) {
                        val nowF = System.currentTimeMillis()
                        if (!AutoReplyCore.fallbackOk(synchronized(fallbackAt) { fallbackAt[k] } ?: 0L, nowF)) {
                            // अभी-अभी सादा जवाब गया था - रटा जवाब दोबारा नहीं; मैसेज बिना-जवाब रहे, अगले notification पर AI फिर
                            status(c, "$app: ${snap.title.take(24)} - AI नहीं चला (नेट/key/सर्वर), अगले मैसेज पर फिर कोशिश"); return@withLock
                        }
                        synchronized(fallbackAt) { fallbackAt[k] = nowF }
                        DKLog.d("ऑटो रिप्लाई ($app): AI नहीं चला - छोटा सादा जवाब")
                        AutoReplyCore.fallbackText(SmartReply.lang(fresh.map { it.text }), fresh.last().text)
                    } else AutoReplyCore.clean(said)
                    if (text == null || AutoReplyCore.unsafe(text)) {
                        setAnswered(c, k, AutoReplyCore.fp(pend.last()))      // "ok/👍" जैसा - इस पर फिर कोशिश नहीं
                        status(c, "$app: ${snap.title.take(24)} - जवाब की ज़रूरत नहीं लगी")
                        DKLog.d("ऑटो रिप्लाई ($app): जवाब नहीं भेजा (ज़रूरत नहीं / निजी जानकारी)"); return@withLock
                    }
                    if (synchronized(gen) { gen[k] } != my) return@withLock       // बीच में नया मैसेज - अगला काम सब का एक जवाब देगा
                    // वही text अभी-अभी भेजा था? (AI ने दोहराया) - दोबारा नहीं
                    if (now2.lastOrNull { it.mine }?.text?.trim()?.equals(text.trim(), true) == true) { setAnswered(c, k, AutoReplyCore.fp(pend.last())); return@withLock }
                    synchronized(dkSent) { dkSent.addLast(text.trim()); while (dkSent.size > 60) dkSent.removeFirst() }
                    setAnswered(c, k, AutoReplyCore.fp(pend.last()))              // भेजने से पहले - notification तुरंत फिर आए तब भी दूसरा नहीं
                    // 19 दिसंबर 2026 (जड़ #3): मालिक ने फ़ोन से चैट खोली / कुछ भेजा = WhatsApp पुराना notification हटाकर नया बनाता है,
                    // पुराने का "जवाब दें" बेकार ("notification पुराना हो गया") - पहले वहीं रुक जाता था. अब थोड़ा रुककर इस बातचीत का
                    // सबसे नया notification ([latest], फ़ोन पर पड़े notification ताज़ा पढ़कर) और फिर भेजो
                    var err: String? = null
                    for (t in 1..AutoReplyCore.SEND_TRIES) {
                        val key = if (t == 1) snap.key
                            else DKNotifListener.replyKeyFor(pkg, AutoReplyCore.chatName(snap.title)) ?: synchronized(latest) { latest[k]?.key } ?: snap.key
                        err = DKNotifListener.reply(c, key, text)
                        if (!AutoReplyCore.retrySend(err, t)) break
                        DKLog.d("ऑटो रिप्लाई ($app): भेजना नहीं हुआ ($err) - नए notification से फिर")
                        delay(AutoReplyCore.RETRY_MS)
                        DKNotifListener.refresh(c)
                    }
                    if (err == null) {
                        synchronized(chats) { AutoReplyCore.sent(chats.getOrPut(k) { AutoReplyCore.ChatState() }, pend.last().text, System.currentTimeMillis()) }
                        saveHistory(c, k, SmartReply.merge(history(c, k), listOf(AutoReplyCore.In("", text, System.currentTimeMillis(), true))))
                        status(c, "$app: ${snap.title.take(24)} को जवाब भेजा")
                        DKLog.d("ऑटो रिप्लाई ($app): ${snap.title.take(24)} को एक जवाब भेजा")
                        tell(AutoReplyCore.sentNote(app, snap.title, fresh.joinToString(" / ") { it.text }, text))
                    } else {
                        setAnswered(c, k, ans)                                     // नहीं गया - अगली बार फिर कोशिश हो सके
                        synchronized(dkSent) { dkSent.remove(text.trim()) }
                        status(c, "$app: ${snap.title.take(24)} - जवाब नहीं गया ($err)")
                        DKLog.d("ऑटो रिप्लाई ($app): जवाब नहीं गया - $err")
                    }
                } }
            }
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }


    /** आख़िरी इमरजेंसी जवाब कब (हर बातचीत) - वही माफ़ी बार-बार नहीं */
    private val emergAt = HashMap<String, Long>()

    /**
     * 18 दिसंबर 2026 (मालिक): इमरजेंसी पर एक ही जवाब - उनकी भाषा/लिपि में माफ़ी, "मैं DK हूँ, <नाम> का असिस्टेंट, उनकी तरफ़ से बात कर रहा था,
     * वे अभी नहीं हैं, उन्हें एक बार कॉल कर लीजिए". AI न चले / गलत लिखे = [Emergency.fallback]. मालिक को तुरंत ख़बर.
     * [lock] के अंदर बुलाओ.
     */
    private suspend fun emergencyReply(c: Context, k: String, app: String) {
        val snap = synchronized(latest) { latest[k] } ?: return
        val msgs = AutoReplyCore.markMine(snap.msgs, snap.self, sentList())
        val pend = AutoReplyCore.unanswered(msgs)
        if (pend.isEmpty()) return
        val now = System.currentTimeMillis()
        if (!Emergency.again(synchronized(emergAt) { emergAt[k] } ?: 0L, now)) {
            setAnswered(c, k, AutoReplyCore.fp(pend.last()))
            DKLog.d("ऑटो रिप्लाई ($app): इमरजेंसी वाला जवाब अभी-अभी भेजा था - दोबारा नहीं"); return
        }
        val owner = com.dk.assistant.Prefs.userName(c)
        val lang = SmartReply.lang(pend.map { it.text })
        val ai = try {
            AutoReplyCore.clean(BrainManager(c).quickText(Emergency.system(owner, SmartReply.langRule(lang)),
                AutoReplyCore.promptAll(snap.title, msgs, pend, 10)))
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e); null }
        val text = if (Emergency.ok(ai)) ai!! else Emergency.fallback(lang, owner)
        synchronized(dkSent) { dkSent.addLast(text.trim()); while (dkSent.size > 60) dkSent.removeFirst() }
        setAnswered(c, k, AutoReplyCore.fp(pend.last()))
        val err = DKNotifListener.reply(c, snap.key, text)
        if (err == null) {
            synchronized(emergAt) { emergAt[k] = now }
            synchronized(chats) { AutoReplyCore.sent(chats.getOrPut(k) { AutoReplyCore.ChatState() }, pend.last().text, now) }
            saveHistory(c, k, SmartReply.merge(history(c, k), listOf(AutoReplyCore.In("", text, now, true))))
            DKLog.d("ऑटो रिप्लाई ($app): ${snap.title.take(24)} - इमरजेंसी, माफ़ी + कॉल करने को कहा")
            tell(Emergency.note(app, snap.title, pend.joinToString(" / ") { it.text }, text))
        } else {
            setAnswered(c, k, "")
            DKLog.d("ऑटो रिप्लाई ($app): इमरजेंसी जवाब नहीं गया - $err")
        }
    }

    /** इमरजेंसी में न जाने वाले सादा जवाब का समय (हर बातचीत) */
    private val fallbackAt = HashMap<String, Long>()

    /** सेटिंग में दिखे: आख़िरी बार ऑटो रिप्लाई ने क्या किया / क्यों नहीं भेजा (Live बंद हो तब भी पता चले) */
    fun lastStatus(c: Context): String = sp(c).getString(K_STATUS, "").orEmpty()
    private fun status(c: Context, what: String) {
        val t = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
        sp(c).edit().putString(K_STATUS, "$t  $what").apply()
    }

    /** काम चलने तक CPU जागा रहे (ज़्यादा से ज़्यादा 90 सेकंड) */
    private suspend fun awake(c: Context, block: suspend () -> Unit) {
        val wl = try {
            (c.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager)
                .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "DK:autoReply").apply { setReferenceCounted(false); acquire(90_000L) }
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e); null }
        try { block() } finally { try { if (wl?.isHeld == true) wl.release() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) } }
    }

    private fun tell(note: String) {
        if (DKState.live) DKAccessibilityService.instance?.gemLive?.pushNote(note)
    }
}
