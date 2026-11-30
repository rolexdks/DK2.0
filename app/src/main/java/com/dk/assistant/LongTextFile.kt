package com.dk.assistant

import android.content.ContentValues
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream

/**
 * 30 नवंबर 2026 (मालिक): लंबा टेक्स्ट -> .txt (UTF-8) / .docx / .pdf, Download/DK में (Android 10+ MediaStore = कोई इजाज़त नहीं).
 * .pdf और .docx में Noto Sans Devanagari (res/font) - हिंदी के अक्षर न टूटें.
 */
object LongTextFile {
    const val FOLDER = "DK"

    fun font(c: Context): Typeface? = try { androidx.core.content.res.ResourcesCompat.getFont(c, R.font.noto_sans_devanagari) } catch (e: Exception) { Quiet.note(e); null }

    // res/font की .ttf = सादी फ़ाइल (XML नहीं), openRawResource से पढ़ी जाती है; lint सिर्फ़ raw प्रकार मानता है
    @android.annotation.SuppressLint("ResourceType")
    private fun fontBytes(c: Context): ByteArray? = try { c.resources.openRawResource(R.font.noto_sans_devanagari).use { it.readBytes() } } catch (e: Exception) { Quiet.note(e); null }

    fun bytes(c: Context, title: String, text: String, f: LongText.Format): ByteArray = when (f) {
        LongText.Format.TXT -> ((if (title.isNotBlank() && !text.trimStart().startsWith(title)) "$title\n\n" else "") + text).toByteArray(Charsets.UTF_8)
        LongText.Format.DOCX -> LongDocx.build(title, text, fontBytes(c))
        LongText.Format.PDF -> pdf(c, title, text)
    }

    /** A4 PDF, Android का अपना text इंजन (देवनागरी जोड़-अक्षर सही) + Noto Sans Devanagari; लंबा टेक्स्ट = कई पेज */
    fun pdf(c: Context, title: String, text: String): ByteArray {
        val tf = font(c) ?: Typeface.DEFAULT
        val doc = PdfDocument()
        val pw = 595; val ph = 842; val m = 48; val w = pw - 2 * m
        val body = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { textSize = 11.5f; color = Color.rgb(30, 30, 30); typeface = tf }
        val head = TextPaint(body).apply { textSize = 18f; color = Color.rgb(20, 40, 90); isFakeBoldText = true }
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var y = 0f
        fun newPage() {
            page?.let { doc.finishPage(it) }
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, pageNo).create())
            y = m.toFloat()
        }
        fun draw(t: String, paint: TextPaint, gapAfter: Float) {
            if (t.isEmpty()) { y += gapAfter; return }
            val lay = StaticLayout.Builder.obtain(t, 0, t.length, paint, w).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f, 1.08f).build()
            for (line in 0 until lay.lineCount) {
                val top = lay.getLineTop(line); val bot = lay.getLineBottom(line)
                if (page == null || y + (bot - top) > ph - m) newPage()
                val cv = page!!.canvas
                cv.save(); cv.translate(m.toFloat(), y - top); cv.clipRect(0, top, w, bot); lay.draw(cv); cv.restore()
                y += (bot - top)
            }
            y += gapAfter
        }
        newPage()
        if (title.isNotBlank()) draw(title, head, 14f)
        for (raw in text.replace("\r", "").split('\n')) {
            val l = raw.trimEnd()
            if (l.isBlank()) y += 6f
            else if (l.startsWith("#")) draw(l.trimStart('#').trim(), head, 6f)
            else draw(l, body, 3f)
        }
        page?.let { doc.finishPage(it) }
        val bo = ByteArrayOutputStream()
        try { doc.writeTo(bo) } finally { doc.close() }
        return bo.toByteArray()
    }

    data class Saved(val uri: Uri, val where: String)

    /** Android 10+: Download/DK/<नाम> (कोई इजाज़त नहीं). पुराना Android = null (तब जगह खुद चुनें - SAF). गलती = exception */
    fun saveDownloads(c: Context, name: String, f: LongText.Format, data: ByteArray): Saved? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val cv = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, f.mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val cr = c.contentResolver
        val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: throw IllegalStateException("फ़ाइल नहीं बनी")
        try {
            cr.openOutputStream(uri)?.use { it.write(data) } ?: throw IllegalStateException("फ़ाइल नहीं खुली")
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            try { cr.delete(uri, null, null) } catch (x: Exception) { Quiet.note(x) }      // अधूरी फ़ाइल न बचे
            throw e
        }
        return Saved(uri, "Download/$FOLDER/$name")
    }

    /** SAF से चुनी जगह पर लिखो */
    fun write(c: Context, uri: Uri, data: ByteArray) {
        c.contentResolver.openOutputStream(uri)?.use { it.write(data) } ?: throw IllegalStateException("फ़ाइल नहीं खुली")
    }

    fun errorText(e: Throwable): String = LongText.errorText(e.message.orEmpty(), e is SecurityException)
}
