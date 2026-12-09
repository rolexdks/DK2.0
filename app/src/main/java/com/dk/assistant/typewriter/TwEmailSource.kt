package com.dk.assistant.typewriter

import android.Manifest
import android.accounts.AccountManager
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract

/**
 * 9 दिसंबर 2026 (मालिक: "सेव किए हुए ईमेल (कॉन्टैक्ट या ऑटोफिल से)"): ईमेल सुझाव की सूची - फ़ोन में ही.
 * क्रम: पहले लिखे (इस कीबोर्ड से ईमेल-खानों में) -> DK के जुड़े Google खाते -> फ़ोन के खाते -> कॉन्टैक्ट (ज़्यादा बात वाले पहले).
 * कॉन्टैक्ट सिर्फ़ तब जब READ_CONTACTS की इजाज़त पहले से हो (कीबोर्ड खुद नहीं माँगता).
 */
object TwEmailSource {
    private const val MAX_CONTACTS = 400

    fun load(c: Context): List<String> {
        val out = ArrayList<String>()
        fun add(e: String?) { val v = e?.trim().orEmpty(); if (TwEmails.isEmail(v) && out.none { it.equals(v, true) }) out.add(v) }
        TwPrefs.emails(c).forEach { add(it) }
        runCatching { com.dk.assistant.connect.Catalog.ALL.forEach { add(com.dk.assistant.connect.ConnectorStore.googleAccount(c, it.id)) } }
        runCatching { add(com.dk.assistant.backend.BackendSession.email(c)) }
        runCatching { AccountManager.get(c).accounts.forEach { add(it.name) } }
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) runCatching {
            c.contentResolver.query(ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS), null, null,
                ContactsContract.CommonDataKinds.Email.TIMES_CONTACTED + " DESC")?.use { cur ->
                while (cur.moveToNext() && out.size < MAX_CONTACTS) add(cur.getString(0))
            }
        }
        return out
    }
}
