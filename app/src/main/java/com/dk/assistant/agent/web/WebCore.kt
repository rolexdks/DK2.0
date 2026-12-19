package com.dk.assistant.agent.web

import com.dk.assistant.agent.hybrid.HybridCore
import com.dk.assistant.agent.hybrid.IntentRouter
import com.dk.assistant.agent.hybrid.UniversalWeb
import org.json.JSONObject

/**
 * 19 दिसंबर 2026 (मालिक: वेब एजेंट - लॉग-इन, DOM / JS, Vision, URL पर नज़र, 10 कदम, हिंदी आवाज़) - Android के बिना (JVM tests).
 * असली काम [WebAgent] करता है; यहाँ सिर्फ़ नियम, prompts, JavaScript और जवाब पढ़ना.
 */
object WebCore {

    /** पूरे काम में ज़्यादा से ज़्यादा कदम (हाइब्रिड एजेंट जैसा ही) */
    const val MAX_STEPS = HybridCore.MAX_STEPS
    /** हर क्रिया के बाद पेज लोड / URL बदलने का इंतज़ार (ज़्यादा से ज़्यादा) */
    const val SETTLE_MAX_MS = 8000L
    /** DOM शांत हो गया मानने का समय */
    const val QUIET_MS = 700L

    // ------------------------------------------------------------------ हिंदी आवाज़
    const val SAY_START = "ठीक है, मैं वेबसाइट खोलकर काम शुरू कर रहा हूँ।"
    const val SAY_LOGIN_ASK = "क्या मैं %s पर आपके सेव किए खाते से लॉग-इन करूँ? हाँ या ना बोलिए।"
    const val SAY_LOGIN_FILL = "लॉग-इन की जानकारी भर रहा हूँ।"
    const val SAY_LOGIN_OK = "लॉग-इन हो गया।"
    const val SAY_LOGIN_WRONG = "लॉग-इन नहीं हुआ, शायद username या password गलत है। कृपया सेटिंग्स में ठीक कर लें।"
    const val SAY_NO_LOGIN = "इस वेबसाइट का लॉग-इन DK में सेव नहीं है। सेटिंग्स → AI दिमाग → वेबसाइट एजेंट में सेव कर दीजिए, या पेज खोलकर खुद लॉग-इन कर लीजिए।"
    const val SAY_LOGIN_DENIED = "ठीक है, लॉग-इन नहीं किया। पेज खोल रहा हूँ, आप खुद लॉग-इन कर लीजिए।"
    const val SAY_OTP = "यहाँ OTP या CAPTCHA माँगा जा रहा है। पेज खोल रहा हूँ, कृपया इसे खुद भरें।"
    const val SAY_PAY = "यह भुगतान वाला कदम है। यह मैं खुद नहीं करूँगा, पेज खोल रहा हूँ, आगे आप कर लीजिए।"
    const val SAY_VISION = "पेज के कोड में बटन नहीं मिला, स्क्रीन देखकर ढूँढ रहा हूँ।"
    const val SAY_DONE = "काम पूरा हो गया है।"
    const val SAY_LIMIT = "दस कदम हो गए पर काम पूरा नहीं हुआ, इसलिए रुक गया हूँ। पेज खोल रहा हूँ, बाकी आप देख लीजिए।"
    const val SAY_NO_AI = "AI से जवाब नहीं मिल पाया, इसलिए काम रोक दिया।"
    const val SAY_LOAD_FAIL = "वेबसाइट नहीं खुल पाई। इंटरनेट या पता जाँच लीजिए।"

    /** हर कदम पर बोलने की लाइन (मॉडल ने कुछ न दिया तो) */
    fun stepLine(n: Int, act: Act): String = "कदम $n: " + when (act) {
        Act.CLICK -> "बटन दबा रहा हूँ।"
        Act.TYPE -> "लिख रहा हूँ।"
        Act.ENTER -> "भेज रहा हूँ।"
        Act.SCROLL -> "पेज नीचे देख रहा हूँ।"
        Act.BACK -> "पिछले पेज पर जा रहा हूँ।"
        Act.OPEN -> "नया पेज खोल रहा हूँ।"
        Act.LOGIN -> "लॉग-इन कर रहा हूँ।"
        else -> "आगे बढ़ रहा हूँ।"
    }

    // ------------------------------------------------------------------ साइट / host
    private val HOST_OK = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")

