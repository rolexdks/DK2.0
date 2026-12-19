package com.dk.assistant.agent.learn

import android.content.Context
import com.dk.assistant.DKLog
import com.dk.assistant.Memory
import com.dk.assistant.SafeFile
import com.dk.assistant.plus.FeatureFlags
import java.io.File

/**
 * 19 दिसंबर 2026 (मालिक: Self-Reflection + लोकल मेमोरी): एजेंट की सीख फ़ोन के अंदर (filesDir/[FILE]) - कहीं भेजी नहीं जाती.
 * इनकॉग्निटो चालू या "Personalized Memory" बंद = न पढ़ो, न लिखो. Settings → AI दिमाग → "एजेंट की सीख" से देखना / मिटाना.
 * नियम [LessonCore] में (pure).
 */
object AgentLessons {
    const val FILE = "dk_agent_lessons.json"

    private fun file(c: Context) = File(c.applicationContext.filesDir, FILE)

    /** सीखना चालू? (इनकॉग्निटो / निजी याद बंद = नहीं) */
    fun active(c: Context): Boolean = try {
        !FeatureFlags.on(c, FeatureFlags.INCOGNITO) && Memory.personalOn(c)
    } catch (e: Exception) { com.dk.assistant.Quiet.note(e); false }

    @Synchronized fun all(c: Context): List<LessonCore.Lesson> =
        if (!active(c)) emptyList() else LessonCore.decode(SafeFile.read(file(c)))

    @Synchronized fun add(c: Context, l: LessonCore.Lesson) {
        if (!active(c) || l.key.isBlank()) return
        try {
            SafeFile.write(file(c), LessonCore.encode(LessonCore.merge(LessonCore.decode(SafeFile.read(file(c))), l)))
            DKLog.d("सीख • " + LessonCore.hindi(l))
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    @Synchronized fun clear(c: Context) = SafeFile.delete(file(c))

    /** चरण 1: मालिक की प्रोफ़ाइल (Memory की पक्की बातें, फ़ोन पर) */
    fun profile(c: Context): List<String> = try {
        if (!active(c)) emptyList() else Memory.facts(c)
    } catch (e: Exception) { com.dk.assistant.Quiet.note(e); emptyList() }

    /** चरण 5: इस ऐप / साइट की पिछली सीख - AI prompt में जोड़ने को ("" = कुछ नहीं) */
    fun block(c: Context, kind: LessonCore.Kind, key: String, goal: String): String {
        if (key.isBlank()) return ""
        val list = all(c)
        return LessonCore.block(LessonCore.relevant(list, kind, key, goal), LessonCore.visionFirst(list, kind, key))
    }

    fun visionFirst(c: Context, kind: LessonCore.Kind, key: String): Boolean = key.isNotBlank() && LessonCore.visionFirst(all(c), kind, key)

    /** चरण 4: काम के बाद की सीख */
    fun reflect(c: Context, kind: LessonCore.Kind, key: String, goal: String, ok: Boolean, history: List<String>, trouble: String, vision: Boolean, pick: String = "") =
        add(c, LessonCore.reflect(kind, key, goal, ok, history, trouble, vision, System.currentTimeMillis(), pick))
}
