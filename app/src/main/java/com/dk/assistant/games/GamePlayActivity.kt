package com.dk.assistant.games

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.dk.assistant.UiLang
import com.dk.assistant.ui.Clay
import com.dk.assistant.ui.ClayTheme
import kotlin.random.Random

/**
 * 27 दिसंबर 2026 (मालिक: "नियम और चाल की जाँच app के code से हो. DK सिर्फ़ सही चालों में से चुने. DK हर चाल देखे,
 * सोचकर खेले और हिंदी में बोलकर बताए. आवाज़ बंद करने का बटन हो").
 * हर चाल [TicTacToe] / [SnakeLadder] / [Ludo] से जाँची जाती है; DK की बारी = थोड़ा रुककर (सोचना) उन्हीं की सही चालों में से.
 *
 * 27 दिसंबर 2026 (मालिक: Ludo / साँप-सीढ़ी सुधार): हर कोने पर खिलाड़ी के रंग का पासे का डिब्बा ([DiceBox]) - नीचे का बड़ा
 * "पासा फेंकें" बटन और अलग अंक-डिब्बा हटा. पासा [GameDice] (सचमुच यादृच्छिक). DK सिर्फ़ अपनी बारी पर अपना पासा / अपनी गोटी;
 * इंसान अपनी गोटी खुद छूकर. गोटी खाना-दर-खाना. आवाज़ = DK की लाइव आवाज़ ([GameTalk]), बिना इंटरनेट फ़ोन की आवाज़ + साफ़ सूचना.
 * जीत = पटाखे / कतरनें / संगीत ([CelebrateView], [GameSfx]) + सबके स्थान.
 */
class GamePlayActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }

    companion object {
        const val EXTRA_KIND = "kind"
        const val EXTRA_SEATS = "seats"
        const val EXTRA_HUMANS = "humans"
        const val EXTRA_LEVEL = "level"
        /** 27 दिसंबर 2026: हर कुर्सी का नाम / DK है या नहीं (Game Hub से) */
        const val EXTRA_NAMES = "names"
        const val EXTRA_DK = "dk"
        /** 28 दिसंबर 2026: बोलकर शुरू किया ([GameVoiceFlow]) */
        const val EXTRA_BY_VOICE = "by_voice"
        const val THINK_MS = 1_100L
        const val STEP_MS = 170L
        const val FLY_MS = 900L
    }

    private val ui = Handler(Looper.getMainLooper())
    private val rnd = Random.Default
    private lateinit var talk: GameTalk
    private lateinit var kind: GameKind
    private lateinit var seats: List<Seat>
    private lateinit var level: Level
    private lateinit var status: TextView
    private lateinit var banner: TextView
    private lateinit var voiceBtn: TextView
    private lateinit var boardBox: FrameLayout
    private lateinit var tableHolder: FrameLayout
    private lateinit var overlayRoot: FrameLayout
    private var overlay: android.view.View? = null
    /** कुर्सी -> उसका पासे का डिब्बा (Ludo / साँप-सीढ़ी) */
    private var boxes: Array<DiceBox?> = emptyArray()
    private var turn = 0
    private var over = false
    private var sixes = 0
    private var gen = 0   // नया खेल = पुराने रुके काम रद्द

    // खेलों की हालत
    private var ttt = IntArray(9)
    private lateinit var tttView: TttView
    private var snake = IntArray(4)
    private lateinit var snakeView: SnakeView
    private lateinit var ludo: Ludo.State
    private lateinit var ludoView: LudoView
    private var ludoDice = 0

    private fun hasDice() = kind != GameKind.TTT
    private fun seatColor(i: Int) = GameColors.SEAT[SeatPlan.corner(seats.size, i)]

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ClayTheme.load(this)
        val k = ClayTheme.t
        window.statusBarColor = k.bg; window.navigationBarColor = k.bg
        kind = GameKind.of(intent.getStringExtra(EXTRA_KIND)) ?: run { finish(); return }
        val n = intent.getIntExtra(EXTRA_SEATS, kind.minSeats)
        val names = intent.getStringArrayExtra(EXTRA_NAMES)
        // shell (am start) में boolean-सूची नहीं होती - वहाँ "true"/"false" वाली String-सूची भी मानो
        val dk = intent.getBooleanArrayExtra(EXTRA_DK) ?: intent.getStringArrayExtra(EXTRA_DK)?.map { it.trim() == "true" }?.toBooleanArray()
        seats = if (kind != GameKind.TTT && dk != null) SeatPlan.seats(kind, n, names?.toList() ?: emptyList(), dk.toList())
            else GameSetup.seats(kind, n, intent.getIntExtra(EXTRA_HUMANS, 1))
        level = Level.of(intent.getStringExtra(EXTRA_LEVEL))

        val a = this
        overlayRoot = FrameLayout(a).apply { setBackgroundColor(k.bg) }
        val root = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; val p = GameUi.dp(a, 14f); setPadding(p, p, p, p) }
        overlayRoot.addView(root, FrameLayout.LayoutParams(-1, -1))
        val head = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(GameUi.button(a, "‹") { finish() }.apply { contentDescription = UiLang.s("वापस") }, LinearLayout.LayoutParams(GameUi.dp(a, 50f), GameUi.dp(a, 50f)))
        head.addView(GameUi.text(a, kind.title, 19f, bold = true).apply { setPadding(GameUi.dp(a, 12f), 0, 0, 0); maxLines = 2 }, LinearLayout.LayoutParams(0, -2, 1f))
        voiceBtn = GameUi.button(a, "") {
            GameVoice.set(a, !GameVoice.on(a))
            talk.voiceChanged(GameLiveRules.intro(kind, seats, level))
            paintVoice()
        }
        head.addView(voiceBtn, LinearLayout.LayoutParams(-2, GameUi.dp(a, 50f)))
        root.addView(head)
        status = GameUi.text(a, "", 15f, bold = true).apply { gravity = Gravity.CENTER; setPadding(0, GameUi.dp(a, 8f), 0, GameUi.dp(a, 2f)) }
        root.addView(status)
        banner = GameUi.text(a, "", 12.5f, color = k.sub).apply { gravity = Gravity.CENTER; visibility = android.view.View.GONE; setPadding(0, 0, 0, GameUi.dp(a, 4f)) }
        root.addView(banner)
        boardBox = FrameLayout(a).apply { background = Clay.card(a); val p = GameUi.dp(a, if (hasDice()) 6f else 10f); setPadding(p, p, p, p) }
        tableHolder = FrameLayout(a)
        root.addView(tableHolder, LinearLayout.LayoutParams(-1, 0, 1f))
        val bar = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, GameUi.dp(a, 10f), 0, 0) }
        bar.addView(GameUi.button(a, "नया खेल") { newGame() }, LinearLayout.LayoutParams(-2, -2))
        root.addView(bar)
        setContentView(overlayRoot)
        talk = GameTalk(this) { t -> banner.text = t?.let { UiLang.s(it) } ?: ""; banner.visibility = if (t == null) android.view.View.GONE else android.view.View.VISIBLE }
        paintVoice()
        buildTable()
        talk.begin(GameLiveRules.intro(kind, seats, level))
        newGame()
    }

    /** पट + कोनों के डिब्बे */
    private fun buildTable() {
        tableHolder.removeAllViews()
        if (!hasDice()) { tableHolder.addView(boardBox, FrameLayout.LayoutParams(-1, -1)); return }
        boxes = Array(seats.size) { i ->
            DiceBox(this, seatColor(i)) { roll() }.apply { name = seats[i].name }
        }
        val corners = arrayOfNulls<android.view.View>(4)
        seats.indices.forEach { corners[SeatPlan.corner(seats.size, it)] = boxes[it] }
        tableHolder.addView(GameTable(this, boardBox, corners), FrameLayout.LayoutParams(-1, -1))
    }

    override fun onDestroy() {
        gen++
        ui.removeCallbacksAndMessages(null)
        if (::talk.isInitialized) { talk.close() }
        super.onDestroy()
    }

    private fun paintVoice() { voiceBtn.text = UiLang.s(if (GameVoice.on(this)) "आवाज़: चालू" else "आवाज़: बंद") }

    /** स्क्रीन पर पंक्ति; [speak] = बोलने लायक (Live को पूरी हालत हमेशा, बोलने का संकेत सिर्फ़ [speak] पर) */
    private fun say(t: String, speak: Boolean = true, event: String = t) {
        status.text = UiLang.s(t)
        val next = if (over) null else seatName(turn)
        // 28 दिसंबर 2026: Live = हर चाल पर दोस्त की तरह टिप्पणी ([GameLiveRules.FRIEND]); बिना Live = पहले जैसा
        talk.moved(t, GameLiveRules.update(kind, seats, boardText(), event, next, GameLiveRules.speakNow(talk.route, speak)), speak)
    }

    private fun boardText(): String = when (kind) {
        GameKind.LUDO -> if (::ludo.isInitialized) GameLiveRules.ludoBoard(ludo) { seatName(it) } else ""
        GameKind.SNAKE -> GameLiveRules.snakeBoard(snake) { seatName(it) }
        GameKind.TTT -> ttt.joinToString("") { when (it) { 1 -> "X"; 2 -> "O"; else -> "." } }.chunked(3).joinToString("/")
    }

    private fun later(ms: Long, f: () -> Unit) { val g = gen; ui.postDelayed({ if (g == gen && !isFinishing) f() }, ms) }

    private fun manyDk() = seats.count { !it.human } > 1

    private fun seatName(i: Int): String = seats[i].name

    private fun newGame() {
        gen++; ui.removeCallbacksAndMessages(null)
        turn = 0; over = false; sixes = 0; ludoDice = 0
        overlay?.let { overlayRoot.removeView(it) }; overlay = null
        boardBox.removeAllViews()
        val lp = FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)
        when (kind) {
            GameKind.TTT -> { ttt = IntArray(9); tttView = TttView(this) { humanTtt(it) }.also { it.board = ttt }; boardBox.addView(tttView, lp) }
            GameKind.SNAKE -> {
                snake = IntArray(seats.size)
                snakeView = SnakeView(this).also { it.seats = seats.size; it.colors = IntArray(seats.size) { i -> seatColor(i) }; it.pos = snake }
                boardBox.addView(snakeView, lp)
            }
            GameKind.LUDO -> {
                ludo = Ludo.State.new(Ludo.colorsFor(seats.size))
                ludoView = LudoView(this) { c, t -> humanLudo(c, t) }.also { it.state = ludo }
                boardBox.addView(ludoView, lp)
            }
        }
        boxes.forEach { it?.place = null }
        val dkLevel = if (seats.any { !it.human }) " DK की कठिनाई: ${level.hi}." else ""
        say("नया खेल शुरू.$dkLevel पहली बारी ${seatName(0)} की", event = "new game started")
        startTurn()
    }

    private fun startTurn() {
        if (over) return
        val dk = !seats[turn].human
        boxes.forEachIndexed { i, b -> b?.active = i == turn; b?.tappable = i == turn && !dk }
        if (kind == GameKind.TTT) tttView.enabledTap = !dk
        if (!dk) {
            if (hasDice()) status.text = UiLang.s("${seatName(turn)} की बारी - अपना पासा छुएँ")
            return
        }
        // DK सिर्फ़ अपनी बारी पर, अपने डिब्बे से
        later(THINK_MS) {
            when (kind) {
                GameKind.TTT -> dkTtt()
                GameKind.SNAKE, GameKind.LUDO -> roll()
            }
        }
    }

    private fun next(extra: Boolean) {
        if (over) return
        if (!extra) { turn = (turn + 1) % seats.size; sixes = 0 }
        later(if (extra) 500L else 900L) {
            if (!extra) { status.text = UiLang.s("${seatName(turn)} की बारी") }
            startTurn()
        }
    }

    /** बारी वाले का पासा: अंक [GameDice] से, डिब्बे में घूमकर रुके */
    private fun roll() {
        if (over || !hasDice()) return
        val box = boxes.getOrNull(turn) ?: return
        boxes.forEach { it?.tappable = false }
        if (kind == GameKind.LUDO && ludoDice != 0) return
        val d = GameDice.roll()
        val g = gen
        box.roll(d) { if (g == gen && !isFinishing) { if (kind == GameKind.SNAKE) rolledSnake(d) else rolledLudo(d) } }
    }

    private fun toast(t: String) = Toast.makeText(this, UiLang.s(t), Toast.LENGTH_SHORT).show()

    // ------------------------------------------------------------------ Tic-Tac-Toe
    private fun mark(i: Int) = i + 1   // कुर्सी 0 = X (1), कुर्सी 1 = O (2)

    private fun humanTtt(cell: Int) {
        if (over || !seats[turn].human) return
        val nb = TicTacToe.play(ttt, cell, mark(turn)) ?: run { toast("यह खाना भरा है - कोई खाली खाना चुनें"); return }
        val foe = 3 - mark(turn)
        val blocked = TicTacToe.winningMove(ttt, foe) == cell
        ttt = nb; tttView.board = nb
        val dkWatching = seats.any { !it.human }
        val line = when {
            TicTacToe.winner(nb) != 0 -> ""
            dkWatching && blocked -> "${seatName(turn)} ने ${TicTacToe.cellName(cell)} लेकर मेरी लाइन रोक दी, अच्छी चाल"
            dkWatching && TicTacToe.winningMove(nb, mark(turn)) != null -> "${seatName(turn)} ने ${TicTacToe.cellName(cell)} लिया. ध्यान देना होगा, एक लाइन बनने वाली है"
            else -> "${seatName(turn)} ने ${TicTacToe.cellName(cell)} लिया"
        }
        if (line.isNotEmpty()) say(line, speak = dkWatching)
        afterTtt()
    }

    private fun dkTtt() {
        val ch = TicTacToe.choose(ttt, mark(turn), level, rnd) ?: return
        ttt = TicTacToe.play(ttt, ch.cell, mark(turn)) ?: return
        tttView.board = ttt
        say("मैंने ${TicTacToe.cellName(ch.cell)} लिया - ${ch.why}")
        afterTtt()
    }

    private fun afterTtt() {
        when (val w = TicTacToe.winner(ttt)) {
            0 -> next(false)
            TicTacToe.DRAW -> { over = true; later(700) { say("खेल बराबरी पर ख़त्म. बहुत बढ़िया खेला!") } }
            else -> { over = true; val i = w - 1; later(700) { say(if (seats[i].human) "${seatName(i)} जीत गए, बधाई हो!" else "इस बार मैं जीत गया. एक और खेलें?") } }
        }
    }

    // ------------------------------------------------------------------ साँप-सीढ़ी
    private fun who(i: Int) = if (seats[i].human || manyDk()) seatName(i) else "मैं"

    private fun rolledSnake(d: Int) {
        if (d == 6) sixes++ else sixes = 0
        val me = turn
        val m = SnakeLadder.move(snake[me], d)
        val steps = if (m.blocked) emptyList() else ((m.from + 1)..m.landed).toList()
        fun finish() {
            snake = snake.copyOf().also { it[me] = m.to }; snakeView.pos = snake
            val extra = !m.won && SnakeLadder.extraTurn(d, sixes)
            val line = SnakeLadder.say(m, who(me)) + if (extra) ". छह आया, एक और बारी" else ""
            if (m.won) { over = true; say(line, event = "${seatName(me)} won"); celebrate(me); return }
            say(line, speak = !seats[me].human || m.ladder || m.snake || d == 6, event = "${seatName(me)} rolled $d: ${m.from} -> ${m.to}")
            next(extra)
        }
        fun fly() {
            if (!m.ladder && !m.snake) { finish(); return }
            GameSfx.play(if (m.ladder) GameSfx.Kind.LADDER else GameSfx.Kind.SNAKE)
            snakeView.fly = me to (m.landed to m.to)
            val g = gen
            android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = FLY_MS; interpolator = android.view.animation.AccelerateDecelerateInterpolator()
                addUpdateListener { if (g == gen) snakeView.flyT = it.animatedValue as Float }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(an: android.animation.Animator) {
                        if (g == gen && !isFinishing) { snakeView.fly = null; finish() }
                    }
                })
                start()
            }
        }
        if (steps.isEmpty()) { fly(); return }
        steps.forEachIndexed { i, sq ->
            later(STEP_MS * (i + 1)) {
                snake = snake.copyOf().also { it[me] = sq }; snakeView.pos = snake
                GameSfx.play(GameSfx.Kind.STEP)
                if (i == steps.lastIndex) later(220) { fly() }
            }
        }
    }

    // ------------------------------------------------------------------ Ludo
    private fun ludoColor() = ludo.colors[turn]

    private fun rolledLudo(d: Int) {
        if (d == 6) sixes++ else sixes = 0
        val col = ludoColor()
        if (sixes >= 3) { sixes = 0; say("तीसरी बार छह - नियम से बारी ख़त्म", event = "third six, turn lost"); next(false); return }
        val legal = Ludo.legal(ludo, col, d)
        if (legal.isEmpty()) {
            say("${seatName(turn)} को $d आया - कोई सही चाल नहीं", speak = !seats[turn].human, event = "${seatName(turn)} rolled $d, no legal move")
            ludoDice = 0; next(false); return
        }
        ludoDice = d
        if (!seats[turn].human) {
            status.text = UiLang.s("$d आया - सोच रहा हूँ…")
            later(THINK_MS) { dkLudo() }
            return
        }
        // इंसान अपनी गोटी खुद छूकर चलाए (एक ही चाल हो तब भी) - चल सकने वाली उछलें
        ludoView.movable = col to legal
        status.text = UiLang.s("${seatName(turn)}: $d आया - उछलती गोटी छुएँ")
    }

    private fun humanLudo(col: Int, t: Int) {
        if (over || !seats[turn].human || col != ludoColor() || ludoDice == 0) return
        if (t !in Ludo.legal(ludo, col, ludoDice)) { toast("यह गोटी इस पासे पर नहीं चल सकती"); return }
        doLudo(col, t)
    }

    private fun dkLudo() {
        if (seats[turn].human) return   // DK कभी इंसान की गोटी न चलाए
        val ch = Ludo.choose(ludo, ludoColor(), ludoDice, level, rnd) ?: run { ludoDice = 0; next(false); return }
        val d = ludoDice
        doLudo(ludoColor(), ch.token, (if (manyDk()) "${seatName(turn)}: " else "") + "$d आया. ${ch.why}")
    }

    private fun doLudo(col: Int, t: Int, dkLine: String? = null) {
        val d = ludoDice
        val r = Ludo.play(ludo, col, t, d) ?: return   // नियम से बाहर = कुछ नहीं
        ludoDice = 0
        ludoView.movable = null
        val me = turn
        // खाना-दर-खाना
        val path = if (r.from == Ludo.YARD) listOf(0) else ((r.from + 1)..r.to).toList()
        path.forEachIndexed { i, step ->
            later(STEP_MS * i) {
                val tmp = ludo.copy(); tmp.pos[col][t] = step; ludoView.state = tmp
                GameSfx.play(GameSfx.Kind.STEP)
            }
        }
        later(STEP_MS * path.size + 60) { landLudo(me, col, t, d, r, dkLine) }
    }

    private fun landLudo(me: Int, col: Int, t: Int, d: Int, r: Ludo.Result, dkLine: String?) {
        ludo = r.state; ludoView.state = ludo
        if (r.captured.isNotEmpty()) GameSfx.play(GameSfx.Kind.CAPTURE) else if (r.reachedHome) GameSfx.play(GameSfx.Kind.HOME)
        val dkSeat = { c: Int -> seats.getOrNull(ludo.colors.indexOf(c))?.human == false }
        val line = dkLine ?: when {
            r.captured.any { dkSeat(it.first) } && !manyDk() -> "${seatName(me)} ने मेरी गोटी काट दी - बढ़िया चाल!"
            r.captured.isNotEmpty() -> "${seatName(me)} ने ${seatName(ludo.colors.indexOf(r.captured[0].first))} की गोटी काटी"
            r.reachedHome -> "${seatName(me)} की गोटी घर पहुँची"
            r.from == Ludo.YARD -> "${seatName(me)} ने गोटी बाहर निकाली"
            else -> "${seatName(me)}: गोटी ${t + 1}, $d आगे"
        }
        val event = "${seatName(me)} (${Ludo.NAMES[col]}) rolled $d, token ${t + 1}: ${r.from} -> ${r.to}" +
            (if (r.captured.isNotEmpty()) ", captured " + r.captured.joinToString { seatName(ludo.colors.indexOf(it.first)) } else "") +
            (if (r.reachedHome) ", reached home" else "")
        val loud = dkLine != null || r.captured.isNotEmpty() || r.reachedHome || d == 6
        Ludo.winner(ludo)?.let { w ->
            over = true
            say(line, event = event)
            celebrate(ludo.colors.indexOf(w))
            return
        }
        say(line, speak = loud, event = event)
        next(Ludo.extraTurn(d, r, sixes))
    }

    // ------------------------------------------------------------------ जीत का जश्न
    private fun celebrate(winner: Int) {
        val places = if (kind == GameKind.LUDO) GameRank.ludo(ludo, ludo.colors[winner]) else GameRank.snake(snake, winner)
        boxes.forEachIndexed { i, b -> b?.active = false; b?.tappable = false; b?.place = GameRank.WORDS.getOrElse(places[i]) { "" } }
        val order = seats.indices.sortedBy { places[it] }
        val placeText = order.joinToString("  •  ") { "${GameRank.WORDS.getOrElse(places[it]) { "" }}: ${seatName(it)}" }
        GameSfx.play(GameSfx.Kind.WIN)
        val win = seats[winner]
        talk.moved(if (win.human) "${win.name} जीत गए! बधाई हो" else "${win.name} जीत गया!",
            GameLiveRules.end(win.name, order.joinToString { "${places[it] + 1}. ${seatName(it)}" }), true)
        val a = this
        val k = ClayTheme.t
        val o = FrameLayout(a).apply { isClickable = false }
        val fx = CelebrateView(a)
        o.addView(fx, FrameLayout.LayoutParams(-1, -1))
        val card = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; background = Clay.card(a)
            val p = GameUi.dp(a, 22f); setPadding(p, p, p, p)
            isClickable = true
        }
        card.addView(GameUi.text(a, "विजेता", 15f, bold = true, color = k.sub).apply { gravity = Gravity.CENTER })
        card.addView(GameUi.text(a, win.name, 32f, bold = true, color = seatColor(winner)).apply { gravity = Gravity.CENTER; setPadding(0, GameUi.dp(a, 4f), 0, GameUi.dp(a, 8f)) })
        card.addView(GameUi.text(a, placeText, 14f, color = k.text).apply { gravity = Gravity.CENTER })
        card.addView(GameUi.button(a, "फिर खेलो", main = true) { newGame() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = GameUi.dp(a, 16f) })
        val w = minOf(resources.displayMetrics.widthPixels - GameUi.dp(a, 48f), GameUi.dp(a, 420f))
        o.addView(card, FrameLayout.LayoutParams(w, -2, Gravity.CENTER))
        overlay = o
        overlayRoot.addView(o, FrameLayout.LayoutParams(-1, -1))
        card.alpha = 0f; card.scaleX = 0.7f; card.scaleY = 0.7f
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(android.view.animation.OvershootInterpolator()).start()
        fx.post { fx.go() }
        status.text = UiLang.s("${win.name} जीत गए!")
    }
}
