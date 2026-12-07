@file:OptIn(ExperimentalComposeUiApi::class)

package app.realos.stream.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.realos.stream.AppModel
import app.realos.stream.LiveFilter
import app.realos.stream.data.EpgEntry
import app.realos.stream.data.Fmt
import app.realos.stream.data.LiveChannel
import app.realos.stream.player.VideoSurface
import app.realos.stream.player.rememberEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** The channels of one category (or favourites, recents...) as shown in the panel's second level. */
private data class ChannelList(val title: String, val ids: List<Int>, val from: LiveFilter?)

/**
 * Live TV: the channel plays behind a floating panel of categories. OK on a category lists
 * its channels; OK on a channel previews it; OK again (or right) goes full screen.
 * Full screen: up/down change channel, OK or left brings the list back, hold OK to favourite.
 */
@Composable
fun LiveTvPage(model: AppModel) {
    val request = model.player?.takeIf { it.isLive }
    val engine = rememberEngine("live")
    val options = LocalOptions.current
    val fullscreen = model.liveFullscreen && request != null
    var list by remember { mutableStateOf<ChannelList?>(null) }
    var lastCategory by remember { mutableStateOf<LiveFilter?>(null) }
    var now by remember { mutableStateOf<EpgEntry?>(null) }
    var osd by remember { mutableStateOf(false) }
    var lastPoke by remember { mutableLongStateOf(0L) }
    var longPressed by remember { mutableStateOf(false) }
    // Bumped when the panel should take the remote (not when the tab first opens: the remote is up in the nav then).
    var panelFocus by remember { mutableStateOf(0) }
    val keyReq = remember { FocusRequester() }

    fun showOsd() {
        osd = true
        lastPoke = System.currentTimeMillis()
    }

    fun exitFullscreen() {
        val r = model.player ?: return
        list = ChannelList(r.channelListTitle ?: "Channels", r.channels, null)
        model.liveFullscreen = false
        panelFocus++
    }

    // Arriving with nothing playing: preview the last channel watched.
    LaunchedEffect(Unit) {
        if (model.player != null) return@LaunchedEffect
        delay(600)
        val recent = model.recentChannelList
        if (model.player == null && recent.isNotEmpty()) model.play(recent.first(), recent, "Recently watched", fullscreen = false)
    }
    LaunchedEffect(request?.token) {
        val r = request
        if (r == null) {
            engine.stop()
            return@LaunchedEffect
        }
        val id = r.ref.itemId.toIntOrNull() ?: 0
        // The guide usually came in with the channel card already; wait a moment for it so the
        // Now Playing card shows the programme from the start.
        now = withTimeoutOrNull(700) { model.nowPlaying(id) }
        engine.load(r.url, r.ref, now?.title ?: r.channelListTitle, live = true)
        showOsd()
        if (now == null) now = model.nowPlaying(id)
    }
    LaunchedEffect(osd, lastPoke) {
        if (osd) {
            delay(4500)
            osd = false
        }
    }
    LaunchedEffect(fullscreen) { if (fullscreen) keyReq.focusSoon() }

    BackHandler(enabled = fullscreen) { exitFullscreen() }
    BackHandler(enabled = !fullscreen && list != null) {
        list = null
        panelFocus++
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (e.key) {
                Key.ChannelUp -> { model.zap(1); true }
                Key.ChannelDown -> { model.zap(-1); true }
                Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> { engine.toggle(); true }
                else -> false
            }
        }
    ) {
        VideoSurface(engine, Modifier.fillMaxSize())
        if (request == null) {
            EmptyNote(Icons.Filled.LiveTv, "Pick a channel to start watching", Modifier.align(Alignment.Center).padding(start = 260.dp))
        }
        if (engine.buffering && engine.error == null) Spinner(Modifier.align(Alignment.Center))
        engine.error?.let { message ->
            Column(
                Modifier.align(Alignment.Center).padding(start = if (fullscreen) 0.dp else 260.dp).widthIn(max = 380.dp)
                    .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(20.dp)).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Txt("Channel won't play", 17.sp, weight = FontWeight.Bold)
                Txt(message, 11.sp, color = C.dim, align = androidx.compose.ui.text.style.TextAlign.Center)
                Txt(if (fullscreen) "Press OK to try again" else "Pick the channel again to retry", 10.sp, color = C.faint)
            }
        }

        if (fullscreen) {
            Box(
                Modifier.fillMaxSize().focusRequester(keyReq).onKeyEvent { e ->
                    val center = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                    if (e.type == KeyEventType.KeyUp) {
                        if (center) {
                            if (!longPressed) {
                                if (engine.error != null) engine.retry() else exitFullscreen()
                            }
                            longPressed = false
                            return@onKeyEvent true
                        }
                        return@onKeyEvent false
                    }
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when {
                        center -> {
                            if (e.nativeKeyEvent.repeatCount == 1) {
                                longPressed = true
                                val ch = request?.ref?.itemId?.toIntOrNull()?.let(model.library.channelById::get)
                                if (ch != null) options.show(ch.name,
                                    Option(if (model.isFavourite(ch)) "Remove from Favourites" else "Add to Favourites") { model.toggleFavourite(ch) })
                            }
                            true
                        }
                        e.key == Key.DirectionUp -> { model.zap(-1); true }
                        e.key == Key.DirectionDown -> { model.zap(1); true }
                        e.key == Key.DirectionLeft -> { exitFullscreen(); true }
                        e.key == Key.DirectionRight || e.key == Key.Info -> { showOsd(); true }
                        else -> false
                    }
                }.focusable()
            )
            AnimatedVisibility(osd, Modifier.align(Alignment.BottomStart), enter = fadeIn(), exit = fadeOut()) {
                LiveOsd(model, request.ref.itemId.toIntOrNull(), now, request.channels, request.channelListTitle)
            }
        }

        AnimatedVisibility(
            !fullscreen, Modifier.fillMaxHeight(),
            enter = slideInHorizontally { -it } + fadeIn(), exit = slideOutHorizontally { -it } + fadeOut(),
        ) {
            Row(Modifier.fillMaxHeight()) {
                LivePanel(
                    model, list, lastCategory, panelFocus,
                    playingId = request?.ref?.itemId?.toIntOrNull(),
                    openList = { f ->
                        lastCategory = f
                        list = ChannelList(model.title(f), model.channels(f).map { it.id }, f)
                        panelFocus++
                    },
                    closeList = {
                        list = null
                        panelFocus++
                    },
                    goFullscreen = { if (model.player?.isLive == true) model.liveFullscreen = true },
                    onChannel = { ch, l ->
                        if (request?.ref?.itemId == ch.id.toString()) {
                            if (engine.error != null) engine.retry() else model.liveFullscreen = true
                        } else {
                            model.play(ch, l.ids, l.title, fullscreen = false)
                        }
                    },
                )
            }
        }
    }
}

