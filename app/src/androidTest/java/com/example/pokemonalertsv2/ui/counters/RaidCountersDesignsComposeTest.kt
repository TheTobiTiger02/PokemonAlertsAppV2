package com.example.pokemonalertsv2.ui.counters

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.pokemonalertsv2.data.counters.CounterSourceId
import com.example.pokemonalertsv2.data.counters.PokebattlerWeather
import com.example.pokemonalertsv2.ui.theme.PokemonAlertsV2Theme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The counters screen renders, and its controls reach RaidCountersActions. */
class RaidCountersDesignsComposeTest {
    @get:Rule val compose = createComposeRule()

    private val state = mutableStateOf(RaidCountersUiState(visible = true, bossDisplayName = "Mewtwo"))
    private val actions = RaidCountersActions(
        onOptionsChanged = { state.value = state.value.copy(options = it) },
        onSourceChanged = { state.value = state.value.copy(source = it) }
    )

    @Test fun changeOpensTheWholeSetup() {
        show()
        compose.onNodeWithText("Mewtwo").assertIsDisplayed()
        // Said once, not twice.
        compose.onNodeWithTag("personal_source_hint").assertIsDisplayed()
        compose.onNodeWithTag("counters_change").performClick()
        compose.onNodeWithTag("weather_tile_rainy").performClick()
        compose.runOnIdle { assertEquals(PokebattlerWeather.RAINY, state.value.options.weather) }
    }

    @Test fun oneTapSwitchesBetweenPokebattlerAndMyPokemon() {
        state.value = state.value.copy(pokeGenieCount = 3)
        show()
        compose.onNodeWithText("My Pokémon").performClick()
        compose.runOnIdle { assertEquals(CounterSourceId.POKE_GENIE, state.value.source) }
        compose.onNodeWithText("Pokébattler").performClick()
        compose.runOnIdle { assertEquals(CounterSourceId.ALL_POKEMON, state.value.source) }
    }

    private fun show() = compose.setContent {
        PokemonAlertsV2Theme { RaidCountersScreen(state.value, actions, onBack = {}) }
    }
}
