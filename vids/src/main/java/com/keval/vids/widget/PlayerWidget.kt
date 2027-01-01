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
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.keval.music.core.vids.Video
import com.keval.vids.AppActivity
import com.keval.vids.BuildConfig
import com.keval.vids.R
import com.keval.vids.VidsApp
import com.keval.vids.player.VidsPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** What plays, on the home screen: its cover, name, pause and next, on the cover's own colour. */
class PlayerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val app = VidsApp.app
        val wait = goAsync()
        app.scope.launch { try { show(context, shownNow()) } finally { runCatching { wait.finish() } } }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) = onUpdate(context, manager, intArrayOf(id))

    override fun onReceive(context: Context, intent: Intent) {
        val p = VidsApp.app.playerNow?.takeIf { it.video.value != null }
        when (intent.action) {
            TOGGLE -> p?.toggle() ?: resume(context)
            NEXT -> p?.next() ?: resume(context)
            else -> super.onReceive(context, intent)
        }
    }

    internal data class Shown(val video: Video?, val playing: Boolean)

    companion object {
        private const val TOGGLE = "com.keval.vids.widget.TOGGLE"
        private const val NEXT = "com.keval.vids.widget.NEXT"
        private const val COVER_PX = 220

        private fun ids(context: Context): IntArray = runCatching { AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, PlayerWidget::class.java)) }.getOrNull() ?: IntArray(0)

        fun canAdd(context: Context): Boolean = runCatching { AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported }.getOrDefault(false)
        fun add(context: Context) { runCatching { AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, PlayerWidget::class.java), null, null) } }

        /** Nothing is loaded: the last song goes on, as with the play button of a headset. */
        internal fun resume(context: Context) {
            context.sendBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(ComponentName(context, "androidx.media3.session.MediaButtonReceiver")).putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY)))
        }

        /** What plays, else the last song; in private mode nothing stays on it. */
        internal fun shownNow(): Shown {
            val app = VidsApp.app
            app.playerNow?.let { p -> p.video.value?.let { return Shown(it, p.playing.value) } }
            return Shown(app.library.data.value.songs.firstOrNull(), false)
        }

        /** Keeps it in step with the player for as long as the app runs. */
        fun follow(app: VidsApp, player: VidsPlayer, scope: CoroutineScope) {
            scope.launch {
                combine(player.video, player.playing, app.settings.private.flow) { v, p, _ -> Triple(v?.id, v?.title, p) }.distinctUntilChanged().collectLatest {
                    if (ids(app).isNotEmpty()) show(app, shownNow())
                }
            }
        }

        private suspend fun show(context: Context, s: Shown) {
            val all = ids(context)
            if (all.isEmpty()) return
            val manager = AppWidgetManager.getInstance(context)
            // The words and buttons at once; the cover as soon as it's there.
            val kept = keptCover(s.video)
            put(manager, all, context, s, kept)
            if (kept != null || s.video == null) return
            put(manager, all, context, s, loadCover(context, s.video) ?: return)
        }
        /** The cover of [v], if it's the one at hand. Both widgets share it. */
        internal fun keptCover(v: Video?): Bitmap? = cover?.takeIf { it.first == v?.image }?.second
        internal suspend fun loadCover(context: Context, v: Video): Bitmap? {
            keptCover(v)?.let { return it }
            val ask = ImageRequest.Builder(context).data(v.image).size(COVER_PX * 2).allowHardware(false).build()
            return runCatching { (SingletonImageLoader.get(context).execute(ask) as? SuccessResult)?.image?.toBitmap() }.getOrNull()?.also { cover = v.image to it }
        }
        private var cover: Pair<String, Bitmap>? = null

        /** A narrow one leaves out Next, so the name has room. */
        private fun put(manager: AppWidgetManager, all: IntArray, context: Context, s: Shown, picture: Bitmap?) = all.forEach { id ->
            runCatching {
                val wide = manager.getAppWidgetOptions(id)?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
                manager.updateAppWidget(id, views(context, s, picture, narrow = wide in 1 until 250))
            }
        }

        internal fun views(context: Context, s: Shown, picture: Bitmap?, narrow: Boolean = false): RemoteViews = RemoteViews(context.packageName, R.layout.player_widget).apply {
            fun does(action: String, code: Int) = PendingIntent.getBroadcast(context, code, Intent(context, PlayerWidget::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val open = Intent(context, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(AppActivity.EXTRA_OPEN_WATCH, true)
            val opens = PendingIntent.getActivity(context, 81, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            setOnClickPendingIntent(R.id.widget, opens)
            // With nothing to play yet the button opens the app.
            setOnClickPendingIntent(R.id.widget_toggle, if (s.video == null) opens else does(TOGGLE, 82)); setOnClickPendingIntent(R.id.widget_next, does(NEXT, 83))
            setTextViewText(R.id.widget_title, s.video?.title?.ifBlank { null } ?: BuildConfig.APP_NAME)
            setTextViewText(R.id.widget_by, s.video?.channel?.removeSuffix(" - Topic") ?: "Tap to find something to play")
            setImageViewResource(R.id.widget_toggle, if (s.playing) R.drawable.widget_pause else R.drawable.widget_play)
            setContentDescription(R.id.widget_toggle, if (s.playing) "Pause" else "Play")
            setViewVisibility(R.id.widget_next, if (s.video == null || narrow) View.GONE else View.VISIBLE)
            if (picture != null) setImageViewBitmap(R.id.widget_cover, rounded(picture)) else setImageViewResource(R.id.widget_cover, R.drawable.brand_mark)
            setInt(R.id.widget_back, "setColorFilter", picture?.let(::deep) ?: 0xFF1D1B22.toInt())
        }

        /** The picture's own colour, dark enough for white words. */
        internal fun deep(from: Bitmap): Int {
            val small = Bitmap.createScaledBitmap(from, 8, 8, true)
            var r = 0f; var g = 0f; var b = 0f; var n = 0.01f
            for (x in 0 until 8) for (y in 0 until 8) small.getPixel(x, y).let { c ->
                val hsv = FloatArray(3); Color.colorToHSV(c, hsv)
                val w = 0.1f + hsv[1] * hsv[2]
                r += Color.red(c) * w; g += Color.green(c) * w; b += Color.blue(c) * w; n += w
            }
            val hsv = FloatArray(3)
            Color.RGBToHSV((r / n).toInt().coerceIn(0, 255), (g / n).toInt().coerceIn(0, 255), (b / n).toInt().coerceIn(0, 255), hsv)
            hsv[1] = hsv[1].coerceAtMost(0.7f); hsv[2] = 0.27f
            return Color.HSVToColor(hsv)
        }

        private fun rounded(from: Bitmap): Bitmap {
            val out = Bitmap.createBitmap(COVER_PX, COVER_PX, Bitmap.Config.ARGB_8888)
            val k = COVER_PX / minOf(from.width, from.height).toFloat()
            val shader = BitmapShader(from, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setScale(k, k); postTranslate((COVER_PX - from.width * k) / 2, (COVER_PX - from.height * k) / 2) })
            }
            Canvas(out).drawRoundRect(RectF(0f, 0f, COVER_PX.toFloat(), COVER_PX.toFloat()), COVER_PX * 0.24f, COVER_PX * 0.24f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader })
            return out
        }
    }
}
