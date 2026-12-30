package com.example.pokemonalertsv2.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult

/**
 * A Pokémon's picture on a round disc, as a map marker. [name] gives the letter shown when there
 * is no picture or it does not load.
 */
internal suspend fun spriteMarker(
    context: Context,
    imageUrl: String?,
    name: String,
    sizePx: Int,
    disc: Int,
    ring: Int,
    text: Int
): Bitmap {
    val art = imageUrl?.let { url ->
        val request = ImageRequest.Builder(context).data(url).allowHardware(false).build()
        (context.imageLoader.execute(request) as? SuccessResult)?.drawable?.toBitmap()
    }
    val bitmap = createBitmap(sizePx, sizePx)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val centre = sizePx / 2f
    val ringWidth = sizePx / 14f
    paint.color = ring
    canvas.drawCircle(centre, centre, centre, paint)
    paint.color = disc
    canvas.drawCircle(centre, centre, centre - ringWidth, paint)
    if (art != null) {
        val box = sizePx * 0.74f
        val scale = minOf(box / art.width, box / art.height)
        val halfWidth = art.width * scale / 2
        val halfHeight = art.height * scale / 2
        canvas.drawBitmap(art, null, RectF(centre - halfWidth, centre - halfHeight, centre + halfWidth, centre + halfHeight), paint)
    } else {
        paint.color = text
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = sizePx * 0.42f
        canvas.drawText(name.take(1), centre, centre - (paint.ascent() + paint.descent()) / 2, paint)
    }
    return bitmap
}
