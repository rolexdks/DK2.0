package com.dk.assistant.games

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import com.dk.assistant.Prefs
import com.dk.assistant.UiLang
import com.dk.assistant.ui.Clay
import com.dk.assistant.ui.ClayTheme

/**
 * 27 दिसंबर 2026 (मालिक: "DK Game Hub - पहले से Ludo, साँप-सीढ़ी, Tic-Tac-Toe; हर game में DK के साथ या दोस्त के
 * साथ (एक ही फ़ोन); चार खिलाड़ी वाले में खाली जगह DK; कठिनाई आसान / मध्यम / कठिन").
 * खेल के नाम पर दबाओ = उसी कार्ड में तैयारी खुले (कौन खेलेगा, कितने, कठिनाई), फिर "खेलें".
 */
class GameHubActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }

    private lateinit var list: LinearLayout
    private var openKind: GameKind? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ClayTheme.load(this)
        val k = ClayTheme.t
        window.statusBarColor = k.bg; window.navigationBarColor = k.bg
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(k.bg)
            val p = GameUi.dp(this@GameHubActivity, 16f); setPadding(p, p, p, p)
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(GameUi.button(this, "‹", onClick = { finish() }).apply { contentDescription = UiLang.s("वापस") },
            LinearLayout.LayoutParams(GameUi.dp(this, 50f), GameUi.dp(this, 50f)))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(GameUi.dp(this@GameHubActivity, 14f), 0, 0, 0) }
        titles.addView(GameUi.text(this, "DK Game Hub", 22f, bold = true))
        titles.addView(GameUi.text(this, "DK के साथ या दोस्त के साथ, एक ही फ़ोन पर", 12.5f, color = k.sub))
        head.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(head)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(list); isFillViewport = true }, LinearLayout.LayoutParams(-1, 0, 1f).apply {
            topMargin = GameUi.dp(this@GameHubActivity, 8f)
        })
        setContentView(root)
        openKind = GameKind.of(intent.getStringExtra(EXTRA_OPEN))
        voice = GameVoice(this)
        // 28 दिसंबर 2026 (मालिक: "जैसे ही गेम ओपन करें, DK लाइव कनेक्ट है तो उसी टाइम पता चल जाए"): हाथ से खोला = DK पूछे कौन-सा खेल
        if (savedInstanceState == null && !intent.getBooleanExtra(GamePlayActivity.EXTRA_BY_VOICE, false)) tellLive()
    }

    override fun onResume() { super.onResume(); render() }

    private fun tellLive() {
        try {
            val live = com.dk.assistant.DKAccessibilityService.instance?.gemLive
            if (live?.canTalk() == true) live.visionNote(GameVoiceFlow.HUB_OPENED, evidence = false)
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    override fun onDestroy() { dkMic.cancel(); voice?.shutdown(); voice = null; super.onDestroy() }

    /** बनाने वाले कार्ड को फिर से बनाओ (लिखा हुआ बचा रहे) */
    fun refresh() { if (!isFinishing && !isDestroyed) render() }

    internal var voice: GameVoice? = null
    internal var heardInto: android.widget.EditText? = null
    // 2 जनवरी 2027 (मालिक: "गेम मोड में भी Google वाला नहीं, DK का मॉडल"): DK STT ([com.dk.assistant.DkMic]) - बोलते-बोलते खाने में
    private var micBase = ""
    private val dkMic by lazy {
        com.dk.assistant.DkMic(this,
            onText = { t -> heardInto?.let { e -> val v = com.dk.assistant.DictationRules.join(micBase, t); e.setText(v); e.setSelection(v.length) } },
            onDone = { t, note ->
                heardInto?.let { e -> val v = com.dk.assistant.DictationRules.join(micBase, t); e.setText(v); e.setSelection(v.length) }
                if (t.isBlank() && note != null) android.widget.Toast.makeText(this, note, android.widget.Toast.LENGTH_SHORT).show()
            })
    }

    /** 🎤: DK STT (हिंदी) - जो बोला वही खाने में; दोबारा टैप / चुप्पी = रुको */
    internal fun listen() {
        if (!dkMic.listening) micBase = heardInto?.text?.toString()?.trim().orEmpty()
        val wasOn = dkMic.listening
        if (!dkMic.toggle()) { android.widget.Toast.makeText(this, UiLang.s("माइक की इजाज़त दें, फिर दोबारा टैप करें"), android.widget.Toast.LENGTH_SHORT).show(); return }
        if (!wasOn && dkMic.listening) android.widget.Toast.makeText(this, UiLang.s("${com.dk.assistant.DkMicRules.STT_NAME} सुन रहा है... रोकने के लिए 🎤 फिर दबाएँ"), android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun render() {
        list.removeAllViews()
        list.addView(GameUi.text(this, "तैयार खेल", 13f, bold = true, color = ClayTheme.t.sub).apply { setPadding(4, GameUi.dp(this@GameHubActivity, 10f), 0, 0) })
        for (g in GameKind.values()) list.addView(gameCard(g), LinearLayout.LayoutParams(-1, -2).apply { topMargin = GameUi.dp(this@GameHubActivity, 12f) })
        GameMaking.cards(this, list)
    }

    private fun gameCard(g: GameKind): View {
        val a = this
        val card = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; background = Clay.card(a)
            val p = GameUi.dp(a, 18f); setPadding(p, p, p, p)
        }
        val head = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; isClickable = true; isFocusable = true
            contentDescription = g.title
            setOnClickListener { openKind = if (openKind == g) null else g; render() }
        }
        head.addView(GameUi.text(a, (if (openKind == g) "▴  " else "▾  ") + g.title, 18f, bold = true))
        head.addView(GameUi.text(a, g.sub, 12.5f, color = ClayTheme.t.gray))
        card.addView(head)
        if (openKind == g) setup(card, g)
        return card
    }

    /** तैयारी: पिछली बार का चुनाव याद (अपने-आप सहेजा) */
    private fun setup(card: LinearLayout, g: GameKind) {
        if (g != GameKind.TTT) { diceSetup(card, g); return }
        val a = this
        var mode = if (Prefs.str(a, "game_mode_${g.id}", Mode.DK.name) == Mode.FRIEND.name) Mode.FRIEND else Mode.DK
        var seats = pInt("game_seats_${g.id}", g.minSeats).coerceIn(g.minSeats, g.maxSeats)
        var humans = pInt("game_humans_${g.id}", 2)
        var level = Level.of(Prefs.str(a, "game_level_${g.id}", Level.MEDIUM.name))
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        fun save() = Prefs.edit(a) {
            putString("game_mode_${g.id}", mode.name); putInt("game_seats_${g.id}", seats)
            putInt("game_humans_${g.id}", humans); putString("game_level_${g.id}", level.name)
        }
        fun build() {
            box.removeAllViews()
            box.addView(GameUi.choices(a, "किसके साथ", Mode.values().map { it to it.hi }, mode) { mode = it; save(); build() })
            if (g.maxSeats > g.minSeats) box.addView(GameUi.choices(a, "कुल खिलाड़ी", (g.minSeats..g.maxSeats).map { it to "$it" }, seats) {
                seats = it; save(); build()
            })
            if (mode == Mode.FRIEND && seats > 2) box.addView(GameUi.choices(a, "इस फ़ोन पर कितने लोग (बाकी जगह DK)",
                (2..seats).map { it to "$it" }, GameSetup.humans(mode, seats, humans)) { humans = it; save(); build() })
            val h = GameSetup.humans(mode, seats, humans)
            val dks = seats - h
            if (dks > 0) box.addView(GameUi.choices(a, "DK की कठिनाई", Level.values().map { it to it.hi }, level) { level = it; save() })
            box.addView(GameUi.text(a, GameSetup.seats(g, seats, h).joinToString("  •  ") { it.name }, 12.5f, color = ClayTheme.t.sub).apply {
                setPadding(0, GameUi.dp(a, 10f), 0, 0)
            })
            box.addView(GameUi.button(a, "खेलें", main = true) {
                startActivity(Intent(a, GamePlayActivity::class.java).putExtra(GamePlayActivity.EXTRA_KIND, g.id)
                    .putExtra(GamePlayActivity.EXTRA_SEATS, seats).putExtra(GamePlayActivity.EXTRA_HUMANS, h)
                    .putExtra(GamePlayActivity.EXTRA_LEVEL, level.name))
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = GameUi.dp(a, 14f) })
        }
        build()
        card.addView(box)
    }

    /**
     * 27 दिसंबर 2026 (मालिक: "2, 3 या 4 खिलाड़ी चुनने दो. हर खिलाड़ी का नाम लिखने-बदलने का विकल्प, इंसान है या DK. नाम याद रहें").
     * Ludo / साँप-सीढ़ी: हर कुर्सी = रंग-बिंदु + नाम + इंसान / DK. सब याद (game_name_/game_dk_). कोई DK हो तभी कठिनाई.
     */
    private fun diceSetup(card: LinearLayout, g: GameKind) {
        val a = this
        val p = getSharedPreferences("dk_prefs", MODE_PRIVATE)
        var mode = if (Prefs.str(a, "game_mode_${g.id}", Mode.DK.name) == Mode.FRIEND.name) Mode.FRIEND else Mode.DK
        var seats = pInt("game_seats_${g.id}", g.minSeats).coerceIn(2, g.maxSeats)
        var level = Level.of(Prefs.str(a, "game_level_${g.id}", Level.MEDIUM.name))
        val names = Array(4) { i -> p.getString("game_name_${g.id}_$i", "") ?: "" }
        val dk = BooleanArray(4) { i -> if (p.contains("game_dk_${g.id}_$i")) p.getBoolean("game_dk_${g.id}_$i", false) else SeatPlan.defaultDk(mode, i) }
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        fun save() = Prefs.edit(a) {
            putString("game_mode_${g.id}", mode.name); putInt("game_seats_${g.id}", seats); putString("game_level_${g.id}", level.name)
            for (i in 0 until 4) { putString("game_name_${g.id}_$i", names[i]); putBoolean("game_dk_${g.id}_$i", dk[i]) }
        }
        fun plan() = SeatPlan.seats(g, seats, names.take(seats), dk.take(seats))
        lateinit var build: () -> Unit
        build = {
            box.removeAllViews()
            box.addView(GameUi.choices(a, "किसके साथ", Mode.values().map { it to it.hi }, mode) {
                mode = it; for (i in 0 until 4) dk[i] = SeatPlan.defaultDk(mode, i); save(); build()
            })
            box.addView(GameUi.choices(a, "कुल खिलाड़ी", (2..g.maxSeats).map { it to "$it" }, seats) { seats = it; save(); build() })
            val fixed = SeatPlan.fix(dk.take(seats))
            for (i in 0 until seats) { dk[i] = fixed[i] }
            for (i in 0 until seats) box.addView(seatRow(a, g, i, seats, names, dk, { save() }) { save(); build() })
            if (dk.take(seats).any { it }) box.addView(GameUi.choices(a, "DK की कठिनाई", Level.values().map { it to it.hi }, level) { level = it; save() })
            box.addView(GameUi.button(a, "खेलें", main = true) {
                save()
                val s = plan()
                startActivity(Intent(a, GamePlayActivity::class.java).putExtra(GamePlayActivity.EXTRA_KIND, g.id)
                    .putExtra(GamePlayActivity.EXTRA_SEATS, seats).putExtra(GamePlayActivity.EXTRA_HUMANS, s.count { it.human })
                    .putExtra(GamePlayActivity.EXTRA_NAMES, s.map { it.name }.toTypedArray())
                    .putExtra(GamePlayActivity.EXTRA_DK, s.map { !it.human }.toBooleanArray())
                    .putExtra(GamePlayActivity.EXTRA_LEVEL, level.name))
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = GameUi.dp(a, 14f) })
        }
        build()
        card.addView(box)
    }

    /** एक खिलाड़ी: रंग-बिंदु + नाम लिखने का खाना, नीचे इंसान / DK */
    private fun seatRow(a: AppCompatActivity, g: GameKind, i: Int, n: Int, names: Array<String>, dk: BooleanArray,
                        onName: () -> Unit, onKind: () -> Unit): View {
        val k = ClayTheme.t
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(0, GameUi.dp(a, 12f), 0, 0) }
        val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val color = GameColors.SEAT[SeatPlan.corner(n, i)]
        row.addView(View(a).apply {
            background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(color) }
            contentDescription = UiLang.s("खिलाड़ी ${i + 1} का रंग")
        }, LinearLayout.LayoutParams(GameUi.dp(a, 18f), GameUi.dp(a, 18f)).apply { marginEnd = GameUi.dp(a, 10f) })
        val edit = android.widget.EditText(a).apply {
            setText(names[i]); hint = UiLang.s(SeatPlan.defaultName(dk.take(n), i))
            textSize = 15f; setTextColor(k.text); setHintTextColor(k.sub); isSingleLine = true
            filters = arrayOf(android.text.InputFilter.LengthFilter(SeatPlan.MAX_NAME))
            background = Clay.inset(a, 16f, 3f); val pd = GameUi.dp(a, 12f); setPadding(pd, pd, pd, pd)
            minHeight = GameUi.dp(a, 48f)
            contentDescription = UiLang.s("खिलाड़ी ${i + 1} का नाम")
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) { /* सिर्फ़ बाद वाला चाहिए */ }
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) { /* सिर्फ़ बाद वाला चाहिए */ }
                override fun afterTextChanged(s: android.text.Editable?) { names[i] = s?.toString() ?: ""; onName() }
            })
        }
        row.addView(edit, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(row)
        col.addView(GameUi.choices(a, "खिलाड़ी ${i + 1}", listOf(false to "इंसान", true to "DK"), dk[i]) { v ->
            dk[i] = v; onKind()
        })
        return col
    }

    private fun pInt(key: String, def: Int): Int =
        try { getSharedPreferences("dk_prefs", MODE_PRIVATE).getInt(key, def) } catch (e: Exception) { com.dk.assistant.Quiet.note(e); def }

    companion object {
        const val EXTRA_OPEN = "open_game"
    }
}
