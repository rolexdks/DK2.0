package com.dk.assistant.keyboard

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.dk.assistant.SettingsActivity

/** Android Settings → कीबोर्ड → DK Voice Keyboard का ⚙ = DK AI → Settings → DK Voice Keyboard */
class KbSettingsLink : Activity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { startActivity(Intent(this, SettingsActivity::class.java).putExtra("section", "keyboard").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        finish()
    }
}