private val panelShape = RoundedCornerShape(22.dp)

@Composable
private fun LivePanel(
    model: AppModel,
    list: ChannelList?,
    lastCategory: LiveFilter?,
    focusTick: Int,
    playingId: Int?,
    openList: (LiveFilter) -> Unit,
    closeList: () -> Unit,
    goFullscreen: () -> Unit,
    onChannel: (LiveChannel, ChannelList) -> Unit,
) {
    val options = LocalOptions.current
    val requesters = remember { mutableStateMapOf<Any, FocusRequester>() }
    val listState = rememberLazyListState()
    // Where the remote should land when it comes into the panel: the playing channel, or the category last opened.
    val home: Any? = if (list != null) playingId?.takeIf { it in list.ids } ?: list.ids.firstOrNull() else lastCategory ?: LiveFilter.Favourites

    LaunchedEffect(focusTick, list) {
        if (focusTick == 0) return@LaunchedEffect
        val target = home ?: return@LaunchedEffect
        val index = if (list != null) list.ids.indexOf(target) else -1
        listState.scrollToItem(maxOf(0, index - 3))
        repeat(10) {
            if (requesters[target]?.tryFocus() == true) return@LaunchedEffect
            withFrameNanos { }
        }
    }

    @Composable
    fun Register(key: Any): FocusRequester {
        val req = remember { FocusRequester() }
        DisposableEffect(key) {
            requesters[key] = req
            onDispose { if (requesters[key] === req) requesters.remove(key) }
        }
        return req
    }

    Column(
        // RealOS's labelled bar is taller than RealStream's: start below it, not touching it.
        Modifier.padding(start = 16.dp, top = if (LocalLauncher.current != null) Dims.contentTop + 8.dp else Dims.contentTop - 4.dp, bottom = 16.dp)
            .width(252.dp).fillMaxHeight()
            .clip(panelShape)
            .background(Color(0xFF1A1A1D).copy(alpha = 0.86f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), panelShape)
            .focusProperties { enter = { home?.let { requesters[it] } ?: FocusRequester.Default } }
            .focusGroup()
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight) { goFullscreen(); true } else false
            },
    ) {
        if (list != null) {
            Row(Modifier.padding(start = 10.dp, end = 14.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Focusable(closeList, Modifier.size(28.dp), shape = CircleShape, scale = 1.1f, border = null,
                    color = Color.White.copy(alpha = 0.08f), focusedColor = C.cream) { focused ->
                    Ico(Icons.AutoMirrored.Filled.KeyboardArrowLeft, if (focused) C.ink else Color.White, 18.dp, Modifier.align(Alignment.Center))
                }
                HSpace(10.dp)
                Column(Modifier.weight(1f)) {
                    Txt(list.title, 13.sp, weight = FontWeight.Bold, maxLines = 1)
                    Txt(Fmt.count(list.ids.size, "channel"), 10.sp, weight = FontWeight.SemiBold, color = C.faint)
                }
            }
            val channels = remember(list, model.library) { list.ids.mapNotNull { model.library.channelById[it] } }
            LazyColumn(state = listState, contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(channels, key = { it.id }) { ch ->
                    ChannelRow(model, ch, playing = ch.id == playingId, focusRequester = Register(ch.id),
                        onClick = { onChannel(ch, list) },
                        onLongClick = {
                            options.show(ch.name, Option(if (model.isFavourite(ch)) "Remove from Favourites" else "Add to Favourites") { model.toggleFavourite(ch) })
                        })
                }
            }
        } else {
            LazyColumn(state = listState, contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item(key = "fav") {
                    CategoryRow("Favourites", model.state.favouriteChannels.size, StarMark.Gold, Register(LiveFilter.Favourites)) { openList(LiveFilter.Favourites) }
                }
                item(key = "recent") {
                    CategoryRow("Recently watched", model.state.recentChannels.size, StarMark.None, Register(LiveFilter.Recent)) { openList(LiveFilter.Recent) }
                }
                item(key = "all") {
                    CategoryRow("All channels", model.library.channels.size, StarMark.None, Register(LiveFilter.All)) { openList(LiveFilter.All) }
                }
                items(model.liveCategories, key = { it.id }) { c ->
                    val f = LiveFilter.Cat(c.id)
                    val pinned = model.isFavouriteCategory(c.id)
                    CategoryRow(c.name, model.library.channelsByCategory[c.id]?.size ?: 0, if (pinned) StarMark.Filled else StarMark.Empty,
                        Register(f), selected = f == lastCategory,
                        onLongClick = {
                            options.show(c.name,
                                Option(if (pinned) "Unpin from Top" else "Pin to Top") { model.toggleFavouriteCategory(c.id) },
                                Option("Hide “${c.name}”") { model.hideCategory(c.id, c.name) })
                        }) { openList(f) }
                }
            }
        }
    }
}

