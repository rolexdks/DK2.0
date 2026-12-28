package com.dk.assistant.dkai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import java.io.File

/**
 * 23 नवंबर 2026 (मालिक): होम के बीच में ORB या 3D अवतार - Settings › दिखावट › "DKAI का orb" से बदले.
 *
 *  - अवतार APK में नहीं आता: इंटरनेट से (GitHub repo का `avatars/` फ़ोल्डर) एक बार डाउनलोड, फिर फ़ोन में (filesDir/avatars) रहता है.
 *  - फ़ाइल न मिले / डाउनलोड न हो = कोई क्रैश नहीं, होम पर ORB.
 *  - सूची `avatars/index.json` से - बाद में 4-5 और लड़के-लड़कियाँ बस वहाँ एक पंक्ति जोड़कर, ऐप बदले बिना.
 *  - चुनाव pref [PREF] में ("orb" या "avatar:<id>") - ऐप दोबारा खोलने पर भी वही.
 */
object HomeAvatars {
    /**
     * [res] = ऐप के अंदर (res/drawable-nodpi) वाली तस्वीर का नाम - null = इंटरनेट वाली.
     * [orb] = ऑर्ब वाला आर्टवर्क (आवाज़ के साथ धड़के). [badge] = बीच में लिखा छोटा नाम (जैसे तितली ऑर्ब पर "DK").
     * [subject] = तस्वीर में कैरेक्टर / ऑर्ब का हिस्सा (0..1: बायाँ, ऊपर, दायाँ, नीचे) - यह कभी नहीं कटता.
     */
    data class Avatar(val id: String, val name: String, val gender: String, val file: String,
                      val res: String? = null, val orb: Boolean = false, val badge: String? = null,
                      val subject: List<Float> = FULL_SUBJECT,
                      val badgeY: Float = BADGE_Y, val hqSubject: List<Float>? = null, val hqBadgeY: Float? = null,
                      /** 26 नवंबर 2026: वैकल्पिक rig (आँखें) - [CharacterRig.fits] वाली तस्वीर पर ही पलक; न हो = साँस + रोशनी ही */
                      val rig: CharacterRig? = null,
                      /**
                       * 27 नवंबर 2026 (मालिक: "पूरी Home स्क्रीन पर फुल-स्क्रीन फोटो, चेहरा कभी न कटे"): [focus] = (x, y) 0..1 -
                       * स्क्रीन की ~36% ऊँचाई पर; [face] = चेहरे का आयत (बायाँ, ऊपर, दायाँ, नीचे) 0..1 - कभी न कटे / न ढके.
                       * [hqFocus]/[hqFace] = HQ तस्वीर वाले मान ([hqLook]). [land] = चौड़ी स्क्रीन (टैबलेट landscape) की अलग
                       * तस्वीर (वैकल्पिक) + उसके [landFocus]/[landFace]. न हों = [CharacterFrame] के डिफ़ॉल्ट.
                       */
                      val focus: List<Float>? = null, val face: List<Float>? = null,
                      val hqFocus: List<Float>? = null, val hqFace: List<Float>? = null,
                      val land: String? = null, val landFocus: List<Float>? = null, val landFace: List<Float>? = null,
                      /** 27 दिसंबर 2026: मालिक के 10 नए होम कैरेक्टर - सब पर एक ही साझा चलन ([HomeCharacterView]) */
                      val char: Boolean = false)

    const val PREF = "home_center"
    const val ORB = "orb"
    private const val AV = "avatar:"
    const val BASE = "https://raw.githubusercontent.com/rolexdkscreation-max/DK2.0/main/avatars/"
    const val INDEX = "index.json"
    /** इससे बड़ी फ़ाइल नहीं (गलत / नुकसान वाली फ़ाइल से बचाव) */
    const val MAX_BYTES = 6 * 1024 * 1024

