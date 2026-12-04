package com.dk.assistant.agent.android

import android.content.Context
import com.dk.assistant.agent.core.AppAgent
import org.json.JSONObject

/**
 * 4 दिसंबर 2026 (मालिक: सार्वभौमिक ऐप-नियंत्रण एजेंट): फ़ोन वाला छोटा हिस्सा -
 * काम की हालत सहेजना ("COD कर दो" = वहीं से आगे) और ऐप-संकेत सूची (assets/app_hints.json) पढ़ना. नियम [AppAgent] में.
 */
object AppAgentStore {
    private const val PREFS = "dk_app_agent"
    private const val KEY = "task_memo_v1"

    fun load(ctx: Context): AppAgent.Memo? = try {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)?.let {
            val j = JSONObject(it)
            AppAgent.Memo(j.optString("goal"), j.optString("pkg"), j.optString("steps"), j.optLong("at"))
        }
    } catch (_: Exception) { null }

    fun save(ctx: Context, m: AppAgent.Memo) {
        try {
            val j = JSONObject().put("goal", m.goal).put("pkg", m.pkg).put("steps", m.steps.takeLast(600)).put("at", m.at)
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, j.toString()).apply()
        } catch (e: Exception) { com.dk.assistant.DKLog.d("काम की हालत सेव नहीं: ${e.message?.take(60)}") }
    }

    @Volatile private var hints: String? = null

    /** उस ऐप के संकेत (सूची में न हो = null) */
    fun hint(ctx: Context, pkg: String): String? {
        val json = hints ?: try {
            ctx.assets.open("app_hints.json").bufferedReader().use { it.readText() }
        } catch (_: Exception) { "{}" }.also { hints = it }
        return AppAgent.hintFor(json, pkg)
    }
}
