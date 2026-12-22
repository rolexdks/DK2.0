package com.dk.assistant.connect

import android.content.Context
import android.content.Intent
import android.net.Uri
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * 22 दिसंबर 2026 (मालिक: "ज़ेप्टो, स्विगी, ज़ोमैटो... जो फ़्री में सीधे कनेक्टर से जुड़ें, वो जोड़ दो").
 *
 * जड़: [McpClient] सिर्फ़ हाथ से डाला token जानता था. Zepto / Swiggy / Zomato के आधिकारिक (मुफ़्त) MCP server
 * token नहीं देते - वे MCP वाला OAuth लॉगिन माँगते हैं (401 -> protected-resource metadata -> authorization server ->
 * Dynamic Client Registration -> PKCE लॉगिन ब्राउज़र में). इसलिए वे कभी जुड़ ही नहीं पाते थे.
 *
 * यहाँ: वही लॉगिन, बिना किसी नई library के. Redirect = फ़ोन के अंदर ही `http://localhost:<port>/callback`
 * (Zepto custom scheme / 127.0.0.1 नहीं मानता, localhost मानता है). Token + refresh फ़ोन में बंद (encrypted) रहते हैं.
 */
object McpOAuth {
    private val http = com.dk.assistant.NetFix.builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private val JSON = "application/json".toMediaType()
    const val WAIT_MS = 5 * 60_000L

    data class Meta(val authorize: String, val token: String, val register: String, val scopes: String, val resource: String)

    /** तैयार (आधिकारिक, मुफ़्त) MCP server - Settings में "लॉगिन करके जोड़ो" */
    data class Preset(val name: String, val url: String, val note: String)
    val PRESETS = listOf(
        Preset("Zepto", "https://mcp.zepto.co.in/mcp", "ग्रोसरी खोजो, कार्ट, ऑर्डर (Zepto खाते से)"),
        Preset("Swiggy Instamart", "https://mcp.swiggy.com/im", "ग्रोसरी - खोज, कार्ट, ऑर्डर (COD)"),
        Preset("Swiggy Food", "https://mcp.swiggy.com/food", "खाना - रेस्टोरेंट, मेन्यू, ऑर्डर (COD)"),
        Preset("Swiggy Dineout", "https://mcp.swiggy.com/dineout", "रेस्टोरेंट में टेबल बुकिंग"),
        Preset("Zomato", "https://mcp-server.zomato.com/mcp", "खाना - खोज, ऑर्डर (Zomato जिन ऐप को मंज़ूरी दे)"),
    )

    // ------------------------------------------------------------ Pure (JUnit)
    /** 401 के `WWW-Authenticate` से resource_metadata URL; न हो तो origin का well-known */
    fun resourceMetaUrl(wwwAuth: String?, mcpUrl: String): String {
        Regex("resource_metadata=\"?([^\",\\s]+)").find(wwwAuth.orEmpty())?.let { return it.groupValues[1] }
        val u = Uri0.parse(mcpUrl)
        return "${u.origin}/.well-known/oauth-protected-resource${u.path.trimEnd('/')}"
    }

    /** RFC 8414: issuer का path बीच में, फिर आख़िर में, फिर openid */
    fun asMetaUrls(issuer: String): List<String> {
        val u = Uri0.parse(issuer); val p = u.path.trimEnd('/')
        return listOf("${u.origin}/.well-known/oauth-authorization-server$p", "${issuer.trimEnd('/')}/.well-known/oauth-authorization-server",
            "${u.origin}/.well-known/openid-configuration$p", "${issuer.trimEnd('/')}/.well-known/openid-configuration").distinct()
    }

    fun b64url(b: ByteArray): String = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    fun challenge(verifier: String): String = b64url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
    fun random(n: Int = 32): String = ByteArray(n).also { SecureRandom().nextBytes(it) }.let(::b64url)

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    fun authorizeUrl(m: Meta, clientId: String, redirect: String, challenge: String, state: String): String {
        val q = linkedMapOf("response_type" to "code", "client_id" to clientId, "redirect_uri" to redirect,
            "code_challenge" to challenge, "code_challenge_method" to "S256", "state" to state)
        if (m.scopes.isNotBlank()) q["scope"] = m.scopes
        if (m.resource.isNotBlank()) q["resource"] = m.resource
        return m.authorize + (if (m.authorize.contains('?')) "&" else "?") + q.entries.joinToString("&") { "${it.key}=${enc(it.value)}" }
    }