private enum class StarMark { None, Gold, Filled, Empty }

@Composable
private fun CategoryRow(
    title: String,
    count: Int,
    star: StarMark,
    focusRequester: FocusRequester,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Focusable(
        onClick, Modifier.fillMaxWidth().heightIn(min = 44.dp), onLongClick = onLongClick, shape = RoundedCornerShape(13.dp),
        scale = 1.03f, border = null, focusRequester = focusRequester,
        color = if (selected) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f), focusedColor = Color.White,
    ) { focused ->
        val fg = if (focused) C.ink else Color.White
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(title, 11.sp, weight = FontWeight.Bold, color = fg, maxLines = 2, lineHeight = 13.sp)
                Txt(Fmt.count(count, "channel"), 8.sp, weight = FontWeight.Medium, color = fg.copy(alpha = 0.5f))
            }
            when (star) {
                StarMark.None -> {}
                StarMark.Gold, StarMark.Filled -> Ico(Icons.Filled.Star, C.gold, 15.dp)
                StarMark.Empty -> Ico(Icons.Filled.StarBorder, if (focused) C.ink.copy(alpha = 0.4f) else C.faint, 15.dp)
            }
        }
    }
}

@Composable
private fun ChannelRow(model: AppModel, ch: LiveChannel, playing: Boolean, focusRequester: FocusRequester, onClick: () -> Unit, onLongClick: () -> Unit) {
    var now by remember(ch.id) { mutableStateOf<EpgEntry?>(null) }
    LaunchedEffect(ch.id) { now = model.nowPlaying(ch.id) }
    Focusable(
        onClick, Modifier.fillMaxWidth(), onLongClick = onLongClick, shape = RoundedCornerShape(12.dp), scale = 1.03f, border = null,
        focusRequester = focusRequester,
        color = if (playing) C.cream.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.04f), focusedColor = Color.White,
    ) { focused ->
        val fg = if (playing || focused) C.ink else Color.White
        Row(Modifier.padding(7.dp), verticalAlignment = Alignment.CenterVertically) {
            LogoTile(ch.logo, ch.name, Modifier.size(54.dp, 32.dp).clip(RoundedCornerShape(7.dp)), padding = 4.dp)
            HSpace(10.dp)
            Column(Modifier.weight(1f)) {
                Txt(ch.name, 11.sp, weight = FontWeight.SemiBold, color = fg, maxLines = 1)
                Txt(now?.title ?: if (ch.number > 0) "CH ${ch.number}" else " ", 10.sp, color = fg.copy(alpha = 0.6f), maxLines = 1)
            }
            if (playing) Ico(Icons.Filled.GraphicEq, if (focused) C.ink else Color(0xFF8A6A1E), 14.dp)
        }
    }
}

