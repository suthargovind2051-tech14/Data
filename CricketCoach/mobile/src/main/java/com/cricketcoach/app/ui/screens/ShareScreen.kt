package com.cricketcoach.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.cricketcoach.app.analytics.Analytics
import com.cricketcoach.app.share.ShareCard
import com.cricketcoach.app.ui.components.*
import com.cricketcoach.app.ui.theme.LocalPal
import com.cricketcoach.core.Run
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** look at the card, pick its shape, send it */
@Composable
fun ShareScreen(a: Analytics, runs: List<Run>, day: String, sample: Boolean, onClose: () -> Unit) {
    val p = LocalPal.current; val ctx = LocalContext.current; val scope = rememberCoroutineScope(); var story by remember { mutableStateOf(false) }; var bat by remember { mutableStateOf(a.bat.isNotEmpty()) }
    val pic = remember(a, story, bat, p.dark) { ShareCard(ctx, a, runs, day, sample, bat, p).draw(story) }
    Column(Modifier.fillMaxSize().background(p.bg).statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 16.dp)) {
        Title(day, "Share card")
        if (a.bat.isNotEmpty() && a.bowl.isNotEmpty()) Choice(listOf("Batting", "Bowling"), if (bat) 0 else 1, Modifier.padding(top = 12.dp)) { bat = it == 0 }
        Choice(listOf("Post", "Story or status"), if (story) 1 else 0, Modifier.padding(top = 8.dp)) { story = it == 1 }
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) { Image(pic.asImageBitmap(), "The share card", Modifier.aspectRatio(pic.width / pic.height.toFloat(), pic.height * 1080 > pic.width * 1350).clip(RoundedCornerShape(20.dp)).border(1.dp, p.tr, RoundedCornerShape(20.dp))) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("Close", Modifier.weight(1f), p.sf, p.tx, onClose)
            if (ShareCard.canSave) Btn("Save", Modifier.weight(1f), p.sf, p.tx) { scope.launch { val ok = withContext(Dispatchers.IO) { ShareCard.save(ctx, pic) }; Toast.makeText(ctx, if (ok) "Saved to your gallery" else "It couldn't be saved", Toast.LENGTH_SHORT).show() } }
            Btn("Share", Modifier.weight(1.3f)) { scope.launch { val f = withContext(Dispatchers.IO) { ShareCard.file(ctx, pic) }; shareFile(ctx, f, "image/png") } }
        }
    }
}