    /** ब्राउज़र की पहली लाइन ("GET /callback?code=..&state=.. HTTP/1.1") -> query */
    fun parseCallback(requestLine: String): Map<String, String> {
        val path = requestLine.trim().split(' ').getOrNull(1) ?: return emptyMap()
        if (!path.startsWith("/callback")) return emptyMap()
        return path.substringAfter('?', "").split('&').filter { '=' in it }.associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }
    }

    /** token का जवाब -> सहेजने लायक blob */
    fun tokenBlob(resp: JSONObject, m: Meta, clientId: String, secret: String, now: Long, old: JSONObject? = null): JSONObject =
        JSONObject().put("token_endpoint", m.token).put("client_id", clientId).put("client_secret", secret).put("resource", m.resource)
            .put("refresh", resp.optString("refresh_token").ifBlank { old?.optString("refresh").orEmpty() })
            .put("expires_at", resp.optLong("expires_in", 0).let { if (it > 0) now + it * 1000 else 0L })

    fun expired(blob: JSONObject, now: Long): Boolean = blob.optLong("expires_at", 0).let { it > 0 && now > it - 60_000 }

    /** URL के हिस्से (android.net.Uri JUnit में नहीं चलता) */
    class Uri0(val origin: String, val path: String) {
        companion object {
            fun parse(s: String): Uri0 {
                val u = java.net.URI(s.trim())
                val port = if (u.port > 0) ":${u.port}" else ""
                return Uri0("${u.scheme}://${u.host}$port", u.rawPath.orEmpty())
            }
        }
    }

    // ------------------------------------------------------------ नेटवर्क
    private fun getJson(url: String): JSONObject? = try {
        http.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { r ->
            if (r.isSuccessful) JSONObject(r.body?.string().orEmpty()) else null
        }
    } catch (e: Exception) { com.dk.assistant.Quiet.note(e); null }

    /** server को बिना token छुओ: 401 = लॉगिन चाहिए (WWW-Authenticate के साथ) */
    private fun probe401(mcpUrl: String): String? {
        val body = Mcp.request(1, "initialize", Mcp.initParams()).toRequestBody(JSON)
        return http.newCall(Request.Builder().url(mcpUrl).header("Accept", "application/json, text/event-stream").post(body).build()).execute().use { r ->
            if (r.code == 401 || r.code == 403) r.header("WWW-Authenticate").orEmpty() else null
        }
    }

    fun discoverMeta(mcpUrl: String): Meta {
        val www = probe401(mcpUrl)
        val prm = getJson(resourceMetaUrl(www, mcpUrl)) ?: getJson("${Uri0.parse(mcpUrl).origin}/.well-known/oauth-protected-resource")
        val issuer = prm?.optJSONArray("authorization_servers")?.optString(0).orEmpty().ifBlank { Uri0.parse(mcpUrl).origin }
        val asm = asMetaUrls(issuer).firstNotNullOfOrNull { getJson(it)?.takeIf { j -> j.has("authorization_endpoint") } }
            ?: throw IllegalStateException("इस server का लॉगिन पता नहीं मिला")
        val scopes = (prm?.optJSONArray("scopes_supported") ?: asm.optJSONArray("scopes_supported"))
            ?.let { a -> (0 until a.length()).joinToString(" ") { a.optString(it) } }.orEmpty()
        return Meta(asm.optString("authorization_endpoint"), asm.optString("token_endpoint"), asm.optString("registration_endpoint"),
            scopes, prm?.optString("resource").orEmpty())
    }

    private fun register(m: Meta, redirect: String): Pair<String, String> {
        if (m.register.isBlank()) throw IllegalStateException("यह server अपने-आप ऐप रजिस्टर नहीं करने देता")
        val body = JSONObject().put("client_name", "DK Assistant").put("redirect_uris", org.json.JSONArray().put(redirect))
            .put("grant_types", org.json.JSONArray().put("authorization_code").put("refresh_token")).put("response_types", org.json.JSONArray().put("code"))
            .put("token_endpoint_auth_method", "none")
        if (m.scopes.isNotBlank()) body.put("scope", m.scopes)
        val rb = body.toString().toRequestBody(JSON)
        http.newCall(Request.Builder().url(m.register).post(rb).build()).execute().use { r ->
            val t = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IllegalStateException("रजिस्टर नहीं हुआ (${r.code}): ${t.take(120)}")
            val j = JSONObject(t)
            return j.optString("client_id") to j.optString("client_secret")
        }
    }

    private fun tokenPost(endpoint: String, form: Map<String, String>): JSONObject {
        val fb = FormBody.Builder(); form.filterValues { it.isNotBlank() }.forEach { (k, v) -> fb.add(k, v) }
        http.newCall(Request.Builder().url(endpoint).header("Accept", "application/json").post(fb.build()).build()).execute().use { r ->
            val t = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw ConnectorRunner.HttpErr(r.code, "लॉगिन token नहीं मिला: " + t.take(160))
            return JSONObject(t)
        }
    }

    /**
     * पूरा लॉगिन (UI thread नहीं): ब्राउज़र खुलेगा, मालिक अपने खाते से लॉगिन करेगा, DK को token मिलेगा.
     * नतीजा = (access token, सहेजने वाला blob). id मिलने पर [save] से सहेजो.
     */
    fun login(c: Context, mcpUrl: String): Pair<String, JSONObject> {
        val m = discoverMeta(mcpUrl)
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { ss ->
            val redirect = "http://localhost:${ss.localPort}/callback"
            val (clientId, secret) = register(m, redirect)
            val verifier = random(48); val state = random(16)
            val url = authorizeUrl(m, clientId, redirect, challenge(verifier), state)
            c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ss.soTimeout = WAIT_MS.toInt()
            var q: Map<String, String> = emptyMap()
            val end = System.currentTimeMillis() + WAIT_MS
            while (q.isEmpty() && System.currentTimeMillis() < end) {
                ss.accept().use { s ->
                    val line = s.getInputStream().bufferedReader().readLine().orEmpty()
                    q = parseCallback(line)
                    val ok = q["code"] != null && q["state"] == state
                    val html = "<html><meta charset='utf-8'><body style='font-family:sans-serif;text-align:center;padding-top:40px'><h2>" +
                        (if (ok) "लॉगिन हो गया - अब DK ऐप पर वापस जाइए" else "लॉगिन नहीं हुआ - DK में फिर से कोशिश करें") + "</h2></body></html>"
                    val bytes = html.toByteArray(Charsets.UTF_8)
                    s.getOutputStream().apply {
                        write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray())
                        write(bytes); flush()
                    }
                }
            }
            q["error"]?.let { throw IllegalStateException("लॉगिन मना हुआ: $it ${q["error_description"].orEmpty()}".trim()) }
            if (q["state"] != state || q["code"].isNullOrBlank()) throw IllegalStateException("लॉगिन पूरा नहीं हुआ")
            try { c.packageManager.getLaunchIntentForPackage(c.packageName)?.let { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) } } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
            val resp = tokenPost(m.token, mapOf("grant_type" to "authorization_code", "code" to q["code"]!!, "redirect_uri" to redirect,
                "client_id" to clientId, "client_secret" to secret, "code_verifier" to verifier, "resource" to m.resource))
            val tok = resp.optString("access_token").ifBlank { throw IllegalStateException("लॉगिन token खाली") }
            return tok to tokenBlob(resp, m, clientId, secret, System.currentTimeMillis())
        }
    }

    fun key(id: String) = "mcp_oauth_$id"
    fun save(c: Context, id: String, blob: JSONObject) = ConnectorStore.setSecret(c, key(id), blob.toString())
    fun blob(c: Context, id: String): JSONObject? = ConnectorStore.secret(c, key(id)).takeIf { it.isNotBlank() }?.let { try { JSONObject(it) } catch (_: Exception) { null } }

    /** refresh token से नया access token (true = मिला और सहेजा) */
    fun refresh(c: Context, id: String): Boolean {
        val b = blob(c, id) ?: return false
        val rt = b.optString("refresh").ifBlank { return false }
        return try {
            val resp = tokenPost(b.optString("token_endpoint"), mapOf("grant_type" to "refresh_token", "refresh_token" to rt,
                "client_id" to b.optString("client_id"), "client_secret" to b.optString("client_secret"), "resource" to b.optString("resource")))
            val tok = resp.optString("access_token").ifBlank { return false }
            val m = Meta("", b.optString("token_endpoint"), "", "", b.optString("resource"))
            ConnectorStore.setSecret(c, "mcp_tok_$id", tok)
            save(c, id, tokenBlob(resp, m, b.optString("client_id"), b.optString("client_secret"), System.currentTimeMillis(), b))
            true
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e); false }
    }

    /** कॉल से पहले: token की मियाद ख़त्म होने वाली = पहले ही नया */
    fun fresh(c: Context, id: String) { blob(c, id)?.let { if (expired(it, System.currentTimeMillis())) refresh(c, id) } }
}
