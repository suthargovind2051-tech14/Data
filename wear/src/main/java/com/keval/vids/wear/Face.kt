package com.keval.vids.wear

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Icon
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders.Box
import androidx.wear.protolayout.LayoutElementBuilders.ColorFilter
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.FONT_WEIGHT_BOLD
import androidx.wear.protolayout.LayoutElementBuilders.FONT_WEIGHT_NORMAL
import androidx.wear.protolayout.LayoutElementBuilders.FontStyle
import androidx.wear.protolayout.LayoutElementBuilders.Image
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Row
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.util.concurrent.ListenableFuture
import com.keval.music.core.vids.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer

/** What the tile and the watch face have to say: what plays, or the song you played last. */
data class Glance(val video: Video?, val playing: Boolean, val where: String)

fun Deck.glanceNow(): Glance {
    val s = state.value
    val v = s.video ?: lastSong()?.video
    return Glance(v, s.playing || s.loading, if (v == null) "" else if (s.video == null) "" else when (s.out) { Out.WATCH -> ""; Out.PHONE -> "On your phone"; Out.TV -> "On ${s.tv}" })
}

object Face {
    /** What a tap opens the app with ([MainActivity]). */
    const val DO = "do"
    const val PLAY = "play"; const val LIKED = "liked"; const val MIX = "mix"; const val NOW = "now"

    fun refresh(c: Context) {
        runCatching { TileService.getUpdater(c).requestUpdate(MusicTile::class.java) }
        runCatching { ComplicationDataSourceUpdateRequester.create(c, ComponentName(c, SongOnFace::class.java)).requestUpdateAll() }
    }

    suspend fun cover(c: Context, v: Video?, px: Int): Bitmap? {
        val url = v?.cover(px)?.ifBlank { null } ?: return null
        return withTimeoutOrNull(3_500) {
            withContext(Dispatchers.IO) {
                val r = SingletonImageLoader.get(c).execute(ImageRequest.Builder(c).data(url).size(px).allowHardware(false).build())
                (r as? SuccessResult)?.image?.toBitmap()?.let { round(it, px) }
            }
        }
    }
    private fun round(b: Bitmap, px: Int): Bitmap {
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val side = minOf(b.width, b.height); val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val m = android.graphics.Matrix().apply { setTranslate(-(b.width - side) / 2f, -(b.height - side) / 2f); postScale(px / side.toFloat(), px / side.toFloat()) }
        p.shader = android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }
        Canvas(out).drawCircle(px / 2f, px / 2f, px / 2f, p)
        return out
    }
}

/** Swipe from the watch face: play, pause or go on with the last song, or start your liked songs or your mix. */
class MusicTile : TileService() {
    private val app get() = application as WatchApp

    private fun <T : Any> answer(block: suspend () -> T): ListenableFuture<T> = CallbackToFutureAdapter.getFuture { f ->
        val job = app.scope.launch { try { f.set(block()) } catch (e: Throwable) { f.setException(e) } }
        f.addCancellationListener({ job.cancel() }, Runnable::run)
        "tile"
    }

    override fun onTileRequest(r: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> = answer {
        // Pausing needs no screen. Playing does: Android lets only an app you can see start the sound.
        if (r.currentState.lastClickableId == PAUSE && app.deck.state.value.playing) app.deck.toggle()
        else if (!app.deck.state.value.playing) app.deck.glance()
        val g = app.deck.glanceNow()
        TileBuilders.Tile.Builder()
            .setResourcesVersion(g.video?.id ?: "none")
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(tile(packageName, g, app.store.data.value.lists.liked.isNotEmpty(), app.deck.canMix)))
            .build()
    }

