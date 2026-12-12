package com.dk.assistant

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle

/**
 * 12 दिसंबर 2026 (मालिक: "भरी हुई जानकारी कभी न मिटे"): कस्टम प्रोवाइडर स्क्रीन की हालत.
 * - हर बदलाव = [SavedStateHandle] (सिस्टम ऐप बंद करे तब भी) + तुरंत फ़ोन की स्थायी मेमोरी ([CustomProvider.saveDraft], commit).
 * - key कभी Bundle / SavedStateHandle में नहीं - सिर्फ़ ताले वाली जगह ([CustomProvider.saveDraftKey]).
 * - वापस भरना: SavedStateHandle → स्थायी ड्राफ़्ट → (बदलना हो तो) सेव प्रोवाइडर → खाली.
 * - ड्राफ़्ट सिर्फ़ [saved] (सेव सफल) पर मिटता है.
 */
class CustomProviderVm(app: Application, private val handle: SavedStateHandle) : AndroidViewModel(app) {
    private val c get() = getApplication<Application>()

    /** null = अभी [start] नहीं हुआ */
    var target: String = CustomProvider.NEW
        private set
    var editing: String? = null
        private set
    var draft = CustomProvider.Draft()
        private set
    var key = ""
        private set
    /** true = पिछली बार का अधूरा काम वापस भरा */
    var restored = false
        private set
    private var started = false
    /** सेव सफल = अब कोई ड्राफ़्ट नहीं लिखना (onPause वाला [flush] भी नहीं) */
    private var done = false

    fun start(edit: String?) {
        if (started) return
        started = true
        editing = edit?.takeIf { it.isNotBlank() }
        target = editing ?: CustomProvider.NEW
        val fromHandle = CustomProvider.decode(handle.get<String>(K_DRAFT))
        val fromDisk = CustomProvider.loadDraft(c, target)
        val saved = editing?.let { id -> CustomProvider.load(c).firstOrNull { it.pid == id } }
        draft = fromHandle ?: fromDisk ?: saved ?: CustomProvider.Draft()
        restored = (fromHandle ?: fromDisk)?.isEmpty() == false
        key = CustomProvider.loadDraftKey(c, target) ?: editing?.let { Prefs.raw(c, CustomProvider.keyPref(it)) }.orEmpty()
        handle[K_DRAFT] = CustomProvider.encode(draft)
    }

    fun update(d: CustomProvider.Draft) {
        if (done) return
        draft = d
        handle[K_DRAFT] = CustomProvider.encode(d)
        CustomProvider.saveDraft(c, target, d)
    }

    fun updateKey(k: String) {
        if (done || k == key) return
        key = k
        CustomProvider.saveDraftKey(c, target, k)
        CustomProvider.saveDraft(c, target, draft)   // key अकेली भरी हो तब भी "ड्राफ़्ट है" पता रहे
    }

    /** onPause / बैकग्राउंड: एक बार और पक्का */
    fun flush() {
        if (done) return
        CustomProvider.saveDraft(c, target, draft)
        CustomProvider.saveDraftKey(c, target, key)
    }

    /** "" = सेव सफल (ड्राफ़्ट अब मिटा), नहीं तो कारण (ड्राफ़्ट वैसा ही) */
    fun save(): String {
        val why = CustomProvider.save(c, draft, key, editing)
        if (why.isNotEmpty()) return why
        done = true
        CustomProvider.clearDraft(c, target)
        handle.remove<String>(K_DRAFT)
        return ""
    }

    private companion object { const val K_DRAFT = "cprov_draft" }
}
