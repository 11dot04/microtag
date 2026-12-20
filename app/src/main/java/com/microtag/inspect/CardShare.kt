package com.microtag.inspect

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.graphics.toArgb
import com.microtag.ui.TagColors

/** An Inspect card as a picture to share: the card as it looks, on the palette's base with an even margin. */
internal object CardShare {

    /** The card in a margin of about 6% of its width, on the active palette's base colour. */
    fun frame(card: Bitmap): Bitmap {
        val pad = (card.width * 0.06f).toInt().coerceAtLeast(24)
        val out = Bitmap.createBitmap(card.width + pad * 2, card.height + pad * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(TagColors.Black.toArgb())
        canvas.drawBitmap(card, pad.toFloat(), pad.toFloat(), null)
        return out
    }

    /** Saves to Pictures/TAG, so it is in the gallery as well as in the share sheet. Null if it could not be written. */
    fun save(context: Context, bitmap: Bitmap): Uri? = runCatching {
        val resolver = context.contentResolver
        val details = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "TAG-card-${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/TAG")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, details) ?: return@runCatching null
        resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        details.clear()
        details.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, details, null, null)
        uri
    }.getOrNull()
}
