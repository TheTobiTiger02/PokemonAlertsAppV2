package com.example.pokemonalertsv2.ui.alerts

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.core.graphics.drawable.toBitmap
import coil.request.ImageRequest
import com.example.pokemonalertsv2.PokemonAlertsApplication
import com.example.pokemonalertsv2.data.PokemonAlert
import com.example.pokemonalertsv2.ui.motion.AppMotion
import com.example.pokemonalertsv2.ui.motion.appFadeIn
import com.example.pokemonalertsv2.ui.motion.appFadeOut
import com.example.pokemonalertsv2.util.MapFallbackImageGenerator
import com.example.pokemonalertsv2.util.validAlertCoordinates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

/** Longest side of the Pokémon on the detail map. */
private val HERO_SPRITE = 50.dp
private const val PLACE_PATIENCE_MILLIS = 1_500L

/**
 * A Pokémon on its way from a row of the alert list to its place on the detail map.
 *
 * List and detail are separate activities, which Compose's shared elements cannot cross. Both fill
 * the same window, so the row leaves its picture and where that is, and the detail page, fading in
 * over the list, draws it there first and then moves it.
 */
internal class AlertPictureTravel private constructor(
    private val alertId: String,
    val sprite: ImageBitmap,
    /** In window pixels. */
    val from: Rect
) {
    private val leftAt = SystemClock.uptimeMillis()

    companion object {
        private const val MAX_AGE_MILLIS = 2_000L
        private var pending: AlertPictureTravel? = null

        fun leave(alert: PokemonAlert, picture: RowPicture) {
            pending = null
            // An alert without a place has no map for the Pokémon to stand on.
            if (validAlertCoordinates(alert) == null) return
            val place = picture.place?.takeIf { it.isAttached } ?: return
            val drawn = picture.drawable?.toBitmap() ?: return
            val (sprite, crop) = trimmed(drawn) ?: return
            val scale = min(place.size.width / drawn.width.toFloat(), place.size.height / drawn.height.toFloat())
            val corner = place.positionInWindow() + Offset(
                (place.size.width - drawn.width * scale) / 2 + crop.left * scale,
                (place.size.height - drawn.height * scale) / 2 + crop.top * scale
            )
            pending = AlertPictureTravel(
                alert.uniqueId,
                sprite,
                Rect(corner.x, corner.y, corner.x + crop.width() * scale, corner.y + crop.height() * scale)
            )
        }

        /** The picture that just left for [alert], once. */
        fun arrive(alert: PokemonAlert): AlertPictureTravel? = pending.also { pending = null }
            ?.takeIf { it.alertId == alert.uniqueId && SystemClock.uptimeMillis() - it.leftAt < MAX_AGE_MILLIS }
    }
}

/** What a list row shows for its alert and where. Plain fields: nothing redraws when they change. */
internal class RowPicture {
    var drawable: Drawable? = null
    var place: LayoutCoordinates? = null
}

/** The Pokémon on the detail map: its picture, where it stands, and how it got there. */
@Stable
internal class HeroPicture(travel: AlertPictureTravel?) {
    var sprite by mutableStateOf(travel?.sprite)
    var missing by mutableStateOf(false)
    var place by mutableStateOf<Rect?>(null)
    var travel by mutableStateOf(travel)
    val travelled = travel != null
}

@Composable
internal fun rememberHeroPicture(alert: PokemonAlert, travel: AlertPictureTravel?): HeroPicture {
    val context = LocalContext.current
    val picture = remember(alert.uniqueId) { HeroPicture(travel) }
    LaunchedEffect(picture, alert.thumbnailUrl) {
        alert.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { loadTrimmed(context, it) }?.let { picture.sprite = it }
        picture.missing = picture.sprite == null
    }
    return picture
}

/** The Pokémon in its pin on the map, or a dot where its picture is missing. */
@Composable
internal fun HeroSprite(picture: HeroPicture) {
    Box(
        Modifier.size(HERO_SPRITE)
            .onGloballyPositioned { picture.place = Rect(it.positionInWindow(), it.size.toSize()) },
        contentAlignment = Alignment.Center
    ) {
        val sprite = picture.sprite
        when {
            // Still on its way: [TravellingSprite] draws it.
            picture.travel != null -> Unit
            picture.travelled && sprite != null -> Image(sprite, contentDescription = null, modifier = Modifier.fillMaxSize())
            picture.missing -> Box(Modifier.size(12.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            else -> AnimatedVisibility(sprite != null, enter = appFadeIn(), exit = appFadeOut()) {
                sprite?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize()) }
            }
        }
    }
}

/** Fills the page and draws the Pokémon between its list row and the map, over everything else. */
@Composable
internal fun TravellingSprite(picture: HeroPicture) {
    val travel = picture.travel ?: return
    val progress = remember(travel) { Animatable(0f) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(travel) {
        // Its place is known once the map is framed; until then it stays where the list had it.
        withTimeoutOrNull(PLACE_PATIENCE_MILLIS) { snapshotFlow { picture.place }.filterNotNull().first() }
        // The first frames build the page; starting after them keeps the start of the way visible.
        repeat(2) { withFrameNanos { } }
        progress.animateTo(1f, tween(AppMotion.Emphasized, easing = FastOutSlowInEasing))
        picture.travel = null
    }
    Canvas(Modifier.fillMaxSize().onPlaced { origin = it.positionInWindow() }) {
        val sprite = picture.sprite ?: travel.sprite
        val box = lerp(travel.from, picture.place ?: travel.from, progress.value).translate(-origin)
        val scale = min(box.width / sprite.width, box.height / sprite.height)
        val size = IntSize((sprite.width * scale).roundToInt(), (sprite.height * scale).roundToInt())
        drawImage(
            image = sprite,
            dstOffset = IntOffset((box.center.x - size.width / 2f).roundToInt(), (box.center.y - size.height / 2f).roundToInt()),
            dstSize = size,
            filterQuality = FilterQuality.Medium
        )
    }
}

/** [bitmap] without its see-through border, and the part that is left; null when nothing is. */
private fun trimmed(bitmap: Bitmap): Pair<ImageBitmap, android.graphics.Rect>? {
    val readable = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return null
    val crop = MapFallbackImageGenerator.visibleContentBounds(readable) ?: return null
    return Bitmap.createBitmap(readable, crop.left, crop.top, crop.width(), crop.height()).asImageBitmap() to crop
}

private suspend fun loadTrimmed(context: Context, url: String): ImageBitmap? {
    val request = ImageRequest.Builder(context).data(url).allowHardware(false).build()
    val drawable = PokemonAlertsApplication.imageLoader(context).execute(request).drawable ?: return null
    return withContext(Dispatchers.Default) { trimmed(drawable.toBitmap())?.first }
}
