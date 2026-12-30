package com.example.pokemonalertsv2.data.insights

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Two weeks between two nest changes: [start] is the first day, [end] the first day of the next one. */
@Serializable
data class NestRotation(
    @SerialName("start") val start: String,
    @SerialName("end") val end: String
)

@Serializable
data class NestSpecies(
    @SerialName("pokemonId") val pokemonId: Int,
    @SerialName("name") val name: String = "",
    @SerialName("thumbnailUrl") val thumbnailUrl: String? = null
)

/** A park-sized place where one species makes up far more of the spawns than it does elsewhere. */
@Serializable
data class SpawnNest(
    @SerialName("id") val id: String,
    @SerialName("pokemonId") val pokemonId: Int,
    @SerialName("name") val name: String = "",
    @SerialName("thumbnailUrl") val thumbnailUrl: String? = null,
    @SerialName("latitude") val latitude: Double,
    @SerialName("longitude") val longitude: Double,
    @SerialName("radiusMeters") val radiusMeters: Int = 100,
    /** The nearest gym or PokéStop, null where none is known. */
    @SerialName("place") val place: String? = null,
    @SerialName("count") val count: Int = 0,
    /** Every spawn there, of any species. */
    @SerialName("total") val total: Int = 0,
    @SerialName("share") val share: Double = 0.0,
    /** How many times its usual share of all spawns this is. */
    @SerialName("timesUsual") val timesUsual: Int = 0,
    /** Spawnpoints as latitude, longitude and count. */
    @SerialName("points") val points: List<List<Double>> = emptyList(),
    /** The same species nested here in the rotation before; null when that is not known. */
    @SerialName("stays") val stays: Boolean? = null,
    @SerialName("before") val before: NestSpecies? = null
)

/** `GET api/spawnpoints/nests`: one rotation's nests, strongest first, from finished days only. */
@Serializable
data class SpawnNestsResponse(
    /** The rotation shown, by its first day; null while the server has found none yet. */
    @SerialName("rotation") val rotation: String? = null,
    /** The rotation running now. It has no nests until its first day is over. */
    @SerialName("current") val current: String = "",
    @SerialName("nextChange") val nextChange: String = "",
    @SerialName("days") val days: List<String> = emptyList(),
    @SerialName("rotations") val rotations: List<NestRotation> = emptyList(),
    @SerialName("nests") val nests: List<SpawnNest> = emptyList()
)

@Serializable
data class SpawnPlacesDay(
    @SerialName("day") val day: String,
    @SerialName("count") val count: Int = 0
)

/** `GET api/spawnpoints/places`: where one species spawned from [from] to [to], and its count on every kept day. */
@Serializable
data class SpawnPlacesResponse(
    @SerialName("pokemonId") val pokemonId: Int,
    @SerialName("from") val from: String? = null,
    @SerialName("to") val to: String? = null,
    @SerialName("days") val days: List<SpawnPlacesDay> = emptyList(),
    @SerialName("count") val count: Int = 0,
    @SerialName("spawnpoints") val spawnpoints: Int = 0,
    @SerialName("points") val points: List<List<Double>> = emptyList()
)

enum class PlacesRange { ROTATION, LAST_ROTATION, WEEK, MONTH, CUSTOM }

/** The days a [range] covers among the kept [days] (oldest first), or null when none of them are kept. */
fun placesRangeDays(range: PlacesRange, days: List<String>, rotation: String?): Pair<String, String>? {
    if (days.isEmpty()) return null
    fun rotationDays(start: LocalDate) = days.filter { it >= start.toString() && it < start.plusDays(ROTATION_DAYS).toString() }
    val picked = when (range) {
        PlacesRange.ROTATION -> rotation?.let { rotationDays(LocalDate.parse(it)) }.orEmpty()
        PlacesRange.LAST_ROTATION -> rotation?.let { rotationDays(LocalDate.parse(it).minusDays(ROTATION_DAYS)) }.orEmpty()
        PlacesRange.WEEK -> days.takeLast(7)
        PlacesRange.MONTH -> days
        PlacesRange.CUSTOM -> emptyList()
    }
    return if (picked.isEmpty()) null else picked.first() to picked.last()
}

/** The rotation whose nests belong to a stretch of days: the one its last day falls in. */
fun rotationOfDay(day: String, rotations: List<NestRotation>): String? =
    rotations.firstOrNull { day >= it.start && day < it.end }?.start

private const val ROTATION_DAYS = 14L
