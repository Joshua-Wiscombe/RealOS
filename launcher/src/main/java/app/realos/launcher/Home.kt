@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.realos.launcher

import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.realos.stream.AppModel
import app.realos.stream.Phase
import app.realos.stream.Tab
import app.realos.stream.ui.C
import app.realos.stream.ui.Dims
import app.realos.stream.ui.Focusable
import app.realos.stream.ui.Ico
import app.realos.stream.ui.NestedRows
import app.realos.stream.ui.Pill
import app.realos.stream.ui.PillButton
import app.realos.stream.ui.Spinner
import app.realos.stream.ui.Txt
import app.realos.stream.ui.VSpace
import app.realos.stream.ui.glass
import app.realos.stream.ui.tryFocus
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Date

private val CardShape = RoundedCornerShape(22.dp)

/** Home's rows under the hero: the switch-to-RealOS card (until it's the home app), Now Playing, then apps. */
fun LazyListScope.homeRows(apps: AppsModel, nowPlaying: NowPlayingModel, rows: BringIntoViewSpec) {
    if (!apps.isHome) item(key = "make-home") { NestedRows(rows) { MakeHomeCard() } }
    if (apps.all.isNotEmpty() || nowPlaying.current != null) item(key = "apps") { NestedRows(rows) { AppsShelf(apps, nowPlaying.current) } }
}

/** "Your apps" as glass tiles, with what's playing pinned on the right. */
@Composable
private fun AppsShelf(apps: AppsModel, playing: Playing?) {
    Column {
        Txt("your apps", 19.sp, weight = FontWeight.Bold, spacing = (-0.3).sp, modifier = Modifier.padding(start = Dims.gutter))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LazyRow(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = Dims.gutter, end = 16.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(apps.homeRow, key = { it.pkg }) { AppIconTile(apps, it) }
            }
            if (playing != null) {
                Box(Modifier.padding(end = 14.dp).size(1.dp, 56.dp).background(C.hairline))
                NowPlayingCard(playing)
                Spacer(Modifier.width(Dims.gutter))
            }
        }
    }
}

/** Home's top while there's no IPTV library: the time, a greeting, and the way into Live TV. */
@Composable
fun Welcome(model: AppModel) {
    val now = rememberNow()
    val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    val greeting = when (hour) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
    Column(Modifier.fillMaxWidth().padding(start = Dims.gutter, end = Dims.gutter, top = Dims.contentTop + 40.dp, bottom = 10.dp)) {
        Txt(greeting + ".", 46.sp, weight = FontWeight.Bold, spacing = (-1).sp)
        VSpace(6.dp)
        when (model.phase) {
            Phase.SignedOut -> {
                Txt("Your apps are below. Add your IPTV provider to bring Live TV, movies and series into RealOS.", 14.sp, color = C.dim)
                VSpace(18.dp)
                // The button only appears once the app knows there's no provider, after the page first took focus.
                val setUp = remember { FocusRequester() }
                LaunchedEffect(Unit) { withFrameNanos { }; setUp.tryFocus() }
                PillButton("Set up Live TV", { model.open(Tab.LIVE) }, kind = Pill.Gold, icon = Icons.Filled.LiveTv, focusRequester = setUp)
            }
            is Phase.Failed -> {
                Txt("Live TV couldn't load. Open it to try again.", 14.sp, color = C.dim)
                VSpace(18.dp)
                PillButton("Open Live TV", { model.open(Tab.LIVE) }, icon = Icons.Filled.LiveTv)
            }
            else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Spinner(size = 16.dp)
                Txt(model.loadingStep.ifEmpty { "Getting Live TV ready…" }, 14.sp, color = C.dim)
            }
        }
    }
}

/** Shown until RealOS is the TV's home app. Android asks the owner to confirm. */
@Composable
private fun MakeHomeCard() {
    val ctx = LocalContext.current
    Row(
        Modifier.padding(horizontal = Dims.gutter).glass(CardShape).padding(horizontal = 22.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Ico(Icons.Filled.Home, C.gold, 26.dp)
        Column(Modifier.width(470.dp)) {
            Txt("Make RealOS your home screen", 16.sp, weight = FontWeight.Bold)
            Txt("Your remote's Home button will open RealOS instead of Google TV.", 12.sp, color = C.dim, maxLines = 1)
        }
        PillButton("Make it home", { requestHome(ctx) }, kind = Pill.Gold)
    }
}

@Composable
private fun NowPlayingCard(playing: Playing) {
    val ctx = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Focusable({ playing.open(ctx) }, Modifier.width(300.dp).height(82.dp), shape = CardShape, scale = 1.04f) {
            Row(
                Modifier.glass(CardShape).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)).background(C.panelHi), contentAlignment = Alignment.Center) {
                    val art = playing.art
                    if (art != null) Image(art, null, Modifier.size(58.dp), contentScale = ContentScale.Crop)
                    else Ico(Icons.Filled.MusicNote, C.gold, 28.dp)
                }
                Column(Modifier.weight(1f)) {
                    Txt("NOW PLAYING · ${playing.app.uppercase()}", 9.sp, weight = FontWeight.Bold, spacing = 1.sp, color = C.gold, maxLines = 1)
                    VSpace(3.dp)
                    Txt(playing.title, 16.sp, weight = FontWeight.Bold, maxLines = 1)
                    playing.artist?.let { Txt(it, 12.sp, color = C.dim, maxLines = 1) }
                }
            }
        }
        Focusable({ playing.toggle() }, Modifier.size(46.dp), shape = RoundedCornerShape(23.dp), scale = 1.1f) {
            Box(Modifier.glass(RoundedCornerShape(23.dp)).size(46.dp), contentAlignment = Alignment.Center) {
                Ico(if (playing.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, androidx.compose.ui.graphics.Color.White, 24.dp)
            }
        }
    }
}

/** The time and date in the corner, in the TV's 12/24-hour setting. */
@Composable
fun Clock() {
    val ctx = LocalContext.current
    val now = rememberNow()
    val time = DateFormat.format(if (DateFormat.is24HourFormat(ctx)) "H:mm" else "h:mm", now).toString()
    val date = DateFormat.format("EEE, MMM d", Date(now)).toString()
    Column(horizontalAlignment = Alignment.End) {
        Txt(time, 34.sp, weight = FontWeight.Light, spacing = (-1).sp, lineHeight = 36.sp)
        Txt(date, 12.sp, weight = FontWeight.Medium, color = C.cream)
    }
}

/** The current time, ticking on the minute. */
@Composable
private fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            now = System.currentTimeMillis()
        }
    }
    return now
}
