package com.dk.assistant.mascot

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.dk.assistant.DKLog
import com.dk.assistant.plus.models.ModelCatalog
import com.dk.assistant.plus.models.ModelManager
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 26 दिसंबर 2026 (मालिक: "DK दोस्त 3D, APK में भारी चीज़ नहीं"): Filament की `.so` APK में नहीं -
 * [MascotFiles] की AAR (Maven Central, SHA-256 pinned) उतरती है, उसमें से सिर्फ़ इस फ़ोन के ABI की दो `.so`
 * `filesDir/mascot/lib/<संस्करण>/<abi>/` में निकलती हैं और [System.load] से जुड़ती हैं.
 *
 * Filament / Gltfio वाला `init` कभी नहीं बुलाते - वही दोनों `System.loadLibrary` करते (APK में .so नहीं = crash).
 * पहले filament-jni, फिर gltfio-jni (gltfio की DT_NEEDED = libfilament-jni.so, पहले से जुड़ी = soname से मिलती).
 * कुछ भी न मिले / न जुड़े = false, होम पहले वाला orb दिखाता है - crash कभी नहीं.
 */
object MascotNative {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var loaded: Boolean? = null
    /** आख़िरी गड़बड़ी (log / Settings संदेश) */
    @Volatile var why: String = ""; private set
    @Volatile private var fetching = false

    fun abi(): String? = MascotFiles.abi(android.os.Build.SUPPORTED_ABIS)

    private fun libDir(c: Context, abi: String) = File(c.filesDir, "mascot/lib/${MascotFiles.FILAMENT_VERSION}/$abi")
    private fun lib(c: Context, abi: String, name: String) = File(libDir(c, abi), name)

    fun glb(c: Context): File = ModelManager.file(c, MascotFiles.GLB)
    /** 26 दिसंबर 2026: कौन सा पात्र (पुराना सफ़ेद दोस्त / DK चंदू) - .so दोनों की एक ही */
    fun glb(c: Context, model: ModelCatalog.Asset): File = ModelManager.file(c, model)

    /** सब फ़ोन में: GLB + दोनों .so निकली हुई (AAR बाद में मिटा भी दें तो भी चले) */
    fun ready(c: Context): Boolean = ready(c, MascotFiles.GLB)

    fun ready(c: Context, model: ModelCatalog.Asset): Boolean {
        val a = abi() ?: return false
        return ModelManager.ready(c, model) && MascotFiles.LOAD_ORDER.all { lib(c, a, it.second).let { f -> f.isFile && f.length() > 0 } }
    }

    /** पीछे से उतारो + निकालो; [done] main thread पर (true = तैयार) */
    fun fetch(c: Context, done: (Boolean) -> Unit) = fetch(c, MascotFiles.GLB, done)

    fun fetch(c: Context, model: ModelCatalog.Asset, done: (Boolean) -> Unit) {
        val app = c.applicationContext
        if (fetching) return
        fetching = true
        io.launch {
            val r = try { prepare(app, model) } catch (e: Exception) { e.message ?: e.javaClass.simpleName } finally { fetching = false }
            if (r != null) { why = r; DKLog.d("DK दोस्त 3D: तैयार नहीं - $r") }
            main.post { done(r == null) }
        }
    }

    /** null = सफल, नहीं तो कारण */
    private suspend fun prepare(c: Context, model: ModelCatalog.Asset): String? {
        val a = abi() ?: return "इस फ़ोन का ABI (${android.os.Build.SUPPORTED_ABIS.joinToString()}) Filament में नहीं"
        ModelManager.download(c, model)?.let { return "${model.id}: $it" }
        for ((asset, name) in MascotFiles.LOAD_ORDER) {
            val out = lib(c, a, name)
            if (out.isFile && out.length() > 0) continue
            ModelManager.download(c, asset)?.let { return "${asset.id}: $it" }
            extract(ModelManager.file(c, asset), MascotFiles.entry(a, name), out)
            // .so निकल गई = AAR की ज़रूरत नहीं (फ़ोन में ~12 MB कम)
            try { ModelManager.file(c, asset).delete() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
        }
        return null
    }

    private fun extract(aar: File, entry: String, out: File) {
        out.parentFile?.mkdirs()
        val tmp = File(out.path + ".part")
        ZipFile(aar).use { z ->
            val e = z.getEntry(entry) ?: throw IOException("$entry AAR में नहीं")
            z.getInputStream(e).use { inp -> FileOutputStream(tmp).use { inp.copyTo(it, 64 * 1024) } }
            if (e.size >= 0 && tmp.length() != e.size) { tmp.delete(); throw IOException("$entry अधूरी") }
        }
        out.delete()
        if (!tmp.renameTo(out)) throw IOException("${out.name} सेव नहीं हुई")
        out.setReadOnly()
    }

    /** दोनों .so जोड़ो (एक बार). false = इस फ़ोन पर नहीं चलेगा */
    @Synchronized fun load(c: Context): Boolean {
        loaded?.let { return it }
        val a = abi()
        val ok = if (a == null) { why = "ABI नहीं"; false } else try {
            for ((_, name) in MascotFiles.LOAD_ORDER) System.load(lib(c, a, name).absolutePath)
            true
        } catch (t: Throwable) {
            why = "${t.javaClass.simpleName}: ${t.message}"
            DKLog.d("DK दोस्त 3D: .so नहीं जुड़ी - $why")
            // ख़राब / अधूरी .so = मिटा दो, अगली बार ऐप खुलने पर फिर से उतरे (हमेशा के लिए orb पर न अटके)
            try { libDir(c, a).deleteRecursively() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
            false
        }
        loaded = ok
        return ok
    }
}
