package app.cricfy.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** At most 1600 px on the long side, JPEG 80. Drawing it again leaves the location and other hidden data behind. */
suspend fun shrink(c: Context, uri: Uri, max: Int = 1600, square: Boolean = false): Pair<Bitmap, ByteArray>? = withContext(Dispatchers.IO) {
    runCatching {
        fun open() = c.contentResolver.openInputStream(uri)!!
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }; open().use { BitmapFactory.decodeStream(it, null, size) }
        var step = 1; while (maxOf(size.outWidth, size.outHeight) / (step * 2) >= max) step *= 2
        var b = open().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = step }) }!!
        val turn = runCatching { open().use { ExifInterface(it).rotationDegrees } }.getOrDefault(0)
        if (square) { val s = minOf(b.width, b.height); b = Bitmap.createBitmap(b, (b.width - s) / 2, (b.height - s) / 2, s, s) }
        val k = (max.toFloat() / maxOf(b.width, b.height)).coerceAtMost(1f)
        if (k < 1f || turn != 0) b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postScale(k, k); postRotate(turn.toFloat()) }, true)
        val flat = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888); android.graphics.Canvas(flat).run { drawColor(android.graphics.Color.WHITE); drawBitmap(b, 0f, 0f, null) }
        flat to ByteArrayOutputStream().also { flat.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    }.getOrNull()
}
