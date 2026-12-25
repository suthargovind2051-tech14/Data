package app.cricfy.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import app.cricfy.R
import app.cricfy.core.rupees
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.ByteMatrix
import com.google.zxing.qrcode.encoder.Encoder
import java.io.File
import java.io.OutputStream

private const val QUIET = 4

/** Drawn on the phone from the link. The UPI ID never goes to an online QR service. */
fun qrMatrix(text: String): ByteMatrix = Encoder.encode(text, ErrorCorrectionLevel.M, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")).matrix

/** Always black on white, in dark mode too: many scanners can't read it the other way round. */
@Composable fun QrCode(link: String, label: String, modifier: Modifier = Modifier) {
    val m = remember(link) { qrMatrix(link) }
    Box(modifier.widthIn(min = 240.dp, max = 300.dp).fillMaxWidth().aspectRatio(1f).clip(ButtonShape).background(Color.White).semantics { contentDescription = label; role = Role.Image }) {
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width / (m.width + QUIET * 2)
            for (y in 0 until m.height) {
                var x = 0
                while (x < m.width) {
                    if (m.get(x, y) == 1.toByte()) { val a = x; while (x < m.width && m.get(x, y) == 1.toByte()) x++; drawRect(Color.Black, Offset((a + QUIET) * u, (y + QUIET) * u), Size((x - a) * u + .3f, u + .3f)) } else x++
                }
            }
        }
    }
}

/** The picture for the gallery, for sharing, and (wide) for a notification. */
fun payPicture(c: Context, link: String, amount: Int?, payee: String, upi: String, wide: Boolean = false): Bitmap {
    val m = qrMatrix(link); val n = m.width + QUIET * 2
    val qr = if (wide) (420 / n) * n else (900 / n) * n
    val w = if (wide) 1000 else 1080; val h = if (wide) 500 else qr + 440
    val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val g = Canvas(b); g.drawColor(android.graphics.Color.WHITE)
    val black = Paint().apply { color = android.graphics.Color.BLACK; isAntiAlias = false }
    val left = if (wide) 30 else (w - qr) / 2; val top = if (wide) (h - qr) / 2 else 40; val u = qr / n
    for (y in 0 until m.height) for (x in 0 until m.width) if (m.get(x, y) == 1.toByte()) g.drawRect(Rect(left + (x + QUIET) * u, top + (y + QUIET) * u, left + (x + QUIET + 1) * u, top + (y + QUIET + 1) * u), black)
    fun line(text: String, size: Float, y: Float, bold: Boolean, x: Float, max: Float, align: Paint.Align) {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0B1437.toInt(); textSize = size; textAlign = align; typeface = runCatching { ResourcesCompat.getFont(c, if (bold) R.font.archivo_wide else R.font.archivo_medium) }.getOrNull() }
        while (p.measureText(text) > max && p.textSize > size * .55f) p.textSize -= 2f
        g.drawText(TextUtils.ellipsize(text, p, max, TextUtils.TruncateAt.MIDDLE).toString(), x, y, p)
    }
    if (wide) {
        val x = left + qr + 30f; val max = w - x - 30
        if (amount != null) line(rupees(amount), 92f, 210f, true, x, max, Paint.Align.LEFT)
        line(c.getString(R.string.to_name, payee), 42f, 280f, false, x, max, Paint.Align.LEFT); line(upi, 42f, 336f, false, x, max, Paint.Align.LEFT)
    } else {
        val x = w / 2f; val y = top + qr.toFloat(); val max = w - 100f
        if (amount != null) line(rupees(amount), 130f, y + 140, true, x, max, Paint.Align.CENTER)
        line(c.getString(R.string.to_name, payee), 56f, y + 235, false, x, max, Paint.Align.CENTER); line(upi, 56f, y + 315, false, x, max, Paint.Align.CENTER)
    }
    return b
}

fun copyText(c: Context, text: String) = c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("CricFy", text))

/** Android 10 and later need no permission for this. Older phones pick a place to save instead. */
fun saveToGallery(c: Context, b: Bitmap, name: String): Boolean {
    if (Build.VERSION.SDK_INT < 29) return false
    val r = c.contentResolver
    val uri = r.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png"); put(MediaStore.Images.Media.MIME_TYPE, "image/png"); put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CricFy"); put(MediaStore.Images.Media.IS_PENDING, 1)
    }) ?: return false
    return runCatching {
        r.openOutputStream(uri)!!.use { png(b, it) }
        r.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null); true
    }.getOrElse { r.delete(uri, null, null); false }
}
fun png(b: Bitmap, o: OutputStream) = b.compress(Bitmap.CompressFormat.PNG, 100, o)

/** Amount, UPI ID and QR through any app, such as WhatsApp. */
fun sharePayment(c: Context, b: Bitmap, text: String) {
    val f = File(File(c.cacheDir, "share").apply { mkdirs() }, "payment.png"); f.outputStream().use { png(b, it) }
    val uri = FileProvider.getUriForFile(c, "${c.packageName}.files", f)
    c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, uri) }, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
fun shareText(c: Context, text: String) = c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

fun upiIntent(link: String) = Intent(Intent.ACTION_VIEW, Uri.parse(link))
fun hasUpiApp(c: Context) = upiIntent("upi://pay").resolveActivity(c.packageManager) != null
/** Opens a link in another app. False when no app can. */
fun openLink(c: Context, i: Intent): Boolean = runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
fun openWeb(c: Context, url: String) = openLink(c, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
