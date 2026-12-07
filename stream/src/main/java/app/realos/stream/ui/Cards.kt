package app.realos.stream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.realos.stream.AppModel
import app.realos.stream.data.Browsable
import app.realos.stream.data.EpgEntry
import app.realos.stream.data.Fmt
import app.realos.stream.data.LiveChannel
import app.realos.stream.data.Movie
import app.realos.stream.data.Series

// Long-press OK on any card for its options (the Mac app's right-click menu).

@Composable
fun PosterCard(
    title: String,
    image: String?,
    subtitle: String?,
    progress: Float?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier.width(Dims.poster),
    focusRequester: FocusRequester? = null,
) {
    Focusable(
        onClick, modifier.aspectRatio(2f / 3f), onLongClick = onLongClick,
        shape = RoundedCornerShape(10.dp), scale = 1.08f, focusRequester = focusRequester,
    ) { focused ->
        RemoteImage(image, Modifier.fillMaxSize()) { FallbackArt(title) }
        if (focused) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.9f))))
            Column(Modifier.align(Alignment.BottomStart).padding(8.dp)) {
                Txt(title, 11.sp, weight = FontWeight.Bold, maxLines = 2, lineHeight = 13.sp)
                if (subtitle != null) Txt(subtitle, 10.sp, weight = FontWeight.Medium, color = C.dim, maxLines = 1)
            }
        }
        if (progress != null) {
            ProgressBar(progress, Modifier.align(Alignment.BottomCenter).padding(horizontal = 7.dp, vertical = 6.dp), height = 3.dp)
        }
    }
}

@Composable
fun BrowsableCard(model: AppModel, item: Browsable, modifier: Modifier = Modifier.width(Dims.poster), focusRequester: FocusRequester? = null) {
    val options = LocalOptions.current
    val fav = if (model.isFavourite(item.ref)) "Remove from Favourites" else "Add to Favourites"
    when (item) {
        is Movie -> PosterCard(
            item.title, item.poster, item.year, model.progressFraction(item.ref),
            onClick = { model.detail = item },
            onLongClick = { options.show(item.title, Option("Play") { model.play(item) }, Option(fav) { model.toggleFavourite(item.ref) }) },
            modifier = modifier, focusRequester = focusRequester,
        )
        is Series -> PosterCard(
            item.title, item.poster ?: item.backdrop, item.year, null,
            onClick = { model.detail = item },
            onLongClick = { options.show(item.title, Option("Play") { model.playSeries(item) }, Option(fav) { model.toggleFavourite(item.ref) }) },
            modifier = modifier, focusRequester = focusRequester,
        )
    }
}

@Composable
fun LandscapeCard(
    title: String,
    subtitle: String?,
    image: String?,
    progress: Float?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    width: Dp = Dims.landscape,
    badge: String? = null,
) {
    Column(Modifier.width(width), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Focusable(onClick, Modifier.fillMaxWidth().aspectRatio(16f / 9f), onLongClick = onLongClick, shape = RoundedCornerShape(12.dp), scale = 1.05f) { focused ->
            RemoteImage(image, Modifier.fillMaxSize()) { FallbackArt(title) }
            if (focused) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.2f)))
            // The strip along the bottom: play mark, progress, time left.
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                    .padding(start = 8.dp, end = 10.dp, top = 14.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Ico(Icons.Filled.PlayArrow, Color.White, 18.dp)
                if (progress != null) ProgressBar(progress, Modifier.weight(1f), height = 3.dp, color = Color.White) else Box(Modifier.weight(1f))
                if (badge != null) Txt(badge, 11.sp, weight = FontWeight.Bold, maxLines = 1)
            }
        }
        Column(Modifier.padding(start = 3.dp)) {
            Txt(title, 12.sp, weight = FontWeight.SemiBold, maxLines = 1)
            if (subtitle != null) Txt(subtitle, 10.sp, weight = FontWeight.Medium, color = C.dim, maxLines = 1)
        }
    }
}

