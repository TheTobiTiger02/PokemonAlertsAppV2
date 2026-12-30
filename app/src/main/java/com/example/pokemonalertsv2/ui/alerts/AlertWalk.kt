package com.example.pokemonalertsv2.ui.alerts

import android.content.Context
import android.location.Location
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.pokemonalertsv2.catchroutes.CatchPoint
import com.example.pokemonalertsv2.data.PokemonAlert
import com.example.pokemonalertsv2.hunt.WalkingPathRepository
import com.example.pokemonalertsv2.util.CachedLocationProvider
import com.example.pokemonalertsv2.util.WalkingRouteRepository
import com.example.pokemonalertsv2.util.haversineMeters
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil

/** The way from the trainer to one alert, as far as it is known yet. */
@Immutable
internal data class AlertWalk(
    /** False for the moment the way takes to load, so the map is framed around all of it at once. */
    val mapReady: Boolean = false,
    val distance: AlertDistanceInfo? = null,
    /** Where the walk starts; null when there is none to show: no position, too far, or the alert is over. */
    val from: AlertMapCoordinates? = null,
    /** The streets to follow; empty until they have loaded, and when they cannot be. */
    val line: List<CatchPoint> = emptyList()
)

/**
 * The walk to [alert]: an estimate as soon as a position is known, then the real way. It is asked for
 * only while the page is open, and again only after the trainer has moved.
 */
@Composable
internal fun rememberAlertWalk(alert: PokemonAlert): AlertWalk {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var walk by remember(alert.uniqueId) { mutableStateOf(AlertWalk()) }
    LaunchedEffect(alert.uniqueId, lifecycle) {
        val target = alert.mapCoordinatesOrNull()
            ?: return@LaunchedEffect
        suspend fun load() {
            val known = withTimeoutOrNull(FIRST_LOOK_MILLIS) { CachedLocationProvider.getCachedOrLastKnown(context) }
            walk = walk.startingAt(known, alert)
            val current = if (known != null && known.ageMillis() < FRESH_MILLIS) known else freshLocation(context) ?: known
            if (current !== known) walk = walk.startingAt(current, alert)
            val from = walk.from
            if (from == null || walk.line.isNotEmpty() || current == null) return
            if (current.accuracy > WalkingRouteRepository.MAX_LOCATION_ACCURACY_METERS) return
            val path = WalkingPathRepository.getInstance().path(
                CatchPoint(from.latitude, from.longitude), CatchPoint(target.latitude, target.longitude)
            ) ?: return
            walk = walk.copy(
                distance = resolveMapAlertDistanceInfo(from.latitude, from.longitude, alert, path.route),
                line = path.points
            )
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val patience = launch {
                delay(MAP_PATIENCE_MILLIS)
                walk = walk.copy(mapReady = true)
            }
            load()
            patience.cancel()
            walk = walk.copy(mapReady = true)
        }
    }
    return walk
}

private suspend fun freshLocation(context: Context): Location? =
    CachedLocationProvider.get(context, highAccuracy = true, forceRefresh = true)

private fun Location.ageMillis(): Long = SystemClock.elapsedRealtime() - elapsedRealtimeNanos / 1_000_000

/** This walk from [location], unless it already starts about there. */
private fun AlertWalk.startingAt(location: Location?, alert: PokemonAlert): AlertWalk {
    if (location == null) return this
    val moved = from?.let { haversineMeters(it.latitude, it.longitude, location.latitude, location.longitude) }
    if (moved != null && moved <= WalkingPathRepository.REUSE_METERS) return this
    val distance = resolveMapAlertDistanceInfo(location, alert)
    val walkable = isWorthTheWalk(distance?.straightLineDistanceMeters, alert.isExpiredAt(System.currentTimeMillis()))
    return AlertWalk(
        mapReady = mapReady,
        distance = distance,
        from = if (walkable) validMapCoordinates(location.latitude, location.longitude) else null
    )
}

/** Farther than an hour on foot, or over already: then only the distance is said. */
internal fun isWorthTheWalk(straightLineMeters: Float?, expired: Boolean): Boolean =
    !expired && straightLineMeters != null && straightLineMeters <= WalkingRouteRepository.MAX_ROUTED_STRAIGHT_LINE_METERS

/**
 * How the walk and the time left compare. [walkShare] is the walk's part of the bar: up to the whole
 * time left when the trainer makes it, otherwise the part of the walk done when the alert ends.
 */
internal data class ArrivalOutlook(val walkShare: Float, val late: Boolean, val minutes: Int)

/** Minutes left on arrival round down and minutes too late round up, so neither promises too much. */
internal fun arrivalOutlook(walkSeconds: Long, remainingMillis: Long): ArrivalOutlook {
    val remaining = remainingMillis / 1000.0
    val spare = remaining - walkSeconds
    val late = spare < 0
    val share = if (late) remaining / walkSeconds else walkSeconds / remaining
    return ArrivalOutlook(
        walkShare = share.toFloat().coerceIn(MIN_BAR_SHARE, 1f - MIN_BAR_SHARE),
        late = late,
        minutes = if (late) ceil(-spare / 60).toInt() else (spare / 60).toInt()
    )
}

/** Both parts of the bar stay visible, also when one is a few minutes and the other half a day. */
private const val MIN_BAR_SHARE = 0.03f
private const val FIRST_LOOK_MILLIS = 400L
private const val MAP_PATIENCE_MILLIS = 700L
private const val FRESH_MILLIS = 2 * 60_000L
