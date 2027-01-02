package com.dk.assistant.speech

import android.content.Context
import com.dk.assistant.DKLog
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * 2 जनवरी 2027: DK आवाज़ के मॉडल (APK में नहीं - AGENTS.md का साइज़ नियम). filesDir/tinyasr/ में:
 *  - models.json (सूची, रोज़ ताज़ा; इंटरनेट न हो तो पुरानी)
 *  - <नाम>.tzf / silero_vad.onnx (gzip खुली) + <नाम>.meta (link, version, languages)
 * सिर्फ़ चुनी भाषा वाली फ़ाइल + silero-vad उतरती है. gzip खोलकर .part में, फिर नाम बदलो. एक बार उतरने के बाद
 * सूची / इंटरनेट के बिना चलता है ([installed] सिर्फ़ .meta देखता है).
 */
object TinyModels {
    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    }

    fun dir(c: Context): File = File(c.filesDir, "tinyasr").apply { mkdirs() }

    data class Local(val file: File, val url: String, val version: Int, val languages: List<String>)

    private fun metaOf(f: File): Local? = runCatching {
        val m = File(f.path + ".meta")
        if (!f.isFile || !m.isFile || f.length() == 0L) return null
        val o = JSONObject(m.readText())
        val ls = o.optJSONArray("languages") ?: JSONArray()
        Local(f, o.optString("url"), o.optInt("version"), (0 until ls.length()).map { ls.optString(it) })
    }.getOrNull()

    private fun locals(c: Context): List<Local> =
        dir(c).listFiles()?.filter { !it.name.endsWith(".meta") && !it.name.endsWith(".part") && it.name != "models.json" }
            ?.mapNotNull { metaOf(it) }.orEmpty()

    /** फ़ोन में उतरी फ़ाइल जो इस कोड को पढ़ सके (इस tinyasr संस्करण से बड़ी नहीं), सबसे नई */
    fun installedFor(c: Context, code: String, lib: Int = TinyNative.versionOrZero()): File? =
        locals(c).filter { it.version <= lib && it.languages.any { l -> TinyCatalog.norm(l) == TinyCatalog.norm(code) } }
            .maxByOrNull { it.version }?.file

    data class Pair(val model: File, val vad: File)

    fun installed(c: Context, lang: DkSpeechLang): Pair? {
        val lib = TinyNative.versionOrZero()
        if (lib <= 0) return null
        val m = installedFor(c, lang.code, lib) ?: return null
        val v = installedFor(c, TinyCatalog.VAD, lib) ?: return null
        return Pair(m, v)
    }

    /** सूची: पुरानी (रोज़ से कम) या इंटरनेट न हो तो फ़ोन वाली; नहीं तो ताज़ा उतारो */
    fun catalog(c: Context, fresh: Boolean = false): List<TinyCatalog.Entry>? {
        val f = File(dir(c), "models.json")
        val old = if (f.isFile) runCatching { TinyCatalog.parse(f.readText()) }.getOrNull() else null
        val age = System.currentTimeMillis() - f.lastModified()
        if (old != null && !fresh && age < DkSpeechRules.CATALOG_MAX_AGE_MS) return old
        return runCatching {
            http.newCall(Request.Builder().url(TinyCatalog.URL).build()).execute().use { r ->
                if (!r.isSuccessful) error("HTTP ${r.code}")
                val body = r.body?.string().orEmpty()
                val list = TinyCatalog.parse(body)
                if (list.isEmpty()) error("खाली सूची")
                val tmp = File(dir(c), "models.json.part"); tmp.writeText(body)
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
                list
            }
        }.getOrElse { DKLog.d("DK आवाज़: सूची नहीं मिली (${it.message}) - पुरानी"); old }
    }

    /** इस भाषा को क्या उतारना होगा (और कुल कितने MB) - Settings में दिखाने को */
    fun plan(c: Context, lang: DkSpeechLang): List<TinyCatalog.Entry> {
        val lib = TinyNative.versionOrZero()
        val cat = catalog(c) ?: return emptyList()
        return TinyCatalog.needed(TinyCatalog.resolve(cat, lib), lang)
            .filter { e -> locals(c).none { it.url == e.url && it.file.isFile } }
    }

    /**
     * चुनी भाषा की फ़ाइल + silero-vad तैयार करो (जो पहले से वही link है उसे नहीं). ब्लॉक करता है (worker / IO thread).
     * [progress] (फ़ाइल, उतरे bytes, कुल bytes). नतीजा null = नहीं हुआ ([why] में कारण).
     */
    fun ensure(c: Context, lang: DkSpeechLang, force: Boolean = false, progress: (String, Long, Long) -> Unit): Pair? {
        if (!force) installed(c, lang)?.let { return it }
        val lib = TinyNative.versionOrZero()
        if (lib <= 0) { why = DkSpeechRules.NO_LIB; return null }
        val cat = catalog(c, fresh = force) ?: run { why = DkSpeechRules.NO_LIST; return null }
        val need = TinyCatalog.needed(TinyCatalog.resolve(cat, lib), lang)
        if (need.isEmpty()) { why = DkSpeechRules.NO_LANG; return null }
        for (e in need) {
            val have = locals(c).firstOrNull { it.url == e.url }
            if (have != null && !force) continue
            val label = if (e.has(TinyCatalog.VAD)) "बोलना/चुप्पी पहचान" else lang.title
            if (!download(c, e, label, progress)) return null
        }
        cleanup(c, TinyCatalog.resolve(cat, lib))
        return installed(c, lang) ?: run { why = DkSpeechRules.NO_NET; null }
    }

    @Volatile var why: String = ""
        private set

    private class Counting(i: InputStream, val each: (Long) -> Unit) : FilterInputStream(i) {
        var n = 0L
        override fun read(): Int = super.read().also { if (it >= 0) { n++; each(n) } }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) { n += it; each(n) } }
    }

    private fun download(c: Context, e: TinyCatalog.Entry, label: String, progress: (String, Long, Long) -> Unit): Boolean {
        val out = File(dir(c), e.fileName)
        val part = File(out.path + ".part")
        return runCatching {
            http.newCall(Request.Builder().url(e.url).build()).execute().use { r ->
                if (!r.isSuccessful) error("HTTP ${r.code}")
                val body = r.body ?: error("खाली")
                val total = body.contentLength()
                var last = -1L
                val cnt = Counting(body.byteStream()) { n -> if (n - last >= 256 * 1024 || n == total) { last = n; progress(label, n, total) } }
                GZIPInputStream(cnt, 64 * 1024).use { gz -> part.outputStream().use { o -> gz.copyTo(o, 64 * 1024) } }
            }
            File(out.path + ".meta").writeText(JSONObject().put("url", e.url).put("version", e.version)
                .put("languages", JSONArray(e.languages)).toString())
            if (out.exists()) out.delete()
            if (!part.renameTo(out)) error("नाम नहीं बदला")
            DKLog.d("DK आवाज़: ${e.fileName} उतरी (${out.length() / 1_048_576} MB)")
            true
        }.getOrElse {
            part.delete()
            why = DkSpeechRules.NO_NET
            DKLog.d("DK आवाज़: ${e.fileName} नहीं उतरी (${it.message})")
            false
        }
    }

    /** जिस फ़ाइल को अब कोई कोड नहीं चुनता, हटाओ (पुराना version) */
    private fun cleanup(c: Context, best: Map<String, TinyCatalog.Entry>) {
        val urls = best.values.map { it.url }.toSet()
        for (l in locals(c)) if (l.url !in urls) { l.file.delete(); File(l.file.path + ".meta").delete() }
    }

    /** load नहीं हुई = फ़ाइल हटाओ (अगली बार दोबारा उतरेगी) */
    fun drop(f: File) { f.delete(); File(f.path + ".meta").delete() }

    fun sizeOnPhone(c: Context): Long = locals(c).sumOf { it.file.length() }
}