    override fun onTileResourcesRequest(r: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> = answer {
        val v = app.deck.glanceNow().video
        val b = ResourceBuilders.Resources.Builder().setVersion(r.version)
        fun drawable(id: String, res: Int) = b.addIdToImageMapping(id, ResourceBuilders.ImageResource.Builder().setAndroidResourceByResId(ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(res).build()).build())
        drawable(PLAY_ICON, R.drawable.ic_play); drawable(PAUSE_ICON, R.drawable.ic_pause)
        val cover = if (v?.id == r.version) Face.cover(this, v, COVER) else null
        if (cover == null) drawable(COVER_ICON, R.drawable.tile_round)
        else {
            val bytes = ByteBuffer.allocate(cover.byteCount).also(cover::copyPixelsToBuffer).array()
            b.addIdToImageMapping(COVER_ICON, ResourceBuilders.ImageResource.Builder().setInlineResource(ResourceBuilders.InlineImageResource.Builder().setData(bytes).setWidthPx(COVER).setHeightPx(COVER).setFormat(ResourceBuilders.IMAGE_FORMAT_ARGB_8888).build()).build())
        }
        b.build()
    }

    companion object {
        const val PAUSE = "pause"; const val PLAY_ICON = "play_icon"; const val PAUSE_ICON = "pause_icon"; const val COVER_ICON = "cover"
        private const val COVER = 144

        fun launch(pkg: String, what: String): ModifiersBuilders.Clickable = ModifiersBuilders.Clickable.Builder().setId(what).setOnClick(
            ActionBuilders.LaunchAction.Builder().setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder().setPackageName(pkg).setClassName(MainActivity::class.java.name)
                    .addKeyToExtraMapping(Face.DO, ActionBuilders.AndroidStringExtra.Builder().setValue(what).build()).build(),
            ).build(),
        ).build()

        private fun words(t: String, size: Float, color: Long, bold: Boolean = false) = Text.Builder().setText(t).setMaxLines(1).setOverflow(TEXT_OVERFLOW_ELLIPSIZE)
            .setFontStyle(FontStyle.Builder().setSize(sp(size)).setColor(argb(color.toInt())).setWeight(if (bold) FONT_WEIGHT_BOLD else FONT_WEIGHT_NORMAL).build()).build()
        private fun gap(h: Float) = Spacer.Builder().setHeight(dp(h)).build()
        private fun round(color: Long, r: Float) = ModifiersBuilders.Background.Builder().setColor(argb(color.toInt())).setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(r)).build()).build()
        private fun says(t: String) = ModifiersBuilders.Semantics.Builder().setContentDescription(t).build()

        private fun chip(t: String, click: ModifiersBuilders.Clickable) = Box.Builder().setWidth(dp(82f)).setHeight(dp(48f))
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(click).setBackground(round(0xFF2A2530, 24f)).setSemantics(says(t)).build())
            .addContent(words(t, 14f, 0xFFFAF8FB, true)).build()

        fun tile(pkg: String, g: Glance, liked: Boolean, mix: Boolean): LayoutElement {
            val col = Column.Builder().setWidth(expand())
            val v = g.video
            if (v == null) col.addContent(words("Duet", 18f, 0xFFFAF8FB, true)).addContent(gap(4f)).addContent(words("Nothing played yet", 14f, 0xC4FFFFFF)).addContent(gap(8f)).addContent(chip("Open", launch(pkg, Face.NOW)))
            else {
                val click = if (g.playing) ModifiersBuilders.Clickable.Builder().setId(PAUSE).setOnClick(ActionBuilders.LoadAction.Builder().build()).build() else launch(pkg, Face.PLAY)
                val key = Box.Builder().setWidth(dp(66f)).setHeight(dp(66f))
                    .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(click).setSemantics(says(if (g.playing) "Pause" else "Play")).build())
                    .addContent(Image.Builder().setResourceId(COVER_ICON).setWidth(dp(66f)).setHeight(dp(66f)).build())
                    .addContent(Box.Builder().setWidth(dp(66f)).setHeight(dp(66f)).setModifiers(ModifiersBuilders.Modifiers.Builder().setBackground(round(0x73000000, 33f)).build()).addContent(
                        Image.Builder().setResourceId(if (g.playing) PAUSE_ICON else PLAY_ICON).setWidth(dp(34f)).setHeight(dp(34f)).setColorFilter(ColorFilter.Builder().setTint(argb(0xFFFFFFFF.toInt())).build()).build(),
                    ).build()).build()
                val names = Column.Builder().addContent(words(v.title, 16f, 0xFFFAF8FB, true)).addContent(words(g.where.ifBlank { v.channel }, 13f, 0xC4FFFFFF)).build()
                col.addContent(Box.Builder().setWidth(dp(150f)).setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(launch(pkg, Face.NOW)).build()).addContent(names).build())
                    .addContent(gap(6f)).addContent(key)
                if (liked || mix) {
                    val row = Row.Builder()
                    if (liked) row.addContent(chip("Liked", launch(pkg, Face.LIKED)))
                    if (liked && mix) row.addContent(Spacer.Builder().setWidth(dp(6f)).build())
                    if (mix) row.addContent(chip("Your mix", launch(pkg, Face.MIX)))
                    col.addContent(gap(8f)).addContent(row.build())
                }
            }
            return Box.Builder().setWidth(expand()).setHeight(expand()).setModifiers(ModifiersBuilders.Modifiers.Builder().setBackground(ModifiersBuilders.Background.Builder().setColor(argb(0xFF000000.toInt())).build()).build()).addContent(col.build()).build()
        }
    }
}

