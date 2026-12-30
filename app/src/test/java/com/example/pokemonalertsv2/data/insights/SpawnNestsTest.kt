package com.example.pokemonalertsv2.data.insights

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class SpawnNestsTest {
    private val days = List(30) { LocalDate.of(2026, 11, 30).plusDays(it.toLong()).toString() }

    @Test
    fun aRangeCoversOnlyKeptDays() {
        assertEquals("2026-12-17" to "2026-12-29", placesRangeDays(PlacesRange.ROTATION, days, "2026-12-17"))
        assertEquals("2026-12-03" to "2026-12-16", placesRangeDays(PlacesRange.LAST_ROTATION, days, "2026-12-17"))
        assertEquals("2026-12-23" to "2026-12-29", placesRangeDays(PlacesRange.WEEK, days, "2026-12-17"))
        assertEquals("2026-11-30" to "2026-12-29", placesRangeDays(PlacesRange.MONTH, days, null))
    }

    @Test
    fun aRangeWithoutKeptDaysIsNotOffered() {
        // On the day nests change, nothing of the new rotation is finished yet.
        assertNull(placesRangeDays(PlacesRange.ROTATION, days, "2026-12-31"))
        assertEquals("2026-12-17" to "2026-12-29", placesRangeDays(PlacesRange.LAST_ROTATION, days, "2026-12-31"))
        assertNull(placesRangeDays(PlacesRange.LAST_ROTATION, days.takeLast(5), "2026-12-17"))
        assertNull(placesRangeDays(PlacesRange.ROTATION, days, null))
        assertNull(placesRangeDays(PlacesRange.MONTH, emptyList(), "2026-12-17"))
    }

    @Test
    fun aDayBelongsToTheRotationThatHasNotEnded() {
        val rotations = listOf(NestRotation("2026-12-17", "2026-12-31"), NestRotation("2026-12-03", "2026-12-17"))
        assertEquals("2026-12-17", rotationOfDay("2026-12-17", rotations))
        assertEquals("2026-12-03", rotationOfDay("2026-12-16", rotations))
        assertNull(rotationOfDay("2026-12-31", rotations))
    }

    @Test
    fun readsWhatTheServerSends() {
        val json = """{"generatedAt":"x","rotation":"2026-12-17","current":"2026-12-17","nextChange":"2026-12-31","days":["2026-12-17"],
            "rotations":[{"start":"2026-12-17","end":"2026-12-31"}],"nests":[{"id":"a","pokemonId":228,"formId":null,"name":"Houndour",
            "thumbnailUrl":null,"latitude":49.86,"longitude":8.65,"radiusMeters":210,"place":null,"count":10,"total":40,"share":0.25,
            "timesUsual":44,"daily":[10],"points":[[49.86,8.65,10]],"stays":false,"before":{"pokemonId":506,"formId":null,"name":"Lillipup","thumbnailUrl":null}}]}"""
        val nest = Json { ignoreUnknownKeys = true }.decodeFromString<SpawnNestsResponse>(json).nests.single()
        assertEquals("Lillipup", nest.before?.name)
        assertEquals(10.0, nest.points.single()[2], 0.0)
        assertNull(nest.place)
    }
}
