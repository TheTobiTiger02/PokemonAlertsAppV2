package com.example.pokemonalertsv2.widget

import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.events.EventPage
import com.example.pokemonalertsv2.events.EventPokemon
import com.example.pokemonalertsv2.events.GameEvent
import com.example.pokemonalertsv2.events.displayZone
import com.example.pokemonalertsv2.events.durationLabel
import com.example.pokemonalertsv2.events.groupEvents
import com.example.pokemonalertsv2.util.AppText
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The two lists of the events widget; the trainer switches between them on the widget. */
internal enum class EventsWidgetTab { NOW, UPCOMING }

/** The next event with a bonus, shown large on top. */
internal data class EventsWidgetHero(val event: GameEvent, val time: String, val headline: String, val name: String?)

/** One event in a list. [details] are its bonuses, raid bosses or a short description. */
internal data class EventsWidgetRow(
    val event: GameEvent,
    val title: String,
    val time: String,
    val details: List<String>,
    val pokemon: List<EventPokemon>
)

internal data class EventsWidgetContent(
    val hero: EventsWidgetHero? = null,
    val running: List<EventsWidgetRow> = emptyList(),
    val upcoming: List<EventsWidgetRow> = emptyList()
) {
    /** What to list for the trainer's [chosen] tab: never an empty one while the other has events. */
    fun tab(chosen: EventsWidgetTab): EventsWidgetTab = when {
        running.isEmpty() && upcoming.isNotEmpty() -> EventsWidgetTab.UPCOMING
        upcoming.isEmpty() && running.isNotEmpty() -> EventsWidgetTab.NOW
        else -> chosen
    }

    fun rows(tab: EventsWidgetTab): List<EventsWidgetRow> = if (tab == EventsWidgetTab.NOW) running else upcoming
}

private const val DAY_MILLIS = 24 * 3_600_000L
private const val MAX_DETAILS = 4

/** Spotlight Hours, Community Days and the like, as opposed to events that run for days. */
private val GameEvent.isShort: Boolean get() = endMillis - startMillis <= DAY_MILLIS

/**
 * What the widget shows, minus the types the trainer hid. The same grouping as the Events tab, so
 * both agree on what is running. [pages] are the stored detail pages by event id: the calendar
 * itself has no bonuses or bosses for most longer events.
 */
internal fun eventsWidgetContent(
    events: List<GameEvent>,
    pages: Map<String, EventPage>,
    nowMillis: Long,
    hiddenTypes: Set<String>,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault()
): EventsWidgetContent {
    val sections = groupEvents(events, nowMillis, hiddenTypes, zone)
    val upcoming = sections.upcoming.flatMap { it.second }
    val short = sections.now.filter { it.isShort } + upcoming.filter { it.isShort }
    val next = short.firstOrNull { bonusHeadline(it) != null } ?: short.firstOrNull()
    val hero = next?.let { event ->
        val bonus = bonusHeadline(event)
        EventsWidgetHero(
            event = event,
            time = if (event.startMillis <= nowMillis) {
                AppText.get(R.string.widget_events_now_until, untilLabel(event, nowMillis, zone, locale))
            } else {
                eventTimes(event, nowMillis, zone, locale)
            },
            headline = bonus ?: event.shortName,
            name = event.shortName.takeIf { bonus != null }
        )
    }
    val running = sections.now.filter { it != next }.map { event ->
        val page = pages[event.id]
        EventsWidgetRow(
            event = event,
            title = event.shortName,
            time = AppText.get(R.string.widget_events_until, untilLabel(event, nowMillis, zone, locale)) + ", " +
                AppText.get(R.string.widget_countdown_format, durationLabel(event.endMillis - nowMillis)),
            details = eventDetails(event, page),
            pokemon = (event.raidBosses.ifEmpty { page?.raidPokemon().orEmpty() }.ifEmpty { event.featured })
                .filter { it.image != null }.distinctBy { it.image }
        )
    }
    return EventsWidgetContent(
        hero = hero,
        // What needs doing soon first, then events that say what they bring; each ending soonest first.
        running = running.sortedWith(
            compareBy<EventsWidgetRow> { !it.event.isShort }.thenBy { it.pokemon.isEmpty() && !hasBonuses(it.event, pages[it.event.id]) }
        ),
        upcoming = upcoming.filter { it != next }.map { event ->
            val bonus = bonusHeadline(event)
            val time = eventTimes(event, nowMillis, zone, locale)
            EventsWidgetRow(
                event = event,
                title = bonus ?: event.shortName,
                time = time,
                details = listOfNotNull(event.shortName.takeIf { bonus != null }),
                pokemon = event.featured.ifEmpty { event.raidBosses }.filter { it.image != null }
            )
        }
    )
}

/** GO Battle League names carry the season after a bar, which says nothing new. */
private val GameEvent.shortName: String get() = name.substringBefore(" | ")

