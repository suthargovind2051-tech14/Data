package com.keval.vids.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.Bundle
import android.os.PowerManager
import android.view.View
import android.widget.RemoteViews
import com.keval.music.core.vids.VidsText
import com.keval.vids.AppActivity
import com.keval.vids.BuildConfig
import com.keval.vids.R
import com.keval.vids.VidsApp
import com.keval.vids.player.VidsPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The large widget, in the logo's colours: a gold edged record with the song's cover as its label
 * (the owner chose it on 1 January 2027). The record stands still and the line moves every few
 * seconds, only while the screen is on, for the battery.
 */
class RecordWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val app = VidsApp.app
        val wait = goAsync()
        app.scope.launch { try { show(context, PlayerWidget.shownNow()) } finally { runCatching { wait.finish() } } }
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = onUpdate(context, manager, intArrayOf(id))

    override fun onReceive(context: Context, intent: Intent) {
        val p = VidsApp.app.playerNow?.takeIf { it.video.value != null }
        when (intent.action) {
            TOGGLE -> p?.toggle() ?: PlayerWidget.resume(context)
            NEXT -> p?.next() ?: PlayerWidget.resume(context)
            PREVIOUS -> p?.previous() ?: PlayerWidget.resume(context)
            else -> super.onReceive(context, intent)
        }
    }

    /** Where the song is, in milliseconds. */
    internal data class Place(val at: Long, val length: Long)

    companion object {
        private const val TOGGLE = "com.keval.vids.widget.record.TOGGLE"
        private const val NEXT = "com.keval.vids.widget.record.NEXT"
        private const val PREVIOUS = "com.keval.vids.widget.record.PREVIOUS"
        private const val STEP_MS = 5_000L

        private fun ids(context: Context): IntArray = runCatching { AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, RecordWidget::class.java)) }.getOrNull() ?: IntArray(0)
        fun add(context: Context) { runCatching { AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, RecordWidget::class.java), null, null) } }

        /** Keeps it in step with the player for as long as the app runs. */
        fun follow(app: VidsApp, player: VidsPlayer, scope: CoroutineScope) {
            scope.launch {
                combine(player.video, player.playing) { v, p -> Triple(v?.id, v?.title to v?.durationSec, p) }.distinctUntilChanged().collectLatest { (_, _, playing) ->
                    if (ids(app).isEmpty()) return@collectLatest
                    show(app, PlayerWidget.shownNow())
                    val screen = app.getSystemService(PowerManager::class.java)
                    while (playing) { delay(STEP_MS); if (screen.isInteractive) step(app) }
                }
            }
        }

        private fun place(s: PlayerWidget.Shown): Place {
            val p = VidsApp.app.playerNow?.takeIf { it.video.value?.id == s.video?.id && s.video != null }
            val length = p?.exo?.duration?.takeIf { it > 0 } ?: ((s.video?.durationSec ?: 0) * 1000)
            return Place(p?.exo?.currentPosition?.coerceIn(0, maxOf(length, 0)) ?: 0, length)
        }

        /** Only the line and its time. */
        private fun step(context: Context) {
            val manager = AppWidgetManager.getInstance(context); val all = ids(context)
            if (all.isEmpty()) return
            val v = RemoteViews(context.packageName, R.layout.record_widget).apply { line(place(PlayerWidget.shownNow())) }
            runCatching { manager.partiallyUpdateAppWidget(all, v) }
        }

        private suspend fun show(context: Context, s: PlayerWidget.Shown) {
            val all = ids(context)
            if (all.isEmpty()) return
            val kept = PlayerWidget.keptCover(s.video)
            put(context, all, s, kept)
            if (kept != null || s.video == null) return
            put(context, all, s, PlayerWidget.loadCover(context, s.video) ?: return)
        }

        private suspend fun put(context: Context, all: IntArray, s: PlayerWidget.Shown, cover: Bitmap?) {
            val manager = AppWidgetManager.getInstance(context)
            for (id in all) runCatching {
                val o = manager.getAppWidgetOptions(id)
                // Upright a launcher gives it the least width and the most height.
                val w = (o?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0).takeIf { it > 100 } ?: 340
                val h = (o?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0).takeIf { it > 60 } ?: 166
                val picture = withContext(Dispatchers.Default) { draw(w, h, cover) }
                manager.updateAppWidget(id, views(context, s, place(s), picture, w, h))
            }
        }

        private fun RemoteViews.line(p: Place) {
            setViewVisibility(R.id.record_line, if (p.length > 0) View.VISIBLE else View.INVISIBLE)
            setProgressBar(R.id.record_line, 1000, if (p.length > 0) (p.at * 1000 / p.length).toInt() else 0, false)
            setTextViewText(R.id.record_at, if (p.length > 0) VidsText.duration(p.at / 1000).ifBlank { "0:00" } else "")
            setTextViewText(R.id.record_length, if (p.length > 0) VidsText.duration(p.length / 1000) else "")
        }

        internal fun views(context: Context, s: PlayerWidget.Shown, p: Place, picture: Bitmap, w: Int, h: Int): RemoteViews = RemoteViews(context.packageName, R.layout.record_widget).apply {
            fun does(action: String, code: Int) = PendingIntent.getBroadcast(context, code, Intent(context, RecordWidget::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val open = Intent(context, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(AppActivity.EXTRA_OPEN_WATCH, true)
            val opens = PendingIntent.getActivity(context, 91, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            setOnClickPendingIntent(R.id.record, opens)
            setOnClickPendingIntent(R.id.record_toggle, if (s.video == null) opens else does(TOGGLE, 92)); setOnClickPendingIntent(R.id.record_next, does(NEXT, 93)); setOnClickPendingIntent(R.id.record_previous, does(PREVIOUS, 94))
            setTextViewText(R.id.record_title, s.video?.title?.ifBlank { null } ?: BuildConfig.APP_NAME)
            setTextViewText(R.id.record_by, s.video?.channel?.removeSuffix(" - Topic") ?: "Tap to find a song")
            setImageViewResource(R.id.record_toggle, if (s.playing) R.drawable.widget_pause else R.drawable.widget_play)
            setContentDescription(R.id.record_toggle, if (s.playing) "Pause" else "Play")
            val some = if (s.video == null) View.GONE else View.VISIBLE
            setViewVisibility(R.id.record_next, some); setViewVisibility(R.id.record_previous, if (w < 300) View.GONE else some)
            // Low ones have no room for the line.
            setViewVisibility(R.id.record_place, if (s.video == null || h < 124) View.GONE else View.VISIBLE)
            setImageViewBitmap(R.id.record_picture, picture)
            // The words end where the record begins.
            val d = context.resources.displayMetrics.density
            setViewPadding(R.id.record_left, (17 * d).toInt(), (8 * d).toInt(), ((w - left(w, h) + 10) * d).toInt(), (6 * d).toInt())
            line(p)
        }

        /** How large the record is, and where it begins from the left, in dp: it runs out of the widget at the top, the right and the bottom. */
        private fun round(w: Int, h: Int) = minOf(h * 0.57f, w * 0.30f)
        private fun left(w: Int, h: Int): Float = w - round(w, h) * 1.52f

        /** The ground in the logo's colours and the record on it, for a widget of [w] by [h] dp. */
        internal fun draw(w: Int, h: Int, cover: Bitmap?): Bitmap {
            // Fine enough for sharp edges, small enough for every home screen to take it.
            val k = minOf(3f, 1_050f / w, 700f / h)
            val out = Bitmap.createBitmap((w * k).toInt(), (h * k).toInt(), Bitmap.Config.ARGB_8888)
            val c = Canvas(out); c.scale(k, k)
            val fw = w.toFloat(); val fh = h.toFloat()
            c.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, fw, fh), 26f, 26f, Path.Direction.CW) })
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            p.shader = LinearGradient(0f, fh, fw, 0f, intArrayOf(0xFFE8741F.toInt(), 0xFFEF3357.toInt(), 0xFFC9259A.toInt(), 0xFF6D1FD0.toInt()), floatArrayOf(0f, .36f, .66f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, fw, fh, p)
            val r = round(w, h); val x = left(w, h) + r; val y = fh / 2
            // Its shadow, a little to the left and below.
            p.shader = RadialGradient(x - r * .05f, y + r * .08f, r * 1.16f, intArrayOf(0x99000000.toInt(), 0x99000000.toInt(), 0), floatArrayOf(0f, .84f, 1f), Shader.TileMode.CLAMP); c.drawCircle(x - r * .05f, y + r * .08f, r * 1.16f, p)
            p.shader = null; p.color = 0xFF131318.toInt(); c.drawCircle(x, y, r, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = .55f; p.color = 0xFF2C2C36.toInt()
            var g = r * .5f; while (g < r * .96f) { c.drawCircle(x, y, g, p); g += 2.6f }
            p.style = Paint.Style.FILL
            // Light fans across the grooves.
            p.shader = SweepGradient(x, y, intArrayOf(0, 0x38FFFFFF, 0, 0, 0x30FFFFFF, 0, 0), floatArrayOf(0f, .09f, .18f, .5f, .59f, .68f, 1f)); c.drawCircle(x, y, r, p); p.shader = null
            p.style = Paint.Style.STROKE; p.color = 0xFFFFD98A.toInt(); p.strokeWidth = 2.2f; c.drawCircle(x, y, r - 1.1f, p)
            p.style = Paint.Style.FILL
            val l = r * .46f
            if (cover != null) {
                val m = 2 * l / minOf(cover.width, cover.height)
                p.shader = BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(m, m); postTranslate(x - cover.width * m / 2, y - cover.height * m / 2) }) }
                c.drawCircle(x, y, l, p); p.shader = null
            } else {
                p.color = 0xFFFF8A1F.toInt(); c.drawCircle(x, y, l, p)
                p.color = 0xFFFFFFFF.toInt(); p.style = Paint.Style.FILL_AND_STROKE; p.strokeWidth = l * .12f; p.strokeJoin = Paint.Join.ROUND
                c.drawPath(Path().apply { moveTo(x - l * .22f, y - l * .34f); lineTo(x + l * .36f, y); lineTo(x - l * .22f, y + l * .34f); close() }, p); p.style = Paint.Style.FILL
            }
            p.style = Paint.Style.STROKE; p.color = 0xFFFFD98A.toInt(); p.strokeWidth = 1.8f; c.drawCircle(x, y, l, p)
            if (cover != null) { p.style = Paint.Style.FILL; p.color = 0xFF131318.toInt(); c.drawCircle(x, y, 3.4f, p); p.style = Paint.Style.STROKE; p.color = 0xFFFFD98A.toInt(); p.strokeWidth = 1.2f; c.drawCircle(x, y, 3.4f, p) }
            return out
        }
    }
}