    /**
     * 24 नवंबर 2026 (मालिक: "ORB और कैरेक्टर धुंधले - हाई क्वालिटी, इंटरनेट से डाउनलोड, APK में नहीं"):
     * असली वजह - ऐप के अंदर वाले आर्टवर्क कोलाज से कटे सिर्फ़ 90-190px के टुकड़े हैं; बड़ा करने पर धुंधले.
     * अब हर आर्टवर्क की 2048x2048 वाली तस्वीर repo के `avatars/<id>_hq.webp` में - चुनते ही / होम पर
     * एक बार डाउनलोड, फिर फ़ोन में. जब तक न आए (या इंटरनेट न हो) तब तक वही छोटी तस्वीर - कभी खाली नहीं.
     */
    const val HQ_SUFFIX = "_hq.webp"
    /**
     * 30 नवंबर 2026 (मालिक: "HQ अवतार WebP में"): 2048px PNG (4-6 MB) -> WebP (0.2-0.6 MB, quality 92, आँख से फ़र्क नहीं).
     * पहले से फ़ोन में आई PNG ([HQ_LEGACY_SUFFIX]) बेकार नहीं - WebP न हो तो वही दिखती है, दोबारा डाउनलोड नहीं.
     */
    const val HQ_LEGACY_SUFFIX = "_hq.png"
    const val HQ_MAX_BYTES = 12 * 1024 * 1024

    val FULL_SUBJECT: List<Float> = listOf(0f, 0f, 1f, 1f)
    /** HQ (2048x2048) कैरेक्टर: बीच में, नीचे से कटे - चेहरा / बाल / हाथ यहीं */
    val HQ_CHAR: List<Float> = listOf(0.08f, 0.03f, 0.92f, 1f)
    /** तितली ऑर्ब में गोले का बीच (ऊपर से, तस्वीर की ऊँचाई का हिस्सा) - "DK" यहीं (होम और Settings प्रीव्यू दोनों) */
    const val BADGE_Y = 0.47f

    /**
     * 27 दिसंबर 2026 (मालिक: "होम के सभी पुराने कैरेक्टर और उनकी तस्वीरें पूरी तरह हटाओ, साथ दी गई 10 तस्वीरें ही नए कैरेक्टर"):
     * मालिक की एक शीट (1536x1024, पारदर्शी, 5x2) से बिना resize / compress / खींचे, सिर्फ़ अलग करके काटी 10 PNG
     * (res/drawable-nodpi/dk_char_01..10.png, ~313-337 x 499-539 असली पिक्सल). [Avatar.char] = नया साझा 3D चलन
     * ([HomeCharacterView]) - कोई HQ डाउनलोड नहीं, कोई बड़ा करना / रंगना नहीं.
     */
    val BUNDLED = listOf(
        char(1, "बैंगनी बो"), char(2, "सफ़ेद टोपी"), char(3, "DK ऑर्ब"), char(4, "बैंगनी हेडफ़ोन"), char(5, "ताज"),
        char(6, "श्श्श… आँख मारती"), char(7, "धूप का चश्मा"), char(8, "काली-सुनहरी टोपी"), char(9, "रोबोट दोस्त"), char(10, "दिल वाली"),
    )

    private fun char(n: Int, name: String): Avatar {
        val id = "dk_char_" + n.toString().padStart(2, '0')
        return Avatar(id, name, "girl", "$id.png", id, char = true)
    }

    /** पहले से चुना (कुछ न चुना हो / पुराना हटाया गया चुना हो): पहला नया कैरेक्टर */
    const val DEFAULT_ID = "dk_char_01"

