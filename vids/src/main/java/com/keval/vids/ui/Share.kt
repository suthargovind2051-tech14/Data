package com.keval.vids.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.keval.music.core.vids.LinkTime
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import com.keval.vids.VidsApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Target(val name: String, val at: ComponentName, val icon: ImageBitmap)

/** Those people send videos to most, first; the rest as Android lists them. */
private val FIRST = listOf("com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.instagram.android", "com.google.android.gm", "com.facebook.orca", "com.snapchat.android")

private fun sending(title: String, link: String) = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, link)

private fun targets(context: Context): List<Target> {
    val pm = context.packageManager
    return pm.queryIntentActivities(sending("", ""), 0).map { it.activityInfo }.filter { it.packageName != context.packageName && it.exported }
        .sortedBy { a -> FIRST.indexOf(a.packageName).let { if (it < 0) FIRST.size else it } }.distinctBy { it.packageName }.take(12)
        .mapNotNull { a -> runCatching { Target(a.applicationInfo.loadLabel(pm).toString(), ComponentName(a.packageName, a.name), a.loadIcon(pm).toBitmap(144, 144).asImageBitmap()) }.getOrNull() }
}

/** Sends a link to a video, from the start or from [atSec], the moment it was at when this opened. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareSheet(v: Video, atSec: Long, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val pref = VidsApp.app.settings.shareMoment
    val moment by pref.flow.collectAsState()
    // The video plays on under the sheet; the time in the link doesn't.
    val at = remember { if (v.live) 0L else atSec }
    val apps by produceState(emptyList<Target>()) { value = withContext(Dispatchers.IO) { runCatching { targets(ctx) }.getOrDefault(emptyList()) } }
    fun link() = LinkTime.link(v.id, if (moment) at else 0)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        Column(Modifier.padding(bottom = 18.dp)) {
            Row(
                Modifier.fillMaxWidth().height(52.dp).then(if (at > 0) Modifier.clickable(remember { MutableInteractionSource() }, null) { pref.value = !moment } else Modifier).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Share", style = Type.header, color = V.ink, modifier = Modifier.weight(1f))
                if (at > 0) {
                    Text("Start at ${VidsText.duration(at)}", style = Type.body, color = if (moment) V.ink else V.ink2, modifier = Modifier.padding(end = 12.dp))
                    Switch(moment, { pref.value = it }, Modifier.semantics { contentDescription = "Start at ${VidsText.duration(at)}" }, colors = SwitchDefaults.colors(checkedTrackColor = V.on, checkedThumbColor = V.onInk))
                }
            }
            if (apps.isNotEmpty()) {
                LazyRow(Modifier.padding(top = 8.dp, bottom = 16.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(apps, key = { it.at.flattenToString() }) { t ->
                        Column(
                            Modifier.width(78.dp).press(to = 0.93f) {
                                runCatching { ctx.startActivity(sending(v.title, link()).setComponent(t.at).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { share(ctx, v.title, link()) }
                                onDismiss()
                            },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Image(t.icon, null, Modifier.size(54.dp).clip(CircleShape))
                            Text(t.name, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 7.dp))
                        }
                    }
                }
                HorizontalDivider(color = V.line, thickness = 0.7.dp)
            }
            SheetRow(Icons.Outlined.ContentCopy, "Copy link") {
                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Link", link()))
                if (Build.VERSION.SDK_INT < 33) Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
                onDismiss()
            }
            SheetRow(Icons.Outlined.Share, "More") { share(ctx, v.title, link()); onDismiss() }
        }
    }
}
