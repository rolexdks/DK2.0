package com.dk.assistant.remote

import android.content.Context
import com.dk.assistant.ComputerTools
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.DKState
import com.dk.assistant.NetFix
import com.dk.assistant.PersonaCore
import com.dk.assistant.Prefs
import com.dk.assistant.Quiet
import com.dk.assistant.TaskStatus
import com.dk.assistant.plus.FeatureFlags
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 17 दिसंबर 2026 (मालिक का MASTER PROMPT, Module 5): Telegram bot से DK का रिमोट कंट्रोल - मुफ़्त Telegram Bot API (BotFather का token).
 *  - token सिर्फ़ फ़ोन में, ताले में ("key_" वाला नाम = [com.dk.assistant.SecretNames] अपने-आप AES-GCM).
 *  - जोड़ी (pairing): Setting में दिखा 6 अंक का कोड bot को "/start 123456" भेजो = सिर्फ़ वही chat मालिक. बाकी सबको जवाब नहीं.
 *  - long-poll (getUpdates, 50 s) - कोई सर्वर नहीं, बैटरी कम. बंद (डिफ़ॉल्ट) = कुछ नहीं चलता.
 */
object TelegramBot {
    const val P_TOKEN = "key_telegram_bot"
    const val P_OWNER = "tg_owner_chat"
    const val P_CODE = "tg_pair_code"
    private const val P_OFFSET = "tg_offset"
    const val KEY = "telegram"

    @Volatile private var loop: Job? = null
    @Volatile var lastError: String = ""; private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http by lazy { NetFix.builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(70, TimeUnit.SECONDS).callTimeout(90, TimeUnit.SECONDS).build() }

    fun token(c: Context) = Prefs.str(c, P_TOKEN, "").trim()
    fun owner(c: Context) = Prefs.str(c, P_OWNER, "")
    fun running() = loop?.isActive == true

    fun pairCode(c: Context): String = Prefs.str(c, P_CODE, "").ifBlank {
        (100000 + java.security.SecureRandom().nextInt(900000)).toString().also { v -> Prefs.edit(c) { putString(P_CODE, v) } }
    }

    fun setToken(c: Context, t: String) { Prefs.edit(c) { putString(P_TOKEN, t.trim()); remove(P_OWNER); remove(P_OFFSET) }; restart(c) }
    fun unpair(c: Context) { Prefs.edit(c) { remove(P_OWNER); remove(P_CODE) } }

    /** चालू + token हो तो चलाओ (ऐप शुरू / Setting बदलने पर) */
    fun ensure(c: Context) {
        val app = c.applicationContext
        if (!FeatureFlags.on(app, FeatureFlags.TELEGRAM) || !TgRules.validToken(token(app))) { stop(); return }
        if (running()) return
        loop = scope.launch { poll(app) }
    }

    fun restart(c: Context) { stop(); ensure(c) }
    fun stop() { loop?.cancel(); loop = null }

    private fun api(c: Context, method: String) = "https://api.telegram.org/bot${token(c)}/$method"

