package com.dk.assistant.agent.web

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import com.dk.assistant.BrowserShowActivity
import com.dk.assistant.ComputerBrowser
import com.dk.assistant.DKLog
import com.dk.assistant.DKState
import com.dk.assistant.ScreenLook
import com.dk.assistant.agent.hybrid.HybridCore
import com.dk.assistant.agent.master.ActionLog
import com.dk.assistant.agent.master.BrowserRules
import com.dk.assistant.plus.FeatureFlags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.coroutines.coroutineContext

/**
 * 19 दिसंबर 2026 (मालिक: वेब एजेंट):
 *  1. लॉग-इन: [WebVault] (AndroidKeyStore का ताला) से username / password, पहली बार मालिक की "हाँ" से ([ask]).
 *  2. DOM + JavaScript Interface: पेज के बटन / खाने DOM से ([ComputerBrowser.SNAPSHOT_JS]), [WebBridge] से URL / DOM बदलने की खबर.
 *  3. JS से न बने (बटन DOM में नहीं / NEED_VISION) = पेज की तस्वीर -> Gemini Vision -> 0..1000 -> पेज पर वहीं क्लिक / लिखना.
 *     हर क्रिया के बाद पेज लोड + URL बदलने का इंतज़ार ([settle]) - इतिहास में "URL changed" से पुष्टि.
 *  4. ज़्यादा से ज़्यादा [WebCore.MAX_STEPS] (10) कदम, हर कदम पर हिंदी आवाज़; 3 बेअसर कोशिशें = रुककर बताओ.
 * भुगतान / OTP / CAPTCHA / कार्ड पर कभी खुद नहीं - पेज मालिक को दिखाकर सौंपो.
 *
 * Settings → AI दिमाग → "वेबसाइट एजेंट" चालू हो तभी ([enabled], शुरू में बंद). false = पुराना रास्ता.
 */
