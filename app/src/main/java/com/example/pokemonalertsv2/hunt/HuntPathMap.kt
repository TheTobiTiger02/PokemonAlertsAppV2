package com.example.pokemonalertsv2.hunt

import android.annotation.SuppressLint
import android.content.Context
import android.widget.FrameLayout
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.example.pokemonalertsv2.catchroutes.CatchPoint
import com.example.pokemonalertsv2.ui.alerts.MapLibreInitializer
import com.example.pokemonalertsv2.ui.alerts.openStreetMapStyleJson
import com.example.pokemonalertsv2.ui.alerts.themedMapView
import com.example.pokemonalertsv2.ui.components.spriteMarker
import com.example.pokemonalertsv2.ui.theme.HundoPink
import com.example.pokemonalertsv2.ui.theme.ShinyGold
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * A finished hunt on the map: the walked line, where it started and ended, and each catch's
 * picture where it was caught. Only shown in a hunt's summary, so its tiles are fetched once when
 * it is opened (and then come from MapLibre's cache), never for the history list.
 */
@Composable
internal fun HuntPathMap(track: List<CatchPoint>, catches: List<HuntCatch>, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val look = HuntMapLook(
        dark = colors.background.luminance() < 0.5f,
        line = colors.primary.toArgb(),
        surface = colors.surface.toArgb(),
        onSurface = colors.onSurface.toArgb()
    )
    val scope = rememberCoroutineScope()
    AndroidView(
        factory = { context -> HuntPathMapView(context, scope).also { it.show(track, catches, look) } },
        onRelease = { it.destroy() },
        modifier = modifier
    )
}

internal data class HuntMapLook(val dark: Boolean, val line: Int, val surface: Int, val onSurface: Int)

@SuppressLint("ViewConstructor")
internal class HuntPathMapView(context: Context, private val scope: CoroutineScope) : FrameLayout(context) {
    private var view: MapView? = null
    private var started = false
    private val density = resources.displayMetrics.density

    fun show(track: List<CatchPoint>, catches: List<HuntCatch>, look: HuntMapLook) {
        if (!MapLibreInitializer.ensureInitialized(context)) return
        val caught = catches.filter { it.point != null }
        val all = track + caught.mapNotNull { it.point }
        val first = all.firstOrNull() ?: return
        view = themedMapView(context, look.dark).also { mv ->
            addView(mv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            mv.onCreate(null)
            mv.getMapAsync { map ->
                map.uiSettings.isRotateGesturesEnabled = false
                map.uiSettings.isTiltGesturesEnabled = false
                map.cameraPosition = CameraPosition.Builder().target(LatLng(first.latitude, first.longitude)).zoom(15.0).build()
                map.setStyle(Style.Builder().fromJson(openStreetMapStyleJson(look.dark))) { style ->
                    if (track.size >= 2) {
                        style.addSource(GeoJsonSource("hunt-track", FeatureCollection.fromFeatures(listOf(
                            Feature.fromGeometry(LineString.fromLngLats(track.map(::point)))))))
                        style.addLayer(LineLayer("hunt-track-casing", "hunt-track").withProperties(
                            lineColor(look.surface), lineWidth(8f), lineOpacity(0.9f),
                            lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                        style.addLayer(LineLayer("hunt-track-line", "hunt-track").withProperties(
                            lineColor(look.line), lineWidth(4.5f),
                            lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
                        style.addSource(GeoJsonSource("hunt-ends", FeatureCollection.fromFeatures(listOf(
                            Feature.fromGeometry(point(track.first())), Feature.fromGeometry(point(track.last()))))))
                        style.addLayer(CircleLayer("hunt-ends-dot", "hunt-ends").withProperties(
                            circleColor(look.line), circleRadius(5f), circleStrokeColor(look.surface), circleStrokeWidth(2f)))
                    }
                    if (caught.isNotEmpty()) scope.launch { addCatches(style, caught, look) }
                }
                val coords = all.map { LatLng(it.latitude, it.longitude) }.distinct()
                if (coords.size > 1) {
                    post {
                        runCatching {
                            map.moveCamera(CameraUpdateFactory.newLatLngBounds(
                                LatLngBounds.Builder().includes(coords).build(), (44 * density).toInt()))
                        }
                    }
                }
            }
        }
        if (isAttachedToWindow) start()
    }

    private suspend fun addCatches(style: Style, caught: List<HuntCatch>, look: HuntMapLook) {
        val size = (44 * density).toInt()
        val pictures = caught.map { catch ->
            val ring = when {
                catch.shiny -> ShinyGold.toArgb()
                catch.isHundo -> HundoPink.toArgb()
                else -> look.surface
            }
            spriteMarker(context, catch.imageUrl, catch.name, size, look.surface, ring, look.onSurface)
        }
        if (!style.isFullyLoaded) return
        val features = caught.mapIndexedNotNull { index, catch ->
            style.addImage("catch-$index", pictures[index])
            catch.point?.let { Feature.fromGeometry(point(it)).apply { addStringProperty("icon", "catch-$index") } }
        }
        style.addSource(GeoJsonSource("hunt-catches", FeatureCollection.fromFeatures(features)))
        style.addLayer(SymbolLayer("hunt-catches-pictures", "hunt-catches").withProperties(
            iconImage("{icon}"), iconAllowOverlap(true), iconIgnorePlacement(true)))
    }

    private fun start() { if (!started) { view?.onStart(); view?.onResume(); started = true } }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); start() }
    override fun onDetachedFromWindow() { if (started) { view?.onPause(); view?.onStop(); started = false }; super.onDetachedFromWindow() }
    fun destroy() { if (started) { view?.onPause(); view?.onStop(); started = false }; view?.onDestroy(); view = null }

    private fun point(p: CatchPoint) = Point.fromLngLat(p.longitude, p.latitude)
}
