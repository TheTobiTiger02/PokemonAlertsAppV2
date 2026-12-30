package com.example.pokemonalertsv2.ui.alerts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AlertRouteTest {
    private val luisenplatz = AlertMapCoordinates(49.8728, 8.6512)

    @Test
    fun theFrameShowsBothEndsAroundItsMiddle() {
        val home = AlertMapCoordinates(49.8800, 8.6440)
        val frame = routeMapFrame(RouteMapArea.around(listOf(luisenplatz, home)), width = 400f, height = 500f)
        val alert = frame.offsetOf(luisenplatz.latitude, luisenplatz.longitude)
        val user = frame.offsetOf(home.latitude, home.longitude)
        // The centre is halfway, so the two lie opposite each other.
        assertEquals(alert.x, -user.x, 0.5f)
        assertEquals(alert.y, -user.y, 0.5f)
        assertTrue(alert.x > 0 && alert.y > 0)
        assertTrue(abs(alert.x - user.x) <= 400f && abs(alert.y - user.y) <= 500f)
        // One step closer would not fit any more.
        val closer = frame.copy(zoom = frame.zoom + 1)
        val a = closer.offsetOf(luisenplatz.latitude, luisenplatz.longitude)
        val b = closer.offsetOf(home.latitude, home.longitude)
        assertTrue(abs(a.x - b.x) > 400f || abs(a.y - b.y) > 500f)
    }

    @Test
    fun aWayThatSwingsOutIsShownWhole() {
        val home = AlertMapCoordinates(49.8740, 8.6500)
        val bend = AlertMapCoordinates(49.8735, 8.6620)
        val ends = routeMapFrame(RouteMapArea.around(listOf(luisenplatz, home)), width = 400f, height = 500f)
        val way = RouteMapArea.around(listOf(luisenplatz, bend, home))
        assertFalse(ends.shows(way, 400f, 500f))
        val whole = routeMapFrame(way, width = 400f, height = 500f)
        assertTrue(whole.shows(way, 400f, 500f))
        assertTrue(whole.zoom < ends.zoom)
    }

    @Test
    fun anAlertAloneIsTheMiddle() {
        val frame = routeMapFrame(RouteMapArea.around(listOf(luisenplatz)), width = 400f, height = 500f)
        assertEquals(RouteMapFrame(luisenplatz.latitude, luisenplatz.longitude, 17), frame)
        assertEquals(0f, frame.offsetOf(luisenplatz.latitude, luisenplatz.longitude).x, 0.01f)
    }

    @Test
    fun aHundredMetresAreAHundredMetresOnTheMap() {
        // One tile pixel at zoom 17 is 1.194 m at the equator, times the cosine of the latitude.
        val offset = RouteMapFrame(49.8728, 8.6512, 17).offsetOf(49.8728 + 100 / 111_195.0, 8.6512)
        assertEquals(-100 / (1.194f * 0.6445f), offset.y, 1.5f)
    }

    @Test
    fun theBarSaysWhatIsLeftOnArrival() {
        val outlook = arrivalOutlook(walkSeconds = 13 * 60, remainingMillis = (36 * 60 + 52) * 1000L)
        assertFalse(outlook.late)
        assertEquals(23, outlook.minutes)
        assertEquals(780f / 2212f, outlook.walkShare, 0.001f)
    }

    @Test
    fun aWalkLongerThanTheTimeLeftIsLate() {
        val outlook = arrivalOutlook(walkSeconds = 20 * 60, remainingMillis = 15 * 60_000L - 1_000)
        assertTrue(outlook.late)
        assertEquals(6, outlook.minutes)
        assertEquals(0.75f, outlook.walkShare, 0.001f)
    }

    @Test
    fun bothPartsOfTheBarStayVisible() {
        assertEquals(0.03f, arrivalOutlook(walkSeconds = 60, remainingMillis = 12 * 3_600_000L).walkShare, 0f)
        assertEquals(0.97f, arrivalOutlook(walkSeconds = 600, remainingMillis = 600_000L).walkShare, 0f)
        assertEquals(0, arrivalOutlook(walkSeconds = 600, remainingMillis = 620_000L).minutes)
    }

    @Test
    fun noWalkIsShownForWhatIsOverOrOutOfReach() {
        assertTrue(isWorthTheWalk(900f, expired = false))
        assertFalse(isWorthTheWalk(900f, expired = true))
        assertFalse(isWorthTheWalk(8_000f, expired = false))
        assertFalse(isWorthTheWalk(null, expired = false))
    }
}
