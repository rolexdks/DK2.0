package com.dk.assistant.typewriter

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.dk.assistant.SettingsActivity

/** 9 दिसंबर 2026: Android Settings -> कीबोर्ड -> DK Typewriter Keyboard का ⚙ = DK AI -> Settings -> DK Typewriter Keyboard */
class TwSettingsLink : Activity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { startActivity(Intent(this, SettingsActivity::class.java).putExtra("section", "keyboard").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        finish()
    }
}
