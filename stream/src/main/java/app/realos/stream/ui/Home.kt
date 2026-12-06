@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.realos.stream.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.realos.stream.AppModel
import app.realos.stream.Phase
import app.realos.stream.Tab
import app.realos.stream.data.Browsable
import app.realos.stream.data.Category
import app.realos.stream.data.Fmt
import app.realos.stream.data.MediaKind
import app.realos.stream.data.Movie
import app.realos.stream.data.MovieInfo
import app.realos.stream.data.Series
import app.realos.stream.data.WatchProgress
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.first

@Composable
fun HomePage(model: AppModel) {
    val featured = remember(model.library, model.hiddenCategories, model.hideAdult) { model.featured(Tab.HOME) }
    val movies = model.recentMovies
    val series = model.recentSeries
    // Category shelves, movies and series taking turns.
    val shelves = run {
        val m = model.movieCategories.take(5).map { true to it }
        val s = model.seriesCategories.take(5).map { false to it }
        (0 until maxOf(m.size, s.size)).flatMap { listOfNotNull(m.getOrNull(it), s.getOrNull(it)) }
    }
    var heroFocused by remember { mutableStateOf(false) }
    // In RealOS, Home is the TV's home screen: it has the launcher's rows, and works without an IPTV library.
    val launcher = LocalLauncher.current
    val iptv = model.phase == Phase.Ready
    HeroScroll({ heroFocused }) { rows ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            item(key = "hero") {
                if (launcher != null && !iptv) NestedRows(rows) { launcher.welcome(model) }
                else if (featured.isEmpty()) Spacer(Modifier.height(Dims.contentTop + 6.dp))
                else NestedRows(rows) { FeaturedHero(model, featured, Modifier.onFocusChanged { heroFocused = it.hasFocus }) }
            }
            launcher?.homeRows?.invoke(this, rows)
            if (!iptv) return@LazyColumn
            item(key = "continue") { NestedRows(rows) { ContinueWatchingSection(model) } }
            item(key = "channels") { NestedRows(rows) { ChannelsSection(model) } }
            val picked = model.pickedForYou
            if (picked.isNotEmpty()) item(key = "picked") {
                NestedRows(rows) { MediaRow("picked for you", picked, { it.key }, subtitle = "based on what you watch") { BrowsableCard(model, it) } }
            }
            if (movies.isNotEmpty()) item(key = "new-movies") {
                NestedRows(rows) { MediaRow("new movies", movies.take(30), { it.key }, onSeeAll = { model.go(Tab.MOVIES) }) { BrowsableCard(model, it) } }
            }
            if (series.isNotEmpty()) item(key = "new-series") {
                NestedRows(rows) { MediaRow("new series", series.take(30), { it.key }, onSeeAll = { model.go(Tab.SERIES) }) { BrowsableCard(model, it) } }
            }
            items(shelves, key = { (movie, c) -> (if (movie) "m" else "s") + c.id }) { (movie, c) -> NestedRows(rows) { ShelfRow(model, movie, c) } }
        }
    }
}

private val HeroHeight = 410.dp
private val FeaturedCardHeight = 118.dp
private val HeroRowPadding = 14.dp

/**
 * On a TV, lists pivot whatever has focus to 30% down the screen. That would push the hero half off the top, so while
 * the remote is on the hero's cards the list scrolls back to show it whole. [content] gets the TV default back for
 * the rows inside (pass it to [NestedRows]), so they still scroll sideways the usual way.
 */

