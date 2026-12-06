package com.dk.assistant.backend

import android.content.Context
import com.dk.assistant.AgentWeb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 6 दिसंबर 2026 (मालिक): कोडिंग एजेंट की वेब-खोज का असली हाथ - सिर्फ़ मालिक के Google लॉगिन (Firebase ID token) के साथ.
 * मालिक नहीं / सर्वर नहीं जुड़ा = null -> टीम को खोज का औज़ार दिखता ही नहीं, एजेंट पहले जैसा.
 * ऐप में कोई key नहीं - बैकएंड (/agent-search) खुद token जाँचता है (OWNER_EMAIL) और Exa/Tavily/Linkup की key वहीं रहती है.
 */
object OwnerWeb {
    fun forTeam(c: Context): AgentWeb.Searcher? {
        val app = c.applicationContext ?: c
        val ok = try { BackendConfig.ready() && BackendSession.owner(app) } catch (_: Exception) { false }
        if (!ok) return null
        var off = false
        return AgentWeb.Searcher { a ->
            if (off) return@Searcher AgentWeb.noMore()
            withContext(Dispatchers.IO) {
                try {
                    AgentWeb.format(a, BackendApi.agentSearch(app, a.query, a.mode, a.url))
                } catch (e: BackendException) {
                    when {
                        e.reason == "SEARCH_LIMIT" -> { off = true; AgentWeb.limitReached() }
                        e.code == 403 -> { off = true; AgentWeb.failed("not allowed") }
                        else -> AgentWeb.failed(e.reason)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AgentWeb.failed(e.javaClass.simpleName)
                }
            }
        }
    }
}
