package com.dk.assistant.agent.hybrid

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.util.Base64
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.RequiresApi
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume

/**
 * 19 दिसंबर 2026 (मालिक: MASTER PROMPT, मॉड्यूल 3): हाइब्रिड एजेंट की आँखें -
 *  (1) UI tree: सबसे ऊपर वाले ऐप की खिड़की (DK का अपना बुलबुला नहीं) की काम की चीज़ें + बीच का (x, y)
 *  (2) screenshot (Android 11+): HardwareBuffer -> छोटा JPEG; 1.2 सेकंड का अंतर; काला = FLAG_SECURE
 */
class HybridScreen(private val svc: DKAccessibilityService) {
    data class Tree(val pkg: String, val nodes: List<HybridCore.Node>, val raw: List<AccessibilityNodeInfo>)

    sealed class Shot {
        data class Ok(val jpegB64: String) : Shot()
        object Secure : Shot()
        object Unsupported : Shot()
        object Failed : Shot()
        /** Android: बहुत जल्दी दूसरा screenshot - थोड़ा रुककर एक बार और */
        object Busy : Shot()
    }

    private val gate = HybridCore.ShotGate()

    /** असली स्क्रीन का पूरा आकार (status / nav bar समेत) - screenshot भी इसी का होता है */
    fun screenSize(): Pair<Int, Int> {
        val dm = svc.resources.displayMetrics
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val b = svc.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
                b.width() to b.height()
            } else dm.widthPixels to dm.heightPixels
        } catch (e: Exception) { dm.widthPixels to dm.heightPixels }
    }

    private fun appRoot(): AccessibilityNodeInfo? {
        val own = svc.packageName
        val active = try { svc.rootInActiveWindow } catch (e: Exception) { null }
        if (active != null && active.packageName?.toString() != own) return active
        val apps = try {
            svc.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .mapNotNull { w -> w.root?.takeIf { r -> r.packageName?.toString() != own }?.let { w to it } }
        } catch (e: Exception) { emptyList() }
        return (apps.firstOrNull { it.first.isFocused } ?: apps.maxByOrNull { it.first.layer })?.second ?: active
    }

    /** UI tree पढ़ो (null root = खाली tree -> screenshot वाला रास्ता) */
    fun readTree(): Tree {
        val root = appRoot() ?: return Tree("", emptyList(), emptyList())
        val out = ArrayList<HybridCore.Node>(); val raw = ArrayList<AccessibilityNodeInfo>()
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || out.size >= 400 || depth > 60) return
            if (n.isVisibleToUser) {
                val r = Rect().also { n.getBoundsInScreen(it) }
                val text = n.text?.toString()?.trim().orEmpty()
                val desc = n.contentDescription?.toString()?.trim().orEmpty()
                if (r.width() > 0 && r.height() > 0 && (n.isClickable || n.isEditable || n.isScrollable || text.isNotEmpty() || desc.isNotEmpty())) {
                    out += HybridCore.Node(text, desc, n.viewIdResourceName.orEmpty(), n.className?.toString()?.substringAfterLast('.').orEmpty(),
                        n.isClickable || n.isLongClickable, n.isEditable, n.isScrollable, r.centerX(), r.centerY(), n.isPassword)
                    raw += n
                }
            }
            for (i in 0 until n.childCount) walk(try { n.getChild(i) } catch (e: Exception) { null }, depth + 1)
        }
        walk(root, 0)
        return Tree(root.packageName?.toString().orEmpty(), out, raw)
    }

    /** screenshot: 1.2s अंतर, छोटा (720px चौड़ा) JPEG; FLAG_SECURE / काला = [Shot.Secure] */
    suspend fun screenshot(): Shot {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return Shot.Unsupported
        val wait = gate.waitMs(System.currentTimeMillis())
        if (wait > 0) delay(wait)
        var r = take()
        gate.taken(System.currentTimeMillis())
        if (r == Shot.Busy) { delay(HybridCore.SHOT_COOLDOWN_MS); r = take(); gate.taken(System.currentTimeMillis()) }
        return if (r == null || r == Shot.Busy) Shot.Failed else r
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun take(): Shot? = suspendCancellableCoroutine { cont ->
        try {
            svc.takeScreenshot(Display.DEFAULT_DISPLAY, svc.mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    val out: Shot = try {
                        val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                        val bmp = hw?.copy(Bitmap.Config.ARGB_8888, false)
                        result.hardwareBuffer.close()
                        if (bmp == null) Shot.Failed else encode(bmp)
                    } catch (e: Exception) { Shot.Failed }
                    if (cont.isActive) cont.resume(out)
                }
                override fun onFailure(errorCode: Int) {
                    DKLog.d("हाइब्रिड screenshot नहीं बना: $errorCode")
                    val s = when (errorCode) {
                        AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW -> Shot.Secure
                        AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> Shot.Busy
                        else -> Shot.Failed
                    }
                    if (cont.isActive) cont.resume(s)
                }
            })
        } catch (e: Exception) { if (cont.isActive) cont.resume(Shot.Failed) }
    }

    private fun encode(bmp: Bitmap): Shot {
        // काला? (FLAG_SECURE वाली स्क्रीन कई फ़ोन पर काली आती है) - 20x40 नमूने
        val px = IntArray(800)
        var k = 0
        for (yi in 0 until 40) for (xi in 0 until 20) {
            px[k++] = bmp.getPixel((bmp.width - 1) * xi / 19, (bmp.height - 1) * yi / 39)
        }
        if (HybridCore.looksBlack(px)) return Shot.Secure
        val w = 720.coerceAtMost(bmp.width)
        val h = (bmp.height * (w.toFloat() / bmp.width)).toInt().coerceAtLeast(1)
        val small = if (w == bmp.width) bmp else Bitmap.createScaledBitmap(bmp, w, h, true)
        val bos = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, 70, bos)
        return Shot.Ok(Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP))
    }
}
