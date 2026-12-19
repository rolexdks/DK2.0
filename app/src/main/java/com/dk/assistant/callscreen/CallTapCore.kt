package com.dk.assistant.callscreen

/**
 * 20 दिसंबर 2026 (मालिक: "DK कॉल उठाता है, 10 सेकंड चुप रहता है, 20 सेकंड में कॉल अपने-आप कट जाती है. DK की आवाज़
 * स्पीकर पर नहीं, सीधे कॉलर के फ़ोन में जाए; उठाने के बाद फ़ोन पर कुछ न दिखे; बात कराना हो तो रिंगटोन फिर बजे").
 *
 * जड़ (पहले, PR #715): DK कॉल उठाकर स्पीकर चालू करता था और अपनी आवाज़ फ़ोन के स्पीकर पर बजाता था - सोच यह थी कि वह
 * आवाज़ फ़ोन के माइक से कॉल में जाएगी. पर फ़ोन का कॉल वाला echo-canceller स्पीकर से निकली हर आवाज़ (DK की भी) को
 * "गूँज" मानकर काट देता है - कॉलर को कुछ नहीं सुनता. कॉल के दौरान माइक modem के पास होता है, DK के माइक को ज़्यादातर
 * फ़ोन चुप्पी / कुछ नहीं देते - कॉलर की बात DK तक नहीं पहुँची. 12+12 सेकंड "कुछ नहीं सुना" = DK ने कॉल काट दी.
 *
 * अब: Android 13+ में कॉल की आवाज़ के सिस्टम रास्ते (call audio interception: कॉलर की आवाज़ सीधे कॉल से, DK की आवाज़
 * सीधे कॉल में) - ये सिर्फ़ सिस्टम / "shell" को मिलते हैं. DK पहले से Shizuku जानता है (SecureGrant) - उसी से एक छोटा
 * मददगार ([CallTapMain]) shell की ताक़त से चलता है. फ़ोन का अपना स्पीकर / ईयरपीस चुप ("call redirect" मोड).
 *
 * यह फ़ाइल pure है (JUnit): तैयारी की हालत + हिंदी में अगला कदम, आवाज़ (WAV) -> कॉल वाली PCM, वाक्य तोड़ना.
 */
object CallTapCore {
    /** DK की आवाज़ कॉल में इसी rate पर (Gemini TTS की अपनी rate - बदलना नहीं पड़ता) */
    const val UP_RATE = 24_000
    /** कॉलर की आवाज़ इसी rate पर (Sherpa-ONNX की rate) */
    const val DOWN_RATE = 16_000
    /** 20 ms का एक टुकड़ा (कॉलर की आवाज़, bytes) */
    const val DOWN_FRAME_BYTES = DOWN_RATE / 50 * 2
    /** मददगार कितनी देर में "OK" बोले (नहीं = कॉल मालिक को) */
    const val START_WAIT_MS = 5_000L
    /** मालिक को रिंग: इतनी देर उठाने का इंतज़ार, फिर संदेश */
    const val OWNER_RING_MS = 30_000L
    /** रिंग के बीच कॉलर को हर इतनी देर "लाइन पर बने रहिए" */
    const val HOLD_EVERY_MS = 9_000L
    /** एक वाक्य जितना छोटा हो तो उसकी आवाज़ सहेजी जाती है (Speaker का cache) */
    const val CACHE_LEN = 60
    /** Android 13 = API 33 (कॉल की आवाज़ के रास्ते यहीं से) */
    const val MIN_SDK = 33

    enum class Ready { OLD_ANDROID, NO_SHIZUKU, SHIZUKU_OFF, SHIZUKU_OLD, NO_PERMISSION, NOT_CHECKED, HW_NO, NO_EAR, READY }

