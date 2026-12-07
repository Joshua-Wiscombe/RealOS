package app.realos.launcher

import android.text.format.DateFormat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.realos.stream.AppModel
import app.realos.stream.Phase
import app.realos.stream.ui.Corner
import app.realos.stream.ui.C
import app.realos.stream.ui.ContinueWatchingSection
import app.realos.stream.ui.Dims
import app.realos.stream.ui.Focusable
import app.realos.stream.ui.Ico
import app.realos.stream.ui.Pill
import app.realos.stream.ui.SectionHeading
import app.realos.stream.ui.PillButton
import app.realos.stream.ui.Txt
import app.realos.stream.ui.VSpace
import app.realos.stream.ui.glass
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.util.Date

private val CardShape = Corner.panel
private const val WALLPAPER_MS = 30_000L

/** RealOS's Home: a photo with the time on it, then Continue Watching and your apps. Search and the IPTV pages are on the nav either side. */
@Composable
fun HomeScreen(model: AppModel, apps: AppsModel, nowPlaying: NowPlayingModel) {
    Box(Modifier.fillMaxSize()) {
        Wallpaper()
        Column(Modifier.fillMaxSize().padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // The clock takes the room the rows leave: huge on its own, smaller once Continue Watching is there too.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top = Dims.contentTop), contentAlignment = Alignment.Center) {
                Clock(big = (maxHeight.value * 0.6f).coerceAtMost(132f).sp)
            }
            if (!apps.isHome) MakeHomeCard()
            if (model.phase == Phase.Ready && model.continueWatching.isNotEmpty()) ContinueWatchingSection(model)
            if (apps.all.isNotEmpty() || nowPlaying.current != null) AppsShelf(apps, nowPlaying.current)
        }
    }
}

/**
 * The photos in assets/wallpapers, a new one every half minute. They're kept out of the repo (see the README);
 * with none there Home sits on the plain RealOS background.
 */
@Composable
private fun Wallpaper() {
    val ctx = LocalContext.current
    val photos = remember { ctx.assets.list("wallpapers").orEmpty().sorted().map { "file:///android_asset/wallpapers/$it" } }
    if (photos.isEmpty()) return
    var i by remember { mutableIntStateOf(0) }
    LaunchedEffect(photos) {
        while (true) {
            delay(WALLPAPER_MS)
            i = (i + 1) % photos.size
        }
    }
    Crossfade(photos[i], animationSpec = tween(1500), label = "wallpaper") {
        AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
    // A little darker all over so white text reads on a bright sky, and darker still behind the rows.
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.15f), 0.3f to Color.Black.copy(alpha = 0.15f), 1f to Color.Black.copy(alpha = 0.8f))))
}

/** "Your apps" as glass tiles, with what's playing pinned on the right. */
@Composable
private fun AppsShelf(apps: AppsModel, playing: Playing?) {
    Column {
        SectionHeading("Your apps", modifier = Modifier.padding(start = Dims.gutter))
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
fun NowPlayingCard(playing: Playing) {
    val ctx = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Focusable({ playing.open(ctx) }, Modifier.width(300.dp).height(82.dp), shape = CardShape, scale = 1.04f) {
            Row(
                Modifier.glass(CardShape).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(58.dp).clip(Corner.small).background(C.panelHi), contentAlignment = Alignment.Center) {
                    val art = playing.art
                    if (art != null) Image(art, null, Modifier.size(58.dp), contentScale = ContentScale.Crop)
                    else Ico(Icons.Filled.MusicNote, C.gold, 28.dp)
                }
                Column(Modifier.weight(1f)) {
                    Txt("Playing on ${playing.app}", 12.sp, weight = FontWeight.SemiBold, color = C.dim, maxLines = 1)
                    VSpace(3.dp)
                    Txt(playing.title, 16.sp, weight = FontWeight.Bold, maxLines = 1)
                    playing.artist?.let { Txt(it, 12.sp, color = C.dim, maxLines = 1) }
                }
            }
        }
        Focusable({ playing.toggle() }, Modifier.size(46.dp), shape = CircleShape, scale = 1.1f) {
            Box(Modifier.glass(CircleShape).size(46.dp), contentAlignment = Alignment.Center) {
                Ico(if (playing.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, Color.White, 24.dp)
            }
        }
    }
}

/** The time and date in the TV's 12/24-hour setting: small in the corner, or at size [big] in the middle of Home. */
@Composable
fun Clock(big: TextUnit? = null) {
    val ctx = LocalContext.current
    val now = rememberNow()
    val time = DateFormat.format(if (DateFormat.is24HourFormat(ctx)) "H:mm" else "h:mm", now).toString()
    val date = DateFormat.format(if (big != null) "EEEE, MMMM d" else "EEE, MMM d", Date(now)).toString()
    Column(horizontalAlignment = if (big != null) Alignment.CenterHorizontally else Alignment.End) {
        if (big != null) {
            Txt(time, big, weight = if (big.value >= 90) FontWeight.Thin else FontWeight.Light, spacing = big * -0.03f, lineHeight = big)
            Txt(date, (big.value * 0.15f).coerceAtLeast(15f).sp, weight = FontWeight.Medium)
        } else {
            Txt(time, 34.sp, weight = FontWeight.Light, spacing = (-1).sp, lineHeight = 36.sp)
            Txt(date, 12.sp, weight = FontWeight.Medium, color = C.cream)
        }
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