/** "3x Catch XP*" as the widget writes it: "3× Catch XP". */
internal fun cleanBonus(text: String): String =
    text.trim().trimEnd('*').trim().replace(Regex("""\b(\d+)x(?=\s)"""), "$1×")

/** The event's one or two main bonuses, multipliers first; null when the calendar names none. */
internal fun bonusHeadline(event: GameEvent): String? = event.bonuses.map { cleanBonus(it.text) }
    .filter { it.isNotEmpty() && !it.equals("Increased Spawns", ignoreCase = true) }
    .distinct()
    .sortedBy { '×' !in it }
    .take(2)
    .joinToString(", ")
    .ifEmpty { null }

private fun hasBonuses(event: GameEvent, page: EventPage?): Boolean =
    event.bonuses.isNotEmpty() || page?.bonusLines().orEmpty().isNotEmpty()

/**
 * The page's bonuses. Some only unlock with a pass rank, which the page says in a heading above
 * them, so those keep the heading: "Rank 50: 2× Daily Adventure Incense duration".
 */
private fun EventPage.bonusLines(): List<String> = sections.filter { it.key == "bonuses" }.flatMap { section ->
    var heading: String? = null
    section.blocks.flatMap { block ->
        if (block.type == "heading") heading = block.text
        if (block.type != "bonuses") return@flatMap emptyList()
        val lines = block.bonuses().map { cleanBonus(it.text) }.filter(String::isNotEmpty)
        heading?.let { listOf("$it: ${lines.joinToString(", ")}") } ?: lines
    }
}

private fun EventPage.raidPokemon(): List<EventPokemon> =
    sections.filter { it.key == "raids" }.flatMap { it.blocks }.filter { it.type == "pokemon" }.flatMap { it.pokemon() }

/** Bonuses and raid bosses, or what the event is about when it has neither. */
private fun eventDetails(event: GameEvent, page: EventPage?): List<String> {
    val bonuses = (event.bonuses.map { cleanBonus(it.text) } + page?.bonusLines().orEmpty()).distinct()
    val raids = page?.raidPokemon().orEmpty().map { it.name }.distinct()
        .takeIf { it.isNotEmpty() && event.eventType != "raid-battles" }
        ?.let { AppText.get(R.string.widget_events_in_raids, it.joinToString(", ")) }
    val shown = bonuses.take(MAX_DETAILS)
    val lines = shown + listOfNotNull(
        AppText.get(R.string.widget_events_more, bonuses.size - shown.size).takeIf { bonuses.size > shown.size },
        raids
    )
    if (lines.isNotEmpty() || event.raidBosses.isNotEmpty() || event.eventType == "raid-battles") return lines
    // Sentences with a year only repeat the dates.
    return listOfNotNull(
        page?.sections?.firstOrNull { it.key == "about" }?.blocks
            ?.firstOrNull { it.type == "text" && !it.text.isNullOrBlank() && !Regex("""\b20\d\d\b""").containsMatchIn(it.text) }
            ?.text
    )
}

/** "20:00" when it ends today, else "Mon 4 Jan, 20:00", in the event's display zone. */
private fun untilLabel(event: GameEvent, nowMillis: Long, deviceZone: ZoneId, locale: Locale): String {
    val zone = event.displayZone(deviceZone)
    val end = Instant.ofEpochMilli(event.endMillis).atZone(zone)
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val time = end.format(DateTimeFormatter.ofPattern("HH:mm", locale))
    return if (end.toLocalDate() == today) time else "${end.format(DateTimeFormatter.ofPattern("EEE d MMM", locale))}, $time"
}

/** "Tomorrow, 18:00 to 19:00", or "Tue 5 Jan to Mon 11 Jan" across days, in the event's display zone. */
internal fun eventTimes(event: GameEvent, nowMillis: Long, deviceZone: ZoneId, locale: Locale): String {
    val zone = event.displayZone(deviceZone)
    val start = Instant.ofEpochMilli(event.startMillis).atZone(zone)
    val end = Instant.ofEpochMilli(event.endMillis).atZone(zone)
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val time = DateTimeFormatter.ofPattern("HH:mm", locale)
    fun day(at: ZonedDateTime) = when (at.toLocalDate()) {
        today -> AppText.get(R.string.widget_events_today)
        today.plusDays(1) -> AppText.get(R.string.widget_events_tomorrow)
        else -> at.format(DateTimeFormatter.ofPattern("EEE d MMM", locale))
    }
    return if (start.toLocalDate() == end.toLocalDate()) {
        day(start) + ", " + AppText.get(R.string.widget_events_range, start.format(time), end.format(time))
    } else {
        AppText.get(R.string.widget_events_range, "${day(start)}, ${start.format(time)}", end.format(DateTimeFormatter.ofPattern("EEE d MMM", locale)))
    }
}

/** When the widget next has something else to show: the first start or end after [nowMillis]. */
internal fun nextEventChange(events: List<GameEvent>, nowMillis: Long): Long? =
    events.flatMap { listOf(it.startMillis, it.endMillis) }.filter { it > nowMillis }.minOrNull()
