package app.cricfy.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One set of line icons, drawn for this app on a 24 grid. */
object Ic {
    private fun icon(name: String, vararg paths: String, fill: String? = null, mirror: Boolean = false): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror).apply {
        fill?.let { addPath(addPathNodes(it), fill = SolidColor(Color.Black)) }
        paths.forEach { addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }
    }.build()
    private fun circle(x: Float, y: Float, r: Float) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"
    private fun box(x: Float, y: Float, w: Float, h: Float, r: Float) = "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 ${-r} ${r}h${-(w - 2 * r)}a$r $r 0 0 1 ${-r} ${-r}v${-(h - 2 * r)}a$r $r 0 0 1 $r ${-r}z"

    // The four tabs: an outline, and a filled one for the active tab.
    val ball = icon("ball", circle(12f, 12f, 8.5f), "M9.3 4c2.6 4.6 2.6 11.400 0 16", "M14.700 4c2.6 4.6 2.6 11.400 0 16")
    val ballOn = icon("ballOn", fill = "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM10.100 4.900c2.300 4.300 2.300 9.900 0 14.200l-1.500-.800c2-3.800 2-8.800 0-12.600zM15.400 5.700c-2 3.800-2 8.800 0 12.600l-1.500 .800c-2.300-4.300-2.300-9.900 0-14.200z")
    val money = icon("money", box(3f, 6f, 18f, 13f, 3f), "M3 10.500h18", "M7 15h3")
    val moneyOn = icon("moneyOn", fill = "M6 5h12a4 4 0 0 1 4 4v.500h-20v-.500a4 4 0 0 1 4-4zM2 11.500h20v4.500a4 4 0 0 1-4 4h-12a4 4 0 0 1-4-4zM6.500 14.500v1.600h4v-1.600z")
    val friends = icon("friends", circle(9f, 8.5f, 3.4f), "M2.800 19.500c.3-3.600 2.800-5.500 6.200-5.500s5.900 1.900 6.200 5.500", "M15.500 5.400a3.300 3.300 0 0 1 0 6.200", "M17.700 14.500c2.100 .7 3.300 2.400 3.500 5")
    val friendsOn = icon("friendsOn", "M15.800 5.400a3.300 3.300 0 0 1 0 6.200", "M17.900 14.500c2 .7 3.200 2.400 3.400 5", fill = circle(9f, 8.4f, 4.2f) + "M2 20.200c.2-4.500 3-6.700 7-6.700s6.800 2.200 7 6.700z")
    val venue = icon("venue", "M12 21c4.500-4.300 7-7.700 7-11a7 7 0 1 0-14 0c0 3.300 2.500 6.700 7 11z", circle(12f, 10f, 2.4f))
    val venueOn = icon("venueOn", fill = "M12 22c5-4.600 8-8.300 8-12a8 8 0 1 0-16 0c0 3.700 3 7.400 8 12zM12 7.200a2.800 2.800 0 1 1 0 5.600a2.800 2.800 0 0 1 0-5.600z")

    val plus = icon("plus", "M12 5v14", "M5 12h14")
    val bell = icon("bell", "M6 16.500v-5.500a6 6 0 1 1 12 0v5.500l1.500 1.500h-15z", "M10 21h4")
    val back = icon("back", "M19 12h-14", "M11 6l-6 6l6 6", mirror = true)
    val close = icon("close", "M6 6l12 12", "M18 6l-12 12")
    val check = icon("check", "M5 12.500l4.500 4.500l9.500-10")
    val clock = icon("clock", circle(12f, 12f, 8.5f), "M12 7.500v5l3 2")
    val calendar = icon("calendar", box(3.5f, 5f, 17f, 15.5f, 3f), "M3.500 10h17", "M8 3v4", "M16 3v4")
    val share = icon("share", "M12 15v-11.500", "M8 7l4-4l4 4", "M6 11h-1v9.500h14v-9.500h-1")
    val directions = icon("directions", "M12 3l9 9l-9 9l-9-9z", "M9 14.500v-2.500a1.500 1.500 0 0 1 1.500-1.500h4", "M12.700 8.300l2.300 2.200l-2.300 2.200")
    val search = icon("search", circle(11f, 11f, 6.5f), "M16 16l4.500 4.500")
    val phone = icon("phone", "M6.500 4h3l1.500 4.500l-2 1.500c1 2.200 2.800 4 5 5l1.500-2l4.500 1.500v3a2 2 0 0 1-2.200 2c-7.300-.6-12.700-6-13.300-13.300a2 2 0 0 1 2-2.200z")
    val copy = icon("copy", box(8.5f, 8.5f, 12f, 12f, 2.5f), "M5.500 15.500h-.5a1.500 1.500 0 0 1-1.500-1.500v-9a1.500 1.500 0 0 1 1.500-1.500h9a1.500 1.500 0 0 1 1.500 1.500v.5")
    val save = icon("save", "M12 4v11", "M7.500 11l4.500 4.500l4.500-4.500", "M4.500 20h15")
    val edit = icon("edit", "M4 20l1-4.500l10.500-10.500a2 2 0 0 1 2.900 0l.6 .6a2 2 0 0 1 0 2.900l-10.500 10.500z", "M13.500 7l3.500 3.500")
    val trash = icon("trash", "M4.500 7h15", "M9 7v-3h6v3", "M6.500 7l1 13.500h9l1-13.500")
    val more = icon("more", fill = circle(5.5f, 12f, 1.7f) + circle(12f, 12f, 1.7f) + circle(18.5f, 12f, 1.7f))
    val gear = icon("gear", "M4 7.500h9", "M18 7.500h2", circle(15.5f, 7.5f, 2.3f), "M4 16.500h2", "M11 16.500h9", circle(8.5f, 16.5f, 2.3f))
    val qr = icon("qr", box(4f, 4f, 6f, 6f, 1f), box(14f, 4f, 6f, 6f, 1f), box(4f, 14f, 6f, 6f, 1f), "M14 14h2v2", "M20 14v2h-1.500", "M14 20h1.500v-1", "M19 20h1")
    val image = icon("image", box(3.5f, 4.5f, 17f, 15f, 3f), circle(8.5f, 9.5f, 1.4f), "M4 17l4.500-4.500l3.500 3.500l3-3l5 4.500")
    val sun = icon("sun", circle(12f, 12f, 4f), "M12 2.800v1.700", "M12 19.500v1.700", "M2.800 12h1.700", "M19.500 12h1.700", "M5.500 5.500l1.200 1.200", "M17.300 17.300l1.200 1.200", "M18.500 5.500l-1.200 1.200", "M6.700 17.300l-1.200 1.200")
    val moon = icon("moon", "M20 14.500a8.500 8.500 0 1 1-10.500-10.500a7 7 0 0 0 10.500 10.500z")
    val eye = icon("eye", "M2.500 12c2.300-4.200 5.500-6.300 9.500-6.300s7.200 2.100 9.500 6.300c-2.300 4.200-5.500 6.300-9.500 6.300s-7.200-2.100-9.500-6.300z", circle(12f, 12f, 2.8f))
    val eyeOff = icon("eyeOff", "M4.500 4.500l15 15", "M9 6.200a10 10 0 0 1 3-.5c4 0 7.200 2.100 9.500 6.300a15 15 0 0 1-2.700 3.500", "M6 8a15 15 0 0 0-3.500 4c2.300 4.200 5.500 6.300 9.500 6.300a10 10 0 0 0 4-.8")
    val lock = icon("lock", box(5f, 10.5f, 14f, 10f, 2.5f), "M8 10.500v-3a4 4 0 0 1 8 0v3")
    val next = icon("next", "M9.500 6l6 6l-6 6", mirror = true)
    val down = icon("down", "M6 9.500l6 6l6-6")
    val warn = icon("warn", "M12 4l9 16h-18z", "M12 10v4.500", "M12 17.300v.1")
    val refresh = icon("refresh", "M19.500 12a7.500 7.500 0 1 1-2.200-5.300l2.200 2.300", "M19.500 4.500v4.500h-4.500")
    val nudge = icon("nudge", "M7 10v4.500h2.500l6.500 4v-12.500l-6.500 4z", "M19 9.500a4 4 0 0 1 0 5.500", "M4 10.500v3.500")
    val cash = icon("cash", box(3f, 6.5f, 18f, 11f, 2f), circle(12f, 12f, 2.4f), "M6.300 12v.1", "M17.700 12v.1")
    val pause = icon("pause", "M9 6v12", "M15 6v12")
    val undo = icon("undo", "M8.500 5l-4 4l4 4", "M4.500 9h9.500a5.500 5.500 0 0 1 0 11h-4")
    val out = icon("out", "M14 4.500h-7a2 2 0 0 0-2 2v11a2 2 0 0 0 2 2h7", "M11 12h9", "M16.500 8.500l3.500 3.500l-3.500 3.500", mirror = true)
    val shield = icon("shield", "M12 3.500l7.500 2.800v5.200c0 4.500-3 7.700-7.500 9.200c-4.500-1.500-7.500-4.700-7.500-9.200v-5.200z", "M8.800 12l2.300 2.300l4.200-4.500")
    val upi = icon("upi", "M4 12h12", "M11.500 7l5 5l-5 5", "M20 5v14")
}

@Composable fun Ico(i: ImageVector, label: String?, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = LocalContentColor.current) = Icon(i, label, modifier.size(size), tint)
