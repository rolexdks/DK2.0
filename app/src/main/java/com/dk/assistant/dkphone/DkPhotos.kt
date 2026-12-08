package com.dk.assistant.dkphone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File

/**
 * कॉल स्क्रीन की फ़ोटो। क्रम: उपयोगकर्ता की लगाई फ़ोटो (इस संपर्क की) → फ़ोन के संपर्क की फ़ोटो →
 * डिफ़ॉल्ट कॉल-स्क्रीन फ़ोटो → नाम के पहले अक्षर। फ़ाइलें ऐप के अंदर रहती हैं (रीस्टार्ट के बाद भी)।
 */
object DkPhotos {
    private fun dir(c: Context) = File(c.filesDir, "dkphone/photos").apply { mkdirs() }
    fun defaultFile(c: Context) = File(dir(c), "default.jpg")
    fun contactFile(c: Context, number: String) = File(dir(c), "c_${PhoneRules.key(number)}.jpg")

    /** गैलरी से चुनी फ़ोटो को छोटा करके सेव करो (null number = डिफ़ॉल्ट) */
    fun save(c: Context, src: Uri, number: String?): Boolean = runCatching {
        val bmp = decode(c, src, 720) ?: return false
        val f = if (number.isNullOrBlank()) defaultFile(c) else contactFile(c, number)
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        true
    }.getOrDefault(false)

    fun clear(c: Context, number: String?) {
        (if (number.isNullOrBlank()) defaultFile(c) else contactFile(c, number)).delete()
    }

    fun hasOwn(c: Context, number: String?) = !number.isNullOrBlank() && contactFile(c, number).exists()

    private fun decode(c: Context, uri: Uri, max: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (o.outWidth / (s * 2) >= max && o.outHeight / (s * 2) >= max) s *= 2
        return c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
    }

    /** null = फ़ोटो नहीं, अक्षर दिखाओ */
    fun resolve(c: Context, number: String?, contactPhoto: String? = null): Bitmap? {
        if (!number.isNullOrBlank()) {
            val own = contactFile(c, number)
            if (own.exists()) BitmapFactory.decodeFile(own.path)?.let { return it }
        }
        val cp = contactPhoto ?: ContactsRepo.byNumber(c, number)?.photoUri
        if (cp != null) runCatching { c.contentResolver.openInputStream(Uri.parse(cp))?.use { BitmapFactory.decodeStream(it) } }.getOrNull()?.let { return it }
        val d = defaultFile(c)
        if (d.exists()) BitmapFactory.decodeFile(d.path)?.let { return it }
        return null
    }

    /** छोटी सूची-फ़ोटो (डिफ़ॉल्ट फ़ोटो नहीं - सूची में अक्षर बेहतर पहचान देते हैं) */
    fun thumb(c: Context, number: String?, contactPhoto: String?): Bitmap? {
        if (!number.isNullOrBlank()) {
            val own = contactFile(c, number)
            if (own.exists()) return BitmapFactory.decodeFile(own.path, BitmapFactory.Options().apply { inSampleSize = 4 })
        }
        if (contactPhoto != null) return runCatching { c.contentResolver.openInputStream(Uri.parse(contactPhoto))?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
        return null
    }
}