@Composable
fun ChannelCard(model: AppModel, channel: LiveChannel, onClick: () -> Unit, modifier: Modifier = Modifier, focusRequester: FocusRequester? = null) {
    val options = LocalOptions.current
    var now by remember(channel.id) { mutableStateOf<EpgEntry?>(null) }
    LaunchedEffect(channel.id) { now = model.nowPlaying(channel.id) }
    val favourite = model.isFavourite(channel)
    Focusable(
        onClick, modifier,
        onLongClick = {
            options.show(channel.name, Option(if (favourite) "Remove from Favourites" else "Add to Favourites") { model.toggleFavourite(channel) })
        },
        shape = RoundedCornerShape(14.dp), scale = 1.05f, color = C.panel, focusedColor = C.panelHi, focusRequester = focusRequester,
    ) {
        Column {
            Box {
                LogoTile(channel.logo, channel.name, Modifier.fillMaxWidth().aspectRatio(16f / 9.5f))
                if (favourite) {
                    Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center) { Ico(Icons.Filled.Star, C.gold, 11.dp) }
                }
            }
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Txt(channel.name, 12.sp, weight = FontWeight.SemiBold, maxLines = 1)
                Txt(now?.title?.uppercase() ?: if (channel.number > 0) "CH ${channel.number}" else " ", 10.sp, weight = FontWeight.SemiBold, color = C.faint, maxLines = 1)
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(5.dp).background(C.gold, CircleShape))
                    Txt("LIVE NOW", 8.sp, weight = FontWeight.Black, spacing = 1.5.sp, color = C.gold)
                }
            }
        }
    }
}

@Composable
fun CategoryTile(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
    favourite: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
) {
    val shape = RoundedCornerShape(16.dp)
    Focusable(
        onClick, modifier.height(60.dp), onLongClick = onLongClick, shape = shape, scale = 1.04f, focusRequester = focusRequester,
        color = if (favourite) Color(0xFF3A2D12) else C.panel, focusedColor = if (favourite) Color(0xFF4A3A16) else C.panelHi,
    ) { focused ->
        if (favourite) Box(Modifier.fillMaxSize().border(1.dp, C.gold.copy(alpha = 0.4f), shape))
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(3.dp, 22.dp).background(if (favourite) C.gold else C.cream.copy(alpha = 0.9f), CircleShape))
            HSpace(11.dp)
            Column(Modifier.weight(1f)) {
                Txt(title, 12.sp, weight = FontWeight.Bold, maxLines = 2, color = if (favourite) C.gold else Color.White, lineHeight = 14.sp)
                if (count != null) Txt(Fmt.count(count, "title").substringBefore(' '), 10.sp, weight = FontWeight.SemiBold, color = C.faint)
            }
            Ico(
                if (favourite) Icons.Filled.AutoAwesome else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                if (favourite) C.gold else if (focused) Color.White else C.dim, 16.dp,
            )
        }
    }
}

/** A heading and a sideways-scrolling row of cards. */
@Composable
fun <T> MediaRow(
    title: String,
    items: List<T>,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    detail: String? = null,
    subtitle: String? = null,
    spacing: Dp = 14.dp,
    onSeeAll: (() -> Unit)? = null,
    seeAllHeight: Dp = Dims.poster * 1.5f,
    card: @Composable (T) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.padding(horizontal = Dims.gutter), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeading(title, detail)
            if (subtitle != null) Txt(subtitle, 12.sp, weight = FontWeight.Medium, color = C.faint, modifier = Modifier.padding(bottom = 2.dp))
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = Dims.gutter, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
            items(items, key = key) { card(it) }
            if (onSeeAll != null) item(key = "see-all") { SeeAllTile(onSeeAll, seeAllHeight) }
        }
    }
}

@Composable
fun SeeAllTile(onClick: () -> Unit, height: Dp) {
    Focusable(onClick, Modifier.size(width = 90.dp, height = height), shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.05f), focusedColor = Color.White.copy(alpha = 0.14f)) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Ico(Icons.AutoMirrored.Filled.KeyboardArrowRight, C.gold, 22.dp)
            Txt("See all", 11.sp, weight = FontWeight.SemiBold, color = C.gold)
        }
    }
}
