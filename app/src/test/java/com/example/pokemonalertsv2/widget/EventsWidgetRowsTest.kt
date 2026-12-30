package com.example.pokemonalertsv2.widget

import com.example.pokemonalertsv2.events.EventBlock
import com.example.pokemonalertsv2.events.EventBonus
import com.example.pokemonalertsv2.events.EventPage
import com.example.pokemonalertsv2.events.EventSection
import com.example.pokemonalertsv2.events.GameEvent
import com.example.pokemonalertsv2.events.parseEventTime
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class EventsWidgetRowsTest {
    private val now = Instant.parse("2026-10-20T12:00:00Z").toEpochMilli()

    private fun event(id: String, type: String, start: String, end: String, vararg bonuses: String) =
        GameEvent(id = id, name = id, eventType = type, startAt = start, endAt = end, bonuses = bonuses.map { EventBonus(it) })

    private val community = event(
        "cd", "community-day", "2026-10-25T14:00:00Z", "2026-10-25T17:00:00Z",
        "Increased Spawns", "3-hour Incense*", "3x Catch XP"
    )
    private val season = event("season", "season", "2026-09-01T10:00:00Z", "2026-12-01T10:00:00Z")
    private val raid = event("raid", "raid-hour", "2026-10-21T18:00:00Z", "2026-10-21T19:00:00Z")
    private val over = event("over", "event", "2026-10-10T10:00:00Z", "2026-10-11T10:00:00Z")
    private val events = listOf(community, season, raid, over)

    private fun content(
        events: List<GameEvent> = this.events,
        pages: Map<String, EventPage> = emptyMap(),
        hidden: Set<String> = emptySet(),
        at: Long = now
    ) = eventsWidgetContent(events, pages, at, hidden, ZoneId.of("UTC"), Locale.UK)

    private fun named(key: String, vararg names: String) = names.map { buildJsonObject { put(key, it) } }

    @Test fun `leads with the next bonus and lists the rest by what is on now and coming up`() {
        val content = content()
        assertEquals("3× Catch XP, 3-hour Incense", content.hero?.headline)
        assertEquals("cd", content.hero?.name)
        assertEquals("Sun 25 Oct, 14:00 to 17:00", content.hero?.time)
        assertEquals(listOf("season"), content.running.map { it.title })
        assertEquals(listOf("raid"), content.upcoming.map { it.title })
        assertEquals("Tomorrow, 18:00 to 19:00", content.upcoming.single().time)
    }

    @Test fun `a bonus running now leads until it ends`() {
        val during = Instant.parse("2026-10-25T15:00:00Z").toEpochMilli()
        assertEquals("Now, until 17:00", content(at = during).hero?.time)
        assertEquals(listOf("season"), content(at = during).running.map { it.title })
    }

    @Test fun `without any bonus the next short event leads by name`() {
        val hero = content(events = listOf(season, raid)).hero
        assertEquals("raid", hero?.headline)
        assertNull(hero?.name)
        assertNull(content(events = listOf(season)).hero)
    }

    @Test fun `running events show their end, time left and what their page says they bring`() {
        val page = EventPage(listOf(
            EventSection("bonuses", "Bonuses", blocks = listOf(
                EventBlock("bonuses", items = named("text", "2x Friendship damage")),
                EventBlock("heading", text = "Rank 50"),
                EventBlock("bonuses", items = named("text", "Longer Incense", "More Gifts"))
            )),
            EventSection("raids", "Raids", blocks = listOf(EventBlock("pokemon", items = named("name", "Pikachu", "Hoothoot"))))
        ))
        val row = content(pages = mapOf("season" to page)).running.single()
        assertEquals("Until Tue 1 Dec, 10:00, 41 d 22 h left", row.time)
        assertEquals(
            listOf("2× Friendship damage", "Rank 50: Longer Incense, More Gifts", "In raids: Pikachu, Hoothoot"),
            row.details
        )
    }

    @Test fun `a running event without bonuses says what it is about, not its dates`() {
        val page = EventPage(listOf(EventSection("about", "About", blocks = listOf(
            EventBlock("text", text = "Runs until December 1, 2026."),
            EventBlock("text", text = "Complete daily research.")
        ))))
        assertEquals(listOf("Complete daily research."), content(pages = mapOf("season" to page)).running.single().details)
    }

    @Test fun `multi-day upcoming events name the end date`() {
        val long = event("long", "event", "2026-10-30T10:00:00Z", "2026-11-03T20:00:00Z")
        assertEquals("Fri 30 Oct, 10:00 to Tue 3 Nov", content(events = listOf(long)).upcoming.single().time)
    }

    @Test fun `hidden types are left out and new types are shown`() {
        val fresh = events + event("new", "brand-new-type", "2026-10-22T10:00:00Z", "2026-10-22T11:00:00Z")
        val content = content(events = fresh, hidden = setOf("season", "community-day"))
        assertEquals("raid", content.hero?.headline)
        assertEquals(listOf("new"), content.upcoming.map { it.title })
        assertTrue(content.running.isEmpty())
    }

    @Test fun `an empty tab gives way to the other one`() {
        assertEquals(EventsWidgetTab.UPCOMING, content(events = listOf(community, raid)).tab(EventsWidgetTab.NOW))
        assertEquals(EventsWidgetTab.NOW, content(events = listOf(season)).tab(EventsWidgetTab.UPCOMING))
        assertEquals(EventsWidgetTab.NOW, content().tab(EventsWidgetTab.NOW))
    }

    @Test fun `lists every upcoming event`() {
        val many = (1..40).map { event("e$it", "event", "2026-11-${(it % 28 + 1).toString().padStart(2, '0')}T10:00:00Z", "2026-12-29T10:00:00Z") }
        assertEquals(40, content(events = many).upcoming.size)
    }

    @Test fun `the next change is the first start or end ahead`() {
        assertEquals(raid.startMillis, nextEventChange(events, now))
        assertNull(nextEventChange(listOf(over), now))
    }

    @Test fun `event times without an offset still parse`() {
        assertEquals(Instant.parse("2026-11-09T14:00:00Z").toEpochMilli(), parseEventTime("2026-11-09T14:00:00Z", null))
        assertEquals(Instant.parse("2026-11-09T13:00:00Z").toEpochMilli(), parseEventTime("2026-11-09T14:00:00+01:00", null))
        assertEquals(Instant.parse("2026-11-09T14:00:00Z").toEpochMilli(), parseEventTime("2026-11-09T14:00:00", null))
        // Wall-clock times are Berlin times (CET in November).
        assertEquals(Instant.parse("2026-11-09T13:00:00Z").toEpochMilli(), parseEventTime("2026-11-09T14:00:00", true))
        assertEquals(Instant.parse("2026-11-09T00:00:00Z").toEpochMilli(), parseEventTime("2026-11-09", null))
        assertEquals(0L, parseEventTime("soon", null))
    }
}
