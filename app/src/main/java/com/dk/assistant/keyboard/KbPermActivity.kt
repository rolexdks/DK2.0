package com.dk.assistant.keyboard

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast

/** कीबोर्ड खुद इजाज़त नहीं माँग सकता - यह छोटा पन्ना माइक की इजाज़त माँगकर बंद हो जाता है */
class KbPermActivity : Activity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            finish()
            return
        }
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val ok = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        Toast.makeText(this, if (ok) "माइक की इजाज़त मिल गई - अब कीबोर्ड पर माइक दबाएँ" else "माइक की इजाज़त नहीं मिली - बोलकर लिखना नहीं चलेगा", Toast.LENGTH_LONG).show()
        finish()
    }
}
