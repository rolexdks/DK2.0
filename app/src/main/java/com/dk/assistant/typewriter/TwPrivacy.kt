package com.dk.assistant.typewriter

/**
 * किस खाने में क्या चले - Android के EditorInfo (inputType / imeOptions) से. Android import नहीं -> JVM test
 * (अंक वही जो android.text.InputType / EditorInfo में हैं).
 *
 * - पासवर्ड (टेक्स्ट / वेब / नंबर): कोई सुझाव नहीं, कुछ नहीं सीखना, माइक / अनुवाद बंद, क्लिपबोर्ड में नहीं जाता.
 * - ऐप ने "मत सीखो" (incognito) माँगा: सीखना बंद.
 * - ईमेल / लिंक: ऑटो-करेक्ट बंद (गलत सुधार न हो).
 * - अंक / फ़ोन / तारीख: नंबर-पैड.
 */
data class TwField(
    val password: Boolean,
    val learn: Boolean,
    val suggest: Boolean,
    val autocorrect: Boolean,
    val autoCap: Boolean,
    val numeric: Boolean,
    val network: Boolean,
    /** Enter = भेजें / खोजें / आगे ... (EditorInfo.IME_ACTION_*), 0 = नई पंक्ति */
    val action: Int,
    val multiLine: Boolean,
)

object TwPrivacy {
    const val CLASS_MASK = 0x0000000f
    const val VAR_MASK = 0x00000ff0
    const val CLASS_TEXT = 1
    const val CLASS_NUMBER = 2
    const val CLASS_PHONE = 3
    const val CLASS_DATETIME = 4
    const val VAR_EMAIL = 0x20
    const val VAR_URI = 0x10
    const val VAR_PASSWORD = 0x80
    const val VAR_VISIBLE_PASSWORD = 0x90
    const val VAR_WEB_EMAIL = 0xd0
    const val VAR_WEB_PASSWORD = 0xe0
    const val VAR_FILTER = 0xb0
    const val NUM_VAR_PASSWORD = 0x10
    const val FLAG_CAP_CHARACTERS = 0x1000
    const val FLAG_CAP_WORDS = 0x2000
    const val FLAG_CAP_SENTENCES = 0x4000
    const val FLAG_NO_SUGGESTIONS = 0x80000
    const val FLAG_MULTI_LINE = 0x20000
    const val IME_FLAG_NO_PERSONALIZED_LEARNING = 0x1000000
    const val IME_FLAG_NO_ENTER_ACTION = 0x40000000
    const val IME_MASK_ACTION = 0xff
    const val ACTION_NONE = 1
    const val ACTION_UNSPECIFIED = 0

    fun isPassword(inputType: Int): Boolean {
        val cls = inputType and CLASS_MASK
        val v = inputType and VAR_MASK
        return when (cls) {
            CLASS_TEXT -> v == VAR_PASSWORD || v == VAR_VISIBLE_PASSWORD || v == VAR_WEB_PASSWORD
            CLASS_NUMBER -> v == NUM_VAR_PASSWORD
            else -> false
        }
    }

    /** prefSuggest / prefAutocorrect = Settings वाले स्विच */
    fun field(inputType: Int, imeOptions: Int, prefSuggest: Boolean = true, prefAutocorrect: Boolean = true): TwField {
        val cls = inputType and CLASS_MASK
        val v = inputType and VAR_MASK
        val pw = isPassword(inputType)
        val numeric = cls == CLASS_NUMBER || cls == CLASS_PHONE || cls == CLASS_DATETIME
        val noSug = inputType and FLAG_NO_SUGGESTIONS != 0
        val incognito = imeOptions and IME_FLAG_NO_PERSONALIZED_LEARNING != 0
        val addr = cls == CLASS_TEXT && (v == VAR_EMAIL || v == VAR_URI || v == VAR_WEB_EMAIL)
        val suggest = prefSuggest && !pw && !numeric && cls != 0
        val actionRaw = imeOptions and IME_MASK_ACTION
        val noEnter = imeOptions and IME_FLAG_NO_ENTER_ACTION != 0
        val multi = inputType and FLAG_MULTI_LINE != 0
        val action = if (noEnter || actionRaw == ACTION_NONE || actionRaw == ACTION_UNSPECIFIED) 0 else actionRaw
        return TwField(
            password = pw,
            learn = !pw && !incognito && !numeric && cls != 0,
            suggest = suggest,
            autocorrect = suggest && prefAutocorrect && !noSug && !addr && v != VAR_FILTER,
            autoCap = cls == CLASS_TEXT && !pw && !addr && (inputType and (FLAG_CAP_SENTENCES or FLAG_CAP_WORDS or FLAG_CAP_CHARACTERS) != 0),
            numeric = numeric,
            network = !pw,
            action = if (multi && action == 0) 0 else action,
            multiLine = multi,
        )
    }
}
