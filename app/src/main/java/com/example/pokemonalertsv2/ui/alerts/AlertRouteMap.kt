package com.example.pokemonalertsv2.ui.alerts

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.pokemonalertsv2.R
import com.example.pokemonalertsv2.data.PokemonAlert
import com.example.pokemonalertsv2.ui.components.rememberReducedMotion
import com.example.pokemonalertsv2.ui.motion.FadeBetween
import com.example.pokemonalertsv2.ui.theme.LocalAppDarkTheme
import com.example.pokemonalertsv2.util.MapFallbackImageGenerator
import com.example.pokemonalertsv2.util.validAlertCoordinates
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

/** The map section on show: everything on it is placed by [offsetOf], so it cannot drift apart. */
internal data class RouteMapFrame(val latitude: Double, val longitude: Double, val zoom: Int) {
    /** Tile pixels right of and below the centre. */
    fun offsetOf(latitude: Double, longitude: Double): Offset {
        val size = worldSize(zoom)
        return Offset(
            ((mercatorX(longitude) - mercatorX(this.longitude)) * size).toFloat(),
            ((mercatorY(latitude) - mercatorY(this.latitude)) * size).toFloat()
        )
    }

    fun shows(area: RouteMapArea, width: Float, height: Float): Boolean =
        listOf(offsetOf(area.north, area.west), offsetOf(area.south, area.east)).all { abs(it.x) <= width / 2 + 1 && abs(it.y) <= height / 2 + 1 }
}

/** Everything the map has to show: the alert, the trainer and every bend of the way between them. */
internal data class RouteMapArea(val north: Double, val west: Double, val south: Double, val east: Double) {
    companion object {
        fun around(points: List<AlertMapCoordinates>) = RouteMapArea(
            north = points.maxOf { it.latitude }, west = points.minOf { it.longitude },
            south = points.minOf { it.latitude }, east = points.maxOf { it.longitude }
        )
    }
}

/** The closest frame, centred on [area], whose [width] by [height] tile pixels show all of it. */
internal fun routeMapFrame(area: RouteMapArea, width: Float, height: Float): RouteMapFrame {
    if (area.north == area.south && area.west == area.east) return RouteMapFrame(area.north, area.west, ALONE_ZOOM)
    val x = listOf(mercatorX(area.west), mercatorX(area.east))
    val y = listOf(mercatorY(area.north), mercatorY(area.south))
    val zoom = (MAX_ZOOM downTo MIN_ZOOM).firstOrNull {
        abs(x[0] - x[1]) * worldSize(it) <= width && abs(y[0] - y[1]) * worldSize(it) <= height
    } ?: MIN_ZOOM
    return RouteMapFrame(Math.toDegrees(atan(sinh(PI * (1 - y.sum())))), x.sum() * 180 - 180, zoom)
}

private const val ALONE_ZOOM = 17
private const val MAX_ZOOM = 18
private const val MIN_ZOOM = 11

private fun worldSize(zoom: Int): Double = 256.0 * (1 shl zoom)
private fun mercatorX(longitude: Double): Double = (longitude + 180) / 360
private fun mercatorY(latitude: Double): Double {
    val radians = Math.toRadians(latitude)
    return (1 - ln(tan(radians) + 1 / cos(radians)) / PI) / 2
}

/** How large one tile pixel is drawn: street names stay readable without filling the map. */
private val TILE_PIXEL = 0.62.dp
private val PIN_SIZE = 72.dp

/** What the two ends keep free around them: half the pin and a little air. */
private val END_MARGIN = 48.dp
private val USER_BLUE = Color(0xFF1A73E8)

/**
 * The alert on the map with the way there. The panel covers the lower [coveredBelow] and the buttons
 * the upper [coveredAbove]; the way sits in the middle of what is left. The map picture
 * reaches past both, so a panel that grows or shrinks only moves it.
 */
