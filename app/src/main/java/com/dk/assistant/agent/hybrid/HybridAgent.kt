package com.dk.assistant.agent.hybrid

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.DKState
import com.dk.assistant.Prefs
import com.dk.assistant.ScreenLook
import com.dk.assistant.agent.master.ActionLog
import com.dk.assistant.plus.FeatureFlags
import com.dk.assistant.swipe
import com.dk.assistant.tap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * 19 दिसंबर 2026 (मालिक: MASTER PROMPT, मॉड्यूल 3-5): हाइब्रिड ऑटोनोमस एजेंट (UI tree + Vision) + तैरता cursor + हिंदी आवाज़.
 *
 * सिर्फ़ तब चलता है जब Settings → AI दिमाग → "हाइब्रिड एजेंट" चालू हो ([enabled], शुरू में बंद) और बात [IntentRouter.Kind.APP_AUTOMATION] हो.
 * हर कदम: UI tree पढ़ो -> Gemini से एक JSON कदम -> (tree खाली / बटन tree में नहीं / NEED_VISION) screenshot देखकर 0..1000 -> pixels ->
 * cursor वहाँ तक -> dispatchGesture टैप / ACTION_SET_TEXT / swipe -> 1.7 सेकंड रुककर फिर से. ज़्यादा से ज़्यादा 10 कदम.
 * भुगतान / UPI PIN / OTP / अंतिम "Pay" पर कभी खुद नहीं - रुककर मालिक को सौंपो.
 * key न हो / पहला AI जवाब ही न मिले = false -> AgentRunner का पुराना loop वैसा ही चलता है.
 */