    /** "https://www.AutoDraft.ai/login" -> "autodraft.ai"; पता नहीं = null. pure */
    fun host(s: String): String? {
        var t = s.trim().lowercase()
        t = t.substringAfter("://", t)
        t = t.substringBefore('/').substringBefore('?').substringBefore('#').substringAfter('@').substringBefore(':')
        t = t.removePrefix("www.").trimEnd('.')
        return t.takeIf { it.length in 3..253 && HOST_OK.matches(it) }
    }

    /** सेव करने लायक पूरा पता */
    fun siteUrl(s: String): String {
        val t = s.trim()
        return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "https://$t"
    }

    /** पेज का host सेव की हुई किसी साइट का है? (sub-domain भी) pure */
    fun matchHost(h: String, saved: List<String>): String? =
        saved.firstOrNull { it == h } ?: saved.firstOrNull { h.endsWith(".$it") } ?: saved.firstOrNull { it.endsWith(".$h") }

    private fun squash(s: String) = s.lowercase().replace(Regex("[\\s.\\-_]+"), "")

    /** बात में सेव की हुई साइट का नाम ("AutoDraft AI" -> autodraft.ai) pure */
    fun nameHit(goal: String, saved: List<String>): String? {
        val g = squash(goal)
        return saved.firstOrNull { h -> val label = h.substringBefore('.'); label.length >= 3 && g.contains(squash(label)) }
    }

    // ------------------------------------------------------------------ कब यह एजेंट
    private val LOGIN = Regex("(?i)\\b(log\\s*-?\\s*in|login|sign\\s*-?\\s*in|signin)\\b|लॉग\\s*-?\\s*इन|लॉगिन|लोगिन|साइन\\s*इन|साइनइन")
    private val SITE = Regex("(?i)\\b(website|web\\s*site|site|portal|web\\s*app)\\b|वेबसाइट|वेब\\s*साइट|साइट|पोर्टल")
    private val TASK = Regex(
        "(?i)\\b(fill|bhar\\w*|click|dabao|type|likh\\w*|submit|download|upload|banao|bana\\s*do|create|generate|search\\s*kar\\w*|dhund\\w*|check\\s*kar\\w*|dekh\\w*\\s*kar|book|apply|form)\\b|" +
            "भर|क्लिक|दबा|लिख|डाउनलोड|अपलोड|बनाओ|बना\\s*दो|बनाकर|बना\\s*के|सर्च\\s*कर|खोज\\s*कर|ढूँढ|ढूंढ|चेक\\s*कर|फ़ॉर्म|फॉर्म|अप्लाई",
    )

    fun wantsLogin(goal: String): Boolean = LOGIN.containsMatchIn(goal)

    /**
     * यह काम वेब एजेंट का है? लॉग-इन + (वेबसाइट / पता / सेव की हुई साइट का नाम), या वेबसाइट + उसके अंदर कोई काम.
     * सिर्फ़ "X वेबसाइट खोलो" = नहीं (वह सीधे ब्राउज़र में - [UniversalWeb]). pure
     */
    fun wants(goal: String, saved: List<String>): Boolean {
        val g = goal.trim()
        if (g.length < 6) return false
        val web = IntentRouter.webWanted(g) || SITE.containsMatchIn(g)
        if (wantsLogin(g) && (web || nameHit(g, saved) != null)) return true
        return web && TASK.containsMatchIn(g)
    }

    /** पहला पेज: बात में पता -> वही; सेव की हुई साइट का नाम -> उसका पता; नहीं तो Google खोज. pure */
    fun startUrl(goal: String, savedUrl: (String) -> String?, saved: List<String>, encode: (String) -> String): String {
        IntentRouter.DOMAIN.find(goal)?.value?.let { d -> return siteUrl(d.trimEnd('.', ',', '।')) }
        nameHit(goal, saved)?.let { h -> return savedUrl(h) ?: "https://$h" }
        val q = UniversalWeb.cleanQuery(LOGIN.replace(goal, " ")).ifBlank { goal.trim() }
        return "https://www.google.com/search?q=" + encode(q)
    }

    /** URL सच में बदला? (आख़िरी "/" और "#" का फ़र्क नहीं) pure */
    fun urlChanged(before: String, after: String): Boolean {
        fun n(u: String) = u.trim().substringBefore('#').trimEnd('/').lowercase()
        return after.isNotBlank() && n(before) != n(after)
    }

    // ------------------------------------------------------------------ कदम
    enum class Act { CLICK, TYPE, ENTER, SCROLL, BACK, OPEN, LOGIN, DONE, NEED_VISION, TAKEOVER }

