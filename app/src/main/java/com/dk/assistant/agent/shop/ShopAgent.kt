package com.dk.assistant.agent.shop

import android.os.Build
import com.dk.assistant.AppLauncher
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.DKState
import com.dk.assistant.Prefs
import com.dk.assistant.ScreenLook
import com.dk.assistant.agent.core.ShopQuery
import com.dk.assistant.agent.hybrid.AgentCursor
import com.dk.assistant.agent.hybrid.HybridAgent
import com.dk.assistant.agent.hybrid.HybridCore
import com.dk.assistant.agent.hybrid.HybridScreen
import com.dk.assistant.agent.learn.LessonCore
import com.dk.assistant.agent.master.ActionLog
import com.dk.assistant.plus.FeatureFlags
import com.dk.assistant.tap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 19 दिसंबर 2026 (मालिक): शॉपिंग / ग्रोसरी / फूड एजेंट - बोलो "Zepto से एक किलो चीनी मँगाओ" / "9 नंबर के Nike के जूते चाहिए" /
 * "वेज पिज़्ज़ा ऑर्डर करो":
 * 1. श्रेणी पहचानो ([ShopCore.category]) 2. फ़ोन के ऐप देखो - कई हों तो आवाज़ में पूछो 3. ऐप में खोज (deep link, न हो तो
 * हाइब्रिड एजेंट search box ढूँढकर टाइप करे) + फ़िल्टर 4. Vision से सबसे ऊपर वाला नतीजा (नाम, दाम, तस्वीर) बोलकर
 * "क्या यह सही है, कार्ट में जोड़ूँ?" 5. "हाँ" = उसी का Add बटन, फिर स्क्रीन से पक्का करके हिंदी में पुष्टि.
 * चेकआउट / भुगतान कभी नहीं. Settings → AI दिमाग → "शॉपिंग एजेंट" (शुरू में बंद). key न हो = false (पुराना रास्ता).
 */
