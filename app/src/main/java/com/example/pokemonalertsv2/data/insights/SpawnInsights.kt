package com.example.pokemonalertsv2.data.insights

import com.example.pokemonalertsv2.data.PokemonAlert
import com.example.pokemonalertsv2.util.TimeUtils
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** What one insights query read back, and whether it saw everything. */
data class InsightsHistory(
    val alerts: List<PokemonAlert> = emptyList(),
    /** True when the row cap stopped the read before the server ran out. */
    val hitCap: Boolean = false
)

data class AreaCount(val area: String, val count: Int)

/** Sightings of one alert type ("PvP", "Hundo"); one sighting can be both. */
data class KindCount(val type: String, val count: Int)

/**
 * When and where something actually turned up, over a window of history.
 *
 * Reports observations, and nothing more — it does not predict the next spawn.
 * A busy hour here means "this is when they have been appearing", which is the
 * question worth answering before deciding where to walk.
 */
data class SpawnInsights(
    val totalSightings: Int = 0,
    /** Days the sightings were looked for in, quiet ones included. */
    val daysCovered: Int = 0,
    /** Sightings over [daysCovered], so days without one count too. */
    val perDayAverage: Float = 0f,
    /** 24 buckets, in the reader's own time zone rather than the server's. */
    val byHour: List<Int> = List(24) { 0 },
    /** 7 buckets, Monday first. */
    val byWeekday: List<Int> = List(7) { 0 },
    val byArea: List<AreaCount> = emptyList(),
    val byKind: List<KindCount> = emptyList(),
    /** The newest sighting, to say where it was and open it. */
    val latest: PokemonAlert? = null,
    val latestMillis: Long? = null,
    val truncated: Boolean = false
) {
    val busiestHour: Int? get() = byHour
        .withIndex()
        .filter { it.value > 0 }
        .maxByOrNull { it.value }
        ?.index

    /**
     * The hour, weekday (0 = Monday) or area that stands out enough to be worth acting on, else null:
     * it needs [PEAK_MIN_COUNT] sightings, half as many again as an even spread, and no tie for first.
     */
    val peakHour: Int? get() = peak(byHour)
    val peakWeekday: Int? get() = peak(byWeekday)
    val peakArea: String? get() = topArea?.takeIf { it.count >= PEAK_MIN_COUNT && it.count * 2 > totalSightings }?.area

    private fun peak(counts: List<Int>): Int? {
        val top = counts.max()
        val even = totalSightings.toFloat() / counts.size
        return counts.indexOf(top).takeIf { top >= PEAK_MIN_COUNT && top >= even * 1.5f && counts.count { it == top } == 1 }
    }

    val topArea: AreaCount? get() = byArea.firstOrNull()

    val isEmpty: Boolean get() = totalSightings == 0
}

/** Fewer than this at a time or place is chance, not a pattern. */
const val PEAK_MIN_COUNT = 3

/** Below this many sightings the numbers are a hint at best. */
const val SMALL_SAMPLE = 50

/** Types that say how a sighting was found rather than why it is interesting. */
private val PLAIN_TYPES = setOf("spawn", "common", "rare")

/**
 * Buckets [history] by local hour, weekday, area and kind. [windowDays] is how many days were asked
 * for; a capped read reaches back only as far as its oldest row.
 *
 *
 * Timestamp preference is `createdAt` — when the alert was posted, which is when
 * the thing appeared. `endTime` is the fallback and is deliberately second: it
 * is the despawn, roughly half an hour later, which would smear an 18:00 spawn
 * into the 18:30 bucket.
 */
fun buildSpawnInsights(
    history: InsightsHistory,
    windowDays: Int,
    zone: ZoneId = ZoneId.systemDefault(),
    today: LocalDate = LocalDate.now(zone)
): SpawnInsights {
    val byHour = IntArray(24)
    val byWeekday = IntArray(7)
    val byArea = mutableMapOf<String, Int>()
    val byKind = mutableMapOf<String, Int>()
    var oldest: LocalDate? = null
    var latest: PokemonAlert? = null
    var latestMillis = Long.MIN_VALUE
    var counted = 0

    history.alerts.forEach { alert ->
        val millis = TimeUtils.parseEndTimeToMillis(alert.createdAt)
            ?: TimeUtils.parseEndTimeToMillis(alert.endTime)
            // A row whose time will not parse is dropped rather than guessed at:
            // a wrong bucket is worse than a slightly smaller sample.
            ?: return@forEach

        val moment = Instant.ofEpochMilli(millis).atZone(zone)
        byHour[moment.hour]++
        byWeekday[moment.dayOfWeek.toIndex()]++
        val day = moment.toLocalDate()
        if (oldest?.isAfter(day) != false) oldest = day
        if (millis > latestMillis) {
            latestMillis = millis
            latest = alert
        }
        counted++
        alert.type.orEmpty().distinct().filter { it.lowercase() !in PLAIN_TYPES }.forEach { byKind[it] = (byKind[it] ?: 0) + 1 }
        alert.area?.trim()?.takeIf { it.isNotEmpty() }?.let { area ->
            byArea[area] = (byArea[area] ?: 0) + 1
        }
    }

    val daysCovered = when {
        counted == 0 -> 0
        history.hitCap -> (ChronoUnit.DAYS.between(oldest, today).toInt() + 1).coerceIn(1, windowDays)
        else -> windowDays.coerceAtLeast(1)
    }
    return SpawnInsights(
        totalSightings = counted,
        daysCovered = daysCovered,
        perDayAverage = if (daysCovered == 0) 0f else counted.toFloat() / daysCovered,
        byHour = byHour.toList(),
        byWeekday = byWeekday.toList(),
        byArea = byArea.entries
            .map { AreaCount(it.key, it.value) }
            // Count first, then name, so equal areas do not swap between reads.
            .sortedWith(compareByDescending<AreaCount> { it.count }.thenBy { it.area }),
        byKind = byKind.entries.map { KindCount(it.key, it.value) }
            .sortedWith(compareByDescending<KindCount> { it.count }.thenBy { it.type }),
        latest = latest,
        latestMillis = latestMillis.takeIf { latest != null },
        truncated = history.hitCap
    )
}

/** Monday-first, matching how the week reads in the UI. */
private fun DayOfWeek.toIndex(): Int = ordinal
