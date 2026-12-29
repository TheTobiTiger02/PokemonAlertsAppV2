package com.example.pokemonalertsv2.data.insights

import com.example.pokemonalertsv2.data.PokemonAlert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class SpawnInsightsTest {

    private val berlin = ZoneId.of("Europe/Berlin")

    @Test
    fun `hours are bucketed in the reader's zone, not UTC`() {
        // 22:30Z on a summer day is 00:30 the next morning in Berlin.
        val insights = buildSpawnInsights(
            history(alert(createdAt = "2026-07-01T22:30:00Z")),
            windowDays = 30, zone = berlin
        )

        assertEquals(1, insights.byHour[0])
        assertEquals(0, insights.byHour[22])
        assertEquals(0, insights.busiestHour)
    }

    @Test
    fun `createdAt wins over endTime, which is only a fallback`() {
        // Posted at 18:00 local, despawning at 18:30: the spawn belongs to 18.
        val both = buildSpawnInsights(
            history(
                alert(
                    createdAt = "2026-07-01T16:00:00Z",
                    endTime = "2026-07-01T16:30:00Z"
                )
            ),
            windowDays = 30, zone = berlin
        )
        assertEquals(1, both.byHour[18])

        val onlyEnd = buildSpawnInsights(
            history(alert(createdAt = null, endTime = "2026-07-01T16:30:00Z")),
            windowDays = 30, zone = berlin
        )
        assertEquals(1, onlyEnd.byHour[18])
    }

    @Test
    fun `rows with no usable timestamp are dropped, not guessed at`() {
        val insights = buildSpawnInsights(
            history(
                alert(createdAt = "2026-07-01T10:00:00Z"),
                alert(createdAt = null, endTime = ""),
                alert(createdAt = "not a date", endTime = "also not a date")
            ),
            windowDays = 30, zone = berlin
        )

        assertEquals(1, insights.totalSightings)
    }

    @Test
    fun `the per-day average counts the days without a sighting too`() {
        val insights = buildSpawnInsights(
            history(
                alert(createdAt = "2026-07-01T10:00:00Z"),
                alert(createdAt = "2026-07-01T12:00:00Z"),
                alert(createdAt = "2026-07-03T10:00:00Z")
            ),
            windowDays = 30, zone = berlin
        )

        assertEquals(30, insights.daysCovered)
        assertEquals(0.1f, insights.perDayAverage, 0.0001f)
    }

    @Test
    fun `a capped read averages over the days it really reached`() {
        val insights = buildSpawnInsights(
            InsightsHistory(
                listOf(alert(createdAt = "2026-07-02T10:00:00Z"), alert(createdAt = "2026-07-01T10:00:00Z")),
                hitCap = true
            ),
            windowDays = 90, zone = berlin, today = LocalDate.of(2026, 7, 4)
        )

        assertEquals(4, insights.daysCovered)
        assertEquals(0.5f, insights.perDayAverage, 0.0001f)
    }

    @Test
    fun `a peak needs enough sightings and no tie`() {
        val threeAtTen = (1..3).map { alert(createdAt = "2026-07-0${it}T08:00:00Z", area = "Alsbach") }
        val clear = buildSpawnInsights(InsightsHistory(threeAtTen), windowDays = 30, zone = berlin)
        assertEquals(10, clear.peakHour)
        assertEquals("Alsbach", clear.peakArea)
        assertNull("one sighting each on three weekdays is no pattern", clear.peakWeekday)

        val tied = threeAtTen + (1..3).map { alert(createdAt = "2026-07-0${it}T12:00:00Z") }
        assertNull(buildSpawnInsights(InsightsHistory(tied), windowDays = 30, zone = berlin).peakHour)
    }

    @Test
    fun `the newest sighting is kept, whatever order the rows came in`() {
        val insights = buildSpawnInsights(
            history(
                alert(createdAt = "2026-07-01T10:00:00Z", area = "Alsbach"),
                alert(createdAt = "2026-07-03T10:00:00Z", area = "Bickenbach"),
                alert(createdAt = "2026-07-02T10:00:00Z", area = "Zwingenberg")
            ),
            windowDays = 30, zone = berlin
        )
        assertEquals("Bickenbach", insights.latest?.area)
    }

    @Test
    fun `areas rank by count, ties broken by name so the order is stable`() {
        val insights = buildSpawnInsights(
            history(
                alert(createdAt = "2026-07-01T10:00:00Z", area = "Bickenbach"),
                alert(createdAt = "2026-07-01T11:00:00Z", area = "Alsbach"),
                alert(createdAt = "2026-07-01T12:00:00Z", area = "Alsbach"),
                alert(createdAt = "2026-07-01T13:00:00Z", area = "Zwingenberg"),
                alert(createdAt = "2026-07-01T14:00:00Z", area = "  ")
            ),
            windowDays = 30, zone = berlin
        )

        assertEquals(
            listOf(AreaCount("Alsbach", 2), AreaCount("Bickenbach", 1), AreaCount("Zwingenberg", 1)),
            insights.byArea
        )
        assertEquals(AreaCount("Alsbach", 2), insights.topArea)
    }

    @Test
    fun `weekdays are Monday first`() {
        // 2026-07-01 is a Wednesday.
        val insights = buildSpawnInsights(
            history(alert(createdAt = "2026-07-01T10:00:00Z")),
            windowDays = 30, zone = berlin
        )

        assertEquals(1, insights.byWeekday[2])
        assertEquals(0, insights.byWeekday[0])
    }

    @Test
    fun `kinds are counted by type, without the plain ones`() {
        val insights = buildSpawnInsights(
            history(
                alert(createdAt = "2026-07-01T10:00:00Z", type = listOf("Hundo", "PvP", "Spawn")),
                alert(createdAt = "2026-07-01T11:00:00Z", type = listOf("PvP")),
                alert(createdAt = "2026-07-01T12:00:00Z", type = listOf("Common"))
            ),
            windowDays = 30, zone = berlin
        )

        assertEquals(3, insights.totalSightings)
        assertEquals(listOf(KindCount("PvP", 2), KindCount("Hundo", 1)), insights.byKind)
    }

    @Test
    fun `a capped read says so, rather than presenting a partial count as complete`() {
        val capped = buildSpawnInsights(
            InsightsHistory(listOf(alert(createdAt = "2026-07-01T10:00:00Z")), hitCap = true),
            windowDays = 30, zone = berlin
        )
        assertTrue(capped.truncated)

        val complete = buildSpawnInsights(
            history(alert(createdAt = "2026-07-01T10:00:00Z")),
            windowDays = 30, zone = berlin
        )
        assertFalse(complete.truncated)
    }

    @Test
    fun `nothing observed reads as empty rather than as a busiest hour of midnight`() {
        val insights = buildSpawnInsights(InsightsHistory(), windowDays = 30, zone = berlin)

        assertTrue(insights.isEmpty)
        assertNull(insights.busiestHour)
        assertNull(insights.topArea)
        assertEquals(0f, insights.perDayAverage, 0f)
        assertEquals(24, insights.byHour.size)
        assertEquals(7, insights.byWeekday.size)
    }

    private fun history(vararg alerts: PokemonAlert) = InsightsHistory(alerts.toList())

    private fun alert(
        createdAt: String?,
        endTime: String = "2026-07-01T10:30:00Z",
        area: String? = null,
        type: List<String>? = null
    ) = PokemonAlert(
        name = "Larvitar",
        pokemon = "Larvitar",
        createdAt = createdAt,
        endTime = endTime,
        area = area,
        type = type
    )
}