@Composable
fun HeroScroll(heroFocused: () -> Boolean, content: @Composable (rows: BringIntoViewSpec) -> Unit) {
    val rows = LocalBringIntoViewSpec.current
    val cardTop = with(LocalDensity.current) { (HeroHeight - HeroRowPadding - FeaturedCardHeight).toPx() }
    val spec = remember(rows, cardTop) {
        object : BringIntoViewSpec {
            @Suppress("DEPRECATION")
            override val scrollAnimationSpec = rows.scrollAnimationSpec
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
                if (heroFocused()) offset - cardTop else rows.calculateScrollDistance(offset, size, containerSize)
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) { content(rows) }
}


@Composable
fun NestedRows(rows: BringIntoViewSpec, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalBringIntoViewSpec provides rows, content = content)

@Composable
private fun ShelfRow(model: AppModel, movie: Boolean, c: Category) {
    val list: List<Browsable> = if (movie) model.movies(c.id).take(30) else model.series(c.id).take(30)
    MediaRow(c.name, list, { it.key }) { BrowsableCard(model, it) }
}

@Composable
fun ContinueWatchingSection(model: AppModel) {
    val items = model.continueWatching
    val options = LocalOptions.current
    val width = 196.dp
    if (items.isEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeading("continue watching", modifier = Modifier.padding(horizontal = Dims.gutter))
            PlaceholderRow(Icons.Filled.History, "Movies and shows you watch will appear here", width * 0.75f, 84.dp,
                Modifier.padding(start = Dims.gutter))
        }
    } else {
        MediaRow("continue watching", items, { it.id }) { p ->
            LandscapeCard(
                p.ref.title, p.ref.subtitle?.takeIf { p.ref.kind == MediaKind.episode }, p.ref.backdrop ?: p.ref.image,
                if (p.duration > 0) p.fraction.toFloat() else null, badge = badge(p),
                onClick = { model.play(p.ref) },
                onLongClick = { options.show(p.ref.title, Option("Remove from Continue Watching") { model.removeFromContinueWatching(p) }) },
                width = width,
            )
        }
    }
}

private fun badge(p: WatchProgress): String? =
    if (p.queued) "Up next" else if (p.duration > 0) Fmt.remaining(p.remaining).removeSuffix(" left") else null

@Composable
fun ChannelsSection(model: AppModel) {
    var showFavourites by remember { mutableStateOf(false) }
    val recent = model.recentChannelList
    val favourites = model.favouriteChannelList
    val list = if (showFavourites) favourites else recent
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.padding(horizontal = Dims.gutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeading("channels", if (showFavourites) "favourites" else "history")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("History", !showFavourites, { showFavourites = false }, count = recent.size)
                Chip("Favourites", showFavourites, { showFavourites = true }, count = favourites.size)
                Spacer(Modifier.weight(1f))
                PillButton("Live TV", { model.go(Tab.LIVE) }, icon = Icons.Filled.LiveTv, kind = Pill.Secondary, height = 30.dp)
            }
        }
        if (list.isEmpty()) {
            PlaceholderRow(
                if (showFavourites) Icons.Filled.StarBorder else Icons.Filled.LiveTv,
                if (showFavourites) "Hold OK on a channel to add it to your favourites" else "Channels you watch will appear here",
                Dims.channel, 150.dp, Modifier.padding(start = Dims.gutter, top = 4.dp),
            )
        } else {
            val title = if (showFavourites) "Favourites" else "Recently Watched"
            LazyRow(contentPadding = PaddingValues(horizontal = Dims.gutter, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(list, key = { it.id }) { ch ->
                    ChannelCard(model, ch, { model.play(ch, list, title) }, Modifier.width(Dims.channel))
                }
            }
        }
    }
}

// MARK: Featured

/** Big artwork at the top with a row of featured title cards. Rotates by itself; moving onto a card picks it. */
@Composable
fun FeaturedHero(model: AppModel, items: List<Browsable>, modifier: Modifier = Modifier) {
    val options = LocalOptions.current
    var index by remember(items) { mutableIntStateOf(0) }
    var heroFocused by remember { mutableStateOf(false) }
    val line = remember { Animatable(0f) }
    val rowState = rememberLazyListState()
    val current = items[index.coerceIn(items.indices)]

    LaunchedEffect(items) { items.filterIsInstance<Movie>().forEach { model.movieInfo(it.id) } }
    LaunchedEffect(index, items) {
        line.snapTo(0f)
        line.animateTo(1f, tween(9000, easing = LinearEasing))
        if (items.size < 2) return@LaunchedEffect
        // Hold still while the remote is on the hero or something covers it.
        snapshotFlow { heroFocused || model.detail != null || model.player != null }.first { !it }
        index = (index + 1) % items.size
    }
    LaunchedEffect(index) { if (!heroFocused) rowState.animateScrollToItem(maxOf(0, index - 1)) }

    Box(modifier.fillMaxWidth().height(HeroHeight).clipToBounds().onFocusChanged { heroFocused = it.hasFocus }) {
        Crossfade(current, animationSpec = tween(900), label = "backdrop") { HeroBackdrop(model, it) }
        HeroScrims()
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
            LazyRow(
                state = rowState,
                contentPadding = PaddingValues(horizontal = Dims.gutter - 6.dp, vertical = HeroRowPadding),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(items, key = { _, it -> it.key }) { i, item ->
                    FeaturedCard(model, item, selected = i == index, line = { line.value },
                        onFocus = { index = i }, onClick = { model.detail = item },
                        onLongClick = {
                            val fav = if (model.isFavourite(item.ref)) "Remove from Favourites" else "Add to Favourites"
                            options.show(item.title, Option("Play") { model.play(item) }, Option(fav) { model.toggleFavourite(item.ref) })
                        })
                }
            }
        }
    }
}

