package com.example.pokemonalertsv2.nests

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.RectF
import android.view.View
import android.widget.FrameLayout
import androidx.core.view.isVisible
import com.example.pokemonalertsv2.data.insights.SpawnNest
import com.example.pokemonalertsv2.ui.alerts.MapLibreInitializer
import com.example.pokemonalertsv2.ui.alerts.emptyMapColor
import com.example.pokemonalertsv2.ui.alerts.openStreetMapStyleJson
import com.example.pokemonalertsv2.ui.alerts.themedMapView
import com.example.pokemonalertsv2.ui.components.spriteMarker
import com.example.pokemonalertsv2.ui.motion.AppMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconSize
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.symbolZOrder
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal data class NestMapLook(val dark: Boolean, val accent: Int, val surface: Int, val onSurface: Int)

/** What the map shows. [frame] names what the camera should fit; it moves only when that changes. */
internal data class NestMapContent(
    val nests: List<SpawnNest>,
    val selectedId: String?,
    /** Looking around among all nests, rather than at one nest or one species. */
    val browsing: Boolean,
    /** Spawnpoints as latitude, longitude and count. */
    val points: List<List<Double>>,
    val frame: String,
    val frameOn: List<List<Double>>
)

/** Nests as circles with their Pokémon, and spawnpoints as dots that grow with their count. */
@SuppressLint("ViewConstructor")
internal class NestMapView(context: Context, private val scope: CoroutineScope, private val look: NestMapLook) : FrameLayout(context) {
    var onNest: (String?) -> Unit = {}

    private var view: MapView? = null
    private var map: MapLibreMap? = null
    private var style: Style? = null
    private var content: NestMapContent? = null
    private var framed: String? = null
    private var browsed: String? = null
    private var pictures: Job? = null
    private val drawn = mutableSetOf<String>()
    /** Hides the map until its tiles are drawn. */
    private val cover = View(context).apply { setBackgroundColor(emptyMapColor(look.dark)) }
    private var opened = false
    private var started = false
    private val density = resources.displayMetrics.density

