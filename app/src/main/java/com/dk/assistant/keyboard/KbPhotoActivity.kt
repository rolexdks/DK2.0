package com.dk.assistant.keyboard

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * कीबोर्ड के पीछे अपनी फ़ोटो: Android Photo Picker (कोई गैलरी-इजाज़त नहीं) -> छोटी कॉपी (1440px तक) DK के अंदर.
 * उँगली से खिसकाओ / दो उँगली से zoom = कौन-सा हिस्सा दिखे; धुंधलापन + अँधेरा (बटन पढ़ने लायक); लगाने से पहले प्रीव्यू.
 */
class KbPhotoActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }
    private var theme = KbTheme()
    private var picked: File? = null
    private lateinit var preview: KbRootLayout
    private lateinit var keysPv: KbView

    private val pick = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) load(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        theme = KbStore.theme(this)
        val dp = resources.displayMetrics.density
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF05070D.toInt())
            setPadding((14 * dp).toInt(), (24 * dp).toInt(), (14 * dp).toInt(), (14 * dp).toInt())
        }
        col.addView(TextView(this).apply {
            text = "कीबोर्ड की फ़ोटो"
            textSize = 20f
            setTextColor(0xFFE8ECF8.toInt())
        })
        col.addView(TextView(this).apply {
            text = "फ़ोटो पर उँगली खिसकाएँ = हिस्सा चुनें • दो उँगली = zoom • नीचे धुंधलापन और अँधेरा"
            textSize = 13f
            setTextColor(0xFF8A93B0.toInt())
            setPadding(0, (4 * dp).toInt(), 0, (10 * dp).toInt())
        })
        preview = KbRootLayout(this)
        keysPv = KbView(this).apply {
            rows = KbLayouts.rows(KbLang.EN, Page.LETTERS, false)
            isEnabled = false
        }
        preview.addView(keysPv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val touch = TouchPad()
        val pad = object : FrameLayout(this) {
            @SuppressLint("ClickableViewAccessibility")
            override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = true
            @SuppressLint("ClickableViewAccessibility")
            override fun onTouchEvent(event: MotionEvent): Boolean = touch.on(event, width, height)
        }
        pad.addView(preview, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(pad, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        fun slider(title: String, max: Int, v: Int, on: (Int) -> Unit) {
            col.addView(TextView(this).apply { text = title; textSize = 14f; setTextColor(0xFFE8ECF8.toInt()); setPadding(0, (12 * dp).toInt(), 0, 0) })
            col.addView(SeekBar(this).apply {
                this.max = max
                progress = v
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) { if (fromUser) on(progress) }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                })
            })
        }
        slider("धुंधलापन", 25, theme.blur) { theme = theme.copy(blur = it); refresh() }
        slider("अँधेरा (बटन साफ़ पढ़ने के लिए)", 85, (theme.dim * 100).toInt()) { theme = theme.copy(dim = it / 100f); refresh() }
        slider("बटनों का पारदर्शीपन", 70, ((1f - theme.keyAlpha) * 100).toInt()) { theme = theme.copy(keyAlpha = 1f - it / 100f); refresh() }
        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, (14 * dp).toInt(), 0, 0) }
        fun b(t: String, on: () -> Unit) = btns.addView(Button(this).apply { text = t; isAllCaps = false; setOnClickListener { on() } },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        b("फ़ोटो चुनें") { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        b("रीसेट") { reset() }
        b("लगाएँ") { save() }
        col.addView(btns)
        setContentView(android.widget.ScrollView(this).apply { addView(col); setBackgroundColor(0xFF05070D.toInt()) })
        val cur = KbStore.bgFile(this)
        if (theme.photo && cur.exists()) {
            picked = cur
        } else {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        refresh()
    }

    private fun refresh() {
        val t = theme.copy(photo = picked != null).clamp()
        preview.setTheme(t, picked)
        keysPv.theme = t
        keysPv.overPhoto = picked != null
    }

    private fun load(uri: Uri) {
        lifecycleScope.launch {
            val f = withContext(Dispatchers.IO) { copyScaled(uri) }
            if (f == null) {
                Toast.makeText(this@KbPhotoActivity, "यह फ़ोटो खुल नहीं सकी", Toast.LENGTH_SHORT).show()
            } else {
                picked = f
                theme = theme.copy(focusX = 0.5f, focusY = 0.5f, zoom = 1f)
                refresh()
            }
        }
    }

    /** 1440px तक छोटी JPEG (कच्ची फ़ाइल) - असली फ़ाइल तब तक नहीं बदलती जब तक "लगाएँ" न दबाएँ */
    private fun copyScaled(uri: Uri): File? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > MAX_PX * 2 || bounds.outHeight / sample > MAX_PX * 2) sample *= 2
        val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: return@runCatching null
        val scale = minOf(1f, MAX_PX.toFloat() / maxOf(bmp.width, bmp.height))
        val out = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        val f = File(cacheDir, "kb_pick.jpg")
        f.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        f
    }.getOrNull()

    private fun save() {
        val p = picked
        if (p == null) {
            Toast.makeText(this, "पहले फ़ोटो चुनें", Toast.LENGTH_SHORT).show()
            return
        }
        val dst = KbStore.bgFile(this)
        if (p.absolutePath != dst.absolutePath) p.copyTo(dst, overwrite = true)
        KbStore.setTheme(this, theme.copy(photo = true))
        Toast.makeText(this, "कीबोर्ड पर फ़ोटो लग गई", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun reset() {
        KbStore.bgFile(this).delete()
        picked = null
        theme = theme.copy(photo = false, blur = 8, dim = 0.45f, focusX = 0.5f, focusY = 0.5f, zoom = 1f, keyAlpha = 1f)
        KbStore.setTheme(this, theme)
        refresh()
        Toast.makeText(this, "फ़ोटो हटाई - DK थीम वापस", Toast.LENGTH_SHORT).show()
    }

    /** खिसकाना = focus, दो उँगली = zoom */
    private inner class TouchPad {
        private var lx = 0f
        private var ly = 0f
        private val scale = ScaleGestureDetector(this@KbPhotoActivity, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                theme = theme.copy(zoom = (theme.zoom * detector.scaleFactor).coerceIn(1f, 3f))
                refresh()
                return true
            }
        })

        fun on(e: MotionEvent, w: Int, h: Int): Boolean {
            scale.onTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { lx = e.x; ly = e.y }
                MotionEvent.ACTION_MOVE -> if (!scale.isInProgress && e.pointerCount == 1) {
                    val dx = (e.x - lx) / w.coerceAtLeast(1)
                    val dy = (e.y - ly) / h.coerceAtLeast(1)
                    theme = theme.copy(focusX = (theme.focusX - dx).coerceIn(0f, 1f), focusY = (theme.focusY - dy).coerceIn(0f, 1f))
                    lx = e.x
                    ly = e.y
                    refresh()
                }
            }
            return true
        }
    }

    companion object {
        const val MAX_PX = 1440
    }
}