/** A small button on the watch face with the song of the moment. A tap opens Duet on it. */
class SongOnFace : SuspendingComplicationDataSourceService() {
    private val app get() = application as WatchApp

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? = withContext(Dispatchers.Main) {
        data(this@SongOnFace, request.complicationType, app.deck.glanceNow().let { if (it.playing || app.deck.state.value.video != null) it else it.copy(playing = false) }, Face.cover(this@SongOnFace, app.deck.glanceNow().video, 160))
    }
    override fun getPreviewData(type: ComplicationType): ComplicationData? = data(this, type, Glance(Video("", "Paper Boats", "Open Road"), true, ""), null)

    companion object {
        fun data(c: Context, type: ComplicationType, g: Glance, cover: Bitmap?): ComplicationData? {
            val title = g.video?.title?.ifBlank { null } ?: "Duet"; val by = g.where.ifBlank { g.video?.channel.orEmpty() }
            val tap = PendingIntent.getActivity(c, 7, Intent(c, MainActivity::class.java).putExtra(Face.DO, Face.NOW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            fun say(t: String) = PlainComplicationText.Builder(t).build()
            val about = say(if (g.video == null) "Open Duet" else if (g.playing) "Playing: $title" else "Last played: $title")
            val sign = MonochromaticImage.Builder(Icon.createWithResource(c, R.drawable.ic_notification)).build()
            val picture = SmallImage.Builder(cover?.let(Icon::createWithBitmap) ?: Icon.createWithResource(c, R.mipmap.ic_launcher), SmallImageType.PHOTO).build()
            return when (type) {
                // Faces show about seven letters here, so the first word says the most.
                ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(say(short(title)), about).setMonochromaticImage(sign).setTapAction(tap).build()
                ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(say(title), about).apply { if (by.isNotBlank()) setTitle(say(by)) }.setSmallImage(picture).setTapAction(tap).build()
                ComplicationType.SMALL_IMAGE -> SmallImageComplicationData.Builder(picture, about).setTapAction(tap).build()
                ComplicationType.MONOCHROMATIC_IMAGE -> MonochromaticImageComplicationData.Builder(sign, about).setTapAction(tap).build()
                else -> null
            }
        }
        internal fun short(t: String): String { val w = t.split(' ').filter { it.isNotBlank() }; val two = w.take(2).joinToString(" "); return if (two.length <= 7) two else w.firstOrNull().orEmpty().let { if (it.length <= 7) it else it.take(6) + "…" } }
    }
}