    init {
        if (MapLibreInitializer.ensureInitialized(context)) {
            view = themedMapView(context, look.dark).also { mv ->
                addView(mv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                addView(cover, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                mv.onCreate(null)
                mv.addOnDidFinishRenderingMapListener { fully -> if (fully) uncover() }
                mv.getMapAsync { m ->
                    map = m
                    m.uiSettings.isRotateGesturesEnabled = false
                    m.uiSettings.isTiltGesturesEnabled = false
                    m.addOnMapClickListener { at -> onNest(nestAt(m, at)); true }
                    openOnNests()
                    // No nests to show, or they could not be loaded: the plain map, then.
                    postDelayed(::open, NEST_WAIT_MILLIS)
                }
            }
        }
    }

    /** Loads the tiles once the camera is on the nests, so the whole world never shows first. */
    private fun openOnNests() {
        val shown = content ?: return
        if (opened || map == null || shown.frameOn.isEmpty()) return
        frame(shown)
        post(::open)
    }

    private fun open() {
        val map = map ?: return
        if (opened) return
        opened = true
        map.setStyle(Style.Builder().fromJson(openStreetMapStyleJson(look.dark))) { loaded ->
            addLayers(loaded)
            style = loaded
            render()
            // Without a connection the tiles never finish; the nests still show.
            postDelayed(::uncover, TILE_WAIT_MILLIS)
        }
    }

    private fun uncover() {
        if (cover.isVisible) cover.animate().alpha(0f).setDuration(AppMotion.Standard.toLong()).withEndAction { cover.isVisible = false }
    }

    val unavailable: Boolean get() = view == null

    fun show(next: NestMapContent) {
        if (next == content) return
        content = next
        openOnNests()
        render()
    }

    private fun addLayers(style: Style) {
        listOf(CIRCLES, DOTS, PICTURES).forEach { style.addSource(GeoJsonSource(it)) }
        style.addLayer(FillLayer("nest-fill", CIRCLES).withProperties(fillColor(look.accent), fillOpacity(0.14f)))
        style.addLayer(LineLayer("nest-line", CIRCLES).withProperties(lineColor(look.accent), lineWidth(1.5f)))
        style.addLayer(CircleLayer("nest-dots", DOTS).withProperties(
            circleColor(look.accent),
            circleOpacity(Expression.get("opacity")),
            circleRadius(Expression.interpolate(Expression.linear(), Expression.zoom(),
                Expression.stop(10, Expression.product(Expression.literal(0.45f), Expression.get("size"))),
                Expression.stop(15, Expression.get("size")))),
            circleStrokeColor(look.surface),
            circleStrokeWidth(Expression.interpolate(Expression.linear(), Expression.zoom(), Expression.stop(11, 0f), Expression.stop(14, 1.2f)))))
        style.addLayer(SymbolLayer(PICTURE_LAYER, PICTURES).withProperties(
            iconImage(Expression.get("icon")),
            // Smaller from afar, where a town's nests lie close together.
            iconSize(Expression.interpolate(Expression.linear(), Expression.zoom(),
                Expression.stop(10.5, pictureSize(0.62f)), Expression.stop(14, pictureSize(1f)))),
            symbolZOrder(Property.SYMBOL_Z_ORDER_SOURCE),
            iconAllowOverlap(true), iconIgnorePlacement(true)))
    }

    private fun pictureSize(size: Float) =
        Expression.switchCase(Expression.get("selected"), Expression.literal(size * 1.25f), Expression.literal(size))

    private fun render() {
        val style = style ?: return
        val shown = content ?: return
        source(style, CIRCLES)?.setGeoJson(FeatureCollection.fromFeatures(shown.nests.map { Feature.fromGeometry(circle(it)) }))
        val most = shown.points.maxOfOrNull { it[2] } ?: 1.0
        source(style, DOTS)?.setGeoJson(FeatureCollection.fromFeatures(shown.points.map { (latitude, longitude, count) ->
            // Single spawns stay faint, so a nest stands out from the many places a species shows up once.
            val weight = sqrt(count / most)
            Feature.fromGeometry(Point.fromLngLat(longitude, latitude)).apply {
                addNumberProperty("size", 2.5 + 5.5 * weight)
                addNumberProperty("opacity", 0.25 + 0.65 * weight)
            }
        }))
        pictures?.cancel()
        pictures = scope.launch { renderPictures(style, shown) }
        frame(shown)
    }

    private suspend fun renderPictures(style: Style, shown: NestMapContent) {
        val size = (44 * density).toInt()
        val missing = shown.nests.distinctBy { it.pokemonId }.filter { icon(it) !in drawn }
        missing.map { nest ->
            scope.async { icon(nest) to spriteMarker(context, nest.thumbnailUrl, nest.name, size, look.surface, look.accent, look.onSurface) }
        }.awaitAll().forEach { (id, bitmap) ->
            if (!style.isFullyLoaded) return
            style.addImage(id, bitmap)
            drawn += id
        }
        if (!style.isFullyLoaded) return
        // The strongest nest and the picked one lie on top where pictures overlap.
        val order = shown.nests.sortedWith(compareBy({ it.id == shown.selectedId }, { it.share }))
        source(style, PICTURES)?.setGeoJson(FeatureCollection.fromFeatures(order.map { nest ->
            Feature.fromGeometry(Point.fromLngLat(nest.longitude, nest.latitude)).apply {
                addStringProperty("id", nest.id)
                addStringProperty("icon", icon(nest))
                addBooleanProperty("selected", nest.id == shown.selectedId)
            }
        }))
    }

    private fun frame(shown: NestMapContent) {
        if (shown.frame == framed || shown.frameOn.isEmpty()) return
        // Closing a nest leaves the map where it is, to go on looking around from there.
        val back = shown.frame == browsed
        framed = shown.frame
        if (shown.browsing) { browsed = shown.frame; if (back) return }
        val at = shown.frameOn.map { LatLng(it[0], it[1]) }
        post {
            val map = map ?: return@post
            runCatching {
                val update = if (at.distinct().size < 2) CameraUpdateFactory.newLatLngZoom(at.first(), 15.0)
                else CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(at).build(),
                    (36 * density).toInt(), (124 * density).toInt(), (36 * density).toInt(), (36 * density).toInt())
                if (browsed == framed) map.moveCamera(update) else map.animateCamera(update, 500)
            }
        }
    }

    private fun nestAt(map: MapLibreMap, at: LatLng): String? {
        val p = map.projection.toScreenLocation(at)
        val reach = 12 * density
        return map.queryRenderedFeatures(RectF(p.x - reach, p.y - reach, p.x + reach, p.y + reach), PICTURE_LAYER)
            .firstOrNull()?.getStringProperty("id")
    }

    private fun circle(nest: SpawnNest): Polygon {
        val dLat = nest.radiusMeters / 111_320.0
        val dLng = dLat / cos(nest.latitude * PI / 180)
        return Polygon.fromLngLats(listOf((0..48).map { step ->
            val angle = 2 * PI * step / 48
            Point.fromLngLat(nest.longitude + dLng * cos(angle), nest.latitude + dLat * sin(angle))
        }))
    }

    private fun icon(nest: SpawnNest) = "nest-${nest.pokemonId}"
    private fun source(style: Style, id: String) = style.getSourceAs<GeoJsonSource>(id)

    private fun start() { if (!started) { view?.onStart(); view?.onResume(); started = true } }
    private fun stop() { if (started) { view?.onPause(); view?.onStop(); started = false } }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); start() }
    override fun onDetachedFromWindow() { stop(); super.onDetachedFromWindow() }
    fun destroy() { pictures?.cancel(); stop(); view?.onDestroy(); view = null; map = null; style = null }

    private companion object {
        const val TILE_WAIT_MILLIS = 1_500L
        const val NEST_WAIT_MILLIS = 8_000L
        const val CIRCLES = "nest-circles"
        const val DOTS = "nest-spawnpoints"
        const val PICTURES = "nest-pictures"
        const val PICTURE_LAYER = "nest-picture"
    }
}
