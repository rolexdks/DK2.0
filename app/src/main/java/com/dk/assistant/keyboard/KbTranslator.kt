package com.dk.assistant.keyboard

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.dk.assistant.GeminiClient
import com.dk.assistant.GeminiLive
import com.dk.assistant.GeminiModels
import com.dk.assistant.translate.TrOfflineMt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * कीबोर्ड का अनुवाद - DK ट्रांसलेटर वाली ही key + ऐप का GeminiClient (ऑनलाइन), या DK ट्रांसलेटर का IndicTrans2 (ऑफ़लाइन).
 * टेक्स्ट सिर्फ़ तब बाहर जाता है जब आप अनुवाद दबाएँ (और Settings में "ऑनलाइन अनुवाद" चालू हो). पासवर्ड खाने में बटन ही नहीं.
 */
object KbTranslator {
    sealed class Out {
        data class Ok(val text: String, val offline: Boolean) : Out()
        data class Fail(val msg: String) : Out()
    }

    fun online(c: Context): Boolean {
        val cm = c.getSystemService(ConnectivityManager::class.java) ?: return false
        val n = cm.activeNetwork ?: return false
        return cm.getNetworkCapabilities(n)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    suspend fun translate(c: Context, text: String, from: String, to: String, allowNet: Boolean): Out = withContext(Dispatchers.IO) {
        val src = text.trim().take(KbTranslate.MAX_CHARS)
        if (src.isEmpty()) return@withContext Out.Fail("अनुवाद के लिए पहले कुछ लिखें या चुनें")
        val f = if (from == "auto") KbTranslate.detect(src) else from
        if (f == to) return@withContext Out.Fail("दोनों भाषाएँ एक ही हैं")
        val key = GeminiLive.key(c)
        val hasKey = allowNet && key.isNotBlank()
        val net = online(c)
        val offReady = TrOfflineMt.downloaded(c)
        when (KbTranslate.route(hasKey, net, offReady, f, to)) {
            KbTranslate.Route.ONLINE -> runCatching {
                val cl = GeminiClient(key, GeminiModels.LIGHT).apply { fast = true; backups = GeminiModels.LIGHT_CHAIN.drop(1) }
                val out = withTimeout(TIMEOUT_MS) { runInterruptible { cl.complete(KbTranslate.system(f, to), emptyList(), src, null) } }
                KbTranslate.clean(out)
            }.fold(
                { if (it.isBlank()) Out.Fail("अनुवाद खाली आया - फिर कोशिश करें") else Out.Ok(it, false) },
                { e -> offline(c, src, f, to, offReady) ?: Out.Fail("ऑनलाइन अनुवाद नहीं हुआ: " + (e.message ?: "नेटवर्क").take(80)) },
            )
            KbTranslate.Route.OFFLINE -> offline(c, src, f, to, true) ?: Out.Fail("ऑफ़लाइन अनुवाद नहीं हो सका")
            KbTranslate.Route.NONE -> Out.Fail(KbTranslate.whyNot(hasKey, net, offReady, f, to))
        }
    }

    private fun offline(c: Context, src: String, f: String, to: String, ready: Boolean): Out? {
        if (!ready || !KbTranslate.offlinePair(f, to)) return null
        if (!TrOfflineMt.loaded() && !TrOfflineMt.load(c)) return null
        return TrOfflineMt.translate(src, f, to)?.let { Out.Ok(it, true) }
    }

    private const val TIMEOUT_MS = 20_000L
}