    /**
     * मालिक ने हटवाए - इंटरनेट की सूची या पुराने pref में हों तब भी नहीं दिखते; चुना हुआ था = अब [DEFAULT_ID].
     * 27 दिसंबर 2026: पहले वाले 8 कैरेक्टर + 3 ऑर्ब आर्टवर्क भी (फ़ोन में पड़ी उनकी HQ फ़ाइलें [purgeOld] मिटाता है).
     */
    val REMOVED = setOf("dk_girl", "dk_art_hearts", "dk_art_headphone_orb", "dk_art_glasses_bun", "dk_art_cat_ears",
        "dk_art_glasses_dark", "dk_art_butterfly_headphones", "dk_art_sleepy", "dk_art_butterfly_girl",
        "orb_art_butterfly", "orb_art_wave_rings", "orb_art_dk_wave")

    /** नेट न हो तब भी Settings में ये सब (ऐप के अंदर वाले) */
    val DEFAULTS = BUNDLED

    // ------------------------------------------------------------------ pure (JVM test)
    /** फ़ाइल का नाम सुरक्षित: सिर्फ़ a-z 0-9 _ - और .png / .webp (कोई / या .. नहीं) */
    fun safeFile(n: String?): Boolean = n != null && Regex("^[a-z0-9_\\-]{1,60}\\.(png|webp)$").matches(n)

    fun safeId(n: String?): Boolean = n != null && Regex("^[a-z0-9_\\-]{1,40}$").matches(n)