    /** हालत (हर चीज़ अलग से जाँचकर दी जाती है - यहाँ सिर्फ़ फ़ैसला) */
    fun ready(sdk: Int, shizuku: SecureShz, hw: Boolean?, ear: Boolean): Ready = when {
        sdk < MIN_SDK -> Ready.OLD_ANDROID
        shizuku == SecureShz.NOT_INSTALLED -> Ready.NO_SHIZUKU
        shizuku == SecureShz.NOT_RUNNING -> Ready.SHIZUKU_OFF
        shizuku == SecureShz.OLD -> Ready.SHIZUKU_OLD
        shizuku == SecureShz.NO_PERMISSION -> Ready.NO_PERMISSION
        hw == null -> Ready.NOT_CHECKED
        !hw -> Ready.HW_NO
        !ear -> Ready.NO_EAR
        else -> Ready.READY
    }

    /** Shizuku की हालत (SecureGrantRules.Shz जैसी - pure test के लिए अलग) */
    enum class SecureShz { NOT_INSTALLED, NOT_RUNNING, OLD, NO_PERMISSION, READY }

    /** मालिक के लिए सीधी हिंदी */
    fun hint(r: Ready): String = when (r) {
        Ready.OLD_ANDROID -> "यह फ़ोन Android 13 से पुराना है - Android कॉल में सीधे आवाज़ डालने का रास्ता Android 13 से देता है। इस फ़ोन पर DK कॉल में सीधे नहीं बोल सकता।"
        Ready.NO_SHIZUKU -> "Shizuku ऐप नहीं है। नीचे \"Shizuku लो\" दबाकर डालिए, फिर Shizuku खोलकर \"Start via Wireless debugging\" से चालू करिए।"
        Ready.SHIZUKU_OFF -> "Shizuku चालू नहीं है (फ़ोन बंद-चालू होने पर रुक जाता है)। Shizuku खोलकर Start दबाइए, फिर नीचे \"जाँचें\" दबाइए।"
        Ready.SHIZUKU_OLD -> "Shizuku बहुत पुराना है - Play Store से अपडेट कीजिए।"
        Ready.NO_PERMISSION -> "Shizuku चालू है, DK को उसकी इजाज़त नहीं। नीचे \"जाँचें\" दबाइए और Shizuku के डिब्बे में Allow चुनिए।"
        Ready.NOT_CHECKED -> "अभी जाँचा नहीं कि यह फ़ोन कॉल की आवाज़ का रास्ता देता है या नहीं। नीचे \"जाँचें\" दबाइए।"
        Ready.HW_NO -> "इस फ़ोन का audio सिस्टम कॉल में सीधे आवाज़ डालने का रास्ता नहीं देता (कंपनी ने बंद रखा है)। इस फ़ोन पर DK कॉल में सीधे नहीं बोल सकता।"
        Ready.NO_EAR -> "कॉलर की बात समझने के लिए फ़ोन पर चलने वाला आवाज़-पहचान मॉडल (Sherpa-ONNX) चाहिए - Settings → आवाज़ पहचान में उसे डाउनलोड कीजिए।"
        Ready.READY -> "तैयार: DK कॉल उठाकर सीधे कॉल में बोलेगा, कॉलर की आवाज़ सीधे कॉल से सुनेगा। आपके फ़ोन का स्पीकर चुप रहेगा।"
    }

    /** मददगार की class (proguard-rules.pro में नाम बना रहता है) */
    const val MAIN = "com.dk.assistant.callscreen.CallTapMain"

    /** Shizuku से चलने वाली पंक्ति: इस APK की classes से मददगार, shell की ताक़त से */
    fun command(apk: String, mode: String): String =
        "CLASSPATH='" + apk.replace("'", "") + "' app_process /system/bin $MAIN $mode"

    /** जाँच वाले मददगार का जवाब: "CAN=true" = रास्ता है, "CAN=false" = नहीं, कुछ नहीं = पता नहीं (null) */
    fun parseProbe(out: String): Boolean? {
        val line = out.lines().map { it.trim() }.lastOrNull { it.startsWith("CAN=") } ?: return null
        return when (line.removePrefix("CAN=").lowercase()) { "true" -> true; "false" -> false; else -> null }
    }

    // ------------------------------------------------------------ आवाज़ (WAV) -> कॉल वाली PCM

    private fun le16(b: ByteArray, i: Int) = (b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8)
    private fun le32(b: ByteArray, i: Int) = le16(b, i) or (le16(b, i + 2) shl 16)

