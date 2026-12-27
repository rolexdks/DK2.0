package com.dk.assistant.games

import android.app.Activity
import com.dk.assistant.Quiet
import com.dk.assistant.UiLang
import com.dk.assistant.apk.AppApk
import com.dk.assistant.apk.AppApkKit

/**
 * दिसंबर 2026: बनाया हुआ HTML5 खेल -> अपना अलग Android ऐप (APK) -> GitHub Actions -> install (user की हाँ से).
 * APK में खेल बिना इंटरनेट (INTERNET की इजाज़त ही नहीं) चलता है; सब खिलाड़ी इसी फ़ोन पर (DK वाला दिमाग सिर्फ़ DK ऐप के Hub में).
 */
object GameApk {
    /** APK में जाने वाला खेल: CSP + सब सीटें इंसान */
    fun assets(html: String, maxPlayers: Int): Map<String, String> =
        mapOf("index.html" to MadeGames.wrap(html, List(maxPlayers.coerceIn(1, 8)) { true }, Level.MEDIUM))

    fun start(a: Activity, g: MadeGames.Game) {
        val html = try { MadeGames.html(a, g.id) } catch (e: Exception) { Quiet.note(e); null }
        if (html == null) { UiLang.toast(a, "खेल की फ़ाइल नहीं मिली", android.widget.Toast.LENGTH_SHORT).show(); return }
        val files = AppApkKit.webProject(g.plan.name, "game-" + g.id, assets(html, g.plan.maxPlayers), internet = false, now = System.currentTimeMillis())
        AppApk.start(a, AppApk.Work(g.plan.name, "game-" + g.id, files))
    }
}
