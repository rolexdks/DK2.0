package com.dk.assistant.dkkb

import com.dk.assistant.typewriter.TwPredict
import com.dk.assistant.typewriter.TwTranslit
import org.junit.Test
import java.io.File

/** [DEBUG-kb7] अस्थायी: हर अक्षर पर सुझाव बनाने का समय (बाद में हटेगा) */
class KbLagProbeTest {
    private fun a(n: String) = TwPredict.parseList(listOf("src/main/assets/kb/$n", "app/src/main/assets/kb/$n").map(::File).first { it.exists() }.readText())

    @Test fun probe() {
        val hing = a("hinglish_words.txt")
        val p = TwPredict(TwPredict.mergeBase(a("en_words.txt"), hing, a("hi_words.txt") + TwTranslit.WORDS.values.distinct()))
        // अपने सीखे ~3000 शब्द (पुराना फ़ोन)
        val rnd = java.util.Random(7)
        repeat(3000) { p.learn(null, (1..(3 + rnd.nextInt(6))).map { ('a' + rnd.nextInt(26)) }.joinToString("")) }
        val en = "hello how are you doing today i am going to the markte and then we wil meet at the stationn tomorow morning "
        val hi = "kya kar rahe ho aaj main ghar ja raha hun phir baat karte hain bhai kal milte hain "
        fun run(text: String, hinglishOn: Boolean): LongArray {
            val times = ArrayList<Long>()
            repeat(6) {
                var before = ""; var roman = ""
                for (ch in text) {
                    val t0 = System.nanoTime()
                    if (hinglishOn) {
                        if (ch == ' ') { before += TwTranslit.word(roman) + " "; roman = "" } else roman += ch
                        DkWords.suggestions(p, hing, roman, before + roman, true, false)
                    } else {
                        before += ch
                        DkWords.suggestions(p, hing, "", before, true, true)
                    }
                    times += System.nanoTime() - t0
                }
            }
            val s = times.drop(times.size / 6).sorted()   // पहला दौर (JIT गरम) छोड़ो
            return longArrayOf(s[s.size / 2] / 1000, s[s.size * 9 / 10] / 1000, s.last() / 1000)
        }
        val e = run(en, false); val h = run(hi, true)
        throw AssertionError("[DEBUG-kb7] us per key (median/p90/max): EN ${e.joinToString("/")} | HINGLISH ${h.joinToString("/")}")
    }
}
