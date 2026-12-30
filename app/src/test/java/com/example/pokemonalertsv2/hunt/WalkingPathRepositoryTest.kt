package com.example.pokemonalertsv2.hunt

import com.example.pokemonalertsv2.catchroutes.CatchPathGeometry
import com.example.pokemonalertsv2.catchroutes.CatchPathLeg
import com.example.pokemonalertsv2.catchroutes.CatchPathResponse
import com.example.pokemonalertsv2.catchroutes.CatchPoint
import com.example.pokemonalertsv2.catchroutes.CatchRoutesService
import com.example.pokemonalertsv2.catchroutes.CatchSnappedPoint
import com.example.pokemonalertsv2.data.RouteMatrixRequest
import com.example.pokemonalertsv2.data.RouteMatrixResponse
import com.example.pokemonalertsv2.util.WalkingRouteInfo
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class WalkingPathRepositoryTest {
    private val home = CatchPoint(49.8700, 8.6500)
    private val stop = CatchPoint(49.8760, 8.6560)
    private var clock = 0L
    private var calls = 0
    private var answer: suspend (RouteMatrixRequest) -> Response<CatchPathResponse> = { ok(it) }

    private val repository = WalkingPathRepository(object : CatchRoutesService {
        override suspend fun path(request: RouteMatrixRequest): Response<CatchPathResponse> {
            calls++
            return answer(request)
        }
        override suspend fun windows(query: Map<String, String>): Response<JsonObject> = error("unused")
        override suspend fun catalogue(query: Map<String, String>, etag: String?): Response<JsonObject> = error("unused")
        override suspend fun matrix(request: RouteMatrixRequest): Response<RouteMatrixResponse> = error("unused")
        override suspend fun spawnpoint(id: String): Response<JsonObject> = error("unused")
    }, nowMillis = { clock })

    private fun ok(request: RouteMatrixRequest, status: String = "ok"): Response<CatchPathResponse> {
        val (from, to) = request.points
        return Response.success(CatchPathResponse(
            status = status, provider = "test", calculatedAt = "2026-12-30T10:00:00Z",
            snappedPoints = request.points.map { CatchSnappedPoint(it.id, it.latitude, it.longitude) },
            legs = listOf(CatchPathLeg(from.id, to.id, 980.4, 720.2, CatchPathGeometry("LineString",
                listOf(listOf(from.longitude, from.latitude), listOf(8.6530, 49.8720), listOf(to.longitude, to.latitude)))))
        ))
    }

    @Before fun openGate() = HuntRoutingGate.clear()
    @After fun closeGate() = HuntRoutingGate.clear()

    @Test
    fun givesTheStreetsWithTheirLengthAndTime() = runTest {
        val path = repository.path(home, stop)!!
        assertEquals(listOf(home, CatchPoint(49.8720, 8.6530), stop), path.points)
        assertEquals(WalkingRouteInfo(980, 721), path.route)
    }

    @Test
    fun asksAgainOnlyAfterMovingOrAFewMinutes() = runTest {
        repository.path(home, stop)
        repository.path(CatchPoint(49.8703, 8.6500), stop) // about 33 m away
        assertEquals(1, calls)
        repository.path(CatchPoint(49.8720, 8.6500), stop) // about 220 m away
        assertEquals(2, calls)
        clock += 5 * 60_000L
        repository.path(home, stop)
        assertEquals(3, calls)
    }

    @Test
    fun aPageOpenedTwiceAsksOnce() = runTest {
        answer = { delay(500); ok(it) }
        val first = async { repository.path(home, stop) }
        val second = async { repository.path(home, stop) }
        assertEquals(first.await(), second.await())
        assertEquals(1, calls)
    }

    @Test
    fun hasNoPathOfflineOrWhereNobodyCanWalk() = runTest {
        answer = { throw IOException("offline") }
        assertNull(repository.path(home, stop))
        answer = { ok(it, status = "unreachable") }
        assertNull(repository.path(home, stop))
        answer = { ok(it) }
        assertTrue(repository.path(home, stop) != null)
    }

    @Test
    fun aBusyServerIsLeftAloneByEveryoneUntilItSaysSo() = runTest {
        clock = System.currentTimeMillis()
        answer = {
            Response.error("".toResponseBody(), okhttp3.Response.Builder().code(429).message("Too Many Requests")
                .protocol(Protocol.HTTP_1_1).request(Request.Builder().url("https://example.test/").build())
                .header("Retry-After", "120").build())
        }
        assertNull(repository.path(home, stop))
        assertTrue(HuntRoutingGate.blockedUntilMillis > clock)
        answer = { ok(it) }
        assertNull(repository.path(home, stop))
        assertEquals(1, calls)
        clock += 121_000
        assertTrue(repository.path(home, stop) != null)
    }
}
