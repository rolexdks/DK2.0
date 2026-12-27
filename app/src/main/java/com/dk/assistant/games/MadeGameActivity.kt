package com.dk.assistant.games

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.dk.assistant.Quiet
import com.dk.assistant.UiLang
import com.dk.assistant.ui.ClayTheme
import org.json.JSONArray
import java.io.ByteArrayInputStream

/**
 * 27 दिसंबर 2026 (मालिक: "game offline HTML5 फ़ाइल हो, जो WebView में चले; game को फ़ोन की files या निजी जानकारी तक
 * पहुँच न मिले; DK के साथ खेलने के लिए हर game अपनी स्थिति और सही चालें app को बताए").
 *
 * बंद पिंजरा: फ़ाइल / content पहुँच बंद, हर नेटवर्क माँग खाली जवाब, CSP (default-src 'none'), कोई अनुमति (कैमरा, माइक,
 * जगह, फ़ाइल चुनना) नहीं, बाहर जाना बंद. खेल से बात सिर्फ़ [Host.turn] (बारी बदली) से; DK की चाल = DKGame.legalMoves()
 * में से ([MadeGames.pick]), फिर DKGame.play(id) - true न मिले तो चाल नहीं मानी.
 */
class MadeGameActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_SEATS = "seats"
        const val EXTRA_HUMANS = "humans"
        const val EXTRA_LEVEL = "level"
        const val BASE = "https://dk-game.invalid/"
    }

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var web: WebView
    private lateinit var status: TextView
    private lateinit var voiceBtn: TextView
    private lateinit var voice: GameVoice
    private lateinit var seats: List<Seat>
    private lateinit var level: Level
    private var busy = false
    private var over = false

    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ClayTheme.load(this)
        val k = ClayTheme.t
        window.statusBarColor = k.bg; window.navigationBarColor = k.bg
        val id = intent.getStringExtra(EXTRA_ID).orEmpty()
        val g = MadeGames.get(this, id)
        val html = MadeGames.html(this, id)
        if (g == null || html == null) { finish(); return }
        val n = intent.getIntExtra(EXTRA_SEATS, g.plan.minPlayers).coerceIn(g.plan.minPlayers, g.plan.maxPlayers)
        seats = (0 until n).map { i -> val h = i < intent.getIntExtra(EXTRA_HUMANS, 1).coerceIn(1, n); Seat(i, h, if (h) "खिलाड़ी ${i + 1}" else "DK") }
        level = Level.of(intent.getStringExtra(EXTRA_LEVEL))
        voice = GameVoice(this)

        val a = this
        val root = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(k.bg); val p = GameUi.dp(a, 10f); setPadding(p, p, p, p) }
        val head = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(GameUi.button(a, "‹") { finish() }.apply { contentDescription = UiLang.s("वापस") }, LinearLayout.LayoutParams(GameUi.dp(a, 50f), GameUi.dp(a, 50f)))
        head.addView(GameUi.text(a, g.plan.name, 18f, bold = true).apply { setPadding(GameUi.dp(a, 12f), 0, 0, 0); maxLines = 1 }, LinearLayout.LayoutParams(0, -2, 1f))
        voiceBtn = GameUi.button(a, "") {
            GameVoice.set(a, !GameVoice.on(a))
            if (!GameVoice.on(a)) { voice.stop() }
            paintVoice()
        }
        head.addView(voiceBtn, LinearLayout.LayoutParams(-2, GameUi.dp(a, 50f)))
        head.addView(GameUi.button(a, "नया") { over = false; load(html) }, LinearLayout.LayoutParams(-2, GameUi.dp(a, 50f)).apply { marginStart = GameUi.dp(a, 6f) })
        root.addView(head); paintVoice()
        status = GameUi.text(a, "", 14f, bold = true).apply { gravity = Gravity.CENTER; setPadding(0, GameUi.dp(a, 6f), 0, GameUi.dp(a, 6f)) }
        root.addView(status)
        web = WebView(a).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            @Suppress("DEPRECATION") settings.allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION") settings.allowUniversalAccessFromFileURLs = false
            settings.setGeolocationEnabled(false)
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true   // कहीं बाहर नहीं
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                    WebResourceResponse("text/plain", "utf-8", 403, "blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) { request.deny() }
                override fun onShowFileChooser(w: WebView?, cb: ValueCallback<Array<android.net.Uri>>?, p: WebChromeClient.FileChooserParams?): Boolean {
                    cb?.onReceiveValue(null); return true
                }
            }
            addJavascriptInterface(Host(), "DKHost")
        }
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        load(html)
    }

    private fun load(html: String) {
        busy = false
        web.loadDataWithBaseURL(BASE, MadeGames.wrap(html, seats.map { it.human }, level), "text/html", "utf-8", null)
        say("खेल शुरू. " + seats.joinToString(", ") { it.name }, speak = false)
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        if (::voice.isInitialized) voice.shutdown()
        if (::web.isInitialized) try { web.removeJavascriptInterface("DKHost"); web.destroy() } catch (e: Exception) { Quiet.note(e) }
        super.onDestroy()
    }

    private fun paintVoice() { voiceBtn.text = UiLang.s(if (GameVoice.on(this)) "आवाज़: चालू" else "आवाज़: बंद") }
    private fun say(t: String, speak: Boolean = true) { status.text = UiLang.s(t); if (speak) voice.say(t) }

    /** खेल का इकलौता रास्ता ऐप तक: "बारी बदली" - इसके अलावा कुछ नहीं (फ़ाइल / जानकारी नहीं) */
    private inner class Host {
        @JavascriptInterface fun turn() { ui.post { check() } }
    }

    private fun js(code: String, cb: (String) -> Unit) = web.evaluateJavascript(
        "(function(){try{$code}catch(e){return null}})()") { cb(it ?: "null") }

    private var checking = false
    private var again = false

    /** बारी देखो (एक समय में एक ही; बीच में फिर बुलाया = ख़त्म होते ही दोबारा) */
    private fun check() {
        if (busy || over || isFinishing) return
        if (checking) { again = true; return }
        checking = true; again = false
        js("var f=function(v){return typeof v==='function'?v.call(DKGame):v};return JSON.stringify({p: f(DKGame.currentPlayer), w: f(DKGame.winner)})") { r ->
            checking = false
            look(r)
            if (again && !busy) check()
        }
    }

    private fun look(r: String) {
        run {
            val o = try { org.json.JSONObject(unq(r)) } catch (e: Exception) { Quiet.note(e); return }
            val w = o.optInt("w", -1)
            if (w != -1) {
                over = true
                say(when { w == -2 -> "खेल बराबरी पर ख़त्म"; seats.getOrNull(w)?.human == false -> "इस बार मैं जीत गया"; else -> "खिलाड़ी ${w + 1} जीत गए, बधाई हो!" })
                return@run
            }
            val p = o.optInt("p", 0)
            val seat = seats.getOrNull(p) ?: return@run
            if (seat.human) { status.text = UiLang.s("${seat.name} की बारी"); return@run }
            busy = true
            status.text = UiLang.s("DK सोच रहा है…")
            ui.postDelayed({ dkMove() }, GamePlayActivity.THINK_MS)
        }
    }

    private fun dkMove() {
        js("var m=DKGame.legalMoves()||[];return JSON.stringify(m.map(function(x){var s=null;try{if(DKGame.score)s=DKGame.score(x.id)}catch(e){};return {id:String(x.id),label:String(x.label||x.id),s:(typeof s==='number'&&isFinite(s))?s:null}}))") { r ->
            val arr = try { JSONArray(unq(r)) } catch (e: Exception) { Quiet.note(e); JSONArray() }
            val moves = (0 until arr.length()).map { arr.getJSONObject(it) }
            val pick = MadeGames.pick(moves.map { it.getString("id") to (if (it.isNull("s")) null else it.getDouble("s")) }, level)
            if (pick == null) { busy = false; say("मेरे पास कोई सही चाल नहीं"); return@js }
            val label = moves.first { it.getString("id") == pick }.optString("label")
            js("return DKGame.play(${org.json.JSONObject.quote(pick)})===true") { ok ->
                busy = false
                if (ok == "true") { say("मेरी चाल: $label"); ui.postDelayed({ check() }, 300) } else say("खेल ने DK की चाल नहीं मानी - खेल में गड़बड़ है, 'बदलें' से ठीक करवाएँ")
            }
        }
    }

    /** evaluateJavascript का जवाब JSON-string में लिपटा होता है */
    private fun unq(r: String): String = try { if (r.startsWith("\"")) JSONArray("[$r]").getString(0) else r } catch (e: Exception) { Quiet.note(e); r }
}
