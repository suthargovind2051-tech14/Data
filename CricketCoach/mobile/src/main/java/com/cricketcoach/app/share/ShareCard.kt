package com.cricketcoach.app.share

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import com.cricketcoach.app.R
import com.cricketcoach.app.analytics.Analytics
import com.cricketcoach.app.data.AppIcon
import com.cricketcoach.app.ui.screens.metres
import com.cricketcoach.app.ui.screens.overs
import com.cricketcoach.app.ui.theme.Pal
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.Run
import java.io.File

/** one session as a picture, drawn like the app. [story] is the tall shape for Instagram and WhatsApp status */
class ShareCard(private val ctx: Context, private val a: Analytics, private val runs: List<Run>, private val day: String, private val sample: Boolean, private val batting: Boolean, private val p: Pal) {
    private fun face(id: Int) = ResourcesCompat.getFont(ctx, id)!!
    private val num = face(R.font.archivo_num); private val wide = face(R.font.archivo_wide); private val semi = face(R.font.archivo_semibold); private val body = face(R.font.archivo_regular)
    private fun ink(f: Typeface, size: Float, c: Int, al: Paint.Align = Paint.Align.LEFT) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = f; textSize = size; color = c; textAlign = al }
    private fun fit(t: Paint, s: String, w: Float) = t.apply { while (measureText(s) > w && textSize > 14) textSize *= .96f }

    /** what goes along the bottom: a number, its unit and what it is */
    private fun facts(): List<Triple<String, String, String>> = if (batting) listOfNotNull(
        a.shots.filter { it.timed.size >= 4 && it.onTime > 0 }.maxByOrNull { it.onTime.toFloat() / it.timed.size }?.let { Triple("${it.onTime}/${it.timed.size}", "", "${Analytics.label(it.shot).lowercase()} on time\nyour best shot") },
        a.bestBat?.let { Triple("%.0f".format(it.batSpeedKmh), "km/h", "fastest bat\nestimate") },
        if (runs.isNotEmpty()) metres(runs.sumOf { it.distanceM }).let { (v, u) -> Triple("~$v", u, "run in total\ntop %.0f km/h".format(runs.maxOf { it.topKmh }) + if (runs.all { it.gps }) "" else ", estimate") } else null)
    else listOfNotNull(if (!a.front) Triple("%.0f".format(a.topPace), "km/h", "fastest\nestimate") else null, if (!a.front) Triple("%.0f".format(a.avgPace), "km/h", "average\nestimate") else null,
        if (a.runUps.isNotEmpty()) Triple("%.0f".format(a.avgRunUp), "", "run-up steps\na minute") else null, if (a.compared.isNotEmpty()) Triple("${a.steady}/${a.compared.size}", "", "at the usual\narm speed") else null).take(3)

    fun draw(story: Boolean): Bitmap {
        val w = 1080; val h = if (story) 1920 else 1350; val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val tx = p.tx.toArgb(); val mu = p.mu.toArgb(); val mu2 = p.mu2.toArgb(); val m = 76f
        c.drawColor(p.bg.toArgb()); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = RadialGradient(w / 2f, h * .46f, h * .6f, p.grass.toArgb(), p.bg.toArgb(), Shader.TileMode.CLAMP) })
        var y = if (story) 250f else 118f // a story's top and bottom are covered by the app that shows it
        c.drawText(if (batting) "Batting" else "Bowling", m, y, ink(wide, 72f, tx)); c.drawText(day, m, y + 54, ink(semi, 34f, mu2))
        ResourcesCompat.getDrawable(ctx.resources, AppIcon.current(ctx).icon, null)?.let { d -> c.save(); val s = 104f; val x = w - m - s; c.clipPath(Path().apply { addRoundRect(RectF(x, y - 66, x + s, y - 66 + s), 28f, 28f, Path.Direction.CW) }); d.setBounds(x.toInt(), (y - 66).toInt(), (x + s).toInt(), (y - 66 + s).toInt()); d.draw(c); c.restore() }

        // the ground: one mark for every ball, in the order they came
        val balls = if (batting) a.bat else a.bowl; val r = if (story) 420f else 350f; val cx = w / 2f; val cy = y + 84 + r + if (story) 40 else 0; val ring = 40f; val inner = r - ring - 16
        c.save(); c.clipPath(Path().apply { addCircle(cx, cy, inner, Path.Direction.CW) }); val n = 11; val sw = inner * 2 / n; for (i in 0 until n) c.drawRect(cx - inner + i * sw, cy - inner, cx - inner + (i + 1) * sw + 1, cy + inner, Paint().apply { color = (if (i % 2 == 0) p.grass else p.grass2).toArgb() }); c.restore()
        val rr = r - ring / 2; val box = RectF(cx - rr, cy - rr, cx + rr, cy + rr); fun arc(from: Float, sweep: Float, col: Int, wide: Float) = c.drawArc(box, from, sweep, false, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = wide; color = col })
        arc(0f, 360f, p.tr.toArgb(), ring); val step = 360f / maxOf(balls.size, 1); val gap = if (balls.size > 90) 0f else minOf(2.6f, step * .22f)
        balls.forEachIndexed { i, e -> val from = -90 + i * step; arc(from, step, p.bg.toArgb(), ring + 2); val miss = batting && e.timing() == BallEvent.Timing.MISS; arc(from + gap / 2, step - gap, (if (batting) p.of(e.timing()) else p.leather).toArgb(), if (miss) ring * .34f else ring) }
        val judged = batting && a.timed.isNotEmpty(); val big = if (judged) "${a.onTime}" else if (batting) "${a.bat.size}" else overs(a.bowl.size); val bp = ink(num, 330f, tx); val sp = ink(num, 96f, mu); val side = if (judged) " of ${a.timed.size}" else ""
        while (bp.measureText(big) + sp.measureText(side) > inner * 1.72f) { bp.textSize *= .95f; sp.textSize *= .95f }
        val left = cx - (bp.measureText(big) + sp.measureText(side)) / 2; val base = cy + bp.textSize * .27f; c.drawText(big, left, base, bp); c.drawText(side, left + bp.measureText(big), base, sp)
        c.drawText(if (judged) "on time" else if (batting) "balls faced" else "overs bowled", cx, base + 84, ink(wide, 64f, if (judged && p.dark) p.good.toArgb() else tx, Paint.Align.CENTER))
        if (judged && a.bat.size != a.timed.size) c.drawText("${a.bat.size} balls faced", cx, base + 134, ink(body, 32f, mu, Paint.Align.CENTER))
        y = cy + r + 60

        if (judged) { // early, on time, late: always the same three colours and always with their names
            val it = listOf(BallEvent.Timing.EARLY to a.early, BallEvent.Timing.ON_TIME to a.onTime, BallEvent.Timing.LATE to a.late, BallEvent.Timing.MISS to a.missed).filter { x -> x.second > 0 }; val t = ink(semi, 34f, mu2); val names = it.map { (k, v) -> "$v ${Analytics.verdict(k).lowercase()}" }; val total = names.sumOf { s -> (t.measureText(s) + 30).toDouble() }.toFloat() + 44 * (it.size - 1); var x = cx - total / 2
            it.forEachIndexed { i, (k, _) -> c.drawCircle(x + 10, y - 11, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.of(k).toArgb() }); c.drawText(names[i], x + 30, y, t); x += t.measureText(names[i]) + 74 }
        }
        val f = facts(); if (f.isNotEmpty()) { val top = y + if (story) 70 else 40; val g = 20f; val ww = (w - 2 * m - g * (f.size - 1)) / f.size; val hh = 196f
            f.forEachIndexed { i, (v, u, l) -> val x = m + i * (ww + g); c.drawRoundRect(RectF(x, top, x + ww, top + hh), 34f, 34f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.sf.toArgb() }); val np = ink(num, 92f, tx); val up = ink(semi, 30f, mu); while (np.measureText(v) + up.measureText(" $u") > ww - 48) { np.textSize *= .96f; up.textSize *= .97f }
                c.drawText(v, x + 26, top + 98, np); if (u.isNotEmpty()) c.drawText(u, x + 26 + np.measureText(v) + 9, top + 98, up)
                l.split("\n").forEachIndexed { j, s -> c.drawText(s, x + 26, top + 138 + j * 34, fit(ink(body, 28f, mu2), s, ww - 48)) } } }
        val foot = h - if (story) 260f else 62f; c.drawText("Cricket Coach", m, foot, ink(wide, 36f, tx)); c.drawText(if (sample) "Sample, not real data" else "Measured by a watch on the wrist", w - m, foot, ink(body, 28f, if (sample) p.late.toArgb() else mu, Paint.Align.RIGHT)); return b
    }

    companion object {
        fun file(ctx: Context, b: Bitmap): File = com.cricketcoach.app.ui.screens.shareFileFor(ctx, "cricket-coach.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val canSave get() = Build.VERSION.SDK_INT >= 29 // older Android needs a permission for this; sharing works everywhere
        /** into the gallery, album Cricket Coach */
        fun save(ctx: Context, b: Bitmap): Boolean = (1..2).any { once(ctx, b) }
        private fun once(ctx: Context, b: Bitmap): Boolean = runCatching { val r = ctx.contentResolver; val u = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "cricket-coach-${System.currentTimeMillis()}.png"); put(MediaStore.MediaColumns.MIME_TYPE, "image/png"); put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Cricket Coach") })!!; r.openOutputStream(u)!!.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }.getOrDefault(false)
    }
}
