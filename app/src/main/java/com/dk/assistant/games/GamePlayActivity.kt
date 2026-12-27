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
 */
class GamePlayActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }

    companion object {
        const val EXTRA_KIND = "kind"
        const val EXTRA_SEATS = "seats"
        const val EXTRA_HUMANS = "humans"
        const val EXTRA_LEVEL = "level"
        const val THINK_MS = 1_100L
    }

    private val ui = Handler(Looper.getMainLooper())
    private val rnd = Random.Default
    private lateinit var voice: GameVoice
    private lateinit var kind: GameKind
    private lateinit var seats: List<Seat>
    private lateinit var level: Level
    private lateinit var status: TextView
    private lateinit var diceTv: TextView
    private lateinit var rollBtn: TextView
    private lateinit var voiceBtn: TextView
    private lateinit var boardBox: FrameLayout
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ClayTheme.load(this)
        val k = ClayTheme.t
        window.statusBarColor = k.bg; window.navigationBarColor = k.bg
        kind = GameKind.of(intent.getStringExtra(EXTRA_KIND)) ?: run { finish(); return }
        val n = intent.getIntExtra(EXTRA_SEATS, kind.minSeats)
        seats = GameSetup.seats(kind, n, intent.getIntExtra(EXTRA_HUMANS, 1))
        level = Level.of(intent.getStringExtra(EXTRA_LEVEL))
        voice = GameVoice(this)

        val a = this
        val root = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(k.bg); val p = GameUi.dp(a, 14f); setPadding(p, p, p, p) }
        val head = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(GameUi.button(a, "‹") { finish() }.apply { contentDescription = UiLang.s("वापस") }, LinearLayout.LayoutParams(GameUi.dp(a, 50f), GameUi.dp(a, 50f)))
        head.addView(GameUi.text(a, kind.title, 19f, bold = true).apply { setPadding(GameUi.dp(a, 12f), 0, 0, 0); maxLines = 1 }, LinearLayout.LayoutParams(0, -2, 1f))
        voiceBtn = GameUi.button(a, "") {
            GameVoice.set(a, !GameVoice.on(a))
            if (!GameVoice.on(a)) { voice.stop() }
            paintVoice()
        }
        head.addView(voiceBtn, LinearLayout.LayoutParams(-2, GameUi.dp(a, 50f)))
        root.addView(head)
        paintVoice()
        status = GameUi.text(a, "", 15f, bold = true).apply { gravity = Gravity.CENTER; setPadding(0, GameUi.dp(a, 10f), 0, GameUi.dp(a, 6f)) }
        root.addView(status)
        boardBox = FrameLayout(a).apply { background = Clay.card(a); val p = GameUi.dp(a, 10f); setPadding(p, p, p, p) }
        root.addView(boardBox, LinearLayout.LayoutParams(-1, 0, 1f))
        val bar = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, GameUi.dp(a, 12f), 0, 0) }
        diceTv = GameUi.text(a, "", 30f, bold = true).apply { gravity = Gravity.CENTER; background = Clay.inset(a, 18f); contentDescription = UiLang.s("पासा") }
        bar.addView(diceTv, LinearLayout.LayoutParams(GameUi.dp(a, 64f), GameUi.dp(a, 56f)))
        rollBtn = GameUi.button(a, "पासा फेंकें", main = true) { humanRoll() }
        bar.addView(rollBtn, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = GameUi.dp(a, 10f) })
        bar.addView(GameUi.button(a, "नया खेल") { newGame() }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = GameUi.dp(a, 10f) })
        root.addView(bar)
        setContentView(root)
        newGame()
    }

    override fun onDestroy() {
        gen++
        ui.removeCallbacksAndMessages(null)
        if (::voice.isInitialized) { voice.shutdown() }
        super.onDestroy()
    }

    private fun paintVoice() { voiceBtn.text = UiLang.s(if (GameVoice.on(this)) "आवाज़: चालू" else "आवाज़: बंद") }

    private fun say(t: String, speak: Boolean = true) { status.text = UiLang.s(t); if (speak) voice.say(t) }

    private fun later(ms: Long, f: () -> Unit) { val g = gen; ui.postDelayed({ if (g == gen && !isFinishing) f() }, ms) }

    private fun manyDk() = seats.count { !it.human } > 1

    private fun seatName(i: Int): String = if (kind == GameKind.LUDO) "${Ludo.NAMES[Ludo.colorsFor(seats.size)[i]]} (${seats[i].name})" else seats[i].name

    private fun newGame() {
        gen++; ui.removeCallbacksAndMessages(null)
        turn = 0; over = false; sixes = 0; ludoDice = 0
        boardBox.removeAllViews()
        val lp = FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)
        when (kind) {
            GameKind.TTT -> { ttt = IntArray(9); tttView = TttView(this) { humanTtt(it) }.also { it.board = ttt }; boardBox.addView(tttView, lp) }
            GameKind.SNAKE -> { snake = IntArray(seats.size); snakeView = SnakeView(this).also { it.seats = seats.size; it.pos = snake }; boardBox.addView(snakeView, lp) }
            GameKind.LUDO -> {
                ludo = Ludo.State.new(Ludo.colorsFor(seats.size))
                ludoView = LudoView(this) { c, t -> humanLudo(c, t) }.also { it.state = ludo }
                boardBox.addView(ludoView, lp)
            }
        }
        diceTv.text = ""
        rollBtn.visibility = if (kind == GameKind.TTT) android.view.View.GONE else android.view.View.VISIBLE
        diceTv.visibility = rollBtn.visibility
        val dkLevel = if (seats.any { !it.human }) " DK की कठिनाई: ${level.hi}." else ""
        say("नया खेल शुरू.$dkLevel पहली बारी ${seatName(0)} की")
        startTurn()
    }

    private fun startTurn() {
        if (over) return
        val dk = !seats[turn].human
        rollBtn.isEnabled = !dk; rollBtn.alpha = if (dk) 0.5f else 1f
        if (kind == GameKind.TTT) tttView.enabledTap = !dk
        if (!dk) return
        later(THINK_MS) {
            when (kind) {
                GameKind.TTT -> dkTtt()
                GameKind.SNAKE -> rollSnake()
                GameKind.LUDO -> rollLudo()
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

    private fun humanRoll() {
        if (over || !seats[turn].human) return
        when (kind) {
            GameKind.SNAKE -> rollSnake()
            GameKind.LUDO -> if (ludoDice == 0) rollLudo() else toast("पहले चमकती गोटी चुनें")
            GameKind.TTT -> Unit
        }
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
    private fun rollSnake() {
        val d = rnd.nextInt(1, 7)
        diceTv.text = d.toString()
        if (d == 6) sixes++ else sixes = 0
        val m = SnakeLadder.move(snake[turn], d)
        snake = snake.copyOf().also { it[turn] = m.to }; snakeView.pos = snake
        val who = if (seats[turn].human || manyDk()) seatName(turn) else "मैं"
        say(SnakeLadder.say(m, who) + if (!m.won && SnakeLadder.extraTurn(d, sixes)) ". छह आया, एक और बारी" else "")
        if (m.won) { over = true; return }
        next(SnakeLadder.extraTurn(d, sixes))
    }

    // ------------------------------------------------------------------ Ludo
    private fun ludoColor() = ludo.colors[turn]

    private fun rollLudo() {
        val d = rnd.nextInt(1, 7)
        diceTv.text = d.toString()
        if (d == 6) sixes++ else sixes = 0
        val col = ludoColor()
        if (sixes >= 3) { sixes = 0; say("तीसरी बार छह - नियम से बारी ख़त्म"); next(false); return }
        val legal = Ludo.legal(ludo, col, d)
        if (legal.isEmpty()) {
            say("${seatName(turn)} को $d आया - कोई सही चाल नहीं", speak = !seats[turn].human)
            ludoDice = 0; next(false); return
        }
        ludoDice = d
        if (!seats[turn].human) {
            status.text = UiLang.s("$d आया - सोच रहा हूँ…")
            later(THINK_MS) { dkLudo() }
            return
        }
        if (legal.size == 1) { later(450) { doLudo(col, legal[0]) }; return }
        ludoView.movable = col to legal
        say("${seatName(turn)}: $d आया - चमकती गोटी चुनें", speak = false)
    }

    private fun humanLudo(col: Int, t: Int) {
        if (over || !seats[turn].human || col != ludoColor() || ludoDice == 0) return
        if (t !in Ludo.legal(ludo, col, ludoDice)) { toast("यह गोटी इस पासे पर नहीं चल सकती"); return }
        doLudo(col, t)
    }

    private fun dkLudo() {
        val ch = Ludo.choose(ludo, ludoColor(), ludoDice, level, rnd) ?: run { ludoDice = 0; next(false); return }
        val d = ludoDice
        doLudo(ludoColor(), ch.token, (if (manyDk()) "${seatName(turn)}: " else "") + "$d आया. ${ch.why}")
    }

    private fun doLudo(col: Int, t: Int, dkLine: String? = null) {
        val d = ludoDice
        val r = Ludo.play(ludo, col, t, d) ?: return   // नियम से बाहर = कुछ नहीं
        ludo = r.state; ludoDice = 0
        ludoView.movable = null; ludoView.state = ludo
        val dkSeat = { c: Int -> seats.getOrNull(ludo.colors.indexOf(c))?.human == false }
        val line = dkLine ?: when {
            r.captured.any { dkSeat(it.first) } -> "${seatName(turn)} ने मेरी गोटी काट दी - बढ़िया चाल!"
            r.captured.isNotEmpty() -> "${seatName(turn)} ने ${Ludo.NAMES[r.captured[0].first]} की गोटी काटी"
            r.reachedHome -> "${seatName(turn)} की गोटी घर पहुँची"
            r.from == Ludo.YARD -> "${seatName(turn)} ने गोटी बाहर निकाली"
            else -> "${seatName(turn)}: गोटी ${t + 1}, $d आगे"
        }
        say(line, speak = dkLine != null || seats.any { !it.human })
        Ludo.winner(ludo)?.let { w ->
            over = true
            val i = ludo.colors.indexOf(w)
            later(800) { say(if (seats[i].human) "${seatName(i)} जीत गए, चारों गोटियाँ घर! बधाई हो" else "मेरी चारों गोटियाँ घर पहुँच गईं - इस बार मैं जीता") }
            return
        }
        next(Ludo.extraTurn(d, r, sixes))
    }
}
