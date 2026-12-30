package com.example.pokemonalertsv2.ui.alerts

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.data.PokemonAlert
import com.example.pokemonalertsv2.ui.settings.SwitchSetting
import com.example.pokemonalertsv2.ui.theme.PokemonAlertsV2Theme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class Material3ComposeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun feedCardShowsMetricsCategoryAndQuickActions() {
        composeRule.setContent {
            PokemonAlertsV2Theme {
                AlertCard(
                    alert = sampleAlert(),
                    distanceInfo = AlertDistanceInfo(
                        distanceMeters = 420f,
                        distanceText = "420 m",
                        walkingText = null
                    ),
                    onOpenMaps = {},
                    onShowDetails = {},
                    onSecondaryAction = {},
                    countdownClock = remember { mutableStateOf(0L) }
                )
            }
        }

        composeRule.onNodeWithText("IV 15/15/15").assertExists()
        composeRule.onNodeWithText("CP 1234").assertExists()
        composeRule.onNodeWithText("Hundo").assertExists()
        composeRule.onNodeWithText("420 m").assertExists()
        composeRule.onNodeWithContentDescription("More alert actions")
            .assertHasClickAction()
            .performClick()
        composeRule.onNodeWithText("Snooze").assertHasClickAction()
        composeRule.onNodeWithText("Share").assertHasClickAction()
        composeRule
            .onNodeWithText("Open in picture-in-picture")
            .assertHasClickAction()
        composeRule
            .onNodeWithContentDescription(composeRule.activity.getString(R.string.open_in_maps))
            .assertHasClickAction()
    }

    @Test
    fun detailScreenKeepsPersistentActionsAccessible() {
        composeRule.setContent {
            PokemonAlertsV2Theme {
                AlertDetailScreen(alert = sampleAlert(), onEnterPictureInPicture = {})
            }
        }

        composeRule.onNodeWithText("I\u2019m going").assertHasClickAction()
        composeRule.onNodeWithText("Navigate").assertHasClickAction()
        composeRule.onNodeWithContentDescription(composeRule.activity.getString(R.string.alerts_snooze_alert)).assertHasClickAction()
        composeRule.onNodeWithContentDescription(composeRule.activity.getString(R.string.alerts_open_in_picture_in_picture))
            .assertHasClickAction()
        composeRule.onNodeWithContentDescription(composeRule.activity.getString(R.string.alerts_share_alert)).assertHasClickAction()
        composeRule.onNodeWithText("More").assertDoesNotExist()
    }

    @Test
    fun anAlertWithoutAPlaceOffersNoWayThere() {
        composeRule.setContent {
            PokemonAlertsV2Theme { AlertDetailScreen(alert = sampleAlert().copy(latitude = null, longitude = null)) }
        }

        composeRule.onNodeWithTag("alert_detail_panel").assertExists()
        composeRule.onNodeWithTag("alert_route_map").assertDoesNotExist()
        composeRule.onNodeWithText("Navigate").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Back").assertHasClickAction()
    }

    @Test
    fun backLeavesTheCountersOfARaidPickedByHand() {
        var left = 0
        composeRule.setContent {
            PokemonAlertsV2Theme {
                BackHandler { left++ }
                AlertDetailScreen(
                    alert = sampleAlert().copy(latitude = null, longitude = null),
                    onBack = { left++ },
                    startOnCounters = true
                )
            }
        }

        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.runOnIdle { assertEquals(1, left) }
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.runOnIdle { assertEquals(2, left) }
        composeRule.onNodeWithText("Navigate").assertDoesNotExist()
    }

    @Test
    fun backShowsTheDetailsOfARealRaidOpenedOnCounters() {
        var left = 0
        composeRule.setContent {
            PokemonAlertsV2Theme {
                BackHandler { left++ }
                AlertDetailScreen(alert = sampleAlert(), onBack = { left++ }, startOnCounters = true)
            }
        }

        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.onNodeWithText("Navigate").assertExists()
        composeRule.runOnIdle { assertEquals(0, left) }
    }

    @Test
    fun questFeedShowsTaskRewardAndStop() {
        val quest = questAlert()
        composeRule.setContent {
            PokemonAlertsV2Theme {
                AlertCard(
                    alert = quest,
                    distanceInfo = AlertDistanceInfo(null, null, null),
                    onOpenMaps = {},
                    onShowDetails = {},
                    onSecondaryAction = {},
                    countdownClock = remember { mutableStateOf(0L) }
                )
            }
        }

        composeRule.onNodeWithText("Task: Make 3 Great Throws").assertExists()
        composeRule.onNodeWithText("Reward: Pikachu").assertExists()
        composeRule.onNodeWithText("PokéStop: Town Hall Fountain").assertExists()
    }

    @Test
    fun questDetailShowsTaskAndReward() {
        composeRule.setContent {
            PokemonAlertsV2Theme { AlertDetailScreen(alert = questAlert()) }
        }
        composeRule.onNodeWithText("Task: Make 3 Great Throws").assertExists()
        composeRule.onNodeWithText("Reward: Pikachu").assertExists()
    }

    @Test
    fun mapCountdownAdvancesEveryConsecutiveSecond() {
        val now = mutableStateOf(1_756_000_000_000L)
        composeRule.setContent {
            PokemonAlertsV2Theme {
                MapAlertCountdown(
                    endTime = (1_756_000_005_000L).toString(),
                    categoryAccent = androidx.compose.ui.graphics.Color(0xFF00639A),
                    countdownClock = now
                )
            }
        }

        composeRule.onNodeWithText("Ends in 5s").assertExists()
        composeRule.runOnIdle { now.value = 1_756_000_001_000L }
        composeRule.onNodeWithText("Ends in 4s").assertExists()
        composeRule.runOnIdle { now.value = 1_756_000_002_000L }
        composeRule.onNodeWithText("Ends in 3s").assertExists()
    }

    @Test
    fun settingsSwitchKeepsLabelAndControlAccessible() {
        composeRule.setContent {
            PokemonAlertsV2Theme {
                SwitchSetting(
                    title = "Enable Notifications",
                    subtitle = "Receive alerts for new Pokemon nearby",
                    checked = true,
                    onCheckedChange = {}
                )
            }
        }

        composeRule.onNodeWithText("Enable Notifications").assertExists()
        composeRule.onNodeWithText("Receive alerts for new Pokemon nearby").assertExists()
    }

    private fun sampleAlert(): PokemonAlert = PokemonAlert(
        name = "100% Bulbasaur",
        description = "A Material 3 test alert",
        endTime = "2099-01-01T00:00:00Z",
        type = listOf("Hundo"),
        pokemon = "Bulbasaur",
        pokemonLocation = "Old Mill Field",
        iv = "15/15/15",
        ivAttack = 15,
        ivDefense = 15,
        ivStamina = 15,
        cp = 1234,
        level = 35.0,
        latitude = 49.86,
        longitude = 8.65
    )

    private fun questAlert(): PokemonAlert = PokemonAlert(
        name = "Pikachu Quest",
        pokemon = "Pikachu",
        pokestop = "Town Hall Fountain",
        type = listOf("Quest"),
        questTask = "Make 3 Great Throws",
        questReward = "Pikachu",
        endTime = "2099-01-01T00:00:00Z"
    )
}
