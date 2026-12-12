package com.dk.assistant.dkkb

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import com.dk.assistant.R

/**
 * 12 दिसंबर 2026 (मालिक: "system-wide Vintage Mechanical Typewriter Keyboard"): DK Photo Keyboard - असली Android कीबोर्ड.
 * Settings → भाषा और इनपुट में "DK Photo Typewriter" नाम से (खुद चालू नहीं होता). पुराना DK Typewriter Keyboard (KB1/KB2) वैसा ही है.
 * Shift (एक बार) / दो बार जल्दी = Caps Lock, 123 + #+= चिह्न, इमोजी, ⌫ लंबा दबाना = लगातार मिटाना,
 * Enter = खाने का काम (Search / Send / Done / Go / Next) या नई पंक्ति.
 */
class DKKeyboardService : InputMethodService(), DKTypewriterKeyboardView.Listener {
    private var kb: DKTypewriterKeyboardView? = null
    private var sound: DkKbSound? = null
    private var lastShiftTap = 0L

    override fun onCreate() {
        super.onCreate()
        sound = DkKbSound(this)
    }

    override fun onDestroy() {
        sound?.release(); sound = null
        super.onDestroy()
    }

    override fun onCreateInputView(): View = DKTypewriterKeyboardView(this, this).also { kb = it }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val v = kb ?: return
        v.page = DkPage.LETTERS
        v.enterText = DkEnter.label(this, info)
        autoShift()
    }

    /** वाक्य की शुरुआत पर अपने-आप बड़ा अक्षर (Caps Lock हो तो वैसा ही रहे) */
    private fun autoShift() {
        val v = kb ?: return
        if (v.shift == DKTypewriterKeyboardView.Shift.LOCK) return
        val info = currentInputEditorInfo ?: return
        val caps = info.inputType != 0 && (currentInputConnection?.getCursorCapsMode(info.inputType) ?: 0) != 0
        v.shift = if (caps) DKTypewriterKeyboardView.Shift.ONCE else DKTypewriterKeyboardView.Shift.OFF
    }

    override fun onKeyDown(key: DkKey) {
        sound?.play(
            when (key.action) {
                DkAction.SPACE -> DkKbSound.Kind.SPACE
                DkAction.DELETE -> DkKbSound.Kind.BACKSPACE
                DkAction.ENTER -> DkKbSound.Kind.RETURN
                else -> DkKbSound.Kind.KEY
            },
        )
    }

    override fun onKey(key: DkKey, shown: String) {
        val v = kb ?: return
        val ic = currentInputConnection ?: return
        when (key.action) {
            DkAction.CHAR -> {
                ic.commitText(shown, 1)
                if (v.shift == DKTypewriterKeyboardView.Shift.ONCE) v.shift = DKTypewriterKeyboardView.Shift.OFF
            }
            DkAction.SPACE -> { ic.commitText(" ", 1); if (v.page == DkPage.LETTERS) autoShift() }
            DkAction.DELETE -> {
                val sel = ic.getSelectedText(0)
                if (!sel.isNullOrEmpty()) ic.commitText("", 1) else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                if (v.page == DkPage.LETTERS) autoShift()
            }
            DkAction.ENTER -> {
                val info = currentInputEditorInfo
                val act = DkEnter.action(info)
                if (act != null) ic.performEditorAction(act) else ic.commitText("\n", 1)
                if (v.page == DkPage.LETTERS) autoShift()
            }
            DkAction.SHIFT -> {
                val now = SystemClock.uptimeMillis()
                v.shift = DkShift.next(v.shift, now - lastShiftTap)
                lastShiftTap = now
            }
            DkAction.PAGE_NUM -> v.page = DkPage.NUM
            DkAction.PAGE_SYM2 -> v.page = DkPage.SYM2
            DkAction.PAGE_EMOJI -> v.page = DkPage.EMOJI
            DkAction.PAGE_ABC -> { v.page = DkPage.LETTERS; autoShift() }
        }
    }

    override fun onGlobe() {
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.showInputMethodPicker()
    }

    /** 🎤 = फ़ोन का आवाज़ वाला कीबोर्ड (Google Voice Typing आदि) - न हो तो बताना */
    override fun onMic() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        for (im in imm.enabledInputMethodList) {
            val sub = imm.getEnabledInputMethodSubtypeList(im, true).firstOrNull { it.mode == "voice" } ?: continue
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                switchInputMethod(im.id, sub)
            } else {
                val token = window?.window?.attributes?.token ?: return
                @Suppress("DEPRECATION")
                imm.setInputMethodAndSubtype(token, im.id, sub)
            }
            return
        }
        Toast.makeText(this, R.string.dkkb_no_voice, Toast.LENGTH_SHORT).show()
    }

    override fun onAi() {
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(it)
        }
    }

    override fun onTheme() {
        startActivity(Intent(this, KeyboardSetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Shift: एक बार = अगला अक्षर बड़ा, 350ms में दो बार = Caps Lock, Caps Lock पर दबाना = बंद */
object DkShift {
    const val DOUBLE_TAP_MS = 350L
    fun next(cur: DKTypewriterKeyboardView.Shift, sinceLastTap: Long): DKTypewriterKeyboardView.Shift = when (cur) {
        DKTypewriterKeyboardView.Shift.LOCK -> DKTypewriterKeyboardView.Shift.OFF
        DKTypewriterKeyboardView.Shift.ONCE ->
            if (sinceLastTap <= DOUBLE_TAP_MS) DKTypewriterKeyboardView.Shift.LOCK else DKTypewriterKeyboardView.Shift.OFF
        DKTypewriterKeyboardView.Shift.OFF -> DKTypewriterKeyboardView.Shift.ONCE
    }
}

/** खाने के imeOptions से Enter का काम */
object DkEnter {
    /** null = नई पंक्ति (बहु-पंक्ति खाना / IME_FLAG_NO_ENTER_ACTION / कोई काम नहीं) */
    fun action(info: EditorInfo?): Int? {
        info ?: return null
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return null
        val act = info.imeOptions and EditorInfo.IME_MASK_ACTION
        return when (act) {
            EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_SEND, EditorInfo.IME_ACTION_DONE,
            EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_PREVIOUS -> act
            else -> null
        }
    }

    fun label(ctx: android.content.Context, info: EditorInfo?): String? = when (action(info)) {
        EditorInfo.IME_ACTION_SEARCH -> ctx.getString(R.string.dkkb_act_search)
        EditorInfo.IME_ACTION_SEND -> ctx.getString(R.string.dkkb_act_send)
        EditorInfo.IME_ACTION_DONE -> ctx.getString(R.string.dkkb_act_done)
        EditorInfo.IME_ACTION_GO -> ctx.getString(R.string.dkkb_act_go)
        EditorInfo.IME_ACTION_NEXT -> ctx.getString(R.string.dkkb_act_next)
        EditorInfo.IME_ACTION_PREVIOUS -> ctx.getString(R.string.dkkb_act_prev)
        else -> null
    }
}
