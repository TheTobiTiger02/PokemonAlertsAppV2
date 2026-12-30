package com.example.pokemonalertsv2.ui.counters

import com.example.pokemonalertsv2.data.counters.PersonalCounter
import com.example.pokemonalertsv2.data.counters.suggestTeam
import com.example.pokemonalertsv2.data.counters.syntheticChargedMove
import com.example.pokemonalertsv2.data.counters.syntheticFastMove
import com.example.pokemonalertsv2.data.pokegenie.OwnedPokemon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CounterGroupingTest {
    private val mega = counter("MEWTWO_MEGA_X", 1)
    private val machamp = (2..5).map { counter("MACHAMP", it) }
    private val lucario = counter("LUCARIO", 6)
    private val electivire = (7..9).map { counter("ELECTIVIRE", it) }
    private val ranked = listOf(mega) + machamp + lucario + electivire

    @Test
    fun copiesLeftOverFromTheTeamAreOneRowWithTheirNumber() {
        val team = suggestTeam(ranked, activeMegaId = null)
        assertEquals(listOf(4, 1, 1), team.map { it.count })

        val rest = groupRemainingCounters(ranked, team.flatMap { it.copies })

        assertEquals(listOf("MEWTWO_MEGA_X" to 1, "ELECTIVIRE" to 2), rest.map { it.best.pokemonId to it.copies.size })
    }

    @Test
    fun theBestMegaIsOfferedOnlyWhileNoneIsActiveAndItWouldMakeTheTeam() {
        assertEquals(mega, megaWorthActivating(ranked, activeMegaId = null))
        assertNull(megaWorthActivating(ranked, activeMegaId = "MEWTWO_MEGA_X"))
        assertNull(megaWorthActivating(machamp + lucario + electivire + mega, activeMegaId = null))
    }

    private fun counter(id: String, cp: Int) = PersonalCounter(
        owned = OwnedPokemon(
            displayName = id, form = null, level = 40.0, atkIv = 15, defIv = 15, staIv = 15, cp = cp,
            quickMove = "Counter", chargeMove = "Dynamic Punch", shadow = false, lucky = false, matchKeys = listOf(id)
        ),
        pokemonId = id,
        displayName = id,
        fastMove = syntheticFastMove("Counter"),
        chargedMove = syntheticChargedMove("Dynamic Punch"),
        movesetAssumed = false,
        dps = 10.0,
        tdo = 100.0,
        rating = 50.0,
        estimatedAttackers = 6.0
    )
}