@Composable
private fun HeroBackdrop(model: AppModel, item: Browsable) {
    var backdrop by remember(item.key) {
        mutableStateOf((item as? Series)?.backdrop ?: (item as? Movie)?.let { model.cachedMovieInfo(it.id)?.backdrop })
    }
    LaunchedEffect(item.key) { if (item is Movie && backdrop == null) backdrop = model.movieInfo(item.id)?.backdrop }
    HeroArt(backdrop, item.poster)
}

/** Wide artwork, or for titles with only a poster: the poster large on the right over a blurred wash of itself. */
@Composable
fun HeroArt(backdrop: String?, poster: String?, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val w = maxWidth.value
        val h = maxHeight.value
        if (backdrop != null) {
            RemoteImage(backdrop, Modifier.fillMaxSize()) { Spotlight(poster, w, h) }
        } else {
            Spotlight(poster, w, h)
        }
    }
}

@Composable
private fun Spotlight(poster: String?, w: Float, h: Float) {
    Box(Modifier.fillMaxSize().clipToBounds().background(C.panel)) {
        if (poster != null) {
            AsyncImage(poster, null, Modifier.fillMaxSize().graphicsLayer { alpha = 0.6f; scaleX = 1.3f; scaleY = 1.3f }.blur(60.dp),
                contentScale = ContentScale.Crop)
            AsyncImage(
                poster, null,
                Modifier.align(Alignment.CenterEnd)
                    .padding(end = (w * 0.1f).dp)
                    .offset(y = (-h * 0.1f).dp)
                    .height((h * 0.6f).dp)
                    .aspectRatio(2f / 3f)
                    .graphicsLayer { rotationY = -8f; cameraDistance = 12f * density }
                    .clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
fun HeroScrims(side: Boolean = false) {
    if (side) Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.8f), 0.38f to Color.Black.copy(alpha = 0.4f), 0.7f to Color.Transparent)))
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.2f to Color.Transparent, 0.55f to Color.Transparent, 0.86f to C.bg.copy(alpha = 0.8f), 1f to C.bg)))
}

private fun firstGenre(s: String?) = s?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

@Composable
private fun FeaturedCard(
    model: AppModel, item: Browsable, selected: Boolean, line: () -> Float, onFocus: () -> Unit, onClick: () -> Unit, onLongClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val ring = LocalFocusBorder.current
    val backdrop = (item as? Series)?.backdrop ?: (item as? Movie)?.let { model.cachedMovieInfo(it.id)?.backdrop }
    val subtitle = when (item) {
        is Movie -> firstGenre(model.cachedMovieInfo(item.id)?.genre) ?: model.categoryName(item.categoryId) ?: item.year
        is Series -> firstGenre(item.genre) ?: model.categoryName(item.categoryId)
    }
    Focusable(onClick, Modifier.size(212.dp, FeaturedCardHeight), onLongClick = onLongClick, shape = shape, scale = 1.05f, border = null, onFocus = onFocus) {
        if (backdrop != null) {
            AsyncImage(backdrop, null, Modifier.fillMaxSize().blur(5.dp), contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.fillMaxSize()) { FallbackArt(null) }
            AsyncImage(item.poster, null, Modifier.fillMaxSize().graphicsLayer { scaleX = 1.25f; scaleY = 1.25f }.blur(22.dp),
                contentScale = ContentScale.Crop)
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (selected) 0.3f else 0.45f)))
        Column(Modifier.align(Alignment.Center).padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            StylizedTitle(item.title, 19.sp)
            if (subtitle != null) Txt(subtitle, 10.sp, italic = true, family = FontFamily.Serif, color = Color.White.copy(alpha = 0.88f), maxLines = 1)
        }
        Box(Modifier.fillMaxSize().border(if (selected) 2.dp else 1.dp, if (selected) ring.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.08f), shape))
        if (selected) {
            // Read in the draw phase so the 9-second sweep doesn't recompose the hero every frame.
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp).size(92.dp, 3.dp).drawBehind {
                drawRoundRect(ring, size = Size(size.width * line(), size.height), cornerRadius = CornerRadius(size.height / 2))
            })
        }
    }
}
