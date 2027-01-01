package com.dk.assistant.agentic

import android.app.Notification
import android.content.Context
import com.dk.assistant.Prefs

/**
 * DK एजेंटिक मोड का फ़ोन वाला हिस्सा (नियम [AgenticCore] में).
 * Prefs की मुख्य फ़ाइल में - DK की बाकी सेटिंग्स जैसा, ताकि `dk_settings` / Settings स्क्रीन / बोलकर - तीनों एक ही जगह पढ़ें-लिखें.
 * लाइसेंस: बेसिक, प्रीमियम और मालिक - सब पर ([com.dk.assistant.backend.Plan.Work.AGENTIC] = BASIC).
 */
object AgenticMode {
    /** Settings में चालू है (लाइसेंस न देखे) */
    fun switchOn(c: Context): Boolean = Prefs.bool(c, AgenticCore.PREF_ON, false)

    /** अभी सच में चालू: switch + लाइसेंस */
    fun on(c: Context): Boolean = try {
        (switchOn(c) && com.dk.assistant.backend.Plan.check(c, com.dk.assistant.backend.Plan.Work.AGENTIC) == null).also { lastOn = it }
    } catch (_: Exception) { false }

    /** आख़िरी बार देखी हालत - जहाँ Context नहीं (जैसे [com.dk.assistant.GeminiClient] की जवाब-सीमा) */
    @Volatile var lastOn = false

    /** null = हो गया; वरना कारण (लाइसेंस) */
    fun setOn(c: Context, v: Boolean): String? {
        if (v) com.dk.assistant.backend.Plan.check(c, com.dk.assistant.backend.Plan.Work.AGENTIC)?.let { return it }
        Prefs.edit(c) { putBoolean(AgenticCore.PREF_ON, v) }
        // 1 जनवरी 2027: स्वभाव अपने-आप (ऑन = प्रोफ़ेशनल, बंद = मालिक का अपना).
        // issues #795 / #793: यहाँ पहले Live को "आवाज़ बदली" का संकेत जाता था = चलता Live "आवाज़ बदली" मानकर handle हटाकर नया
        // connection लेता था (बातचीत बीच में कटी, पिछली बातें गईं). अब नहीं - नया अंदाज़ अगले connection से, बातचीत वहीं चलती रहे.
        lastOn = v
        com.dk.assistant.DKLog.d("DK एजेंटिक मोड -> " + if (v) "ऑन" else "बंद")
        return null
    }

    fun limits(c: Context): AgenticCore.Limits = AgenticCore.limits(on(c))

    /** Settings में सेव की हुई अनुमति (हमेशा के लिए) */
    fun saved(c: Context) = AgenticCore.Grants(
        otp = Prefs.bool(c, AgenticCore.PREF_OTP, false),
        order = Prefs.bool(c, AgenticCore.PREF_ORDER, false),
        pay = false,   // 1 जनवरी 2027 (मालिक): भुगतान की अनुमति कभी नहीं - पुरानी सेव की हुई सेटिंग भी नहीं चलती ([MoneyLock])
    )

    /** इस काम की अनुमति = सेव की हुई + मालिक ने इसी काम में जो कहा */
    fun grants(c: Context, ownerWords: String): AgenticCore.Grants = saved(c).or(AgenticCore.grantsFromWords(ownerWords))

    /** DK Live के छोटे निर्देश (29,000 अक्षर की सीमा) - सिर्फ़ चालू हो तो एक छोटी लाइन */
    fun liteLine(c: Context): String = try { if (on(c)) AgenticCore.LITE_ON else "" } catch (_: Exception) { "" }

    /** Live prompt के अंत के पास (चालू हो तभी) - [AgenticCore.TAIL_ON] */
    fun tailLine(c: Context): String = try { if (on(c)) AgenticCore.TAIL_ON else "" } catch (_: Exception) { "" }

    fun liveLine(c: Context): String = try { AgenticCore.liveLine(on(c), saved(c)) } catch (_: Exception) { "" }

    /**
     * 1 जनवरी 2027 (मालिक, एजेंटिक चरण 4): OTP सिर्फ़ इसी काम के ऐप / साइट का, काम शुरू होने के बाद आया, बैंक / भुगतान वाला कभी नहीं
     * ([OtpGuard.pick]). अनुमति (AgentRunner देखता है) के बिना बुलाया ही नहीं जाता. OTP कभी log / याद / मॉडल में नहीं जाता.
     * (पहले: पिछले 10 मिनट की कोई भी OTP जैसी notification - ऐप / समय / बैंक की जाँच नहीं)
     */
    fun otpFor(c: Context, taskStart: Long, pkg: String, goal: String): OtpGuard.Pick {
        val l = com.dk.assistant.DKNotifListener.instance ?: return OtpGuard.Pick(null, OtpGuard.Why.NO_ACCESS)
        val now = System.currentTimeMillis()
        return try {
            val notes = l.activeNotifications.orEmpty().mapNotNull { sbn ->
                val ex = sbn.notification?.extras ?: return@mapNotNull null
                val t = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)
                    .joinToString(" ") { k -> ex.getCharSequence(k)?.toString().orEmpty() }
                OtpGuard.Note(sbn.packageName.orEmpty(), t, sbn.postTime)
            }
            val label = try { c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { "" }
            OtpGuard.pick(notes, taskStart, now, pkg, OtpGuard.brandWords(pkg, label, goal))
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e); OtpGuard.Pick(null, OtpGuard.Why.NONE) }
    }
}
