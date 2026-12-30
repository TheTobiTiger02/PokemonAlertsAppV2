package com.example.pokemonalertsv2.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BulletSpan
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.scale
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import coil.size.Size
import com.example.pokemonalertsv2.PokemonAlertsApplication
import com.example.pokemonalertsv2.R
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

class EventsWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = EventsFactory(
        applicationContext,
        intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
    )
}

/** Event artwork cropped to a square, or null when it cannot be loaded. */
internal suspend fun loadWidgetArtwork(context: Context, url: String, sizeDp: Int): Bitmap? {
    val sizePx = (sizeDp * context.resources.displayMetrics.density).toInt()
    val request = ImageRequest.Builder(context).data(url).size(sizePx, sizePx).scale(Scale.FILL)
    return loadBitmap(context, request)?.let { ThumbnailUtils.extractThumbnail(it, sizePx, sizePx) }
}

/** A Pokémon picture without the wide empty border it comes with, so it fills its place. */
internal suspend fun loadWidgetPokemon(context: Context, url: String, sizeDp: Int): Bitmap? {
    val sizePx = (sizeDp * context.resources.displayMetrics.density).toInt()
    val full = loadBitmap(context, ImageRequest.Builder(context).data(url).size(Size.ORIGINAL)) ?: return null
    val pixels = IntArray(full.width * full.height).also { full.getPixels(it, 0, full.width, 0, 0, full.width, full.height) }
    var left = full.width
    var top = full.height
    var right = -1
    var bottom = -1
    pixels.forEachIndexed { index, color ->
        if (color ushr 24 > FAINT_ALPHA) {
            val column = index % full.width
            val line = index / full.width
            left = minOf(left, column)
            right = maxOf(right, column)
            top = minOf(top, line)
            bottom = maxOf(bottom, line)
        }
    }
    if (right < 0) return null
    val trimmed = Bitmap.createBitmap(full, left, top, right - left + 1, bottom - top + 1)
    val scale = minOf(1f, sizePx.toFloat() / maxOf(trimmed.width, trimmed.height))
    return trimmed.scale((trimmed.width * scale).toInt().coerceAtLeast(1), (trimmed.height * scale).toInt().coerceAtLeast(1))
}

private const val FAINT_ALPHA = 16

private suspend fun loadBitmap(context: Context, request: ImageRequest.Builder): Bitmap? {
    val result = PokemonAlertsApplication.imageLoader(context).execute(request.allowHardware(false).build())
    return (result as? SuccessResult)?.drawable?.toBitmap()
}

/** A list's rows with the pictures they need, ready to be turned into views. */
internal class EventsWidgetList(
    private val context: Context,
    val rows: List<EventsWidgetRow>,
    val images: Map<String, Bitmap>,
    private val palette: WidgetThemePalette?
) {
    fun views(row: EventsWidgetRow): RemoteViews = RemoteViews(context.packageName, R.layout.widget_event_item).apply {
        palette?.let(::applyEventItemWidgetPalette)
        setTextViewText(R.id.event_item_title, row.title)
        setTextViewText(R.id.event_item_when, row.time)
        setTextViewText(R.id.event_item_detail, detailText(row.details))
        setViewVisibility(R.id.event_item_detail, if (row.details.isEmpty()) View.GONE else View.VISIBLE)
        setImage(R.id.event_item_image, row.artwork?.let(images::get))
        setImage(R.id.event_item_pokemon, row.pictures.singleOrNull()?.let(images::get))
        val strip = row.pictures.takeIf { it.size > 1 }.orEmpty()
        setViewVisibility(R.id.event_item_strip, if (strip.isEmpty()) View.GONE else View.VISIBLE)
        STRIP_VIEWS.forEachIndexed { index, viewId -> setImage(viewId, strip.getOrNull(index)?.let(images::get)) }
        setOnClickFillInIntent(R.id.event_item_root, Intent().setData(EventsWidgetProvider.eventDeepLink(row.event.id)))
    }

    /** Several details get bullets, so a wrapped line does not read as the next one. */
    private fun detailText(details: List<String>): CharSequence {
        if (details.size < 2) return details.joinToString("")
        val gap = (6 * context.resources.displayMetrics.density).toInt()
        return SpannableStringBuilder().apply {
            details.forEachIndexed { index, line ->
                val start = length
                append(line)
                if (index < details.lastIndex) append("\n")
                setSpan(BulletSpan(gap), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }
}

private const val IMAGE_BUDGET_MILLIS = 4_000L
private const val IMAGE_DP = 44
private val STRIP_VIEWS = listOf(R.id.event_item_pic_1, R.id.event_item_pic_2, R.id.event_item_pic_3, R.id.event_item_pic_4)

/** One Pokémon stands for the event; several get a strip of their own next to the artwork. */
private val EventsWidgetRow.artwork: String? get() = event.image.takeIf { pokemon.size != 1 }
private val EventsWidgetRow.pictures: List<String> get() = pokemon.take(STRIP_VIEWS.size).mapNotNull { it.image }

/** The rows with their pictures; [known] ones are kept, the rest load within a bounded time. */
internal suspend fun loadEventsWidgetList(
    context: Context,
    rows: List<EventsWidgetRow>,
    palette: WidgetThemePalette?,
    known: Map<String, Bitmap> = emptyMap()
): EventsWidgetList {
    val artwork = rows.mapNotNull { it.artwork }.toSet()
    val wanted = artwork + rows.flatMap { it.pictures }
    val images = ConcurrentHashMap(known.filterKeys { it in wanted })
    withTimeoutOrNull(IMAGE_BUDGET_MILLIS) {
        wanted.filterNot(images::containsKey).map { url ->
            async {
                val image = if (url in artwork) loadWidgetArtwork(context, url, IMAGE_DP) else loadWidgetPokemon(context, url, IMAGE_DP)
                if (image != null) images[url] = image
            }
        }.awaitAll()
    }
    return EventsWidgetList(context, rows, images, palette)
}

/**
 * Lists the rows of the widget's selected tab before Android 12; later versions get them with the
 * widget itself. Runs on the widget host's binder thread, where blocking is expected.
 */
private class EventsFactory(
    private val context: Context,
    private val appWidgetId: Int
) : RemoteViewsService.RemoteViewsFactory {
    private var list = EventsWidgetList(context, emptyList(), emptyMap(), null)

    override fun onCreate() = Unit

    /** Reads the stored calendar only: the fetch happens in [EventsWidgetProvider]'s update, off this call. */
    override fun onDataSetChanged() {
        try {
            runBlocking {
                val content = loadEventsWidgetContent(context, appWidgetId)
                val tab = content.tab(EventsWidgetSettings.tab(context, appWidgetId))
                list = loadEventsWidgetList(context, content.rows(tab), fixedWidgetPalette(context), list.images)
            }
        } catch (e: InterruptedException) {
            // The host gave up waiting; the rows from the last load stay up.
            Thread.currentThread().interrupt()
        }
    }

    override fun onDestroy() = Unit

    override fun getCount(): Int = list.rows.size

    override fun getViewAt(position: Int): RemoteViews? = list.rows.getOrNull(position)?.let(list::views)

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = list.rows.getOrNull(position)?.stableId ?: position.toLong()

    override fun hasStableIds(): Boolean = true
}

internal val EventsWidgetRow.stableId: Long get() = event.id.hashCode().toLong()