    data class Step(
        val act: Act, val n: Int = -1, val x: Int = -1, val y: Int = -1, val text: String? = null,
        val url: String? = null, val statusHindi: String = "", val down: Boolean = true,
    ) {
        val hasPoint: Boolean get() = x in 0..1000 && y in 0..1000
    }

    /** मॉडल का JSON -> [Step]; बिगड़ा = null. pure */
    fun parse(raw: String?): Step? {
        val s = raw?.trim()?.removePrefix("```json")?.removePrefix("```")?.removeSuffix("```")?.trim().orEmpty()
        val a = s.indexOf('{'); val b = s.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        val o = try { JSONObject(s.substring(a, b + 1)) } catch (_: Exception) { return null }
        val act = when (o.optString("action").trim().uppercase()) {
            "CLICK", "TAP" -> Act.CLICK
            "TYPE", "INPUT", "FILL" -> Act.TYPE
            "ENTER", "SUBMIT_SEARCH" -> Act.ENTER
            "SCROLL", "SWIPE" -> Act.SCROLL
            "BACK" -> Act.BACK
            "OPEN", "GOTO", "NAVIGATE" -> Act.OPEN
            "LOGIN", "SIGN_IN" -> Act.LOGIN
            "DONE", "FINISH" -> Act.DONE
            "NEED_VISION", "VISION" -> Act.NEED_VISION
            "TAKEOVER", "ASK_USER", "PAUSE" -> Act.TAKEOVER
            else -> return null
        }
        fun num(k: String): Int = o.optDouble(k, -1.0).let { if (it.isNaN()) -1 else it.toInt() }
        fun str(k: String): String? = if (o.has(k) && !o.isNull(k)) o.optString(k).takeIf { it.isNotEmpty() } else null
        return Step(act, num("n"), num("x"), num("y"), str("text"), str("url"), o.optString("status_hindi").trim().take(160),
            !o.optString("direction").equals("up", ignoreCase = true))
    }

    /** हाइब्रिड के 3-कोशिश वाले पहरे ([HybridCore.Tries]) के लिए एक जैसा रूप */
    fun asAction(s: Step): HybridCore.Action = HybridCore.Action(
        HybridCore.Act.CLICK.takeIf { s.act == Act.CLICK } ?: HybridCore.Act.TYPE.takeIf { s.act == Act.TYPE } ?: HybridCore.Act.SCROLL,
        if (s.n >= 0) s.n * 100 else s.x, if (s.n >= 0) 0 else s.y, s.text,
    )

    const val SYSTEM = "You control a website inside a hidden Android WebView for the user (Hindi speaker). " +
        "Reply with ONE JSON object only, no prose: {\"action\":\"CLICK|TYPE|ENTER|SCROLL|BACK|OPEN|LOGIN|DONE|NEED_VISION|TAKEOVER\"," +
        "\"n\":<element number>,\"text\":\"...\",\"url\":\"...\",\"direction\":\"down|up\",\"status_hindi\":\"<one short Hindi sentence of what you are doing>\"}. " +
        "Rules: use element numbers [n] from the list. LOGIN = the page shows a login / sign-in form and a saved login exists " +
        "(the phone fills username and password itself - NEVER put a password in text). Never type passwords, OTP, card or UPI details. " +
        "Never press final Pay / Place order / payment buttons - use TAKEOVER. If the needed button is not in the list, reply NEED_VISION with text = what to find. " +
        "Reply DONE only when the page clearly shows the goal is complete."

    fun domPrompt(goal: String, page: String, history: List<String>, savedLogin: Boolean, loggedIn: Boolean): String = buildString {
        append("GOAL: ").append(goal.take(400)).append('\n')
        append("SAVED LOGIN FOR THIS SITE: ").append(if (savedLogin) "yes (use LOGIN on a login form)" else "no").append('\n')
        if (loggedIn) append("LOGIN: already done in this task.\n")
        append("STEPS SO FAR (with URL after each):\n").append(if (history.isEmpty()) "(none)" else history.takeLast(8).joinToString("\n")).append('\n')
        append("\nPAGE (DOM):\n").append(page.take(7000))
    }

    fun visionPrompt(goal: String, history: List<String>, lookFor: String?): String = buildString {
        append("GOAL: ").append(goal.take(400)).append('\n')
        lookFor?.takeIf { it.isNotBlank() }?.let { append("FIND ON SCREEN: ").append(it.take(120)).append('\n') }
        append("STEPS SO FAR:\n").append(if (history.isEmpty()) "(none)" else history.takeLast(6).joinToString("\n")).append('\n')
        append("The image is the visible part of the web page. Give x,y of the element CENTER on a 0..1000 scale of the image width / height. ")
        append("Reply ONE JSON: {\"action\":\"CLICK|TYPE|SCROLL|DONE|TAKEOVER\",\"x\":0-1000,\"y\":0-1000,\"text\":\"for TYPE\",\"status_hindi\":\"...\"}")
    }

