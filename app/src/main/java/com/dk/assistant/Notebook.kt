package com.dk.assistant

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject

/**
 * 7 दिसंबर 2026 (मालिक: "नोट करते जाओ, आख़िर में कितना हुआ बताओ; सामान की लिस्ट; इतने बजे / इस तारीख़ को क्या बोला था
 * खोजो; दिखाओ / WhatsApp पर भेजो"). Live tool `notebook` -> [liveTool]. जोड़ [NoteRules.total] से (AI का अंदाज़ा नहीं).
 */
object Notebook {
    const val EXTRA_BOOK = "nb_book"

    /** Live tool `notebook` (action: add / total / show / find / books / delete_last / clear / send) */
    fun liveTool(c: Context, a: JSONObject, now: Long = System.currentTimeMillis(), open: Boolean = true): String {
        val book = NoteRules.book(a.optString("book"))
        return when (a.optString("action").trim().lowercase()) {
            "total", "sum", "kitna" -> NoteRules.totalText(book, NoteDb.book(c, book))
            "show", "list", "read" -> show(c, book, open)
            "find", "search" -> NoteRules.findText(NoteRules.find(NoteDb.all(c), a.optString("query"), a.optString("date"),
                a.optString("hour").let { h -> ReminderRules.timeOf(h)?.first }, now))
            "books" -> NoteDb.books(c).let { b -> if (b.isEmpty()) "अभी कोई नोटबुक नहीं है।" else "आपकी नोटबुक: " + b.joinToString(", ") { "${it.first} (${it.second})" } }
            "delete_last", "undo" -> NoteDb.book(c, book).lastOrNull()?.let { NoteDb.delete(c, it.id); "आख़िरी नोट हटा दिया: ${it.text}" } ?: "\"$book\" में कुछ नहीं है।"
            "clear" -> if (!a.optBoolean("confirm")) "CONFIRM_BY_VOICE: पहले मालिक से पूछो \"पूरी '$book' मिटा दूँ?\" - हाँ बोलें तभी confirm=true के साथ फिर बुलाओ।"
                else "\"$book\" की ${NoteDb.clear(c, book)} एंट्री मिटा दीं।"
            "send", "share" -> {
                val notes = NoteDb.book(c, book)
                if (notes.isEmpty()) "\"$book\" में कुछ नहीं है - भेजने को कुछ नहीं।"
                else "MESSAGE READY. Now call whatsapp_task action=send_message with contact=\"${a.optString("contact")}\" (ask whom if empty) " +
                    "and exactly this message:\n" + NoteRules.shareText(book, notes)
            }
            else -> add(c, book, a.optString("entry").ifBlank { a.optString("text") }, a.opt("amount"), now)
        }
    }

    fun add(c: Context, book: String, entry: String, amount: Any?, now: Long = System.currentTimeMillis()): String {
        val text = entry.trim()
        if (text.isBlank()) return "क्या नोट करूँ? बोलिए।"
        val amt = when (amount) {
            is Number -> amount.toDouble().let { if (NoteRules.minus(text) && it > 0) -it else it }
            is String -> amount.trim().takeIf { it.isNotBlank() }?.let { NoteRules.amountIn(if (NoteRules.minus(text)) "$it घटा" else it) }
            else -> null
        } ?: NoteRules.amountFor(book, text)
        val n = NoteDb.add(c, NoteRules.Note(0, book, text.take(500), amt, now))
        if (n.id <= 0) return "नोट सेव नहीं हो पाया - एक बार फिर बोलिए।"
        return NoteRules.addedText(book, n, NoteDb.book(c, book).size)
    }

    fun show(c: Context, book: String, open: Boolean): String {
        val notes = NoteDb.book(c, book)
        if (notes.isEmpty()) return "\"$book\" में अभी कुछ नोट नहीं है।"
        if (open) try {
            c.startActivity(Intent(c, NotebookActivity::class.java).putExtra(EXTRA_BOOK, book).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { Quiet.note(e) }
        return (if (open) "SHOWN ON SCREEN. " else "") + NoteRules.listText(book, notes)
    }
}

/** "दिखाओ" = नोटबुक स्क्रीन पर (हर एंट्री + समय + कुल), शेयर / WhatsApp बटन */
class NotebookActivity : Activity() {
    private var book = NoteRules.DEFAULT_BOOK
    private lateinit var body: TextView
    private lateinit var title: TextView

    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(UiFit.wrap(newBase)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        book = intent.getStringExtra(Notebook.EXTRA_BOOK)?.takeIf { it.isNotBlank() } ?: NoteRules.DEFAULT_BOOK
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        title = TextView(this).apply { textSize = 22f; gravity = Gravity.START }
        body = TextView(this).apply { textSize = 17f; setTextIsSelectable(true); setLineSpacing(0f, 1.2f) }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Button(this).apply { text = "दूसरी नोटबुक"; setOnClickListener { pickBook() } })
        row.addView(Button(this).apply { text = "शेयर / WhatsApp"; setOnClickListener { share() } })
        root.addView(title); root.addView(row)
        root.addView(ScrollView(this).apply { addView(body) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        render()
    }

    private fun render() {
        title.text = "DK नोटबुक: $book"
        body.text = NoteRules.listText(book, NoteDb.book(this, book), withTime = true)
    }

    private fun pickBook() {
        val books = NoteDb.books(this).map { it.first }.ifEmpty { listOf(NoteRules.DEFAULT_BOOK) }
        android.app.AlertDialog.Builder(this).setTitle("कौन सी नोटबुक?")
            .setItems(books.toTypedArray()) { _, i -> book = books[i]; render() }.show()
    }

    private fun share() {
        val text = NoteRules.shareText(book, NoteDb.book(this, book))
        try { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "किसे भेजें?")) }
        catch (e: Exception) { Quiet.note(e) }
    }
}
