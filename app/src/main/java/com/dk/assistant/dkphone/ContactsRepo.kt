package com.dk.assistant.dkphone

import android.Manifest
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract

/** फ़ोन के संपर्क (READ_CONTACTS) */
object ContactsRepo {
    data class Contact(
        val id: Long, val name: String, val number: String, val photoUri: String?, val starred: Boolean, val city: String? = null,
    )

    @Volatile private var cache: List<Contact>? = null
    @Volatile private var cacheAt = 0L

    fun all(c: Context, fresh: Boolean = false): List<Contact> {
        if (!PhoneRoles.has(c, Manifest.permission.READ_CONTACTS)) return emptyList()
        val now = System.currentTimeMillis()
        cache?.let { if (!fresh && now - cacheAt < 30_000) return it }
        val out = LinkedHashMap<String, Contact>()
        runCatching {
            c.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
                    ContactsContract.CommonDataKinds.Phone.STARRED,
                ), null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC",
            )?.use { cur ->
                while (cur.moveToNext()) {
                    val num = cur.getString(2) ?: continue
                    val k = PhoneRules.key(num); if (k.isEmpty() || out.containsKey(k)) continue
                    out[k] = Contact(cur.getLong(0), cur.getString(1) ?: num, num, cur.getString(3), cur.getInt(4) == 1)
                }
            }
        }
        val list = out.values.toList()
        cache = list; cacheAt = now
        return list
    }

    fun invalidate() { cache = null }

    fun byNumber(c: Context, number: String?): Contact? {
        val k = PhoneRules.key(number); if (k.isEmpty()) return null
        all(c).firstOrNull { PhoneRules.key(it.number) == k }?.let { return it }
        if (!PhoneRoles.has(c, Manifest.permission.READ_CONTACTS)) return null
        return runCatching {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            c.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup._ID, ContactsContract.PhoneLookup.DISPLAY_NAME,
                ContactsContract.PhoneLookup.PHOTO_URI, ContactsContract.PhoneLookup.STARRED), null, null, null)?.use { cur ->
                if (cur.moveToFirst()) Contact(cur.getLong(0), cur.getString(1) ?: number!!, number!!, cur.getString(2), cur.getInt(3) == 1) else null
            }
        }.getOrNull()
    }

    fun isSaved(c: Context, number: String?) = byNumber(c, number) != null

    /** शहर - सिर्फ़ संपर्क में सेव पते से (कोई ऑनलाइन लुकअप नहीं) */
    fun city(c: Context, contactId: Long): String? {
        if (!PhoneRoles.has(c, Manifest.permission.READ_CONTACTS)) return null
        return runCatching {
            c.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.StructuredPostal.CITY),
                "${ContactsContract.Data.CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?",
                arrayOf(contactId.toString(), ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE), null,
            )?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun favourites(c: Context): List<Contact> {
        val extra = DkPhonePrefs.favKeys(c)
        return all(c).filter { it.starred || PhoneRules.key(it.number) in extra }
    }

    fun isFav(c: Context, number: String) = favourites(c).any { PhoneRules.samePhone(it.number, number) }
}
