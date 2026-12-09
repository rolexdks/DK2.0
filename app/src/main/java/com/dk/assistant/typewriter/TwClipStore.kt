package com.dk.assistant.typewriter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File

/**
 * 9 दिसंबर 2026 (मालिक: "Smart Clipboard + Screenshot - सिर्फ़ फ़ोन में"): क्लिपबोर्ड इतिहास और उसकी इमेज
 * ऐप की निजी जगह (filesDir/tw_clips, backup बंद) में - कोई सर्वर / cloud नहीं. इमेज यहीं की कॉपी होती है ताकि
 * दूसरे ऐप में चिपकाने के लिए FileProvider से थोड़ी देर की इजाज़त दी जा सके.
 */
object TwClipStore {
    private const val DIR = "tw_clips"
    private const val LIST = "clips.json"
    private const val MAX_IMAGE_BYTES = 12L * 1024 * 1024

    fun dir(c: Context): File = File(c.filesDir, DIR).apply { mkdirs() }

    fun load(c: Context, clip: TwClip) = runCatching { clip.import(File(dir(c), LIST).takeIf { it.exists() }?.readText()) }

    /** [json] = [TwClip.export] (मुख्य धागे पर लिया), यहाँ IO पर लिखा */
    fun write(c: Context, json: String) = runCatching {
        val tmp = File(dir(c), "$LIST.tmp")
        tmp.writeText(json)
        tmp.renameTo(File(dir(c), LIST))
    }

    /** किसी content:// इमेज की अपनी कॉपी (बहुत बड़ी = नहीं) */
    fun copyImage(c: Context, uri: Uri, prefix: String): File? = runCatching {
        val type = c.contentResolver.getType(uri).orEmpty()
        val ext = if (type.contains("jpeg") || type.contains("jpg")) "jpg" else if (type.contains("webp")) "webp" else "png"
        val out = File(dir(c), "${prefix}_${System.currentTimeMillis()}.$ext")
        var n = 0L
        c.contentResolver.openInputStream(uri)?.use { inp ->
            out.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val r = inp.read(buf)
                    if (r < 0) break
                    n += r
                    if (n > MAX_IMAGE_BYTES) break
                    o.write(buf, 0, r)
                }
            }
        } ?: return null
        if (n > MAX_IMAGE_BYTES || n == 0L) { out.delete(); null } else out
    }.getOrNull()

    fun delete(path: String?) { path?.let { p -> runCatching { File(p).takeIf { it.parentFile?.name == DIR }?.delete() } } }

    /** छोटा चित्र (चिप / पैनल) - [px] लंबी भुजा */
    fun thumb(path: String, px: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        var s = 1
        while (o.outWidth / (s * 2) >= px && o.outHeight / (s * 2) >= px) s *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s })
    }.getOrNull()

    fun uri(c: Context, path: String): Uri = FileProvider.getUriForFile(c, "${c.packageName}.files", File(path))

    fun mime(path: String): String = when (path.substringAfterLast('.').lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> "image/png"
    }

    /** स्क्रीनशॉट पढ़ने की इजाज़त (Android 13+ = READ_MEDIA_IMAGES, पहले = READ_EXTERNAL_STORAGE) */
    fun shotPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_IMAGES else android.Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasShotPermission(c: Context): Boolean = c.checkSelfPermission(shotPermission()) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** नाम / फ़ोल्डर से स्क्रीनशॉट है? (Screenshots, Screen capture, स्क्रीनशॉट...) */
    fun looksLikeShot(name: String?, path: String?): Boolean {
        val s = "${name.orEmpty()} ${path.orEmpty()}".lowercase()
        return s.contains("screenshot") || s.contains("screen_shot") || s.contains("screen shot") || s.contains("screencap") ||
            s.contains("screen capture") || s.contains("स्क्रीनशॉट")
    }

    /**
     * सबसे नया स्क्रीनशॉट (पिछले [withinS] सेकंड का) - id + uri. सिर्फ़ तभी पूछा जाता है जब कीबोर्ड खुलता है
     * (कोई पीछे से गैलरी पर नज़र / ContentObserver नहीं - 23 नवंबर 2026 का निजता नियम वैसा ही).
     */
    @Suppress("DEPRECATION")
    fun latestShot(c: Context, withinS: Long): Pair<Long, Uri>? = runCatching {
        if (!hasShotPermission(c)) return null
        val pathCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH else MediaStore.Images.Media.DATA
        val cols = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, pathCol, MediaStore.Images.Media.DATE_ADDED)
        val since = System.currentTimeMillis() / 1000 - withinS
        val sel = "${MediaStore.Images.Media.DATE_ADDED} >= ?" + if (Build.VERSION.SDK_INT >= 29) " AND ${MediaStore.Images.Media.IS_PENDING} = 0" else ""
        c.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cols, sel, arrayOf(since.toString()),
            "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { cur ->
            var n = 0
            while (cur.moveToNext() && n++ < SHOT_SCAN_ROWS) {
                if (looksLikeShot(cur.getString(1), cur.getString(2))) {
                    val id = cur.getLong(0)
                    return id to Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id.toString())
                }
            }
            null
        }
    }.getOrNull()

    private const val SHOT_SCAN_ROWS = 5
}
