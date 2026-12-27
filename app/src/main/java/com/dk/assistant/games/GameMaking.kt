package com.dk.assistant.games

import android.app.AlertDialog
import android.content.Intent
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.dk.assistant.UiLang
import com.dk.assistant.dkai.DkaiPick
import com.dk.assistant.ui.Clay
import com.dk.assistant.ui.ClayTheme
import kotlinx.coroutines.launch

/**
 * 27 दिसंबर 2026 (मालिक: "माँगने पर DK पहले idea, नियम, खिलाड़ी और controls बताए. मेरी हाँ के बाद ही बनाए.
 * Play (खेलें), बदलें, मिटाएँ और APK बनाकर install करें के बटन हों").
 * Hub में: "नया खेल बनाओ" कार्ड (लिखो या 🎤 बोलो → योजना → हाँ = बनाओ) + बनाए गए खेलों के कार्ड.
 */
internal object GameMaking {
    private var draftAsk = ""
    private var draft: MadeGames.Plan? = null
    private var working: String? = null

    fun cards(a: GameHubActivity, list: LinearLayout) {
        list.addView(GameUi.text(a, "बनाए गए खेल", 13f, bold = true, color = ClayTheme.t.sub).apply { setPadding(4, GameUi.dp(a, 22f), 0, 0) })
        list.addView(makerCard(a), lp(a))
        val made = MadeGames.all(a)
        if (made.isEmpty()) list.addView(GameUi.text(a, "अभी कोई नहीं - ऊपर लिखो या बोलो कि कैसा खेल चाहिए", 12.5f, color = ClayTheme.t.gray).apply {
            setPadding(6, GameUi.dp(a, 10f), 0, 0)
        })
        for (g in made) list.addView(madeCard(a, g), lp(a))
    }

