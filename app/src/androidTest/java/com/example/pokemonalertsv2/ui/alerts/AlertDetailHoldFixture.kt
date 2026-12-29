package com.example.pokemonalertsv2.ui.alerts

import android.content.Intent
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.pokemonalertsv2.data.AffectedAlert
import com.example.pokemonalertsv2.data.HundoCP
import com.example.pokemonalertsv2.data.PokemonAlert
import com.example.pokemonalertsv2.data.PokemonMoves
import com.example.pokemonalertsv2.data.PokemonReward
import com.example.pokemonalertsv2.data.PvpRanking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * Opt-in: opens the alert detail with a made-up alert, for kinds that are not live, and holds it so
 * adb can drive and screenshot it. Pass `-e holdAlert <kind>` and optionally `-e holdSeconds <n>`.
 * Nothing is stored or sent. No compose rule: its test clock would stop frames while this sleeps.
 */
@RunWith(AndroidJUnit4::class)
class AlertDetailHoldFixture {
    @Test
    fun holdAlertOpen() {
        val arguments = InstrumentationRegistry.getArguments()
        val alert = mockAlert(arguments.getString("holdAlert"))
        assumeTrue(alert != null)
        val intent: Intent = AlertDetailActivity.createIntent(ApplicationProvider.getApplicationContext(), alert!!)
        ActivityScenario.launch<AlertDetailActivity>(intent).use {
            SystemClock.sleep((arguments.getString("holdSeconds")?.toLong() ?: 20) * 1000)
        }
    }

    private fun mockAlert(kind: String?): PokemonAlert? {
        fun at(minutes: Long) = Instant.now().plusSeconds(minutes * 60).toString()
        fun sprite(dex: Int) = "https://raw.githubusercontent.com/PokeAPI/sprites/master/sprites/pokemon/other/home/$dex.png"
        val base = PokemonAlert(
            id = 900_001, name = "", latitude = 49.8728, longitude = 8.6512, endTime = at(37), createdAt = at(-8),
            area = "Darmstadt-City", pokemonLocation = "Luisenplatz 5, Darmstadt"
        )
        return when (kind) {
            "raid" -> base.copy(
                name = "Mewtwo Raid", type = listOf("Raid"), pokemon = "Mewtwo", pokedexId = 150, raidLevel = 5, gym = "Langer Ludwig",
                thumbnailUrl = sprite(150), hundoCP = HundoCP(2387, 2984), moves = PokemonMoves("Confusion", "Psystrike")
            )
            "maxbattle" -> base.copy(
                name = "Gengar Max Battle", type = listOf("MaxBattle"), pokemon = "Gengar", pokedexId = 94, raidLevel = 6, breadMode = 2,
                gym = "Herrngarten Pavillon", thumbnailUrl = sprite(94), hundoCP = HundoCP(1644, 2055), moves = PokemonMoves("Lick", "Shadow Ball")
            )
            "quest" -> base.copy(
                name = "Quest", type = listOf("Quest"), pokestop = "Town Hall Fountain", pokemon = "Pikachu", pokedexId = 25, thumbnailUrl = sprite(25),
                questTask = "Make 3 Great Throws", questReward = "Pikachu", requiresAR = true, endTime = at(320)
            )
            "rocket" -> base.copy(
                name = "Rocket", type = listOf("Rocket"), pokestop = "Waldspirale", gruntType = "Dragon", thumbnailUrl = sprite(147), endTime = at(18),
                pokemonRewards = listOf(PokemonReward("Encounter", "Dratini", 85), PokemonReward("Rare", "Bagon", 15))
            )
            "pvp" -> base.copy(
                name = "Azumarill", type = listOf("PvP"), pokemon = "Azumarill", pokedexId = 184, thumbnailUrl = sprite(184), gender = "Female",
                ivAttack = 0, ivDefense = 15, ivStamina = 14, cp = 1022, level = 27.0, currentWeather = "Rainy", currentWeatherConfirmed = true, isWeatherBoosted = true,
                pvpRankings = listOf(PvpRanking("Great", "Azumarill", 3, 1498, 40.5, 99.4), PvpRanking("Ultra", "Azumarill", 1204, 1588, 50.0, 71.2))
            )
            "weather" -> base.copy(
                name = "Weather change", type = listOf("WeatherChange"), pokemon = "Larvitar", pokedexId = 246, thumbnailUrl = sprite(246),
                iv = "15/15/15", newIv = "12/14/9", cp = 412, newCp = 389, weatherFrom = "Partly Cloudy", weatherTo = "Rainy",
                affectedAlerts = listOf(AffectedAlert(1, "Larvitar", "Larvitar", null, 412, listOf("Hundo"), at(25), "Darmstadt-City"))
            )
            "expired" -> base.copy(
                name = "Galarian Slowpoke", type = listOf("Hundo", "Spawn"), pokemon = "Galarian Slowpoke", pokemonForm = "Galarian", pokedexId = 79,
                thumbnailUrl = sprite(79), ivAttack = 15, ivDefense = 15, ivStamina = 15, cp = 598, level = 19.0, isShiny = true, endTime = at(-6), createdAt = at(-41)
            )
            else -> null
        }
    }
}
