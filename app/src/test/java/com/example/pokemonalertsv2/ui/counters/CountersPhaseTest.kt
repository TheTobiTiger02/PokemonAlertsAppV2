package com.example.pokemonalertsv2.ui.counters

import org.junit.Assert.assertEquals
import org.junit.Test

class CountersPhaseTest {
    @Test
    fun `nothing asked yet is loading, not empty`() {
        assertEquals(CountersPhase.LOADING, RaidCountersUiState(bossDisplayName = "Mewtwo").phase)
        assertEquals(CountersPhase.LOADING, RaidCountersUiState(visible = true, isLoading = true).phase)
    }

    @Test
    fun `an answer without counters is empty`() {
        assertEquals(CountersPhase.EMPTY, RaidCountersUiState(visible = true).phase)
    }
}