/** What's on, shown for a few seconds after changing channel in full screen. */
@Composable
private fun LiveOsd(model: AppModel, channelId: Int?, now: EpgEntry?, ids: List<Int>, listTitle: String?) {
    val ch = channelId?.let(model.library.channelById::get) ?: return
    val position = ids.indexOf(ch.id)
    Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))) {
        Row(Modifier.padding(start = 36.dp, end = 36.dp, top = 60.dp, bottom = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            LogoTile(ch.logo, ch.name, Modifier.size(96.dp, 56.dp).clip(RoundedCornerShape(10.dp)), padding = 8.dp)
            HSpace(16.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ch.number > 0) Txt("${ch.number}", 15.sp, weight = FontWeight.Bold, color = C.gold)
                    Txt(ch.name, 17.sp, weight = FontWeight.Bold, maxLines = 1)
                    Row(Modifier.background(Color.White.copy(alpha = 0.14f), CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(5.dp).background(C.live, CircleShape))
                        Txt("LIVE", 8.sp, weight = FontWeight.Black, spacing = 1.2.sp)
                    }
                }
                if (now != null) {
                    Txt("${now.title} · until ${Fmt.time(now.end)}", 12.sp, weight = FontWeight.Medium, color = Color.White.copy(alpha = 0.85f), maxLines = 1)
                    ProgressBar(now.progress(), Modifier.width(260.dp), height = 3.dp)
                }
                Txt(
                    listOfNotNull(if (position >= 0) "${position + 1} of ${ids.size}" else null, listTitle).joinToString(" · ") +
                        "     ▲▼ change channel   OK channel list   hold OK to favourite",
                    10.sp, color = C.faint, maxLines = 1,
                )
            }
        }
    }
}
