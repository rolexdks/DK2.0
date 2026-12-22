package com.dk.assistant.connect

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22 दिसंबर 2026: Zepto / Swiggy / Zomato के आधिकारिक MCP server का OAuth लॉगिन (pure हिस्से) */
class McpOAuthTest {
    @Test fun resourceMetadataFromHeaderOrWellKnown() {
        assertEquals("https://mcp.zepto.co.in/.well-known/oauth-protected-resource/mcp",
            McpOAuth.resourceMetaUrl("Bearer resource_metadata=\"https://mcp.zepto.co.in/.well-known/oauth-protected-resource/mcp\"", "https://mcp.zepto.co.in/mcp"))
        assertEquals("https://mcp.swiggy.com/.well-known/oauth-protected-resource/im", McpOAuth.resourceMetaUrl(null, "https://mcp.swiggy.com/im"))
    }

    @Test fun authServerMetadataUrls() {
        val u = McpOAuth.asMetaUrls("https://mcp.swiggy.com/auth")
        assertEquals("https://mcp.swiggy.com/.well-known/oauth-authorization-server/auth", u[0])
        assertEquals("https://mcp.swiggy.com/auth/.well-known/oauth-authorization-server", u[1])
        assertEquals("https://auth.zepto.co.in/.well-known/oauth-authorization-server", McpOAuth.asMetaUrls("https://auth.zepto.co.in")[0])
    }

    @Test fun pkceS256MatchesRfc7636Example() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", McpOAuth.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
        assertTrue(McpOAuth.random().length >= 40)
    }

    @Test fun authorizeUrlHasAllParams() {
        val m = McpOAuth.Meta("https://auth.zepto.co.in/authorize", "https://auth.zepto.co.in/token", "", "tools:read tools:write", "https://mcp.zepto.co.in/mcp")
        val u = McpOAuth.authorizeUrl(m, "cid", "http://localhost:5555/callback", "ch", "st")
        assertTrue(u.startsWith("https://auth.zepto.co.in/authorize?response_type=code&client_id=cid"))
        assertTrue(u.contains("redirect_uri=http%3A%2F%2Flocalhost%3A5555%2Fcallback"))
        assertTrue(u.contains("code_challenge_method=S256"))
        assertTrue(u.contains("scope=tools%3Aread+tools%3Awrite"))
        assertTrue(u.contains("resource=https%3A%2F%2Fmcp.zepto.co.in%2Fmcp"))
    }

    @Test fun callbackParsing() {
        val q = McpOAuth.parseCallback("GET /callback?code=a%2Fb&state=xyz HTTP/1.1")
        assertEquals("a/b", q["code"]); assertEquals("xyz", q["state"])
        assertTrue(McpOAuth.parseCallback("GET /favicon.ico HTTP/1.1").isEmpty())
        assertEquals("access_denied", McpOAuth.parseCallback("GET /callback?error=access_denied HTTP/1.1")["error"])
    }

    @Test fun tokenBlobAndExpiry() {
        val m = McpOAuth.Meta("", "https://t/token", "", "", "r")
        val b = McpOAuth.tokenBlob(JSONObject().put("access_token", "a").put("refresh_token", "rt").put("expires_in", 3600), m, "cid", "", 1000L)
        assertEquals("rt", b.optString("refresh")); assertEquals(1000L + 3_600_000L, b.optLong("expires_at"))
        assertFalse(McpOAuth.expired(b, 2000L)); assertTrue(McpOAuth.expired(b, 1000L + 3_600_000L))
        val b2 = McpOAuth.tokenBlob(JSONObject().put("access_token", "b"), m, "cid", "", 5L, b)
        assertEquals("rt", b2.optString("refresh")); assertFalse(McpOAuth.expired(b2, Long.MAX_VALUE / 2))
    }

    @Test fun presetsAreOfficialHttps() {
        assertTrue(McpOAuth.PRESETS.size >= 5)
        assertTrue(McpOAuth.PRESETS.all { it.url.startsWith("https://") })
    }
}