    private suspend fun poll(c: Context) {
        var backoff = 2_000L
        while (scope.isActive && loop?.isActive != false) {
            try {
                val off = Prefs.str(c, P_OFFSET, "0").toLongOrNull() ?: 0L
                val body = http.newCall(Request.Builder().url(api(c, "getUpdates") + "?timeout=50&offset=$off").build()).execute().use { r ->
                    if (r.code == 401 || r.code == 404) { lastError = "token गलत (Telegram ने मना किया)"; stop(); return }
                    r.body?.string().orEmpty()
                }
                val arr = JSONObject(body).optJSONArray("result")
                if (arr != null) for (i in 0 until arr.length()) {
                    val u = arr.getJSONObject(i)
                    Prefs.edit(c) { putString(P_OFFSET, (u.optLong("update_id") + 1).toString()) }
                    u.optJSONObject("message")?.let { handle(c, it) }
                }
                lastError = ""; backoff = 2_000L
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { lastError = e.message ?: e.javaClass.simpleName; delay(backoff); backoff = (backoff * 2).coerceAtMost(60_000L) }
        }
    }

    private suspend fun handle(c: Context, m: JSONObject) {
        val chat = m.optJSONObject("chat")?.optLong("id")?.toString() ?: return
        val text = m.optString("text").trim()
        val owner = owner(c)
        when (val a = TgRules.authorize(owner, chat, text, pairCode(c))) {
            TgRules.Auth.PAIR -> { Prefs.edit(c) { putString(P_OWNER, chat); remove(P_CODE) }; send(c, chat, "✅ जुड़ गया. मैं DK हूँ (${PersonaCore.OWNER} का असिस्टेंट).\n" + TgRules.HELP); return }
            TgRules.Auth.IGNORE -> return
            TgRules.Auth.OWNER -> Unit
            else -> {
                if (a == TgRules.Auth.ASK_PAIR) send(c, chat, "पहले DK ऐप → Setting में दिखा कोड भेजें: /start 123456")
                return
            }
        }
        // फ़ाइल आई = DK फ़ाइलों में रखो
        m.optJSONObject("document")?.let { d -> send(c, chat, receive(c, d.optString("file_id"), d.optString("file_name").ifBlank { "telegram_file" })); return }
        m.optJSONArray("photo")?.let { p -> if (p.length() > 0) { send(c, chat, receive(c, p.getJSONObject(p.length() - 1).optString("file_id"), "photo_${System.currentTimeMillis()}.jpg")); return } }
        val cmd = TgRules.parse(text)
        TaskStatus.start(KEY, "Telegram", "Telegram", text.take(80))
        val out = try { run(c, cmd) } catch (e: Exception) { DKLog.caught("Telegram.run", e); "गलती: ${e.message}" }
        TaskStatus.end(KEY, TaskStatus.State.DONE, out.take(120))
        if (out.isNotBlank()) send(c, chat, out)
    }

    private suspend fun run(c: Context, cmd: TgRules.Cmd): String = when (cmd.name) {
        "help", "start" -> TgRules.HELP
        "status" -> status(c)
        "files" -> ComputerTools.list(c).take(30).mapIndexed { i, f -> "${i + 1}. ${f.name} (${f.length() / 1024} KB)" }.joinToString("\n").ifBlank { "कोई फ़ाइल नहीं" } + "\n\nमँगाने के लिए: /get 1"
        "get" -> {
            val l = ComputerTools.list(c)
            val f = cmd.arg.toIntOrNull()?.let { l.getOrNull(it - 1) } ?: l.firstOrNull { it.name.contains(cmd.arg, true) }
            if (f == null) "फ़ाइल नहीं मिली - /files देखें" else { sendFile(c, owner(c), f); "" }
        }
        "tasks" -> TaskStatus.summary().ifBlank { "अभी कोई काम नहीं" }
        "say" -> DKAccessibilityService.instance?.let { s -> s.scope.launch { try { s.speaker.speak(cmd.arg) } catch (e: Exception) { Quiet.note(e) } }; "📢 फ़ोन पर बोल दिया" } ?: "DK सेवा बंद है"
        "do", "text" -> doTask(cmd.arg)
        else -> TgRules.HELP
    }

    /** DK से काम करवाओ (चुपचाप), जवाब यहाँ लौटाओ - 3 मिनट तक */
    private suspend fun doTask(t: String): String {
        if (t.isBlank()) return "क्या करना है लिखें, जैसे: /do कल का मौसम बताओ"
        val svc = DKAccessibilityService.instance ?: return "DK की Accessibility सेवा बंद है - फ़ोन पर चालू करें"
        val before = DKState.lastReply
        val job = withContext(Dispatchers.Main) { svc.agent.run(t, speak = false) }
        withTimeoutOrNull(180_000) { job.join() }
        return DKState.lastReply.takeIf { it.isNotBlank() && it != before }?.take(3500) ?: "काम भेज दिया (जवाब नहीं आया - फ़ोन पर देखें)"
    }

    private fun status(c: Context): String {
        val bm = c.getSystemService(Context.BATTERY_SERVICE) as? android.os.BatteryManager
        val bat = try { bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1 } catch (_: Exception) { -1 }
        val am = c.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return "📱 DK चालू\nबैटरी: $bat%\nRAM खाली: ${mi.availMem / (1024 * 1024)} MB / ${mi.totalMem / (1024 * 1024)} MB\n" +
            "किरदार: ${PersonaCore.current.displayName}\nसेवा: ${if (DKAccessibilityService.instance != null) "चालू" else "बंद"}\nकाम: ${TaskStatus.all().count { it.active }} चल रहे"
    }

    private suspend fun receive(c: Context, fileId: String, name: String): String = withContext(Dispatchers.IO) {
        try {
            val path = http.newCall(Request.Builder().url(api(c, "getFile") + "?file_id=$fileId").build()).execute().use { JSONObject(it.body?.string().orEmpty()) }
                .optJSONObject("result")?.optString("file_path").orEmpty()
            if (path.isBlank()) return@withContext "फ़ाइल नहीं मिली (20 MB से बड़ी Telegram bot नहीं देता)"
            val bytes = http.newCall(Request.Builder().url("https://api.telegram.org/file/bot${token(c)}/$path").build()).execute().use { it.body?.bytes() } ?: ByteArray(0)
            val ext = "." + name.substringAfterLast('.', "bin")
            val f = ComputerTools.writeBytes(c, name, ext, bytes)
            "📥 सेव: ${f.name} (${bytes.size / 1024} KB) - DK फ़ाइलों में"
        } catch (e: Exception) { "फ़ाइल नहीं आई: ${e.message}" }
    }

    fun send(c: Context, chat: String, text: String) {
        if (chat.isBlank() || text.isBlank()) return
        scope.launch {
            try {
                val body = JSONObject().put("chat_id", chat).put("text", text.take(4000)).toString().toRequestBody("application/json".toMediaType())
                http.newCall(Request.Builder().url(api(c, "sendMessage")).post(body).build()).execute().close()
            } catch (e: Exception) { Quiet.note(e) }
        }
    }

    /** मालिक को सूचना (जुड़ा हो तो) */
    fun notifyOwner(c: Context, text: String) { if (FeatureFlags.on(c, FeatureFlags.TELEGRAM)) send(c, owner(c), text) }

    private suspend fun sendFile(c: Context, chat: String, f: File) = withContext(Dispatchers.IO) {
        try {
            val body = MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("chat_id", chat)
                .addFormDataPart("document", f.name, f.asRequestBody("application/octet-stream".toMediaType())).build()
            http.newCall(Request.Builder().url(api(c, "sendDocument")).post(body).build()).execute().close()
        } catch (e: Exception) { send(c, chat, "फ़ाइल नहीं भेज पाया: ${e.message}") }
    }
}

/** Telegram के फ़ैसले (Android नहीं) = JVM test */
object TgRules {
    enum class Auth { OWNER, PAIR, ASK_PAIR, IGNORE }
    data class Cmd(val name: String, val arg: String)

