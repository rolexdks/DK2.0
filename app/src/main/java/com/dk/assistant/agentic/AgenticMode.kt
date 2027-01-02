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
        // मालिक ने खुद (Settings / बोलकर) बदला = अपने-आप वाली पकड़ खत्म ([autoOn] फिर से लगाता है)
        Prefs.edit(c) { putBoolean(AgenticCore.PREF_ON, v); putBoolean(PREF_AUTO_HELD, false) }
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
        pay = Prefs.bool(c, AgenticCore.PREF_PAY, false),
    )

    /** इस काम की अनुमति = सेव की हुई + मालिक ने इसी काम में जो कहा */
    fun grants(c: Context, ownerWords: String): AgenticCore.Grants = saved(c).or(AgenticCore.grantsFromWords(ownerWords))

    /** DK Live के छोटे निर्देश (29,000 अक्षर की सीमा) - सिर्फ़ चालू हो तो एक छोटी लाइन */
    fun liteLine(c: Context): String = try { if (on(c)) AgenticCore.LITE_ON else "" } catch (_: Exception) { "" }

    /** Live prompt के अंत के पास (चालू हो तभी) - [AgenticCore.TAIL_ON] */
    fun tailLine(c: Context): String = try { if (on(c)) AgenticCore.TAIL_ON else "" } catch (_: Exception) { "" }

    fun liveLine(c: Context): String = try { AgenticCore.liveLine(on(c), saved(c)) } catch (_: Exception) { "" }

    /**
     * सबसे ताज़ा (10 मिनट के अंदर) notification से OTP - सिर्फ़ जब मालिक ने अनुमति दी हो (AgentRunner यह देखता है).
     * OTP कभी log / याद में नहीं जाता.
     */
    /** 1 जनवरी 2027 (मालिक): बैंक / पैसे वाला OTP कभी नहीं उठता ([OtpRule.usable]); [idOnly] = सिर्फ़ आधार / पैन वाला */
    fun latestOtp(maxAgeMs: Long = 10 * 60_000L, idOnly: Boolean = false): String? {
        val l = com.dk.assistant.DKNotifListener.instance ?: return null
        val now = System.currentTimeMillis()
        return try {
            l.activeNotifications?.filter { now - it.postTime in 0..maxAgeMs }?.sortedByDescending { it.postTime }?.firstNotNullOfOrNull { sbn ->
                val ex = sbn.notification?.extras ?: return@firstNotNullOfOrNull null
                val t = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)
                    .joinToString(" ") { k -> ex.getCharSequence(k)?.toString().orEmpty() }
                if (!OtpRule.usable(t, sbn.packageName.orEmpty(), idOnly)) null else AgenticCore.otpFrom(t)
            }
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e); null }
    }

    // 2 जनवरी 2027 (मालिक: "एजेंटिक मोड अंदर से बंद हो, फिर भी कोई काम बोलूँ - कॉल, ऐप में ऑर्डर, कार्ट में जोड़ना, कोडिंग -
    // तो अपने-आप ऑन (switch भी ऑन दिखे); काम खत्म = बंद; नॉर्मल बातचीत में बंद; फिर काम = फिर ऑन")
    const val PREF_AUTO = "agentic_auto"            // अपने-आप ऑन/बंद (डिफ़ॉल्ट चालू)
    const val PREF_AUTO_HELD = "agentic_auto_held"  // अभी का "ऑन" DK ने काम के लिए खुद किया (मालिक ने नहीं)

    /** pure: काम आया - अपने-आप ऑन करें? (switch बंद, अपने-आप चालू, और यह काम है) */
    fun autoOnDecide(auto: Boolean, switchOn: Boolean, isTask: Boolean): Boolean = auto && !switchOn && isTask

    /** pure: बंद करें? (DK ने खुद ऑन किया था और अब कोई काम नहीं चल रहा) */
    fun autoOffDecide(held: Boolean, switchOn: Boolean, taskRunning: Boolean): Boolean = held && switchOn && !taskRunning

    /** काम शुरू: बंद हो तो अपने-आप ऑन (लाइसेंस न हो = चुपचाप वैसा ही). true = अभी ऑन किया */
    fun autoOn(c: Context, isTask: Boolean): Boolean = try {
        if (!autoOnDecide(Prefs.bool(c, PREF_AUTO, true), switchOn(c), isTask)) false
        else if (setOn(c, true) != null) false
        else { Prefs.edit(c) { putBoolean(PREF_AUTO_HELD, true) }; com.dk.assistant.DKLog.d("DK एजेंटिक मोड: काम आया - अपने-आप ऑन"); true }
    } catch (e: Exception) { com.dk.assistant.Quiet.note(e); false }

    /** काम खत्म / नॉर्मल बातचीत: DK ने खुद ऑन किया था = वापस बंद (मालिक ने खुद ऑन किया = वैसा ही रहे) */
    fun autoOff(c: Context, taskRunning: Boolean = false) {
        try {
            if (!autoOffDecide(Prefs.bool(c, PREF_AUTO_HELD, false), switchOn(c), taskRunning)) return
            setOn(c, false)
            com.dk.assistant.DKLog.d("DK एजेंटिक मोड: काम खत्म - अपने-आप बंद")
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }
}