    /** WAV (16-bit) -> (mono PCM, rate). WAV न हो = पूरा data 24 kHz mono PCM मानो. */
    fun wavPcm(wav: ByteArray): Pair<ByteArray, Int> {
        if (wav.size < 44 || String(wav, 0, 4, Charsets.US_ASCII) != "RIFF" || String(wav, 8, 4, Charsets.US_ASCII) != "WAVE")
            return wav to UP_RATE
        var i = 12; var rate = UP_RATE; var ch = 1; var bits = 16
        while (i + 8 <= wav.size) {
            val id = String(wav, i, 4, Charsets.US_ASCII); val len = le32(wav, i + 4)
            val body = i + 8
            if (id == "fmt " && body + 16 <= wav.size) { ch = le16(wav, body + 2).coerceAtLeast(1); rate = le32(wav, body + 4); bits = le16(wav, body + 14) }
            if (id == "data") {
                val end = if (len <= 0 || body + len > wav.size) wav.size else body + len
                val data = wav.copyOfRange(body, end)
                return (if (bits == 16 && ch > 1) firstChannel(data, ch) else data) to rate
            }
            if (len < 0) break
            i = body + len + (len and 1)
        }
        return ByteArray(0) to rate
    }

    private fun firstChannel(d: ByteArray, ch: Int): ByteArray {
        val frames = d.size / (2 * ch)
        val o = ByteArray(frames * 2)
        for (f in 0 until frames) { o[f * 2] = d[f * 2 * ch]; o[f * 2 + 1] = d[f * 2 * ch + 1] }
        return o
    }

    /** 16-bit mono PCM की rate बदलो (linear) */
    fun resample(pcm: ByteArray, from: Int, to: Int): ByteArray {
        if (from == to || from <= 0 || to <= 0 || pcm.size < 4) return pcm
        val n = pcm.size / 2
        val s = ShortArray(n) { le16(pcm, it * 2).toShort() }
        val outN = (n.toLong() * to / from).toInt()
        val o = ByteArray(outN * 2)
        for (k in 0 until outN) {
            val pos = k.toDouble() * from / to
            val a = pos.toInt().coerceAtMost(n - 1); val b = (a + 1).coerceAtMost(n - 1); val t = pos - a
            val v = (s[a] + (s[b] - s[a]) * t).toInt().coerceIn(-32768, 32767)
            o[k * 2] = (v and 0xff).toByte(); o[k * 2 + 1] = ((v shr 8) and 0xff).toByte()
        }
        return o
    }

    /** कोई भी WAV -> कॉल में भेजने लायक 24 kHz mono PCM */
    fun toCall(wav: ByteArray): ByteArray = wavPcm(wav).let { (p, r) -> resample(p, r, UP_RATE) }

    /** इतनी PCM (24 kHz) बजने में कितना समय */
    fun playMs(bytes: Int, rate: Int = UP_RATE): Long = bytes * 1000L / (rate * 2)

    /** float (-1..1) में बदलो - Sherpa के लिए */
    fun floats(pcm: ByteArray, n: Int = pcm.size): FloatArray = FloatArray(n / 2) { le16(pcm, it * 2).toShort() / 32768f }

    /** लंबी बात -> छोटे वाक्य (हर छोटा वाक्य अलग सहेजा जाता है - अगली बार तुरंत) */
    fun parts(text: String): List<String> {
        val p = Regex("(?<=[।.!?])\\s+").split(text.trim()).map { it.trim() }.filter { it.isNotBlank() }
        val out = mutableListOf<String>()
        for (s in p) {
            if (s.length <= CACHE_LEN) { out.add(s); continue }
            // लंबा वाक्य: अल्पविराम पर तोड़ो
            val sb = StringBuilder()
            for (c in s.split(Regex("(?<=,)\\s+"))) {
                if (sb.isNotEmpty() && sb.length + c.length + 1 > CACHE_LEN) { out.add(sb.toString()); sb.clear() }
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(c)
            }
            if (sb.isNotEmpty()) out.add(sb.toString())
        }
        return out.ifEmpty { listOf(text.trim()) }.filter { it.isNotBlank() }
    }
}