    fun historyLine(n: Int, s: Step, how: String, result: String, urlBefore: String, urlAfter: String): String =
        "$n. ${s.act}" + (if (s.n >= 0) " [${s.n}]" else if (s.hasPoint) " @${s.x},${s.y}" else "") +
            (s.text?.takeIf { s.act != Act.LOGIN }?.let { " \"${it.take(40)}\"" } ?: "") + " [$how] -> ${result.take(80)}" +
            (if (urlChanged(urlBefore, urlAfter)) " | URL changed to ${urlAfter.take(120)}" else " | same URL")

    // ------------------------------------------------------------------ JavaScript
    private fun q(s: String) = JSONObject.quote(s)

    /** URL / DOM बदलने पर [WebBridge] को खबर (SPA के pushState भी). हर पेज लोड के बाद लगाना है */
    const val HOOK_JS = """(function(){var B=window.DKBridge;if(!B)return 'no bridge';
var s=function(){try{B.onUrl(location.href)}catch(x){}};
if(!window.__dkHook){window.__dkHook=1;
['pushState','replaceState'].forEach(function(k){var o=history[k];if(!o)return;history[k]=function(){var r=o.apply(this,arguments);s();return r}});
addEventListener('popstate',s);addEventListener('hashchange',s);
var t=0;try{new MutationObserver(function(){var n=Date.now();if(n-t>250){t=n;try{B.onDom()}catch(x){}}}).observe(document.documentElement,{childList:true,subtree:true})}catch(x){}}
s();return 'ok'})()"""

    /** पेज पर लॉग-इन फ़ॉर्म की हालत (password / username खाना, गलती वाला text) */
    const val LOGIN_STATE_JS = """(function(){
var vis=function(e){var r=e.getBoundingClientRect();var st=getComputedStyle(e);return r.width>1&&r.height>1&&st.visibility!='hidden'&&st.display!='none'};
var lab=function(e){return ((e.name||'')+' '+(e.id||'')+' '+(e.getAttribute('autocomplete')||'')+' '+(e.getAttribute('placeholder')||'')+' '+(e.getAttribute('aria-label')||'')+' '+(e.type||'')).toLowerCase()};
var ins=[].slice.call(document.querySelectorAll('input')).filter(vis);
var pw=ins.some(function(e){return (e.type||'').toLowerCase()=='password'});
var user=ins.some(function(e){var t=(e.type||'text').toLowerCase();return (t=='email'||t=='text'||t=='tel')&&/user|email|login|phone|mobile|account|identifier/.test(lab(e))});
var txt=((document.body&&document.body.innerText)||'').slice(0,15000).toLowerCase();
var err=/incorrect|invalid|wrong password|try again|doesn't match|not match|couldn.t find|गलत|अमान्य/.test(txt);
return JSON.stringify({pw:pw,user:user,err:err})})()"""

    data class LoginState(val pw: Boolean = false, val user: Boolean = false, val err: Boolean = false) {
        val form: Boolean get() = pw || user
    }

    fun parseLoginState(raw: String): LoginState = try {
        val o = JSONObject(raw)
        LoginState(o.optBoolean("pw"), o.optBoolean("user"), o.optBoolean("err"))
    } catch (_: Exception) { LoginState() }

    /**
     * सेव किया username / password सीधे खानों में (AI को कभी नहीं दिखता). [withPass] false = पहला पन्ना सिर्फ़ username वाला
     * (Google जैसा "Next" वाला लॉग-इन). React / Vue के लिए असली value setter + input / change events.
     */
    fun fillJs(user: String, pass: String, withPass: Boolean): String = """(function(u,p,wp){
var vis=function(e){var r=e.getBoundingClientRect();var st=getComputedStyle(e);return r.width>1&&r.height>1&&st.visibility!='hidden'&&st.display!='none'};
var lab=function(e){return ((e.name||'')+' '+(e.id||'')+' '+(e.getAttribute('autocomplete')||'')+' '+(e.getAttribute('placeholder')||'')+' '+(e.getAttribute('aria-label')||'')).toLowerCase()};
var set=function(e,v){e.focus();var d=Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value');if(d&&d.set)d.set.call(e,v);else e.value=v;
e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}))};
var ins=[].slice.call(document.querySelectorAll('input')).filter(vis);
var pw=ins.filter(function(e){return (e.type||'').toLowerCase()=='password'})[0];
var root=(pw&&pw.form)||document;
var cands=[].slice.call(root.querySelectorAll('input')).filter(function(e){var t=(e.type||'text').toLowerCase();return vis(e)&&(t=='text'||t=='email'||t=='tel')});
var us=cands.filter(function(e){return /user|email|login|phone|mobile|account|identifier/.test(lab(e))})[0]||(pw?cands.filter(function(e){return e.compareDocumentPosition(pw)&4}).pop():cands[0]);
var did=[];if(us&&u){set(us,u);did.push('user')}
if(wp){if(!pw)return 'ERROR: password खाना नहीं मिला';set(pw,p);did.push('password')}
return did.length?('filled: '+did.join('+')):'ERROR: लॉग-इन खाना नहीं मिला'})(${q(user)},${q(pass)},${withPass})"""