    private fun lp(a: GameHubActivity) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = GameUi.dp(a, 12f) }

    private fun card(a: GameHubActivity) = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL; background = Clay.card(a)
        val p = GameUi.dp(a, 18f); setPadding(p, p, p, p)
    }

    /** मालिक का लिखा / बोला - हब पर वापस आने पर भी वही ([GameHubActivity.heard]) */
    private fun makerCard(a: GameHubActivity): View {
        val c = card(a)
        c.addView(GameUi.text(a, "नया खेल बनाओ", 18f, bold = true))
        c.addView(GameUi.text(a, "DK पहले विचार, नियम, खिलाड़ी और नियंत्रण बताएगा - आपकी हाँ के बाद ही बनाएगा", 12.5f, color = ClayTheme.t.gray))
        val input = EditText(a).apply {
            hint = UiLang.s("जैसे: दो लोगों का चार-पंक्ति (Connect 4) खेल"); setText(draftAsk)
            setTextColor(ClayTheme.t.text); setHintTextColor(ClayTheme.t.hint); textSize = 15f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE; maxLines = 4
            background = Clay.inset(a, 18f); val p = GameUi.dp(a, 14f); setPadding(p, p, p, p)
        }
        a.heardInto = input
        c.addView(input, LinearLayout.LayoutParams(-1, -2).apply { topMargin = GameUi.dp(a, 12f) })
        val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, GameUi.dp(a, 10f), 0, 0) }
        row.addView(GameUi.button(a, "🎤 बोलें") { a.listen() }, LinearLayout.LayoutParams(-2, -2))
        row.addView(GameUi.button(a, if (working != null) "बन रहा है…" else "योजना दिखाओ", main = true) {
            if (working != null) return@button
            val ask = input.text.toString().trim()
            if (ask.length < 4) { toast(a, "कैसा खेल चाहिए, थोड़ा लिखें या बोलें"); return@button }
            draftAsk = ask; plan(a, ask, null)
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = GameUi.dp(a, 10f) })
        c.addView(row)
        draft?.let { p -> c.addView(planBox(a, p)) }
        working?.let { c.addView(GameUi.text(a, it, 13f, color = ClayTheme.t.sub).apply { setPadding(0, GameUi.dp(a, 10f), 0, 0) }) }
        return c
    }

    private fun planBox(a: GameHubActivity, p: MadeGames.Plan): View {
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; background = Clay.inset(a, 18f)
            val pd = GameUi.dp(a, 14f); setPadding(pd, pd, pd, pd)
        }
        box.addView(GameUi.text(a, "DK की योजना", 13f, bold = true, color = ClayTheme.t.accent))
        box.addView(TextView(a).apply { text = p.text(); textSize = 14f; setTextColor(ClayTheme.t.text); setPadding(0, GameUi.dp(a, 6f), 0, 0); setTextIsSelectable(true) })
        val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, GameUi.dp(a, 12f), 0, 0) }
        row.addView(GameUi.button(a, "हाँ, बनाओ", main = true) { build(a, p, null, null) }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(GameUi.button(a, "बदलो") {
            ask(a, "योजना में क्या बदलें?", "") { ch -> plan(a, "$draftAsk. बदलाव: $ch", p) }
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = GameUi.dp(a, 8f) })
        row.addView(GameUi.button(a, "रद्द") { draft = null; a.refresh() }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = GameUi.dp(a, 8f) })
        box.addView(row)
        return box.also { it.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = GameUi.dp(a, 12f) } }
    }

    private fun plan(a: GameHubActivity, ask: String, old: MadeGames.Plan?) {
        working = "DK योजना बना रहा है…"; a.refresh()
        a.lifecycleScope.launch {
            val p = MadeGames.parsePlan(try { DkaiPick.ask(a, MadeGames.PLAN_SYSTEM, MadeGames.planPrompt(ask, old)) } catch (e: Exception) { com.dk.assistant.Quiet.note(e); null })
            working = null
            if (p == null) toast(a, "योजना नहीं बनी - AI दिमाग की key / इंटरनेट देखें, फिर दोबारा") else { draft = p; a.voice?.say("योजना तैयार. ${p.name}. पढ़कर हाँ कहें तो बनाऊँ") }
            a.refresh()
        }
    }

    /** हाँ के बाद ही: पूरा HTML → जाँच (2 बार तक ठीक करवाओ) → सहेजो. [id] हो = उसी खेल में बदलाव */
    private fun build(a: GameHubActivity, p: MadeGames.Plan, id: String?, change: String?) {
        working = if (change == null) "DK खेल बना रहा है… (1-2 मिनट)" else "DK बदलाव कर रहा है…"; a.refresh()
        a.lifecycleScope.launch {
            val old = id?.let { MadeGames.html(a, it) }
            var html = ""; var why: String? = "जवाब नहीं मिला"
            for (round in 0 until 3) {
                val prompt = if (round == 0) MadeGames.buildPrompt(p, change, old)
                else MadeGames.buildPrompt(p, "पिछली फ़ाइल में कमी थी: $why. इसे ठीक करो", html)
                html = MadeGames.extractHtml(try { DkaiPick.ask(a, MadeGames.BUILD_SYSTEM, prompt) } catch (e: Exception) { com.dk.assistant.Quiet.note(e); null })
                why = MadeGames.check(html)
                if (why == null) break
            }
            working = null
            if (why != null) { toast(a, "खेल नहीं बना: $why"); a.refresh(); return@launch }
            val gid = id ?: MadeGames.safeId(p.name, System.currentTimeMillis())
            MadeGames.save(a, gid, p, html)
            if (id == null) { draft = null; draftAsk = "" }
            a.voice?.say(if (change == null) "${p.name} तैयार है, Hub में जुड़ गया" else "बदलाव हो गया")
            a.refresh()
        }
    }

    private fun madeCard(a: GameHubActivity, g: MadeGames.Game): View {
        val c = card(a)
        c.addView(GameUi.text(a, g.plan.name, 18f, bold = true))
        c.addView(GameUi.text(a, g.plan.players() + " • " + g.plan.idea, 12.5f, color = ClayTheme.t.gray))
        val r1 = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, GameUi.dp(a, 12f), 0, 0) }
        r1.addView(GameUi.button(a, "खेलें", main = true) { playSetup(a, g) }, LinearLayout.LayoutParams(0, -2, 1f))
        r1.addView(GameUi.button(a, "बदलें") {
            ask(a, "${g.plan.name} में क्या बदलें?", "") { ch -> build(a, g.plan, g.id, ch) }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = GameUi.dp(a, 8f) })
        r1.addView(GameUi.button(a, "मिटाएँ") {
            AlertDialog.Builder(a).setTitle(UiLang.s("${g.plan.name} मिटाएँ?")).setMessage(UiLang.s("यह खेल फ़ोन से हट जाएगा"))
                .setPositiveButton(UiLang.s("मिटाएँ")) { _, _ -> MadeGames.delete(a, g.id); a.refresh() }
                .setNegativeButton(UiLang.s("रहने दें"), null).show()
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = GameUi.dp(a, 8f) })
        c.addView(r1)
        c.addView(GameUi.button(a, "APK बनाकर install करें") { GameApk.start(a, g) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = GameUi.dp(a, 8f) })
        return c
    }

    /** खेलें: कौन खेलेगा (DK / दोस्त), कितने, कठिनाई - फिर बंद WebView */
    private fun playSetup(a: GameHubActivity, g: MadeGames.Game) {
        val min = g.plan.minPlayers; val max = g.plan.maxPlayers
        var mode = Mode.DK; var seats = maxOf(2, min).coerceAtMost(max); var humans = 2; var level = Level.MEDIUM
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; val p = GameUi.dp(a, 18f); setPadding(p, p, p, 0) }
        fun build() {
            box.removeAllViews()
            if (max >= 2) box.addView(GameUi.choices(a, "किसके साथ", Mode.values().map { it to it.hi }, mode) { mode = it; build() })
            if (max > min) box.addView(GameUi.choices(a, "कुल खिलाड़ी", (min..max).map { it to "$it" }, seats) { seats = it; build() })
            if (mode == Mode.FRIEND && seats > 2) box.addView(GameUi.choices(a, "इस फ़ोन पर कितने लोग (बाकी DK)", (2..seats).map { it to "$it" }, GameSetup.humans(mode, seats, humans)) { humans = it; build() })
            if (seats - GameSetup.humans(mode, seats, humans) > 0) box.addView(GameUi.choices(a, "DK की कठिनाई", Level.values().map { it to it.hi }, level) { level = it })
        }
        build()
        val d = AlertDialog.Builder(a).setTitle(UiLang.s(g.plan.name)).setView(box)
            .setPositiveButton(UiLang.s("खेलें")) { _, _ ->
                val h = if (seats < 2) 1 else GameSetup.humans(mode, seats, humans)
                a.startActivity(Intent(a, MadeGameActivity::class.java).putExtra(MadeGameActivity.EXTRA_ID, g.id)
                    .putExtra(MadeGameActivity.EXTRA_SEATS, seats).putExtra(MadeGameActivity.EXTRA_HUMANS, h).putExtra(MadeGameActivity.EXTRA_LEVEL, level.name))
            }.setNegativeButton(UiLang.s("रहने दें"), null).create()
        d.show()
    }

    private fun ask(a: GameHubActivity, title: String, pre: String, done: (String) -> Unit) {
        val e = EditText(a).apply { setText(pre); hint = UiLang.s("लिखें"); setTextColor(ClayTheme.t.text); setHintTextColor(ClayTheme.t.hint) }
        AlertDialog.Builder(a).setTitle(UiLang.s(title)).setView(e)
            .setPositiveButton(UiLang.s("ठीक")) { _, _ -> e.text.toString().trim().takeIf { it.length >= 2 }?.let(done) }
            .setNegativeButton(UiLang.s("रहने दें"), null).show()
    }

    private fun toast(a: GameHubActivity, t: String) = Toast.makeText(a, UiLang.s(t), Toast.LENGTH_LONG).show()
}
