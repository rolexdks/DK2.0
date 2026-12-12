package com.dk.assistant.typewriter

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast

/**
 * 9 दिसंबर 2026: कीबोर्ड खुद इजाज़त नहीं माँग सकता - यह छोटा पन्ना 👻 के लिए माइक की इजाज़त माँगकर बंद हो जाता है.
 * 12 दिसंबर 2026: [EXTRA_PERM] = कोई और इजाज़त (KB2 की स्क्रीनशॉट चिप के लिए गैलरी). न दिया = माइक (पहले जैसा).
 */
class TwPermActivity : Activity() {
    companion object { const val EXTRA_PERM = "perm" }
    private val perm: String get() = intent?.getStringExtra(EXTRA_PERM) ?: Manifest.permission.RECORD_AUDIO

    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) { finish(); return }
        requestPermissions(arrayOf(perm), 7)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val ok = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        val msg = if (perm == Manifest.permission.RECORD_AUDIO) {
            if (ok) "माइक की इजाज़त मिल गई - अब कीबोर्ड पर 👻 दबाएँ" else "माइक की इजाज़त नहीं मिली - भूत-टाइपिंग नहीं चलेगी"
        } else if (ok) "इजाज़त मिल गई - नया स्क्रीनशॉट अब कीबोर्ड पर दिखेगा" else "इजाज़त नहीं मिली - स्क्रीनशॉट कीबोर्ड पर नहीं दिखेगा"
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        finish()
    }
}
