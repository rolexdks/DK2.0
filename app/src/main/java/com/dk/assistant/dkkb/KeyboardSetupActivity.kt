package com.dk.assistant.dkkb

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.dk.assistant.R

/**
 * 12 दिसंबर 2026: DK Photo Typewriter Keyboard चालू करने की स्क्रीन.
 * 1) "Enable DK Keyboard" = Android की कीबोर्ड सूची (Settings.ACTION_INPUT_METHOD_SETTINGS) - वहाँ मालिक खुद चालू करे
 * 2) "Set as Default" = showInputMethodPicker()
 * DK खुद कभी कीबोर्ड चालू / default नहीं करता.
 */
class KeyboardSetupActivity : Activity() {
    private lateinit var status: TextView

    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dp = resources.displayMetrics.density
        val pad = (20 * dp).toInt()
        val serif = runCatching { ResourcesCompat.getFont(this, R.font.typewriter_serif) }.getOrNull()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
            setBackgroundColor(DKTypewriterKeyboardView.TOOLBAR_BG)
        }
        box.addView(TextView(this).apply {
            text = getString(R.string.dkkb_name)
            textSize = 24f
            typeface = serif
            setTextColor(TypewriterKeyView.INK)
        })
        status = TextView(this).apply {
            textSize = 15f
            setTextColor(TypewriterKeyView.INK)
            setPadding(0, pad / 2, 0, pad)
        }
        box.addView(status)
        fun button(textId: Int, onClick: () -> Unit) = Button(this).apply {
            text = getString(textId)
            isAllCaps = false
            typeface = serif
            textSize = 17f
            setOnClickListener { onClick() }
            box.addView(this, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (56 * dp).toInt()).apply { bottomMargin = pad / 2 })
        }
        button(R.string.dkkb_enable) { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        button(R.string.dkkb_default) { (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.showInputMethodPicker() }
        box.addView(EditText(this).apply {
            hint = getString(R.string.dkkb_try)
            gravity = Gravity.TOP
            minLines = 2
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = pad })
        setContentView(ScrollView(this).apply { addView(box) })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // कीबोर्ड चुनने वाला पॉपअप बंद होते ही हालत ताज़ा
        if (hasFocus) refresh()
    }

    private fun refresh() {
        val id = ComponentName(this, DKKeyboardService::class.java).flattenToShortString()
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        val enabled = imm?.enabledInputMethodList?.any { it.id == id } == true
        val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        val isDefault = current == id || current == ComponentName(this, DKKeyboardService::class.java).flattenToString()
        status.text = getString(
            when {
                isDefault -> R.string.dkkb_state_default
                enabled -> R.string.dkkb_state_enabled
                else -> R.string.dkkb_state_off
            },
        )
    }
}