@Composable
internal fun AlertRouteMap(
    alert: PokemonAlert,
    walk: AlertWalk,
    picture: HeroPicture,
    coveredAbove: Dp,
    coveredBelow: Dp,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val target = alert.mapCoordinatesOrNull() ?: return
    val dark = LocalAppDarkTheme.current
    BoxWithConstraints(
        modifier
            .clipToBounds()
            .background(Color(if (dark) 0xFF20252E else 0xFFE8EAED))
            .clickable(onClickLabel = stringResource(R.string.alert_image), onClick = onExpand)
            .testTag("alert_route_map")
    ) {
        if (!walk.mapReady) return@BoxWithConstraints
        val density = LocalDensity.current
        val tile = with(density) { TILE_PIXEL.toPx() }
        val top = with(density) { coveredAbove.toPx() }
        val free = constraints.maxHeight - top - with(density) { coveredBelow.toPx() }
        val margins = with(density) { END_MARGIN.toPx() * 2 }
        val area = remember(target, walk.from, walk.line) {
            RouteMapArea.around(listOfNotNull(target, walk.from) + walk.line.map { AlertMapCoordinates(it.latitude, it.longitude) })
        }
        val width = (constraints.maxWidth - margins) / tile
        // A tall panel leaves little room; then the ends may come closer to its edge.
        val height = (free - margins).coerceAtLeast(margins) / tile
        // Framed anew only when something no longer fits, such as under a panel that grew.
        val kept = remember(target) { mutableStateOf<RouteMapFrame?>(null) }
        val frame = kept.value?.takeIf { it.shows(area, width, height) } ?: routeMapFrame(area, width, height)
        SideEffect { kept.value = frame }

        val pin = frame.offsetOf(target.latitude, target.longitude) * tile
        val planeWidth = constraints.maxWidth
        val planeHeight = maxOf(LocalWindowInfo.current.containerSize.height, constraints.maxHeight) + top.roundToInt()
        Box(
            Modifier.layout { measurable, outer ->
                val plane = measurable.measure(Constraints.fixed(planeWidth, planeHeight))
                layout(outer.maxWidth, outer.maxHeight) { plane.place(0, (top + free / 2 - planeHeight / 2f).roundToInt()) }
            }
        ) {
            MapPicture(frame, (planeWidth / tile).roundToInt(), (planeHeight / tile).roundToInt(), dark)
            if (walk.from != null) WalkOnMap(walk, walk.from, target, frame, tile)
            PokemonPin(
                picture,
                ring = Color(resolveAlertVisualStyle(alert).category.accentArgb),
                modifier = Modifier.align(Alignment.Center).offset { IntOffset(pin.x.roundToInt(), pin.y.roundToInt()) }
            )
        }
        Text(
            text = stringResource(R.string.alerts_openstreetmap_contributors),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            // In the corner the pin is not near.
            modifier = Modifier
                .align(if (pin.x > 0) Alignment.BottomStart else Alignment.BottomEnd)
                .padding(start = 8.dp, end = 8.dp, bottom = coveredBelow + 6.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), MaterialTheme.shapes.extraSmall)
                .padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}

/** The streets under everything; a plain ground until they have loaded, and offline. */
@Composable
private fun MapPicture(frame: RouteMapFrame, width: Int, height: Int, dark: Boolean) {
    val context = LocalContext.current
    // Kept with its frame: a picture of another one would put the pins on the wrong streets.
    val loaded by produceState<Pair<RouteMapFrame, Bitmap>?>(null, frame, width, height, dark) {
        // A lost connection is worth a second look while the page is open.
        repeat(MAP_TRIES) { attempt ->
            if (attempt > 0) delay(MAP_RETRY_MILLIS)
            val bitmap = MapFallbackImageGenerator.generate(
                context = context,
                latitude = frame.latitude,
                longitude = frame.longitude,
                thumbnailUrl = null,
                outputWidth = width,
                outputHeight = height,
                zoom = frame.zoom,
                drawCenterMarker = false,
                drawAttribution = false,
                dark = dark
            )
            if (bitmap != null) {
                value = frame to bitmap
                return@produceState
            }
        }
    }
    FadeBetween(loaded?.takeIf { it.first == frame }?.second, view = { it == null }, modifier = Modifier.fillMaxSize()) { bitmap ->
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize())
        }
    }
}

/** The trainer's dot and, once it is known, the way running from there to the alert. */
@Composable
private fun WalkOnMap(walk: AlertWalk, from: AlertMapCoordinates, target: AlertMapCoordinates, frame: RouteMapFrame, tile: Float) {
    val reducedMotion = rememberReducedMotion()
    val drawn = remember(walk.line) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(drawn) { if (walk.line.isNotEmpty()) drawn.animateTo(1f, tween(LINE_MILLIS, easing = FastOutSlowInEasing)) }
    val line = MaterialTheme.colorScheme.primary
    val casing = MaterialTheme.colorScheme.surface
    val measure = remember(walk.line, frame, tile) {
        if (walk.line.isEmpty()) return@remember null
        val path = Path()
        val points = listOf(from) + walk.line.map { AlertMapCoordinates(it.latitude, it.longitude) } + target
        points.map { frame.offsetOf(it.latitude, it.longitude) * tile }
            .forEachIndexed { index, point -> if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y) }
        PathMeasure().apply { setPath(path, forceClosed = false) }
    }
    Canvas(Modifier.fillMaxSize()) {
        val middle = Offset(size.width / 2, size.height / 2)
        if (measure != null && drawn.value > 0f) {
            val part = Path()
            measure.getSegment(0f, measure.length * drawn.value, part)
            part.translate(middle)
            drawPath(part, casing, style = Stroke(10.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(part, line, style = Stroke(5.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val dot = middle + frame.offsetOf(from.latitude, from.longitude) * tile
        drawCircle(Color.Black.copy(alpha = 0.18f), 13.dp.toPx(), dot)
        drawCircle(Color.White, 12.dp.toPx(), dot)
        drawCircle(USER_BLUE, 8.dp.toPx(), dot)
    }
}

private const val LINE_MILLIS = 520
private const val MAP_TRIES = 3
private const val MAP_RETRY_MILLIS = 4_000L

/** The Pokémon in a white pin ringed in its alert's colour. */
@Composable
private fun PokemonPin(picture: HeroPicture, ring: Color, modifier: Modifier) {
    Box(
        modifier
            .size(PIN_SIZE)
            .shadow(4.dp, CircleShape)
            .background(Color.White, CircleShape)
            .border(4.dp, ring, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        HeroSprite(picture)
    }
}
