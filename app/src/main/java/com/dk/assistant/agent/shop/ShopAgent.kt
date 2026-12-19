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

    /** true = काम संभाल लिया (चाहे जहाँ रुका, साफ़ बताया); false = पुराना रास्ता */
    suspend fun run(goal: String): Boolean {
        val keys = com.dk.assistant.tools.ToolAgent.keys(svc)
        if (keys.isEmpty()) return false
        val cat = ShopCore.category(goal) ?: return false
        log("शुरू", "${cat.hindi}: $goal")

        // ---- 2. ऐप चयन
        val phone = ShopCore.installedApps(cat) { installed(it) }
        val choice = ShopCore.choose(goal, cat, phone)
        choice.missing?.let { status(ShopCore.missingLine(it)) }
        if (phone.isEmpty()) { status(ShopCore.noAppLine(cat)); return true }
        val app = choice.app ?: run {
            val ans = hear(ShopCore.askLine(cat, phone)) ?: run { status(ShopCore.SAY_VOICE); return true }
            ShopCore.pickAnswer(ans, phone) ?: run { status(ShopCore.SAY_NO_CHOICE); return true }
        }

        // ---- 3. खोज + फ़िल्टर
        val f = ShopCore.filters(goal)
        val q = ShopCore.query(goal, f, cat)
        log("खोज", "${app.name}: \"$q\" ${f.forAgent()}")
        status(ShopCore.searchingLine(app, q, f))
        val opened = AppLauncher.shopSearch(svc, app.id, q)
        if (opened.startsWith("ERROR")) { status(ShopCore.SAY_OPEN_FAIL); return true }
        delay(OPEN_MS)
        val deepLinked = opened.contains("app search for")
        if (!deepLinked || !f.empty) {
            // search box ढूँढो, टाइप करो, फ़िल्टर लगाओ - पर Add / कार्ट खुद नहीं (stopAt)
            val h = HybridAgent(svc, say = { t -> say(t) }, stopAt = ShopCore.CART_BUTTON)
            if (!h.run(ShopCore.searchGoal(app, q, f))) return false
            if (!h.lastDone) return true    // हाइब्रिड एजेंट ने बता दिया कहाँ रुका (भुगतान / 10 कदम / बटन नहीं मिला)
        }

        // ---- 4. Vision से सबसे ऊपर वाला नतीजा
        status(ShopCore.SAY_READING)
        val (sw, sh) = screen.screenSize()
        val text = screenText()
        val jpeg = shot()
        val raw = withContext(Dispatchers.IO) { ScreenLook.vision(keys, ShopCore.resultPrompt(q, f, text, jpeg != null), jpeg, svc) }
        val r = ShopCore.parseResult(raw)
        if (r == null || !r.found) { log("नतीजा", "नहीं मिला"); status(ShopCore.SAY_NOT_FOUND); return true }
        log("नतीजा", "${r.name} | ${r.price} | add@${r.addX},${r.addY}")

        // ---- 5. पूछो, "हाँ" पर ही कार्ट
        val ans = hear(ShopCore.offerLine(r))
        if (ans == null) { status(ShopCore.SAY_VOICE); return true }
        if (ans.isBlank()) { status(ShopCore.SAY_NO_ANSWER); return true }
        if (!com.dk.assistant.agent.core.ConfirmGate.isYes(ans)) { log("मना", ans); status(ShopCore.SAY_NO); return true }
        status(ShopCore.SAY_ADDING)
        val before = screenText()
        if (tapAdd(r, sw, sh)) {
            delay(ADD_SETTLE_MS)
            if (ShopQuery.cartAdded(before, screenText())) { log("कार्ट", r.name); status(ShopCore.addedLine(r.name)); return true }
        }
        // सीधा Add नहीं चला (प्रोडक्ट पेज / साइज़ चुनना) - हाइब्रिड एजेंट से, भुगतान पर वह खुद रुकता है
        val h2 = HybridAgent(svc, say = { t -> say(t) })
        h2.run(ShopCore.addGoal(app, r.name))
        delay(800)
        val after = screenText()
        if (ShopQuery.cartAdded(before, after)) { log("कार्ट", r.name); status(ShopCore.addedLine(r.name)) }
        else if (h2.lastDone) status(ShopCore.addedLine(r.name))
        else status(ShopCore.SAY_NOT_SURE)
        return true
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