class ShopAgent(
    private val svc: DKAccessibilityService,
    private val say: suspend (String) -> Unit,
    /** सवाल बोलकर जवाब सुनो (लिखकर दिए काम में = null) */
    private val hear: suspend (String) -> String?,
) {
    companion object {
        const val FLAG = FeatureFlags.SHOP_AGENT
        fun enabled(c: android.content.Context): Boolean = FeatureFlags.on(c, FLAG)
        fun wants(goal: String): Boolean = ShopCore.wants(goal)
        /** deep link से ऐप खुलने / नतीजे आने का समय */
        const val OPEN_MS = 3500L
        const val ADD_SETTLE_MS = 1800L
    }

    private val screen = HybridScreen(svc)

    private fun log(kind: String, t: String) {
        DKLog.d("शॉपिंग • $kind: $t")
        try { ActionLog.add(svc, "शॉपिंग $kind", t.take(160)) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    private suspend fun status(t: String) { DKState.hint(t); say(t) }

    private fun installed(pkg: String): Boolean = try { svc.packageManager.getLaunchIntentForPackage(pkg) != null } catch (_: Exception) { false }

    private fun screenText(): String = screen.readTree().nodes
        .mapNotNull { n -> (n.text.ifBlank { n.desc }).takeIf { it.isNotBlank() && !n.password } }.joinToString("\n")

    // 19 दिसंबर 2026 (Self-Reflection): इस बार के कदम + नतीजा (काम के बाद सीख में)
    private val steps = ArrayList<String>()
    private var lastSaid = ""
    private var added = false
    private var usedVision = false

    private suspend fun say2(t: String) { lastSaid = t; status(t) }
    private fun step(t: String) { steps += "${steps.size + 1}. $t" }

    /** true = काम संभाल लिया (चाहे जहाँ रुका, साफ़ बताया); false = पुराना रास्ता */
    suspend fun run(goal: String): Boolean {
        val keys = com.dk.assistant.tools.ToolAgent.keys(svc)
        if (keys.isEmpty()) return false
        val cat = ShopCore.category(goal) ?: return false
        log("शुरू", "${cat.hindi}: $goal")
        steps.clear(); lastSaid = ""; added = false; usedVision = false
        val lessons = com.dk.assistant.agent.learn.AgentLessons.all(svc)

        // ---- 2. ऐप चयन (कई = पूछो; पिछली 2 बार एक ही चुना = वही, बताकर)
        val phone = ShopCore.installedApps(cat) { installed(it) }
        val choice = ShopCore.choose(goal, cat, phone)
        choice.missing?.let { status(ShopCore.missingLine(it)) }
        if (phone.isEmpty()) { status(ShopCore.noAppLine(cat)); return true }
        var pick = ""
        val app = choice.app ?: run {
            val pref = LessonCore.preferredApp(lessons, cat, phone.map { it.id })?.let { id -> phone.firstOrNull { it.id == id } }
            if (pref != null) { status(ShopCore.preferredLine(pref)); pick = cat.name; return@run pref }
            val ans = hear(ShopCore.askLine(cat, phone)) ?: run { status(ShopCore.SAY_VOICE); return true }
            pick = cat.name
            ShopCore.pickAnswer(ans, phone) ?: run { status(ShopCore.SAY_NO_CHOICE); return true }
        }
        try {
            return work(goal, cat, app, keys, lessons)
        } finally {
            // चरण 4: Self-Reflection - क्या चला, कहाँ अटका (फ़ोन पर ही)
            try {
                com.dk.assistant.agent.learn.AgentLessons.reflect(svc, LessonCore.Kind.SHOP, app.id, goal, added, steps.toList(),
                    if (added) "" else lastSaid, usedVision, pick)
            } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
        }
    }

    private suspend fun work(goal: String, cat: ShopCore.Category, app: ShopCore.App, keys: List<String>, lessons: List<LessonCore.Lesson>): Boolean {
        // ---- 3. खोज + फ़िल्टर
        val f = ShopCore.filters(goal)
        val q = ShopCore.query(goal, f, cat)
        val past = LessonCore.block(LessonCore.relevant(lessons, LessonCore.Kind.SHOP, app.id, goal))
        val linkBad = LessonCore.deepLinkBad(lessons, app.id)
        log("खोज", "${app.name}: \"$q\" ${f.forAgent()}" + (if (linkBad) " (सीख: deep link से नतीजे नहीं आते)" else ""))
        status(ShopCore.searchingLine(app, q, f))
        val opened = if (linkBad) AppLauncher.open(svc, app.id) else AppLauncher.shopSearch(svc, app.id, q)
        if (opened.startsWith("ERROR")) { step("OPEN \"${app.id}\" [intent] -> open failed"); say2(ShopCore.SAY_OPEN_FAIL); return true }
        delay(OPEN_MS)
        val deepLinked = !linkBad && opened.contains("app search for")
        step(if (deepLinked) "DEEPLINK \"$q\" [link] -> ok" else "OPEN \"${app.id}\" [intent] -> ok")
        var searched = false
        if (!deepLinked || !f.empty) {
            if (!searchInApp(app, q, f, past)) return false
            searched = true
            if (!lastSearchDone) return true
        }

        // ---- 4. Vision से सबसे ऊपर वाला नतीजा
        status(ShopCore.SAY_READING)
        val (sw, sh) = screen.screenSize()
        var r = readTop(q, f, keys)
        if ((r == null || !r.found) && deepLinked && !searched) {
            // सीख: इस ऐप में deep link से नतीजे नहीं खुले - search box से एक बार और (अगली बार सीधे यही)
            step("DEEPLINK \"$q\" [link] -> not found")
            if (!searchInApp(app, q, f, past)) return false
            if (!lastSearchDone) return true
            r = readTop(q, f, keys)
        }
        if (r == null || !r.found) { log("नतीजा", "नहीं मिला"); step("READ \"$q\" [vision] -> not found"); say2(ShopCore.SAY_NOT_FOUND); return true }
        step("READ \"${r.name.take(30)}\" [vision] -> ok")
        log("नतीजा", "${r.name} | ${r.price} | add@${r.addX},${r.addY}")

        // ---- 5. पूछो, "हाँ" पर ही कार्ट
        val ans = hear(ShopCore.offerLine(r))
        if (ans == null) { say2(ShopCore.SAY_VOICE); return true }
        if (ans.isBlank()) { say2(ShopCore.SAY_NO_ANSWER); return true }
        if (!com.dk.assistant.agent.core.ConfirmGate.isYes(ans)) { log("मना", ans); step("ASK [user] -> said no"); say2(ShopCore.SAY_NO); return true }
        status(ShopCore.SAY_ADDING)
        val before = screenText()
        if (tapAdd(r, sw, sh)) {
            delay(ADD_SETTLE_MS)
            if (ShopQuery.cartAdded(before, screenText())) { added = true; step("ADD [card button] -> ok"); log("कार्ट", r.name); status(ShopCore.addedLine(r.name)); return true }
        }
        step("ADD [card button] -> not found")
        // सीधा Add नहीं चला (प्रोडक्ट पेज / साइज़ चुनना) - हाइब्रिड एजेंट से, भुगतान पर वह खुद रुकता है
        val h2 = HybridAgent(svc, say = { t -> say(t) })
        h2.run(ShopCore.addGoal(app, r.name) + past)
        delay(800)
        val after = screenText()
        added = ShopQuery.cartAdded(before, after) || h2.lastDone
        if (added) { step("ADD [hybrid] -> ok"); log("कार्ट", r.name); status(ShopCore.addedLine(r.name)) }
        else { step("ADD [hybrid] -> failed"); say2(ShopCore.SAY_NOT_SURE) }
        return true
    }

    private var lastSearchDone = false

    /** search box ढूँढो, टाइप करो, फ़िल्टर लगाओ - पर Add / कार्ट खुद नहीं (stopAt). false = AI नहीं चला (पुराना रास्ता) */
    private suspend fun searchInApp(app: ShopCore.App, q: String, f: ShopCore.Filters, past: String): Boolean {
        val h = HybridAgent(svc, say = { t -> say(t) }, stopAt = ShopCore.CART_BUTTON)
        if (!h.run(ShopCore.searchGoal(app, q, f) + past)) return false
        lastSearchDone = h.lastDone
        step("SEARCH \"$q\" [hybrid] -> " + if (h.lastDone) "ok" else "failed")
        return true
    }

    private suspend fun readTop(q: String, f: ShopCore.Filters, keys: List<String>): ShopCore.Result? {
        val text = screenText()
        val jpeg = shot()
        if (jpeg != null) usedVision = true
        val raw = withContext(Dispatchers.IO) { ScreenLook.vision(keys, ShopCore.resultPrompt(q, f, text, jpeg != null), jpeg, svc) }
        return ShopCore.parseResult(raw)
    }

    /** Android 11+ और "स्क्रीन देखना" चालू = JPEG; नहीं तो null (तब सिर्फ़ स्क्रीन के शब्दों से) */
    private suspend fun shot(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !Prefs.screenshot(svc)) return null
        repeat(2) {
            when (val s = screen.screenshot()) {
                is HybridScreen.Shot.Ok -> return s.jpegB64
                is HybridScreen.Shot.Busy -> delay(HybridCore.SHOT_COOLDOWN_MS)
                else -> return null
            }
        }
        return null
    }

    /** उसी नतीजे का Add: tree में Vision वाले बिंदु के पास "ADD" बटन, नहीं तो वही बिंदु (0..1000 -> pixels) */
    private suspend fun tapAdd(r: ShopCore.Result, sw: Int, sh: Int): Boolean {
        val nodes = screen.readTree().nodes
        val p = if (r.hasAdd) ShopCore.scalePoint(r.addX, r.addY, sw, sh) else null
        val adds = nodes.filter { n -> n.clickable && ShopCore.isAddLabel(n.text.ifBlank { n.desc }) }
        val node = if (p != null) adds.minByOrNull { kotlin.math.abs(it.x - p.first) + kotlin.math.abs(it.y - p.second) }
            ?.takeIf { kotlin.math.abs(it.x - p.first) + kotlin.math.abs(it.y - p.second) < sh / 6 }
        else adds.firstOrNull()
        val (x, y) = node?.let { it.x to it.y } ?: p ?: return false
        val cursor = AgentCursor(svc)
        return try {
            cursor.show()
            cursor.moveTo(x, y)
            svc.tap(x.toFloat(), y.toFloat())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("गलती", e.javaClass.simpleName); false
        } finally { cursor.hide() }
    }
}
