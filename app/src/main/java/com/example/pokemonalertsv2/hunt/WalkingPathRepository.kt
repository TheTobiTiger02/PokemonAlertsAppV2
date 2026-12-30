package com.example.pokemonalertsv2.hunt

import com.example.pokemonalertsv2.catchroutes.CatchApiException
import com.example.pokemonalertsv2.catchroutes.CatchPoint
import com.example.pokemonalertsv2.catchroutes.CatchRoutesService
import com.example.pokemonalertsv2.catchroutes.catchBody
import com.example.pokemonalertsv2.data.PokemonAlertsApi
import com.example.pokemonalertsv2.data.RouteMatrixPoint
import com.example.pokemonalertsv2.data.RouteMatrixRequest
import com.example.pokemonalertsv2.util.WalkingRouteInfo
import com.example.pokemonalertsv2.util.haversineMeters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.ceil
import kotlin.math.roundToInt

/** One walk along the streets, and how far and long it is. */
internal data class WalkingPath(val points: List<CatchPoint>, val route: WalkingRouteInfo)

/**
 * The walk to a single place, asked for when its alert is opened and kept for a few minutes.
 *
 * Apart from [HuntPathCache], whose one published path belongs to the running hunt or journey. Both
 * share the edge's allowance, so this asks nothing while [HuntRoutingGate] is closed. Any failure is
 * null: the caller keeps its estimate and draws no line.
 */
internal class WalkingPathRepository(
    private val service: CatchRoutesService,
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    private class Entry(val from: CatchPoint, val to: CatchPoint, val path: WalkingPath, val expiresAtMillis: Long)

    // Held across the request on purpose: a page opened twice waits for the answer instead of asking
    // again, and leaving a page cancels its request, which lets the next one through.
    private val mutex = Mutex()
    private val entries = ArrayDeque<Entry>()

    suspend fun path(from: CatchPoint, to: CatchPoint): WalkingPath? = mutex.withLock {
        val now = nowMillis()
        entries.removeAll { it.expiresAtMillis <= now }
        entries.firstOrNull {
            it.to == to && haversineMeters(it.from.latitude, it.from.longitude, from.latitude, from.longitude) <= REUSE_METERS
        }?.let { return it.path }
        if (now < HuntRoutingGate.blockedUntilMillis) return null
        val path = fetch(from, to) ?: return null
        entries.addLast(Entry(from, to, path, now + TTL_MILLIS))
        if (entries.size > MAX_ENTRIES) entries.removeFirst()
        path
    }

    private suspend fun fetch(from: CatchPoint, to: CatchPoint): WalkingPath? {
        val points = listOf(
            RouteMatrixPoint("from", from.latitude, from.longitude),
            RouteMatrixPoint("to", to.latitude, to.longitude)
        )
        return try {
            val response = service.path(RouteMatrixRequest.pedestrian(points)).catchBody()
            val line = parseHuntPath(response, points)?.values?.singleOrNull() ?: return null
            val leg = response.legs.single()
            WalkingPath(line, WalkingRouteInfo(leg.distanceMeters.roundToInt(), ceil(leg.durationSeconds).toLong()))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (busy: CatchApiException) {
            if (busy.retryAtMillis > 0) HuntRoutingGate.blockUntil(busy.retryAtMillis)
            null
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val TTL_MILLIS = 5 * 60_000L
        private const val MAX_ENTRIES = 20

        /** A walk is still the same one until the trainer has moved this far. */
        const val REUSE_METERS = 75.0

        private val shared by lazy { WalkingPathRepository(PokemonAlertsApi.catchRoutesService) }

        fun getInstance(): WalkingPathRepository = shared
    }
}