    /** index.json -> सूची (गलत पंक्ति छोड़ो, एक id एक बार) */
    fun parse(json: String?): List<Avatar> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = org.json.JSONObject(json).optJSONArray("avatars") ?: return emptyList()
            val out = LinkedHashMap<String, Avatar>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id"); val f = o.optString("file")
                if (!safeId(id) || !safeFile(f) || out.containsKey(id)) continue
                // 27 नवंबर 2026: "focus" [x, y], "face" [l, t, r, b], "land" {file, focus, face} - गलत / न हो = डिफ़ॉल्ट
                val land = o.optJSONObject("land")
                val lf = land?.optString("file")?.takeIf { safeFile(it) }
                out[id] = Avatar(id, o.optString("name").ifBlank { id }, o.optString("gender").ifBlank { "girl" }, f,
                    rig = CharacterRig.parse(o.optJSONObject("rig")),
                    focus = CharacterFrame.okFocus(floats(o.optJSONArray("focus"))), face = CharacterFrame.okFace(floats(o.optJSONArray("face"))),
                    land = lf, landFocus = if (lf == null) null else CharacterFrame.okFocus(floats(land?.optJSONArray("focus"))),
                    landFace = if (lf == null) null else CharacterFrame.okFace(floats(land?.optJSONArray("face"))))
            }
            out.values.toList()
        } catch (_: Exception) { emptyList() }
    }

    private fun floats(a: org.json.JSONArray?): List<Float>? {
        if (a == null) return null
        val out = ArrayList<Float>()
        for (i in 0 until a.length()) {
            val v = a.optDouble(i, Double.NaN)
            if (v.isNaN()) return null
            out.add(v.toFloat())
        }
        return out
    }

    /**
     * 27 नवंबर 2026 (pure): होम की पूरी स्क्रीन वाली तस्वीर के लिए (तस्वीर का नाम, focus, face). [wide] = चौड़ी स्क्रीन
     * (टैबलेट landscape) और अलग [Avatar.land] तस्वीर दी हो = वही; नहीं = वही एक तस्वीर, वही focus नियम.
     */
    fun frameOf(a: Avatar, wide: Boolean): Triple<String, List<Float>, List<Float>> =
        if (wide && a.land != null) Triple(a.land, CharacterFrame.focusOf(a.landFocus, a.landFace), CharacterFrame.faceOf(a.landFocus, a.landFace))
        else Triple(a.file, CharacterFrame.focusOf(a.focus, a.face), CharacterFrame.faceOf(a.focus, a.face))

    /** ऐप के अंदर वाले पहले, फिर डाउनलोड वाले नए (एक id एक बार; हटाए गए कभी नहीं) */
    // 27 दिसंबर 2026 (मालिक: "साथ दी गई 10 तस्वीरें ही नए कैरेक्टर हों"): इंटरनेट वाली सूची से कोई और विकल्प नहीं जुड़ता
    @Suppress("UNUSED_PARAMETER")
    fun merge(net: List<Avatar>): List<Avatar> = DEFAULTS.filter { it.id !in REMOVED }.distinctBy { it.id }

    /** pref का मान -> दिखने वाला id: कुछ न चुना / हटाया गया अवतार / ORB = null (होम पर चुना हुआ orb - डिफ़ॉल्ट DK Core) */
    // 29 नवंबर 2026 (मालिक: "Core को default orb बना दो"): कुछ न चुना / हटाया गया = ORB (होम पर DK Core). DK वेव ऑर्ब
    // ([DEFAULT_ID] वाली तस्वीर) अब भी चुन सकते हैं - जिसने खुद चुनी थी उसकी वही रहती है
    // 27 दिसंबर 2026 (मालिक: "पहला अपने-आप चुना रहे"): कुछ न चुना / ORB / हटाया गया / अनजाना = पहला नया कैरेक्टर ([DEFAULT_ID])
    // 28 दिसंबर 2026 (मालिक: "मुख्य पन्ने के लिए एक ही साझा चुनाव सहेजो: गोला या पात्र"): खुद चुना [ORB] = null (होम पर गोला);
    // कुछ न चुना / हटाया गया / अनजाना = पहला कैरेक्टर ([DEFAULT_ID]) - पहले जैसा
    fun shownId(pref: String?): String? = if (pref == ORB) null
        else idOf(pref)?.takeIf { id -> id !in REMOVED && BUNDLED.any { it.id == id } } ?: DEFAULT_ID

    /** pref का मान -> अवतार id (ORB = null) */
    fun idOf(pref: String?): String? = pref?.takeIf { it.startsWith(AV) }?.removePrefix(AV)?.takeIf { safeId(it) }

    fun prefFor(id: String?): String = if (id == null) ORB else AV + id

    /** pure: ऐप के अंदर वाले आर्टवर्क की HQ फ़ाइल का नाम (repo `avatars/` और फ़ोन filesDir/avatars) - इंटरनेट वाले का null */
    fun hqName(a: Avatar): String? = if (a.res != null && !a.char && safeId(a.id)) a.id + HQ_SUFFIX else null

    /** pure: HQ तस्वीर आ गई = उसी तस्वीर के हिसाब से न-कटने वाला हिस्सा और "DK" की जगह */
    fun hqLook(a: Avatar): Avatar = a.copy(subject = a.hqSubject ?: a.subject, badgeY = a.hqBadgeY ?: a.badgeY,
        focus = a.hqFocus ?: a.focus, face = a.hqFace ?: a.face)

    /** WebP फ़ाइल की शुरुआत (12 बाइट: "RIFF" .... "WEBP") सही? */
    fun isWebp(head: ByteArray): Boolean = head.size >= 12 && String(head, 0, 4, Charsets.US_ASCII) == "RIFF" &&
        String(head, 8, 4, Charsets.US_ASCII) == "WEBP"

    /** pure: डाउनलोड की गई तस्वीर सच्ची PNG या WebP है (HTML / error पेज नहीं)? */
    fun isImage(head: ByteArray): Boolean = isPng(head) || isWebp(head)

    /** PNG फ़ाइल की शुरुआत (8 बाइट) सही? */
    fun isPng(head: ByteArray): Boolean = head.size >= 8 && head[0] == 0x89.toByte() && head[1] == 'P'.code.toByte() &&
        head[2] == 'N'.code.toByte() && head[3] == 'G'.code.toByte()

    // ------------------------------------------------------------------ फ़ोन
    private fun sp(c: Context) = c.getSharedPreferences("dk_prefs", Context.MODE_PRIVATE)
    fun dir(c: Context): File = File(c.filesDir, "avatars").apply { mkdirs() }

    fun choice(c: Context): String = choiceOf(try { sp(c).getString(PREF, null) } catch (_: Exception) { null })

    /** pure: रखा pref -> Settings में चुना दिखने वाला मान (कुछ नहीं / हटाया गया = डिफ़ॉल्ट ऑर्ब) */
    fun choiceOf(pref: String?): String = prefFor(shownId(pref))

    /**
     * 27 दिसंबर 2026 (मालिक: "पुरानी तस्वीरें पूरी तरह हटाओ"): पहले फ़ोन में उतरी पुराने कैरेक्टर / ऑर्ब की HQ / चौड़ी
     * तस्वीरें (filesDir/avatars) एक बार मिटाओ. सिर्फ़ [REMOVED] वाले नाम - और कुछ नहीं छूता.
     */
    fun purgeOld(c: Context) {
        if (purged) return
        purged = true
        val d = File(c.filesDir, "avatars").takeIf { it.isDirectory } ?: return
        Thread {
            try { d.listFiles()?.filter { oldFile(it.name) }?.forEach { it.delete() } } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
        }.start()
    }

    @Volatile private var purged = false

    /** pure: यह फ़ाइल किसी हटाए गए कैरेक्टर की है? (`<id>.png`, `<id>_hq.webp`, `<id>_hq.png`, `.tmp` भी) */
    fun oldFile(name: String): Boolean = REMOVED.any { name == "$it.png" || name.startsWith(it + "_") || name.startsWith("$it.") }
    fun chosenId(c: Context): String? = shownId(try { sp(c).getString(PREF, null) } catch (_: Exception) { null })
    /**
     * 28 दिसंबर 2026 (मालिक: "गोला चुनने पर पात्र से सही का निशान हटे और मुख्य पन्ने पर तुरंत गोला दिखे"): एक ही साझा pref
     * [PREF] = [ORB]. पात्र चुनना ([chooseAvatar]) = वही pref कैरेक्टर पर. ऐप दोबारा खुले तब भी वही ([chosenId]).
     */
    fun chooseOrb(c: Context) { sp(c).edit().putString(PREF, ORB).apply(); version++ }

    /** होम पर अभी गोला चुना है? (Settings में ✓ - गोला या पात्र, दोनों में से एक ही) */
    fun orbChosen(c: Context): Boolean = chosenId(c) == null

    /**
     * 28 दिसंबर 2026 (मालिक: "Home character में आकार छोटा-बड़ा करने की पट्टी"): कैरेक्टर का आकार % ([CHAR_MIN]..[CHAR_MAX],
     * [CHAR_DEF] = पहले जैसा). सिर या शरीर कभी नहीं कटता ([HomeCharacterView.sizedScale]).
     */
    const val CHAR_SIZE = "home_char_size"
    const val CHAR_MIN = 60
    const val CHAR_MAX = 140
    const val CHAR_DEF = 100
    fun clampCharSize(v: Int): Int = v.coerceIn(CHAR_MIN, CHAR_MAX)
    fun charSize(c: Context): Int = clampCharSize(try { sp(c).getInt(CHAR_SIZE, CHAR_DEF) } catch (_: Exception) { CHAR_DEF })
    fun setCharSize(c: Context, v: Int) { sp(c).edit().putInt(CHAR_SIZE, clampCharSize(v)).apply(); version++ }
    fun chooseAvatar(c: Context, id: String) { sp(c).edit().putString(PREF, prefFor(id)).apply(); version++ }

    /** बदलाव गिनती - होम लौटते ही नया चुनाव दिखे */
    @Volatile var version = 0; private set

    @Volatile private var listMem: Pair<Long, List<Avatar>>? = null

    /** सूची (फ़ोन में रखी index.json + पहले से तय) - हर ताज़ा पर फ़ाइल दोबारा नहीं पढ़ते, बदली हो तभी */
    fun list(c: Context): List<Avatar> {
        val f = File(dir(c), INDEX)
        val stamp = if (f.exists()) f.lastModified() else 0L
        listMem?.let { if (it.first == stamp) return it.second }
        val l = merge(parse(try { f.takeIf { it.exists() }?.readText() } catch (_: Exception) { null }))
        listMem = stamp to l
        return l
    }

    fun byId(c: Context, id: String?): Avatar? = list(c).firstOrNull { it.id == id }?.let { withHq(c, it) }

    /** HQ फ़ाइल फ़ोन में: नई WebP; वो न हो पर पुरानी PNG पहले से आई हो तो वही (दोबारा डाउनलोड नहीं) */
    fun hqFile(c: Context, a: Avatar): File? = hqName(a)?.let { n ->
        val f = File(dir(c), n)
        if (f.exists()) f else File(dir(c), a.id + HQ_LEGACY_SUFFIX).takeIf { it.exists() && it.length() > 64 } ?: f
    }

    /** HQ तस्वीर फ़ोन में आ चुकी? */
    fun hqReady(c: Context, a: Avatar): Boolean = hqFile(c, a)?.let { it.exists() && it.length() > 64 } == true

    fun withHq(c: Context, a: Avatar): Avatar = if (hqReady(c, a)) hqLook(a) else a

    fun file(c: Context, a: Avatar): File = File(dir(c), a.file)

    fun downloaded(c: Context, a: Avatar): Boolean = file(c, a).let { it.exists() && it.length() > 64 }

    private var memKey: String? = null
    private var mem: Bitmap? = null

    /**
     * अवतार की तस्वीर: पहले फ़ोन में डाउनलोड वाली; न हो तो res/drawable-nodpi में उसी नाम की (अगर कभी डाली गई);
     * कुछ नहीं = null (होम पर ORB). कभी क्रैश नहीं.
     */
    fun bitmap(c: Context, a: Avatar, maxPx: Int): Bitmap? {
        if (a.res != null) return hq(c, a, maxPx) ?: bundled(c, a, maxPx)
        val f = file(c, a)
        val key = a.file + "|" + f.lastModified() + "|" + maxPx
        if (key == memKey) mem?.let { return it }
        val b = try {
            if (f.exists()) decode(maxPx) { o -> BitmapFactory.decodeFile(f.path, o) }
            else {
                val res = c.resources.getIdentifier(a.file.removeSuffix(".png"), "drawable", c.packageName)
                if (res != 0) decode(maxPx) { o -> BitmapFactory.decodeResource(c.resources, res, o) } else null
            }
        } catch (e: Throwable) { com.dk.assistant.Quiet.note(e); null }
        if (b != null) { memKey = key; mem = b }
        return b
    }

    private var hqKey: String? = null
    private var hqMem: Bitmap? = null

    /** HQ (डाउनलोड वाली 2048px) तस्वीर - स्क्रीन जितनी ज़रूरत, उतनी ही बड़ी खोलो (memory बचे); न हो = null */
    private fun hq(c: Context, a: Avatar, maxPx: Int): Bitmap? {
        val f = hqFile(c, a)?.takeIf { it.exists() && it.length() > 64 } ?: return null
        val key = a.id + "|" + f.lastModified() + "|" + maxPx
        if (key == hqKey) hqMem?.let { return it }
        val b = try { decode(maxPx) { o -> BitmapFactory.decodeFile(f.path, o) } } catch (e: Throwable) { com.dk.assistant.Quiet.note(e); null }
        if (b == null) { f.delete(); return null }                           // टूटी फ़ाइल = हटाओ, फिर से डाउनलोड होगी
        hqKey = key; hqMem = b
        return b
    }

    private var resKey: String? = null
    private var resMem: Bitmap? = null

    /**
     * ऐप के अंदर वाला आर्टवर्क: drawable-nodpi से असली पिक्सल (सिस्टम कोई scaling नहीं करता), फिर बड़ा दिखाने के लिए
     * [smoothUp] (फ़िल्टर चालू, 2x-2x करके - High quality). फ़ाइल खुद कभी नहीं बदलती.
     */
    fun bundled(c: Context, a: Avatar, maxPx: Int): Bitmap? {
        val key = a.id + "|" + maxPx
        if (key == resKey) resMem?.let { return it }
        val b = try {
            val id = c.resources.getIdentifier(a.res, "drawable", c.packageName)
            if (id == 0) null else BitmapFactory.decodeResource(c.resources, id, BitmapFactory.Options().apply { inScaled = false })
        } catch (e: Throwable) { com.dk.assistant.Quiet.note(e); null } ?: return null
        val out = try { smoothUp(b, upTarget(maxPx)) } catch (e: Throwable) { com.dk.assistant.Quiet.note(e); b }
        resKey = key; resMem = out
        return out
    }

    /** छोटा प्रीव्यू (Settings): असली पिक्सल, बिना बदले */
    fun thumb(c: Context, a: Avatar): Bitmap? = try {
        val hf = hqFile(c, a)?.takeIf { it.exists() && it.length() > 64 }
        if (hf != null) decode(THUMB_PX) { o -> BitmapFactory.decodeFile(hf.path, o) }
        else if (a.res != null) {
            val id = c.resources.getIdentifier(a.res, "drawable", c.packageName)
            if (id == 0) null else BitmapFactory.decodeResource(c.resources, id, BitmapFactory.Options().apply { inScaled = false })
        } else file(c, a).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    } catch (e: Throwable) { com.dk.assistant.Quiet.note(e); null }

    /** Settings की छोटी जाली के लिए HQ तस्वीर इतनी (पूरी 2048px नहीं) */
    const val THUMB_PX = 384

    /** pure: बड़ा करने की हद (बहुत बड़ा bitmap = ज़्यादा memory; 1440px काफ़ी) */
    fun upTarget(maxPx: Int): Int = maxPx.coerceIn(256, 1440)

    /** pure: लंबी भुजा [target] तक पहुँचने के लिए 2x वाले कदम (आख़िरी कदम ठीक target तक) */
    fun upSteps(longSide: Int, target: Int): List<Int> {
        val out = ArrayList<Int>()
        var s = longSide
        while (s < target) { s = minOf(s * 2, target); out.add(s) }
        return out
    }

    /** फ़िल्टर चालू रखकर धीरे-धीरे (2x) बड़ा - एक बार में 15x खींचने से कहीं नरम */
    private fun smoothUp(src: Bitmap, target: Int): Bitmap {
        val long = maxOf(src.width, src.height)
        var b = src
        for (side in upSteps(long, target)) {
            val f = side.toFloat() / long
            val n = Bitmap.createScaledBitmap(b, maxOf(1, (src.width * f).toInt()), maxOf(1, (src.height * f).toInt()), true)
            if (b !== src) b.recycle()
            b = n
        }
        return b
    }

    private fun decode(maxPx: Int, go: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        go(o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= maxPx) s *= 2
        return go(BitmapFactory.Options().apply { inSampleSize = s })
    }

    private var landKey: String? = null
    private var landMem: Bitmap? = null

    /** 27 नवंबर 2026: चौड़ी स्क्रीन वाली अलग तस्वीर ([Avatar.land]) - फ़ोन में हो तो (स्क्रीन जितनी बड़ी), नहीं = null */
    fun landBitmap(c: Context, a: Avatar, maxPx: Int): Bitmap? {
        val n = a.land ?: return null
        val f = File(dir(c), n).takeIf { it.exists() && it.length() > 64 } ?: return null
        val key = n + "|" + f.lastModified() + "|" + maxPx
        if (key == landKey) landMem?.let { return it }
        val b = try { decode(maxPx) { o -> BitmapFactory.decodeFile(f.path, o) } } catch (e: Throwable) { com.dk.assistant.Quiet.note(e); null }
        if (b == null) { f.delete(); return null }
        landKey = key; landMem = b
        return b
    }

    /** चौड़ी स्क्रीन वाली तस्वीर इंटरनेट से (एक बार). [done] UI thread पर */
    fun fetchLand(c: Context, a: Avatar, done: (Boolean) -> Unit = {}) {
        val app = c.applicationContext
        val n = a.land ?: return
        if (!busy.add("land:" + n)) return
        Thread {
            var ok = false
            try { ok = save(app, n, MAX_BYTES) } catch (e: Throwable) { com.dk.assistant.Quiet.note(e) } finally { busy.remove("land:" + n) }
            main.post { try { done(ok) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) } }
        }.start()
    }

    private val busy = java.util.Collections.synchronizedSet(HashSet<String>())
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** इंटरनेट से: नई सूची + चुना अवतार (पहले से हो तो दोबारा नहीं). [done] UI thread पर (true = तस्वीर तैयार) */
    fun fetch(c: Context, id: String?, done: (Boolean) -> Unit = {}) {
        val app = c.applicationContext
        val key = id ?: "-"
        if (!busy.add(key)) return
        Thread {
            var ok = false
            try {
                refreshIndex(app)
                val a = byId(app, id)
                ok = a != null && (downloaded(app, a) || download(app, a))
            } catch (e: Throwable) { com.dk.assistant.Quiet.note(e) } finally { busy.remove(key) }
            main.post { try { done(ok) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) } }
        }.start()
    }

    /** इंटरनेट से HQ तस्वीर (एक बार, फिर फ़ोन में). [done] UI thread पर (true = HQ तैयार) */
    fun fetchHq(c: Context, a: Avatar, done: (Boolean) -> Unit = {}) {
        val app = c.applicationContext
        val name = hqName(a) ?: return
        if (hqReady(app, a)) { main.post { done(true) }; return }
        if (!busy.add("hq:" + a.id)) return
        Thread {
            var ok = false
            try { ok = save(app, name, HQ_MAX_BYTES) } catch (e: Throwable) { com.dk.assistant.Quiet.note(e) } finally { busy.remove("hq:" + a.id) }
            main.post { try { done(ok) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) } }
        }.start()
    }

    private fun refreshIndex(c: Context) {
        val bytes = get(BASE + INDEX, 256 * 1024) ?: return
        val txt = String(bytes, Charsets.UTF_8)
        if (parse(txt).isEmpty()) return
        val f = File(dir(c), INDEX)
        File(dir(c), "$INDEX.tmp").apply { writeText(txt); renameTo(f) }
    }

    private fun download(c: Context, a: Avatar): Boolean = save(c, a.file, MAX_BYTES)

    /** repo `avatars/[name]` -> फ़ोन; सिर्फ़ सच्ची PNG / WebP जो खुलती हो */
    private fun save(c: Context, name: String, max: Int): Boolean {
        if (!safeFile(name)) return false
        val bytes = get(BASE + name, max) ?: return false
        if (!isImage(bytes)) return false
        val tmp = File(dir(c), "$name.tmp")
        tmp.writeBytes(bytes)
        // सच में खुलने वाली तस्वीर है? तभी रखो
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(tmp.path, o)
        if (o.outWidth <= 0) { tmp.delete(); return false }
        return tmp.renameTo(File(dir(c), name))
    }

    private fun get(url: String, max: Int): ByteArray? {
        val con = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 12000; readTimeout = 20000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "DK-Assistant")
        }
        return try {
            if (con.responseCode !in 200..299) return null
            val out = java.io.ByteArrayOutputStream()
            con.inputStream.use { ins ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = ins.read(buf); if (n < 0) break
                    out.write(buf, 0, n); if (out.size() > max) return null
                }
            }
            out.toByteArray()
        } finally { con.disconnect() }
    }
}
