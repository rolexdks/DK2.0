package com.dk.assistant.dkkb

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import com.dk.assistant.R
import kotlin.random.Random

/**
 * 12 दिसंबर 2026: असली टाइपराइटर (Hermes Precisa 305) की रिकॉर्डिंग - BigSoundBank, Joseph Sardin, CC0.
 * 17 दिसंबर 2026 (मालिक: "real vintage mechanical typewriter .wav, 0ms leading silence"): सब आवाज़ें अब 16-bit PCM mono
 * .wav (कोई decode देर नहीं), हर एक की शुरुआत ठीक चोट से (0ms खाली नहीं), < 200ms (Enter 320ms) - docs/DK_PHOTO_KEYBOARD.md.
 * SoundPool = तुरंत, बिना देर. अक्षरों पर हर बार थोड़ा अलग सुर (0.95–1.05) ताकि मशीन जैसी एक-सी आवाज़ न लगे.
 */
class DkKbSound(context: Context) {
    /** 17 दिसंबर 2026: SHIFT = ⇧ / Caps Lock का लीवर (2 रॉड का ताला लगना / खुलना) */
    enum class Kind { KEY, SPACE, BACKSPACE, RETURN, SHIFT, RELEASE }

    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val pool = SoundPool.Builder()
        .setMaxStreams(MAX_STREAMS)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        ).build()
    private val ids = mapOf(
        Kind.KEY to pool.load(context, R.raw.typewriter_key, 1),
        Kind.SPACE to pool.load(context, R.raw.typewriter_space, 1),
        Kind.BACKSPACE to pool.load(context, R.raw.typewriter_backspace, 1),
        Kind.RETURN to pool.load(context, R.raw.typewriter_enter, 1),
        Kind.SHIFT to pool.load(context, R.raw.typewriter_shift, 1),
        // 17 दिसंबर 2026 (मालिक: "मेटल फँसा हुआ रहता है और उसको छुड़ाता है तो आवाज़ करता है... अटैच होता है तो फिर आवाज़"):
        // उँगली उठी = रॉड छूटकर वापस अपनी जगह अटकती है - बहुत हल्की धातु की खटक (पुराने मेटल कैलकुलेटर का लीवर)
        Kind.RELEASE to pool.load(context, R.raw.typewriter_release, 1),
    )
    /**
     * 17 दिसंबर 2026 (मालिक: "टैप करता हूँ तो कभी-कभी लैग करता है, साउंड कभी बाद में सुनाई देता है"): जड़ - कुछ सेकंड चुप रहने
     * पर फ़ोन का audio hardware सो जाता है (standby), अगली खटक उसके जागने तक (50-150ms) रुकती थी = "कभी-कभी" देर.
     * अब कीबोर्ड खुला रहे तब तक एक खाली (शून्य) आवाज़ धीरे-धीरे loop में = hardware जागा रहता है, हर खटक तुरंत.
     */
    private val silenceId = pool.load(context, R.raw.typewriter_silence, 1)
    private var warmStream = 0
    /** ⚙ पैनल: आवाज़ की ताक़त 0.1-1 */
    var volume = DEFAULT_VOLUME
    /** Enter = कैरिज का भारी धक्का + साथ में बहुत धीमी घंटी (उसी मशीन जैसी, 340ms) */
    private val bellId = pool.load(context, R.raw.typewriter_return_bell, 1)
    /**
     * 17 दिसंबर 2026 (मालिक, दूसरी बार: "साउंड एकदम लोहे की तरह टन टन मार रहा है... टाइपराइटर का एक्चुअल साउंड इंटरनेट पे देखो"):
     * जड़ - पिछली बार की आवाज़ें Python से बनाई (synthetic) थीं: उनमें धातु की खनक (metallic ring partials) जोड़ी गई थी, वही
     * "टन टन" थी. अब कोई बनाई आवाज़ नहीं - सब असली mechanical typewriter (Erika 5, 1940) की recording से काटी:
     * "WWS Typewriter" by Work With Sounds / Konrad Gutkowski, CC BY 4.0, Wikimedia Commons (docs/DK_PHOTO_KEYBOARD.md).
     * अक्षर = typebar की रोलर पर असली "खट" (4 अलग चोटें), Space = शब्दों के बीच असली space bar, ⌫ = कैरिज का खटका.
     */
    /*
     * 17 दिसंबर 2026 (मालिक की दूसरी recording AUD-20261217-WA0019, हर बटन अलग-अलग दबाकर): सारी आवाज़ें उसी से -
     * अक्षर = 1.769 / 4.584 / 7.566 / 8.115s की खट, Space = 5.097s, ⇧ = 2.889s, उँगली उठी = 1.974s (असली छोड़ने की खट),
     * Enter / सर्च = 12.67s की धातु वाली "टिंग", घंटी = 9.90s वाली दूसरी सर्च-आवाज़, ⌫ = 13.294s, ⌫ दबाए रखा = 15.037s.
     * (मालिक की तीसरी recording WA0020 = यही दूसरी, 29 dB तेज़ + शोर - मिलान 92%): अब recording के खाली हिस्सों से शोर पहचानकर
     * पूरी recording से हटाया (stationary noise reduction, ~30 dB कम), फिर वही जगहें दोबारा काटीं = पीछे की सरसराहट नहीं.
     * धातु की खनक बरकरार: सिर्फ़ पहली 40ms की तीखी चोट में 5 kHz से ऊपर धीमा (चुभे नहीं), उसके बाद खनक -4 dB पर.
     */
    private val keyIds = intArrayOf(
        ids.getValue(Kind.KEY),
        pool.load(context, R.raw.typewriter_key_2, 1),
        pool.load(context, R.raw.typewriter_key_3, 1),
        pool.load(context, R.raw.typewriter_key_4, 1),
    )
    private val repeatId = pool.load(context, R.raw.typewriter_backspace_repeat, 1)
    private var lastKey = -1

    /*
     * 29 दिसंबर 2026 (मालिक: "इस वीडियो में जो साउंड है कीबोर्ड का... वीडियो में से ही साउंड निकालो, वही सेम टू सेम"):
     * मालिक की screen-recording (Record_2026-12-29-21-49-10) की आवाज़ से हर बटन की अपनी खट काटी - कोई बनाई / बदली आवाज़ नहीं,
     * सिर्फ़ DC हटाया + आख़िरी 30ms धीमा (क्लिक न हो). हर नमूने में पूरी press: हल्की टिक (0ms) → धातु की खट (~45-60ms) →
     * छोटी वापसी (~170ms) → आख़िरी टिक. इसलिए उँगली उठने पर अलग आवाज़ नहीं (video में भी नहीं) और Enter पर घंटी नहीं.
     * अक्षर = e / w / p / q / "." की 5 खट (बारी-बारी), Space, ⌫ (पहली खट + दबाए रखने की छोटी खट), Enter, 123 (⇧ / 😀 / ABC भी).
     */
    /** true = video वाली आवाज़ें (default); false = पुरानी typewriter recording */
    var videoPack = true
    /** फ़ोन silent / vibrate पर भी आवाज़ (⚙ पैनल) */
    var playInSilent = false
    /** ⚙ पैनल: Letters / Return / 123 / Delete की अलग ताक़त ([Soft]) */
    var softLetters = Soft.DEFAULT
    var softReturn = Soft.DEFAULT
    var softNum = Soft.DEFAULT
    var softDelete = Soft.DEFAULT
    private val clickIds = intArrayOf(
        pool.load(context, R.raw.dk_key_click, 1),
        pool.load(context, R.raw.dk_key_click_2, 1),
        pool.load(context, R.raw.dk_key_click_3, 1),
        pool.load(context, R.raw.dk_key_click_4, 1),
        pool.load(context, R.raw.dk_key_click_5, 1),
    )
    private val vSpace = pool.load(context, R.raw.dk_key_space, 1)
    private val vDelete = pool.load(context, R.raw.dk_key_delete, 1)
    private val vDeleteRepeat = pool.load(context, R.raw.dk_key_delete_repeat, 1)
    private val vReturn = pool.load(context, R.raw.dk_key_return, 1)
    private val vNum = pool.load(context, R.raw.dk_key_123, 1)
    private var lastClick = -1

    private fun muted() = !playInSilent && audio != null && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL

    /** video वाली आवाज़: [num] = 123 / ABC / 😀 / #+= बटन */
    private fun playVideo(kind: Kind, num: Boolean) {
        if (kind == Kind.RELEASE) return
        val (id, soft) = when {
            num || kind == Kind.SHIFT -> vNum to softNum
            kind == Kind.SPACE -> vSpace to softLetters
            kind == Kind.BACKSPACE -> vDelete to softDelete
            kind == Kind.RETURN -> vReturn to softReturn
            else -> clickIds[nextOf(lastClick, VIDEO_VARIANTS).also { lastClick = it }] to softLetters
        }
        val v = volume * soft.gain
        pool.play(id, v, v, 1, 0, pitch())
    }

    /** बटन दबा: [num] = पन्ना बदलने वाला बटन (123 / ABC / 😀) */
    fun play(kind: Kind, num: Boolean) {
        if (muted()) return
        if (videoPack) playVideo(kind, num) else play(kind)
    }

    fun play(kind: Kind) {
        // फ़ोन साइलेंट / वाइब्रेट पर = कोई आवाज़ नहीं
        if (muted()) return
        if (videoPack) { playVideo(kind, false); return }
        val rate = rateFor(kind)
        val id = if (kind == Kind.KEY) keyIds[nextKey(lastKey).also { lastKey = it }] else ids.getValue(kind)
        val v = volume * if (kind == Kind.RELEASE) RELEASE_VOLUME else 1f
        pool.play(id, v, v, 1, 0, rate)
        if (kind == Kind.RETURN) pool.play(bellId, volume * BELL_VOLUME, volume * BELL_VOLUME, 0, 0, 1f)
    }

    /** audio hardware जगाए रखो (कीबोर्ड दिखते ही / हर टैप पर) - खाली आवाज़, कोई सुनाई नहीं देती */
    fun warm() {
        if (warmStream != 0) return
        if (muted()) return
        warmStream = pool.play(silenceId, 1f, 1f, 0, -1, 1f)
    }

    /** कीबोर्ड छिपा / देर तक कोई टैप नहीं = hardware को सोने दो (बैटरी) */
    fun cool() {
        if (warmStream != 0) pool.stop(warmStream)
        warmStream = 0
    }

    val warming get() = warmStream != 0

    /** ⌫ दबाए रखा: हर हटे अक्षर पर छोटी खटक (थोड़ा धीमी, थोड़ा अलग सुर - मशीनगन जैसी एक-सी नहीं) */
    fun playRepeat() {
        if (muted()) return
        if (videoPack) { val v = volume * softDelete.gain; pool.play(vDeleteRepeat, v, v, 1, 0, pitch()); return }
        pool.play(repeatId, volume * REPEAT_VOLUME, volume * REPEAT_VOLUME, 1, 0, rateFor(Kind.BACKSPACE))
    }

    fun release() { cool(); pool.release() }

    /** 29 दिसंबर 2026 (मालिक: "Letters / Return / 123 / Delete की अलग आवाज़: Softest, Softer, Soft, Default") */
    enum class Soft(val gain: Float) { SOFTEST(0.25f), SOFTER(0.45f), SOFT(0.7f), DEFAULT(1f) }

    companion object {
        /** video वाली अक्षर-खट के नमूने (e / w / p / q / ".") */
        const val VIDEO_VARIANTS = 5
        /** अगला नमूना ([n] में से) - पिछला दोबारा नहीं */
        fun nextOf(last: Int, n: Int, r: Random = Random.Default): Int {
            if (last !in 0 until n) return r.nextInt(n)
            val x = r.nextInt(n - 1)
            return if (x >= last) x + 1 else x
        }
        /**
         * 14 दिसंबर 2026 (मालिक: "SoundPool maxStreams >= 8, तेज़ टाइपिंग में आवाज़ें आपस में कटें नहीं"): 6 → 8.
         * 17 दिसंबर 2026 (मालिक: "maxStreams = 10"): 8 → 10 (Enter पर घंटी भी साथ बजती है)
         */
        const val MAX_STREAMS = 10
        /**
         * 17 दिसंबर 2026 (मालिक: "साउंड एकदम चुभ रहा है, कानों को चुभ रहा है"): जड़ - अक्षर की आवाज़ की 82% ताक़त 5 kHz से
         * ऊपर थी (तीखी सीटी जैसी). अब हर फ़ाइल का ऊपर का हिस्सा दबा (5 kHz से ऊपर 20% से कम), और पहले से धीमी (0.85 → 0.7).
         * ⚙ पैनल से 10-100%.
         */
        const val DEFAULT_VOLUME = 0.7f
        /** रॉड छूटने की खटक: दबाने वाली से काफ़ी धीमी */
        const val RELEASE_VOLUME = 0.35f
        /** 17 दिसंबर 2026 (मालिक: "letters 0.96 to 1.04, Space/Backspace 0.90 to 0.98") */
        const val PITCH_MIN = 0.96f
        const val PITCH_MAX = 1.04f
        const val LOW_PITCH_MIN = 0.90f
        const val LOW_PITCH_MAX = 0.98f
        /** 17 दिसंबर 2026 (मालिक: "सर्च दबाने पर घंटी की तरह टन"): 0.15 → 0.35, ताकि टन साफ़ सुनाई दे */
        const val BELL_VOLUME = 0.35f
        fun pitch(r: Random = Random.Default) = PITCH_MIN + r.nextFloat() * (PITCH_MAX - PITCH_MIN)
        fun lowPitch(r: Random = Random.Default) = LOW_PITCH_MIN + r.nextFloat() * (LOW_PITCH_MAX - LOW_PITCH_MIN)
        /** हर दबाने पर थोड़ा अलग सुर: अक्षर / ⇧ = 0.96–1.04, Space / ⌫ = 0.90–0.98 (भारी), Enter = असली */
        fun rateFor(kind: Kind, r: Random = Random.Default): Float = when (kind) {
            Kind.KEY, Kind.SHIFT -> pitch(r)
            Kind.SPACE, Kind.BACKSPACE -> lowPitch(r)
            Kind.RETURN -> 1f
            Kind.RELEASE -> pitch(r)
        }
        /** अक्षर की आवाज़ के नमूने */
        const val KEY_VARIANTS = 4
        const val REPEAT_VOLUME = 0.8f
        /** अगला नमूना - पिछले वाला दोबारा नहीं (लगातार दो एक-सी आवाज़ नहीं) */
        fun nextKey(last: Int, r: Random = Random.Default): Int {
            if (last !in 0 until KEY_VARIANTS) return r.nextInt(KEY_VARIANTS)
            val n = r.nextInt(KEY_VARIANTS - 1)
            return if (n >= last) n + 1 else n
        }
    }
}