class WebAgent(
    private val c: Context,
    private val say: suspend (String) -> Unit,
    /** मालिक से हाँ / ना (आवाज़ या स्क्रीन) */
    private val ask: suspend (String) -> Boolean,
) {
    companion object {
        const val FLAG = FeatureFlags.WEB_AGENT
        fun enabled(c: Context): Boolean = FeatureFlags.on(c, FLAG)
        /** यह बात वेब एजेंट की है? (सेव की हुई साइटों के नाम भी देखे जाते हैं) */
        fun wants(c: Context, goal: String): Boolean = WebCore.wants(goal, try { WebVault(c).hosts() } catch (e: Exception) { com.dk.assistant.Quiet.note(e); emptyList() })
    }

    private val vault = WebVault(c)
    private val bridge = WebBridge()
    private val shots = HybridCore.ShotGate()
    private val tries = HybridCore.Tries()
    private val history = ArrayList<String>()
    private var lastSaid = ""
    private var loggedIn = false
    private var loginAsked = false

    // 19 दिसंबर 2026 (Self-Reflection): इस साइट की पिछली सीख + इस बार का नतीजा
    private var done = false
    private var usedVision = false

    private fun log(kind: String, t: String) {
        DKLog.d("वेब एजेंट • $kind: $t")
        try { ActionLog.add(c, "वेब $kind", com.dk.assistant.agent.core.AppAgent.mask(t)) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    private suspend fun status(t: String) {
        val s = t.trim()
        if (s.isEmpty() || s == lastSaid) return
        lastSaid = s
        DKState.hint(s)
        say(s)
    }

    private suspend fun ai(prompt: String, jpeg: String?): String? {
        val keys = com.dk.assistant.tools.ToolAgent.keys(c)
        if (keys.isEmpty()) return null
        return withContext(Dispatchers.IO) { ScreenLook.vision(keys, WebCore.SYSTEM + "\n\n" + prompt, jpeg, c) }
    }

    private suspend fun <T> main(block: suspend () -> T): T = withContext(Dispatchers.Main) { block() }

    private suspend fun js(w: WebView, code: String): String = main { ComputerBrowser.agentJs(w, code) }

    /** मालिक को पेज दिखाओ (OTP / भुगतान / बाकी काम) */
    private fun showPage() {
        try { c.startActivity(Intent(c, BrowserShowActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    /**
     * क्रिया के बाद: पेज लोड + URL बदलना ([WebBridge] / WebView) या DOM शांत होने तक, ज़्यादा से ज़्यादा [WebCore.SETTLE_MAX_MS].
     * लौटाता है अब का URL.
     */
    private suspend fun settle(w: WebView, before: String, t0: Long): String {
        val end = System.currentTimeMillis() + WebCore.SETTLE_MAX_MS
        delay(400)
        while (System.currentTimeMillis() < end) {
            val (url, ready) = main { w.url.orEmpty() to ComputerBrowser.agentJs(w, "document.readyState") }
            val changed = WebCore.urlChanged(before, url) || (bridge.urlAt > t0 && WebCore.urlChanged(before, bridge.url))
            val quiet = System.currentTimeMillis() - maxOf(bridge.domAt, t0) > WebCore.QUIET_MS
            if (ready == "complete" && (changed || quiet)) break
            delay(250)
        }
        js(w, WebCore.HOOK_JS)
        return main { w.url.orEmpty() }
    }

    /** पेज की हालत: खतरे वाले खाने (OTP / कार्ड / CAPTCHA / भुगतान) */
    private suspend fun guard(w: WebView): BrowserRules.Guard = BrowserRules.parseGuard(js(w, BrowserRules.PAGE_GUARD_JS))

    /** true = काम संभाल लिया; false = पुराना रास्ता चलाओ */
    suspend fun run(goal: String): Boolean {
        if (com.dk.assistant.tools.ToolAgent.keys(c).isEmpty()) return false
        lastGoalHint = goal
        val saved = vault.hosts()
        val start = WebCore.startUrl(goal, { h -> vault.find(h)?.url }, saved) { Uri.encode(it) }
        log("शुरू", "$goal -> ${start.take(120)}")
        done = false; usedVision = false
        val host = WebCore.host(start).orEmpty()
        val past = com.dk.assistant.agent.learn.AgentLessons.block(c, com.dk.assistant.agent.learn.LessonCore.Kind.WEB, host, goal)
        if (past.isNotBlank()) log("सीख", "पिछले अनुभव से: $host")
        val goalP = goal + past
        try {
            status(WebCore.SAY_START)
            val w = main { ComputerBrowser.agentView(c, bridge) }
            main { ComputerBrowser.agentLoad(w) { w.loadUrl(start) } }
            js(w, WebCore.HOOK_JS)
            if (main { w.url.isNullOrBlank() }) { status(WebCore.SAY_LOAD_FAIL); return true }

            var step = 0
            var firstReply = true
            while (step < WebCore.MAX_STEPS) {
                step++
                coroutineContext.ensureActive()
                val urlNow = main { w.url.orEmpty() }
                val g = guard(w)
                if (g.otp || g.captcha || g.card) { log("रुका", "OTP / CAPTCHA / कार्ड"); status(WebCore.SAY_OTP); finish(w, true); return true }

                // ---- 1) लॉग-इन फ़ॉर्म + सेव किया खाता = फ़ोन खुद भरे (AI को password कभी नहीं)
                val ls = WebCore.parseLoginState(js(w, WebCore.LOGIN_STATE_JS))
                val login = vault.find(urlNow)
                if (ls.form && !loggedIn && (WebCore.wantsLogin(goal) || login != null)) {
                    when (val r = doLogin(w, login, ls, step)) {
                        LoginResult.DONE_STEP -> continue
                        LoginResult.STOP -> return true
                        LoginResult.SKIP -> {}
                    }
                }

                // ---- 2) DOM: पेज के बटन / खाने -> AI का एक कदम
                val snap = js(w, ComputerBrowser.SNAPSHOT_JS)
                val page = ComputerBrowser.format(snap, 0, 6000)
                val raw = ai(WebCore.domPrompt(goalP, page, history, login != null, loggedIn), null)
                if (raw == null && firstReply) { log("AI नहीं", "पुराना रास्ता"); return false }
                firstReply = false
                var s = WebCore.parse(raw)
                var how = "dom"
                if (s == null) {
                    history += "$step. (no valid action from model)"
                    if (history.takeLast(2).count { it.contains("no valid action") } >= 2) { status(WebCore.SAY_NO_AI); finish(w, true); return true }
                    continue
                }

                // ---- 3) DOM में नहीं = Vision (पेज की तस्वीर, 0..1000)
                if (s.act == WebCore.Act.NEED_VISION) {
                    status(WebCore.SAY_VISION)
                    s = vision(w, goalP, s.text) ?: run { status(HybridCore.SAY_NOT_FOUND); finish(w, true); return true }
                    how = "vision"
                }
                val st: WebCore.Step = s
                when (st.act) {
                    WebCore.Act.DONE -> {
                        done = true
                        status(st.statusHindi.ifBlank { WebCore.SAY_DONE }); finish(w, false); return true
                    }
                    WebCore.Act.TAKEOVER -> { status(st.statusHindi.ifBlank { WebCore.SAY_PAY }); finish(w, true); return true }
                    WebCore.Act.LOGIN -> {
                        // मॉडल ने लॉग-इन कहा पर ऊपर फ़ॉर्म नहीं मिला: पहले "Log in" बटन DOM से
                        if (st.n < 0) { history += "$step. LOGIN -> no login form on this page; click the Log in / Sign in link first"; continue }
                    }
                    else -> {}
                }
                status(st.statusHindi.ifBlank { WebCore.stepLine(step, st.act) })

                // ---- पैसे वाला / खतरे वाला बटन: पहले नाम पढ़ो
                val label = when {
                    st.act == WebCore.Act.CLICK && st.n >= 0 -> js(w, ComputerBrowser.labelJs(JSONObject().put("click", st.n)).orEmpty())
                    st.act == WebCore.Act.CLICK && st.hasPoint -> js(w, WebCore.pointJs(st.x, st.y, null, peek = true))
                    st.act == WebCore.Act.ENTER -> js(w, ComputerBrowser.labelJs(JSONObject().put("enter", st.n.coerceAtLeast(0))).orEmpty())
                    else -> ""
                }
                val risk = BrowserRules.riskyClick(label, urlNow)
                if (risk == BrowserRules.Click.PAY || HybridCore.payButton(label) || com.dk.assistant.agentic.MoneyLock.finalButton(label)) { log("रुका", "भुगतान बटन: $label"); status(WebCore.SAY_PAY); finish(w, true); return true }
                if (risk != null && !ask("\"${label.take(40)}\" दबाना ${risk.hi} वाला कदम है। क्या मैं दबाऊँ?")) {
                    status("ठीक है, यह बटन नहीं दबाया। पेज खोल रहा हूँ।"); finish(w, true); return true
                }

                // ---- कदम करो, फिर पेज / URL का इंतज़ार
                val t0 = System.currentTimeMillis()
                val result = act(w, st)
                val after = settle(w, urlNow, t0)
                history += WebCore.historyLine(step, st, how, result, urlNow, after)
                log("कदम $step", history.last())
                if (tries.record(WebCore.asAction(st), (after + page.length).hashCode(), if (WebCore.jsOk(result)) "ok" else result)) {
                    log("रुका", "${HybridCore.FAIL_MAX} कोशिशें बेअसर")
                    status(HybridCore.SAY_NOT_FOUND); finish(w, true); return true
                }
            }
            log("रुका", "${WebCore.MAX_STEPS} कदम पूरे")
            status(WebCore.SAY_LIMIT)
            finish(w, true)
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("गलती", e.javaClass.simpleName + ": " + e.message.orEmpty().take(80))
            status(HybridCore.SAY_NOT_FOUND)
            return true
        } finally {
            // चरण 4: Self-Reflection (फ़ोन पर ही; लॉग-इन का पासवर्ड history में कभी नहीं)
            if (history.isNotEmpty()) {
                try {
                    com.dk.assistant.agent.learn.AgentLessons.reflect(c, com.dk.assistant.agent.learn.LessonCore.Kind.WEB, host, goal, done, history.toList(),
                        if (done) "" else lastSaid, usedVision)
                } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
            }
        }
    }

    private enum class LoginResult { DONE_STEP, STOP, SKIP }

    /** सेव किए खाते से लॉग-इन (इजाज़त -> भरना -> बटन -> URL / पेज से पुष्टि) */
    private suspend fun doLogin(w: WebView, login: WebVault.Login?, ls: WebCore.LoginState, step: Int): LoginResult {
        if (login == null) {
            if (!WebCore.wantsLogin(lastGoalHint)) return LoginResult.SKIP
            status(WebCore.SAY_NO_LOGIN); finish(w, true); return LoginResult.STOP
        }
        if (!vault.allowed(login.host)) {
            if (loginAsked) return LoginResult.SKIP
            loginAsked = true
            if (!ask(WebCore.SAY_LOGIN_ASK.format(login.host))) { status(WebCore.SAY_LOGIN_DENIED); finish(w, true); return LoginResult.STOP }
            vault.allow(login.host)
        }
        status("कदम $step: " + WebCore.SAY_LOGIN_FILL)
        val before = main { w.url.orEmpty() }
        val t0 = System.currentTimeMillis()
        val filled = js(w, WebCore.fillJs(login.user, login.pass, withPass = ls.pw))
        val sub = if (WebCore.jsOk(filled)) js(w, WebCore.SUBMIT_LOGIN_JS) else filled
        val after = settle(w, before, t0)
        val now = WebCore.parseLoginState(js(w, WebCore.LOGIN_STATE_JS))
        val g = guard(w)
        // पुष्टि: URL बदला / password खाना गया = हुआ; password + गलती = गलत खाता; सिर्फ़ username वाला पन्ना = अगले कदम में password
        val line = "$step. LOGIN (${if (ls.pw) "username+password" else "username"}) -> ${filled.take(30)}; ${sub.take(30)}" +
            if (WebCore.urlChanged(before, after)) " | URL changed to ${after.take(120)}" else " | same URL"
        history += line
        log("लॉग-इन", line)
        return when {
            g.otp || g.captcha -> { status(WebCore.SAY_OTP); finish(w, true); LoginResult.STOP }
            ls.pw && now.pw && now.err -> { status(WebCore.SAY_LOGIN_WRONG); finish(w, true); LoginResult.STOP }
            ls.pw && (!now.pw || WebCore.urlChanged(before, after)) -> { loggedIn = true; status(WebCore.SAY_LOGIN_OK); LoginResult.DONE_STEP }
            !ls.pw && WebCore.jsOk(filled) -> LoginResult.DONE_STEP      // पहला पन्ना (username) - अगला password वाला
            tries.record(HybridCore.Action(HybridCore.Act.TYPE, 0, 0, "login"), after.hashCode(), "login failed") -> {
                status(HybridCore.SAY_NOT_FOUND); finish(w, true); LoginResult.STOP
            }
            else -> LoginResult.DONE_STEP
        }
    }

    /** [run] का लक्ष्य (doLogin में "लॉग-इन बोला था?" के लिए) */
    private var lastGoalHint = ""

    /** पेज की तस्वीर -> Gemini Vision -> कदम (0..1000). 1.2 सेकंड का अंतर */
    private suspend fun vision(w: WebView, goal: String, lookFor: String?): WebCore.Step? {
        val wait = shots.waitMs(System.currentTimeMillis())
        if (wait > 0) delay(wait)
        val jpeg = main { ComputerBrowser.agentShot(w) } ?: return null
        usedVision = true
        shots.taken(System.currentTimeMillis())
        val s = WebCore.parse(ai(WebCore.visionPrompt(goal, history, lookFor), jpeg)) ?: return null
        if (s.act == WebCore.Act.CLICK || s.act == WebCore.Act.TYPE) return s.takeIf { it.hasPoint }?.copy(n = -1)
        return s.takeIf { it.act != WebCore.Act.NEED_VISION }
    }

    /** एक कदम: DOM नंबर से (JS) या Vision के बिंदु से */
    private suspend fun act(w: WebView, s: WebCore.Step): String = when (s.act) {
        WebCore.Act.CLICK -> if (s.n >= 0) js(w, ComputerBrowser.actionJs(JSONObject().put("click", s.n)).orEmpty())
            else if (s.hasPoint) js(w, WebCore.pointJs(s.x, s.y, null, peek = false)) else "ERROR: कहाँ दबाना है नहीं बताया"
        WebCore.Act.TYPE -> when {
            s.text == null -> "ERROR: क्या लिखना है नहीं बताया"
            s.n >= 0 -> js(w, ComputerBrowser.actionJs(JSONObject().put("type", org.json.JSONArray().put(s.n).put(s.text))).orEmpty())
            s.hasPoint -> js(w, WebCore.pointJs(s.x, s.y, s.text, peek = false))
            else -> "ERROR: खाना नहीं बताया"
        }
        WebCore.Act.ENTER -> js(w, ComputerBrowser.actionJs(JSONObject().put("enter", s.n.coerceAtLeast(0))).orEmpty())
        WebCore.Act.SCROLL -> js(w, ComputerBrowser.actionJs(JSONObject().put("scroll", if (s.down) "down" else "up")).orEmpty())
        WebCore.Act.BACK -> main { if (w.canGoBack()) { ComputerBrowser.agentLoad(w) { w.goBack() }; "back" } else "ERROR: पीछे कुछ नहीं" }
        WebCore.Act.OPEN -> s.url?.let { u -> main { ComputerBrowser.agentLoad(w) { w.loadUrl(WebCore.siteUrl(u)) }; "opened" } } ?: "ERROR: पता नहीं"
        else -> "skipped"
    }

    /** "पेज दिखाओ" याद रखो; [show] = अभी मालिक को दिखाओ */
    private suspend fun finish(w: WebView, show: Boolean) {
        main { ComputerBrowser.agentRemember(w) }
        if (show) showPage()
    }

}