    const val HELP = "DK रिमोट कमांड:\n/status - फ़ोन की हालत\n/files - DK की फ़ाइलें\n/get 1 - फ़ाइल मँगाओ\n/tasks - चलते काम\n" +
        "/say नमस्ते - फ़ोन पर बोलो\n/do <काम> - DK से काम करवाओ (जैसे /do 100 ग्राहकों का Excel बनाओ)\nफ़ाइल / फ़ोटो भेजो = DK फ़ाइलों में सेव\n(सादा मैसेज = /do)"

    private val TOKEN = Regex("^\\d{5,12}:[A-Za-z0-9_-]{30,50}$")
    fun validToken(t: String) = TOKEN.matches(t.trim())

    /** मालिक जुड़ा नहीं: सही कोड = PAIR; बाकी = ASK_PAIR. जुड़ा है: वही chat = OWNER, दूसरा = IGNORE (कोई जवाब नहीं) */
    fun authorize(owner: String, chat: String, text: String, code: String): Auth = when {
        owner.isNotBlank() -> if (owner == chat) Auth.OWNER else Auth.IGNORE
        code.isNotBlank() && Regex("^/start\\s+(\\d{6})$").find(text.trim())?.groupValues?.get(1) == code -> Auth.PAIR
        else -> Auth.ASK_PAIR
    }

    fun parse(text: String): Cmd {
        val t = text.trim()
        if (!t.startsWith("/")) return Cmd("do", t)
        val name = t.drop(1).substringBefore(' ').substringBefore('@').lowercase()
        return Cmd(name, t.substringAfter(' ', "").trim())
    }
}