class HybridAgent(
    private val svc: DKAccessibilityService,
    /** 19 दिसंबर 2026 (शॉपिंग एजेंट): इस नाम वाले बटन (जैसे "Add to cart") को खुद मत दबाओ - वहीं रुककर true. null = पहले जैसा */
    private val stopAt: Regex? = null,
    // (say आख़िर में ही - पुराना `HybridAgent(svc) { ... }` वैसा ही चले)
    private val say: suspend (String) -> Unit,
) {
    companion object {
        const val FLAG = FeatureFlags.HYBRID_AGENT
        fun enabled(c: Context): Boolean = FeatureFlags.on(c, FLAG)
        /** 4 सेकंड से ज़्यादा लगे तो "थोड़ा इंतज़ार करें" */
        const val SLOW_MS = 4000L
    }

    private val screen = HybridScreen(svc)
    private val cursor = AgentCursor(svc)
    private val history = ArrayList<String>()
    private var lastSaid = ""
    private var patienceSaid = false
    private val tries = HybridCore.Tries()

    /** आख़िरी run: AI ने DONE कहा (काम सच में पूरा) या [stopAt] वाले बटन तक पहुँचा */
    var lastDone = false
        private set

    // 19 दिसंबर 2026 (Self-Reflection): इस ऐप की पिछली सीख (पहली स्क्रीन पर पढ़ी) + इस बार की
    private var past: String? = null
    private var visionFirst = false
    private var appPkg = ""
    private var usedVision = false

    private fun log(kind: String, t: String) {
        DKLog.d("हाइब्रिड • $kind: $t")
        try { ActionLog.add(svc, "हाइब्रिड $kind", com.dk.assistant.agent.core.AppAgent.mask(t)) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    private suspend fun status(t: String) {
        val s = t.trim()
        if (s.isEmpty() || s == lastSaid) return
        lastSaid = s
        DKState.hint(s)
        say(s)
    }

    private suspend fun patience() {
        if (patienceSaid) return
        patienceSaid = true
        status(HybridCore.SAY_PATIENCE)
    }

    private suspend fun ask(prompt: String, jpeg: String?): String? {
        val keys = com.dk.assistant.tools.ToolAgent.keys(svc)
        if (keys.isEmpty()) return null
        val t0 = System.currentTimeMillis()
        val r = withContext(Dispatchers.IO) { ScreenLook.vision(keys, HybridCore.SYSTEM + "\n\n" + prompt, jpeg, svc) }
        if (System.currentTimeMillis() - t0 > SLOW_MS) patience()
        return r
    }

    /** true = काम संभाल लिया (हो गया / साफ़ बताया कहाँ रुका); false = पुराना रास्ता चलाओ */
    suspend fun run(goal: String): Boolean {
        if (com.dk.assistant.tools.ToolAgent.keys(svc).isEmpty()) return false
        log("शुरू", goal)
        lastDone = false
        past = null; visionFirst = false; appPkg = ""; usedVision = false
        val (sw, sh) = screen.screenSize()
        var firstReply = true
        try {
            cursor.show()
            status(HybridCore.SAY_START)
            var step = 0
            while (step < HybridCore.MAX_STEPS) {
                step++
                coroutineContext.ensureActive()
                val tree = screen.readTree()
                // पैसे / PIN / OTP वाली स्क्रीन = मालिक को सौंपो
                if (HybridCore.paymentScreen(tree.nodes)) { log("रुका", "भुगतान / PIN स्क्रीन"); status(HybridCore.SAY_PAY); return true }
                // चरण 1 + 5: इस ऐप की पिछली सीख (सफल तरीका पहले; बार-बार Vision लगा = सीधे Vision)
                if (past == null && tree.pkg.isNotBlank() && tree.pkg != svc.packageName) {
                    appPkg = tree.pkg
                    past = com.dk.assistant.agent.learn.AgentLessons.block(svc, com.dk.assistant.agent.learn.LessonCore.Kind.APP, appPkg, goal)
                    visionFirst = com.dk.assistant.agent.learn.AgentLessons.visionFirst(svc, com.dk.assistant.agent.learn.LessonCore.Kind.APP, appPkg)
                    if (past.orEmpty().isNotBlank()) log("सीख", "पिछले अनुभव से: $appPkg")
                }
                val goalP = goal + past.orEmpty()

                // ---- Step 1: UI tree पहले (तेज़)
                var action: HybridCore.Action? = null
                var how = "tree"
                var lookFor: String? = null
                if (HybridCore.treeUsable(tree.nodes) && !(visionFirst && step == 1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Prefs.screenshot(svc))) {
                    val p = HybridCore.treePrompt(goalP, tree.pkg, HybridCore.treeJson(tree.nodes), history, sw, sh)
                    val raw = ask(p, null)
                    if (raw == null && firstReply) { log("AI नहीं", "पुराना एजेंट चलेगा"); return false }
                    firstReply = false
                    val got = HybridCore.parseAction(raw)
                    action = got
                    if (got != null && got.act == HybridCore.Act.NEED_VISION) { lookFor = got.text; action = null }
                    // CLICK का बिंदु tree की किसी चीज़ पर नहीं = मॉडल ने अंदाज़ा लगाया -> screenshot से पक्का
                    else if (got != null && got.act == HybridCore.Act.CLICK && (!HybridCore.inside(got, sw, sh) || HybridCore.nearNode(got, tree.nodes) == null)) {
                        lookFor = got.text ?: got.statusHindi; action = null
                    }
                }

                // ---- Step 2: Vision (tree खाली / बटन नहीं मिला / NEED_VISION)
                if (action == null) {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) { status(HybridCore.SAY_OLD_ANDROID); return true }
                    if (!Prefs.screenshot(svc)) { status(HybridCore.SAY_SHOT_OFF); return true }
                    patience()
                    how = "vision"
                    usedVision = true
                    when (val shot = screen.screenshot()) {
                        is HybridScreen.Shot.Secure -> { log("रुका", "FLAG_SECURE / काली स्क्रीन"); status(HybridCore.SAY_SECURE); return true }
                        is HybridScreen.Shot.Ok -> {
                            val text = tree.nodes.mapNotNull { n -> (n.text.ifBlank { n.desc }).takeIf { it.isNotBlank() && !n.password } }.take(60).joinToString(" | ")
                            val raw = ask(HybridCore.visionPrompt(goalP, history, lookFor, text), shot.jpegB64)
                            if (raw == null && firstReply) { log("AI नहीं", "पुराना एजेंट चलेगा"); return false }
                            firstReply = false
                            // ज़रूरी: 0..1000 -> असली pixels
                            action = HybridCore.parseAction(raw)?.let { HybridCore.scale(it, sw, sh) }
                        }
                        else -> { log("रुका", "screenshot नहीं बना"); status(HybridCore.SAY_NOT_FOUND); return true }
                    }
                }
                if (action == null) {
                    history += "$step. (no valid action from model)"
                    if (step >= 2 && history.takeLast(2).all { it.contains("no valid action") }) { status(HybridCore.SAY_NO_AI); return true }
                    continue
                }
                val a: HybridCore.Action = action
                log("कदम $step", "${a.act} ${if (a.hasPoint) "@${a.x},${a.y}" else ""} [$how] ${a.statusHindi}")

                when (a.act) {
                    HybridCore.Act.DONE -> { lastDone = true; status(a.statusHindi.ifBlank { HybridCore.SAY_DONE }); return true }
                    HybridCore.Act.TAKEOVER -> { status(a.statusHindi.ifBlank { HybridCore.SAY_PAY }); return true }
                    HybridCore.Act.NEED_VISION -> { history += HybridCore.historyLine(step, a, how, "vision gave no element"); status(HybridCore.SAY_NOT_FOUND); return true }
                    else -> {}
                }
                // भुगतान वाला बटन - दबाने से पहले रुको
                if (a.act == HybridCore.Act.CLICK) {
                    val label = HybridCore.nearNode(a, tree.nodes, 40)?.let { it.text.ifBlank { it.desc } }.orEmpty()
                    if (HybridCore.payButton(label) || HybridCore.payButton(a.text.orEmpty())) { log("रुका", "भुगतान बटन: $label"); status(HybridCore.SAY_PAY); return true }
                    val stop = stopAt
                    if (stop != null && (stop.containsMatchIn(label) || stop.containsMatchIn(a.text.orEmpty()))) { log("रुका", "यहाँ मालिक की हाँ चाहिए: $label"); lastDone = true; return true }
                }
                status(a.statusHindi)

                // ---- Step 3: कदम करो
                val result = when (a.act) {
                    HybridCore.Act.CLICK -> { cursor.moveTo(a.x, a.y); if (svc.tap(a.x.toFloat(), a.y.toFloat())) "ok" else "gesture failed" }
                    HybridCore.Act.TYPE -> typeText(a, tree)
                    HybridCore.Act.SCROLL -> {
                        val x = sw / 2f
                        val (y1, y2) = if (a.down) sh * 0.72f to sh * 0.30f else sh * 0.30f to sh * 0.72f
                        cursor.moveTo(x.toInt(), y1.toInt())
                        if (svc.swipe(x, y1, x, y2, 450)) "ok" else "swipe failed"
                    }
                    HybridCore.Act.BACK -> if (svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)) "ok" else "back failed"
                    else -> "skipped"
                }
                history += HybridCore.historyLine(step, a, how, result)
                // 3 बार नाकाम / ऐप ने जवाब नहीं दिया = रुककर मालिक को बताओ
                if (tries.record(a, tree.nodes.hashCode(), result)) {
                    log("रुका", "${HybridCore.FAIL_MAX} कोशिशें बेअसर ($result)")
                    status(HybridCore.SAY_NOT_FOUND)
                    return true
                }
                delay(HybridCore.SETTLE_MS)   // ऐप ठहरे, फिर अगली स्क्रीन
            }
            log("रुका", "${HybridCore.MAX_STEPS} कदम पूरे")
            status(HybridCore.SAY_LIMIT)
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("गलती", e.javaClass.simpleName + ": " + e.message.orEmpty().take(80))
            if (firstReply) return false
            status(HybridCore.SAY_NOT_FOUND)
            return true
        } finally {
            cursor.hide()
            // चरण 4: Self-Reflection - क्या चला, कहाँ अटका (फ़ोन पर ही)
            if (appPkg.isNotBlank() && history.isNotEmpty()) {
                try {
                    com.dk.assistant.agent.learn.AgentLessons.reflect(svc, com.dk.assistant.agent.learn.LessonCore.Kind.APP, appPkg, goal, lastDone, history.toList(),
                        if (lastDone) "" else lastSaid, usedVision)
                } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
            }
        }
    }

    /** TYPE: खाने पर focus + ACTION_SET_TEXT; न माने = clipboard से Paste */
    private suspend fun typeText(a: HybridCore.Action, tree: HybridScreen.Tree): String {
        val text = a.text ?: return "no text"
        var node: AccessibilityNodeInfo? = null
        if (a.hasPoint) {
            val i = tree.nodes.indices.filter { tree.nodes[it].editable }
                .minByOrNull { kotlin.math.abs(tree.nodes[it].x - a.x) + kotlin.math.abs(tree.nodes[it].y - a.y) }
            node = i?.let { tree.raw.getOrNull(it) }
            cursor.moveTo(a.x, a.y)
            if (node == null) { svc.tap(a.x.toFloat(), a.y.toFloat()); delay(600) }
        }
        if (node == null) node = try { svc.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) } catch (e: Exception) { null }
        if (node == null) node = screen.readTree().let { t -> t.nodes.indexOfFirst { it.editable }.takeIf { it >= 0 }?.let { t.raw.getOrNull(it) } }
        val n = node ?: return "no input box"
        // 31 दिसंबर 2026 (मालिक: "वेबसाइट पर लॉगिन करो"): पासवर्ड सिर्फ़ तब जब मालिक ने वही खुद बोला हो
        if (n.isPassword && !com.dk.assistant.agentic.OwnerNote.said(com.dk.assistant.DKState.userTurns(), text, System.currentTimeMillis())) return "password box - not typed (owner did not say it)"
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val b = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        if (n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) return "typed"
        return try {
            val cm = svc.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("DK", text))
            if (n.performAction(AccessibilityNodeInfo.ACTION_PASTE)) "pasted" else "type failed"
        } catch (e: Exception) { "type failed" }
    }
}
