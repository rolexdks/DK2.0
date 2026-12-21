package com.dk.assistant.worklog

import android.content.Context
import com.dk.assistant.worklog.WorkLogCore.Entry
import com.dk.assistant.worklog.WorkLogCore.Outcome
import java.io.File

/**
 * 21 दिसंबर 2026 (मालिक): "DK वर्क लॉग" - सिर्फ़ बड़े काम (कई कदम / कई काम एक साथ / DK कंप्यूटर ब्राउज़र).
 * हर धारा ([WorkLogCore.AGENT] / QUEUE / PC) में एक चलता काम; ख़त्म होते ही फ़ाइल में block (आख़िरी 40).
 * कोई भी गड़बड़ी यहाँ = असली काम कभी न रुके (सब try में).
 */
object WorkLog {
    private const val FILE = "dk_work_log.txt"
    private val live = HashMap<String, Entry>()
    @Volatile private var app: Context? = null

    /** आख़िरी "नहीं हुआ" (Live के झूठ पकड़ने के लिए) */
    @Volatile var badGoal = ""; private set
    @Volatile var badReason = ""; private set
    @Volatile var badAt = 0L; private set
    @Volatile var okAt = 0L; private set

    private fun now() = System.currentTimeMillis()
    private fun file(c: Context) = File(c.filesDir, FILE)

    /** नया काम (उसी धारा का पुराना = "रोका गया"). लौटा token [end] को दो - ताकि पुराना काम नए को बंद न करे */
    fun begin(c: Context, ch: String, goal: String, source: String = ""): Any? = try {
        app = c.applicationContext
        val e = Entry(ch, WorkLogCore.clean(goal, 300), source, now())
        synchronized(live) { live.put(ch, e) }?.let { finish(it, null, cancelled = true) }
        e
    } catch (_: Throwable) { null }

    /** स्क्रीन पढ़कर काम हो रहा है (सिर्फ़ ऐसे काम वर्क लॉग में) */
    fun screen(ch: String) = safe { synchronized(live) { live[ch]?.screen = true } }

    fun note(ch: String, kind: String, text: String, ok: Boolean? = null) = safe {
        synchronized(live) { live[ch]?.let { WorkLogCore.step(it, now(), kind, text, ok) } }
    }

    fun action(ch: String, what: String, result: String) = safe {
        synchronized(live) { live[ch]?.let { WorkLogCore.action(it, now(), what, result) } }
    }

    fun said(ch: String, text: String) = safe {
        synchronized(live) { live[ch]?.takeIf { text.isNotBlank() }?.let { it.said = WorkLogCore.clean(text, 300) } }
    }

    /** DK ने खुद कहा "नहीं हुआ" - कारण याद रखो */
    fun fail(ch: String, reason: String) = safe {
        synchronized(live) { live[ch]?.takeIf { !it.failed }?.let { it.failed = true; it.reason = WorkLogCore.clean(reason, 300) } }
    }

    fun end(ch: String, token: Any? = null, failReason: String? = null, cancelled: Boolean = false, asked: Boolean = false) = safe {
        val e = synchronized(live) { live[ch]?.takeIf { token == null || it === token }?.also { live.remove(ch) } } ?: return@safe
        finish(e, failReason ?: e.reason.takeIf { e.failed }, cancelled, asked)
    }

    private fun finish(e: Entry, failReason: String?, cancelled: Boolean, asked: Boolean = false) {
        WorkLogCore.close(e, now(), failReason, cancelled, asked)
        if (!WorkLogCore.keep(e)) return
        when (e.outcome) {
            Outcome.NOT_DONE, Outcome.UNVERIFIED -> { badGoal = e.goal; badReason = e.reason; badAt = e.endAt }
            Outcome.DONE -> okAt = e.endAt
            else -> Unit
        }
        val c = app ?: return
        synchronized(this) {
            val f = file(c)
            val old = if (f.exists()) f.readText() else ""
            val n = WorkLogCore.blocks(old).size + 1
            f.writeText(WorkLogCore.append(old, WorkLogCore.format(e, n, now())))
        }
    }

    /** Live: DK का जवाब "हो गया" पर पिछला काम नहीं हुआ = सुधार नोट (और लॉग में दर्ज) */
    fun lieNote(reply: String): String? = try {
        WorkLogCore.lieNote(reply, badGoal, badReason, badAt, okAt, now())?.also {
            app?.let { c -> synchronized(this) {
                val f = file(c)
                val old = if (f.exists()) f.readText() else ""
                f.writeText(WorkLogCore.append(old, "⚠ सच-जाँच (DK Live): काम \"${badGoal.take(120)}\" नहीं हुआ था, पर DK ने कहा: \"${WorkLogCore.clean(reply, 160)}\" → DK से सुधार करवाया"))
            } }
            badAt = 0L      // एक बार ही सुधारो
        }
    } catch (_: Throwable) { null }

    /** स्क्रीन पर दिखाने / कॉपी के लिए - सबसे नया ऊपर, चल रहे काम सबसे ऊपर */
    fun text(c: Context): String = try {
        val saved = synchronized(this) { file(c).takeIf { it.exists() }?.readText() ?: "" }
        val running = synchronized(live) { live.values.filter { it.screen || it.ch != WorkLogCore.AGENT }.map { WorkLogCore.format(it, 0, now()) } }
        val all = running + WorkLogCore.blocks(saved).asReversed()
        if (all.isEmpty()) "अभी कोई बड़ा काम नहीं हुआ। (कई कदम वाला काम - ब्राउज़र, खोज, टाइप, कार्ट में डालना, या एक साथ कई काम - होते ही यहाँ दिखेगा)"
        else all.joinToString("\n\n")
    } catch (e: Throwable) { "वर्क लॉग पढ़ नहीं पाया: ${e.message}" }

    fun clear(c: Context) = safe { synchronized(this) { file(c).delete() } }

    private inline fun safe(f: () -> Unit) { try { f() } catch (ignored: Throwable) { com.dk.assistant.Quiet.note(ignored) } }
}
