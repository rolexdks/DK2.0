package com.dk.assistant

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 14 दिसंबर 2026 (मालिक, "Dynamic Multi-Agent Home Orb"): अभी कौन सा किरदार बोल रहा है - एक ही StateFlow.
 * [PersonaCore.current] बदलते ही यहाँ भी बदलता है; होम का [com.dk.assistant.dkai.DynamicAgentOrb] इसी से रूप बदलता है.
 * Pure (Android import नहीं) - JVM test.
 */
object AgentState {
    private val _active = MutableStateFlow(PersonaType.DK)
    val activeAgentState: StateFlow<PersonaType> = _active.asStateFlow()

    fun set(p: PersonaType) { _active.value = p }
}