    /** लॉग-इन फ़ॉर्म का "Log in / Sign in / Next" बटन दबाओ (न मिले = form submit). लौटाता है बटन का नाम */
    const val SUBMIT_LOGIN_JS = """(function(){
var vis=function(e){var r=e.getBoundingClientRect();return r.width>1&&r.height>1};
var f=(document.activeElement&&document.activeElement.form)||(document.querySelector('input[type=password]')||{}).form||document;
var bs=[].slice.call(f.querySelectorAll('button,input[type=submit],[role=button]')).filter(vis);
var t=function(e){return ((e.innerText||e.value||e.getAttribute('aria-label')||'')+'').replace(/\s+/g,' ').trim()};
var b=bs.filter(function(e){return /log\s*-?\s*in|sign\s*-?\s*in|next|continue|submit|लॉग|साइन|आगे|जारी/i.test(t(e))})[0]||bs.filter(function(e){return (e.type||'')=='submit'})[0];
if(b){b.click();return 'clicked: '+t(b).slice(0,40)}
if(f.requestSubmit){f.requestSubmit();return 'submitted'}if(f.submit){f.submit();return 'submitted'}return 'ERROR: लॉग-इन बटन नहीं मिला'})()"""

    /**
     * Vision का बिंदु (0..1000) -> पेज के उस हिस्से पर क्लिक / लिखना: `x * innerWidth / 1000`, `y * innerHeight / 1000`.
     * [peek] = सिर्फ़ नाम पढ़ो (भुगतान वाला बटन तो नहीं?). password / OTP / कार्ड खाने में कभी नहीं लिखता.
     */
    fun pointJs(x: Int, y: Int, text: String?, peek: Boolean): String = """(function(x,y,txt,peek){
var px=x*innerWidth/1000,py=y*innerHeight/1000;var e=document.elementFromPoint(px,py);if(!e)return 'ERROR: वहाँ कुछ नहीं';
var c=e.closest?e.closest('a,button,input,textarea,select,label,[role=button],[role=link],[onclick],[tabindex]'):null;if(c)e=c;
var name=((e.innerText||e.value||e.getAttribute('aria-label')||e.getAttribute('placeholder')||'')+'').replace(/\s+/g,' ').trim().slice(0,80);
if(peek)return name;
if(txt!==null){var t=e.tagName;if(t!='INPUT'&&t!='TEXTAREA'&&!e.isContentEditable){var i=e.querySelector&&e.querySelector('input,textarea');if(i)e=i;else{e.click();e=document.activeElement||e}}
var l=((e.getAttribute('aria-label')||'')+' '+(e.getAttribute('placeholder')||'')+' '+(e.name||'')+' '+(e.id||'')+' '+(e.getAttribute('autocomplete')||'')).toLowerCase();
if(e.type=='password'||/password|otp|cvv|cvc|card|pin|cc-|upi/.test(l))return 'ERROR: पासवर्ड/कार्ड/OTP वाला खाना DK नहीं भरता';
e.focus();if(e.isContentEditable){e.innerText=txt}else{var d=Object.getOwnPropertyDescriptor(e.tagName=='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype,'value');if(d&&d.set)d.set.call(e,txt);else e.value=txt}
e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));return 'typed'}
e.scrollIntoView({block:'center'});e.click();return 'clicked: '+name})(${x.coerceIn(0, 1000)},${y.coerceIn(0, 1000)},${text?.let { q(it) } ?: "null"},$peek)"""

    /** JS का नतीजा सफल? */
    fun jsOk(r: String): Boolean = r.isNotBlank() && !r.startsWith("ERROR") && r != "null"
}
